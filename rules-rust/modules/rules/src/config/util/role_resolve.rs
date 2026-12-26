use crate::config::model::Role;
use crate::workspace::model::Member;

const ROLE_NAMES: [&str; 7] = [
    "proc-macro",
    "entry-point",
    "api",
    "impl",
    "technology",
    "ui",
    "core",
];
const ROLES: [Role; 7] = [
    Role::ProcMacro,
    Role::EntryPoint,
    Role::Api,
    Role::Impl,
    Role::Technology,
    Role::Ui,
    Role::Core,
];

pub(crate) fn parse_role(name: &str) -> Option<Role> {
    ROLE_NAMES
        .iter()
        .position(|role_name| *role_name == name)
        .and_then(|index| ROLES.get(index).copied())
}

pub(crate) fn format_role_name(role: Role) -> &'static str {
    ROLES
        .iter()
        .position(|candidate| *candidate == role)
        .and_then(|index| ROLE_NAMES.get(index).copied())
        .unwrap_or("impl")
}

pub(crate) fn list_role_names() -> &'static [&'static str] {
    &ROLE_NAMES
}

pub(crate) fn detect_role(
    member: &Member,
    platform_words: &[String],
    technology_words: &[String],
) -> Option<Role> {
    if member.is_proc_macro() {
        return Some(Role::ProcMacro);
    }
    let is_under_instances = member.directory.starts_with("instances/");
    if is_under_instances || !member.has_rust_library() {
        return Some(Role::EntryPoint);
    }
    let segments: Vec<&str> = member.directory.split('/').collect();
    if segments.starts_with(&["modules", "core"]) {
        return Some(Role::Core);
    }
    let suffix = segments.last().copied().unwrap_or("");
    match suffix {
        "api" | "contract" | "dao" => Some(Role::Api),
        "impl" => Some(Role::Impl),
        word if platform_words.iter().any(|platform| platform == word) => Some(Role::Impl),
        word if technology_words.iter().any(|technology| technology == word) => {
            Some(Role::Technology)
        }
        _ => Some(Role::Impl),
    }
}

pub(crate) fn detect_platform(
    member: &Member,
    role: Option<Role>,
    platform_words: &[String],
) -> bool {
    let segments: Vec<&str> = member.directory.split('/').collect();
    match role {
        Some(Role::Core) => {
            segments.starts_with(&["modules", "core"])
                && segments.len() == 3
                && segments
                    .get(2)
                    .is_some_and(|word| platform_words.iter().any(|platform| platform == word))
        }
        Some(Role::Impl) => segments
            .last()
            .is_some_and(|word| platform_words.iter().any(|platform| platform == word)),
        _ => false,
    }
}
