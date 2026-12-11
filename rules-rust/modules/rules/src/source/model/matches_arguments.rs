pub(crate) struct MatchesArguments {
    pub(crate) scrutinee: syn::Expr,
    pub(crate) pattern: syn::Pat,
    pub(crate) guard: Option<syn::Expr>,
}
