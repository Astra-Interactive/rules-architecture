use crate::check::model::RuleContext;
use crate::check::util::{build_api_ownership, build_util_ownership};
use crate::test::module::util::read_shape_context;

const MONEY_UTIL: &str = "mod util { pub(crate) use money_parse::parse_money; mod money_parse; }";
const MONEY_FILE: &str = "pub(crate) fn parse_money(raw: &str) -> i64 { 0 }";
const MONEY_PATH: &str = "modules/sample/src/util/money_parse.rs";
const ADVICE: &str = "check: a step of that type → its private associated fn; a general operation → stays in util (arch-package.rs.md)";

const INVOICE_ROOT: &str = "mod model { pub(crate) use invoice::Invoice; mod invoice; } mod command { pub(crate) use run_command::RunCommand; mod run_command; } mod util { mod invoice_ext; }";
const INVOICE_STRUCT: &str = "pub(crate) struct Invoice;";
const INVOICE_EXT: &str = "use crate::model::Invoice;\nimpl Invoice {\npub(crate) fn is_settled(&self) -> bool { true }\n}";
const INVOICE_EXT_PATH: &str = "modules/sample/src/util/invoice_ext.rs";
const RUN_COMMAND_PATH: &str = "modules/sample/src/command/run_command.rs";

fn read_clean_context(source: &str, files: &[(&str, &str)]) -> RuleContext {
    let context = read_shape_context(source, files);
    for index in &context.indexes {
        assert!(
            index.unanalysable.is_empty(),
            "fixture must resolve: {:?}",
            index.unanalysable
        );
    }
    context
}

fn list_entries(context: &RuleContext) -> Vec<String> {
    build_util_ownership(context)
        .lines()
        .map(|line| line.strip_prefix("UTIL ").unwrap_or(line).to_owned())
        .collect()
}

fn read_entries(source: &str, files: &[(&str, &str)]) -> Vec<String> {
    let context = read_clean_context(source, files);
    list_entries(&context)
}

fn build_row(status: &str, subject: &str, location: &str, users: &str) -> String {
    let uncertain = status == "UNCERTAIN";
    format!("{status}\t{subject}\t{location}\tusers={users}\tuncertain={uncertain}")
}

#[test]
fn given_util_members_when_advised_then_every_row_starts_with_the_util_marker_and_the_advice_line_does_not()
 {
    let context = read_clean_context(
        &format!(
            "mod command {{ pub(crate) use run_command::RunCommand; mod run_command; }} {MONEY_UTIL}"
        ),
        &[
            ("util/money_parse.rs", MONEY_FILE),
            ("command/run_command.rs", RUN_COMMAND_TYPE),
        ],
    );
    let lines: Vec<String> = build_util_ownership(&context)
        .lines()
        .map(str::to_owned)
        .collect();
    assert_eq!(
        lines,
        [
            format!(
                "UTIL CANDIDATE\tcase_sample::util::parse_money\t{MONEY_PATH}:1\tusers={RUN_COMMAND_PATH}[RunCommand]\tuncertain=false"
            ),
            build_advice(&format!("{MONEY_PATH}:1"), "RunCommand"),
        ]
    );
}

fn build_advice(location: &str, label: &str) -> String {
    format!("{location}: only {label} uses it — {ADVICE}")
}

fn read_money_entries(command_source: &str) -> Vec<String> {
    read_entries(
        &format!(
            "mod command {{ pub(crate) use run_command::RunCommand; mod run_command; }} {MONEY_UTIL}"
        ),
        &[
            ("util/money_parse.rs", MONEY_FILE),
            ("command/run_command.rs", command_source),
        ],
    )
}

const RUN_COMMAND_TYPE: &str = "use crate::util::parse_money;\npub(crate) struct RunCommand;\nimpl RunCommand {\npub(crate) fn run(&self) -> i64 { parse_money(\"1\") }\n}";

#[test]
fn given_util_function_used_by_one_impl_type_when_advised_then_candidate_names_the_type() {
    assert_eq!(
        read_money_entries(RUN_COMMAND_TYPE),
        [
            build_row(
                "CANDIDATE",
                "case_sample::util::parse_money",
                &format!("{MONEY_PATH}:1"),
                &format!("{RUN_COMMAND_PATH}[RunCommand]")
            ),
            build_advice(&format!("{MONEY_PATH}:1"), "RunCommand"),
        ]
    );
}

#[test]
fn given_util_function_used_by_one_free_function_when_advised_then_candidate_names_the_file() {
    assert_eq!(
        read_money_entries(
            "use crate::util::parse_money;\npub(crate) struct RunCommand;\npub(crate) fn run_all() -> i64 { parse_money(\"1\") }"
        ),
        [
            build_row(
                "CANDIDATE",
                "case_sample::util::parse_money",
                &format!("{MONEY_PATH}:1"),
                RUN_COMMAND_PATH
            ),
            build_advice(&format!("{MONEY_PATH}:1"), RUN_COMMAND_PATH),
        ]
    );
}

#[test]
fn given_util_function_used_in_two_files_when_advised_then_retain_without_advice() {
    let entries = read_entries(
        &format!(
            "mod command {{ pub(crate) use first_command::first_run; pub(crate) use second_command::second_run; mod first_command; mod second_command; }} {MONEY_UTIL}"
        ),
        &[
            ("util/money_parse.rs", MONEY_FILE),
            (
                "command/first_command.rs",
                "use crate::util::parse_money;\npub(crate) fn first_run() -> i64 { parse_money(\"1\") }",
            ),
            (
                "command/second_command.rs",
                "use crate::util::parse_money;\npub(crate) fn second_run() -> i64 { parse_money(\"2\") }",
            ),
        ],
    );
    assert_eq!(
        entries,
        [build_row(
            "RETAIN",
            "case_sample::util::parse_money",
            &format!("{MONEY_PATH}:1"),
            "modules/sample/src/command/first_command.rs,modules/sample/src/command/second_command.rs"
        )]
    );
}

#[test]
fn given_util_function_used_by_two_impl_types_of_one_file_when_advised_then_retain() {
    let entries = read_money_entries(
        "use crate::util::parse_money;\npub(crate) struct RunCommand;\npub(crate) struct StopCommand;\nimpl RunCommand {\npub(crate) fn run(&self) -> i64 { parse_money(\"1\") }\n}\nimpl StopCommand {\npub(crate) fn stop(&self) -> i64 { parse_money(\"2\") }\n}",
    );
    assert_eq!(
        entries,
        [build_row(
            "RETAIN",
            "case_sample::util::parse_money",
            &format!("{MONEY_PATH}:1"),
            &format!("{RUN_COMMAND_PATH}[RunCommand],{RUN_COMMAND_PATH}[StopCommand]")
        )]
    );
}

#[test]
fn given_util_function_nobody_calls_when_advised_then_unknown() {
    assert_eq!(
        read_money_entries("pub(crate) struct RunCommand;"),
        [build_row(
            "UNKNOWN",
            "case_sample::util::parse_money",
            &format!("{MONEY_PATH}:1"),
            ""
        )]
    );
}

#[test]
fn given_util_function_called_only_from_test_code_when_advised_then_unknown() {
    let entries = read_entries(
        &format!(
            "mod command {{ pub(crate) use run_command::RunCommand; mod run_command; }} {MONEY_UTIL}\n#[cfg(test)]\nmod test {{ mod command {{ mod run_command_test; }} }}"
        ),
        &[
            ("util/money_parse.rs", MONEY_FILE),
            (
                "command/run_command.rs",
                "pub(crate) struct RunCommand;\n#[cfg(test)]\nmod check {\nuse crate::util::parse_money;\nfn call() -> i64 { parse_money(\"1\") }\n}",
            ),
            (
                "test/command/run_command_test.rs",
                "use crate::util::parse_money;\nfn call() -> i64 { parse_money(\"1\") }",
            ),
        ],
    );
    assert_eq!(
        entries,
        [build_row(
            "UNKNOWN",
            "case_sample::util::parse_money",
            &format!("{MONEY_PATH}:1"),
            ""
        )]
    );
}

#[test]
fn given_util_function_that_only_calls_itself_when_advised_then_unknown() {
    let entries = read_entries(
        "mod util { pub(crate) use countdown::count_down; mod countdown; }",
        &[(
            "util/countdown.rs",
            "pub(crate) fn count_down(step: i64) -> i64 { count_down(step) }",
        )],
    );
    assert_eq!(
        entries,
        [build_row(
            "UNKNOWN",
            "case_sample::util::count_down",
            "modules/sample/src/util/countdown.rs:1",
            ""
        )]
    );
}

#[test]
fn given_util_function_used_only_through_another_util_function_when_advised_then_the_chain_ends_at_the_command()
 {
    let entries = read_entries(
        "mod command { pub(crate) use run_command::RunCommand; mod run_command; } mod util { pub(crate) use money_format::format_money; pub(crate) use money_parse::parse_money; mod money_format; mod money_parse; }",
        &[
            ("util/money_parse.rs", MONEY_FILE),
            (
                "util/money_format.rs",
                "use crate::util::parse_money;\npub(crate) fn format_money(cents: i64) -> i64 { parse_money(\"1\") }",
            ),
            (
                "command/run_command.rs",
                "use crate::util::format_money;\npub(crate) struct RunCommand;\nimpl RunCommand {\npub(crate) fn run(&self) -> i64 { format_money(1) }\n}",
            ),
        ],
    );
    let users = format!("{RUN_COMMAND_PATH}[RunCommand]");
    assert_eq!(
        entries,
        [
            build_row(
                "CANDIDATE",
                "case_sample::util::format_money",
                "modules/sample/src/util/money_format.rs:2",
                &users
            ),
            build_advice("modules/sample/src/util/money_format.rs:2", "RunCommand"),
            build_row(
                "CANDIDATE",
                "case_sample::util::parse_money",
                &format!("{MONEY_PATH}:1"),
                &users
            ),
            build_advice(&format!("{MONEY_PATH}:1"), "RunCommand"),
        ]
    );
}

#[test]
fn given_util_function_used_by_di_and_one_command_when_advised_then_di_is_not_a_user() {
    let source = format!(
        "mod command {{ pub(crate) use run_command::RunCommand; mod run_command; }} mod di {{ pub(crate) use money_module::MoneyModule; mod money_module; }} {MONEY_UTIL}"
    );
    let di_file = "use crate::util::parse_money;\npub(crate) struct MoneyModule;\nimpl MoneyModule {\npub(crate) fn assemble(&self) -> i64 { parse_money(\"1\") }\n}";
    let entries = read_entries(
        &source,
        &[
            ("util/money_parse.rs", MONEY_FILE),
            ("di/money_module.rs", di_file),
            ("command/run_command.rs", RUN_COMMAND_TYPE),
        ],
    );
    assert_eq!(
        entries,
        [
            build_row(
                "CANDIDATE",
                "case_sample::util::parse_money",
                &format!("{MONEY_PATH}:1"),
                &format!("{RUN_COMMAND_PATH}[RunCommand]")
            ),
            build_advice(&format!("{MONEY_PATH}:1"), "RunCommand"),
        ]
    );
    let entries = read_entries(
        &source,
        &[
            ("util/money_parse.rs", MONEY_FILE),
            ("di/money_module.rs", di_file),
            ("command/run_command.rs", "pub(crate) struct RunCommand;"),
        ],
    );
    assert_eq!(
        entries,
        [build_row(
            "UNKNOWN",
            "case_sample::util::parse_money",
            &format!("{MONEY_PATH}:1"),
            ""
        )]
    );
}

#[test]
fn given_workspace_blind_spot_when_advised_then_a_single_user_stays_uncertain() {
    let entries = read_entries(
        &format!(
            "macro_rules! make_value {{ () => {{ 1 }}; }} mod command {{ pub(crate) use run_command::RunCommand; mod run_command; }} {MONEY_UTIL}"
        ),
        &[
            ("util/money_parse.rs", MONEY_FILE),
            ("command/run_command.rs", RUN_COMMAND_TYPE),
        ],
    );
    assert_eq!(
        entries,
        [build_row(
            "UNCERTAIN",
            "case_sample::util::parse_money",
            &format!("{MONEY_PATH}:1"),
            &format!("{RUN_COMMAND_PATH}[RunCommand]")
        )]
    );
}

#[test]
fn given_user_under_a_cfg_variant_when_advised_then_a_single_user_stays_uncertain() {
    let entries = read_money_entries(
        "use crate::util::parse_money;\npub(crate) struct RunCommand;\nimpl RunCommand {\n#[cfg(feature = \"fast\")]\npub(crate) fn run(&self) -> i64 { parse_money(\"1\") }\n}",
    );
    assert_eq!(
        entries,
        [build_row(
            "UNCERTAIN",
            "case_sample::util::parse_money",
            &format!("{MONEY_PATH}:1"),
            &format!("{RUN_COMMAND_PATH}[RunCommand]")
        )]
    );
}

fn read_invoice_entries(command_source: &str, extra: &[(&str, &str)]) -> Vec<String> {
    let mut files = vec![
        ("model/invoice.rs", INVOICE_STRUCT),
        ("util/invoice_ext.rs", INVOICE_EXT),
        ("command/run_command.rs", command_source),
    ];
    files.extend_from_slice(extra);
    read_entries(INVOICE_ROOT, &files)
}

const METHOD_CALL_COMMAND: &str = "use crate::model::Invoice;\npub(crate) struct RunCommand;\nimpl RunCommand {\npub(crate) fn run(&self, invoice: &Invoice) -> bool { invoice.is_settled() }\n}";

#[test]
fn given_util_method_called_from_one_impl_type_when_advised_then_candidate_names_the_type() {
    assert_eq!(
        read_invoice_entries(METHOD_CALL_COMMAND, &[]),
        [
            build_row(
                "CANDIDATE",
                "case_sample::util::Invoice::is_settled",
                &format!("{INVOICE_EXT_PATH}:3"),
                &format!("{RUN_COMMAND_PATH}[RunCommand]")
            ),
            build_advice(&format!("{INVOICE_EXT_PATH}:3"), "RunCommand"),
        ]
    );
}

#[test]
fn given_util_method_called_from_two_files_when_advised_then_retain() {
    let entries = read_entries(
        "mod model { pub(crate) use invoice::Invoice; mod invoice; } mod command { pub(crate) use run_command::RunCommand; pub(crate) use stop_command::StopCommand; mod run_command; mod stop_command; } mod util { mod invoice_ext; }",
        &[
            ("model/invoice.rs", INVOICE_STRUCT),
            ("util/invoice_ext.rs", INVOICE_EXT),
            ("command/run_command.rs", METHOD_CALL_COMMAND),
            (
                "command/stop_command.rs",
                "use crate::model::Invoice;\npub(crate) struct StopCommand;\nimpl StopCommand {\npub(crate) fn stop(&self, invoice: &Invoice) -> bool { invoice.is_settled() }\n}",
            ),
        ],
    );
    assert_eq!(
        entries,
        [build_row(
            "RETAIN",
            "case_sample::util::Invoice::is_settled",
            &format!("{INVOICE_EXT_PATH}:3"),
            &format!(
                "{RUN_COMMAND_PATH}[RunCommand],modules/sample/src/command/stop_command.rs[StopCommand]"
            )
        )]
    );
}

#[test]
fn given_util_method_called_in_path_form_when_advised_then_the_call_counts_as_a_user() {
    let path_form = "use crate::model::Invoice;\npub(crate) struct RunCommand;\nimpl RunCommand {\npub(crate) fn run(&self, invoice: &Invoice) -> bool { Invoice::is_settled(invoice) }\n}";
    assert_eq!(
        read_invoice_entries(path_form, &[]),
        [
            build_row(
                "CANDIDATE",
                "case_sample::util::Invoice::is_settled",
                &format!("{INVOICE_EXT_PATH}:3"),
                &format!("{RUN_COMMAND_PATH}[RunCommand]")
            ),
            build_advice(&format!("{INVOICE_EXT_PATH}:3"), "RunCommand"),
        ]
    );
}

#[test]
fn given_util_method_name_shared_with_another_workspace_method_when_advised_then_uncertain() {
    let entries = read_entries(
        "mod model { pub(crate) use invoice::Invoice; pub(crate) use order::Order; mod invoice; mod order; } mod command { pub(crate) use run_command::RunCommand; mod run_command; } mod util { mod invoice_ext; }",
        &[
            ("model/invoice.rs", INVOICE_STRUCT),
            (
                "model/order.rs",
                "pub(crate) struct Order;\nimpl Order {\npub(crate) fn is_settled(&self) -> bool { false }\n}",
            ),
            ("util/invoice_ext.rs", INVOICE_EXT),
            ("command/run_command.rs", METHOD_CALL_COMMAND),
        ],
    );
    assert_eq!(
        entries,
        [build_row(
            "UNCERTAIN",
            "case_sample::util::Invoice::is_settled",
            &format!("{INVOICE_EXT_PATH}:3"),
            &format!("{RUN_COMMAND_PATH}[RunCommand]")
        )]
    );
}

#[test]
fn given_extension_trait_method_called_once_when_advised_then_declaration_and_impl_are_one_candidate()
 {
    let entries = read_entries(
        "mod model { pub(crate) use invoice::Invoice; mod invoice; } mod command { pub(crate) use run_command::RunCommand; mod run_command; } mod util { pub(crate) use slug_ext::SlugExt; mod slug_ext; }",
        &[
            ("model/invoice.rs", INVOICE_STRUCT),
            (
                "util/slug_ext.rs",
                "use crate::model::Invoice;\npub(crate) trait SlugExt {\nfn to_slug(&self) -> i64;\n}\nimpl SlugExt for Invoice {\nfn to_slug(&self) -> i64 { 1 }\n}",
            ),
            (
                "command/run_command.rs",
                "use crate::model::Invoice;\nuse crate::util::SlugExt;\npub(crate) struct RunCommand;\nimpl RunCommand {\npub(crate) fn run(&self, invoice: &Invoice) -> i64 { invoice.to_slug() }\n}",
            ),
        ],
    );
    assert_eq!(
        entries,
        [
            build_row(
                "CANDIDATE",
                "case_sample::util::Invoice::to_slug",
                "modules/sample/src/util/slug_ext.rs:6",
                &format!("{RUN_COMMAND_PATH}[RunCommand]")
            ),
            build_advice("modules/sample/src/util/slug_ext.rs:6", "RunCommand"),
        ]
    );
}

#[test]
fn given_util_method_nobody_calls_or_only_tests_call_when_advised_then_unknown() {
    let unknown = [build_row(
        "UNKNOWN",
        "case_sample::util::Invoice::is_settled",
        &format!("{INVOICE_EXT_PATH}:3"),
        "",
    )];
    assert_eq!(
        read_invoice_entries("pub(crate) struct RunCommand;", &[]),
        unknown
    );
    let entries = read_entries(
        &format!(
            "{INVOICE_ROOT}\n#[cfg(test)]\nmod test {{ mod command {{ mod run_command_test; }} }}"
        ),
        &[
            ("model/invoice.rs", INVOICE_STRUCT),
            ("util/invoice_ext.rs", INVOICE_EXT),
            ("command/run_command.rs", "pub(crate) struct RunCommand;"),
            (
                "test/command/run_command_test.rs",
                "use crate::model::Invoice;\nfn check(invoice: &Invoice) -> bool { invoice.is_settled() }",
            ),
        ],
    );
    assert_eq!(entries, unknown);
}

