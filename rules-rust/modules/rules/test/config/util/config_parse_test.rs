use crate::check::model::CheckError;
use crate::config::model::{ProjectConfig, Role};
use crate::config::util::{DEFAULT_ROLE_KINDS, parse_project_config};
use crate::test::check::usecase::read_case_context;
use crate::workspace::model::{Dependency, DependencyKind};
use crate::workspace::util::parse_toml_file;

fn read_configuration(
    workspace_keys: &str,
    package_keys: &str,
) -> Result<ProjectConfig, CheckError> {
    let mut context = read_case_context("RootFileShape", "pass-tree");
    context.workspace.root_manifest = parse_toml_file(
        "Cargo.toml",
        &format!("[workspace.metadata.klibs-rules]\n{workspace_keys}\n"),
    )
    .expect("workspace manifest");
    let member = &mut context.workspace.members[0];
    member.manifest = parse_toml_file(
        "modules/sample/Cargo.toml",
        &format!("[package.metadata.klibs-rules]\n{package_keys}\n"),
    )
    .expect("package manifest");
    parse_project_config(&context.workspace)
}

fn read_configuration_error(workspace_keys: &str, package_keys: &str) -> String {
    read_configuration(workspace_keys, package_keys)
        .expect_err("the configuration is rejected")
        .to_string()
}

#[test]
fn given_absent_workspace_metadata_table_when_configuration_is_read_then_defaults_to_empty_lists() {
    let mut context = read_case_context("RootFileShape", "pass-tree");
    context.workspace.root_manifest = parse_toml_file(
        "Cargo.toml",
        "[workspace]\nresolver = \"3\"\nmembers = [\"modules/sample\"]\n",
    )
    .expect("workspace manifest");
    let config = parse_project_config(&context.workspace).expect("optional workspace metadata");
    assert!(config.platform_words.is_empty());
    assert!(config.manifest_exceptions.is_empty());
    assert_eq!(config.crates.len(), 1);
}

#[test]
fn given_removed_workspace_and_package_keys_when_configuration_is_read_then_emits_migration_errors()
{
    let product_kind = read_configuration_error("product-kind = \"app\"", "");
    assert!(
        product_kind.contains("`product-kind` was removed"),
        "{product_kind}"
    );
    let ws_plural = read_configuration_error("plural-concepts = [\"logs\"]", "");
    assert!(
        ws_plural.contains("`plural-concepts` was removed"),
        "{ws_plural}"
    );
    let pkg_plural = read_configuration_error("", "plural-concepts = [\"logs\"]");
    assert!(
        pkg_plural.contains("`plural-concepts` was removed"),
        "{pkg_plural}"
    );
    let composition = read_configuration_error("", "role = \"ui\"\ncomposition = \"host\"");
    assert!(
        composition.contains("`composition` was removed") && composition.contains("host = true"),
        "{composition}"
    );
    let impl_access =
        read_configuration_error("", "role = \"ui\"\nimplementation-access = \"none\"");
    assert!(
        impl_access.contains("`implementation-access` was removed"),
        "{impl_access}"
    );
}

#[test]
fn given_role_kinds_in_both_metadata_tables_when_configuration_is_read_then_the_key_is_known() {
    let result = read_configuration("role-kinds = [\"registry\"]", "role-kinds = [\"codec\"]");
    assert!(result.is_ok(), "{:?}", result.err());
}

#[test]
fn given_built_in_default_role_kinds_repeated_in_config_when_configuration_is_read_then_union_is_idempotent()
 {
    let list = DEFAULT_ROLE_KINDS
        .iter()
        .map(|word| format!("\"{word}\""))
        .collect::<Vec<_>>()
        .join(", ");
    let result = read_configuration(
        &format!("role-kinds = [{list}]"),
        &format!("role-kinds = [{list}]"),
    );
    assert!(result.is_ok(), "{:?}", result.err());
}

#[test]
fn given_an_unknown_key_beside_role_kinds_when_configuration_is_read_then_it_is_still_an_error() {
    let message = read_configuration_error("role-kinds = [\"registry\"]\nrole-kind = []", "");
    assert!(message.contains("unknown key `role-kind`"), "{message}");
    assert!(message.contains("role-kinds"), "{message}");
}

#[test]
fn given_role_kinds_that_are_not_strings_when_configuration_is_read_then_reports_the_key() {
    let workspace = read_configuration_error("role-kinds = [1]", "");
    assert!(
        workspace.contains("`role-kinds` must be an array of strings"),
        "{workspace}"
    );
    let package = read_configuration_error("", "role-kinds = \"codec\"");
    assert!(
        package.contains("`role-kinds` must be an array of strings"),
        "{package}"
    );
}

