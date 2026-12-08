use crate::check::api::Rule;
use crate::check::model::RuleContext;
use crate::check::model::RuleFinding;
use crate::expression::rule::ReassignedLocalVisitor;

pub(crate) struct ReassignedLocal;

impl Rule for ReassignedLocal {
    fn check(&self, context: &RuleContext) -> Vec<RuleFinding> {
        context
            .crates
            .iter()
            .flat_map(|sources| &sources.files)
            .filter(|file| !file.is_generated)
            .flat_map(ReassignedLocalVisitor::collect)
            .collect()
    }
}