#[test]
fn given_util_method_used_only_through_a_sibling_util_method_when_advised_then_the_chain_ends_at_the_command()
 {
    let entries = read_entries(
        INVOICE_ROOT,
        &[
            ("model/invoice.rs", INVOICE_STRUCT),
            (
                "util/invoice_ext.rs",
                "use crate::model::Invoice;\nimpl Invoice {\npub(crate) fn is_settled(&self) -> bool { true }\npub(crate) fn describe(&self) -> bool { self.is_settled() }\n}",
            ),
            (
                "command/run_command.rs",
                "use crate::model::Invoice;\npub(crate) struct RunCommand;\nimpl RunCommand {\npub(crate) fn run(&self, invoice: &Invoice) -> bool { invoice.describe() }\n}",
            ),
        ],
    );
    let users = format!("{RUN_COMMAND_PATH}[RunCommand]");
    assert_eq!(
        entries,
        [
            build_row(
                "CANDIDATE",
                "case_sample::util::Invoice::describe",
                &format!("{INVOICE_EXT_PATH}:4"),
                &users
            ),
            build_advice(&format!("{INVOICE_EXT_PATH}:4"), "RunCommand"),
            build_row(
                "CANDIDATE",
                "case_sample::util::Invoice::is_settled",
                &format!("{INVOICE_EXT_PATH}:3"),
                &users
            ),
            build_advice(&format!("{INVOICE_EXT_PATH}:3"), "RunCommand"),
        ]
    );
}

fn read_entries_in_package(
    package: &str,
    with_library: bool,
    source: &str,
    files: &[(&str, &str)],
) -> Vec<String> {
    let mut context = read_clean_context(source, files);
    let crate_name = context.indexes[0].crate_name.clone();
    let member = context
        .workspace
        .members
        .iter_mut()
        .find(|member| member.name == crate_name)
        .expect("member of the sample crate");
    member.manifest = crate::workspace::util::parse_toml_file(
        "Cargo.toml",
        &format!("[package]\nname={crate_name:?}\n{package}\n"),
    )
    .expect("manifest");
    if !with_library {
        member.targets.clear();
    }
    list_entries(&context)
}

fn read_public_money_entries(package: &str, with_library: bool, visibility: &str) -> Vec<String> {
    read_entries_in_package(
        package,
        with_library,
        &format!(
            "mod command {{ pub(crate) use run_command::RunCommand; mod run_command; }} {MONEY_UTIL}"
        ),
        &[
            (
                "util/money_parse.rs",
                &format!("{visibility} fn parse_money(raw: &str) -> i64 {{ 0 }}"),
            ),
            ("command/run_command.rs", RUN_COMMAND_TYPE),
        ],
    )
}

fn build_external_row() -> String {
    build_row(
        "EXTERNAL",
        "case_sample::util::parse_money",
        &format!("{MONEY_PATH}:1"),
        &format!("{RUN_COMMAND_PATH}[RunCommand]"),
    )
}

#[test]
fn given_pub_util_function_of_a_published_library_when_advised_then_external_without_advice() {
    assert_eq!(
        read_public_money_entries("version=\"1.0.0\"", true, "pub"),
        [build_external_row()]
    );
}

#[test]
fn given_non_pub_util_function_of_a_published_library_when_advised_then_it_is_judged() {
    assert_eq!(
        read_public_money_entries("version=\"1.0.0\"", true, "pub(crate)"),
        [
            build_row(
                "CANDIDATE",
                "case_sample::util::parse_money",
                &format!("{MONEY_PATH}:1"),
                &format!("{RUN_COMMAND_PATH}[RunCommand]")
            ),
            build_advice(&format!("{MONEY_PATH}:1"), "RunCommand"),
        ]
    );
}

#[test]
fn given_pub_util_function_of_an_unpublished_or_library_less_crate_when_advised_then_it_is_judged()
{
    for (package, with_library) in [
        ("version=\"1.0.0\"\npublish=false", true),
        ("", true),
        ("version=\"1.0.0\"", false),
    ] {
        assert_eq!(
            read_public_money_entries(package, with_library, "pub"),
            [
                build_row(
                    "CANDIDATE",
                    "case_sample::util::parse_money",
                    &format!("{MONEY_PATH}:1"),
                    &format!("{RUN_COMMAND_PATH}[RunCommand]")
                ),
                build_advice(&format!("{MONEY_PATH}:1"), "RunCommand"),
            ],
            "{package}; library={with_library}"
        );
    }
}

#[test]
fn given_pub_util_method_of_a_published_library_when_advised_then_external() {
    let entries = read_entries_in_package(
        "version=\"1.0.0\"",
        true,
        INVOICE_ROOT,
        &[
            ("model/invoice.rs", INVOICE_STRUCT),
            (
                "util/invoice_ext.rs",
                "use crate::model::Invoice;\nimpl Invoice {\npub fn is_settled(&self) -> bool { true }\n}",
            ),
            ("command/run_command.rs", METHOD_CALL_COMMAND),
        ],
    );
    assert_eq!(
        entries,
        [build_row(
            "EXTERNAL",
            "case_sample::util::Invoice::is_settled",
            &format!("{INVOICE_EXT_PATH}:3"),
            &format!("{RUN_COMMAND_PATH}[RunCommand]")
        )]
    );
}

#[test]
fn given_util_ownership_when_the_api_report_is_built_then_the_section_follows_the_api_rows() {
    let context = read_clean_context(
        &format!(
            "mod command {{ pub(crate) use run_command::RunCommand; mod run_command; }} {MONEY_UTIL}"
        ),
        &[
            ("util/money_parse.rs", MONEY_FILE),
            ("command/run_command.rs", RUN_COMMAND_TYPE),
        ],
    );
    let text = build_api_ownership(&context).as_text().to_owned();
    let (api, util) = text
        .split_once("Util ownership advisory")
        .expect("util section header");
    assert!(api.starts_with("API ownership advisory"));
    assert!(!api.contains("parse_money"));
    assert!(util.contains(&format!(
        "\nUTIL CANDIDATE\tcase_sample::util::parse_money\t{MONEY_PATH}:1\t"
    )));
    assert!(util.contains(&format!(
        "{MONEY_PATH}:1: only RunCommand uses it — {ADVICE}\n"
    )));
}

const SLUG_ROOT: &str = "mod model { pub(crate) use invoice::Invoice; mod invoice; } mod command { pub(crate) use run_command::RunCommand; mod run_command; } mod util { pub(crate) use slug_ext::SlugExt; mod slug_ext; }";
const SLUG_EXT_PATH: &str = "modules/sample/src/util/slug_ext.rs";
const SLUG_COMMAND: &str = "use crate::model::Invoice;\nuse crate::util::SlugExt;\npub(crate) struct RunCommand;\nimpl RunCommand {\npub(crate) fn run(&self, invoice: &Invoice) -> i64 { invoice.to_slug() }\n}";
const DESCRIBE_COMMAND: &str = "use crate::model::Invoice;\nuse crate::util::SlugExt;\npub(crate) struct RunCommand;\nimpl RunCommand {\npub(crate) fn run(&self, invoice: &Invoice) -> i64 { invoice.describe() }\n}";
const STOP_COMMAND_PATH: &str = "modules/sample/src/command/stop_command.rs";
const TWO_COMMANDS_ROOT: &str = "mod model { pub(crate) use invoice::Invoice; mod invoice; } mod command { pub(crate) use run_command::RunCommand; pub(crate) use stop_command::StopCommand; mod run_command; mod stop_command; } mod util { mod invoice_ext; }";
const TWO_COMMANDS_SLUG_ROOT: &str = "mod model { pub(crate) use invoice::Invoice; mod invoice; } mod command { pub(crate) use run_command::RunCommand; pub(crate) use stop_command::StopCommand; mod run_command; mod stop_command; } mod util { pub(crate) use slug_ext::SlugExt; mod slug_ext; }";

fn build_users(label: &str) -> String {
    format!("{RUN_COMMAND_PATH}[{label}]")
}

fn build_slug_ext(visibility: &str) -> String {
    format!(
        "use crate::model::Invoice;\n{visibility}trait SlugExt {{\nfn to_slug(&self) -> i64;\n}}\nimpl SlugExt for Invoice {{\nfn to_slug(&self) -> i64 {{ 1 }}\n}}"
    )
}

fn build_default_slug_ext(visibility: &str) -> String {
    format!(
        "use crate::model::Invoice;\n{visibility}trait SlugExt {{\nfn describe(&self) -> i64 {{ 1 }}\n}}\nimpl SlugExt for Invoice {{}}"
    )
}

fn build_invoice_command(name: &str, function: &str, call: &str) -> String {
    format!(
        "use crate::model::Invoice;\npub(crate) struct {name};\nimpl {name} {{\npub(crate) fn {function}(&self, invoice: &Invoice) -> bool {{ {call} }}\n}}"
    )
}

fn build_stop_slug_command(imports: &str) -> String {
    format!(
        "{imports}pub(crate) struct StopCommand;\nimpl StopCommand {{\npub(crate) fn stop(&self, value: &String) -> i64 {{ value.to_slug() }}\n}}"
    )
}

fn read_slug_entries(
    root: &str,
    slug_ext: &str,
    commands: &[(&str, &str)],
    extra: &[(&str, &str)],
) -> Vec<String> {
    let mut files = vec![
        ("model/invoice.rs", INVOICE_STRUCT),
        ("util/slug_ext.rs", slug_ext),
    ];
    files.extend_from_slice(commands);
    files.extend_from_slice(extra);
    read_entries(root, &files)
}

#[test]
fn given_pub_extension_trait_of_a_published_library_when_advised_then_its_impl_method_is_external()
{
    let entries = read_entries_in_package(
        "version=\"1.0.0\"",
        true,
        SLUG_ROOT,
        &[
            ("model/invoice.rs", INVOICE_STRUCT),
            ("util/slug_ext.rs", &build_slug_ext("pub ")),
            ("command/run_command.rs", SLUG_COMMAND),
        ],
    );
    assert_eq!(
        entries,
        [build_row(
            "EXTERNAL",
            "case_sample::util::Invoice::to_slug",
            &format!("{SLUG_EXT_PATH}:6"),
            &build_users("RunCommand")
        )]
    );
}

#[test]
fn given_non_pub_extension_trait_of_a_published_library_when_advised_then_its_impl_method_is_judged()
 {
    let entries = read_entries_in_package(
        "version=\"1.0.0\"",
        true,
        SLUG_ROOT,
        &[
            ("model/invoice.rs", INVOICE_STRUCT),
            ("util/slug_ext.rs", &build_slug_ext("pub(crate) ")),
            ("command/run_command.rs", SLUG_COMMAND),
        ],
    );
    assert_eq!(
        entries,
        [
            build_row(
                "CANDIDATE",
                "case_sample::util::Invoice::to_slug",
                &format!("{SLUG_EXT_PATH}:6"),
                &build_users("RunCommand")
            ),
            build_advice(&format!("{SLUG_EXT_PATH}:6"), "RunCommand"),
        ]
    );
}

#[test]
fn given_default_method_of_an_extension_trait_called_once_when_advised_then_the_default_is_a_candidate()
 {
    let entries = read_slug_entries(
        SLUG_ROOT,
        &build_default_slug_ext("pub(crate) "),
        &[("command/run_command.rs", DESCRIBE_COMMAND)],
        &[],
    );
    assert_eq!(
        entries,
        [
            build_row(
                "CANDIDATE",
                "case_sample::util::SlugExt::describe",
                &format!("{SLUG_EXT_PATH}:3"),
                &build_users("RunCommand")
            ),
            build_advice(&format!("{SLUG_EXT_PATH}:3"), "RunCommand"),
        ]
    );
}

#[test]
fn given_default_method_of_a_pub_extension_trait_in_a_published_library_when_advised_then_external()
{
    let entries = read_entries_in_package(
        "version=\"1.0.0\"",
        true,
        SLUG_ROOT,
        &[
            ("model/invoice.rs", INVOICE_STRUCT),
            ("util/slug_ext.rs", &build_default_slug_ext("pub ")),
            ("command/run_command.rs", DESCRIBE_COMMAND),
        ],
    );
    assert_eq!(
        entries,
        [build_row(
            "EXTERNAL",
            "case_sample::util::SlugExt::describe",
            &format!("{SLUG_EXT_PATH}:3"),
            &build_users("RunCommand")
        )]
    );
}

#[test]
fn given_default_method_of_a_blanket_extension_trait_called_once_when_advised_then_it_is_a_candidate()
 {
    let entries = read_entries(
        "mod command { pub(crate) use run_command::RunCommand; mod run_command; } mod util { pub(crate) use buf_ext::BufExt; mod buf_ext; }",
        &[
            (
                "util/buf_ext.rs",
                "pub(crate) trait BufExt {\nfn remaining_len(&self) -> i64 { 1 }\n}\nimpl<B: ?Sized> BufExt for B {}",
            ),
            (
                "command/run_command.rs",
                "use crate::util::BufExt;\npub(crate) struct RunCommand;\nimpl RunCommand {\npub(crate) fn run(&self, value: &i64) -> i64 { value.remaining_len() }\n}",
            ),
        ],
    );
    assert_eq!(
        entries,
        [
            build_row(
                "CANDIDATE",
                "case_sample::util::BufExt::remaining_len",
                "modules/sample/src/util/buf_ext.rs:2",
                &build_users("RunCommand")
            ),
            build_advice("modules/sample/src/util/buf_ext.rs:2", "RunCommand"),
        ]
    );
}

#[test]
fn given_util_function_called_in_a_default_method_body_when_advised_then_the_chain_follows_the_callers_of_the_default()
 {
    let entries = read_entries(
        "mod model { pub(crate) use invoice::Invoice; mod invoice; } mod command { pub(crate) use run_command::RunCommand; mod run_command; } mod util { pub(crate) use money_parse::parse_money; pub(crate) use slug_ext::SlugExt; mod money_parse; mod slug_ext; }",
        &[
            ("model/invoice.rs", INVOICE_STRUCT),
            ("util/money_parse.rs", MONEY_FILE),
            (
                "util/slug_ext.rs",
                "use crate::model::Invoice;\nuse crate::util::parse_money;\npub(crate) trait SlugExt {\nfn describe(&self) -> i64 { parse_money(\"1\") }\n}\nimpl SlugExt for Invoice {}",
            ),
            ("command/run_command.rs", DESCRIBE_COMMAND),
        ],
    );
    let users = build_users("RunCommand");
    assert_eq!(
        entries,
        [
            build_row(
                "CANDIDATE",
                "case_sample::util::SlugExt::describe",
                &format!("{SLUG_EXT_PATH}:4"),
                &users
            ),
            build_advice(&format!("{SLUG_EXT_PATH}:4"), "RunCommand"),
            build_row(
                "CANDIDATE",
                "case_sample::util::parse_money",
                &format!("{MONEY_PATH}:1"),
                &users
            ),
            build_advice(&format!("{MONEY_PATH}:1"), "RunCommand"),
        ]
    );
}

#[test]
fn given_default_method_calling_a_required_method_when_advised_then_the_required_method_follows_the_default_callers()
 {
    let entries = read_slug_entries(
        SLUG_ROOT,
        "use crate::model::Invoice;\npub(crate) trait SlugExt {\nfn to_slug(&self) -> i64;\nfn describe(&self) -> i64 { self.to_slug() }\n}\nimpl SlugExt for Invoice {\nfn to_slug(&self) -> i64 { 1 }\n}",
        &[("command/run_command.rs", DESCRIBE_COMMAND)],
        &[],
    );
    let users = build_users("RunCommand");
    assert_eq!(
        entries,
        [
            build_row(
                "CANDIDATE",
                "case_sample::util::Invoice::to_slug",
                &format!("{SLUG_EXT_PATH}:7"),
                &users
            ),
            build_advice(&format!("{SLUG_EXT_PATH}:7"), "RunCommand"),
            build_row(
                "CANDIDATE",
                "case_sample::util::SlugExt::describe",
                &format!("{SLUG_EXT_PATH}:4"),
                &users
            ),
            build_advice(&format!("{SLUG_EXT_PATH}:4"), "RunCommand"),
        ]
    );
}

#[test]
fn given_self_call_to_a_sibling_util_method_when_advised_then_the_chain_ends_at_the_command() {
    let entries = read_entries(
        INVOICE_ROOT,
        &[
            ("model/invoice.rs", INVOICE_STRUCT),
            (
                "util/invoice_ext.rs",
                "use crate::model::Invoice;\nimpl Invoice {\npub(crate) fn is_settled(&self) -> bool { true }\npub(crate) fn describe(&self) -> bool { Self::is_settled(self) }\n}",
            ),
            (
                "command/run_command.rs",
                &build_invoice_command("RunCommand", "run", "invoice.describe()"),
            ),
        ],
    );
    let users = build_users("RunCommand");
    assert_eq!(
        entries,
        [
            build_row(
                "CANDIDATE",
                "case_sample::util::Invoice::describe",
                &format!("{INVOICE_EXT_PATH}:4"),
                &users
            ),
            build_advice(&format!("{INVOICE_EXT_PATH}:4"), "RunCommand"),
            build_row(
                "CANDIDATE",
                "case_sample::util::Invoice::is_settled",
                &format!("{INVOICE_EXT_PATH}:3"),
                &users
            ),
            build_advice(&format!("{INVOICE_EXT_PATH}:3"), "RunCommand"),
        ]
    );
}

#[test]
fn given_self_call_reaching_a_method_also_called_directly_elsewhere_when_advised_then_it_is_retained()
 {
    let entries = read_entries(
        TWO_COMMANDS_ROOT,
        &[
            ("model/invoice.rs", INVOICE_STRUCT),
            (
                "util/invoice_ext.rs",
                "use crate::model::Invoice;\nimpl Invoice {\npub(crate) fn is_settled(&self) -> bool { true }\npub(crate) fn describe(&self) -> bool { Self::is_settled(self) }\n}",
            ),
            (
                "command/run_command.rs",
                &build_invoice_command("RunCommand", "run", "invoice.is_settled()"),
            ),
            (
                "command/stop_command.rs",
                &build_invoice_command("StopCommand", "stop", "invoice.describe()"),
            ),
        ],
    );
    assert_eq!(
        entries,
        [
            build_row(
                "CANDIDATE",
                "case_sample::util::Invoice::describe",
                &format!("{INVOICE_EXT_PATH}:4"),
                &format!("{STOP_COMMAND_PATH}[StopCommand]")
            ),
            build_advice(&format!("{INVOICE_EXT_PATH}:4"), "StopCommand"),
            build_row(
                "RETAIN",
                "case_sample::util::Invoice::is_settled",
                &format!("{INVOICE_EXT_PATH}:3"),
                &format!("{RUN_COMMAND_PATH}[RunCommand],{STOP_COMMAND_PATH}[StopCommand]")
            ),
        ]
    );
}

