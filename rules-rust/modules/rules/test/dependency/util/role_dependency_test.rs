use crate::check::api::Rule;
use crate::check::model::RuleContext;
use crate::config::model::Role;
use crate::dependency::rule::UnitDependency;
use crate::test::check::usecase::read_case_context;
use crate::workspace::model::{Dependency, DependencyKind};

#[derive(Clone, Copy, Debug, PartialEq, Eq)]
struct RoleShape {
    role: Role,
    platform: bool,
    host: bool,
    ui_core: bool,
}

const ENTRY_POINT: RoleShape = RoleShape {
    role: Role::EntryPoint,
    platform: false,
    host: false,
    ui_core: false,
};
const API: RoleShape = RoleShape {
    role: Role::Api,
    platform: false,
    host: false,
    ui_core: false,
};
const IMPL_PLAIN: RoleShape = RoleShape {
    role: Role::Impl,
    platform: false,
    host: false,
    ui_core: false,
};
const IMPL_PLATFORM: RoleShape = RoleShape {
    role: Role::Impl,
    platform: true,
    host: false,
    ui_core: false,
};
const TECHNOLOGY: RoleShape = RoleShape {
    role: Role::Technology,
    platform: false,
    host: false,
    ui_core: false,
};
const UI_LOCAL: RoleShape = RoleShape {
    role: Role::Ui,
    platform: false,
    host: false,
    ui_core: false,
};
const UI_HOST: RoleShape = RoleShape {
    role: Role::Ui,
    platform: false,
    host: true,
    ui_core: false,
};
const CORE_PLAIN: RoleShape = RoleShape {
    role: Role::Core,
    platform: false,
    host: false,
    ui_core: false,
};
const CORE_PLATFORM: RoleShape = RoleShape {
    role: Role::Core,
    platform: true,
    host: false,
    ui_core: false,
};
const CORE_UI: RoleShape = RoleShape {
    role: Role::Core,
    platform: false,
    host: false,
    ui_core: true,
};
const PROC_MACRO: RoleShape = RoleShape {
    role: Role::ProcMacro,
    platform: false,
    host: false,
    ui_core: false,
};

const ALL_SHAPES: [RoleShape; 11] = [
    ENTRY_POINT,
    API,
    IMPL_PLAIN,
    IMPL_PLATFORM,
    TECHNOLOGY,
    UI_LOCAL,
    UI_HOST,
    CORE_PLAIN,
    CORE_PLATFORM,
    CORE_UI,
    PROC_MACRO,
];

const SHAPE_ROWS: &[(RoleShape, &[RoleShape])] = &[
    (
        ENTRY_POINT,
        &[
            API,
            IMPL_PLAIN,
            IMPL_PLATFORM,
            TECHNOLOGY,
            UI_LOCAL,
            UI_HOST,
            CORE_PLAIN,
            CORE_PLATFORM,
            CORE_UI,
            PROC_MACRO,
        ],
    ),
    (API, &[API, CORE_PLAIN, PROC_MACRO]),
    (TECHNOLOGY, &[API, CORE_PLAIN, PROC_MACRO]),
    (IMPL_PLAIN, &[API, CORE_PLAIN, PROC_MACRO]),
    (IMPL_PLATFORM, &[API, CORE_PLAIN, CORE_PLATFORM, PROC_MACRO]),
    (
        UI_LOCAL,
        &[
            API,
            IMPL_PLAIN,
            IMPL_PLATFORM,
            CORE_PLAIN,
            CORE_PLATFORM,
            CORE_UI,
            PROC_MACRO,
        ],
    ),
    (
        UI_HOST,
        &[
            API,
            IMPL_PLAIN,
            IMPL_PLATFORM,
            UI_LOCAL,
            UI_HOST,
            CORE_PLAIN,
            CORE_PLATFORM,
            CORE_UI,
            PROC_MACRO,
        ],
    ),
    (CORE_PLAIN, &[CORE_PLAIN, PROC_MACRO]),
    (CORE_UI, &[CORE_PLAIN, CORE_UI, PROC_MACRO]),
    (CORE_PLATFORM, &[CORE_PLAIN, CORE_PLATFORM, PROC_MACRO]),
    (PROC_MACRO, &[]),
];

