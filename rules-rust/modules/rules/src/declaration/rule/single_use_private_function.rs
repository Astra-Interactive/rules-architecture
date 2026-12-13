use crate::check::api::Rule;
use crate::check::model::RuleContext;
use crate::check::model::RuleFinding;
use crate::declaration::rule::SingleUseVisitor;
use crate::source::model::SourceTree;

pub(crate) struct SingleUsePrivateFunction;

impl SingleUsePrivateFunction {
    fn is_src_file(context: &RuleContext, file: &crate::source::model::SourceFile) -> bool {
        let is_outside_src = context
            .indexes
            .iter()
            .flat_map(|index| &index.modules)
            .any(|module| module.module == file.module && module.tree != SourceTree::Src);
        !is_outside_src
    }
}

impl Rule for SingleUsePrivateFunction {
    fn check(&self, context: &RuleContext) -> Vec<RuleFinding> {
        context
            .crates
            .iter()
            .flat_map(|sources| &sources.files)
            .filter(|file| !file.is_generated)
            .filter(|file| !file.module.path.iter().any(|name| name == "util"))
            .filter(|file| Self::is_src_file(context, file))
            .flat_map(SingleUseVisitor::collect)
            .collect()
    }
}
