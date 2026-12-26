use syn::Expr;
use syn::visit::Visit;

pub(crate) struct NestedControlVisitor {
    found: bool,
}

impl NestedControlVisitor {
    pub(crate) fn contains_nested_control(expr: &Expr) -> bool {
        let mut visitor = Self { found: false };
        visitor.visit_expr(expr);
        visitor.found
    }
}

impl<'ast> Visit<'ast> for NestedControlVisitor {
    fn visit_expr_if(&mut self, _expr: &'ast syn::ExprIf) {
        self.found = true;
    }

    fn visit_expr_match(&mut self, _expr: &'ast syn::ExprMatch) {
        self.found = true;
    }

    fn visit_expr_for_loop(&mut self, _expr: &'ast syn::ExprForLoop) {
        self.found = true;
    }

    fn visit_expr_while(&mut self, _expr: &'ast syn::ExprWhile) {
        self.found = true;
    }

    fn visit_expr_loop(&mut self, _expr: &'ast syn::ExprLoop) {
        self.found = true;
    }
}
