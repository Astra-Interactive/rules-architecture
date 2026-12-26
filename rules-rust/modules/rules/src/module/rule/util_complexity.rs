use crate::check::api::Rule;
use crate::check::model::{RuleContext, RuleFinding};
use crate::check::util::build_node_finding;
use crate::module::rule::ComplexityVisitor;
use crate::module::util::{format_shape_subject, is_src_util_source};
use crate::source::model::{CfgPredicate, CrateIndex, IndexedImpl, IndexedItem};
use crate::source::util::{find_node_span, is_test_gated};
use proc_macro2::{TokenStream, TokenTree};
use quote::ToTokens;
use std::collections::BTreeSet;
use syn::ext::IdentExt;
use syn::spanned::Spanned;
use syn::{Block, ImplItem, Item, TraitItem};

pub(crate) struct UtilComplexity;

impl UtilComplexity {
    fn collect_token_lines(tokens: TokenStream, lines: &mut BTreeSet<usize>) {
        for tree in tokens {
            match tree {
                TokenTree::Group(group) => {
                    lines.insert(group.span_open().start().line);
                    Self::collect_token_lines(group.stream(), lines);
                    lines.insert(group.span_close().end().line);
                }
                TokenTree::Ident(token) => {
                    let span = token.span();
                    lines.extend(span.start().line..=span.end().line);
                }
                TokenTree::Punct(token) => {
                    let span = token.span();
                    lines.extend(span.start().line..=span.end().line);
                }
                TokenTree::Literal(token) => {
                    let span = token.span();
                    lines.extend(span.start().line..=span.end().line);
                }
            }
        }
    }

    fn count_body_lines(block: &Block) -> usize {
        let mut lines = BTreeSet::new();
        for statement in &block.stmts {
            Self::collect_token_lines(statement.to_token_stream(), &mut lines);
        }
        lines.len()
    }

    fn is_complex(block: &Block) -> bool {
        Self::count_body_lines(block) > Self::MAX_BODY_LINES
            || ComplexityVisitor::is_branch_complex(block)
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

    fn build_finding(
        index: &CrateIndex,
        file: &str,
        module: usize,
        name: &str,
        span: crate::source::model::NodeSpan,
    ) -> RuleFinding {
        build_node_finding(
            "UtilComplexity",
            file,
            span,
            format_shape_subject(index, module, name),
            format!(
                "Move '{name}' out of util: complex or branching logic (>35 lines or >6 branches) belongs in a role class (policy/, strategy/, pipeline/, codec/) rather than util/ (patterns.md, arch-domain.md)."
            ),
        )
    }

    fn check_item(index: &CrateIndex, item: &IndexedItem) -> Vec<RuleFinding> {
        match &item.syntax {
            Item::Fn(function)
                if !is_test_gated(&function.attrs) && Self::is_complex(&function.block) =>
            {
                let name = function.sig.ident.unraw().to_string();
                vec![Self::build_finding(
                    index,
                    &item.file,
                    item.module,
                    &name,
                    item.span,
                )]
            }
            Item::Trait(contract) => contract
                .items
                .iter()
                .filter_map(|member| match member {
                    TraitItem::Fn(method) => {
                        let block = method.default.as_ref()?;
                        (!is_test_gated(&method.attrs) && Self::is_complex(block)).then(|| {
                            let name = method.sig.ident.unraw().to_string();
                            Self::build_finding(
                                index,
                                &item.file,
                                item.module,
                                &name,
                                find_node_span(method.span()),
                            )
                        })
                    }
                    _ => None,
                })
                .collect(),
            _ => Vec::new(),
        }
    }

    fn check_impl(index: &CrateIndex, implementation: &IndexedImpl) -> Vec<RuleFinding> {
        implementation
            .syntax
            .items
            .iter()
            .filter_map(|member| match member {
                ImplItem::Fn(method)
                    if !is_test_gated(&method.attrs) && Self::is_complex(&method.block) =>
                {
                    let name = method.sig.ident.unraw().to_string();
                    Some(Self::build_finding(
                        index,
                        &implementation.file,
                        implementation.module,
                        &name,
                        find_node_span(method.span()),
                    ))
                }
                _ => None,
            })
            .collect()
    }

    const MAX_BODY_LINES: usize = 35;
}

impl Rule for UtilComplexity {
    fn check(&self, context: &RuleContext) -> Vec<RuleFinding> {
        let mut findings = Vec::new();
        for (ordinal, index) in context.indexes.iter().enumerate() {
            let items = index.items.iter().filter(|item| {
                is_src_util_source(context, ordinal, item.module, &item.file)
                    && Self::is_production_scope(index, item.module, &item.cfg)
            });
            for item in items {
                findings.extend(Self::check_item(index, item));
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
                findings.extend(Self::check_impl(index, implementation));
            }
        }
        findings
    }
}
