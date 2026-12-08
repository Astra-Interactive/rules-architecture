use crate::check::model::RuleFinding;
use crate::check::util::build_node_finding;
use crate::check::util::format_module_path;
use crate::source::model::SourceFile;
use crate::source::util::count_ident_mentions;
use crate::source::util::find_node_span;
use proc_macro2::TokenStream;
use proc_macro2::TokenTree;
use std::collections::HashMap;
use syn::visit::Visit;

const LINE_LIMIT: usize = 60;
const NESTING_LIMIT: usize = 5;

struct Candidate {
    name: String,
    span: proc_macro2::Span,
    body_lines: usize,
    body_depth: usize,
}

struct CallSite {
    is_in_test_module: bool,
    caller: Option<String>,
    caller_lines: usize,
    depth: usize,
}

struct Frame {
    name: String,
    lines: usize,
    in_impl: bool,
}

pub(crate) struct SingleUseVisitor<'source> {
    file: &'source SourceFile,
    candidates: Vec<Candidate>,
    calls: HashMap<String, Vec<CallSite>>,
    frames: Vec<Frame>,
    depth: usize,
    in_impl: bool,
    skipped_depth: usize,
}

struct BodyScan {
    depth: usize,
    deepest: usize,
    exits: bool,
}

impl<'ast> Visit<'ast> for BodyScan {
    fn visit_block(&mut self, block: &'ast syn::Block) {
        self.depth += 1;
        self.deepest = self.deepest.max(self.depth);
        syn::visit::visit_block(self, block);
        self.depth -= 1;
    }

    fn visit_expr(&mut self, expression: &'ast syn::Expr) {
        if matches!(
            expression,
            syn::Expr::Try(_) | syn::Expr::Await(_) | syn::Expr::Return(_)
        ) {
            self.exits = true;
        }
        syn::visit::visit_expr(self, expression);
    }
}

struct ImplTraitScan {
    found: bool,
}

impl<'ast> Visit<'ast> for ImplTraitScan {
    fn visit_type_impl_trait(&mut self, _node: &'ast syn::TypeImplTrait) {
        self.found = true;
    }
}

fn contains_test_cfg(tokens: TokenStream) -> bool {
    tokens.into_iter().any(|tree| match tree {
        TokenTree::Ident(ident) => ident == "test",
        TokenTree::Group(group) => contains_test_cfg(group.stream()),
        TokenTree::Punct(_) | TokenTree::Literal(_) => false,
    })
}

fn is_test_cfg(attribute: &syn::Attribute) -> bool {
    attribute.path().is_ident("cfg")
        && matches!(&attribute.meta, syn::Meta::List(list) if contains_test_cfg(list.tokens.clone()))
}

fn is_test_module_name(name: &syn::Ident) -> bool {
    ["test", "tests", "fixture", "util"]
        .iter()
        .any(|word| name == word)
}

fn declares_file_module(items: &[syn::Item]) -> bool {
    items.iter().any(|item| match item {
        syn::Item::Mod(module) => match &module.content {
            Some((_, children)) => declares_file_module(children),
            None => true,
        },
        _ => false,
    })
}

fn is_doc_attribute(attribute: &syn::Attribute) -> bool {
    attribute.path().is_ident("doc")
}

fn count_body_lines(block: &syn::Block) -> usize {
    let open = block.brace_token.span.open().start().line;
    let close = block.brace_token.span.close().start().line;
    close.saturating_sub(open).saturating_sub(1).max(1)
}

impl<'source> SingleUseVisitor<'source> {
    pub(crate) fn collect(file: &'source SourceFile) -> Vec<RuleFinding> {
        let mut visitor = Self {
            file,
            candidates: Vec::new(),
            calls: HashMap::new(),
            frames: Vec::new(),
            depth: 0,
            in_impl: false,
            skipped_depth: 0,
        };
        if declares_file_module(&file.syntax.items) {
            return Vec::new();
        }
        visitor.visit_file(&file.syntax);
        visitor.report()
    }

    fn scan_body(block: &syn::Block) -> BodyScan {
        let mut body = BodyScan {
            depth: 0,
            deepest: 0,
            exits: false,
        };
        body.visit_block(block);
        body
    }

    fn is_eligible(
        attributes: &[syn::Attribute],
        visibility: &syn::Visibility,
        signature: &syn::Signature,
        body: &BodyScan,
    ) -> bool {
        let is_plain_signature = signature.constness.is_none()
            && signature.asyncness.is_none()
            && signature.abi.is_none()
            && signature.variadic.is_none()
            && matches!(signature.safety, syn::Safety::Default)
            && signature.generics.params.is_empty()
            && signature.generics.where_clause.is_none()
            && signature.ident != "main";
        let mut impl_trait = ImplTraitScan { found: false };
        impl_trait.visit_signature(signature);
        attributes.iter().all(is_doc_attribute)
            && matches!(visibility, syn::Visibility::Inherited)
            && is_plain_signature
            && !impl_trait.found
            && !body.exits
    }