#[test]
fn given_private_and_restricted_util_members_when_advised_then_only_non_private_ones_are_listed() {
    let entries = read_entries(
        "mod model { pub(crate) use invoice::Invoice; mod invoice; } mod util { mod shapes; mod invoice_ext; }",
        &[
            ("model/invoice.rs", INVOICE_STRUCT),
            (
                "util/shapes.rs",
                "fn private_step() -> i64 { 1 }\npub(crate) fn crate_wide() -> i64 { private_step() }\npub(super) fn parent_wide() -> i64 { 2 }\npub(in crate::util) fn util_wide() -> i64 { 3 }\npub fn open() -> i64 { 4 }\npub(self) fn module_only() -> i64 { 5 }",
            ),
            (
                "util/invoice_ext.rs",
                "use crate::model::Invoice;\nimpl Invoice {\nfn step(&self) -> bool { true }\npub(crate) fn is_settled(&self) -> bool { self.step() }\n}\ntrait HiddenExt {\nfn hidden(&self) -> bool;\n}\nimpl HiddenExt for Invoice {\nfn hidden(&self) -> bool { true }\n}",
            ),
        ],
    );
    let shapes = "modules/sample/src/util/shapes.rs";
    let mut expected = vec![
        build_row(
            "UNKNOWN",
            "case_sample::util::Invoice::is_settled",
            &format!("{INVOICE_EXT_PATH}:4"),
            "",
        ),
        build_row(
            "UNKNOWN",
            "case_sample::util::crate_wide",
            &format!("{shapes}:2"),
            "",
        ),
        build_row(
            "UNKNOWN",
            "case_sample::util::parent_wide",
            &format!("{shapes}:3"),
            "",
        ),
        build_row(
            "UNKNOWN",
            "case_sample::util::util_wide",
            &format!("{shapes}:4"),
            "",
        ),
        build_row(
            "UNKNOWN",
            "case_sample::util::open",
            &format!("{shapes}:5"),
            "",
        ),
    ];
    expected.sort();
    assert_eq!(entries, expected);
}

#[test]
fn given_private_util_function_calling_another_util_function_when_advised_then_the_chain_passes_through_it()
 {
    let entries = read_entries(
        "mod command { pub(crate) use run_command::RunCommand; mod run_command; } mod util { pub(crate) use money_parse::parse_money; pub(crate) use money_run::run_money; mod money_parse; mod money_run; }",
        &[
            ("util/money_parse.rs", MONEY_FILE),
            (
                "util/money_run.rs",
                "use crate::util::parse_money;\nfn private_step() -> i64 { parse_money(\"1\") }\npub(crate) fn run_money() -> i64 { private_step() }",
            ),
            (
                "command/run_command.rs",
                "use crate::util::run_money;\npub(crate) struct RunCommand;\nimpl RunCommand {\npub(crate) fn run(&self) -> i64 { run_money() }\n}",
            ),
        ],
    );
    let users = build_users("RunCommand");
    assert_eq!(
        entries,
        [
            build_row(
                "CANDIDATE",
                "case_sample::util::parse_money",
                &format!("{MONEY_PATH}:1"),
                &users
            ),
            build_advice(&format!("{MONEY_PATH}:1"), "RunCommand"),
            build_row(
                "CANDIDATE",
                "case_sample::util::run_money",
                "modules/sample/src/util/money_run.rs:3",
                &users
            ),
            build_advice("modules/sample/src/util/money_run.rs:3", "RunCommand"),
        ]
    );
}

#[test]
fn given_pub_util_function_in_the_module_tree_of_a_binary_only_when_advised_then_it_is_judged_on_its_users()
 {
    let mut context = read_clean_context(
        &format!(
            "mod command {{ pub(crate) use run_command::RunCommand; mod run_command; }} {MONEY_UTIL}"
        ),
        &[
            (
                "util/money_parse.rs",
                "pub fn parse_money(raw: &str) -> i64 { 0 }",
            ),
            ("command/run_command.rs", RUN_COMMAND_TYPE),
        ],
    );
    let crate_name = context.indexes[0].crate_name.clone();
    let member = context
        .workspace
        .members
        .iter_mut()
        .find(|member| member.name == crate_name)
        .expect("member of the sample crate");
    member.manifest = crate::workspace::util::parse_toml_file(
        "Cargo.toml",
        &format!("[package]\nname={crate_name:?}\nversion=\"1.0.0\"\n"),
    )
    .expect("manifest");
    let binary = member.targets[0].clone();
    member.targets = vec![
        crate::workspace::model::Target {
            name: crate_name.clone(),
            kinds: vec!["lib".to_owned()],
            src_path: "modules/sample/src/library.rs".to_owned(),
        },
        crate::workspace::model::Target {
            kinds: vec!["bin".to_owned()],
            ..binary
        },
    ];
    let entries = list_entries(&context);
    assert_eq!(
        entries,
        [
            build_row(
                "CANDIDATE",
                "case_sample::util::parse_money",
                &format!("{MONEY_PATH}:1"),
                &build_users("RunCommand")
            ),
            build_advice(&format!("{MONEY_PATH}:1"), "RunCommand"),
        ]
    );
}

#[test]
fn given_extension_trait_method_called_where_the_trait_is_not_in_scope_when_advised_then_the_call_is_not_a_user_and_the_row_is_uncertain()
 {
    let entries = read_slug_entries(
        TWO_COMMANDS_SLUG_ROOT,
        &build_slug_ext("pub(crate) "),
        &[
            ("command/run_command.rs", SLUG_COMMAND),
            ("command/stop_command.rs", &build_stop_slug_command("")),
        ],
        &[],
    );
    assert_eq!(
        entries,
        [build_row(
            "UNCERTAIN",
            "case_sample::util::Invoice::to_slug",
            &format!("{SLUG_EXT_PATH}:6"),
            &build_users("RunCommand")
        )]
    );
}

#[test]
fn given_extension_trait_method_called_with_the_trait_in_scope_by_glob_or_underscore_import_when_advised_then_the_call_is_a_user()
 {
    for imports in ["use crate::util::*;\n", "use crate::util::SlugExt as _;\n"] {
        let entries = read_slug_entries(
            TWO_COMMANDS_SLUG_ROOT,
            &build_slug_ext("pub(crate) "),
            &[
                ("command/run_command.rs", SLUG_COMMAND),
                ("command/stop_command.rs", &build_stop_slug_command(imports)),
            ],
            &[],
        );
        assert_eq!(
            entries,
            [build_row(
                "RETAIN",
                "case_sample::util::Invoice::to_slug",
                &format!("{SLUG_EXT_PATH}:6"),
                &format!("{RUN_COMMAND_PATH}[RunCommand],{STOP_COMMAND_PATH}[StopCommand]")
            )],
            "{imports}"
        );
    }
}

#[test]
fn given_inherent_util_method_called_in_a_file_that_never_names_the_type_when_advised_then_uncertain()
 {
    let entries = read_invoice_entries(
        "pub(crate) struct RunCommand;\nimpl RunCommand {\npub(crate) fn run(&self, value: &String) -> bool { value.is_settled() }\n}",
        &[],
    );
    assert_eq!(entries, build_invoice_uncertain());
}

#[test]
fn given_inherent_util_method_called_in_a_file_importing_the_module_of_the_type_by_glob_when_advised_then_the_type_counts_as_named()
 {
    let entries = read_invoice_entries(
        "use crate::model::*;\npub(crate) struct RunCommand;\nimpl RunCommand {\npub(crate) fn run(&self, value: &String) -> bool { value.is_settled() }\n}",
        &[],
    );
    assert_eq!(
        entries,
        [
            build_row(
                "CANDIDATE",
                "case_sample::util::Invoice::is_settled",
                &format!("{INVOICE_EXT_PATH}:3"),
                &build_users("RunCommand")
            ),
            build_advice(&format!("{INVOICE_EXT_PATH}:3"), "RunCommand"),
        ]
    );
}

#[test]
fn given_util_functions_calling_each_other_when_advised_then_the_cycle_ends_at_the_command() {
    let entries = read_entries(
        "mod command { pub(crate) use run_command::RunCommand; mod run_command; } mod util { pub(crate) use ping_pong::ping; mod ping_pong; }",
        &[
            (
                "util/ping_pong.rs",
                "pub(crate) fn ping(step: i64) -> i64 { pong(step) }\npub(crate) fn pong(step: i64) -> i64 { ping(step) }",
            ),
            (
                "command/run_command.rs",
                "use crate::util::ping;\npub(crate) struct RunCommand;\nimpl RunCommand {\npub(crate) fn run(&self) -> i64 { ping(1) }\n}",
            ),
        ],
    );
    let path = "modules/sample/src/util/ping_pong.rs";
    let users = build_users("RunCommand");
    assert_eq!(
        entries,
        [
            build_row(
                "CANDIDATE",
                "case_sample::util::ping",
                &format!("{path}:1"),
                &users
            ),
            build_advice(&format!("{path}:1"), "RunCommand"),
            build_row(
                "CANDIDATE",
                "case_sample::util::pong",
                &format!("{path}:2"),
                &users
            ),
            build_advice(&format!("{path}:2"), "RunCommand"),
        ]
    );
}

#[test]
fn given_extension_trait_implemented_for_two_types_when_advised_then_both_methods_are_uncertain() {
    let entries = read_entries(
        "mod model { pub(crate) use invoice::Invoice; pub(crate) use order::Order; mod invoice; mod order; } mod command { pub(crate) use run_command::RunCommand; mod run_command; } mod util { pub(crate) use slug_ext::SlugExt; mod slug_ext; }",
        &[
            ("model/invoice.rs", INVOICE_STRUCT),
            ("model/order.rs", "pub(crate) struct Order;"),
            (
                "util/slug_ext.rs",
                "use crate::model::Invoice;\nuse crate::model::Order;\npub(crate) trait SlugExt {\nfn to_slug(&self) -> i64;\n}\nimpl SlugExt for Invoice {\nfn to_slug(&self) -> i64 { 1 }\n}\nimpl SlugExt for Order {\nfn to_slug(&self) -> i64 { 2 }\n}",
            ),
            ("command/run_command.rs", SLUG_COMMAND),
        ],
    );
    let users = build_users("RunCommand");
    assert_eq!(
        entries,
        [
            build_row(
                "UNCERTAIN",
                "case_sample::util::Invoice::to_slug",
                &format!("{SLUG_EXT_PATH}:7"),
                &users
            ),
            build_row(
                "UNCERTAIN",
                "case_sample::util::Order::to_slug",
                &format!("{SLUG_EXT_PATH}:10"),
                &users
            ),
        ]
    );
}

#[test]
fn given_util_method_under_a_cfg_variant_or_called_under_one_when_advised_then_uncertain() {
    let gated_method = "use crate::model::Invoice;\nimpl Invoice {\n#[cfg(feature = \"fast\")] pub(crate) fn is_settled(&self) -> bool { true }\n}";
    let entries = read_entries(
        INVOICE_ROOT,
        &[
            ("model/invoice.rs", INVOICE_STRUCT),
            ("util/invoice_ext.rs", gated_method),
            ("command/run_command.rs", METHOD_CALL_COMMAND),
        ],
    );
    assert_eq!(
        entries,
        [build_row(
            "UNCERTAIN",
            "case_sample::util::Invoice::is_settled",
            &format!("{INVOICE_EXT_PATH}:3"),
            &build_users("RunCommand")
        )]
    );
    let gated_call = "use crate::model::Invoice;\npub(crate) struct RunCommand;\nimpl RunCommand {\n#[cfg(feature = \"fast\")]\npub(crate) fn run(&self, invoice: &Invoice) -> bool { invoice.is_settled() }\n}";
    assert_eq!(
        read_invoice_entries(gated_call, &[]),
        [build_row(
            "UNCERTAIN",
            "case_sample::util::Invoice::is_settled",
            &format!("{INVOICE_EXT_PATH}:3"),
            &build_users("RunCommand")
        )]
    );
}

#[test]
fn given_method_call_inside_a_macro_argument_when_advised_then_the_call_is_a_user() {
    let entries = read_invoice_entries(
        &build_invoice_command(
            "RunCommand",
            "run",
            "format!(\"{}\", invoice.is_settled()).is_empty()",
        ),
        &[],
    );
    assert_eq!(
        entries,
        [
            build_row(
                "CANDIDATE",
                "case_sample::util::Invoice::is_settled",
                &format!("{INVOICE_EXT_PATH}:3"),
                &build_users("RunCommand")
            ),
            build_advice(&format!("{INVOICE_EXT_PATH}:3"), "RunCommand"),
        ]
    );
}

#[test]
fn given_call_inside_matches_with_expression_alternatives_when_advised_then_the_call_is_a_user() {
    let entries = read_invoice_entries(
        &build_invoice_command(
            "RunCommand",
            "run",
            "matches!(invoice.is_settled(), true | false)",
        ),
        &[],
    );
    assert_eq!(
        entries,
        [
            build_row(
                "CANDIDATE",
                "case_sample::util::Invoice::is_settled",
                &format!("{INVOICE_EXT_PATH}:3"),
                &build_users("RunCommand")
            ),
            build_advice(&format!("{INVOICE_EXT_PATH}:3"), "RunCommand"),
        ]
    );
}

fn build_invoice_candidate() -> Vec<String> {
    vec![
        build_row(
            "CANDIDATE",
            "case_sample::util::Invoice::is_settled",
            &format!("{INVOICE_EXT_PATH}:3"),
            &build_users("RunCommand"),
        ),
        build_advice(&format!("{INVOICE_EXT_PATH}:3"), "RunCommand"),
    ]
}

#[test]
fn given_call_inside_matches_with_a_guarded_pattern_when_advised_then_the_call_is_a_user() {
    let entries = read_invoice_entries(
        &build_invoice_command(
            "RunCommand",
            "run",
            "matches!(invoice.is_settled(), flag if flag,)",
        ),
        &[],
    );
    assert_eq!(entries, build_invoice_candidate());
}

#[test]
fn given_call_inside_matches_with_a_binding_mode_pattern_when_advised_then_the_call_is_a_user() {
    let entries = read_invoice_entries(
        &build_invoice_command(
            "RunCommand",
            "run",
            "matches!(Some(invoice.is_settled()), Some(ref flag))",
        ),
        &[],
    );
    assert_eq!(entries, build_invoice_candidate());
}

#[test]
fn given_matches_guard_and_scrutinee_with_calls_when_advised_then_both_calls_are_users() {
    let entries = read_entries(
        "mod model { pub(crate) use invoice::Invoice; mod invoice; } mod command { pub(crate) use run_command::RunCommand; mod run_command; } mod util { pub(crate) use money_parse::parse_money; mod money_parse; mod invoice_ext; }",
        &[
            ("model/invoice.rs", INVOICE_STRUCT),
            ("util/invoice_ext.rs", INVOICE_EXT),
            ("util/money_parse.rs", MONEY_FILE),
            (
                "command/run_command.rs",
                "use crate::model::Invoice;\nuse crate::util::parse_money;\npub(crate) struct RunCommand;\nimpl RunCommand {\npub(crate) fn run(&self, invoice: &Invoice) -> bool { matches!(Some(invoice.is_settled()), Some(flag) if flag && parse_money(\"1\") > 0) }\n}",
            ),
        ],
    );
    let mut expected = build_invoice_candidate();
    expected.push(build_row(
        "CANDIDATE",
        "case_sample::util::parse_money",
        &format!("{MONEY_PATH}:1"),
        &build_users("RunCommand"),
    ));
    expected.push(build_advice(&format!("{MONEY_PATH}:1"), "RunCommand"));
    assert_eq!(entries, expected);
}

#[test]
fn given_guarded_matches_in_another_file_when_advised_then_it_does_not_blind_the_proof() {
    let entries = read_entries(
        TWO_COMMANDS_ROOT,
        &[
            ("model/invoice.rs", INVOICE_STRUCT),
            ("util/invoice_ext.rs", INVOICE_EXT),
            ("command/run_command.rs", METHOD_CALL_COMMAND),
            (
                "command/stop_command.rs",
                "pub(crate) struct StopCommand;\nimpl StopCommand {\npub(crate) fn stop(&self, value: i64) -> bool { matches!(value, count if count > 0) }\n}",
            ),
        ],
    );
    assert_eq!(entries, build_invoice_candidate());
}

#[test]
fn given_matches_that_still_fails_to_parse_when_advised_then_the_unseen_call_keeps_it_uncertain() {
    let entries = read_invoice_entries(
        &build_invoice_command("RunCommand", "run", "matches!(invoice.is_settled(), => =>)"),
        &[],
    );
    assert_eq!(
        entries,
        [build_row(
            "UNCERTAIN",
            "case_sample::util::Invoice::is_settled",
            &format!("{INVOICE_EXT_PATH}:3"),
            ""
        )]
    );
}

#[test]
fn given_function_local_use_of_an_extension_trait_when_advised_then_the_call_in_that_function_is_a_user()
 {
    let command = "use crate::model::Invoice;\npub(crate) struct RunCommand;\nimpl RunCommand {\npub(crate) fn run(&self, invoice: &Invoice) -> i64 {\nuse crate::util::SlugExt;\ninvoice.to_slug()\n}\n}";
    let entries = read_slug_entries(
        SLUG_ROOT,
        &build_slug_ext("pub(crate) "),
        &[("command/run_command.rs", command)],
        &[],
    );
    assert_eq!(
        entries,
        [
            build_row(
                "CANDIDATE",
                "case_sample::util::Invoice::to_slug",
                &format!("{SLUG_EXT_PATH}:6"),
                &build_users("RunCommand")
            ),
            build_advice(&format!("{SLUG_EXT_PATH}:6"), "RunCommand"),
        ]
    );
}

#[test]
fn given_function_local_use_of_an_extension_trait_when_another_function_calls_it_then_only_the_importing_function_counts_and_the_row_is_uncertain()
 {
    let command = "use crate::model::Invoice;\npub(crate) struct RunCommand;\nimpl RunCommand {\npub(crate) fn run(&self, invoice: &Invoice) -> i64 {\nuse crate::util::SlugExt;\ninvoice.to_slug()\n}\n}";
    let other = "use crate::model::Invoice;\npub(crate) struct StopCommand;\nimpl StopCommand {\npub(crate) fn stop(&self, invoice: &Invoice) -> i64 { invoice.to_slug() }\n}";
    let entries = read_slug_entries(
        TWO_COMMANDS_SLUG_ROOT,
        &build_slug_ext("pub(crate) "),
        &[
            ("command/run_command.rs", command),
            ("command/stop_command.rs", other),
        ],
        &[],
    );
    assert_eq!(
        entries,
        [build_row(
            "UNCERTAIN",
            "case_sample::util::Invoice::to_slug",
            &format!("{SLUG_EXT_PATH}:6"),
            &build_users("RunCommand")
        )]
    );
}

