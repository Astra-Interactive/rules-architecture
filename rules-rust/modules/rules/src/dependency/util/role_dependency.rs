use crate::check::model::{Anchor, Finding, Location, RuleContext, RuleFinding, RuleId};
use crate::config::model::{CrateConfig, Role};
use crate::config::util::format_role_name;
use crate::workspace::model::{Dependency, DependencyKind, Member};

const DIRECTION_SOURCE: &str = "unit-dependencies.md, Between units";

impl RuleContext {
    pub(crate) fn find_role_config(&self, name: &str) -> Option<&CrateConfig> {
        self.project_config
            .crates
            .iter()
            .find(|config| config.name == name)
    }

    pub(crate) fn is_contract_crate(&self, name: &str) -> bool {
        let is_api = self
            .find_role_config(name)
            .is_some_and(|config| config.role == Some(Role::Api));
        let has_contract_dir = self
            .workspace
            .members
            .iter()
            .find(|member| member.name == name)
            .is_some_and(|member| member.directory.rsplit('/').next() == Some("contract"));
        is_api && has_contract_dir
    }

    pub(crate) fn is_ui_core(member: &Member, config: &CrateConfig) -> bool {
        let segments: Vec<&str> = member.directory.split('/').collect();
        config.role == Some(Role::Core)
            && !config.platform
            && segments.starts_with(&["modules", "core", "ui"])
    }

    fn is_ui_dependency_allowed(
        from_config: &CrateConfig,
        to_role: Option<Role>,
        siblings: bool,
    ) -> bool {
        matches!(to_role, Some(Role::Api | Role::Core))
            || (to_role == Some(Role::Impl) && siblings)
            || (to_role == Some(Role::Ui) && from_config.host)
    }

    fn is_core_dependency_allowed(
        from_platform: bool,
        from_ui_core: bool,
        to_role: Option<Role>,
        to_platform: bool,
        to_ui_core: bool,
    ) -> bool {
        if to_role != Some(Role::Core) {
            return false;
        }
        if from_platform {
            !to_ui_core
        } else if from_ui_core {
            !to_platform
        } else {
            !to_platform && !to_ui_core
        }
    }

    pub(crate) fn is_role_dependency_allowed(
        &self,
        member: &Member,
        dependency: &Dependency,
        provider: &Member,
    ) -> bool {
        let from_config = self.find_role_config(&member.name);
        let to_config = self.find_role_config(&provider.name);
        let from = from_config.and_then(|config| config.role);
        let to = to_config.and_then(|config| config.role);
        if from == Some(Role::ProcMacro) {
            return false;
        }
        let has_fake_feature = dependency.features.iter().any(|feature| feature == "fake");
        if has_fake_feature && dependency.kind != DependencyKind::Development {
            return false;
        }
        if to == Some(Role::ProcMacro) {
            return true;
        }
        if has_fake_feature && from.is_some() && to == Some(Role::Api) {
            return true;
        }
        let Some(from_config) = from_config else {
            return false;
        };
        let to_platform = to_config.is_some_and(|config| config.platform);
        let to_ui_core = to_config.is_some_and(|config| Self::is_ui_core(provider, config));
        let from_ui_core = Self::is_ui_core(member, from_config);
        let parent = |directory: &str| {
            directory
                .rsplit_once('/')
                .map(|(parent, _)| parent.to_owned())
        };
        let siblings = parent(&member.directory) == parent(&provider.directory);
        let is_plain_core = to == Some(Role::Core) && !to_platform && !to_ui_core;
        match from {
            Some(Role::EntryPoint) => to != Some(Role::EntryPoint),
            Some(Role::Api | Role::Technology) => to == Some(Role::Api) || is_plain_core,
            Some(Role::Impl) if from_config.platform => {
                to == Some(Role::Api) || (to == Some(Role::Core) && !to_ui_core)
            }
            Some(Role::Impl) => to == Some(Role::Api) || is_plain_core,
            Some(Role::Ui) => Self::is_ui_dependency_allowed(from_config, to, siblings),
            Some(Role::Core) => Self::is_core_dependency_allowed(
                from_config.platform,
                from_ui_core,
                to,
                to_platform,
                to_ui_core,
            ),
            _ => false,
        }
    }

    pub(crate) fn find_dependency_violation(
        &self,
        member: &Member,
        dependency: &Dependency,
        provider: &Member,
    ) -> Option<String> {
        if self.is_role_dependency_allowed(member, dependency, provider) {
            return None;
        }
        let from_config = self.find_role_config(&member.name);
        let from = from_config.and_then(|config| config.role);
        let to = self
            .find_role_config(&provider.name)
            .and_then(|config| config.role);
        let has_fake_feature = dependency.features.iter().any(|feature| feature == "fake");
        if has_fake_feature
            && dependency.kind != DependencyKind::Development
            && from != Some(Role::ProcMacro)
        {
            return Some(format!(
                "{} enables the fake feature of {} outside [dev-dependencies] (package-layout.rs.md, Tests)",
                member.name, provider.name
            ));
        }
        let Some(from_role) = from else {
            return Some(format!(
                "{} has no role the linter detects: declare its role (README, Roles)",
                member.name
            ));
        };
        if from_role == Role::ProcMacro {
            return Some(format!(
                "{} (proc-macro) depends on no crate of the project",
                member.name
            ));
        }
        let from_platform = from_config.is_some_and(|config| config.platform);
        let from_host = from_config.is_some_and(|config| config.host);
        let from_ui_core = from_config.is_some_and(|config| Self::is_ui_core(member, config));
        Some(format!(
            "{} ({}) may not depend on {} ({}): {} ({DIRECTION_SOURCE})",
            member.name,
            format_role_name(from_role),
            provider.name,
            to.map_or("no detected role", format_role_name),
            from_role.describe_requirement(to, from_platform, from_host, from_ui_core)
        ))
    }
}

pub(crate) fn build_dependency_finding(
    rule: &str,
    member: &Member,
    dependency: &Dependency,
    provider: &str,
    message: &str,
) -> RuleFinding {
    RuleFinding {
        finding: Finding {
            rule_id: RuleId(rule.to_owned()),
            location: Location {
                path: member.manifest.path.clone(),
                line: dependency.line,
            },
            subject: format!("{} -> {provider}", member.name),
            message: message.to_owned(),
        },
        anchor: Anchor::Edge {
            from_crate: member.name.clone(),
            to_crate: provider.to_owned(),
        },
    }
}
