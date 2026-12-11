use crate::source::model::{CallHead, CfgPredicate, NodeSpan};

#[derive(Clone)]
pub(crate) struct MethodCallUse {
    pub(crate) source_index: usize,
    pub(crate) source_module: usize,
    pub(crate) file: String,
    pub(crate) span: NodeSpan,
    pub(crate) cfg: CfgPredicate,
    pub(crate) name: String,
    pub(crate) is_test: bool,
    pub(crate) via_self: bool,
    pub(crate) path_span: Option<NodeSpan>,
    pub(crate) head: Option<CallHead>,
    pub(crate) contract: Option<Vec<String>>,
}