#[test]
fn given_extension_trait_re_exported_under_another_name_when_imported_by_the_alias_then_the_call_is_a_user()
 {
    let command = "use crate::model::Invoice;\nuse crate::facade::TextExt;\npub(crate) struct RunCommand;\nimpl RunCommand {\npub(crate) fn run(&self, invoice: &Invoice) -> i64 { invoice.to_slug() }\n}";
    let entries = read_slug_entries(
        &format!("{SLUG_ROOT} mod facade {{ pub(crate) use crate::util::SlugExt as TextExt; }}"),
        &build_slug_ext("pub(crate) "),
        &[("command/run_command.rs", command)],
        &[],
    );
    assert_eq!(
        entries,
        [
            build_row(
                "CANDIDATE",
                "case_sample::util::Invoice::to_slug",
                &format!("{SLUG_EXT_PATH}:6"),
                &build_users("RunCommand")
            ),
            build_advice(&format!("{SLUG_EXT_PATH}:6"), "RunCommand"),
        ]
    );
}

fn read_external_chain_entries(command_source: &str) -> Vec<String> {
    read_entries_in_package(
        "version=\"1.0.0\"",
        true,
        "mod command { pub(crate) use run_command::RunCommand; mod run_command; } mod util { pub(crate) use money_parse::api; mod money_parse; }",
        &[
            (
                "util/money_parse.rs",
                "pub fn api(raw: &str) -> i64 { inner(raw) }\npub(crate) fn inner(raw: &str) -> i64 { 0 }",
            ),
            ("command/run_command.rs", command_source),
        ],
    )
}

#[test]
fn given_non_pub_util_function_reached_from_a_pub_one_of_a_published_library_when_advised_then_both_are_external()
 {
    let entries = read_external_chain_entries("pub(crate) struct RunCommand;");
    assert_eq!(
        entries,
        [
            build_row(
                "EXTERNAL",
                "case_sample::util::api",
                &format!("{MONEY_PATH}:1"),
                ""
            ),
            build_row(
                "EXTERNAL",
                "case_sample::util::inner",
                &format!("{MONEY_PATH}:2"),
                ""
            ),
        ]
    );
}

#[test]
fn given_non_pub_util_function_reached_from_a_pub_one_called_once_when_advised_then_both_stay_external()
 {
    let entries = read_external_chain_entries(
        "use crate::util::api;\npub(crate) struct RunCommand;\nimpl RunCommand {\npub(crate) fn run(&self) -> i64 { api(\"1\") }\n}",
    );
    let users = build_users("RunCommand");
    assert_eq!(
        entries,
        [
            build_row(
                "EXTERNAL",
                "case_sample::util::api",
                &format!("{MONEY_PATH}:1"),
                &users
            ),
            build_row(
                "EXTERNAL",
                "case_sample::util::inner",
                &format!("{MONEY_PATH}:2"),
                &users
            ),
        ]
    );
}

#[test]
fn given_self_call_in_the_qualified_self_forms_when_advised_then_it_counts_like_a_plain_self_call()
{
    let entries = read_entries(
        INVOICE_ROOT,
        &[
            ("model/invoice.rs", INVOICE_STRUCT),
            (
                "util/invoice_ext.rs",
                "use crate::model::Invoice;\nimpl Invoice {\npub(crate) fn is_settled(&self) -> bool { true }\npub(crate) fn describe(&self) -> bool { <Self>::is_settled(self) }\n}",
            ),
            (
                "command/run_command.rs",
                &build_invoice_command("RunCommand", "run", "invoice.describe()"),
            ),
        ],
    );
    let users = build_users("RunCommand");
    assert_eq!(
        entries,
        [
            build_row(
                "CANDIDATE",
                "case_sample::util::Invoice::describe",
                &format!("{INVOICE_EXT_PATH}:4"),
                &users
            ),
            build_advice(&format!("{INVOICE_EXT_PATH}:4"), "RunCommand"),
            build_row(
                "CANDIDATE",
                "case_sample::util::Invoice::is_settled",
                &format!("{INVOICE_EXT_PATH}:3"),
                &users
            ),
            build_advice(&format!("{INVOICE_EXT_PATH}:3"), "RunCommand"),
        ]
    );
}

#[test]
fn given_self_call_through_the_trait_in_an_extension_impl_when_advised_then_it_counts_like_a_plain_self_call()
 {
    let slug_ext = "use crate::model::Invoice;\npub(crate) trait SlugExt {\nfn to_slug(&self) -> i64;\nfn twice(&self) -> i64;\n}\nimpl SlugExt for Invoice {\nfn to_slug(&self) -> i64 { 1 }\nfn twice(&self) -> i64 { <Self as SlugExt>::to_slug(self) * 2 }\n}";
    let command = "use crate::model::Invoice;\nuse crate::util::SlugExt;\npub(crate) struct RunCommand;\nimpl RunCommand {\npub(crate) fn run(&self, invoice: &Invoice) -> i64 { invoice.twice() }\n}";
    let entries = read_slug_entries(
        SLUG_ROOT,
        slug_ext,
        &[("command/run_command.rs", command)],
        &[],
    );
    let users = build_users("RunCommand");
    assert_eq!(
        entries,
        [
            build_row(
                "CANDIDATE",
                "case_sample::util::Invoice::to_slug",
                &format!("{SLUG_EXT_PATH}:7"),
                &users
            ),
            build_advice(&format!("{SLUG_EXT_PATH}:7"), "RunCommand"),
            build_row(
                "CANDIDATE",
                "case_sample::util::Invoice::twice",
                &format!("{SLUG_EXT_PATH}:8"),
                &users
            ),
            build_advice(&format!("{SLUG_EXT_PATH}:8"), "RunCommand"),
        ]
    );
}

#[test]
fn given_self_call_to_a_default_inside_a_blanket_impl_bounded_by_its_trait_when_advised_then_the_default_is_used()
 {
    let slug_ext = "pub(crate) trait SlugExt {\nfn describe(&self) -> i64 { 1 }\n}\npub(crate) trait OtherExt {\nfn twice(&self) -> i64;\n}\nimpl<T: SlugExt> OtherExt for T {\nfn twice(&self) -> i64 { Self::describe(self) * 2 }\n}";
    let command = "use crate::util::OtherExt;\npub(crate) struct RunCommand;\nimpl RunCommand {\npub(crate) fn run(&self, value: &i64) -> i64 { value.twice() }\n}";
    let entries = read_entries(
        "mod command { pub(crate) use run_command::RunCommand; mod run_command; } mod util { pub(crate) use slug_ext::{OtherExt, SlugExt}; mod slug_ext; }",
        &[
            ("util/slug_ext.rs", slug_ext),
            ("command/run_command.rs", command),
        ],
    );
    let users = build_users("RunCommand");
    assert_eq!(
        entries,
        [
            build_row(
                "CANDIDATE",
                "case_sample::util::SlugExt::describe",
                &format!("{SLUG_EXT_PATH}:2"),
                &users
            ),
            build_advice(&format!("{SLUG_EXT_PATH}:2"), "RunCommand"),
            build_row(
                "CANDIDATE",
                "case_sample::util::T::twice",
                &format!("{SLUG_EXT_PATH}:8"),
                &users
            ),
            build_advice(&format!("{SLUG_EXT_PATH}:8"), "RunCommand"),
        ]
    );
}

#[test]
fn given_extension_traits_implemented_for_a_slice_and_a_tuple_when_advised_then_the_rows_print_the_type()
 {
    let shape_ext = "pub(crate) trait SliceExt {\nfn first_two(&self) -> i64;\n}\nimpl<T> SliceExt for [T] {\nfn first_two(&self) -> i64 { 1 }\n}\npub(crate) trait PairExt {\nfn sum_pair(&self) -> i64;\n}\nimpl PairExt for (i64, i64) {\nfn sum_pair(&self) -> i64 { 2 }\n}";
    let command = "use crate::util::{PairExt, SliceExt};\npub(crate) struct RunCommand;\nimpl RunCommand {\npub(crate) fn run(&self, values: &[i64], pair: &(i64, i64)) -> i64 { values.first_two() + pair.sum_pair() }\n}";
    let entries = read_entries(
        "mod command { pub(crate) use run_command::RunCommand; mod run_command; } mod util { pub(crate) use shape_ext::{PairExt, SliceExt}; mod shape_ext; }",
        &[
            ("util/shape_ext.rs", shape_ext),
            ("command/run_command.rs", command),
        ],
    );
    let path = "modules/sample/src/util/shape_ext.rs";
    let users = build_users("RunCommand");
    assert_eq!(
        entries,
        [
            build_row(
                "CANDIDATE",
                "case_sample::util::(i64, i64)::sum_pair",
                &format!("{path}:11"),
                &users
            ),
            build_advice(&format!("{path}:11"), "RunCommand"),
            build_row(
                "CANDIDATE",
                "case_sample::util::[T]::first_two",
                &format!("{path}:5"),
                &users
            ),
            build_advice(&format!("{path}:5"), "RunCommand"),
        ]
    );
}

#[test]
fn given_the_api_report_when_the_util_section_is_built_then_its_header_names_every_kind_of_util_row()
 {
    let context = read_clean_context(
        &format!(
            "mod command {{ pub(crate) use run_command::RunCommand; mod run_command; }} {MONEY_UTIL}"
        ),
        &[
            ("util/money_parse.rs", MONEY_FILE),
            ("command/run_command.rs", RUN_COMMAND_TYPE),
        ],
    );
    let text = build_api_ownership(&context).as_text().to_owned();
    assert!(
        text.contains(
            "\nUtil ownership advisory (syntactic workspace evidence; non-private free functions of util, methods of util inherent impls and of <Trait>Ext impls in util, default bodies of <Trait>Ext traits)\n"
        ),
        "{text}"
    );
}

#[test]
fn given_raw_identifier_util_method_called_with_the_raw_name_when_advised_then_the_call_is_a_user()
{
    let entries = read_entries(
        INVOICE_ROOT,
        &[
            ("model/invoice.rs", INVOICE_STRUCT),
            (
                "util/invoice_ext.rs",
                "use crate::model::Invoice;\nimpl Invoice {\npub(crate) fn r#type(&self) -> bool { true }\n}",
            ),
            (
                "command/run_command.rs",
                &build_invoice_command("RunCommand", "run", "invoice.r#type()"),
            ),
        ],
    );
    assert_eq!(
        entries,
        [
            build_row(
                "CANDIDATE",
                "case_sample::util::Invoice::type",
                &format!("{INVOICE_EXT_PATH}:3"),
                &build_users("RunCommand")
            ),
            build_advice(&format!("{INVOICE_EXT_PATH}:3"), "RunCommand"),
        ]
    );
}

#[test]
fn given_util_function_called_only_from_a_cfg_test_method_or_a_test_function_when_advised_then_unknown()
 {
    let entries = read_money_entries(
        "use crate::util::parse_money;\npub(crate) struct RunCommand;\nimpl RunCommand {\n#[cfg(test)]\nfn check(&self) -> i64 { parse_money(\"1\") }\n}\n#[test]\nfn probe() { parse_money(\"1\"); }",
    );
    assert_eq!(
        entries,
        [build_row(
            "UNKNOWN",
            "case_sample::util::parse_money",
            &format!("{MONEY_PATH}:1"),
            ""
        )]
    );
}

#[test]
fn given_util_method_called_only_from_a_cfg_test_method_or_a_test_function_when_advised_then_unknown()
 {
    let entries = read_invoice_entries(
        "use crate::model::Invoice;\npub(crate) struct RunCommand;\nimpl RunCommand {\n#[cfg(test)]\nfn check(&self, invoice: &Invoice) -> bool { invoice.is_settled() }\n}\n#[tokio::test]\nfn probe(invoice: &Invoice) { invoice.is_settled(); }",
        &[],
    );
    assert_eq!(
        entries,
        [build_row(
            "UNKNOWN",
            "case_sample::util::Invoice::is_settled",
            &format!("{INVOICE_EXT_PATH}:3"),
            ""
        )]
    );
}

#[test]
fn given_test_gated_members_in_util_when_advised_then_they_are_not_listed() {
    let entries = read_entries(
        "mod model { pub(crate) use invoice::Invoice; mod invoice; } mod util { pub(crate) use money_parse::parse_money; mod money_parse; mod invoice_ext; }",
        &[
            ("model/invoice.rs", INVOICE_STRUCT),
            (
                "util/money_parse.rs",
                "pub(crate) fn parse_money(raw: &str) -> i64 { 0 }\n#[cfg(test)]\npub(crate) fn gated_money() -> i64 { 0 }\n#[test]\npub(crate) fn money_probe() {}",
            ),
            (
                "util/invoice_ext.rs",
                "use crate::model::Invoice;\nimpl Invoice {\npub(crate) fn is_settled(&self) -> bool { true }\n#[cfg(test)]\npub(crate) fn check(&self) -> bool { self.is_settled() }\n}",
            ),
        ],
    );
    let mut expected = vec![
        build_row(
            "UNKNOWN",
            "case_sample::util::parse_money",
            &format!("{MONEY_PATH}:1"),
            "",
        ),
        build_row(
            "UNKNOWN",
            "case_sample::util::Invoice::is_settled",
            &format!("{INVOICE_EXT_PATH}:3"),
            "",
        ),
    ];
    expected.sort();
    assert_eq!(entries, expected);
}

const LIST_ROOT: &str = "mod command { pub(crate) use run_command::RunCommand; mod run_command; } mod util { pub(crate) use list_load::{is_sorted, load_all}; mod list_load; }";
const LIST_UTIL: &str = "pub(crate) fn load_all(raw: &str) -> Vec<Result<i64, ()>> { Vec::new() }\npub(crate) fn is_sorted(list: &[i64]) -> bool { true }";
const LIST_UTIL_PATH: &str = "modules/sample/src/util/list_load.rs";

fn read_list_entries(call: &str) -> Vec<String> {
    read_entries(
        LIST_ROOT,
        &[
            ("util/list_load.rs", LIST_UTIL),
            (
                "command/run_command.rs",
                &format!(
                    "use crate::util::{{is_sorted, load_all}};\npub(crate) struct RunCommand;\nimpl RunCommand {{\npub(crate) fn run(&self, raw: &str) -> bool {{ {call} }}\n}}"
                ),
            ),
        ],
    )
}

#[test]
fn given_guarded_matches_whose_scrutinee_has_a_generic_comma_when_advised_then_both_util_functions_are_users()
 {
    let entries = read_list_entries(
        "matches!(load_all(raw).into_iter().collect::<Result<Vec<_>, _>>(), Ok(list) if is_sorted(&list))",
    );
    let users = build_users("RunCommand");
    assert_eq!(
        entries,
        [
            build_row(
                "CANDIDATE",
                "case_sample::util::is_sorted",
                &format!("{LIST_UTIL_PATH}:2"),
                &users
            ),
            build_advice(&format!("{LIST_UTIL_PATH}:2"), "RunCommand"),
            build_row(
                "CANDIDATE",
                "case_sample::util::load_all",
                &format!("{LIST_UTIL_PATH}:1"),
                &users
            ),
            build_advice(&format!("{LIST_UTIL_PATH}:1"), "RunCommand"),
        ]
    );
}

#[test]
fn given_unguarded_matches_whose_scrutinee_has_a_generic_comma_when_advised_then_the_util_function_is_a_user()
 {
    let entries = read_list_entries(
        "matches!(load_all(raw).into_iter().collect::<Result<Vec<_>, _>>(), Ok(_))",
    );
    assert_eq!(
        entries,
        [
            build_row(
                "CANDIDATE",
                "case_sample::util::load_all",
                &format!("{LIST_UTIL_PATH}:1"),
                &build_users("RunCommand")
            ),
            build_advice(&format!("{LIST_UTIL_PATH}:1"), "RunCommand"),
            build_row(
                "UNKNOWN",
                "case_sample::util::is_sorted",
                &format!("{LIST_UTIL_PATH}:2"),
                ""
            ),
        ]
    );
}

#[test]
fn given_malformed_matches_around_a_util_call_when_advised_then_the_rows_are_uncertain() {
    let entries = read_list_entries("matches!(load_all(raw), => =>)");
    assert_eq!(
        entries,
        [
            build_row(
                "UNCERTAIN",
                "case_sample::util::is_sorted",
                &format!("{LIST_UTIL_PATH}:2"),
                ""
            ),
            build_row(
                "UNCERTAIN",
                "case_sample::util::load_all",
                &format!("{LIST_UTIL_PATH}:1"),
                ""
            ),
        ]
    );
}

fn read_prelude_entries(reexport: &str) -> Vec<String> {
    let command = "use crate::model::Invoice;\nuse crate::prelude::*;\npub(crate) struct RunCommand;\nimpl RunCommand {\npub(crate) fn run(&self, invoice: &Invoice) -> i64 { invoice.to_slug() }\n}";
    read_slug_entries(
        &format!("{SLUG_ROOT} mod prelude {{ {reexport} }}"),
        &build_slug_ext("pub(crate) "),
        &[("command/run_command.rs", command)],
        &[],
    )
}

#[test]
fn given_extension_trait_re_exported_by_a_prelude_under_underscore_or_another_name_when_globbed_then_the_call_is_a_user()
 {
    for reexport in [
        "pub(crate) use crate::util::SlugExt as _;",
        "pub(crate) use crate::util::SlugExt as Other;",
    ] {
        assert_eq!(
            read_prelude_entries(reexport),
            [
                build_row(
                    "CANDIDATE",
                    "case_sample::util::Invoice::to_slug",
                    &format!("{SLUG_EXT_PATH}:6"),
                    &build_users("RunCommand")
                ),
                build_advice(&format!("{SLUG_EXT_PATH}:6"), "RunCommand"),
            ],
            "{reexport}"
        );
    }
}

#[test]
fn given_extension_trait_imported_through_a_keyword_named_module_when_advised_then_the_call_is_a_user()
 {
    let command = "use crate::model::Invoice;\nuse crate::r#type::SlugExt as _;\npub(crate) struct RunCommand;\nimpl RunCommand {\npub(crate) fn run(&self, invoice: &Invoice) -> i64 { invoice.to_slug() }\n}";
    let entries = read_slug_entries(
        &format!("{SLUG_ROOT} mod r#type {{ pub(crate) use crate::util::SlugExt; }}"),
        &build_slug_ext("pub(crate) "),
        &[("command/run_command.rs", command)],
        &[],
    );
    assert_eq!(
        entries,
        [
            build_row(
                "CANDIDATE",
                "case_sample::util::Invoice::to_slug",
                &format!("{SLUG_EXT_PATH}:6"),
                &build_users("RunCommand")
            ),
            build_advice(&format!("{SLUG_EXT_PATH}:6"), "RunCommand"),
        ]
    );
}

