use crate::check::api::Rule;
use crate::check::model::{RuleContext, RuleFinding};
use crate::config::model::Role;
use crate::dependency::util::build_dependency_finding;
use crate::workspace::model::DependencyKind;

pub(crate) struct ApiUnitPlatformDependency;

impl Rule for ApiUnitPlatformDependency {
    fn check(&self, context: &RuleContext) -> Vec<RuleFinding> {
        let words = &context.project_config.platform_words;
        if words.is_empty() {
            return Vec::new();
        }
        context
            .workspace
            .members
            .iter()
            .flat_map(|member| {
                member.dependencies.iter().filter_map(move |dependency| {
                    let name = dependency.name.replace('-', "_");
                    if !words
                        .iter()
                        .any(|word| RuleContext::matches_crate_word(&name, word))
                    {
                        return None;
                    }
                    let is_platform_free = context.find_role_config(&member.name).is_some_and(
                        |config| {
                            config.role == Some(Role::Api)
                                || (config.role == Some(Role::Core) && !config.platform)
                        },
                    );
                    let forbidden = is_platform_free
                        && (dependency.kind != DependencyKind::Normal
                            || !dependency.is_target_specific);
                    forbidden.then(|| {
                        build_dependency_finding(
                            "ApiUnitPlatformDependency",
                            member,
                            dependency,
                            &dependency.name,
                            "platform-free units declare a platform dependency only in target cfg dependencies",
                        )
                    })
                })
            })
            .collect()
    }
}
