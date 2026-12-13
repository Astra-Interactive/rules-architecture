use crate::check::api::Rule;
use crate::check::model::{RuleContext, RuleFinding};
use crate::module::rule::InvariantVisitor;
use crate::module::util::{
    build_shape_item_finding, find_kind_name, is_model_item, list_try_from_impls,
    owns_implementation,
};
use crate::source::model::CrateIndex;
use crate::syntax::util::is_accessor_adapter;
use crate::syntax::util::to_snake_case;
use syn::{Expr, ImplItem, Item, Stmt, Visibility};

pub(crate) struct ValueObjectShape;

impl ValueObjectShape {
    fn accesses_field(expression: &Expr, member: &syn::Member) -> bool {
        match expression {
            Expr::Field(field) => {
                field.member == *member
                    && matches!(field.base.as_ref(), Expr::Path(path) if path.path.is_ident("self"))
            }
            Expr::Reference(reference) => Self::accesses_field(&reference.expr, member),
            Expr::MethodCall(call) if is_accessor_adapter(call) => {
                Self::accesses_field(&call.receiver, member)
            }
            Expr::Return(returned) => returned
                .expr
                .as_deref()
                .is_some_and(|expression| Self::accesses_field(expression, member)),
            Expr::Paren(paren) => Self::accesses_field(&paren.expr, member),
            _ => false,
        }
    }

    fn is_enum_error_result(
        context: &RuleContext,
        ordinal: usize,
        module: usize,
        typed: &syn::Type,
    ) -> bool {
        let syn::Type::Path(path) = typed else {
            return false;
        };
        let Some(segment) = path.path.segments.last() else {
            return false;
        };
        let syn::PathArguments::AngleBracketed(arguments) = &segment.arguments else {
            return false;
        };
        let Some(syn::GenericArgument::Type(error)) = arguments.args.iter().nth(1) else {
            return false;
        };
        context
            .resolve_workspace_type(ordinal, module, error)
            .iter()
            .any(|target| {
                target.path.item.is_some_and(|item| {
                    matches!(
                        context.indexes[target.index].items[item].syntax,
                        Item::Enum(_)
                    )
                })
            })
    }

    fn has_enum_error(
        context: &RuleContext,
        ordinal: usize,
        module: usize,
        typed: &syn::Type,
    ) -> bool {
        context
            .resolve_type_syntax(ordinal, module, typed)
            .iter()
            .any(|resolved| {
                Self::is_enum_error_result(
                    context,
                    resolved.index,
                    resolved.module,
                    &resolved.typed,
                )
            })
    }

    fn parser_is_invalid(
        context: &RuleContext,
        ordinal: usize,
        parser: &crate::source::model::IndexedItem,
        identity: usize,
    ) -> bool {
        let Item::Fn(function) = &parser.syntax else {
            return false;
        };
        let syn::ReturnType::Type(_, typed) = &function.sig.output else {
            return true;
        };
        let result = context
            .resolve_outer_external_type_paths(ordinal, parser.module, typed)
            .iter()
            .any(|path| {
                ["std", "core"].contains(&path.package.as_str())
                    && path.segments.last().is_some_and(|name| name == "Result")
            });
        !result
            || !Self::parser_returns(context, ordinal, parser, identity)
            || !Self::has_enum_error(context, ordinal, parser.module, typed)
            || !Self::ends_with_try_from(context, ordinal, parser, function, identity)
    }

    fn ends_with_try_from(
        context: &RuleContext,
        ordinal: usize,
        parser: &crate::source::model::IndexedItem,
        function: &syn::ItemFn,
        identity: usize,
    ) -> bool {
        let Some(Stmt::Expr(Expr::Call(call), None)) = function.block.stmts.last() else {
            return false;
        };
        let Expr::Path(callee) = call.func.as_ref() else {
            return false;
        };
        let is_try_from = callee
            .path
            .segments
            .last()
            .is_some_and(|segment| segment.ident == "try_from");
        if !is_try_from {
            return false;
        }
        let mut owner = callee.path.clone();
        owner.segments.pop();
        owner.segments.pop_punct();
        if owner.segments.is_empty() {
            return false;
        }
        context
            .resolve_workspace_path(ordinal, parser.module, &owner)
            .iter()
            .any(|target| target.index == ordinal && target.path.item == Some(identity))
    }

    pub(crate) fn is_invalid_parser(
        context: &RuleContext,
        ordinal: usize,
        parser: &crate::source::model::IndexedItem,
    ) -> bool {
        parser.name.starts_with("parse_")
            && context.indexes[ordinal]
                .items
                .iter()
                .enumerate()
                .any(|(identity, item)| {
                    parser.name == format!("parse_{}", to_snake_case(&item.name))
                        && Self::has_invariant(context, ordinal, identity)
                        && (find_kind_name(context, ordinal, parser.module) != "util"
                            || Self::parser_is_invalid(context, ordinal, parser, identity))
                })
    }

