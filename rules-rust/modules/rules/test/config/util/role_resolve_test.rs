use crate::config::model::Role;
use crate::config::util::{detect_platform, detect_role, parse_project_config};
use crate::test::check::usecase::read_case_context;
use crate::workspace::util::parse_toml_file;

#[test]
fn given_role_rows_when_detected_then_first_matching_path_target_and_dependency_row_wins() {
    let context = read_case_context("RootFileShape", "pass-tree");
    let mut member = context.workspace.members[0].clone();
    let platforms = vec!["bukkit".to_owned(), "sqlx".to_owned()];
    let technology = vec!["sqlx".to_owned(), "aws".to_owned(), "aws_sdk_s3".to_owned()];
    for (directory, expected_role, expected_platform) in [
        ("instances/runner", Role::EntryPoint, false),
        ("modules/core/ui", Role::Core, false),
        ("modules/core/ui/theme", Role::Core, false),
        ("modules/core/bukkit", Role::Core, true),
        ("modules/core/api", Role::Core, false),
        ("modules/core", Role::Core, false),
        ("modules/wire/contract", Role::Api, false),
        ("modules/data/dao", Role::Api, false),
        ("modules/billing/api", Role::Api, false),
        ("modules/billing/impl", Role::Impl, false),
        ("modules/billing/bukkit", Role::Impl, true),
        ("modules/data/sqlx", Role::Impl, true),
        ("modules/data/aws", Role::Technology, false),
        ("modules/command", Role::Impl, false),
        ("modules/impl-ui", Role::Impl, false),
    ] {
        member.directory = directory.to_owned();
        let role = detect_role(&member, &platforms, &technology);
        assert_eq!(role, Some(expected_role), "{directory}");
        assert_eq!(
            detect_platform(&member, role, &platforms),
            expected_platform,
            "{directory}"
        );
    }
    member.directory = "modules/data/sqlx".to_owned();
    assert_eq!(
        detect_role(&member, &[], &technology),
        Some(Role::Technology)
    );
    member.name = "xtask".to_owned();
    member.directory = "modules/xtask".to_owned();
    assert_eq!(
        detect_role(&member, &platforms, &technology),
        Some(Role::Impl)
    );
    member.directory = "modules/data/sqlx".to_owned();
    member.name = "case-macro".to_owned();
    member.targets[0].kinds = vec!["proc-macro".to_owned()];
    assert_eq!(
        detect_role(&member, &platforms, &technology),
        Some(Role::ProcMacro)
    );
    member.targets[0].kinds = vec!["cdylib".to_owned()];
    assert_eq!(
        detect_role(&member, &platforms, &technology),
        Some(Role::EntryPoint)
    );
}

#[test]
fn given_role_names_when_listed_then_there_are_seven_canonical_roles() {
    let names = crate::config::util::list_role_names();
    assert_eq!(7, names.len(), "{names:?}");
    assert_eq!(
        names,
        &[
            "proc-macro",
            "entry-point",
            "api",
            "impl",
            "technology",
            "ui",
            "core",
        ]
    );
    for removed in [
        "tooling",
        "core-api",
        "core-platform",
        "core-ui",
        "contract",
        "storage-contract",
        "impl-ui",
        "platform",
        "context",
    ] {
        assert!(!names.contains(&removed), "{names:?}");
        assert_eq!(None, crate::config::util::parse_role(removed));
    }
}

#[test]
fn given_xtask_package_in_a_library_directory_when_roles_are_detected_then_it_is_an_ordinary_crate()
{
    let mut context = read_case_context("RootFileShape", "pass-tree");
    context.workspace.members[0].name = "xtask".to_owned();
    context.workspace.members[0].directory = "modules/xtask".to_owned();
    let config = parse_project_config(&context.workspace).expect("valid configuration");
    assert_eq!(
        Some(Role::Impl),
        config.crates[0].role,
        "a crate named xtask gets no special role"
    );
}

#[test]
fn given_removed_role_names_when_parsed_then_configuration_error_gives_exact_replacement() {
    let mut context = read_case_context("RootFileShape", "pass-tree");
    for (removed, expected_hint) in [
        ("tooling", "entry-point"),
        ("core-api", "role = \"core\""),
        ("core-platform", "platform = true"),
        ("core-ui", "role = \"core\""),
        ("contract", "role = \"api\""),
        ("storage-contract", "role = \"api\""),
        ("impl-ui", "role = \"ui\""),
        ("platform", "platform = true"),
        ("context", "role = \"impl\""),
    ] {
        context.workspace.members[0].manifest = parse_toml_file(
            "modules/sample/Cargo.toml",
            &format!("[package.metadata.klibs-rules]\nrole='{removed}'"),
        )
        .expect("manifest");
        let error = match parse_project_config(&context.workspace) {
            Ok(_) => panic!("role = \"{removed}\" must be rejected"),
            Err(error) => error.to_string(),
        };
        assert!(
            error.contains(removed) && error.contains(expected_hint),
            "{removed}: {error}"
        );
    }
}

#[test]
fn given_declared_roles_and_flags_when_parsed_then_declaration_wins_and_values_are_retained() {
    let mut context = read_case_context("RootFileShape", "pass-tree");
    context.workspace.members[0].name = "xtask".to_owned();
    context.workspace.members[0].directory = "instances/runner".to_owned();
    context.workspace.members[0].targets[0].kinds = vec!["proc-macro".to_owned()];
    for role in [
        "proc-macro",
        "entry-point",
        "api",
        "impl",
        "technology",
        "ui",
        "core",
    ] {
        context.workspace.members[0].manifest = parse_toml_file(
            "modules/sample/Cargo.toml",
            &format!("[package.metadata.klibs-rules]\nrole='{role}'"),
        )
        .expect("manifest");
        let config = parse_project_config(&context.workspace).expect("valid role");
        assert_eq!(
            crate::config::util::format_role_name(config.crates[0].role.expect("role")),
            role
        );
    }
    context.workspace.members[0].manifest = parse_toml_file(
        "modules/sample/Cargo.toml",
        "[package.metadata.klibs-rules]\nrole='ui'",
    )
    .expect("manifest");
    let config = parse_project_config(&context.workspace).expect("defaults");
    assert!(!config.crates[0].host);
    assert!(!config.crates[0].platform);
    context.workspace.members[0].manifest = parse_toml_file(
        "modules/sample/Cargo.toml",
        "[package.metadata.klibs-rules]\nrole='ui'\nhost=true",
    )
    .expect("manifest");
    let config = parse_project_config(&context.workspace).expect("explicit host");
    assert!(config.crates[0].host);
    for invalid in [
        "role='impl'\nhost=true",
        "role='ui'\nhost='yes'",
        "role='api'\nplatform=true",
        "role='core'\nplatform='yes'",
    ] {
        context.workspace.members[0].manifest = parse_toml_file(
            "modules/sample/Cargo.toml",
            &format!("[package.metadata.klibs-rules]\n{invalid}"),
        )
        .expect("manifest");
        assert!(
            parse_project_config(&context.workspace).is_err(),
            "{invalid}"
        );
    }
}
