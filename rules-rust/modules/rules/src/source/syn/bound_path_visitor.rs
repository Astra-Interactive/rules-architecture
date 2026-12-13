use syn::visit::Visit;

#[derive(Default)]
pub(crate) struct BoundPathVisitor {
    pub(crate) paths: Vec<syn::Path>,
}

impl<'ast> Visit<'ast> for BoundPathVisitor {
    fn visit_type_param_bound(&mut self, bound: &'ast syn::TypeParamBound) {
        if let syn::TypeParamBound::Trait(contract) = bound {
            self.paths.push(contract.path.clone());
        }
    }
}
