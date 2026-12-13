use crate::check::api::Rule;
use crate::check::model::RuleContext;
use crate::check::model::RuleFinding;
use crate::check::util::build_node_finding;
use crate::check::util::format_module_path;
use crate::declaration::rule::ValueObjectShape;
use crate::module::rule::AssociatedFactoryFunction;
use crate::module::util::is_model_item;
use crate::naming::rule::NameVisitor;
use crate::naming::util::describe_expected_return;
use crate::naming::util::find_expected_return;
use crate::naming::util::has_expected_return;
use crate::source::model::CfgPredicate;
use crate::source::model::IndexedImpl;
use crate::source::model::IndexedItem;
use crate::source::model::SourceTree;
use crate::source::util::find_node_span;
use syn::ext::IdentExt;

pub(crate) struct VerbReturnType;

struct Site<'source> {
    ordinal: usize,
    module: usize,
    file: &'source str,
    cfg: &'source CfgPredicate,
}

impl VerbReturnType {
    fn check_function(
        context: &RuleContext,
        site: &Site<'_>,
        signature: &syn::Signature,
        attributes: &[syn::Attribute],
    ) -> Option<RuleFinding> {
        let name = signature.ident.unraw().to_string();
        let expected = find_expected_return(&name)?;
        let index = &context.indexes[site.ordinal];
        let is_test = attributes.iter().any(|attribute| {
            attribute
                .path()
                .segments
                .last()
                .is_some_and(|segment| segment.ident == "test")
        });
        let is_test_code = index.modules[site.module].tree != SourceTree::Src
            || site
                .cfg
                .and(&CfgPredicate::from_attributes(attributes))
                .requires_test();
        if is_test
            || is_test_code
            || has_expected_return(index, site.module, &signature.output, expected)
        {
            return None;
        }
        let module = &index.modules[site.module].module;
        Some(build_node_finding(
            "VerbReturnType",
            site.file,
            find_node_span(signature.ident.span()),
            format!(
                "{}::{name}",
                format_module_path(&module.crate_name, &module.path)
            ),
            describe_expected_return(expected).to_owned(),
        ))
    }

    fn check_free_function(
        context: &RuleContext,
        ordinal: usize,
        item: &IndexedItem,
        function: &syn::ItemFn,
    ) -> Option<RuleFinding> {
        let is_reported_elsewhere =
            AssociatedFactoryFunction::is_invalid_factory(context, ordinal, item, function)
                || ValueObjectShape::is_invalid_parser(context, ordinal, item);
        if is_reported_elsewhere {
            return None;
        }
        let site = Site {
            ordinal,
            module: item.module,
            file: &item.file,
            cfg: &item.cfg,
        };
        Self::check_function(context, &site, &function.sig, &function.attrs)
    }

    fn check_trait(
        context: &RuleContext,
        ordinal: usize,
        item: &IndexedItem,
        contract: &syn::ItemTrait,
    ) -> Vec<RuleFinding> {
        let site = Site {
            ordinal,
            module: item.module,
            file: &item.file,
            cfg: &item.cfg,
        };
        contract
            .items
            .iter()
            .filter_map(|member| match member {
                syn::TraitItem::Fn(method) => {
                    Self::check_function(context, &site, &method.sig, &method.attrs)
                }
                _ => None,
            })
            .collect()
    }

    fn check_implementation(
        context: &RuleContext,
        ordinal: usize,
        implementation: &IndexedImpl,
    ) -> Vec<RuleFinding> {
        if implementation.syntax.trait_.is_some() {
            return Vec::new();
        }
        let index = &context.indexes[ordinal];
        let is_model = index
            .resolve_type_items(implementation.module, &implementation.syntax.self_ty)
            .iter()
            .any(|identity| is_model_item(context, ordinal, &index.items[*identity]));
        let site = Site {
            ordinal,
            module: implementation.module,
            file: &implementation.file,
            cfg: &implementation.cfg,
        };
        implementation
            .syntax
            .items
            .iter()
            .filter_map(|member| match member {
                syn::ImplItem::Fn(method)
                    if (!is_model || method.sig.receiver().is_some())
                        && !NameVisitor::is_field_accessor(method) =>
                {
                    Self::check_function(context, &site, &method.sig, &method.attrs)
                }
                _ => None,
            })
            .collect()
    }
}

impl Rule for VerbReturnType {
    fn check(&self, context: &RuleContext) -> Vec<RuleFinding> {
        let mut findings = Vec::new();
        for (ordinal, index) in context.indexes.iter().enumerate() {
            for item in &index.items {
                match &item.syntax {
                    syn::Item::Fn(function) => {
                        let finding = Self::check_free_function(context, ordinal, item, function);
                        findings.extend(finding);
                    }
                    syn::Item::Trait(contract) => {
                        findings.extend(Self::check_trait(context, ordinal, item, contract));
                    }
                    _ => {}
                }
            }
            for implementation in &index.implementations {
                findings.extend(Self::check_implementation(context, ordinal, implementation));
            }
        }
        findings
    }
}