#[test]
fn given_extension_impls_for_a_trait_object_a_mutable_slice_reference_and_a_tuple_with_a_lifetime_when_advised_then_the_rows_print_the_type_with_token_spacing()
 {
    let shape_ext = "pub(crate) trait Named {}\npub(crate) trait DynExt {\nfn dyn_len(&self) -> i64;\n}\nimpl DynExt for dyn Named {\nfn dyn_len(&self) -> i64 { 1 }\n}\npub(crate) trait SliceExt {\nfn first_two(&self) -> i64;\n}\nimpl<'a, T> SliceExt for &'a mut [T] {\nfn first_two(&self) -> i64 { 2 }\n}\npub(crate) trait PairExt {\nfn sum_pair(&self) -> i64;\n}\nimpl<'a> PairExt for (&'a str, u8) {\nfn sum_pair(&self) -> i64 { 3 }\n}";
    let entries = read_entries(
        "mod util { mod shape_ext; }",
        &[("util/shape_ext.rs", shape_ext)],
    );
    let path = "modules/sample/src/util/shape_ext.rs";
    assert_eq!(
        entries,
        [
            build_row(
                "UNKNOWN",
                "case_sample::util::&'a mut [T]::first_two",
                &format!("{path}:12"),
                ""
            ),
            build_row(
                "UNKNOWN",
                "case_sample::util::(&'a str, u8)::sum_pair",
                &format!("{path}:18"),
                ""
            ),
            build_row(
                "UNKNOWN",
                "case_sample::util::dyn Named::dyn_len",
                &format!("{path}:6"),
                ""
            ),
        ]
    );
}

fn read_unimported_slug_entries(command: &str) -> Vec<String> {
    read_slug_entries(
        &format!("{SLUG_ROOT} mod facade {{ pub(crate) use crate::util::SlugExt as TextExt; }}"),
        &build_slug_ext("pub(crate) "),
        &[("command/run_command.rs", command)],
        &[],
    )
}

fn build_slug_user_rows() -> Vec<String> {
    vec![
        build_row(
            "CANDIDATE",
            "case_sample::util::Invoice::to_slug",
            &format!("{SLUG_EXT_PATH}:6"),
            &build_users("RunCommand"),
        ),
        build_advice(&format!("{SLUG_EXT_PATH}:6"), "RunCommand"),
    ]
}

fn build_slug_uncertain_rows(users: &str) -> Vec<String> {
    vec![build_row(
        "UNCERTAIN",
        "case_sample::util::Invoice::to_slug",
        &format!("{SLUG_EXT_PATH}:6"),
        users,
    )]
}

#[test]
fn given_call_through_a_generic_bound_naming_the_extension_trait_when_the_trait_is_not_imported_then_the_call_is_a_user()
 {
    let entries = read_unimported_slug_entries(
        "pub(crate) struct RunCommand;\nimpl RunCommand {\npub(crate) fn run<T: ?Sized + crate::util::SlugExt>(&self, value: &T) -> i64 { value.to_slug() }\n}",
    );
    assert_eq!(entries, build_slug_user_rows());
}

#[test]
fn given_call_through_a_where_clause_bound_naming_the_extension_trait_when_the_trait_is_not_imported_then_the_call_is_a_user()
 {
    let entries = read_unimported_slug_entries(
        "pub(crate) struct RunCommand;\nimpl RunCommand {\npub(crate) fn run<T>(&self, value: &T) -> i64\nwhere\nT: crate::util::SlugExt,\n{ value.to_slug() }\n}",
    );
    assert_eq!(entries, build_slug_user_rows());
}

#[test]
fn given_call_through_an_impl_trait_parameter_naming_the_extension_trait_when_the_trait_is_not_imported_then_the_call_is_a_user()
 {
    let entries = read_unimported_slug_entries(
        "pub(crate) struct RunCommand;\nimpl RunCommand {\npub(crate) fn run(&self, value: &impl crate::util::SlugExt) -> i64 { value.to_slug() }\n}",
    );
    assert_eq!(entries, build_slug_user_rows());
}

#[test]
fn given_call_through_a_dyn_parameter_naming_the_extension_trait_when_the_trait_is_not_imported_then_the_call_is_a_user()
 {
    let entries = read_unimported_slug_entries(
        "pub(crate) struct RunCommand;\nimpl RunCommand {\npub(crate) fn run(&self, value: &dyn crate::util::SlugExt) -> i64 { value.to_slug() }\n}",
    );
    assert_eq!(entries, build_slug_user_rows());
}

#[test]
fn given_call_inside_an_impl_whose_generics_bound_the_extension_trait_when_the_trait_is_not_imported_then_the_call_is_a_user()
 {
    let entries = read_unimported_slug_entries(
        "pub(crate) struct RunCommand<T>(T);\nimpl<T: crate::util::SlugExt> RunCommand<T> {\npub(crate) fn run(&self) -> i64 { self.0.to_slug() }\n}",
    );
    assert_eq!(entries, build_slug_user_rows());
}

#[test]
fn given_bound_written_through_an_alias_of_the_extension_trait_when_the_trait_is_not_imported_then_the_call_is_a_user()
 {
    let entries = read_unimported_slug_entries(
        "pub(crate) struct RunCommand;\nimpl RunCommand {\npub(crate) fn run<T: crate::facade::TextExt>(&self, value: &T) -> i64 { value.to_slug() }\n}",
    );
    assert_eq!(entries, build_slug_user_rows());
}

#[test]
fn given_a_bound_on_one_function_when_another_function_calls_the_method_unbound_then_only_the_bounded_one_counts_and_the_row_is_uncertain()
 {
    let bounded = "pub(crate) struct RunCommand;\nimpl RunCommand {\npub(crate) fn run<T: crate::util::SlugExt>(&self, value: &T) -> i64 { value.to_slug() }\n}";
    let entries = read_slug_entries(
        TWO_COMMANDS_SLUG_ROOT,
        &build_slug_ext("pub(crate) "),
        &[
            ("command/run_command.rs", bounded),
            ("command/stop_command.rs", &build_stop_slug_command("")),
        ],
        &[],
    );
    assert_eq!(
        entries,
        build_slug_uncertain_rows(&build_users("RunCommand"))
    );
}

#[test]
fn given_bound_on_an_unrelated_trait_when_the_extension_trait_is_not_imported_then_the_call_is_not_a_user_and_the_row_is_uncertain()
 {
    let entries = read_unimported_slug_entries(
        "pub(crate) struct RunCommand;\nimpl RunCommand {\npub(crate) fn run<T: Clone>(&self, value: &T) -> i64 { value.to_slug() }\n}",
    );
    assert_eq!(entries, build_slug_uncertain_rows(""));
}

#[test]
fn given_glob_of_super_in_a_child_module_when_the_parent_privately_imports_the_trait_then_the_call_is_a_user()
 {
    for alias in ["_", "Hidden"] {
        let command = format!(
            "use crate::util::SlugExt as {alias};\npub(crate) struct RunCommand;\nmod inner {{\nuse super::*;\npub(crate) fn go(invoice: &crate::model::Invoice) -> i64 {{ invoice.to_slug() }}\n}}"
        );
        let entries = read_slug_entries(
            SLUG_ROOT,
            &build_slug_ext("pub(crate) "),
            &[("command/run_command.rs", &command)],
            &[],
        );
        assert_eq!(
            entries,
            [
                build_row(
                    "CANDIDATE",
                    "case_sample::util::Invoice::to_slug",
                    &format!("{SLUG_EXT_PATH}:6"),
                    RUN_COMMAND_PATH
                ),
                build_advice(&format!("{SLUG_EXT_PATH}:6"), RUN_COMMAND_PATH),
            ],
            "{alias}"
        );
    }
}

#[test]
fn given_glob_of_a_sibling_module_when_that_module_privately_imports_the_trait_then_the_call_is_not_a_user_and_the_row_is_uncertain()
 {
    let entries = read_slug_entries(
        &format!("{SLUG_ROOT} mod other {{ use crate::util::SlugExt as _; }}"),
        &build_slug_ext("pub(crate) "),
        &[(
            "command/run_command.rs",
            "use crate::other::*;\npub(crate) struct RunCommand;\nimpl RunCommand {\npub(crate) fn run(&self, value: &String) -> i64 { value.to_slug() }\n}",
        )],
        &[],
    );
    assert_eq!(entries, build_slug_uncertain_rows(""));
}

#[test]
fn given_extension_impls_for_an_array_an_associated_type_binding_an_extern_function_and_a_function_pointer_when_advised_then_the_rows_print_the_type_with_token_spacing()
 {
    let shape_ext = "pub(crate) trait Source {\ntype Item;\n}\npub(crate) trait ArrayExt {\nfn array_sum(&self) -> i64;\n}\nimpl ArrayExt for [u8; 4] {\nfn array_sum(&self) -> i64 { 1 }\n}\npub(crate) trait IterExt {\nfn iter_sum(&self) -> i64;\n}\nimpl IterExt for dyn Source<Item = u8> {\nfn iter_sum(&self) -> i64 { 2 }\n}\npub(crate) trait ExternExt {\nfn extern_sum(&self) -> i64;\n}\nimpl ExternExt for extern \"C\" fn() {\nfn extern_sum(&self) -> i64 { 3 }\n}\npub(crate) trait PointerExt {\nfn pointer_sum(&self) -> i64;\n}\nimpl PointerExt for fn(i32) -> i64 {\nfn pointer_sum(&self) -> i64 { 4 }\n}";
    let entries = read_entries(
        "mod util { mod shape_ext; }",
        &[("util/shape_ext.rs", shape_ext)],
    );
    let path = "modules/sample/src/util/shape_ext.rs";
    assert_eq!(
        entries,
        [
            build_row(
                "UNKNOWN",
                "case_sample::util::[u8; 4]::array_sum",
                &format!("{path}:8"),
                ""
            ),
            build_row(
                "UNKNOWN",
                "case_sample::util::dyn Source<Item = u8>::iter_sum",
                &format!("{path}:14"),
                ""
            ),
            build_row(
                "UNKNOWN",
                "case_sample::util::extern \"C\" fn()::extern_sum",
                &format!("{path}:20"),
                ""
            ),
            build_row(
                "UNKNOWN",
                "case_sample::util::fn(i32) -> i64::pointer_sum",
                &format!("{path}:26"),
                ""
            ),
        ]
    );
}

#[test]
fn given_bound_on_a_trait_that_has_the_extension_trait_as_a_supertrait_when_the_trait_is_not_imported_then_the_call_is_a_user()
 {
    for supertraits in [
        "pub(crate) trait Sub: crate::util::SlugExt {}",
        "pub(crate) trait Sub where Self: crate::util::SlugExt {}",
        "pub(crate) trait Base: crate::util::SlugExt {}\npub(crate) trait Sub: Base {}",
    ] {
        let command = format!(
            "{supertraits}\npub(crate) struct RunCommand;\nimpl RunCommand {{\npub(crate) fn run<T: Sub>(&self, value: &T) -> i64 {{ value.to_slug() }}\n}}"
        );
        assert_eq!(
            read_unimported_slug_entries(&command),
            build_slug_user_rows(),
            "{supertraits}"
        );
    }
}

#[test]
fn given_default_body_of_a_trait_with_the_extension_trait_as_a_supertrait_when_the_trait_is_not_imported_then_the_call_is_a_user()
 {
    let entries = read_unimported_slug_entries(
        "pub(crate) struct RunCommand;\npub(crate) trait Foo: crate::util::SlugExt {\nfn go(&self) -> i64 { self.to_slug() }\n}",
    );
    assert_eq!(
        entries,
        [
            build_row(
                "CANDIDATE",
                "case_sample::util::Invoice::to_slug",
                &format!("{SLUG_EXT_PATH}:6"),
                RUN_COMMAND_PATH
            ),
            build_advice(&format!("{SLUG_EXT_PATH}:6"), RUN_COMMAND_PATH),
        ]
    );
}

#[test]
fn given_call_through_a_boxed_dyn_field_naming_the_extension_trait_when_the_trait_is_not_imported_then_the_row_is_uncertain()
 {
    let entries = read_unimported_slug_entries(
        "pub(crate) struct RunCommand {\ninner: Box<dyn crate::util::SlugExt>,\n}\nimpl RunCommand {\npub(crate) fn run(&self) -> i64 { self.inner.to_slug() }\n}",
    );
    assert_eq!(entries, build_slug_uncertain_rows(""));
}

#[test]
fn given_glob_of_super_whose_parent_globs_a_prelude_that_re_exports_the_trait_as_underscore_then_the_call_is_a_user()
 {
    let command = "use crate::prelude::*;\npub(crate) struct RunCommand;\nmod inner {\nuse super::*;\npub(crate) fn go(invoice: &crate::model::Invoice) -> i64 { invoice.to_slug() }\n}";
    let entries = read_slug_entries(
        &format!("{SLUG_ROOT} mod prelude {{ pub(crate) use crate::util::SlugExt as _; }}"),
        &build_slug_ext("pub(crate) "),
        &[("command/run_command.rs", command)],
        &[],
    );
    assert_eq!(
        entries,
        [
            build_row(
                "CANDIDATE",
                "case_sample::util::Invoice::to_slug",
                &format!("{SLUG_EXT_PATH}:6"),
                RUN_COMMAND_PATH
            ),
            build_advice(&format!("{SLUG_EXT_PATH}:6"), RUN_COMMAND_PATH),
        ]
    );
}

#[test]
fn given_extension_impls_for_a_one_element_tuple_and_a_qualified_path_with_nested_generics_when_advised_then_the_rows_print_the_type_with_token_spacing()
 {
    let shape_ext = "pub(crate) trait SingleExt {\nfn single_len(&self) -> i64;\n}\nimpl<T> SingleExt for (T,) {\nfn single_len(&self) -> i64 { 1 }\n}\npub(crate) trait Tr {\ntype Out;\n}\npub(crate) trait OutExt {\nfn out_len(&self) -> i64;\n}\nimpl<T> OutExt for <Vec<Vec<T>> as Tr>::Out {\nfn out_len(&self) -> i64 { 2 }\n}";
    let entries = read_entries(
        "mod util { mod shape_ext; }",
        &[("util/shape_ext.rs", shape_ext)],
    );
    let path = "modules/sample/src/util/shape_ext.rs";
    assert_eq!(
        entries,
        [
            build_row(
                "UNKNOWN",
                "case_sample::util::(T,)::single_len",
                &format!("{path}:5"),
                ""
            ),
            build_row(
                "UNKNOWN",
                "case_sample::util::<Vec<Vec<T>> as Tr>::Out::out_len",
                &format!("{path}:14"),
                ""
            ),
        ]
    );
}

const STR_ROOT: &str = "mod command { pub(crate) use run_command::RunCommand; mod run_command; } mod util { pub(crate) use str_ext::StrExt; mod str_ext; }";
const STR_EXT: &str = "pub(crate) trait StrExt {\nfn slug(&self) -> i64;\n}\nimpl StrExt for str {\nfn slug(&self) -> i64 { 1 }\n}";
const STR_EXT_PATH: &str = "modules/sample/src/util/str_ext.rs";

fn read_str_entries(command: &str) -> Vec<String> {
    read_entries(
        STR_ROOT,
        &[
            ("util/str_ext.rs", STR_EXT),
            ("command/run_command.rs", command),
        ],
    )
}

fn build_str_user_rows() -> Vec<String> {
    vec![
        build_row(
            "CANDIDATE",
            "case_sample::util::str::slug",
            &format!("{STR_EXT_PATH}:5"),
            &build_users("RunCommand"),
        ),
        build_advice(&format!("{STR_EXT_PATH}:5"), "RunCommand"),
    ]
}

fn build_str_command(import: &str, generics: &str, parameters: &str, body: &str) -> String {
    format!(
        "{import}pub(crate) struct RunCommand;\nimpl RunCommand {{\npub(crate) fn run{generics}(&self{parameters}) -> i64 {{ {body} }}\n}}"
    )
}

#[test]
fn given_path_form_calls_of_an_extension_method_on_a_foreign_head_when_the_trait_is_imported_then_the_call_is_a_user()
 {
    let command = build_str_command(
        "use crate::util::StrExt;\n",
        "",
        ", text: &str",
        "str::slug(text)",
    );
    assert_eq!(read_str_entries(&command), build_str_user_rows());
}

#[test]
fn given_path_call_through_a_generic_parameter_bounded_by_the_extension_trait_when_the_trait_is_not_imported_then_the_call_is_a_user()
 {
    let command = build_str_command(
        "",
        "<T: crate::util::StrExt>",
        ", value: &T",
        "T::slug(value)",
    );
    assert_eq!(read_str_entries(&command), build_str_user_rows());
}

#[test]
fn given_path_form_calls_of_an_extension_method_when_the_trait_is_neither_imported_nor_bound_then_the_row_is_uncertain_without_users()
 {
    for (generics, parameters, body) in [
        (
            "",
            ", names: &[String]",
            "names.iter().map(String::slug).sum()",
        ),
        ("", ", text: &str", "str::slug(text)"),
        ("<T>", ", value: &T", "T::slug(value)"),
    ] {
        let command = build_str_command("", generics, parameters, body);
        assert_eq!(
            read_str_entries(&command),
            [build_row(
                "UNCERTAIN",
                "case_sample::util::str::slug",
                &format!("{STR_EXT_PATH}:5"),
                ""
            )],
            "{body}"
        );
    }
}

#[test]
fn given_self_path_call_to_a_default_method_in_an_inherent_impl_when_the_trait_is_imported_then_the_call_is_a_user()
 {
    let command = "use crate::util::SlugExt;\npub(crate) struct RunCommand;\nimpl SlugExt for RunCommand {}\nimpl RunCommand {\npub(crate) fn run(&self) -> i64 { Self::describe(self) }\n}";
    let entries = read_slug_entries(
        SLUG_ROOT,
        &build_default_slug_ext("pub(crate) "),
        &[("command/run_command.rs", command)],
        &[],
    );
    assert_eq!(
        entries,
        [
            build_row(
                "CANDIDATE",
                "case_sample::util::SlugExt::describe",
                &format!("{SLUG_EXT_PATH}:3"),
                &build_users("RunCommand")
            ),
            build_advice(&format!("{SLUG_EXT_PATH}:3"), "RunCommand"),
        ]
    );
}

