use crate::check::api::Rule;
use crate::module::rule::ModelContainsFunctions;
use crate::test::declaration::util::FindingMessage;
use crate::test::declaration::util::assert_code_fixture;
use crate::test::declaration::util::list_finding_messages;
use crate::test::declaration::util::read_code_context;
use crate::test::module::util::{assert_placement_findings, read_placement_context};

#[test]
fn given_cfg_disjoint_impls_when_checked_then_counts_only_coexisting_impls_and_invariants() {
    let context = read_code_context(
        "mod model {\nstruct Value { value: u64 }\n#[cfg(feature = \"checked\")] impl Value { fn new(value: u64) -> Self { Self::try_from(value).expect(\"valid\") } fn value(&self) -> u64 { self.value } }\n#[cfg(feature = \"checked\")] impl TryFrom<u64> for Value { type Error = (); fn try_from(value: u64) -> Result<Self, ()> { Ok(Self { value }) } }\n#[cfg(not(feature = \"checked\"))] impl Value { const LIMIT: u64 = 1; }\n}",
    );
    assert_placement_findings(
        &ModelContainsFunctions,
        "ModelContainsFunctions",
        &context,
        &[],
    );
    let context = read_code_context(
        "mod model {\nstruct Value { value: u64 }\n#[cfg(feature = \"checked\")] impl Value { fn new(value: u64) -> Self { Self::try_from(value).expect(\"valid\") } }\n#[cfg(feature = \"checked\")] impl TryFrom<u64> for Value { type Error = (); fn try_from(value: u64) -> Result<Self, ()> { Ok(Self { value }) } }\n#[cfg(not(feature = \"checked\"))] impl Value { fn value(&self) -> u64 { self.value } }\n}",
    );
    assert_placement_findings(
        &ModelContainsFunctions,
        "ModelContainsFunctions",
        &context,
        &[("src/lib.rs", 5, "Node")],
    );
}

#[test]
fn given_rule_in_util_file_and_trait_impl_in_model_file_when_checked_then_preserves_five_exception()
{
    let context = read_placement_context(&[
        (
            "src/lib.rs",
            "mod model { pub(crate) use value::Value; mod value; } mod util { mod value_ext; }",
        ),
        (
            "src/model/value.rs",
            "pub(crate) struct Value; impl std::fmt::Display for Value {}",
        ),
        (
            "src/util/value_ext.rs",
            "type Alias = crate::model::Value; impl Alias { fn compute(&self) -> u64 { 1 } }",
        ),
    ]);
    assert_placement_findings(
        &ModelContainsFunctions,
        "ModelContainsFunctions",
        &context,
        &[],
    );
}

#[test]
fn given_accessor_adapting_its_field_by_a_borrow_method_when_checked_then_only_the_rule_reports() {
    let context = read_code_context(
        "mod model {\nstruct CustomerNote(Option<String>);\nimpl CustomerNote {\nfn new(value: Option<String>) -> Self { Self::try_from(value).expect(\"valid\") }\nfn value(&self) -> Option<&str> { self.0.as_deref() }\nfn label(&self) -> String { self.0.clone().unwrap_or_default() }\n}\nimpl TryFrom<Option<String>> for CustomerNote { type Error = (); fn try_from(value: Option<String>) -> Result<Self, ()> { Ok(Self(value)) } }\n}",
    );
    assert_placement_findings(
        &ModelContainsFunctions,
        "ModelContainsFunctions",
        &context,
        &[("src/lib.rs", 6, "Node")],
    );
}

#[test]
fn given_persistent_placement_cases_when_checked_then_match_exact_node_anchors() {
    assert_code_fixture(&ModelContainsFunctions, "ModelContainsFunctions", "bad");
    assert_code_fixture(&ModelContainsFunctions, "ModelContainsFunctions", "good");
}

#[test]
fn given_type_with_try_from_in_its_file_when_checked_then_new_through_try_from_and_accessors_are_allowed()
 {
    let context = read_code_context(
        "mod model {\nstruct Money(i64);\nimpl Money { fn new(cents: i64) -> Self { Self::try_from(cents).unwrap_or_else(|_| panic!(\"negative\")) } fn cents(&self) -> i64 { self.0 } }\nimpl TryFrom<i64> for Money { type Error = (); fn try_from(cents: i64) -> Result<Self, ()> { Ok(Self(cents)) } }\nstruct Level(u8);\nimpl Level { fn new(value: u8) -> Self { Self::try_from(value).expect(\"valid\") } fn value(&self) -> u8 { self.0 } }\nimpl std::convert::TryFrom<u8> for Level { type Error = (); fn try_from(value: u8) -> Result<Self, ()> { Ok(Self(value)) } }\n}",
    );
    assert_placement_findings(
        &ModelContainsFunctions,
        "ModelContainsFunctions",
        &context,
        &[],
    );
}

