use crate::check::api::Rule;
use crate::check::model::{RuleContext, RuleFinding};
use crate::check::util::build_node_finding;
use crate::module::rule::{UtilContractParameterVisitor, UtilFutureVisitor};
use crate::module::util::{
    build_shape_item_finding, declares_type_elsewhere, find_kind_name, format_shape_subject,
    is_src_util_source, list_shape_words,
};
use crate::source::model::{CfgPredicate, CrateIndex, IndexedImpl, IndexedItem, SourceTree};
use crate::source::util::find_node_span;
use crate::source::util::is_test_gated;
use crate::source::util::list_format_captures;
use proc_macro2::{TokenStream, TokenTree};
use quote::ToTokens;
use syn::spanned::Spanned;
use syn::{FnArg, ImplItem, Item, TraitItem, Type};

pub(crate) struct UtilShape;

impl UtilShape {
    fn mentions_name(tokens: TokenStream, name: &str) -> bool {
        tokens.into_iter().any(|token| match token {
            TokenTree::Ident(identifier) => identifier == name,
            TokenTree::Group(group) => Self::mentions_name(group.stream(), name),
            TokenTree::Literal(literal) => list_format_captures(&literal.to_string())
                .iter()
                .any(|captured| captured == name),
            TokenTree::Punct(_) => false,
        })
    }

    fn is_used_by_behaviour(index: &CrateIndex, module: usize, file: &str, name: &str) -> bool {
        let used_by_function = index.items.iter().any(|item| {
            item.module == module
                && item.file == file
                && matches!(item.syntax, Item::Fn(_))
                && Self::mentions_name(item.syntax.to_token_stream(), name)
        });
        let used_by_implementation = index.implementations.iter().any(|implementation| {
            implementation.module == module
                && implementation.file == file
                && Self::mentions_name(implementation.syntax.to_token_stream(), name)
        });
        used_by_function || used_by_implementation
    }
}

impl UtilShape {
    fn names_api_trait<'ast>(
        context: &RuleContext,
        ordinal: usize,
        module: usize,
        cfg: CfgPredicate,
        generics: &[&'ast syn::Generics],
        inputs: impl Iterator<Item = &'ast FnArg>,
    ) -> bool {
        inputs
            .filter_map(|input| match input {
                FnArg::Typed(parameter) => Some(parameter.ty.as_ref()),
                FnArg::Receiver(_) => None,
            })
            .any(|typed: &'ast Type| {
                UtilContractParameterVisitor::new(context, ordinal, module, cfg.clone(), generics)
                    .names_api_trait(typed)
            })
    }

    fn check_function_parameters(context: &RuleContext) -> Vec<RuleFinding> {
        let mut findings = Vec::new();
        for (ordinal, index) in context.indexes.iter().enumerate() {
            for item in &index.items {
                let Item::Fn(function) = &item.syntax else {
                    continue;
                };
                if index.modules[item.module].tree != SourceTree::Src
                    || context.is_shape_generated_file(&item.file)
                    || find_kind_name(context, ordinal, item.module) != "util"
                {
                    continue;
                }
                let names_trait = Self::names_api_trait(
                    context,
                    ordinal,
                    item.module,
                    item.cfg.in_scope(ordinal),
                    &[&function.sig.generics],
                    function.sig.inputs.iter(),
                );
                if names_trait {
                    findings.push(build_shape_item_finding(
                        index,
                        item,
                        "UtilShape",
                        Self::CONTRACT_PARAMETER_MESSAGE,
                    ));
                }
            }
        }
        findings
    }

    fn check_extension_methods(
        context: &RuleContext,
        ordinal: usize,
        implementation: &IndexedImpl,
    ) -> Vec<RuleFinding> {
        let index = &context.indexes[ordinal];
        let is_extension = implementation.syntax.trait_.is_none()
            && index.modules[implementation.module].tree == SourceTree::Src
            && !context.is_shape_generated_file(&implementation.file)
            && find_kind_name(context, ordinal, implementation.module) == "util"
            && declares_type_elsewhere(index, implementation);
        if !is_extension {
            return Vec::new();
        }
        implementation
            .syntax
            .items
            .iter()
            .filter_map(|member| match member {
                ImplItem::Fn(method) => Some(method),
                _ => None,
            })
            .filter(|method| {
                Self::names_api_trait(
                    context,
                    ordinal,
                    implementation.module,
                    implementation.cfg.in_scope(ordinal),
                    &[&implementation.syntax.generics, &method.sig.generics],
                    method.sig.inputs.iter(),
                )
            })
            .map(|method| {
                build_node_finding(
                    "UtilShape",
                    &implementation.file,
                    find_node_span(method.span()),
                    format_shape_subject(
                        index,
                        implementation.module,
                        &method.sig.ident.to_string(),
                    ),
                    Self::CONTRACT_PARAMETER_MESSAGE.to_owned(),
                )
            })
            .collect()
    }

    fn check_method_parameters(context: &RuleContext) -> Vec<RuleFinding> {
        context
            .indexes
            .iter()
            .enumerate()
            .flat_map(|(ordinal, index)| {
                index
                    .implementations
                    .iter()
                    .flat_map(move |implementation| {
                        Self::check_extension_methods(context, ordinal, implementation)
                    })
            })
            .collect()
    }

    fn is_io_signature(signature: &syn::Signature) -> bool {
        signature.asyncness.is_some() || UtilFutureVisitor::returns_future(signature)
    }

    fn is_production_scope(index: &CrateIndex, module: usize, cfg: &CfgPredicate) -> bool {
        let mut current = Some(module);
        let mut is_production = !cfg.requires_test();
        while let Some(identity) = current {
            is_production &= !index.modules[identity].cfg.requires_test();
            current = index.modules[identity].parent;
        }
        is_production
    }

    fn build_method_finding(
        index: &CrateIndex,
        file: &str,
        module: usize,
        name: &syn::Ident,
        span: proc_macro2::Span,
    ) -> RuleFinding {
        build_node_finding(
            "UtilShape",
            file,
            find_node_span(span),
            format_shape_subject(index, module, &name.to_string()),
            Self::ASYNC_MESSAGE.to_owned(),
        )
    }

    fn check_item_io(index: &CrateIndex, item: &IndexedItem) -> Vec<RuleFinding> {
        match &item.syntax {
            Item::Fn(function)
                if Self::is_io_signature(&function.sig) && !is_test_gated(&function.attrs) =>
            {
                vec![build_shape_item_finding(
                    index,
                    item,
                    "UtilShape",
                    Self::ASYNC_MESSAGE,
                )]
            }
            Item::Trait(contract) if contract.ident.to_string().ends_with("Ext") => contract
                .items
                .iter()
                .filter_map(|member| match member {
                    TraitItem::Fn(method)
                        if method.default.is_some()
                            && Self::is_io_signature(&method.sig)
                            && !is_test_gated(&method.attrs) =>
                    {
                        Some(Self::build_method_finding(
                            index,
                            &item.file,
                            item.module,
                            &method.sig.ident,
                            method.span(),
                        ))
                    }
                    _ => None,
                })
                .collect(),
            _ => Vec::new(),
        }
    }

    fn check_impl_io(index: &CrateIndex, implementation: &IndexedImpl) -> Vec<RuleFinding> {
        implementation
            .syntax
            .items
            .iter()
            .filter_map(|member| match member {
                ImplItem::Fn(method)
                    if Self::is_io_signature(&method.sig) && !is_test_gated(&method.attrs) =>
                {
                    Some(Self::build_method_finding(
                        index,
                        &implementation.file,
                        implementation.module,
                        &method.sig.ident,
                        method.span(),
                    ))
                }
                _ => None,
            })
            .collect()
    }

    fn check_async_functions(context: &RuleContext) -> Vec<RuleFinding> {
        let mut findings = Vec::new();
        for (ordinal, index) in context.indexes.iter().enumerate() {
            let items = index.items.iter().filter(|item| {
                is_src_util_source(context, ordinal, item.module, &item.file)
                    && Self::is_production_scope(index, item.module, &item.cfg)
            });
            for item in items {
                findings.extend(Self::check_item_io(index, item));
            }
            let implementations = index.implementations.iter().filter(|implementation| {
                is_src_util_source(
                    context,
                    ordinal,
                    implementation.module,
                    &implementation.file,
                ) && Self::is_production_scope(index, implementation.module, &implementation.cfg)
            });
            for implementation in implementations {
                findings.extend(Self::check_impl_io(index, implementation));
            }
        }
        findings
    }

    const ASYNC_MESSAGE: &'static str = "util does no I/O: a member of its owner or a contract";

    const CONTRACT_PARAMETER_MESSAGE: &'static str = "a util function takes no contract of the project; a use case or an implementation calls it";
}

