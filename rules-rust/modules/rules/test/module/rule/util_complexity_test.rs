use crate::check::api::Rule;
use crate::check::model::Anchor;
use crate::module::rule::UtilComplexity;
use crate::test::module::util::read_shape_context;

const LINE_LIMITS_SOURCE: &str = r#"
pub(crate) fn compute_exact_limit(seed: i32) -> i32 {


    let v1 = seed + 1;
    let v2 = v1 + 1;
    let v3 = v2 + 1;
    let v4 = v3 + 1;
    let v5 = v4 + 1;
    let v6 = v5 + 1;
    let v7 = v6 + 1;
    let v8 = v7 + 1;
    let v9 = v8 + 1;
    let v10 = v9 + 1;
    let v11 = v10 + 1;
    let v12 = v11 + 1;
    let v13 = v12 + 1;
    let v14 = v13 + 1;
    let v15 = v14 + 1;
    let v16 = v15 + 1;
    let v17 = v16 + 1;
    let v18 = v17 + 1;
    let v19 = v18 + 1;
    let v20 = v19 + 1;
    let v21 = v20 + 1;
    let v22 = v21 + 1;
    let v23 = v22 + 1;
    let v24 = v23 + 1;
    let v25 = v24 + 1;
    let v26 = v25 + 1;
    let v27 = v26 + 1;
    let v28 = v27 + 1;
    let v29 = v28 + 1;
    let v30 = v29 + 1;
    let v31 = v30 + 1;
    let v32 = v31 + 1;
    let v33 = v32 + 1;
    let v34 = v33 + 1;
    v34


}

pub(crate) fn compute_over_limit(seed: i32) -> i32 {
    let v1 = seed + 1;
    let v2 = v1 + 1;
    let v3 = v2 + 1;
    let v4 = v3 + 1;
    let v5 = v4 + 1;
    let v6 = v5 + 1;
    let v7 = v6 + 1;
    let v8 = v7 + 1;
    let v9 = v8 + 1;
    let v10 = v9 + 1;
    let v11 = v10 + 1;
    let v12 = v11 + 1;
    let v13 = v12 + 1;
    let v14 = v13 + 1;
    let v15 = v14 + 1;
    let v16 = v15 + 1;
    let v17 = v16 + 1;
    let v18 = v17 + 1;
    let v19 = v18 + 1;
    let v20 = v19 + 1;
    let v21 = v20 + 1;
    let v22 = v21 + 1;
    let v23 = v22 + 1;
    let v24 = v23 + 1;
    let v25 = v24 + 1;
    let v26 = v25 + 1;
    let v27 = v26 + 1;
    let v28 = v27 + 1;
    let v29 = v28 + 1;
    let v30 = v29 + 1;
    let v31 = v30 + 1;
    let v32 = v31 + 1;
    let v33 = v32 + 1;
    let v34 = v33 + 1;
    let v35 = v34 + 1;
    v35
}
"#;

const MATCH_CASES_SOURCE: &str = r#"
pub(crate) fn lookup_code(code: u8) -> &'static str {
    match code {
        0 => "zero",
        1 => "one",
        2 => "two",
        3 => "three",
        4 => "four",
        5 => "five",
        6 => "six",
        _ => "other",
    }
}

pub(crate) fn lookup_braced(code: u8) -> &'static str {
    match code {
        0 => { "zero" }
        1 => { "one" }
        2 => { "two" }
        3 => { "three" }
        _ => { "other" }
    }
}

pub(crate) fn handle_three_blocks(code: u8) -> i32 {
    match code {
        0 => {
            let x = 1;
            x
        }
        1 => {
            let x = 2;
            x
        }
        2 => {
            let x = 3;
            x
        }
        3 => 4,
        _ => 5,
    }
}

