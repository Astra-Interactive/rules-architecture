use crate::check::model::RuleContext;
use crate::source::model::{IndexedItem, Resolution};
use crate::source::util::visit_macro_body;
use syn::visit::Visit;

pub(crate) struct AsyncRuntimeVisitor {
    blocks_on: bool,
}

impl AsyncRuntimeVisitor {
    pub(crate) fn uses_runtime(context: &RuleContext, ordinal: usize, item: &IndexedItem) -> bool {
        let mut visitor = Self { blocks_on: false };
        visitor.visit_item(&item.syntax);
        visitor.blocks_on || Self::names_tokio_runtime(context, ordinal, item)
    }

    fn names_tokio_runtime(context: &RuleContext, ordinal: usize, item: &IndexedItem) -> bool {
        context.indexes[ordinal]
            .references
            .iter()
            .filter(|reference| {
                reference.file == item.file && item.span.contains(&reference.anchor)
            })
            .any(|reference| {
                let Resolution::External(path) = &reference.resolution else {
                    return false;
                };
                let path = context.resolve_external_identity(ordinal, path);
                path.package == "tokio" && path.segments.iter().any(|segment| segment == "runtime")
            })
    }
}

impl<'ast> Visit<'ast> for AsyncRuntimeVisitor {
    fn visit_path(&mut self, path: &'ast syn::Path) {
        self.blocks_on |= path
            .segments
            .last()
            .is_some_and(|segment| segment.ident == "block_on");
        syn::visit::visit_path(self, path);
    }

    fn visit_expr_method_call(&mut self, call: &'ast syn::ExprMethodCall) {
        self.blocks_on |= call.method == "block_on";
        syn::visit::visit_expr_method_call(self, call);
    }

    fn visit_macro(&mut self, item: &'ast syn::Macro) {
        self.visit_path(&item.path);
        visit_macro_body(self, item);
    }
}
