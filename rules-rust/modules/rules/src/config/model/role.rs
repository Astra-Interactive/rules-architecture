#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub(crate) enum Role {
    ProcMacro,
    EntryPoint,
    Api,
    Impl,
    Technology,
    Ui,
    Core,
}
