use crate::source::model::{CallHead, NodeSpan};

pub(crate) struct MethodCallSite {
    pub(crate) name: String,
    pub(crate) span: NodeSpan,
    pub(crate) via_self: bool,
    pub(crate) path_span: Option<NodeSpan>,
    pub(crate) head: Option<CallHead>,
    pub(crate) contract: Option<Vec<String>>,
}
