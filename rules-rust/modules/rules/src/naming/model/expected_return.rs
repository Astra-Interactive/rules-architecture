#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub(crate) enum ExpectedReturn {
    Result,
    Option,
    Bool,
}
