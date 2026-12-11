use crate::check::model::RuleFinding;
use crate::check::util::build_node_finding;
use crate::check::util::format_module_path;
use crate::source::model::SourceFile;
use crate::source::util::count_ident_mentions;
use crate::source::util::find_node_span;
use syn::spanned::Spanned;
use syn::visit::Visit;

const ACCUMULATING_METHODS: [&str; 4] = ["push", "push_str", "insert", "extend"];
const ALLOWED_MACROS: [&str; 2] = ["format", "vec"];
const STD_COLLECTIONS: [&str; 8] = [
    "Vec",
    "String",
    "HashMap",
    "HashSet",
    "BTreeMap",
    "BTreeSet",
    "VecDeque",
    "BinaryHeap",
];
const COLLECTION_INITIALIZERS: [&str; 3] = ["new", "with_capacity", "default"];

pub(crate) struct ReassignedLocalVisitor<'source> {
    file: &'source SourceFile,
    findings: Vec<RuleFinding>,
}

struct Accumulator<'ast> {
    name: &'ast syn::Ident,
    is_std_collection: bool,
}

struct ExitScan {
    found: bool,
}

impl<'ast> Visit<'ast> for ExitScan {
    fn visit_expr(&mut self, expression: &'ast syn::Expr) {
        if matches!(
            expression,
            syn::Expr::Try(_)
                | syn::Expr::Await(_)
                | syn::Expr::Return(_)
                | syn::Expr::Break(_)
                | syn::Expr::Continue(_)
        ) {
            self.found = true;
        }
        syn::visit::visit_expr(self, expression);
    }

    fn visit_macro(&mut self, item: &'ast syn::Macro) {
        let allowed = item
            .path
            .segments
            .last()
            .is_some_and(|segment| ALLOWED_MACROS.iter().any(|name| segment.ident == name));
        self.found |= !allowed;
    }
}

impl<'source> ReassignedLocalVisitor<'source> {
    pub(crate) fn collect(file: &'source SourceFile) -> Vec<RuleFinding> {
        let mut visitor = Self {
            file,
            findings: Vec::new(),
        };
        visitor.visit_file(&file.syntax);
        visitor.findings
    }

    fn is_std_collection_type(ty: &syn::Type) -> bool {
        let syn::Type::Path(path) = ty else {
            return false;
        };
        path.path
            .segments
            .last()
            .is_some_and(|segment| STD_COLLECTIONS.iter().any(|name| segment.ident == name))
    }

    fn is_std_collection_init(initializer: &syn::Expr) -> bool {
        match initializer {
            syn::Expr::Call(call) => {
                let syn::Expr::Path(function) = &*call.func else {
                    return false;
                };
                let mut segments = function.path.segments.iter().rev();
                let (Some(last), Some(owner)) = (segments.next(), segments.next()) else {
                    return false;
                };
                COLLECTION_INITIALIZERS
                    .iter()
                    .any(|name| last.ident == name)
                    && STD_COLLECTIONS.iter().any(|name| owner.ident == name)
            }
            syn::Expr::Macro(item) => item.mac.path.is_ident("vec"),
            _ => false,
        }
    }