#[test]
fn given_self_path_call_inside_the_impl_of_a_subtrait_when_the_extension_trait_is_imported_then_the_call_is_a_user()
 {
    let command = "use crate::model::Invoice;\nuse crate::util::SlugExt;\npub(crate) trait Sub: SlugExt {\nfn go(&self) -> i64;\n}\nimpl Sub for Invoice {\nfn go(&self) -> i64 { Self::describe(self) }\n}\npub(crate) struct RunCommand;";
    let entries = read_slug_entries(
        SLUG_ROOT,
        &build_default_slug_ext("pub(crate) "),
        &[("command/run_command.rs", command)],
        &[],
    );
    assert_eq!(
        entries,
        [
            build_row(
                "CANDIDATE",
                "case_sample::util::SlugExt::describe",
                &format!("{SLUG_EXT_PATH}:3"),
                &build_users("Invoice")
            ),
            build_advice(&format!("{SLUG_EXT_PATH}:3"), "Invoice"),
        ]
    );
}

#[test]
fn given_self_path_call_inside_an_impl_for_a_type_alias_when_the_trait_is_imported_then_the_call_is_a_user()
 {
    let command = "use crate::model::Invoice;\nuse crate::util::SlugExt;\ntype Alias = Invoice;\npub(crate) trait Foo {\nfn go(&self) -> i64;\n}\nimpl Foo for Alias {\nfn go(&self) -> i64 { Self::to_slug(self) }\n}\npub(crate) struct RunCommand;";
    let entries = read_slug_entries(
        SLUG_ROOT,
        &build_slug_ext("pub(crate) "),
        &[("command/run_command.rs", command)],
        &[],
    );
    assert_eq!(
        entries,
        [
            build_row(
                "CANDIDATE",
                "case_sample::util::Invoice::to_slug",
                &format!("{SLUG_EXT_PATH}:6"),
                &build_users("Alias")
            ),
            build_advice(&format!("{SLUG_EXT_PATH}:6"), "Alias"),
        ]
    );
}

#[test]
fn given_self_path_call_inside_an_impl_for_a_type_alias_when_the_trait_is_not_imported_then_the_row_is_uncertain()
 {
    let command = "use crate::model::Invoice;\ntype Alias = Invoice;\npub(crate) trait Foo {\nfn go(&self) -> i64;\n}\nimpl Foo for Alias {\nfn go(&self) -> i64 { Self::to_slug(self) }\n}\npub(crate) struct RunCommand;";
    let entries = read_slug_entries(
        SLUG_ROOT,
        &build_slug_ext("pub(crate) "),
        &[("command/run_command.rs", command)],
        &[],
    );
    assert_eq!(entries, build_slug_uncertain_rows(""));
}

#[test]
fn given_self_path_call_in_a_trait_default_body_with_a_self_bound_on_the_extension_trait_when_not_imported_then_the_call_is_a_user()
 {
    let entries = read_unimported_slug_entries(
        "pub(crate) struct RunCommand;\npub(crate) trait Foo where Self: crate::util::SlugExt {\nfn go(&self) -> i64 { Self::to_slug(self) }\n}",
    );
    assert_eq!(
        entries,
        [
            build_row(
                "CANDIDATE",
                "case_sample::util::Invoice::to_slug",
                &format!("{SLUG_EXT_PATH}:6"),
                RUN_COMMAND_PATH
            ),
            build_advice(&format!("{SLUG_EXT_PATH}:6"), RUN_COMMAND_PATH),
        ]
    );
}

fn read_two_crate_entries(visibility: &str, module: &str) -> Vec<String> {
    let first_ext = format!(
        "{visibility}trait FirstExt {{\nfn first(&self) -> i64;\n}}\nimpl FirstExt for i64 {{\nfn first(&self) -> i64 {{ 1 }}\n}}"
    );
    let context = crate::test::module::util::read_workspace_shape_context_with_files(
        &[
            (
                "slug_core",
                "",
                &format!("{module} util {{ mod first_ext; }}"),
            ),
            (
                "slug_app",
                "slug_core={path=\"../slug_core\"}\n",
                "pub fn run(values: &[i64]) -> bool { values.first().is_some() }",
            ),
        ],
        &[("slug_core/src/util/first_ext.rs", &first_ext)],
    );
    list_entries(&context)
}

#[test]
fn given_non_pub_extension_trait_when_another_crate_calls_a_same_named_method_then_the_call_is_neither_a_user_nor_uncertainty()
 {
    assert_eq!(
        read_two_crate_entries("pub(crate) ", "mod"),
        [build_row(
            "UNKNOWN",
            "slug_core::util::i64::first",
            "slug_core/src/util/first_ext.rs:5",
            ""
        )]
    );
}

#[test]
fn given_pub_extension_trait_when_another_crate_calls_a_same_named_method_without_the_trait_then_the_row_is_uncertain()
 {
    assert_eq!(
        read_two_crate_entries("pub ", "pub mod"),
        [build_row(
            "UNCERTAIN",
            "slug_core::util::i64::first",
            "slug_core/src/util/first_ext.rs:5",
            ""
        )]
    );
}

fn build_invoice_run(body: &str) -> String {
    format!(
        "pub(crate) struct RunCommand;\nimpl RunCommand {{\npub(crate) fn run(&self, invoice: &crate::model::Invoice) -> bool {{\n{body}\n}}\n}}"
    )
}

fn build_slug_unknown_rows() -> Vec<String> {
    vec![build_row(
        "UNKNOWN",
        "case_sample::util::Invoice::to_slug",
        &format!("{SLUG_EXT_PATH}:6"),
        "",
    )]
}

fn build_invoice_uncertain() -> Vec<String> {
    vec![build_row(
        "UNCERTAIN",
        "case_sample::util::Invoice::is_settled",
        &format!("{INVOICE_EXT_PATH}:3"),
        "",
    )]
}

#[test]
fn given_path_call_whose_head_is_imported_by_a_function_local_use_when_advised_then_the_call_is_a_user()
 {
    let entries = read_invoice_entries(
        &build_invoice_run("use crate::model::Invoice;\nInvoice::is_settled(invoice)"),
        &[],
    );
    assert_eq!(entries, build_invoice_candidate());
}

#[test]
fn given_path_call_whose_head_is_a_block_local_alias_or_a_renamed_local_use_when_advised_then_the_call_is_a_user()
 {
    for body in [
        "type Alias = crate::model::Invoice;\nAlias::is_settled(invoice)",
        "use crate::model::Invoice as Inv;\nInv::is_settled(invoice)",
    ] {
        assert_eq!(
            read_invoice_entries(&build_invoice_run(body), &[]),
            build_invoice_candidate(),
            "{body}"
        );
    }
}

#[test]
fn given_path_call_whose_head_is_bound_by_a_macro_generated_local_when_advised_then_the_row_is_uncertain_not_dropped()
 {
    let command = build_invoice_run("make_alias!();\nGen::is_settled(invoice)");
    let context = read_shape_context(
        INVOICE_ROOT,
        &[
            ("model/invoice.rs", INVOICE_STRUCT),
            ("util/invoice_ext.rs", INVOICE_EXT),
            ("command/run_command.rs", command.as_str()),
        ],
    );
    let unresolved: Vec<&str> = context
        .indexes
        .iter()
        .flat_map(|index| index.unanalysable.iter())
        .map(|source| source.subject.as_str())
        .collect();
    assert_eq!(unresolved, ["Gen :: is_settled"]);
    assert_eq!(list_entries(&context), build_invoice_uncertain());
}

#[test]
fn given_qualified_path_call_with_the_type_in_the_qself_position_zero_when_advised_then_the_call_is_a_user()
 {
    let command = "use crate::model::Invoice;\npub(crate) struct RunCommand;\nimpl RunCommand {\npub(crate) fn run(&self, invoice: &Invoice) -> bool { <Invoice>::is_settled(invoice) }\n}";
    assert_eq!(
        read_invoice_entries(command, &[]),
        build_invoice_candidate()
    );
}

#[test]
fn given_self_call_in_an_inherent_impl_reached_through_a_renamed_import_or_a_type_alias_when_advised_then_the_call_is_a_user_of_the_resolved_type()
 {
    for (imports, label) in [
        ("use crate::model::Invoice as Inv;\n", "Inv"),
        (
            "use crate::model::Invoice;\ntype Alias = Invoice;\n",
            "Alias",
        ),
    ] {
        let command = format!(
            "{imports}pub(crate) struct RunCommand;\nimpl {label} {{\npub(crate) fn probe(&self) -> bool {{ Self::is_settled(self) }}\n}}"
        );
        assert_eq!(
            read_invoice_entries(&command, &[]),
            [
                build_row(
                    "CANDIDATE",
                    "case_sample::util::Invoice::is_settled",
                    &format!("{INVOICE_EXT_PATH}:3"),
                    &build_users(label)
                ),
                build_advice(&format!("{INVOICE_EXT_PATH}:3"), label),
            ],
            "{label}"
        );
    }
}

const OTHER_MODEL: &str = "mod model { pub(crate) use invoice::Invoice; pub(crate) use other::Other; mod invoice; mod other; } mod command { pub(crate) use run_command::RunCommand; mod run_command; }";

fn read_other_slug_entries(command: &str) -> Vec<String> {
    read_entries(
        &format!("{OTHER_MODEL} mod util {{ pub(crate) use slug_ext::SlugExt; mod slug_ext; }}"),
        &[
            ("model/invoice.rs", INVOICE_STRUCT),
            ("model/other.rs", "pub(crate) struct Other;"),
            ("util/slug_ext.rs", &build_slug_ext("pub(crate) ")),
            ("command/run_command.rs", command),
        ],
    )
}

fn read_other_builder_entries(command: &str) -> Vec<String> {
    read_entries(
        &format!("{OTHER_MODEL} mod util {{ mod invoice_ext; }}"),
        &[
            ("model/invoice.rs", INVOICE_STRUCT),
            ("model/other.rs", "pub(crate) struct Other;"),
            (
                "util/invoice_ext.rs",
                "use crate::model::Invoice;\nimpl Invoice {\npub(crate) fn builder() -> i64 { 1 }\n}",
            ),
            ("command/run_command.rs", command),
        ],
    )
}

#[test]
fn given_path_call_of_a_same_named_method_on_a_different_workspace_type_when_advised_then_it_is_not_a_user_of_the_trait_member()
 {
    let other = "use crate::model::Other;\nuse crate::util::SlugExt;\npub(crate) struct RunCommand;\nimpl RunCommand {\npub(crate) fn run(&self, other: &Other) -> i64 { Other::to_slug(other) }\n}";
    assert_eq!(read_other_slug_entries(other), build_slug_unknown_rows());
    let invoice = "use crate::model::Invoice;\nuse crate::util::SlugExt;\npub(crate) struct RunCommand;\nimpl RunCommand {\npub(crate) fn run(&self, invoice: &Invoice) -> i64 { Invoice::to_slug(invoice) }\n}";
    assert_eq!(read_other_slug_entries(invoice), build_slug_user_rows());
}

#[test]
fn given_path_call_of_a_same_named_associated_function_on_a_different_workspace_type_when_advised_then_it_is_not_a_user_of_the_inherent_member()
 {
    let other = "use crate::model::Other;\npub(crate) struct RunCommand;\nimpl RunCommand {\npub(crate) fn run(&self) -> i64 { Other::builder() }\n}";
    assert_eq!(
        read_other_builder_entries(other),
        [build_row(
            "UNKNOWN",
            "case_sample::util::Invoice::builder",
            &format!("{INVOICE_EXT_PATH}:3"),
            ""
        )]
    );
    let invoice = "use crate::model::Invoice;\npub(crate) struct RunCommand;\nimpl RunCommand {\npub(crate) fn run(&self) -> i64 { Invoice::builder() }\n}";
    assert_eq!(
        read_other_builder_entries(invoice),
        [
            build_row(
                "CANDIDATE",
                "case_sample::util::Invoice::builder",
                &format!("{INVOICE_EXT_PATH}:3"),
                &build_users("RunCommand")
            ),
            build_advice(&format!("{INVOICE_EXT_PATH}:3"), "RunCommand"),
        ]
    );
}

#[test]
fn given_self_call_in_an_impl_of_a_different_workspace_type_when_advised_then_it_is_not_a_user_of_the_inherent_member()
 {
    let command = "use crate::model::Other;\npub(crate) struct RunCommand;\nimpl Other {\npub(crate) fn probe(&self) -> bool { Self::builder() }\n}";
    assert_eq!(
        read_other_builder_entries(command),
        [build_row(
            "UNKNOWN",
            "case_sample::util::Invoice::builder",
            &format!("{INVOICE_EXT_PATH}:3"),
            ""
        )]
    );
}

fn build_str_uncertain_rows() -> Vec<String> {
    vec![build_row(
        "UNCERTAIN",
        "case_sample::util::str::slug",
        &format!("{STR_EXT_PATH}:5"),
        "",
    )]
}

#[test]
fn given_path_form_calls_on_a_foreign_head_without_an_impl_of_the_trait_when_the_trait_is_imported_then_the_row_is_uncertain_without_users()
 {
    let import = "use crate::util::StrExt;\n";
    for (parameters, body) in [
        (", names: &[String]", "names.iter().map(String::slug).sum()"),
        (", number: &i64", "i64::slug(number)"),
    ] {
        let command = build_str_command(import, "", parameters, body);
        assert_eq!(
            read_str_entries(&command),
            build_str_uncertain_rows(),
            "{body}"
        );
    }
}

#[test]
fn given_path_call_through_a_generic_parameter_with_an_unrelated_bound_when_the_trait_is_imported_then_the_row_is_uncertain_without_users()
 {
    let command = build_str_command(
        "use crate::util::StrExt;\n",
        "<T: Clone>",
        ", value: &T",
        "T::slug(value)",
    );
    assert_eq!(read_str_entries(&command), build_str_uncertain_rows());
}

#[test]
fn given_self_call_of_an_extension_method_in_an_impl_of_a_workspace_type_without_an_impl_of_the_trait_when_the_trait_is_imported_then_it_is_not_a_user_of_the_member()
 {
    let other = "use crate::model::Other;\nuse crate::util::SlugExt;\npub(crate) struct RunCommand;\nimpl Other {\npub(crate) fn probe(&self) -> i64 { Self::to_slug(self) }\n}";
    assert_eq!(read_other_slug_entries(other), build_slug_unknown_rows());
    let invoice = "use crate::model::Invoice;\nuse crate::util::SlugExt;\npub(crate) struct RunCommand;\nimpl Invoice {\npub(crate) fn probe(&self) -> i64 { Self::to_slug(self) }\n}";
    assert_eq!(
        read_other_slug_entries(invoice),
        [
            build_row(
                "CANDIDATE",
                "case_sample::util::Invoice::to_slug",
                &format!("{SLUG_EXT_PATH}:6"),
                &build_users("Invoice")
            ),
            build_advice(&format!("{SLUG_EXT_PATH}:6"), "Invoice"),
        ]
    );
}

#[test]
fn given_path_call_on_a_workspace_type_with_an_impl_of_the_trait_when_the_trait_is_not_in_scope_then_the_row_is_uncertain_without_users()
 {
    let command = "use crate::model::Invoice;\npub(crate) struct RunCommand;\nimpl RunCommand {\npub(crate) fn run(&self, invoice: &Invoice) -> i64 { Invoice::to_slug(invoice) }\n}";
    let entries = read_slug_entries(
        SLUG_ROOT,
        &build_slug_ext("pub(crate) "),
        &[("command/run_command.rs", command)],
        &[],
    );
    assert_eq!(entries, build_slug_uncertain_rows(""));
}

#[test]
fn given_path_call_through_a_subtrait_of_the_extension_trait_when_advised_then_the_row_is_uncertain_without_users()
 {
    let command = "use crate::model::Invoice;\nuse crate::util::SlugExt;\npub(crate) trait Sub: SlugExt {\nfn go(&self) -> i64;\n}\nimpl Sub for Invoice {\nfn go(&self) -> i64 { 1 }\n}\npub(crate) struct RunCommand;\nimpl RunCommand {\npub(crate) fn run(&self, invoice: &Invoice) -> i64 { Sub::to_slug(invoice) }\n}";
    let entries = read_slug_entries(
        SLUG_ROOT,
        &build_slug_ext("pub(crate) "),
        &[("command/run_command.rs", command)],
        &[],
    );
    assert_eq!(entries, build_slug_uncertain_rows(""));
}

#[test]
fn given_path_call_naming_an_unrelated_workspace_trait_when_advised_then_it_is_not_a_user_of_the_member()
 {
    for body in [
        "Unrelated::to_slug(invoice)",
        "<Invoice as Unrelated>::to_slug(invoice)",
    ] {
        let command = format!(
            "use crate::model::Invoice;\nuse crate::util::SlugExt;\npub(crate) trait Unrelated {{}}\nimpl Unrelated for Invoice {{}}\npub(crate) struct RunCommand;\nimpl RunCommand {{\npub(crate) fn run(&self, invoice: &Invoice) -> i64 {{ {body} }}\n}}"
        );
        let entries = read_slug_entries(
            SLUG_ROOT,
            &build_slug_ext("pub(crate) "),
            &[("command/run_command.rs", &command)],
            &[],
        );
        assert_eq!(entries, build_slug_unknown_rows(), "{body}");
    }
}

#[test]
fn given_explicit_trait_path_call_when_the_trait_is_not_imported_then_the_call_is_a_user() {
    for body in [
        "crate::util::SlugExt::to_slug(invoice)",
        "<Invoice as crate::util::SlugExt>::to_slug(invoice)",
    ] {
        let command = format!(
            "use crate::model::Invoice;\npub(crate) struct RunCommand;\nimpl RunCommand {{\npub(crate) fn run(&self, invoice: &Invoice) -> i64 {{ {body} }}\n}}"
        );
        let entries = read_slug_entries(
            SLUG_ROOT,
            &build_slug_ext("pub(crate) "),
            &[("command/run_command.rs", &command)],
            &[],
        );
        assert_eq!(entries, build_slug_user_rows(), "{body}");
    }
}

#[test]
fn given_self_call_in_the_default_body_of_an_unrelated_trait_when_the_extension_trait_is_imported_then_the_row_is_uncertain_without_users()
 {
    let command = "use crate::util::SlugExt;\npub(crate) struct RunCommand;\npub(crate) trait Foo {\nfn go(&self) -> i64 { Self::to_slug(self) }\n}";
    let entries = read_slug_entries(
        SLUG_ROOT,
        &build_slug_ext("pub(crate) "),
        &[("command/run_command.rs", command)],
        &[],
    );
    assert_eq!(entries, build_slug_uncertain_rows(""));
}

const NAMED_ROOT: &str = "mod model { pub(crate) use invoice::Invoice; mod invoice; } mod command { pub(crate) use run_command::RunCommand; mod run_command; } mod util { pub(crate) use named_ext::Named; mod named_ext; }";
const NAMED_EXT: &str = "pub(crate) trait Named {\nfn name(&self) -> i64;\n}\nimpl dyn Named {\npub(crate) fn describe(&self) -> i64 { 1 }\n}";
const NAMED_EXT_PATH: &str = "modules/sample/src/util/named_ext.rs";

