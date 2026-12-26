use crate::config::model::Role;

impl Role {
    fn describe_row(self, platform: bool, host: bool, ui_core: bool) -> &'static str {
        match self {
            Role::EntryPoint => {
                "an entry-point crate depends on every crate except another entry-point crate"
            }
            Role::Api => "an api crate depends on api and non-platform, non-ui core crates",
            Role::Technology => {
                "a technology crate depends on api and non-platform, non-ui core crates"
            }
            Role::Impl if platform => "a platform impl crate depends on api and non-ui core crates",
            Role::Impl => "an impl crate depends on api and non-platform, non-ui core crates",
            Role::Ui if host => {
                "a host ui crate depends on api, core, its sibling impl and other ui crates"
            }
            Role::Ui => "a ui crate depends on api, core and its sibling impl crates",
            Role::Core if platform => "a platform core crate depends on other non-ui core crates",
            Role::Core if ui_core => "a ui core crate depends on other non-platform core crates",
            Role::Core => "a core crate depends on other non-platform, non-ui core crates",
            Role::ProcMacro => "a proc-macro crate depends on no crate of the project",
        }
    }

    pub(crate) fn describe_requirement(
        self,
        to: Option<Role>,
        platform: bool,
        host: bool,
        ui_core: bool,
    ) -> String {
        match (self, to) {
            (Role::Ui, Some(Role::Impl)) => {
                "a ui crate depends on an impl crate only when it is a sibling, in the same parent directory".to_owned()
            }
            (Role::Ui, Some(Role::Ui)) if !host => {
                "a ui crate depends on another ui crate only with host = true".to_owned()
            }
            _ => self.describe_row(platform, host, ui_core).to_owned(),
        }
    }
}