#[test]
fn given_a_role_kind_equal_to_a_fixed_kind_word_when_configuration_is_read_then_reports_the_word() {
    for word in [
        "api",
        "model",
        "usecase",
        "util",
        "di",
        "stub",
        "fake",
        "table",
        "decorator",
    ] {
        let workspace = read_configuration_error(&format!("role-kinds = [\"{word}\"]"), "");
        assert!(workspace.contains(&format!("\"{word}\"")), "{workspace}");
        assert!(workspace.contains("fixed kind"), "{workspace}");
    }
    let package = read_configuration_error("", "role-kinds = [\"entity\"]");
    assert!(package.contains("fixed kind"), "{package}");
}

#[test]
fn given_a_role_kind_equal_to_a_roleless_class_word_when_configuration_is_read_then_reports_the_word()
 {
    for word in ["manager", "helper", "controller", "utils"] {
        let workspace = read_configuration_error(&format!("role-kinds = [\"{word}\"]"), "");
        assert!(workspace.contains(&format!("\"{word}\"")), "{workspace}");
        assert!(workspace.contains("renames the class"), "{workspace}");
        let package = read_configuration_error("", &format!("role-kinds = [\"{word}\"]"));
        assert!(package.contains("renames the class"), "{package}");
    }
    let util = read_configuration_error("role-kinds = [\"util\"]", "");
    assert!(util.contains("\"util\""), "{util}");
}

#[test]
fn given_role_kinds_that_merely_contain_a_roleless_word_when_configuration_is_read_then_they_are_accepted()
 {
    let result = read_configuration(
        "role-kinds = [\"managerial\", \"helper_pool\", \"controllers\"]",
        "",
    );
    assert!(result.is_ok(), "{:?}", result.err());
}

#[test]
fn given_a_role_kind_equal_to_an_entry_point_word_when_configuration_is_read_then_reports_the_word()
{
    let built_in = read_configuration_error("role-kinds = [\"command\"]", "");
    assert!(built_in.contains("entry-point word"), "{built_in}");
    let workspace = read_configuration_error(
        "entry-point-words = [\"slot\"]\nrole-kinds = [\"slot\"]",
        "",
    );
    assert!(workspace.contains("\"slot\""), "{workspace}");
    assert!(workspace.contains("entry-point word"), "{workspace}");
    let package = read_configuration_error(
        "",
        "entry-point-words = [\"menu\"]\nrole-kinds = [\"menu\"]",
    );
    assert!(package.contains("entry-point word"), "{package}");
}

#[test]
fn given_a_role_kind_equal_to_a_technology_word_when_configuration_is_read_then_reports_the_word() {
    let built_in = read_configuration_error("role-kinds = [\"file\"]", "");
    assert!(built_in.contains("technology word"), "{built_in}");
    let workspace = read_configuration_error(
        "technology-words = [\"mongo\"]\nrole-kinds = [\"mongo\"]",
        "",
    );
    assert!(workspace.contains("\"mongo\""), "{workspace}");
    assert!(workspace.contains("technology word"), "{workspace}");
    let package = read_configuration_error(
        "",
        "technology-words = [\"redis\"]\nrole-kinds = [\"redis\"]",
    );
    assert!(package.contains("technology word"), "{package}");
}

#[test]
fn given_a_role_kind_that_is_empty_or_not_an_identifier_when_configuration_is_read_then_reports_the_word()
 {
    for word in [
        "",
        "two words",
        "9lives",
        "rate-limiter",
        "type",
        "r#limiter",
        "limiter::kind",
    ] {
        let workspace =
            read_configuration_error(&format!("role-kinds = [\"limiter\", \"{word}\"]"), "");
        assert!(workspace.contains(&format!("\"{word}\"")), "{workspace}");
        assert!(
            workspace.contains("not a valid Rust identifier"),
            "{workspace}"
        );
    }
    let package = read_configuration_error("", "role-kinds = [\"\"]");
    assert!(package.contains("not a valid Rust identifier"), "{package}");
}

#[test]
fn given_a_role_kind_named_like_a_root_block_when_configuration_is_read_then_reports_the_word() {
    for word in ["test", "fixture"] {
        let workspace = read_configuration_error(&format!("role-kinds = [\"{word}\"]"), "");
        assert!(workspace.contains(&format!("\"{word}\"")), "{workspace}");
        assert!(workspace.contains("block name"), "{workspace}");
    }
    let package = read_configuration_error("", "role-kinds = [\"fixture\"]");
    assert!(package.contains("block name"), "{package}");
}

