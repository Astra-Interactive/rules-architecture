use crate::check::api::Rule;
use crate::check::model::{RuleContext, RuleFinding};
use crate::check::util::build_node_finding;
use crate::module::rule::InvariantVisitor;
use crate::module::util::{
    find_kind_name, is_model_item, list_try_from_impls, owns_implementation,
};
use crate::source::model::{
    CfgPredicate, CrateIndex, IndexedImpl, IndexedItem, SourceTree, WorkspaceResolvedPath,
};
use crate::source::util::find_node_span;
use crate::syntax::util::is_accessor_adapter;
use syn::spanned::Spanned;

pub(crate) struct ModelContainsFunctions;

impl ModelContainsFunctions {
    fn reads_field(expression: &syn::Expr) -> bool {
        match expression {
            syn::Expr::Field(field) => {
                matches!(field.base.as_ref(), syn::Expr::Path(path) if path.path.is_ident("self"))
            }
            syn::Expr::Reference(reference) => Self::reads_field(&reference.expr),
            syn::Expr::MethodCall(call) if is_accessor_adapter(call) => {
                Self::reads_field(&call.receiver)
            }
            syn::Expr::Return(value) => value
                .expr
                .as_ref()
                .is_some_and(|value| Self::reads_field(value)),
            _ => false,
        }
    }

    fn is_accessor(function: &syn::ImplItemFn) -> bool {
        function.sig.inputs.len() == 1
            && matches!(function.sig.inputs.first(), Some(syn::FnArg::Receiver(_)))
            && function.block.stmts.len() == 1
            && matches!(&function.block.stmts[0], syn::Stmt::Expr(expression, _) if Self::reads_field(expression))
    }

    fn invariant_cfg(try_from_implementations: &[&IndexedImpl]) -> CfgPredicate {
        CfgPredicate::Any(
            try_from_implementations
                .iter()
                .map(|implementation| implementation.cfg.clone())
                .collect(),
        )
    }

    fn allowed_method(
        function: &syn::ImplItemFn,
        implementation: &IndexedImpl,
        item: &IndexedItem,
        invariant: &CfgPredicate,
    ) -> bool {
        let active = implementation
            .cfg
            .and(&item.cfg)
            .and(&CfgPredicate::from_attributes(&function.attrs));
        if !active.is_satisfiable() {
            return true;
        }
        let without_invariant = active
            .and(&CfgPredicate::Not(Box::new(invariant.clone())))
            .is_satisfiable();
        !without_invariant
            && !InvariantVisitor::is_asserting_new(function)
            && (function.sig.ident == "new" || Self::is_accessor(function))
    }

    fn is_project_trait(
        context: &RuleContext,
        ordinal: usize,
        implementation: &IndexedImpl,
    ) -> bool {
        let Some((path, _)) = &implementation.syntax.trait_ else {
            return false;
        };
        context
            .resolve_workspace_path(ordinal, implementation.module, path)
            .iter()
            .any(|target| {
                target.path.item.is_some_and(|identity| {
                    matches!(
                        context.indexes[target.index].items[identity].syntax,
                        syn::Item::Trait(_)
                    )
                })
            })
    }

    fn returns_decision(output: &syn::ReturnType) -> bool {
        let syn::ReturnType::Type(_, typed) = output else {
            return false;
        };
        matches!(
            typed.as_ref(),
            syn::Type::Path(path)
                if path.path.is_ident("bool")
                    || path.path.segments.last().is_some_and(|segment| segment.ident == "Option")
        )
    }

    fn is_other_model(
        context: &RuleContext,
        ordinal: usize,
        owners: &[usize],
        target: &WorkspaceResolvedPath,
    ) -> bool {
        let Some(identity) = target.path.item else {
            return false;
        };
        let item = &context.indexes[target.index].items[identity];
        is_model_item(context, target.index, item)
            && !item.name.ends_with("Id")
            && !(target.index == ordinal && owners.contains(&identity))
    }

    fn is_rule_method(
        context: &RuleContext,
        ordinal: usize,
        implementation: &IndexedImpl,
        owners: &[usize],
        method: &syn::ImplItemFn,
    ) -> bool {
        Self::returns_decision(&method.sig.output)
            || method.sig.inputs.iter().any(|input| match input {
                syn::FnArg::Typed(parameter) => context
                    .resolve_workspace_type(ordinal, implementation.module, &parameter.ty)
                    .iter()
                    .any(|target| Self::is_other_model(context, ordinal, owners, target)),
                syn::FnArg::Receiver(_) => false,
            })
    }

