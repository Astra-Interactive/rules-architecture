#[derive(Clone)]
pub(crate) enum CallHead {
    Path(Vec<String>),
    Type(Box<syn::Type>),
}

impl CallHead {
    pub(crate) fn is_projection(&self) -> bool {
        matches!(self, Self::Type(typed) if matches!(typed.as_ref(), syn::Type::Path(path) if path.qself.is_some()))
    }
}
