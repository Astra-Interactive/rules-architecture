use crate::module::rule::NestedControlVisitor;
use syn::visit::Visit;
use syn::{Arm, BinOp, Block, Expr};

pub(crate) struct ComplexityVisitor {
    branches: usize,
    has_complex_match: bool,
}

impl ComplexityVisitor {
    fn unwrap_grouped_expr(mut expr: &Expr) -> &Expr {
        loop {
            match expr {
                Expr::Paren(paren) => expr = &paren.expr,
                Expr::Group(group) => expr = &group.expr,
                _ => return expr,
            }
        }
    }

    fn is_non_trivial_arm(arm: &Arm) -> bool {
        if let Expr::Block(block) = Self::unwrap_grouped_expr(&arm.body)
            && block.block.stmts.len() > 1
        {
            return true;
        }
        NestedControlVisitor::contains_nested_control(&arm.body)
    }

    pub(crate) fn is_branch_complex(block: &Block) -> bool {
        let mut visitor = Self {
            branches: 0,
            has_complex_match: false,
        };
        visitor.visit_block(block);
        visitor.has_complex_match || visitor.branches > Self::MAX_BRANCHES
    }

    const MAX_BRANCHES: usize = 6;
    const MAX_NON_TRIVIAL_MATCH_ARMS: usize = 4;
}

impl<'ast> Visit<'ast> for ComplexityVisitor {
    fn visit_expr_if(&mut self, expr: &'ast syn::ExprIf) {
        self.branches += 1;
        syn::visit::visit_expr_if(self, expr);
    }

    fn visit_expr_for_loop(&mut self, expr: &'ast syn::ExprForLoop) {
        self.branches += 1;
        syn::visit::visit_expr_for_loop(self, expr);
    }

    fn visit_expr_while(&mut self, expr: &'ast syn::ExprWhile) {
        self.branches += 1;
        syn::visit::visit_expr_while(self, expr);
    }

    fn visit_expr_loop(&mut self, expr: &'ast syn::ExprLoop) {
        self.branches += 1;
        syn::visit::visit_expr_loop(self, expr);
    }

    fn visit_expr_binary(&mut self, expr: &'ast syn::ExprBinary) {
        if matches!(expr.op, BinOp::And(_) | BinOp::Or(_)) {
            self.branches += 1;
        }
        syn::visit::visit_expr_binary(self, expr);
    }

    fn visit_expr_match(&mut self, expr: &'ast syn::ExprMatch) {
        let non_trivial = expr
            .arms
            .iter()
            .filter(|arm| Self::is_non_trivial_arm(arm))
            .count();
        self.branches += non_trivial;
        self.has_complex_match |= non_trivial >= Self::MAX_NON_TRIVIAL_MATCH_ARMS;
        syn::visit::visit_expr_match(self, expr);
    }
}