pub(crate) fn handle_four_blocks(code: u8) -> i32 {
    match code {
        0 => {
            let x = 1;
            x
        }
        1 => {
            let x = 2;
            x
        }
        2 => {
            let x = 3;
            x
        }
        3 => {
            let x = 4;
            x
        }
        _ => 5,
    }
}

pub(crate) fn handle_four_nested(code: u8, flag: bool) {
    match code {
        0 => if flag {},
        1 => match flag {
            true => {},
            false => {},
        },
        2 => for _ in 0..1 {},
        3 => while false {},
        _ => {},
    }
}
"#;

const BRANCH_LIMITS_SOURCE: &str = r#"
pub(crate) fn check_six_branches(a: bool, b: bool, c: bool, items: &[i32]) -> i32 {
    if a && b {
        1
    } else if c || items.is_empty() {
        for _ in items {}
        2
    } else {
        while false {}
        3
    }
}

pub(crate) fn check_seven_branches(a: bool, b: bool, c: bool, items: &[i32]) -> i32 {
    if a && b {
        1
    } else if c || items.is_empty() {
        for _ in items {}
        2
    } else {
        while false {}
        loop { break; }
    }
}

pub(crate) fn check_mixed_branches_with_match(code: u8, a: bool, b: bool, c: bool, d: bool) -> i32 {
    if a && b {
        1
    } else if c || d {
        match code {
            0 => {
                let x = 1;
                x
            }
            1 => {
                let x = 2;
                x
            }
            2 => {
                let x = 3;
                x
            }
            _ => 0,
        }
    } else {
        2
    }
}
"#;

const MULTI_TRIGGER_SOURCE: &str = r#"
pub(crate) fn compute_heavy(code: u8, a: bool, b: bool, c: bool, d: bool) -> i32 {
    let mut acc = 0;
    let v1 = acc + 1;
    let v2 = v1 + 1;
    let v3 = v2 + 1;
    let v4 = v3 + 1;
    let v5 = v4 + 1;
    let v6 = v5 + 1;
    let v7 = v6 + 1;
    let v8 = v7 + 1;
    let v9 = v8 + 1;
    let v10 = v9 + 1;
    let v11 = v10 + 1;
    let v12 = v11 + 1;
    let v13 = v12 + 1;
    let v14 = v13 + 1;
    let v15 = v14 + 1;
    let v16 = v15 + 1;
    let v17 = v16 + 1;
    let v18 = v17 + 1;
    let v19 = v18 + 1;
    let v20 = v19 + 1;
    let v21 = v20 + 1;
    let v22 = v21 + 1;
    let v23 = v22 + 1;
    let v24 = v23 + 1;
    let v25 = v24 + 1;
    let v26 = v25 + 1;
    let v27 = v26 + 1;
    let v28 = v27 + 1;
    let v29 = v28 + 1;
    let v30 = v29 + 1;
    let v31 = v30 + 1;
    let v32 = v31 + 1;
    let v33 = v32 + 1;
    let v34 = v33 + 1;
    let v35 = v34 + 1;
    let v36 = v35 + 1;
    acc = v36;

    if a && b {
        if c || d {
            acc += 1;
        }
    }

    match code {
        0 => {
            let x = 1;
            x
        }
        1 => {
            let x = 2;
            x
        }
        2 => {
            let x = 3;
            x
        }
        3 => {
            let x = 4;
            x
        }
        _ => acc,
    }
}
"#;

const INVOICE_EXT_SOURCE: &str = r#"
use crate::model::Invoice;

impl Invoice {
    pub(crate) fn compute_simple(&self) -> i32 {
        1
    }

    pub(crate) fn compute_tier(&self, a: bool, b: bool, c: bool, d: bool, e: bool, f: bool, g: bool) -> i32 {
        if a && b {
            if c || d {
                if e && f {
                    if g { 1 } else { 2 }
                } else { 3 }
            } else { 4 }
        } else { 5 }
    }
}

pub(crate) trait StrExt {
    fn format_short(&self) -> String;