fn read_shape_role_context(from: RoleShape, to: RoleShape, kind: DependencyKind) -> RuleContext {
    let mut context = read_role_context(from.role, to.role, kind);
    context.project_config.crates[0].platform = from.platform;
    context.project_config.crates[0].host = from.host;
    context.project_config.crates[1].platform = to.platform;
    context.project_config.crates[1].host = to.host;
    if from.ui_core {
        context.workspace.members[0].directory = "modules/core/ui".to_owned();
        context.workspace.members[0].manifest.path = "modules/core/ui/Cargo.toml".to_owned();
    }
    if to.ui_core {
        context.workspace.members[1].directory = "modules/core/ui/kit".to_owned();
        context.workspace.members[1].manifest.path = "modules/core/ui/kit/Cargo.toml".to_owned();
        context.workspace.members[0].dependencies[0].path = Some("modules/core/ui/kit".to_owned());
    }
    context
}

fn read_feature_context(table: &str, dependency: &str) -> RuleContext {
    use crate::workspace::api::WorkspaceReader;
    use crate::workspace::cargo::CargoWorkspaceReader;
    use crate::workspace::util::resolve_cargo_path;
    use std::fs;

    let root = tempfile::tempdir().expect("feature workspace");
    fs::write(
        root.path().join("Cargo.toml"),
        "[workspace]\nresolver=\"3\"\nmembers=[\"consumer\",\"provider\"]\n",
    )
    .expect("workspace manifest");
    for name in ["consumer", "provider"] {
        fs::create_dir_all(root.path().join(name).join("src")).expect("member source");
        fs::write(root.path().join(name).join("src/lib.rs"), "").expect("valid source");
    }
    fs::write(root.path().join("provider/Cargo.toml"), "[package]\nname=\"case-provider\"\nedition=\"2024\"\n[features]\ndefault=[\"testing\"]\ntesting=[\"nested\"]\nnested=[\"fake\"]\nfake=[]\nsafe=[]\n").expect("provider manifest");
    fs::write(root.path().join("consumer/Cargo.toml"), format!("[package]\nname=\"case-consumer\"\nedition=\"2024\"\n[{table}]\nrenamed={{package=\"case-provider\",path=\"../provider\"{dependency}}}\n")).expect("consumer manifest");
    let mut context = read_role_context(Role::Api, Role::Api, DependencyKind::Normal);
    context.workspace = CargoWorkspaceReader::new(resolve_cargo_path())
        .read_workspace(root.path())
        .expect("Cargo-valid feature graph");
    context
}

#[test]
fn given_provider_feature_aliases_and_defaults_when_checked_then_fake_activation_is_production_only()
 {
    for (table, dependency, forbidden) in [
        (
            "dependencies",
            ",default-features=false,features=[\"testing\"]",
            true,
        ),
        ("dependencies", "", true),
        ("dependencies", ",default-features=false", false),
        (
            "dependencies",
            ",default-features=false,features=[\"safe\"]",
            false,
        ),
        ("dev-dependencies", ",features=[\"testing\"]", false),
        (
            "build-dependencies",
            ",default-features=false,features=[\"testing\"]",
            true,
        ),
    ] {
        let context = read_feature_context(table, dependency);
        let findings = UnitDependency.check(&context);
        assert_eq!(forbidden, !findings.is_empty(), "{table} {dependency}");
        if let Some(finding) = findings.first() {
            assert_eq!("UnitDependency", finding.finding.rule_id.0);
            assert_eq!("consumer/Cargo.toml", finding.finding.location.path);
            assert_eq!(Some(5), finding.finding.location.line);
            assert_eq!("case-consumer -> case-provider", finding.finding.subject);
        }
    }
}

