use crate::expression::rule::FunctionSingleIfGuard;
use crate::test::declaration::util::assert_code_findings;
use crate::test::declaration::util::assert_code_fixture;

#[test]
fn given_persistent_code_fixtures_when_checked_then_match_exact_anchors() {
    assert_code_fixture(&FunctionSingleIfGuard, "FunctionSingleIfGuard", "bad");
    assert_code_fixture(&FunctionSingleIfGuard, "FunctionSingleIfGuard", "good");
}

#[test]
fn given_free_function_wrapped_in_one_if_when_checked_then_reports_the_if_line() {
    assert_code_findings(
        &FunctionSingleIfGuard,
        "FunctionSingleIfGuard",
        "fn run() {\n    if ready {\n        first();\n        second();\n    }\n}",
        &[2],
    );
}

#[test]
fn given_if_let_around_two_statements_when_checked_then_reports_the_if_line() {
    assert_code_findings(
        &FunctionSingleIfGuard,
        "FunctionSingleIfGuard",
        "fn run() {\n    if let Some(value) = pending() {\n        first(value);\n        second(value);\n    }\n}",
        &[2],
    );
}

#[test]
fn given_method_trait_default_and_async_bodies_when_wrapped_in_one_if_then_each_reports() {
    assert_code_findings(
        &FunctionSingleIfGuard,
        "FunctionSingleIfGuard",
        "struct Worker;\nimpl Worker {\n    fn work(&self) { if ready { first(); second(); } }\n}\ntrait Job {\n    fn finish(&self) { if ready { first(); second(); } }\n    fn required(&self);\n}\nimpl Job for Worker {\n    fn required(&self) { if ready { first(); second(); } }\n}\nasync fn fetch() { if ready { first(); second(); } }",
        &[3, 6, 10, 12],
    );
}

#[test]
fn given_nested_function_wrapped_in_one_if_when_checked_then_reports_only_the_inner_function() {
    assert_code_findings(
        &FunctionSingleIfGuard,
        "FunctionSingleIfGuard",
        "fn outer() {\n    first();\n    fn inner() { if ready { first(); second(); } }\n    inner();\n}",
        &[3],
    );
}

#[test]
fn given_if_around_one_statement_or_with_else_or_not_alone_when_checked_then_passes() {
    assert_code_findings(
        &FunctionSingleIfGuard,
        "FunctionSingleIfGuard",
        "fn single() { if ready { first(); } }\nfn with_else() { if ready { first(); second(); } else { other(); } }\nfn guarded() { if !ready { return; } first(); second(); }\nfn after_statement() { first(); if ready { second(); third(); } }\nfn value() -> u32 { if ready { 1 } else { 2 } }",
        &[],
    );
}

#[test]
fn given_closure_and_async_block_bodies_when_wrapped_in_one_if_then_the_closure_rule_owns_them() {
    assert_code_findings(
        &FunctionSingleIfGuard,
        "FunctionSingleIfGuard",
        "fn run() {\n    consume(|| { if ready { first(); second(); } });\n    spawn(async { if ready { first(); second(); } });\n}",
        &[],
    );
}
