use crate::source::model::{
    CallHead, CrateIndex, MethodCallSite, NodeSpan, ReferenceSite, SelectPart, WorkspaceUseKind,
};
use crate::source::util::find_node_span;
use crate::source::util::parse_macro_arguments;
use crate::source::util::parse_select_parts;
use syn::ext::IdentExt;
use syn::spanned::Spanned;
use syn::visit::{self, Visit};

pub(crate) struct ReferenceSiteVisitor {
    pub(crate) sites: Vec<ReferenceSite>,
    pub(crate) method_calls: Vec<MethodCallSite>,
    kind: WorkspaceUseKind,
    function: Option<String>,
    block: Option<NodeSpan>,
}

impl ReferenceSiteVisitor {
    pub(crate) fn new() -> Self {
        Self {
            sites: Vec::new(),
            method_calls: Vec::new(),
            kind: WorkspaceUseKind::Value,
            function: None,
            block: None,
        }
    }

    fn is_self_type(typed: &syn::Type) -> bool {
        matches!(typed, syn::Type::Path(path) if path.qself.is_none() && path.path.is_ident("Self"))
    }

    fn is_projection(expression: &syn::ExprPath) -> bool {
        expression.qself.as_ref().is_some_and(|qself| {
            qself.position > 0 && expression.path.segments.len() > qself.position + 1
        })
    }

    fn find_call_head(expression: &syn::ExprPath) -> CallHead {
        if let Some(qself) = &expression.qself {
            if Self::is_projection(expression) {
                let mut path = expression.path.clone();
                path.segments.pop();
                return CallHead::Type(Box::new(syn::Type::Path(syn::TypePath {
                    attrs: Vec::new(),
                    qself: Some(qself.clone()),
                    path,
                })));
            }
            return CallHead::Type(Box::new((*qself.ty).clone()));
        }
        let mut segments = CrateIndex::list_segments(&expression.path);
        segments.pop();
        CallHead::Path(segments)
    }

    fn find_contract(expression: &syn::ExprPath) -> Option<Vec<String>> {
        let qself = expression.qself.as_ref()?;
        if qself.position == 0 || Self::is_projection(expression) {
            return None;
        }
        let mut segments: Vec<String> = expression
            .path
            .segments
            .iter()
            .take(qself.position)
            .map(|segment| segment.ident.unraw().to_string())
            .collect();
        if expression.path.leading_colon.is_some() {
            segments.insert(0, String::new());
        }
        Some(segments)
    }

    fn find_self_member(expression: &syn::ExprPath) -> Option<&syn::PathSegment> {
        let segments: Vec<&syn::PathSegment> = expression.path.segments.iter().collect();
        match (&expression.qself, segments.as_slice()) {
            (None, [owner, member]) if owner.ident == "Self" => Some(*member),
            (Some(qself), [.., member])
                if qself.position + 1 == segments.len() && Self::is_self_type(&qself.ty) =>
            {
                Some(*member)
            }
            _ => None,
        }
    }
}

impl<'ast> Visit<'ast> for ReferenceSiteVisitor {
    fn visit_path(&mut self, path: &'ast syn::Path) {
        self.sites.push(ReferenceSite {
            syntax: path.clone(),
            span: find_node_span(path.span()),
            kind: self.kind,
            function: self.function.clone(),
            block: self.block,
            path: path
                .segments
                .iter()
                .map(|segment| segment.ident.to_string())
                .collect(),
        });
        visit::visit_path(self, path);
    }

    fn visit_type_path(&mut self, path: &'ast syn::TypePath) {
        let previous = self.kind;
        self.kind = WorkspaceUseKind::Type;
        visit::visit_type_path(self, path);
        self.kind = previous;
    }

    fn visit_macro(&mut self, item: &'ast syn::Macro) {
        let select_parts = parse_select_parts(item);
        if !select_parts.is_empty() {
            for part in &select_parts {
                match part {
                    SelectPart::Pattern(pattern) => self.visit_pat(pattern),
                    SelectPart::Expression(expression) => self.visit_expr(expression),
                    SelectPart::BranchEnd => {}
                }
            }
            return;
        }
        for argument in &parse_macro_arguments(item) {
            self.visit_expr(argument);
        }
    }

    fn visit_expr_call(&mut self, expression: &'ast syn::ExprCall) {
        let previous = self.kind;
        self.kind = WorkspaceUseKind::Call;
        self.visit_expr(&expression.func);
        self.kind = previous;
        for argument in &expression.args {
            self.visit_expr(argument);
        }
    }

    fn visit_expr_struct(&mut self, expression: &'ast syn::ExprStruct) {
        let previous = self.kind;
        self.kind = WorkspaceUseKind::Construction;
        self.visit_path(&expression.path);
        self.kind = previous;
        for field in &expression.fields {
            self.visit_expr(&field.expr);
        }
        if let Some(rest) = &expression.rest {
            self.visit_expr(rest);
        }
    }

    fn visit_item_fn(&mut self, function: &'ast syn::ItemFn) {
        let previous = self.function.replace(function.sig.ident.to_string());
        visit::visit_item_fn(self, function);
        self.function = previous;
    }

    fn visit_impl_item_fn(&mut self, function: &'ast syn::ImplItemFn) {
        let previous = self.function.replace(function.sig.ident.to_string());
        visit::visit_impl_item_fn(self, function);
        self.function = previous;
    }

    fn visit_trait_item_fn(&mut self, function: &'ast syn::TraitItemFn) {
        let previous = self.function.replace(function.sig.ident.to_string());
        visit::visit_trait_item_fn(self, function);
        self.function = previous;
    }

    fn visit_expr_method_call(&mut self, call: &'ast syn::ExprMethodCall) {
        self.method_calls.push(MethodCallSite {
            name: call.method.unraw().to_string(),
            span: find_node_span(call.method.span()),
            via_self: false,
            path_span: None,
            head: None,
            contract: None,
        });
        visit::visit_expr_method_call(self, call);
    }

    fn visit_expr_path(&mut self, expression: &'ast syn::ExprPath) {
        if let Some(member) = Self::find_self_member(expression) {
            self.method_calls.push(MethodCallSite {
                name: member.ident.unraw().to_string(),
                span: find_node_span(member.ident.span()),
                via_self: true,
                path_span: None,
                head: None,
                contract: Self::find_contract(expression),
            });
        } else if let Some(last) = expression.path.segments.last()
            && (expression.qself.is_some() || expression.path.segments.len() >= 2)
        {
            self.method_calls.push(MethodCallSite {
                name: last.ident.unraw().to_string(),
                span: find_node_span(last.ident.span()),
                via_self: false,
                path_span: Some(find_node_span(expression.path.span())),
                head: Some(Self::find_call_head(expression)),
                contract: Self::find_contract(expression),
            });
        }
        visit::visit_expr_path(self, expression);
    }

    fn visit_item_impl(&mut self, implementation: &'ast syn::ItemImpl) {
        if let Some((path, _)) = &implementation.trait_ {
            let previous = self.kind;
            self.kind = WorkspaceUseKind::TraitImplementation;
            self.visit_path(path);
            self.kind = previous;
        }
        self.visit_type(&implementation.self_ty);
        self.visit_generics(&implementation.generics);
        for item in &implementation.items {
            self.visit_impl_item(item);
        }
    }

    fn visit_block(&mut self, block: &'ast syn::Block) {
        let previous = self.block;
        self.block = Some(find_node_span(block.span()));
        visit::visit_block(self, block);
        self.block = previous;
    }
}
