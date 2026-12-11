use syn::visit::{self, Visit};

pub(crate) struct UtilFutureVisitor {
    names_future: bool,
}

impl UtilFutureVisitor {
    pub(crate) fn returns_future(signature: &syn::Signature) -> bool {
        let syn::ReturnType::Type(_, returned) = &signature.output else {
            return false;
        };
        let mut visitor = Self {
            names_future: false,
        };
        visitor.visit_type(returned);
        visitor.names_future
    }

    fn has_future_bound<'bound>(
        mut bounds: impl Iterator<Item = &'bound syn::TypeParamBound>,
    ) -> bool {
        bounds.any(|bound| {
            matches!(bound, syn::TypeParamBound::Trait(contract)
                if contract.path.segments.last().is_some_and(|segment| segment.ident == "Future"))
        })
    }
}

impl<'ast> Visit<'ast> for UtilFutureVisitor {
    fn visit_type_impl_trait(&mut self, typed: &'ast syn::TypeImplTrait) {
        self.names_future |= Self::has_future_bound(typed.bounds.iter());
        visit::visit_type_impl_trait(self, typed);
    }

    fn visit_type_trait_object(&mut self, typed: &'ast syn::TypeTraitObject) {
        self.names_future |= Self::has_future_bound(typed.bounds.iter());
        visit::visit_type_trait_object(self, typed);
    }

    fn visit_type_path(&mut self, typed: &'ast syn::TypePath) {
        self.names_future |= typed.path.segments.last().is_some_and(|segment| {
            segment.ident == "BoxFuture" || segment.ident == "LocalBoxFuture"
        });
        visit::visit_type_path(self, typed);
    }
}