pub(crate) fn read_role_context(from: Role, to: Role, kind: DependencyKind) -> RuleContext {
    let mut context = read_case_context("RootFileShape", "pass-tree");
    context.indexes.clear();
    let mut provider = context.workspace.members[0].clone();
    provider.name = "case-provider".to_owned();
    provider.directory = "modules/billing/provider".to_owned();
    provider.manifest.path = "modules/billing/provider/Cargo.toml".to_owned();
    provider.dependencies.clear();
    context.workspace.members[0].name = "case-consumer".to_owned();
    context.workspace.members[0].directory = "modules/billing/consumer".to_owned();
    context.workspace.members[0].manifest.path = "modules/billing/consumer/Cargo.toml".to_owned();
    context.workspace.members[0].dependencies = vec![Dependency {
        name: provider.name.clone(),
        code_name: "case_provider".to_owned(),
        path: Some(provider.directory.clone()),
        kind,
        features: Vec::new(),
        is_target_specific: false,
        line: Some(12),
    }];
    context.workspace.members.push(provider);
    let mut provider_config = context.project_config.crates[0].clone();
    provider_config.name = "case-provider".to_owned();
    provider_config.role = Some(to);
    provider_config.platform = false;
    provider_config.host = false;
    context.project_config.crates[0].name = "case-consumer".to_owned();
    context.project_config.crates[0].role = Some(from);
    context.project_config.crates[0].platform = false;
    context.project_config.crates[0].host = false;
    context.project_config.crates.push(provider_config);
    context
}

#[test]
fn given_persistent_role_rows_when_checked_then_each_forbidden_edge_and_allowed_edge_matches() {
    for role in [
        "entry-point",
        "api",
        "impl",
        "ui",
        "technology",
        "core",
        "proc-macro",
    ] {
        let fail = read_case_context("UnitDependency", &format!("fail-role-{role}"));
        let findings = UnitDependency.check(&fail);
        assert_eq!(findings.len(), 1, "{role}");
        assert_eq!(
            findings[0].finding.subject,
            "case-billing-consumer -> case-billing-provider"
        );
        assert_eq!(
            findings[0].finding.location.path,
            "modules/billing/consumer/Cargo.toml"
        );
        assert_eq!(findings[0].finding.location.line, Some(12));
        let pass = read_case_context("UnitDependency", &format!("pass-role-{role}"));
        assert!(UnitDependency.check(&pass).is_empty(), "{role}");
    }
}

fn read_single_message(context: &RuleContext) -> String {
    let findings = UnitDependency.check(context);
    assert_eq!(1, findings.len(), "{findings:?}");
    findings[0].finding.message.clone()
}

#[test]
fn given_edge_the_dependent_row_does_not_list_when_checked_then_the_message_names_both_roles_and_the_row()
 {
    let context = read_role_context(Role::Impl, Role::Impl, DependencyKind::Normal);
    assert_eq!(
        "case-consumer (impl) may not depend on case-provider (impl): an impl crate depends on api and non-platform, non-ui core crates (unit-dependencies.md, Between units)",
        read_single_message(&context)
    );
}

#[test]
fn given_edge_that_fails_a_row_condition_when_checked_then_the_message_names_the_condition() {
    let context = read_role_context(Role::Ui, Role::Ui, DependencyKind::Normal);
    assert_eq!(
        "case-consumer (ui) may not depend on case-provider (ui): a ui crate depends on another ui crate only with host = true (unit-dependencies.md, Between units)",
        read_single_message(&context)
    );
    let mut context = read_role_context(Role::Ui, Role::Impl, DependencyKind::Normal);
    context.workspace.members[1].directory = "modules/other/implementation".to_owned();
    context.workspace.members[0].dependencies[0].path =
        Some("modules/other/implementation".to_owned());
    assert_eq!(
        "case-consumer (ui) may not depend on case-provider (impl): a ui crate depends on an impl crate only when it is a sibling, in the same parent directory (unit-dependencies.md, Between units)",
        read_single_message(&context)
    );
}