    fn has_invariant(context: &RuleContext, ordinal: usize, identity: usize) -> bool {
        let index = &context.indexes[ordinal];
        is_model_item(context, ordinal, &index.items[identity])
            && (!list_try_from_impls(index, identity).is_empty()
                || Self::has_asserting_new(&Self::list_methods(index, identity)))
    }

    fn has_asserting_new(methods: &[&syn::ImplItemFn]) -> bool {
        methods
            .iter()
            .copied()
            .any(InvariantVisitor::is_asserting_new)
    }

    fn list_methods(index: &CrateIndex, identity: usize) -> Vec<&syn::ImplItemFn> {
        index
            .implementations
            .iter()
            .filter(|implementation| {
                implementation.syntax.trait_.is_none()
                    && owns_implementation(index, identity, implementation)
            })
            .flat_map(|implementation| &implementation.syntax.items)
            .filter_map(|method| {
                if let ImplItem::Fn(method) = method {
                    Some(method)
                } else {
                    None
                }
            })
            .collect()
    }

    fn parser_returns(
        context: &RuleContext,
        ordinal: usize,
        parser: &crate::source::model::IndexedItem,
        identity: usize,
    ) -> bool {
        let Item::Fn(function) = &parser.syntax else {
            return false;
        };
        let syn::ReturnType::Type(_, typed) = &function.sig.output else {
            return false;
        };
        context
            .resolve_workspace_type(ordinal, parser.module, typed)
            .iter()
            .any(|target| target.index == ordinal && target.path.item == Some(identity))
    }

    fn check_value(context: &RuleContext, ordinal: usize, identity: usize) -> Option<RuleFinding> {
        let index = &context.indexes[ordinal];
        let item = &index.items[identity];
        let Item::Struct(structure) = &item.syntax else {
            return None;
        };
        if !is_model_item(context, ordinal, item) {
            return None;
        }
        let methods = Self::list_methods(index, identity);
        let exposed = structure
            .fields
            .iter()
            .any(|field| !matches!(field.vis, Visibility::Inherited));
        let message = if Self::has_asserting_new(&methods) {
            Self::ASSERTING_NEW_MESSAGE
        } else if list_try_from_impls(index, identity).is_empty() {
            return None;
        } else if exposed {
            Self::EXPOSED_FIELD_MESSAGE
        } else if Self::missing_accessor(structure, &methods) {
            Self::MISSING_ACCESSOR_MESSAGE
        } else {
            return None;
        };
        Some(build_shape_item_finding(
            index,
            item,
            "ValueObjectShape",
            message,
        ))
    }

    fn missing_accessor(structure: &syn::ItemStruct, methods: &[&syn::ImplItemFn]) -> bool {
        structure
            .fields
            .iter()
            .enumerate()
            .any(|(position, field)| {
                let name = field.ident.as_ref().map(ToString::to_string);
                let member = field.ident.as_ref().map_or_else(|| syn::Member::Unnamed(syn::Index::from(position)), |name| syn::Member::Named(name.clone()));
                let is_accessor = |method: &&&syn::ImplItemFn| method.sig.receiver().is_some() && matches!(method.block.stmts.as_slice(), [Stmt::Expr(expression, _)] if Self::accesses_field(expression, &member));
                match name {
                    Some(name) => !methods
                        .iter()
                        .any(|method| method.sig.ident == name && is_accessor(&method)),
                    None => !methods.iter().any(|method| is_accessor(&method)),
                }
            })
    }

    const ASSERTING_NEW_MESSAGE: &'static str = "a type with an invariant keeps its one check in impl TryFrom<Raw> for the type; new is try_from plus a panic, never a second copy of the check (domain-shape.rs.md, Invariants)";
    const EXPOSED_FIELD_MESSAGE: &'static str = "a type checked by TryFrom keeps its fields private: a literal in another module would skip the check";
    const PARSER_MESSAGE: &'static str = "a value-object parser lives in util, returns a Result with a workspace enum error and ends with Type::try_from(…) as its tail (domain-shape.rs.md, Parsers)";
    const MISSING_ACCESSOR_MESSAGE: &'static str = "a type checked by TryFrom exposes each private field through an accessor named after what it holds (domain-shape.rs.md, Invariants)";
}

impl Rule for ValueObjectShape {
    fn check(&self, context: &RuleContext) -> Vec<RuleFinding> {
        let mut findings = Vec::new();
        for (ordinal, index) in context.indexes.iter().enumerate() {
            findings.extend(
                (0..index.items.len())
                    .filter_map(|identity| Self::check_value(context, ordinal, identity)),
            );
            for parser in index.items.iter().filter(|item| {
                matches!(item.syntax, Item::Fn(_)) && item.name.starts_with("parse_")
            }) {
                if Self::is_invalid_parser(context, ordinal, parser) {
                    findings.push(build_shape_item_finding(
                        index,
                        parser,
                        "ValueObjectShape",
                        Self::PARSER_MESSAGE,
                    ));
                }
            }
        }
        findings
    }
}