#[test]
fn given_asserting_new_in_a_type_with_try_from_when_checked_then_only_new_is_reported_with_the_try_from_message()
 {
    let context = read_code_context(
        "mod model {\nstruct Money(i64);\nimpl Money { fn new(cents: i64) -> Self { assert!(cents >= 0); Self(cents) } fn cents(&self) -> i64 { self.0 } }\nimpl TryFrom<i64> for Money { type Error = (); fn try_from(cents: i64) -> Result<Self, ()> { Ok(Self(cents)) } }\n}",
    );
    assert_eq!(
        vec![FindingMessage {
            line: 3,
            message: "A model's new is try_from plus a panic, never a second copy of the check: the check is impl TryFrom<Raw> for the type (domain-shape.rs.md, Invariants)".to_owned(),
        }],
        list_finding_messages(&ModelContainsFunctions.check(&context))
    );
}

#[test]
fn given_every_assert_family_macro_in_new_when_checked_then_each_new_is_reported() {
    let context = read_code_context(
        "mod model {\nstruct Even(i64); impl TryFrom<i64> for Even { type Error = (); fn try_from(value: i64) -> Result<Self, ()> { Ok(Self(value)) } }\nimpl Even { fn new(value: i64) -> Self { assert_eq!(value % 2, 0); Self(value) } }\nstruct Positive(i64); impl TryFrom<i64> for Positive { type Error = (); fn try_from(value: i64) -> Result<Self, ()> { Ok(Self(value)) } }\nimpl Positive { fn new(value: i64) -> Self { debug_assert!(value > 0); Self(value) } }\nstruct Small(i64); impl TryFrom<i64> for Small { type Error = (); fn try_from(value: i64) -> Result<Self, ()> { Ok(Self(value)) } }\nimpl Small { fn new(value: i64) -> Self { std::assert!(value < 10); Self(value) } }\nstruct Distinct(i64); impl TryFrom<i64> for Distinct { type Error = (); fn try_from(value: i64) -> Result<Self, ()> { Ok(Self(value)) } }\nimpl Distinct { fn new(value: i64) -> Self { assert_ne!(value, 0); Self(value) } }\n}",
    );
    assert_placement_findings(
        &ModelContainsFunctions,
        "ModelContainsFunctions",
        &context,
        &[
            ("src/lib.rs", 3, "Node"),
            ("src/lib.rs", 5, "Node"),
            ("src/lib.rs", 7, "Node"),
            ("src/lib.rs", 9, "Node"),
        ],
    );
}

#[test]
fn given_asserting_new_and_accessors_without_try_from_when_checked_then_new_and_accessor_are_reported()
 {
    let context = read_code_context(
        "mod model {\nstruct Value { field: u64 }\nimpl Value {\nfn new(field: u64) -> Self { assert!(field > 0); Self { field } }\nfn field(&self) -> u64 { self.field }\nconst LIMIT: u64 = 1;\n}\n}",
    );
    assert_placement_findings(
        &ModelContainsFunctions,
        "ModelContainsFunctions",
        &context,
        &[("src/lib.rs", 4, "Node"), ("src/lib.rs", 5, "Node")],
    );
}

#[test]
fn given_new_and_accessor_without_assert_or_try_from_in_the_file_when_checked_then_each_is_reported()
 {
    let context = read_placement_context(&[
        (
            "src/lib.rs",
            "mod model { pub(crate) use money::Money; mod money; mod money_conversion; }",
        ),
        (
            "src/model/money.rs",
            "pub(crate) struct Money(i64);\nimpl Money {\npub(crate) fn new(cents: i64) -> Self { Self(cents) }\npub(crate) fn cents(&self) -> i64 { self.0 }\n}",
        ),
        (
            "src/model/money_conversion.rs",
            "use crate::model::Money;\nimpl TryFrom<i64> for Money { type Error = (); fn try_from(cents: i64) -> Result<Self, ()> { Ok(Self(cents)) } }",
        ),
    ]);
    assert_placement_findings(
        &ModelContainsFunctions,
        "ModelContainsFunctions",
        &context,
        &[
            ("src/model/money.rs", 3, "Node"),
            ("src/model/money.rs", 4, "Node"),
        ],
    );
}