    fn format_complex(&self, a: bool, b: bool, c: bool, d: bool, e: bool, f: bool, g: bool) -> String {
        if a && b {
            if c || d {
                if e && f {
                    if g { "a".to_owned() } else { "b".to_owned() }
                } else { "c".to_owned() }
            } else { "d".to_owned() }
        } else { "e".to_owned() }
    }
}

impl StrExt for str {
    fn format_short(&self) -> String {
        let v1 = self.to_owned();
        let v2 = v1.clone();
        let v3 = v2.clone();
        let v4 = v3.clone();
        let v5 = v4.clone();
        let v6 = v5.clone();
        let v7 = v6.clone();
        let v8 = v7.clone();
        let v9 = v8.clone();
        let v10 = v9.clone();
        let v11 = v10.clone();
        let v12 = v11.clone();
        let v13 = v12.clone();
        let v14 = v13.clone();
        let v15 = v14.clone();
        let v16 = v15.clone();
        let v17 = v16.clone();
        let v18 = v17.clone();
        let v19 = v18.clone();
        let v20 = v19.clone();
        let v21 = v20.clone();
        let v22 = v21.clone();
        let v23 = v22.clone();
        let v24 = v23.clone();
        let v25 = v24.clone();
        let v26 = v25.clone();
        let v27 = v26.clone();
        let v28 = v27.clone();
        let v29 = v28.clone();
        let v30 = v29.clone();
        let v31 = v30.clone();
        let v32 = v31.clone();
        let v33 = v32.clone();
        let v34 = v33.clone();
        let v35 = v34.clone();
        let v36 = v35.clone();
        v36
    }
}
"#;

const COMPLEX_BODY: &str = r#"
pub(crate) fn inline_complex(a: bool, b: bool, c: bool, d: bool, e: bool, f: bool, g: bool) -> i32 {
    if a && b {
        if c || d {
            if e && f {
                if g { 1 } else { 2 }
            } else { 3 }
        } else { 4 }
    } else { 5 }
}
"#;

const BOUNDARY_ROOT_SOURCE: &str = r#"
mod usecase {
    pub(crate) fn run_use_case(a: bool, b: bool, c: bool, d: bool, e: bool, f: bool, g: bool) -> i32 {
        if a && b { if c || d { if e && f { if g { 1 } else { 2 } } else { 3 } } else { 4 } } else { 5 }
    }
}
mod util {
    mod generated_calc;
    mod test_helpers;
    mod inline_calc;
}
#[cfg(any(test, feature = "fake"))]
#[path = "../fixture"]
mod fixture {
    pub mod util {
        pub mod fixture_calc;
    }
}
#[cfg(test)]
#[path = "../test"]
mod test {
    mod util {
        pub mod calc_test;
    }
}
"#;

const TEST_HELPERS_SOURCE: &str = r#"
#[cfg(test)]
pub(crate) fn complex_helper(a: bool, b: bool, c: bool, d: bool, e: bool, f: bool, g: bool) -> i32 {
    if a && b { if c || d { if e && f { if g { 1 } else { 2 } } else { 3 } } else { 4 } } else { 5 }
}

#[test]
fn given_x_when_y_then_z(a: bool, b: bool, c: bool, d: bool, e: bool, f: bool, g: bool) {
    if a && b { if c || d { if e && f { if g {} } } }
}
"#;

#[test]
fn given_util_function_body_line_count_boundary_when_checked_then_only_more_than_35_non_blank_non_comment_lines_report()
 {
    let context = read_shape_context(
        "mod util { mod line_limits; }",
        &[("util/line_limits.rs", LINE_LIMITS_SOURCE)],
    );
    let findings = UtilComplexity.check(&context);
    assert_eq!(findings.len(), 1);
    assert_eq!(
        findings[0].finding.subject,
        "case_sample::util::compute_over_limit"
    );
    assert_eq!(
        findings[0].finding.message,
        "Move 'compute_over_limit' out of util: complex or branching logic (>35 lines or >6 branches) belongs in a role class (policy/, strategy/, pipeline/, codec/) rather than util/ (patterns.md, arch-domain.md)."
    );
    assert!(matches!(
        &findings[0].anchor,
        Anchor::Node { file, span }
        if file == "modules/sample/src/util/line_limits.rs"
            && findings[0].finding.location.line == Some(span.start.line)
    ));
}