#[test]
fn given_proc_macro_dependent_when_checked_then_the_message_says_it_depends_on_no_crate() {
    let context = read_role_context(Role::ProcMacro, Role::Api, DependencyKind::Normal);
    assert_eq!(
        "case-consumer (proc-macro) depends on no crate of the project",
        read_single_message(&context)
    );
}

#[test]
fn given_dependent_without_a_detected_role_when_checked_then_the_message_asks_for_the_declaration()
{
    let mut context = read_role_context(Role::Impl, Role::Api, DependencyKind::Normal);
    context.project_config.crates[0].role = None;
    assert_eq!(
        "case-consumer has no role the linter detects: declare its role (README, Roles)",
        read_single_message(&context)
    );
}

#[test]
fn given_fake_feature_outside_dev_dependencies_when_checked_then_the_message_names_the_feature() {
    let mut context = read_role_context(Role::Impl, Role::Api, DependencyKind::Normal);
    context.workspace.members[0].dependencies[0].features = vec!["fake".to_owned()];
    assert_eq!(
        "case-consumer enables the fake feature of case-provider outside [dev-dependencies] (package-layout.rs.md, Tests)",
        read_single_message(&context)
    );
}

#[test]
fn given_dependent_without_a_detected_role_when_it_enables_the_fake_feature_outside_dev_dependencies_then_the_message_names_the_feature()
 {
    let mut context = read_role_context(Role::Impl, Role::Api, DependencyKind::Normal);
    context.project_config.crates[0].role = None;
    context.workspace.members[0].dependencies[0].features = vec!["fake".to_owned()];
    assert_eq!(
        "case-consumer enables the fake feature of case-provider outside [dev-dependencies] (package-layout.rs.md, Tests)",
        read_single_message(&context)
    );
}

#[test]
fn given_allowed_dependency_when_suppressed_then_exact_edge_is_accepted_but_cycle_remains() {
    let mut context = read_role_context(Role::Core, Role::Impl, DependencyKind::Normal);
    context.workspace.members[1].dependencies.push(Dependency {
        name: "case-consumer".to_owned(),
        code_name: "case_consumer".to_owned(),
        path: Some("modules/billing/consumer".to_owned()),
        kind: DependencyKind::Development,
        features: Vec::new(),
        is_target_specific: false,
        line: Some(14),
    });
    context
        .project_config
        .allowed_dependencies
        .push(crate::config::model::AllowedDependency {
            from_crate: "case-consumer".to_owned(),
            to_crate: "case-provider".to_owned(),
            reason: "suspected false positive, reported as #42".to_owned(),
            path: "modules/billing/consumer/Cargo.toml".to_owned(),
            line: 20,
        });
    let outcome = crate::suppression::util::apply_suppressions(
        UnitDependency.check(&context),
        crate::suppression::model::ValidatedExpectations {
            slots: Vec::new(),
            findings: Vec::new(),
        },
        &context.project_config,
        &crate::suppression::model::RuleActivity {
            active_rules: std::collections::BTreeSet::from(["UnitDependency".to_owned()]),
            is_platform_words_empty: true,
        },
    );
    assert!(outcome.violations.is_empty());
    assert_eq!(outcome.accepted.len(), 1);
    assert_eq!(outcome.accepted[0].location.line, Some(20));
    assert_eq!(
        crate::dependency::rule::UnitDependencyCycle
            .check(&context)
            .len(),
        1
    );
}

#[test]
fn given_every_production_role_pair_when_checked_then_exact_seven_role_matrix_is_enforced() {
    for (from, allowed) in SHAPE_ROWS {
        for to in ALL_SHAPES {
            for kind in [DependencyKind::Normal, DependencyKind::Build] {
                let context = read_shape_role_context(*from, to, kind);
                let findings = UnitDependency.check(&context);
                assert_eq!(
                    findings.is_empty(),
                    allowed.contains(&to),
                    "{from:?} -> {to:?} {kind:?}"
                );
                if let Some(finding) = findings.first() {
                    assert_eq!(finding.finding.subject, "case-consumer -> case-provider");
                    assert_eq!(finding.finding.location.line, Some(12));
                }
            }
        }
    }
}