    fn add_candidate(&mut self, signature: &syn::Signature, block: &syn::Block, body: &BodyScan) {
        self.candidates.push(Candidate {
            name: signature.ident.to_string(),
            span: signature.fn_token.span,
            body_lines: count_body_lines(block),
            body_depth: body.deepest,
        });
    }

    fn record_call(&mut self, name: String) {
        let frame = self.frames.last();
        let site = CallSite {
            is_in_test_module: self.skipped_depth > 0,
            caller: frame.map(|frame| frame.name.clone()),
            caller_lines: frame.map_or(0, |frame| frame.lines),
            depth: self.depth + usize::from(frame.is_some_and(|frame| frame.in_impl)),
        };
        self.calls.entry(name).or_default().push(site);
    }

    fn walk_function(&mut self, signature: &syn::Signature, block: &syn::Block) {
        self.frames.push(Frame {
            name: signature.ident.to_string(),
            lines: count_body_lines(block),
            in_impl: self.in_impl,
        });
        let outer_depth = std::mem::take(&mut self.depth);
        self.visit_block(block);
        self.depth = outer_depth;
        self.frames.pop();
    }

    fn is_inlinable(candidate: &Candidate, site: &CallSite) -> bool {
        let merged_lines = site.caller_lines + candidate.body_lines - 1;
        let merged_depth = site.depth + candidate.body_depth - 1;
        site.caller.as_deref() != Some(candidate.name.as_str())
            && site.caller.is_some()
            && !site.is_in_test_module
            && merged_lines <= LINE_LIMIT
            && merged_depth <= NESTING_LIMIT
    }

    fn report(self) -> Vec<RuleFinding> {
        let mentions = count_ident_mentions(&self.file.syntax);
        let module = format_module_path(&self.file.module.crate_name, &self.file.module.path);
        self.candidates
            .iter()
            .filter(|candidate| mentions.get(&candidate.name) == Some(&2))
            .filter_map(|candidate| {
                let [site] = self.calls.get(&candidate.name)?.as_slice() else {
                    return None;
                };
                Self::is_inlinable(candidate, site).then(|| {
                    build_node_finding(
                        "SingleUsePrivateFunction",
                        &self.file.path,
                        find_node_span(candidate.span),
                        format!("{module}::{}", candidate.name),
                        format!("`{}` has one call site: write its body inline there (function-body.rs.md)", candidate.name),
                    )
                })
            })
            .collect()
    }
}

impl<'ast> Visit<'ast> for SingleUseVisitor<'_> {
    fn visit_item_mod(&mut self, module: &'ast syn::ItemMod) {
        let is_skipped = is_test_module_name(&module.ident) || module.attrs.iter().any(is_test_cfg);
        if is_skipped {
            self.skipped_depth += 1;
        }
        syn::visit::visit_item_mod(self, module);
        if is_skipped {
            self.skipped_depth -= 1;
        }
    }

    fn visit_item_fn(&mut self, function: &'ast syn::ItemFn) {
        let is_top_level = self.frames.is_empty() && self.skipped_depth == 0;
        let body = Self::scan_body(&function.block);
        let is_eligible = Self::is_eligible(&function.attrs, &function.vis, &function.sig, &body);
        if is_top_level && is_eligible {
            self.add_candidate(&function.sig, &function.block, &body);
        }
        let outer_impl = std::mem::replace(&mut self.in_impl, false);
        self.walk_function(&function.sig, &function.block);
        self.in_impl = outer_impl;
    }

    fn visit_item_impl(&mut self, implementation: &'ast syn::ItemImpl) {
        let outer_impl = std::mem::replace(&mut self.in_impl, true);
        for member in &implementation.items {
            match member {
                syn::ImplItem::Fn(function) => self.walk_function(&function.sig, &function.block),
                other => self.visit_impl_item(other),
            }
        }
        self.in_impl = outer_impl;
    }

    fn visit_block(&mut self, block: &'ast syn::Block) {
        self.depth += 1;
        syn::visit::visit_block(self, block);
        self.depth -= 1;
    }

    fn visit_expr_call(&mut self, call: &'ast syn::ExprCall) {
        if let syn::Expr::Path(function) = &*call.func
            && let Some(segment) = function.path.segments.last()
        {
            self.record_call(segment.ident.to_string());
        }
        syn::visit::visit_expr_call(self, call);
    }

    fn visit_expr_method_call(&mut self, call: &'ast syn::ExprMethodCall) {
        self.record_call(call.method.to_string());
        syn::visit::visit_expr_method_call(self, call);
    }
}