fn read_named_entries(command: &str) -> Vec<String> {
    read_entries(
        NAMED_ROOT,
        &[
            ("model/invoice.rs", INVOICE_STRUCT),
            ("util/named_ext.rs", NAMED_EXT),
            ("command/run_command.rs", command),
        ],
    )
}

fn build_named_user_rows(label: &str) -> Vec<String> {
    vec![
        build_row(
            "CANDIDATE",
            "case_sample::util::dyn Named::describe",
            &format!("{NAMED_EXT_PATH}:5"),
            &build_users(label),
        ),
        build_advice(&format!("{NAMED_EXT_PATH}:5"), label),
    ]
}

#[test]
fn given_qualified_path_call_on_the_trait_object_type_of_an_inherent_impl_when_advised_then_the_call_is_a_user()
 {
    let command = "use crate::util::Named;\npub(crate) struct RunCommand;\nimpl RunCommand {\npub(crate) fn run(&self, value: &dyn Named) -> i64 { <dyn Named>::describe(value) }\n}";
    assert_eq!(
        read_named_entries(command),
        build_named_user_rows("RunCommand")
    );
}

#[test]
fn given_self_call_in_an_impl_of_the_trait_object_type_of_an_inherent_impl_when_advised_then_the_call_is_a_user()
 {
    let command = "use crate::util::Named;\npub(crate) struct RunCommand;\nimpl dyn Named {\npub(crate) fn probe(&self) -> i64 { Self::describe(self) }\n}";
    assert_eq!(
        read_named_entries(command),
        build_named_user_rows("dyn Named")
    );
}

#[test]
fn given_path_call_on_a_workspace_type_of_a_member_of_a_trait_object_impl_when_advised_then_it_is_not_a_user_of_the_member()
 {
    let command = "use crate::model::Invoice;\npub(crate) struct RunCommand;\nimpl RunCommand {\npub(crate) fn run(&self, invoice: &Invoice) -> i64 { Invoice::describe(invoice) }\n}";
    assert_eq!(
        read_named_entries(command),
        [build_row(
            "UNKNOWN",
            "case_sample::util::dyn Named::describe",
            &format!("{NAMED_EXT_PATH}:5"),
            ""
        )]
    );
}

const DYN_ROOT: &str = "mod command { pub(crate) use run_command::RunCommand; mod run_command; } mod util { pub(crate) use dyn_ext::{DynExt, Named, Other}; mod dyn_ext; }";
const DYN_EXT: &str = "pub(crate) trait Named {}\npub(crate) trait Other {}\npub(crate) trait DynExt {\nfn dyn_len(&self) -> i64;\n}\nimpl DynExt for dyn Named {\nfn dyn_len(&self) -> i64 { 1 }\n}";
const DYN_EXT_PATH: &str = "modules/sample/src/util/dyn_ext.rs";

fn read_dyn_entries(trait_object: &str) -> Vec<String> {
    let command = format!(
        "use crate::util::{{DynExt, Named, Other}};\npub(crate) struct RunCommand;\nimpl RunCommand {{\npub(crate) fn run(&self, value: &dyn {trait_object}) -> i64 {{ <dyn {trait_object}>::dyn_len(value) }}\n}}"
    );
    read_entries(
        DYN_ROOT,
        &[
            ("util/dyn_ext.rs", DYN_EXT),
            ("command/run_command.rs", &command),
        ],
    )
}

#[test]
fn given_qualified_path_call_on_a_trait_object_with_an_impl_of_the_extension_trait_when_the_trait_is_imported_then_the_call_is_a_user()
 {
    assert_eq!(
        read_dyn_entries("Named"),
        [
            build_row(
                "CANDIDATE",
                "case_sample::util::dyn Named::dyn_len",
                &format!("{DYN_EXT_PATH}:7"),
                &build_users("RunCommand")
            ),
            build_advice(&format!("{DYN_EXT_PATH}:7"), "RunCommand"),
        ]
    );
}

#[test]
fn given_qualified_path_call_on_a_trait_object_without_an_impl_of_the_extension_trait_when_the_trait_is_imported_then_the_row_is_uncertain_without_users()
 {
    assert_eq!(
        read_dyn_entries("Other"),
        [build_row(
            "UNCERTAIN",
            "case_sample::util::dyn Named::dyn_len",
            &format!("{DYN_EXT_PATH}:7"),
            ""
        )]
    );
}

#[test]
fn given_inherent_member_named_default_when_the_call_names_the_default_trait_then_it_is_not_a_user_of_the_member()
 {
    for body in [
        "Default::default()",
        "<Invoice as Default>::default()",
        "<Self as Default>::default()",
    ] {
        let impl_head = if body.contains("Self") {
            "impl Invoice"
        } else {
            "impl RunCommand"
        };
        let command = format!(
            "use crate::model::Invoice;\npub(crate) struct RunCommand;\n{impl_head} {{\npub(crate) fn probe() -> i64 {{ {body} }}\n}}"
        );
        let entries = read_entries(
            INVOICE_ROOT,
            &[
                ("model/invoice.rs", INVOICE_STRUCT),
                (
                    "util/invoice_ext.rs",
                    "use crate::model::Invoice;\nimpl Invoice {\npub(crate) fn default() -> i64 { 1 }\n}",
                ),
                ("command/run_command.rs", &command),
            ],
        );
        assert_eq!(
            entries,
            [build_row(
                "UNKNOWN",
                "case_sample::util::Invoice::default",
                &format!("{INVOICE_EXT_PATH}:3"),
                ""
            )],
            "{body}"
        );
    }
}

#[test]
fn given_extension_trait_member_named_default_when_the_call_names_the_default_trait_then_it_is_not_a_user_of_the_member()
 {
    let slug_ext = "use crate::model::Invoice;\npub(crate) trait SlugExt {\nfn default() -> i64;\n}\nimpl SlugExt for Invoice {\nfn default() -> i64 { 1 }\n}";
    for body in ["Default::default()", "<Invoice as Default>::default()"] {
        let command = format!(
            "use crate::model::Invoice;\nuse crate::util::SlugExt;\npub(crate) struct RunCommand;\nimpl RunCommand {{\npub(crate) fn run(&self) -> i64 {{ {body} }}\n}}"
        );
        let entries = read_slug_entries(
            SLUG_ROOT,
            slug_ext,
            &[("command/run_command.rs", &command)],
            &[],
        );
        assert_eq!(
            entries,
            [build_row(
                "UNKNOWN",
                "case_sample::util::Invoice::default",
                &format!("{SLUG_EXT_PATH}:6"),
                ""
            )],
            "{body}"
        );
    }
}

#[test]
fn given_path_call_of_an_inherent_member_name_on_a_foreign_head_when_advised_then_it_is_not_a_user_of_the_member()
 {
    for body in [
        "String::is_settled(invoice)",
        "i64::is_settled(1)",
        "std::string::String::is_settled(invoice)",
    ] {
        assert_eq!(
            read_invoice_entries(&build_invoice_run(body), &[]),
            [build_row(
                "UNKNOWN",
                "case_sample::util::Invoice::is_settled",
                &format!("{INVOICE_EXT_PATH}:3"),
                ""
            )],
            "{body}"
        );
    }
}

#[test]
fn given_path_call_of_an_inherent_member_name_on_a_generic_head_when_advised_then_the_row_is_uncertain_without_users()
 {
    let command = "pub(crate) struct RunCommand;\nimpl RunCommand {\npub(crate) fn run<T>(&self, value: &T) -> bool { T::is_settled(value) }\n}";
    assert_eq!(
        read_invoice_entries(command, &[]),
        build_invoice_uncertain()
    );
}

#[test]
fn given_path_call_whose_head_is_a_block_local_type_the_index_does_not_resolve_when_advised_then_the_row_is_uncertain_without_users()
 {
    assert_eq!(
        read_invoice_entries(
            &build_invoice_run("struct Gen;\nGen::is_settled(invoice)"),
            &[]
        ),
        build_invoice_uncertain()
    );
    let command = "use crate::util::SlugExt;\npub(crate) struct RunCommand;\nimpl RunCommand {\npub(crate) fn run(&self, invoice: &crate::model::Invoice) -> i64 {\nstruct Gen;\nGen::to_slug(invoice)\n}\n}";
    let entries = read_slug_entries(
        SLUG_ROOT,
        &build_slug_ext("pub(crate) "),
        &[("command/run_command.rs", command)],
        &[],
    );
    assert_eq!(entries, build_slug_uncertain_rows(""));
}

fn read_unresolved_trait_chain_entries(body: &str) -> Vec<String> {
    let app_root = format!(
        "mod util {{ pub(crate) use money::parse_money; mod money; mod foo_impl; }}\npub struct Local;\npub fn run<T: slug_core::FooExt>(value: &T) -> i64 {{ {body} }}"
    );
    let context = crate::test::module::util::read_workspace_shape_context_with_files(
        &[
            ("slug_core", "", "pub trait FooExt {}"),
            ("slug_app", "slug_core={path=\"../slug_core\"}\n", &app_root),
        ],
        &[
            (
                "slug_app/src/util/money.rs",
                "pub(crate) fn parse_money(raw: &str) -> i64 { 0 }",
            ),
            (
                "slug_app/src/util/foo_impl.rs",
                "use crate::util::parse_money;\nimpl slug_core::FooExt for i64 {\nfn foo(&self) -> i64 { parse_money(\"1\") }\n}",
            ),
        ],
    );
    list_entries(&context)
}

#[test]
fn given_call_of_a_method_of_a_trait_impl_whose_trait_does_not_resolve_when_it_reaches_a_listed_function_then_the_row_is_uncertain_without_users()
 {
    for body in [
        "T::foo(value)",
        "i64::foo(&1)",
        "value.foo()",
        "Local::foo(&Local)",
    ] {
        assert_eq!(
            read_unresolved_trait_chain_entries(body),
            [build_row(
                "UNCERTAIN",
                "slug_app::util::parse_money",
                "slug_app/src/util/money.rs:1",
                ""
            )],
            "{body}"
        );
    }
}

fn build_two_parameter_command(generics: &str, where_clause: &str, body: &str) -> String {
    format!(
        "pub(crate) struct RunCommand;\npub(crate) trait Sub: crate::util::StrExt {{}}\nimpl RunCommand {{\npub(crate) fn run{generics}(&self, value: &T, other: &U) -> i64\n{where_clause}\n{{ {body} }}\n}}"
    )
}

#[test]
fn given_path_call_through_the_parameter_without_the_bound_when_another_parameter_has_it_then_the_row_is_uncertain_without_users()
 {
    for (generics, where_clause) in [
        ("<T: Clone, U: crate::util::StrExt>", ""),
        ("<T, U>", "where T: Clone, U: crate::util::StrExt,"),
        ("<T: Sub, U: Clone>", ""),
    ] {
        let body = if generics.contains("Sub") {
            "U::slug(other)"
        } else {
            "T::slug(value)"
        };
        let command = build_two_parameter_command(generics, where_clause, body);
        assert_eq!(
            read_str_entries(&command),
            build_str_uncertain_rows(),
            "{generics} {where_clause} {body}"
        );
    }
}

#[test]
fn given_path_call_through_the_parameter_that_has_the_bound_when_the_trait_is_not_imported_then_the_call_is_a_user()
 {
    for (generics, where_clause, body) in [
        ("<T: Clone, U: crate::util::StrExt>", "", "U::slug(other)"),
        (
            "<T, U>",
            "where T: Clone, U: crate::util::StrExt,",
            "U::slug(other)",
        ),
        ("<T: Sub, U: Clone>", "", "T::slug(value)"),
    ] {
        let command = build_two_parameter_command(generics, where_clause, body);
        assert_eq!(
            read_str_entries(&command),
            build_str_user_rows(),
            "{generics} {where_clause} {body}"
        );
    }
}

#[test]
fn given_path_call_through_a_parameter_of_the_impl_when_the_bound_is_on_the_impl_or_on_the_method_then_only_the_bound_parameter_is_a_user()
 {
    let bound_on_impl = "pub(crate) struct RunCommand;\npub(crate) struct Holder<T>(T);\nimpl<T: crate::util::StrExt> Holder<T> {\npub(crate) fn run(&self, value: &T) -> i64 { T::slug(value) }\n}";
    assert_eq!(
        read_str_entries(bound_on_impl),
        [
            build_row(
                "CANDIDATE",
                "case_sample::util::str::slug",
                &format!("{STR_EXT_PATH}:5"),
                &build_users("Holder")
            ),
            build_advice(&format!("{STR_EXT_PATH}:5"), "Holder"),
        ]
    );
    let bound_on_method = "pub(crate) struct RunCommand;\npub(crate) struct Holder<T>(T);\nimpl<T: Clone> Holder<T> {\npub(crate) fn run<U: crate::util::StrExt>(&self, value: &T, other: &U) -> i64 { T::slug(value) }\n}";
    assert_eq!(
        read_str_entries(bound_on_method),
        build_str_uncertain_rows()
    );
}

#[test]
fn given_self_call_through_the_parameter_that_is_the_self_type_when_the_bound_is_on_another_parameter_then_the_row_is_uncertain_without_users()
 {
    let command = "pub(crate) struct RunCommand;\npub(crate) trait Holds<U: crate::util::StrExt> {\nfn go(&self) -> i64;\n}\nimpl<T: Clone, U: crate::util::StrExt> Holds<U> for T {\nfn go(&self) -> i64 { Self::slug(self) }\n}";
    assert_eq!(read_str_entries(command), build_str_uncertain_rows());
}

#[test]
fn given_self_call_through_the_parameter_that_is_the_self_type_when_it_has_the_bound_then_the_call_is_a_user()
 {
    let command = "pub(crate) struct RunCommand;\npub(crate) trait Holds {\nfn go(&self) -> i64;\n}\nimpl<T: Clone + crate::util::StrExt> Holds for T {\nfn go(&self) -> i64 { Self::slug(self) }\n}";
    assert_eq!(
        read_str_entries(command),
        [
            build_row(
                "CANDIDATE",
                "case_sample::util::str::slug",
                &format!("{STR_EXT_PATH}:5"),
                &build_users("T")
            ),
            build_advice(&format!("{STR_EXT_PATH}:5"), "T"),
        ]
    );
}

#[test]
fn given_self_call_through_a_parameter_of_the_impl_that_is_the_self_type_when_the_bound_is_in_a_where_clause_then_the_call_is_a_user()
 {
    let command = "pub(crate) struct RunCommand;\npub(crate) trait Holds {\nfn go(&self) -> i64;\n}\nimpl<T> Holds for T\nwhere\nT: Clone + crate::util::StrExt,\n{\nfn go(&self) -> i64 { Self::slug(self) }\n}";
    assert_eq!(
        read_str_entries(command),
        [
            build_row(
                "CANDIDATE",
                "case_sample::util::str::slug",
                &format!("{STR_EXT_PATH}:5"),
                &build_users("T")
            ),
            build_advice(&format!("{STR_EXT_PATH}:5"), "T"),
        ]
    );
}

#[test]
fn given_self_call_through_a_parameter_of_the_impl_that_is_the_self_type_when_the_bound_is_missing_then_the_row_is_uncertain_without_users()
 {
    let command = "pub(crate) struct RunCommand;\npub(crate) trait Holds {\nfn go(&self) -> i64;\n}\nimpl<T: Clone> Holds for T {\nfn go(&self) -> i64 { Self::slug(self) }\n}";
    assert_eq!(read_str_entries(command), build_str_uncertain_rows());
}

#[test]
fn given_self_call_through_the_parameter_that_is_the_self_type_when_the_bound_is_on_another_parameter_of_the_method_then_the_row_is_uncertain_without_users()
 {
    let command = "pub(crate) struct RunCommand;\npub(crate) trait Holds {\nfn go<U: crate::util::StrExt>(&self, other: &U) -> i64;\n}\nimpl<T: Clone> Holds for T {\nfn go<U: crate::util::StrExt>(&self, other: &U) -> i64 { Self::slug(self) }\n}";
    assert_eq!(read_str_entries(command), build_str_uncertain_rows());
}

fn build_alias_command(alias: &str, parameters: &str, body: &str) -> String {
    format!(
        "{alias}\npub(crate) struct RunCommand;\nimpl RunCommand {{\npub(crate) fn run(&self{parameters}) -> i64 {{ {body} }}\n}}"
    )
}

#[test]
fn given_path_call_through_an_alias_of_a_trait_object_type_when_the_member_is_inherent_then_the_call_is_a_user()
 {
    let command = build_alias_command(
        "use crate::util::Named;\ntype Obj = dyn Named;",
        ", value: &Obj",
        "Obj::describe(value)",
    );
    assert_eq!(
        read_named_entries(&command),
        build_named_user_rows("RunCommand")
    );
}

#[test]
fn given_path_call_through_an_alias_of_a_trait_object_type_when_the_member_is_of_an_extension_trait_implemented_for_it_then_the_call_is_a_user()
 {
    let command = build_alias_command(
        "use crate::util::{DynExt, Named, Other};\ntype Obj = dyn Named;",
        ", value: &Obj",
        "Obj::dyn_len(value)",
    );
    assert_eq!(
        read_entries(
            DYN_ROOT,
            &[
                ("util/dyn_ext.rs", DYN_EXT),
                ("command/run_command.rs", &command)
            ]
        ),
        [
            build_row(
                "CANDIDATE",
                "case_sample::util::dyn Named::dyn_len",
                &format!("{DYN_EXT_PATH}:7"),
                &build_users("RunCommand")
            ),
            build_advice(&format!("{DYN_EXT_PATH}:7"), "RunCommand"),
        ]
    );
}

#[test]
fn given_path_call_through_an_alias_of_another_trait_object_type_when_the_extension_trait_is_not_implemented_for_it_then_the_row_is_uncertain_without_users()
 {
    let command = build_alias_command(
        "use crate::util::{DynExt, Named, Other};\ntype Obj = dyn Other;",
        ", value: &Obj",
        "Obj::dyn_len(value)",
    );
    assert_eq!(
        read_entries(
            DYN_ROOT,
            &[
                ("util/dyn_ext.rs", DYN_EXT),
                ("command/run_command.rs", &command)
            ]
        ),
        [build_row(
            "UNCERTAIN",
            "case_sample::util::dyn Named::dyn_len",
            &format!("{DYN_EXT_PATH}:7"),
            ""
        )]
    );
}

#[test]
fn given_path_call_through_an_alias_of_a_foreign_type_or_a_tuple_when_the_member_is_inherent_then_it_is_not_a_user_of_the_member()
 {
    for alias in ["type Text = String;", "type Pair = (i64, i64);"] {
        let name = alias
            .trim_start_matches("type ")
            .split(' ')
            .next()
            .unwrap_or("");
        let body = format!("{name}::is_settled(&1)");
        let command = build_alias_command(alias, "", &body);
        assert_eq!(
            read_invoice_entries(&command, &[]),
            [build_row(
                "UNKNOWN",
                "case_sample::util::Invoice::is_settled",
                &format!("{INVOICE_EXT_PATH}:3"),
                ""
            )],
            "{alias}"
        );
    }
}