    fn find_accumulator(local: &syn::Local) -> Option<Accumulator<'_>> {
        let init = local.init.as_ref()?;
        if init.diverge.is_some() {
            return None;
        }
        let mut pattern = &local.pat;
        let mut is_annotated_collection = false;
        if let syn::Pat::Type(typed) = pattern {
            is_annotated_collection = Self::is_std_collection_type(&typed.ty);
            pattern = typed.pat.as_ref();
        }
        let syn::Pat::Ident(binding) = pattern else {
            return None;
        };
        let is_plain_mut =
            binding.mutability.is_some() && binding.by_ref.is_none() && binding.subpat.is_none();
        is_plain_mut.then_some(Accumulator {
            name: &binding.ident,
            is_std_collection: is_annotated_collection || Self::is_std_collection_init(&init.expr),
        })
    }

    fn is_path_to(expression: &syn::Expr, name: &syn::Ident) -> bool {
        matches!(expression, syn::Expr::Path(path) if path.qself.is_none() && path.path.is_ident(name))
    }

    fn is_accumulation(expression: &syn::Expr, accumulator: &Accumulator) -> bool {
        let name = accumulator.name;
        match expression {
            syn::Expr::Binary(binary) => {
                Self::is_compound_assign(&binary.op) && Self::is_path_to(&binary.left, name)
            }
            syn::Expr::MethodCall(call) => {
                accumulator.is_std_collection
                    && Self::is_path_to(&call.receiver, name)
                    && ACCUMULATING_METHODS
                        .iter()
                        .any(|method| call.method == method)
            }
            _ => false,
        }
    }

    fn is_compound_assign(operator: &syn::BinOp) -> bool {
        matches!(
            operator,
            syn::BinOp::AddAssign(_)
                | syn::BinOp::SubAssign(_)
                | syn::BinOp::MulAssign(_)
                | syn::BinOp::DivAssign(_)
                | syn::BinOp::RemAssign(_)
                | syn::BinOp::BitAndAssign(_)
                | syn::BinOp::BitOrAssign(_)
                | syn::BinOp::BitXorAssign(_)
                | syn::BinOp::ShlAssign(_)
                | syn::BinOp::ShrAssign(_)
        )
    }

    fn single_statement(block: &syn::Block) -> Option<&syn::Expr> {
        match block.stmts.as_slice() {
            [syn::Stmt::Expr(expression, _)] => Some(expression),
            _ => None,
        }
    }

    fn is_loop_body(block: &syn::Block, accumulator: &Accumulator) -> bool {
        let Some(statement) = Self::single_statement(block) else {
            return false;
        };
        match statement {
            syn::Expr::If(condition) if condition.else_branch.is_none() => {
                Self::single_statement(&condition.then_branch)
                    .is_some_and(|inner| Self::is_accumulation(inner, accumulator))
            }
            other => Self::is_accumulation(other, accumulator),
        }
    }

    fn is_assignment(expression: &syn::Expr, name: &syn::Ident) -> bool {
        matches!(expression, syn::Expr::Assign(assign) if Self::is_path_to(&assign.left, name))
    }

    fn is_empty_branch(block: &syn::Block) -> bool {
        block.stmts.is_empty()
    }

    fn count_block_assignment(block: &syn::Block, name: &syn::Ident) -> Option<usize> {
        if Self::is_empty_branch(block) {
            return Some(0);
        }
        Self::single_statement(block)
            .filter(|statement| Self::is_assignment(statement, name))
            .map(|_| 1)
    }

    fn count_if_assignments(condition: &syn::ExprIf, name: &syn::Ident) -> Option<usize> {
        let own = Self::count_block_assignment(&condition.then_branch, name)?;
        let Some((_, other)) = &condition.else_branch else {
            return Some(own);
        };
        let rest = match &**other {
            syn::Expr::If(chained) => Self::count_if_assignments(chained, name)?,
            syn::Expr::Block(block) => Self::count_block_assignment(&block.block, name)?,
            _ => return None,
        };
        Some(own + rest)
    }

    fn count_arm_assignment(arm: &syn::Arm, name: &syn::Ident) -> Option<usize> {
        match &*arm.body {
            syn::Expr::Block(block) => Self::count_block_assignment(&block.block, name),
            syn::Expr::Tuple(unit) if unit.elems.is_empty() => Some(0),
            other => Self::is_assignment(other, name).then_some(1),
        }
    }

    fn count_match_assignments(expression: &syn::ExprMatch, name: &syn::Ident) -> Option<usize> {
        expression
            .arms
            .iter()
            .map(|arm| Self::count_arm_assignment(arm, name))
            .sum()
    }

    fn count_branch_assignments(expression: &syn::Expr, name: &syn::Ident) -> Option<usize> {
        match expression {
            syn::Expr::If(condition) => Self::count_if_assignments(condition, name),
            syn::Expr::Match(arms) => Self::count_match_assignments(arms, name),
            _ => None,
        }
    }

    fn has_exit(expression: &syn::Expr) -> bool {
        let mut scan = ExitScan { found: false };
        scan.visit_expr(expression);
        scan.found
    }

    fn mentions(expression: &syn::Expr, name: &syn::Ident) -> usize {
        count_ident_mentions(expression)
            .get(&name.to_string())
            .copied()
            .unwrap_or(0)
    }

    fn is_reassigned_loop(expression: &syn::Expr, accumulator: &Accumulator) -> bool {
        let syn::Expr::ForLoop(looped) = expression else {
            return false;
        };
        looped.label.is_none()
            && Self::is_loop_body(&looped.body, accumulator)
            && Self::mentions(expression, accumulator.name) == 1
            && !Self::has_exit(expression)
    }

    fn is_reassigned_branch(expression: &syn::Expr, name: &syn::Ident) -> bool {
        let Some(assignments) = Self::count_branch_assignments(expression, name) else {
            return false;
        };
        assignments > 0
            && Self::mentions(expression, name) == assignments
            && !Self::has_exit(expression)
    }

    fn report(&mut self, local: &syn::Local) {
        let module = format_module_path(&self.file.module.crate_name, &self.file.module.path);
        self.findings.push(build_node_finding(
            "ReassignedLocal",
            &self.file.path,
            find_node_span(local.span()),
            module,
            "write the result as one expression (sum, fold, collect, an if or a match value) instead of a `let mut` that a loop or an if reassigns (function-body.rs.md)".to_owned(),
        ));
    }

    fn check_pair(&mut self, local: &syn::Local, next: &syn::Expr) {
        let Some(accumulator) = Self::find_accumulator(local) else {
            return;
        };
        let is_reassigned = Self::is_reassigned_loop(next, &accumulator)
            || Self::is_reassigned_branch(next, accumulator.name);
        if is_reassigned {
            self.report(local);
        }
    }
}

impl<'ast> Visit<'ast> for ReassignedLocalVisitor<'_> {
    fn visit_block(&mut self, block: &'ast syn::Block) {
        for pair in block.stmts.windows(2) {
            if let [syn::Stmt::Local(local), syn::Stmt::Expr(next, _)] = pair {
                self.check_pair(local, next);
            }
        }
        syn::visit::visit_block(self, block);
    }
}