    fn check_trait_implementation(
        context: &RuleContext,
        ordinal: usize,
        implementation: &IndexedImpl,
    ) -> Vec<RuleFinding> {
        let index = &context.indexes[ordinal];
        if implementation.syntax.trait_.is_none()
            || index.modules[implementation.module].tree != SourceTree::Src
            || find_kind_name(context, ordinal, implementation.module) != "model"
            || !Self::is_project_trait(context, ordinal, implementation)
        {
            return Vec::new();
        }
        let owners: Vec<usize> = index
            .resolve_type_items(implementation.module, &implementation.syntax.self_ty)
            .into_iter()
            .filter(|identity| is_model_item(context, ordinal, &index.items[*identity]))
            .collect();
        let Some(owner) = owners.first() else {
            return Vec::new();
        };
        implementation
            .syntax
            .items
            .iter()
            .filter_map(|member| match member {
                syn::ImplItem::Fn(method) => Some(method),
                _ => None,
            })
            .filter(|method| {
                Self::is_rule_method(context, ordinal, implementation, &owners, method)
            })
            .map(|method| {
                build_node_finding(
                    "ModelContainsFunctions",
                    &implementation.file,
                    find_node_span(method.span()),
                    index.items[*owner].name.clone(),
                    Self::TRAIT_RULE_MESSAGE.to_owned(),
                )
            })
            .collect()
    }

    fn describe_rejection(child: &syn::ImplItem) -> &'static str {
        match child {
            syn::ImplItem::Fn(function) if InvariantVisitor::is_asserting_new(function) => {
                Self::ASSERTING_NEW_MESSAGE
            }
            _ => Self::RULE_MESSAGE,
        }
    }

    fn check_type(index: &CrateIndex, identity: usize, item: &IndexedItem) -> Vec<RuleFinding> {
        let implementations = index
            .implementations
            .iter()
            .filter(|implementation| {
                implementation.file == item.file
                    && implementation.syntax.trait_.is_none()
                    && owns_implementation(index, identity, implementation)
            })
            .collect::<Vec<_>>();
        let invariant = Self::invariant_cfg(&list_try_from_impls(index, identity));
        let mut findings = Vec::new();
        for (number, implementation) in implementations.iter().enumerate() {
            if implementations[..number].iter().any(|previous| {
                previous
                    .cfg
                    .and(&implementation.cfg)
                    .and(&item.cfg)
                    .is_satisfiable()
            }) {
                findings.push(build_node_finding(
                    "ModelContainsFunctions",
                    &item.file,
                    implementation.span,
                    item.name.clone(),
                    "A model has at most one inherent impl in its own file (domain-shape.rs.md, Model shape)"
                        .to_owned(),
                ));
            }
            for child in &implementation.syntax.items {
                let allowed = match child {
                    syn::ImplItem::Const(_) => true,
                    syn::ImplItem::Fn(function) => {
                        Self::allowed_method(function, implementation, item, &invariant)
                    }
                    _ => false,
                };
                if !allowed {
                    findings.push(build_node_finding(
                        "ModelContainsFunctions",
                        &item.file,
                        find_node_span(child.span()),
                        item.name.clone(),
                        Self::describe_rejection(child).to_owned(),
                    ));
                }
            }
        }
        findings
    }

    const RULE_MESSAGE: &'static str = "A model's own file holds constants and invariant construction/accessors; rules live in util (domain-shape.rs.md, Model shape)";
    const ASSERTING_NEW_MESSAGE: &'static str = "A model's new is try_from plus a panic, never a second copy of the check: the check is impl TryFrom<Raw> for the type (domain-shape.rs.md, Invariants)";
    const TRAIT_RULE_MESSAGE: &'static str = "A method of a project trait that takes another model type or returns a decision is a rule and lives in util (domain-shape.rs.md, Model shape)";
}

impl Rule for ModelContainsFunctions {
    fn check(&self, context: &RuleContext) -> Vec<RuleFinding> {
        let mut findings = Vec::new();
        for (ordinal, index) in context.indexes.iter().enumerate() {
            for (identity, item) in index.items.iter().enumerate() {
                if is_model_item(context, ordinal, item) {
                    findings.extend(Self::check_type(index, identity, item));
                }
            }
            for implementation in &index.implementations {
                findings.extend(Self::check_trait_implementation(
                    context,
                    ordinal,
                    implementation,
                ));
            }
        }
        findings
    }
}