#[test]
fn given_path_call_through_an_alias_that_cannot_be_expanded_when_the_member_is_inherent_then_the_row_is_uncertain_without_users()
 {
    let command = build_alias_command("type A = B;\ntype B = A;", "", "A::is_settled(&1)");
    assert_eq!(
        read_invoice_entries(&command, &[]),
        build_invoice_uncertain()
    );
}

#[test]
fn given_path_call_through_an_alias_of_a_type_of_another_workspace_crate_when_advised_then_the_call_is_a_user_of_the_inherent_member()
 {
    let context = crate::test::module::util::read_workspace_shape_context_with_files(
        &[
            (
                "slug_core",
                "",
                "pub struct Invoice;\nmod util { mod invoice_ext; }",
            ),
            (
                "slug_app",
                "slug_core={path=\"../slug_core\"}\n",
                "type Inv = slug_core::Invoice;\npub fn run() -> i64 { Inv::builder() }",
            ),
        ],
        &[(
            "slug_core/src/util/invoice_ext.rs",
            "use crate::Invoice;\nimpl Invoice {\npub fn builder() -> i64 { 1 }\n}",
        )],
    );
    let path = "slug_core/src/util/invoice_ext.rs";
    assert_eq!(
        list_entries(&context),
        [
            build_row(
                "CANDIDATE",
                "slug_core::util::Invoice::builder",
                &format!("{path}:3"),
                "slug_app/src/lib.rs"
            ),
            build_advice(&format!("{path}:3"), "slug_app/src/lib.rs"),
        ]
    );
}

#[test]
fn given_method_call_of_an_inherent_member_of_a_trait_object_impl_when_the_file_names_the_trait_then_the_call_is_a_user()
 {
    let command = "use crate::util::Named;\npub(crate) struct RunCommand;\nimpl RunCommand {\npub(crate) fn run(&self, value: &dyn Named) -> i64 { value.describe() }\n}";
    assert_eq!(
        read_named_entries(command),
        build_named_user_rows("RunCommand")
    );
}

#[test]
fn given_method_call_of_an_inherent_member_of_a_trait_object_impl_when_the_file_never_names_the_trait_then_the_call_is_not_a_user_and_the_row_is_uncertain()
 {
    let command = "pub(crate) struct RunCommand;\nimpl RunCommand {\npub(crate) fn run(&self, value: &String) -> i64 { value.describe() }\n}";
    assert_eq!(
        read_named_entries(command),
        [build_row(
            "UNCERTAIN",
            "case_sample::util::dyn Named::describe",
            &format!("{NAMED_EXT_PATH}:5"),
            ""
        )]
    );
}

#[test]
fn given_method_call_of_an_inherent_member_of_an_impl_whose_self_type_does_not_resolve_then_the_call_is_not_a_user_and_the_row_is_uncertain()
 {
    let cycle_ext =
        "type A = B;\ntype B = A;\nimpl A {\npub(crate) fn probe(&self) -> i64 { 1 }\n}";
    let command = "pub(crate) struct RunCommand;\nimpl RunCommand {\npub(crate) fn run(&self, value: &String) -> i64 { value.probe() }\n}";
    assert_eq!(
        read_entries(
            "mod command { pub(crate) use run_command::RunCommand; mod run_command; } mod util { mod cycle_ext; }",
            &[
                ("util/cycle_ext.rs", cycle_ext),
                ("command/run_command.rs", command)
            ]
        ),
        [build_row(
            "UNCERTAIN",
            "case_sample::util::A::probe",
            "modules/sample/src/util/cycle_ext.rs:4",
            ""
        )]
    );
}

#[test]
fn given_qualified_path_call_through_a_foreign_trait_when_the_member_is_inherent_then_it_is_not_a_user_of_the_member()
 {
    for body in [
        "<i64 as std::str::FromStr>::from_str(\"1\")",
        "<i64 as FromStr>::from_str(\"1\")",
        "<Invoice as FromStr>::from_str(\"1\")",
        "FromStr::from_str(\"1\")",
    ] {
        let command = format!(
            "use crate::model::Invoice;\nuse std::str::FromStr;\npub(crate) struct RunCommand;\nimpl RunCommand {{\npub(crate) fn run(&self) -> i64 {{ {body} }}\n}}"
        );
        let entries = read_entries(
            INVOICE_ROOT,
            &[
                ("model/invoice.rs", INVOICE_STRUCT),
                (
                    "util/invoice_ext.rs",
                    "use crate::model::Invoice;\nimpl Invoice {\npub(crate) fn from_str(raw: &str) -> i64 { 1 }\n}",
                ),
                ("command/run_command.rs", &command),
            ],
        );
        assert_eq!(
            entries,
            [build_row(
                "UNKNOWN",
                "case_sample::util::Invoice::from_str",
                &format!("{INVOICE_EXT_PATH}:3"),
                ""
            )],
            "{body}"
        );
    }
}

#[test]
fn given_qualified_path_call_through_a_foreign_trait_when_the_member_is_of_an_extension_trait_then_it_is_not_a_user_of_the_member()
 {
    let slug_ext = "use crate::model::Invoice;\npub(crate) trait SlugExt {\nfn from_str(raw: &str) -> i64;\n}\nimpl SlugExt for Invoice {\nfn from_str(raw: &str) -> i64 { 1 }\n}";
    for body in [
        "<i64 as std::str::FromStr>::from_str(\"1\")",
        "<i64 as FromStr>::from_str(\"1\")",
        "<Invoice as FromStr>::from_str(\"1\")",
    ] {
        let command = format!(
            "use crate::model::Invoice;\nuse crate::util::SlugExt;\nuse std::str::FromStr;\npub(crate) struct RunCommand;\nimpl RunCommand {{\npub(crate) fn run(&self) -> i64 {{ {body} }}\n}}"
        );
        let entries = read_slug_entries(
            SLUG_ROOT,
            slug_ext,
            &[("command/run_command.rs", &command)],
            &[],
        );
        assert_eq!(
            entries,
            [build_row(
                "UNKNOWN",
                "case_sample::util::Invoice::from_str",
                &format!("{SLUG_EXT_PATH}:6"),
                ""
            )],
            "{body}"
        );
    }
}

#[test]
fn given_path_call_on_a_known_type_when_the_trait_is_not_imported_and_only_an_unrelated_parameter_is_bounded_then_the_row_is_uncertain_without_users()
 {
    let text = build_str_command(
        "",
        "<U: crate::util::StrExt>",
        ", text: &str, other: &U",
        "str::slug(text)",
    );
    assert_eq!(read_str_entries(&text), build_str_uncertain_rows());
    let invoice = "use crate::model::Invoice;\npub(crate) struct RunCommand;\nimpl RunCommand {\npub(crate) fn run<U: crate::util::SlugExt>(&self, invoice: &Invoice, other: &U) -> i64 { Invoice::to_slug(invoice) }\n}";
    let entries = read_slug_entries(
        SLUG_ROOT,
        &build_slug_ext("pub(crate) "),
        &[("command/run_command.rs", invoice)],
        &[],
    );
    assert_eq!(entries, build_slug_uncertain_rows(""));
}

#[test]
fn given_path_call_on_a_type_whose_only_impl_of_the_trait_has_a_self_type_that_does_not_resolve_when_the_trait_is_imported_then_the_row_is_uncertain_without_users()
 {
    let slug_ext = "pub(crate) trait SlugExt {\nfn to_slug(&self) -> i64;\n}\ntype A = B;\ntype B = A;\nimpl SlugExt for A {\nfn to_slug(&self) -> i64 { 1 }\n}";
    let command = "use crate::model::Invoice;\nuse crate::util::SlugExt;\npub(crate) struct RunCommand;\nimpl RunCommand {\npub(crate) fn run(&self, invoice: &Invoice) -> i64 { Invoice::to_slug(invoice) }\n}";
    let entries = read_slug_entries(
        SLUG_ROOT,
        slug_ext,
        &[("command/run_command.rs", command)],
        &[],
    );
    assert_eq!(
        entries,
        [build_row(
            "UNCERTAIN",
            "case_sample::util::A::to_slug",
            &format!("{SLUG_EXT_PATH}:7"),
            ""
        )]
    );
}

#[test]
fn given_path_call_on_a_type_covered_only_by_a_blanket_impl_of_the_trait_when_the_trait_is_imported_then_the_call_is_a_user()
 {
    let slug_ext = "pub(crate) trait SlugExt {\nfn to_slug(&self) -> i64;\n}\nimpl<T> SlugExt for T {\nfn to_slug(&self) -> i64 { 1 }\n}";
    for body in ["Invoice::to_slug(invoice)", "<str>::to_slug(text)"] {
        let command = format!(
            "use crate::model::Invoice;\nuse crate::util::SlugExt;\npub(crate) struct RunCommand;\nimpl RunCommand {{\npub(crate) fn run(&self, invoice: &Invoice, text: &str) -> i64 {{ {body} }}\n}}"
        );
        let entries = read_slug_entries(
            SLUG_ROOT,
            slug_ext,
            &[("command/run_command.rs", &command)],
            &[],
        );
        assert_eq!(
            entries,
            [
                build_row(
                    "CANDIDATE",
                    "case_sample::util::T::to_slug",
                    &format!("{SLUG_EXT_PATH}:5"),
                    &build_users("RunCommand")
                ),
                build_advice(&format!("{SLUG_EXT_PATH}:5"), "RunCommand"),
            ],
            "{body}"
        );
    }
}

#[test]
fn given_bound_that_names_the_extension_trait_only_inside_the_arguments_of_another_bound_when_the_trait_is_not_imported_then_the_row_is_uncertain_without_users()
 {
    for generics in [
        "<T: Other<Box<dyn crate::util::StrExt>>>",
        "<T: Iterator<Item = Box<dyn crate::util::StrExt>>>",
        "<T: Sub>",
    ] {
        for body in ["T::slug(value)", "value.slug()"] {
            let command = format!(
                "pub(crate) struct RunCommand;\npub(crate) trait Other<X> {{}}\npub(crate) trait Sub: Other<Box<dyn crate::util::StrExt>> {{}}\nimpl RunCommand {{\npub(crate) fn run{generics}(&self, value: &T) -> i64 {{ {body} }}\n}}"
            );
            assert_eq!(
                read_str_entries(&command),
                build_str_uncertain_rows(),
                "{generics} {body}"
            );
        }
    }
}

#[test]
fn given_default_body_of_a_trait_whose_supertrait_names_the_extension_trait_only_inside_its_arguments_when_not_imported_then_the_row_is_uncertain_without_users()
 {
    let command = "pub(crate) struct RunCommand;\npub(crate) trait Other<X> {}\npub(crate) trait Foo: Other<Box<dyn crate::util::StrExt>> {\nfn go(&self) -> i64 { Self::slug(self) }\n}";
    assert_eq!(read_str_entries(command), build_str_uncertain_rows());
}

const MAKE_ITEMS: &str = "pub(crate) trait Make {\ntype Output;\n}\npub(crate) struct Maker;\nimpl Make for Maker {\ntype Output = i64;\n}\n";

fn build_projection_command(import: &str, aliases: &str, body: &str) -> String {
    format!(
        "{import}{MAKE_ITEMS}{aliases}pub(crate) struct RunCommand;\nimpl RunCommand {{\npub(crate) fn run(&self) -> i64 {{ {body} }}\n}}"
    )
}

#[test]
fn given_path_call_through_the_associated_type_of_a_qualified_path_when_the_member_is_inherent_then_the_row_is_uncertain_without_users()
 {
    let command = build_projection_command("", "", "<Maker as Make>::Output::is_settled(&1)");
    assert_eq!(
        read_invoice_entries(&command, &[]),
        build_invoice_uncertain()
    );
}

#[test]
fn given_path_call_through_the_associated_type_of_a_qualified_path_when_the_member_is_of_an_extension_trait_then_the_row_is_uncertain_without_users()
 {
    for body in [
        "<Maker as Make>::Output::to_slug(&1)",
        "<Maker as crate::util::SlugExt>::Output::to_slug(&1)",
    ] {
        let command = build_projection_command("use crate::util::SlugExt;\n", "", body);
        let entries = read_slug_entries(
            SLUG_ROOT,
            &build_slug_ext("pub(crate) "),
            &[("command/run_command.rs", &command)],
            &[],
        );
        assert_eq!(entries, build_slug_uncertain_rows(""), "{body}");
    }
}

#[test]
fn given_path_call_whose_head_has_no_path_and_is_not_a_known_shape_when_the_member_is_inherent_then_the_row_is_uncertain_without_users()
 {
    for (aliases, body) in [
        (
            "type Out = <Maker as Make>::Output;\n",
            "Out::is_settled(&1)",
        ),
        ("", "<<Maker as Make>::Output>::is_settled(&1)"),
        ("type Gen = my_ty!();\n", "Gen::is_settled(&1)"),
        ("", "<_>::is_settled(&1)"),
    ] {
        let command = build_projection_command("", aliases, body);
        assert_eq!(
            read_invoice_entries(&command, &[]),
            build_invoice_uncertain(),
            "{aliases}{body}"
        );
    }
}

#[test]
fn given_extension_impl_for_the_associated_type_of_a_qualified_path_when_a_workspace_type_calls_the_member_then_the_row_is_uncertain_without_users()
 {
    let slug_ext = format!(
        "pub(crate) trait SlugExt {{\nfn to_slug(&self) -> i64;\n}}\n{MAKE_ITEMS}impl SlugExt for <Maker as Make>::Output {{\nfn to_slug(&self) -> i64 {{ 1 }}\n}}"
    );
    let command = "use crate::model::Invoice;\nuse crate::util::SlugExt;\npub(crate) struct RunCommand;\nimpl RunCommand {\npub(crate) fn run(&self, invoice: &Invoice) -> i64 { Invoice::to_slug(invoice) }\n}";
    let entries = read_slug_entries(
        SLUG_ROOT,
        &slug_ext,
        &[("command/run_command.rs", command)],
        &[],
    );
    assert_eq!(
        entries,
        [build_row(
            "UNCERTAIN",
            "case_sample::util::<Maker as Make>::Output::to_slug",
            &format!("{SLUG_EXT_PATH}:12"),
            ""
        )]
    );
}

#[test]
fn given_plain_foreign_trait_path_call_when_the_member_is_of_an_extension_trait_then_the_row_is_uncertain_without_users()
 {
    let slug_ext = "use crate::model::Invoice;\npub(crate) trait SlugExt {\nfn from_str(raw: &str) -> i64;\n}\nimpl SlugExt for Invoice {\nfn from_str(raw: &str) -> i64 { 1 }\n}";
    let command = "use crate::util::SlugExt;\nuse std::str::FromStr;\npub(crate) struct RunCommand;\nimpl RunCommand {\npub(crate) fn run(&self) -> i64 { FromStr::from_str(\"1\") }\n}";
    let entries = read_slug_entries(
        SLUG_ROOT,
        slug_ext,
        &[("command/run_command.rs", command)],
        &[],
    );
    assert_eq!(
        entries,
        [build_row(
            "UNCERTAIN",
            "case_sample::util::Invoice::from_str",
            &format!("{SLUG_EXT_PATH}:6"),
            ""
        )]
    );
}

fn read_foreign_impl_entries(self_type: &str, body: &str) -> Vec<String> {
    let slug_ext = format!(
        "pub(crate) trait SlugExt {{\nfn to_slug(&self) -> i64;\n}}\nimpl SlugExt for {self_type} {{\nfn to_slug(&self) -> i64 {{ 1 }}\n}}"
    );
    let command = format!(
        "use crate::util::SlugExt;\npub(crate) struct RunCommand;\nimpl RunCommand {{\npub(crate) fn run(&self) -> i64 {{ {body} }}\n}}"
    );
    read_slug_entries(
        SLUG_ROOT,
        &slug_ext,
        &[("command/run_command.rs", &command)],
        &[],
    )
}

#[test]
fn given_extension_impl_for_a_foreign_type_when_a_foreign_type_with_the_same_last_segment_calls_the_member_then_the_row_is_uncertain_without_users()
 {
    assert_eq!(
        read_foreign_impl_entries("std::io::Error", "std::fmt::Error::to_slug(&1)"),
        [build_row(
            "UNCERTAIN",
            "case_sample::util::Error::to_slug",
            &format!("{SLUG_EXT_PATH}:5"),
            ""
        )]
    );
}

#[test]
fn given_extension_impl_for_a_foreign_type_when_the_same_type_is_named_by_its_full_path_or_a_builtin_name_then_the_call_is_a_user()
 {
    for (self_type, body, label) in [
        (
            "std::io::Error",
            "std::io::Error::to_slug(&1)",
            "case_sample::util::Error::to_slug",
        ),
        (
            "String",
            "String::to_slug(&1)",
            "case_sample::util::String::to_slug",
        ),
        (
            "String",
            "std::string::String::to_slug(&1)",
            "case_sample::util::String::to_slug",
        ),
    ] {
        assert_eq!(
            read_foreign_impl_entries(self_type, body),
            [
                build_row(
                    "CANDIDATE",
                    label,
                    &format!("{SLUG_EXT_PATH}:5"),
                    &build_users("RunCommand")
                ),
                build_advice(&format!("{SLUG_EXT_PATH}:5"), "RunCommand"),
            ],
            "{self_type} {body}"
        );
    }
}

#[test]
fn given_self_call_through_a_multi_segment_trait_path_when_advised_then_it_counts_like_a_plain_self_call()
 {
    let slug_ext = "use crate::model::Invoice;\npub(crate) trait SlugExt {\nfn to_slug(&self) -> i64;\nfn twice(&self) -> i64;\n}\nimpl SlugExt for Invoice {\nfn to_slug(&self) -> i64 { 1 }\nfn twice(&self) -> i64 { <Self as crate::util::SlugExt>::to_slug(self) * 2 }\n}";
    let command = "use crate::model::Invoice;\nuse crate::util::SlugExt;\npub(crate) struct RunCommand;\nimpl RunCommand {\npub(crate) fn run(&self, invoice: &Invoice) -> i64 { invoice.twice() }\n}";
    let entries = read_slug_entries(
        SLUG_ROOT,
        slug_ext,
        &[("command/run_command.rs", command)],
        &[],
    );
    let users = build_users("RunCommand");
    assert_eq!(
        entries,
        [
            build_row(
                "CANDIDATE",
                "case_sample::util::Invoice::to_slug",
                &format!("{SLUG_EXT_PATH}:7"),
                &users
            ),
            build_advice(&format!("{SLUG_EXT_PATH}:7"), "RunCommand"),
            build_row(
                "CANDIDATE",
                "case_sample::util::Invoice::twice",
                &format!("{SLUG_EXT_PATH}:8"),
                &users
            ),
            build_advice(&format!("{SLUG_EXT_PATH}:8"), "RunCommand"),
        ]
    );
}