#[test]
fn given_util_match_expressions_when_checked_then_lookup_tables_pass_and_four_non_trivial_arms_report()
 {
    let context = read_shape_context(
        "mod util { mod match_cases; }",
        &[("util/match_cases.rs", MATCH_CASES_SOURCE)],
    );
    let mut subjects: Vec<_> = UtilComplexity
        .check(&context)
        .iter()
        .map(|finding| finding.finding.subject.clone())
        .collect();
    subjects.sort();
    assert_eq!(
        subjects,
        [
            "case_sample::util::handle_four_blocks",
            "case_sample::util::handle_four_nested"
        ]
    );
}

#[test]
fn given_util_branch_count_boundary_when_checked_then_only_more_than_six_branches_report() {
    let context = read_shape_context(
        "mod util { mod branch_limits; }",
        &[("util/branch_limits.rs", BRANCH_LIMITS_SOURCE)],
    );
    let mut subjects: Vec<_> = UtilComplexity
        .check(&context)
        .iter()
        .map(|finding| finding.finding.subject.clone())
        .collect();
    subjects.sort();
    assert_eq!(
        subjects,
        [
            "case_sample::util::check_mixed_branches_with_match",
            "case_sample::util::check_seven_branches"
        ]
    );
}

#[test]
fn given_util_function_exceeding_multiple_thresholds_when_checked_then_reports_once() {
    let context = read_shape_context(
        "mod util { mod multi_trigger; }",
        &[("util/multi_trigger.rs", MULTI_TRIGGER_SOURCE)],
    );
    let findings = UtilComplexity.check(&context);
    assert_eq!(findings.len(), 1);
    assert_eq!(
        findings[0].finding.subject,
        "case_sample::util::compute_heavy"
    );
}

#[test]
fn given_util_impl_and_ext_trait_methods_when_checked_then_complex_methods_report_and_signatures_pass()
 {
    let context = read_shape_context(
        "mod model { pub struct Invoice; } mod util { mod invoice_ext; }",
        &[
            ("model/invoice.rs", "pub struct Invoice;"),
            ("util/invoice_ext.rs", INVOICE_EXT_SOURCE),
        ],
    );
    let mut subjects: Vec<_> = UtilComplexity
        .check(&context)
        .iter()
        .map(|finding| finding.finding.subject.clone())
        .collect();
    subjects.sort();
    assert_eq!(
        subjects,
        [
            "case_sample::util::compute_tier",
            "case_sample::util::format_complex",
            "case_sample::util::format_short"
        ]
    );
}

#[test]
fn given_non_util_test_fixture_generated_and_inline_util_when_checked_then_only_production_util_reports()
 {
    let generated_source = format!("// This file is @generated.\n{COMPLEX_BODY}");
    let context = read_shape_context(
        BOUNDARY_ROOT_SOURCE,
        &[
            ("util/generated_calc.rs", generated_source.as_str()),
            ("util/test_helpers.rs", TEST_HELPERS_SOURCE),
            ("util/inline_calc.rs", COMPLEX_BODY),
            ("fixture/util/fixture_calc.rs", COMPLEX_BODY),
            ("test/util/calc_test.rs", COMPLEX_BODY),
        ],
    );
    let subjects: Vec<_> = UtilComplexity
        .check(&context)
        .iter()
        .map(|finding| finding.finding.subject.clone())
        .collect();
    assert_eq!(subjects, ["case_sample::util::inline_complex"]);
}