#[test]
fn given_a_role_kind_in_snake_case_or_with_digits_when_configuration_is_read_then_it_is_accepted() {
    let result = read_configuration(
        "role-kinds = [\"rate_limiter\", \"codec2\", \"_hidden\"]",
        "",
    );
    assert!(result.is_ok(), "{:?}", result.err());
}

#[test]
fn given_platform_and_host_flags_when_configuration_is_read_then_role_limits_and_overrides_apply() {
    for role in ["core", "impl"] {
        let config = read_configuration("", &format!("role = \"{role}\"\nplatform = true"))
            .expect("platform allowed");
        assert!(config.crates[0].platform);
    }
    for role in ["api", "ui", "technology", "entry-point", "proc-macro"] {
        let error = read_configuration_error("", &format!("role = \"{role}\"\nplatform = true"));
        assert!(
            error.contains("`platform` is taken only"),
            "{role}: {error}"
        );
    }
    let bad_bool = read_configuration_error("", "role = \"impl\"\nplatform = \"yes\"");
    assert!(
        bad_bool.contains("`platform` must be a boolean"),
        "{bad_bool}"
    );

    let ui_default = read_configuration("", "role = \"ui\"").expect("ui default");
    assert_eq!(ui_default.crates[0].role, Some(Role::Ui));
    assert!(!ui_default.crates[0].host);

    let ui_host = read_configuration("", "role = \"ui\"\nhost = true").expect("ui host");
    assert!(ui_host.crates[0].host);

    for role in [
        "api",
        "impl",
        "core",
        "technology",
        "entry-point",
        "proc-macro",
    ] {
        let error = read_configuration_error("", &format!("role = \"{role}\"\nhost = true"));
        assert!(error.contains("`host` is taken only"), "{role}: {error}");
    }
    let bad_host = read_configuration_error("", "role = \"ui\"\nhost = \"true\"");
    assert!(bad_host.contains("`host` must be a boolean"), "{bad_host}");

    let mut context = read_case_context("RootFileShape", "pass-tree");
    context.workspace.root_manifest = parse_toml_file(
        "Cargo.toml",
        "[workspace.metadata.klibs-rules]\nplatform-words = [\"bukkit\"]\n",
    )
    .expect("workspace manifest");
    context.workspace.members[0].directory = "modules/core/bukkit".to_owned();
    let detected = parse_project_config(&context.workspace).expect("auto-detected");
    assert_eq!(detected.crates[0].role, Some(Role::Core));
    assert!(detected.crates[0].platform);

    context.workspace.members[0].manifest = parse_toml_file(
        "modules/core/bukkit/Cargo.toml",
        "[package.metadata.klibs-rules]\nrole = \"core\"\nplatform = false\n",
    )
    .expect("override manifest");
    let overridden = parse_project_config(&context.workspace).expect("overridden");
    assert_eq!(overridden.crates[0].role, Some(Role::Core));
    assert!(!overridden.crates[0].platform);
}

#[test]
fn given_dependencies_when_configuration_is_read_then_only_external_non_development_technology_words_are_derived()
 {
    let mut context = read_case_context("RootFileShape", "pass-tree");
    let name = context.workspace.members[0].name.clone();
    let dependencies = &mut context.workspace.members[0].dependencies;
    for dependency in ["aws-sdk-s3", "async-trait", "network", "local", &name] {
        dependencies.push(Dependency {
            name: dependency.to_owned(),
            code_name: dependency.replace('-', "_"),
            path: if dependency == name {
                Some("modules/sample".to_owned())
            } else {
                None
            },
            kind: DependencyKind::Normal,
            features: Vec::new(),
            is_target_specific: false,
            line: None,
        });
    }
    dependencies.push(Dependency {
        name: "test-double".to_owned(),
        code_name: "test_double".to_owned(),
        path: None,
        kind: DependencyKind::Development,
        features: Vec::new(),
        is_target_specific: false,
        line: None,
    });
    let config = parse_project_config(&context.workspace).expect("valid configuration");
    let words = &config.crates[0].technology_words;
    for included in [
        "aws",
        "aws_sdk_s3",
        "async_trait",
        "file",
        "memory",
        "system",
    ] {
        assert!(words.iter().any(|word| word == included));
    }
    for excluded in [
        "async",
        "test",
        "test_double",
        "network",
        "local",
        "case_sample",
    ] {
        assert!(!words.iter().any(|word| word == excluded));
    }
}