#[test]
fn given_technology_to_non_sibling_api_and_ui_host_edges_when_checked_then_rules_match_matrix() {
    let mut context = read_role_context(Role::Technology, Role::Api, DependencyKind::Normal);
    context.workspace.members[1].directory = "modules/other/api".to_owned();
    context.workspace.members[0].dependencies[0].path = Some("modules/other/api".to_owned());
    assert!(UnitDependency.check(&context).is_empty());

    let mut context = read_role_context(Role::Ui, Role::Ui, DependencyKind::Normal);
    assert_eq!(UnitDependency.check(&context).len(), 1);
    context.project_config.crates[0].host = true;
    assert!(UnitDependency.check(&context).is_empty());

    let mut context = read_role_context(Role::Ui, Role::Impl, DependencyKind::Normal);
    assert!(UnitDependency.check(&context).is_empty());
    context.workspace.members[1].directory = "modules/other/impl".to_owned();
    context.workspace.members[0].dependencies[0].path = Some("modules/other/impl".to_owned());
    assert_eq!(UnitDependency.check(&context).len(), 1);

    let mut context = read_role_context(Role::Impl, Role::Api, DependencyKind::Development);
    context.workspace.members[0].dependencies[0].features = vec!["fake".to_owned()];
    assert!(UnitDependency.check(&context).is_empty());
    context.workspace.members[0].dependencies[0].kind = DependencyKind::Build;
    assert_eq!(UnitDependency.check(&context).len(), 1);
}

fn read_feature_table_context(feature: &str) -> RuleContext {
    read_feature_line_context(&format!("default=[\"case-provider/{feature}\"]"))
}

fn read_feature_line_context(features: &str) -> RuleContext {
    use crate::workspace::api::WorkspaceReader;
    use crate::workspace::cargo::CargoWorkspaceReader;
    use crate::workspace::util::resolve_cargo_path;
    use std::fs;

    let root = tempfile::tempdir().expect("feature workspace");
    fs::write(
        root.path().join("Cargo.toml"),
        "[workspace]\nresolver=\"3\"\nmembers=[\"consumer\",\"provider\"]\n",
    )
    .expect("workspace manifest");
    for name in ["consumer", "provider"] {
        fs::create_dir_all(root.path().join(name).join("src")).expect("member source");
        fs::write(root.path().join(name).join("src/lib.rs"), "").expect("valid source");
    }
    fs::write(
        root.path().join("provider/Cargo.toml"),
        "[package]\nname=\"case-provider\"\nedition=\"2024\"\n[features]\nfake=[]\nsafe=[]\n",
    )
    .expect("provider manifest");
    fs::write(
        root.path().join("consumer/Cargo.toml"),
        format!(
            "[package]\nname=\"case-consumer\"\nedition=\"2024\"\n[dependencies]\ncase-provider={{path=\"../provider\"}}\n[features]\n{features}\n"
        ),
    )
    .expect("consumer manifest");
    let mut context = read_role_context(Role::Api, Role::Api, DependencyKind::Normal);
    context.workspace = CargoWorkspaceReader::new(resolve_cargo_path())
        .read_workspace(root.path())
        .expect("Cargo-valid feature graph");
    context
}

#[test]
fn given_api_unit_when_development_edge_targets_a_foreign_impl_without_fake_then_the_edge_is_reported()
 {
    let mut context = read_role_context(Role::Api, Role::Impl, DependencyKind::Development);
    context.workspace.members[1].directory = "modules/other/implementation".to_owned();
    context.workspace.members[0].dependencies[0].path =
        Some("modules/other/implementation".to_owned());
    let findings = UnitDependency.check(&context);
    assert_eq!(findings.len(), 1);
    assert_eq!(findings[0].finding.rule_id.0, "UnitDependency");
    assert_eq!(
        findings[0].finding.subject,
        "case-consumer -> case-provider"
    );
    assert_eq!(findings[0].finding.location.line, Some(12));
    context.workspace.members[0].dependencies[0].features = vec!["fake".to_owned()];
    let findings = UnitDependency.check(&context);
    assert_eq!(findings.len(), 1);
    assert_eq!(findings[0].finding.location.line, Some(12));
}