impl Rule for UtilShape {
    fn check(&self, context: &RuleContext) -> Vec<RuleFinding> {
        let mut findings = Vec::new();
        for (ordinal, index) in context.indexes.iter().enumerate() {
            for item in &index.items {
                if context.is_shape_generated_file(&item.file) {
                    continue;
                }
                let data = matches!(
                    item.syntax,
                    Item::Struct(_)
                        | Item::Enum(_)
                        | Item::Union(_)
                        | Item::Type(_)
                        | Item::Const(_)
                        | Item::Static(_)
                );
                let file_constant = matches!(item.syntax, Item::Const(_) | Item::Static(_))
                    && Self::is_used_by_behaviour(index, item.module, &item.file, &item.name);
                let util = find_kind_name(context, ordinal, item.module) == "util";
                if data && !file_constant && util {
                    findings.push(build_shape_item_finding(index, item, "UtilShape", "util holds functions and extension implementations, never data declarations"));
                }
            }
            let extensions = list_shape_words(context, &index.crate_name, "extension-kinds");
            for implementation in &index.implementations {
                if context.is_shape_generated_file(&implementation.file) {
                    continue;
                }
                if implementation.syntax.trait_.is_some() {
                    continue;
                }
                let kind = find_kind_name(context, ordinal, implementation.module);
                if ["util", "decorator"].contains(&kind)
                    || extensions.iter().any(|word| word == kind)
                {
                    continue;
                }
                if declares_type_elsewhere(index, implementation) {
                    findings.push(build_node_finding("UtilShape", &implementation.file, implementation.span, index.modules[implementation.module].module.path.join("::"), "an out-of-file inherent impl: a step of the type → a private associated fn in the type's impl; a general operation → util/<type>_ext.rs of the level (arch-package.rs.md)".to_owned()));
                }
            }
        }
        findings.extend(Self::check_function_parameters(context));
        findings.extend(Self::check_method_parameters(context));
        findings.extend(Self::check_async_functions(context));
        findings
    }
}
