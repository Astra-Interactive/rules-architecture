use crate::check::api::Rule;
use crate::config::model::Role;
use crate::module::rule::ContractUnitShape;
use crate::test::module::util::read_shape_context;

#[test]
fn given_phase3_role_fixtures_when_checked_then_exact_wrong_sites_report_and_correct_roles_pass() {
    let context =
        crate::test::check::usecase::read_case_context("ContractUnitShape", "fail-phase3-role");
    let mut actual: Vec<String> = ContractUnitShape
        .check(&context)
        .iter()
        .map(|finding| {
            format!(
                "{}:{} {}",
                finding.finding.location.path,
                finding.finding.location.line.unwrap_or(0),
                finding.finding.subject
            )
        })
        .collect();
    actual.sort();
    assert_eq!(
        actual,
        [
            "modules/contract/src/model/invoice.rs:1 case_contract::model::Invoice",
            "modules/contract/src/model/invoice.rs:2 case_contract::model::compute_value"
        ]
    );
    let context =
        crate::test::check::usecase::read_case_context("ContractUnitShape", "pass-phase3-role");
    assert!(ContractUnitShape.check(&context).is_empty());
}

#[test]
fn given_wire_types_and_function_bodies_when_checked_then_derives_and_data_only_contract_are_enforced()
 {
    let mut context = read_shape_context(
        "mod model { #[derive(serde::Serialize, serde::Deserialize)] struct Invoice; struct MissingWire; const ROUTE: &str = \"invoice\"; fn compute_value() {} trait Contract { fn invoke(&self) {} } }",
        &[],
    );
    assert!(ContractUnitShape.check(&context).is_empty());
    context.project_config.crates[0].role = Some(Role::Api);
    assert!(ContractUnitShape.check(&context).is_empty());
    context.workspace.members[0].directory = "modules/wire/contract".to_owned();
    let mut subjects: Vec<String> = ContractUnitShape
        .check(&context)
        .iter()
        .map(|finding| finding.finding.subject.clone())
        .collect();
    subjects.sort();
    assert_eq!(
        subjects,
        [
            "case_sample::model::Contract",
            "case_sample::model::MissingWire",
            "case_sample::model::compute_value"
        ]
    );
    let mut context = read_shape_context(
        "mod model { #[derive(serde::Serialize, serde::Deserialize)] struct Invoice; const ROUTE: &str = \"invoice\"; }",
        &[],
    );
    context.project_config.crates[0].role = Some(Role::Api);
    context.workspace.members[0].directory = "modules/wire/contract".to_owned();
    assert!(ContractUnitShape.check(&context).is_empty());
}

#[test]
fn given_abstract_trait_in_contract_crate_when_checked_then_the_trait_is_reported() {
    let mut context = read_shape_context(
        "mod model { #[derive(serde::Serialize, serde::Deserialize)] struct Invoice; trait Contract { fn invoke(&self); } }",
        &[],
    );
    context.project_config.crates[0].role = Some(Role::Api);
    context.workspace.members[0].directory = "modules/wire/contract".to_owned();
    let findings = ContractUnitShape.check(&context);
    let subjects: Vec<_> = findings
        .iter()
        .map(|finding| finding.finding.subject.as_str())
        .collect();
    assert_eq!(subjects, ["case_sample::model::Contract"], "{findings:?}");
}

#[test]
fn given_non_serde_derives_in_contract_crate_when_checked_then_the_wire_type_is_reported() {
    let mut context = read_shape_context(
        "mod model { #[derive(serde::Serialize, serde::Deserialize)] struct Invoice; #[derive(rkyv::Archive, rkyv::Serialize, rkyv::Deserialize)] struct InvoiceDto { id: u64 } }",
        &[],
    );
    context.project_config.crates[0].role = Some(Role::Api);
    context.workspace.members[0].directory = "modules/wire/contract".to_owned();
    let findings = ContractUnitShape.check(&context);
    let subjects: Vec<_> = findings
        .iter()
        .map(|finding| finding.finding.subject.as_str())
        .collect();
    assert_eq!(subjects, ["case_sample::model::InvoiceDto"], "{findings:?}");
}

#[test]
fn given_alias_union_and_static_in_contract_crate_when_checked_then_each_is_reported() {
    let mut context = read_shape_context(
        "mod model { #[derive(serde::Serialize, serde::Deserialize)] struct Invoice; pub type WireHook = Box<dyn Fn(u32) -> u32 + Send>; pub union RawWire { pub bits: u32, pub value: f32 } pub static SEQUENCE: u32 = 0; pub const INVOICE_ROUTE: &str = \"/invoice\"; }",
        &[],
    );
    context.project_config.crates[0].role = Some(Role::Api);
    context.workspace.members[0].directory = "modules/wire/contract".to_owned();
    let findings = ContractUnitShape.check(&context);
    let subjects: Vec<_> = findings
        .iter()
        .map(|finding| finding.finding.subject.as_str())
        .collect();
    assert_eq!(
        subjects,
        [
            "case_sample::model::WireHook",
            "case_sample::model::RawWire",
            "case_sample::model::SEQUENCE",
        ],
        "{findings:?}"
    );
}