#[test]
fn given_dependent_features_table_when_it_enables_the_provider_fake_feature_then_the_edge_is_reported()
 {
    let context = read_feature_table_context("fake");
    let findings = UnitDependency.check(&context);
    assert_eq!(findings.len(), 1);
    assert_eq!(findings[0].finding.rule_id.0, "UnitDependency");
    assert_eq!(findings[0].finding.location.path, "consumer/Cargo.toml");
    assert_eq!(findings[0].finding.location.line, Some(5));
    assert_eq!(
        findings[0].finding.subject,
        "case-consumer -> case-provider"
    );
    let context = read_feature_table_context("safe");
    assert!(UnitDependency.check(&context).is_empty());
}

#[test]
fn given_dependent_feature_other_than_default_forwarding_the_provider_fake_when_nobody_enables_it_then_the_edge_is_not_reported()
 {
    let context = read_feature_line_context("fake-support=[\"case-provider/fake\"]");
    let findings = UnitDependency.check(&context);
    assert!(findings.is_empty(), "{findings:?}");
    let context = read_feature_line_context("fake-support=[\"case-provider/safe\"]");
    assert!(UnitDependency.check(&context).is_empty());
}

fn read_feature_chain_context(outer_table: &str) -> RuleContext {
    use crate::workspace::api::WorkspaceReader;
    use crate::workspace::cargo::CargoWorkspaceReader;
    use crate::workspace::util::resolve_cargo_path;
    use std::fs;

    let root = tempfile::tempdir().expect("feature workspace");
    fs::write(
        root.path().join("Cargo.toml"),
        "[workspace]\nresolver=\"3\"\nmembers=[\"consumer\",\"provider\",\"outer\"]\n",
    )
    .expect("workspace manifest");
    for name in ["consumer", "provider", "outer"] {
        fs::create_dir_all(root.path().join(name).join("src")).expect("member source");
        fs::write(root.path().join(name).join("src/lib.rs"), "").expect("valid source");
    }
    fs::write(
        root.path().join("provider/Cargo.toml"),
        "[package]\nname=\"case-provider\"\nedition=\"2024\"\n[features]\nfake=[]\n",
    )
    .expect("provider manifest");
    fs::write(
        root.path().join("consumer/Cargo.toml"),
        "[package]\nname=\"case-consumer\"\nedition=\"2024\"\n[dependencies]\ncase-provider={path=\"../provider\"}\n[features]\nfake=[\"case-provider/fake\"]\n",
    )
    .expect("consumer manifest");
    fs::write(
        root.path().join("outer/Cargo.toml"),
        format!(
            "[package]\nname=\"case-outer\"\nedition=\"2024\"\n[{outer_table}]\ncase-consumer={{path=\"../consumer\",features=[\"fake\"]}}\n"
        ),
    )
    .expect("outer manifest");
    let mut context = read_role_context(Role::Api, Role::Api, DependencyKind::Normal);
    context.workspace = CargoWorkspaceReader::new(resolve_cargo_path())
        .read_workspace(root.path())
        .expect("Cargo-valid feature graph");
    context
}

#[test]
fn given_forwarding_fake_feature_when_another_crate_enables_it_then_the_edge_is_reported_only_from_dependencies()
 {
    let context = read_feature_chain_context("dependencies");
    let findings = UnitDependency.check(&context);
    let provider_edge: Vec<_> = findings
        .iter()
        .filter(|finding| finding.finding.location.path == "consumer/Cargo.toml")
        .collect();
    assert_eq!(provider_edge.len(), 1, "{findings:?}");
    assert_eq!(provider_edge[0].finding.rule_id.0, "UnitDependency");
    assert_eq!(provider_edge[0].finding.location.line, Some(5));
    assert_eq!(
        provider_edge[0].finding.subject,
        "case-consumer -> case-provider"
    );
    let context = read_feature_chain_context("dev-dependencies");
    let findings = UnitDependency.check(&context);
    assert!(
        findings
            .iter()
            .all(|finding| finding.finding.location.path != "consumer/Cargo.toml"),
        "{findings:?}"
    );
}

