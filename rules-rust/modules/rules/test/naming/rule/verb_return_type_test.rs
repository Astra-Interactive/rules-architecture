use crate::naming::rule::VerbReturnType;
use crate::test::declaration::util::assert_code_findings;
use crate::test::declaration::util::assert_code_fixture;

#[test]
fn given_persistent_code_fixtures_when_checked_then_match_exact_anchors() {
    assert_code_fixture(&VerbReturnType, "VerbReturnType", "bad");
    assert_code_fixture(&VerbReturnType, "VerbReturnType", "good");
}

#[test]
fn given_create_and_parse_returning_plain_values_when_checked_then_reports_both() {
    assert_code_findings(
        &VerbReturnType,
        "VerbReturnType",
        "fn create_order() -> u32 { 1 }\nfn parse_order(raw: &str) { }\nfn create_cart() -> Result<u32, ()> { Ok(1) }\nfn parse_cart(raw: &str) -> Result<u32, ()> { Ok(1) }",
        &[1, 2],
    );
}

#[test]
fn given_find_without_option_when_checked_then_reports_it_and_accepts_option_forms() {
    assert_code_findings(
        &VerbReturnType,
        "VerbReturnType",
        "fn find_all() -> Vec<u32> { Vec::new() }\nfn find_one() -> Result<u32, ()> { Ok(1) }\nfn find_flag() -> bool { true }\nfn find_first() -> Option<u32> { None }\nfn find_stored() -> Result<Option<u32>, ()> { Ok(None) }\nasync fn find_remote() -> Option<u32> { None }",
        &[1, 2, 3],
    );
}

#[test]
fn given_predicate_verbs_when_not_bool_then_reports_each_including_a_fallible_predicate() {
    assert_code_findings(
        &VerbReturnType,
        "VerbReturnType",
        "fn is_open() -> u32 { 1 }\nfn has_item() -> Option<bool> { None }\nfn can_pay() { }\nfn should_retry() -> Result<bool, ()> { Ok(true) }\nfn is_closed() -> bool { true }\nasync fn has_rows() -> bool { true }\nfn island() { }\nfn finder() -> u32 { 1 }",
        &[1, 2, 3, 4],
    );
}

#[test]
fn given_result_through_alias_or_foreign_path_when_checked_then_resolves_the_identity() {
    assert_code_findings(
        &VerbReturnType,
        "VerbReturnType",
        "use std::io::Result;\nfn parse_file() -> Result<u8> { Ok(1) }\nmod outcome {\n    pub type Outcome = Result<u8, ()>;\n    pub fn parse_text() -> Outcome { Ok(1) }\n}",
        &[],
    );
    assert_code_findings(
        &VerbReturnType,
        "VerbReturnType",
        "mod model { pub struct Result; }\nuse crate::model::Result;\nfn parse_value() -> Result { Result }",
        &[3],
    );
}

#[test]
fn given_future_return_types_when_checked_then_the_output_decides() {
    assert_code_findings(
        &VerbReturnType,
        "VerbReturnType",
        "fn find_task() -> impl Future<Output = Option<u32>> { async { None } }\nfn parse_task() -> Pin<Box<dyn Future<Output = Result<u8, ()>>>> { todo!() }\nfn find_boxed() -> BoxFuture<'static, Option<u32>> { todo!() }\nfn create_task() -> impl Future<Output = u32> { async { 1 } }\nfn is_task() -> Pin<Box<dyn Future<Output = u32>>> { todo!() }",
        &[4, 5],
    );
}

#[test]
fn given_trait_impls_tests_and_test_trees_when_checked_then_keeps_exempt_functions() {
    assert_code_findings(
        &VerbReturnType,
        "VerbReturnType",
        "struct Row;\nimpl Reader for Row {\n    fn find_row(&self) -> u32 { 1 }\n    fn is_ready(&self) -> u32 { 1 }\n}\n#[test]\nfn create_in_test() -> u32 { 1 }\n#[tokio::test]\nasync fn parse_in_test() {}\n#[cfg(test)]\nfn create_for_test() -> u32 { 1 }\n#[cfg(test)]\nmod tests {\n    fn find_in_tests() -> u32 { 1 }\n}\nmod test {\n    fn is_in_test_tree() -> u32 { 1 }\n}\nmod fixture {\n    fn create_in_fixture() -> u32 { 1 }\n}",
        &[],
    );
}

#[test]
fn given_trait_declarations_and_inherent_methods_when_checked_then_reports_their_signatures() {
    assert_code_findings(
        &VerbReturnType,
        "VerbReturnType",
        "trait Reader {\n    fn find_row(&self) -> u32;\n    fn is_ready(&self) -> bool { true }\n    fn parse_row(&self) -> u32 { 1 }\n}\nstruct Cart;\nimpl Cart {\n    fn create_line() -> u32 { 1 }\n    fn is_empty(&self) -> bool { true }\n}",
        &[2, 4, 8],
    );
}

#[test]
fn given_nested_inline_modules_when_checked_then_reports_inside_them() {
    assert_code_findings(
        &VerbReturnType,
        "VerbReturnType",
        "mod billing {\n    mod util {\n        fn find_plan() -> u8 { 1 }\n    }\n}",
        &[3],
    );
}

#[test]
fn given_factory_or_parser_that_another_rule_reports_when_checked_then_does_not_report_it_twice() {
    assert_code_findings(
        &VerbReturnType,
        "VerbReturnType",
        "mod model { pub struct Value; }\nfn create_value() -> crate::model::Value { crate::model::Value }",
        &[],
    );
    assert_code_findings(
        &VerbReturnType,
        "VerbReturnType",
        "mod model {\n    pub struct Money(u64);\n    impl Money {\n        pub fn new(value: u64) -> Self {\n            assert!(value > 0);\n            Self(value)\n        }\n    }\n}\nfn parse_money(raw: &str) -> crate::model::Money { crate::model::Money::new(1) }",
        &[],
    );
}

#[test]
fn given_associated_function_of_a_model_when_checked_then_leaves_it_to_the_model_rule() {
    assert_code_findings(
        &VerbReturnType,
        "VerbReturnType",
        "mod model {\n    pub struct Value;\n    impl Value {\n        pub fn parse_text(raw: &str) -> Self { Value }\n        pub fn is_valid(&self) -> u8 { 1 }\n    }\n}",
        &[5],
    );
}

#[test]
fn given_field_accessor_named_with_a_verb_when_checked_then_keeps_its_name_and_type() {
    assert_code_findings(
        &VerbReturnType,
        "VerbReturnType",
        "struct Flags { is_default: Option<bool>, find_hint: u32 }\nimpl Flags {\n    fn is_default(&self) -> Option<bool> { self.is_default }\n    fn find_hint(&self) -> u32 { self.find_hint }\n    fn has_hint(&self) -> u32 { self.find_hint }\n}",
        &[5],
    );
}