#[test]
fn given_other_function_in_the_inherent_impl_of_a_try_from_type_when_checked_then_it_is_reported() {
    let context = read_code_context(
        "mod model {\nstruct Money(i64);\nimpl Money {\nfn cents(&self) -> i64 { self.0 }\nfn is_zero(&self) -> bool { self.0 == 0 }\nfn from_text(text: &str) -> Self { Self(0) }\n}\nimpl TryFrom<i64> for Money { type Error = (); fn try_from(cents: i64) -> Result<Self, ()> { Ok(Self(cents)) } }\n}",
    );
    assert_placement_findings(
        &ModelContainsFunctions,
        "ModelContainsFunctions",
        &context,
        &[("src/lib.rs", 5, "Node"), ("src/lib.rs", 6, "Node")],
    );
}

#[test]
fn given_try_from_fixtures_when_checked_then_match_exact_node_anchors() {
    assert_code_fixture(
        &ModelContainsFunctions,
        "ModelContainsFunctions",
        "try-from-bad",
    );
    assert_code_fixture(
        &ModelContainsFunctions,
        "ModelContainsFunctions",
        "try-from-good",
    );
}

#[test]
fn given_asserting_new_fixture_when_checked_then_matches_exact_node_anchors() {
    assert_code_fixture(
        &ModelContainsFunctions,
        "ModelContainsFunctions",
        "try-from-assert-bad",
    );
}

#[test]
fn given_trait_impl_of_a_project_trait_with_a_rule_method_when_checked_then_each_method_is_reported()
 {
    let context = read_code_context(
        "mod api { pub trait Rules { fn exceeds(&self, limit: &crate::model::Rate) -> Self; fn is_zero(&self) -> bool; fn limit(&self) -> Option<u8>; fn describe(&self) -> String; } }\nmod model {\nstruct Money(i64);\nstruct Rate(i64);\nimpl crate::api::Rules for Money {\nfn exceeds(&self, limit: &Rate) -> Self { todo!() }\nfn is_zero(&self) -> bool { self.0 == 0 }\nfn limit(&self) -> Option<u8> { None }\nfn describe(&self) -> String { String::new() }\n}\n}",
    );
    assert_placement_findings(
        &ModelContainsFunctions,
        "ModelContainsFunctions",
        &context,
        &[
            ("src/lib.rs", 6, "Node"),
            ("src/lib.rs", 7, "Node"),
            ("src/lib.rs", 8, "Node"),
        ],
    );
}

#[test]
fn given_rule_method_of_a_project_trait_when_checked_then_the_message_sends_it_to_util() {
    let context = read_code_context(
        "mod api { pub trait Rules { fn is_zero(&self) -> bool; } }\nmod model {\nstruct Money(i64);\nimpl crate::api::Rules for Money {\nfn is_zero(&self) -> bool { self.0 == 0 }\n}\n}",
    );
    assert_eq!(
        vec![FindingMessage {
            line: 5,
            message: "A method of a project trait that takes another model type or returns a decision is a rule and lives in util (domain-shape.rs.md, Model shape)".to_owned(),
        }],
        list_finding_messages(&ModelContainsFunctions.check(&context))
    );
}

#[test]
fn given_library_trait_or_non_rule_methods_when_checked_then_trait_impls_stay_in_the_model_file() {
    let context = read_code_context(
        "mod api { pub trait Describe { fn describe(&self) -> String; fn merge(self, other: crate::model::Money) -> crate::model::Money; fn label(&self, id: &crate::model::MoneyId) -> String; } pub trait Decide { fn is_zero(&self) -> bool; } }\nmod model {\nstruct Money(i64);\nstruct MoneyId(u64);\nimpl std::fmt::Display for Money { fn fmt(&self, formatter: &mut std::fmt::Formatter<'_>) -> std::fmt::Result { Ok(()) } }\nimpl PartialOrd for Money { fn partial_cmp(&self, other: &Money) -> Option<std::cmp::Ordering> { None } }\nimpl crate::api::Describe for Money {\nfn describe(&self) -> String { String::new() }\nfn merge(self, other: Money) -> Money { self }\nfn label(&self, id: &MoneyId) -> String { String::new() }\n}\n}\nmod util {\nimpl crate::api::Decide for crate::model::Money { fn is_zero(&self) -> bool { true } }\n}",
    );
    assert_placement_findings(
        &ModelContainsFunctions,
        "ModelContainsFunctions",
        &context,
        &[],
    );
}

#[test]
fn given_trait_impl_fixtures_when_checked_then_match_exact_node_anchors() {
    assert_code_fixture(
        &ModelContainsFunctions,
        "ModelContainsFunctions",
        "trait-impl-bad",
    );
    assert_code_fixture(
        &ModelContainsFunctions,
        "ModelContainsFunctions",
        "trait-impl-good",
    );
}