#[test]
fn given_every_role_pair_when_the_edge_is_a_development_fake_feature_then_only_row_providers_and_api_pass()
 {
    for (from, allowed) in SHAPE_ROWS {
        for to in ALL_SHAPES {
            let mut context = read_shape_role_context(*from, to, DependencyKind::Development);
            context.workspace.members[0].dependencies[0].features = vec!["fake".to_owned()];
            let findings = UnitDependency.check(&context);
            let holds_fixtures = from.role != Role::ProcMacro && to.role == Role::Api;
            assert_eq!(
                findings.is_empty(),
                allowed.contains(&to) || holds_fixtures,
                "{from:?} -> {to:?}"
            );
            if let Some(finding) = findings.first() {
                assert_eq!(finding.finding.subject, "case-consumer -> case-provider");
                assert_eq!(finding.finding.location.line, Some(12));
            }
        }
    }
}

#[test]
fn given_development_fake_feature_edge_to_api_when_core_row_forbids_it_then_it_passes_only_in_dev_dependencies()
 {
    let mut context = read_role_context(Role::Core, Role::Api, DependencyKind::Development);
    context.workspace.members[0].dependencies[0].features = vec!["fake".to_owned()];
    assert!(UnitDependency.check(&context).is_empty());
    context.workspace.members[0].dependencies[0].kind = DependencyKind::Normal;
    assert_eq!(1, UnitDependency.check(&context).len());
}

#[test]
fn given_dependent_without_a_detected_role_when_it_enables_the_fake_feature_in_dev_dependencies_then_the_missing_role_is_reported()
 {
    let mut context = read_role_context(Role::Impl, Role::Api, DependencyKind::Development);
    context.project_config.crates[0].role = None;
    context.workspace.members[0].dependencies[0].features = vec!["fake".to_owned()];
    assert_eq!(
        "case-consumer has no role the linter detects: declare its role (README, Roles)",
        read_single_message(&context)
    );
}

#[test]
fn given_every_role_pair_when_the_edge_is_a_normal_or_build_fake_feature_then_it_is_reported() {
    for (from, _) in SHAPE_ROWS {
        for to in ALL_SHAPES {
            for kind in [DependencyKind::Normal, DependencyKind::Build] {
                let mut context = read_shape_role_context(*from, to, kind);
                context.workspace.members[0].dependencies[0].features = vec!["fake".to_owned()];
                assert_eq!(
                    1,
                    UnitDependency.check(&context).len(),
                    "{from:?} -> {to:?} {kind:?}"
                );
            }
        }
    }
}

#[test]
fn given_development_fake_feature_edge_the_row_forbids_when_checked_then_the_message_names_the_row_not_the_feature()
 {
    for (from, to, expected) in [
        (
            Role::Api,
            Role::Impl,
            "case-consumer (api) may not depend on case-provider (impl): an api crate depends on api and non-platform, non-ui core crates (unit-dependencies.md, Between units)",
        ),
        (
            Role::Impl,
            Role::Technology,
            "case-consumer (impl) may not depend on case-provider (technology): an impl crate depends on api and non-platform, non-ui core crates (unit-dependencies.md, Between units)",
        ),
        (
            Role::Impl,
            Role::EntryPoint,
            "case-consumer (impl) may not depend on case-provider (entry-point): an impl crate depends on api and non-platform, non-ui core crates (unit-dependencies.md, Between units)",
        ),
        (
            Role::ProcMacro,
            Role::Technology,
            "case-consumer (proc-macro) depends on no crate of the project",
        ),
    ] {
        let mut context = read_role_context(from, to, DependencyKind::Development);
        context.workspace.members[0].dependencies[0].features = vec!["fake".to_owned()];
        assert_eq!(
            expected,
            read_single_message(&context),
            "{from:?} -> {to:?}"
        );
    }
}
