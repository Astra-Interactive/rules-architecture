use crate::check::api::Rule;
use crate::check::model::RuleContext;
use crate::config::model::Role;
use crate::module::rule::UtilShape;
use crate::test::check::usecase::read_case_context;
use crate::test::module::util::read_import_context;
use crate::test::module::util::read_shape_context;
use crate::test::module::util::read_workspace_shape_context;

#[test]
fn given_generated_util_data_when_checked_then_generated_file_is_exempt() {
    let context = read_shape_context(
        "mod util { mod values; }",
        &[(
            "util/values.rs",
            "// This file is @generated.\nstruct RuleValues;",
        )],
    );
    assert!(UtilShape.check(&context).is_empty());
}

#[test]
fn given_reexported_type_and_cfg_extensions_when_checked_then_only_out_of_file_non_extension_impl_reports()
 {
    let mut context = read_shape_context(
        "mod model { #[cfg(unix)] pub struct Invoice; pub use Invoice as Alias; } mod command { #[cfg(unix)] impl crate::model::Alias {} } mod util { #[cfg(unix)] impl crate::model::Alias {} }",
        &[],
    );
    assert!(UtilShape.check(&context).is_empty());
    for item in &mut context.indexes[0].items {
        if item.name == "Invoice" {
            item.file = "model/invoice.rs".to_owned();
        }
    }
    assert_eq!(UtilShape.check(&context).len(), 1);
    context.workspace.root_manifest = crate::workspace::util::parse_toml_file(
        "Cargo.toml",
        "[workspace.metadata.klibs-rules]\nextension-kinds=['command']",
    )
    .expect("manifest");
    assert!(UtilShape.check(&context).is_empty());
}

#[test]
fn given_file_constant_in_util_function_file_when_checked_then_only_lone_data_and_type_report() {
    let context = read_shape_context(
        "mod util { mod money_parse; mod limit_state; mod row; mod lone; }",
        &[
            (
                "util/money_parse.rs",
                "const MAX_CENTS: i64 = 100;\npub(crate) fn parse_money() -> i64 { MAX_CENTS }",
            ),
            (
                "util/limit_state.rs",
                "static LIMIT: i64 = 100;\npub(crate) fn read_limit() -> i64 { LIMIT }",
            ),
            ("util/row.rs", "struct Row;"),
            ("util/lone.rs", "static LONE: i64 = 1;"),
        ],
    );
    let mut subjects: Vec<_> = UtilShape
        .check(&context)
        .iter()
        .map(|finding| finding.finding.subject.clone())
        .collect();
    subjects.sort();
    assert_eq!(
        subjects,
        ["case_sample::util::LONE", "case_sample::util::Row"]
    );
}

#[test]
fn given_file_constant_in_util_extension_file_when_checked_then_only_the_constant_of_a_file_without_behaviour_reports()
 {
    let context = read_shape_context(
        "mod model { pub struct Template; } mod util { mod template_ext; mod limit_ext; mod lonely; }",
        &[
            (
                "util/template_ext.rs",
                "use crate::model::Template;\nconst PLACEHOLDER: &str = \"{x}\";\npub(crate) trait TemplateExt { fn render(&self) -> String; }\nimpl TemplateExt for Template { fn render(&self) -> String { PLACEHOLDER.to_owned() } }",
            ),
            (
                "util/limit_ext.rs",
                "use crate::model::Template;\nconst LIMIT: usize = 3;\nimpl Template { pub(crate) fn measure(&self) -> usize { LIMIT } }",
            ),
            (
                "util/lonely.rs",
                "const LONELY: &str = \"x\";\npub(crate) trait LonelyExt { fn render(&self) -> String; }",
            ),
        ],
    );
    let mut subjects: Vec<_> = UtilShape
        .check(&context)
        .iter()
        .map(|finding| finding.finding.subject.clone())
        .collect();
    subjects.sort();
    assert_eq!(subjects, ["case_sample::util::LONELY"]);
}

#[test]
fn given_constant_that_no_function_or_impl_of_its_file_uses_when_checked_then_it_reports() {
    let context = read_shape_context(
        "mod model { pub struct Template; } mod util { mod unused_ext; mod unused_fn; mod captured_fn; }",
        &[
            (
                "util/captured_fn.rs",
                "const NAMESPACE: &str = \"minecraft\";\npub(crate) fn key(raw: &str) -> String { format!(\"{NAMESPACE}:{raw}\") }",
            ),
            (
                "util/unused_ext.rs",
                "use crate::model::Template;\nconst UNUSED: usize = 3;\nimpl Template { pub(crate) fn measure(&self) -> usize { 1 } }",
            ),
            (
                "util/unused_fn.rs",
                "const SPARE: usize = 3;\npub(crate) fn measure() -> usize { 1 }",
            ),
        ],
    );
    let mut subjects: Vec<_> = UtilShape
        .check(&context)
        .iter()
        .map(|finding| finding.finding.subject.clone())
        .collect();
    subjects.sort();
    assert_eq!(
        subjects,
        ["case_sample::util::SPARE", "case_sample::util::UNUSED"]
    );
}

#[test]
fn given_declaration_shapes_when_checked_then_exact_wrong_sites_report_and_correct_shapes_pass() {
    let context = read_case_context("UtilShape", "fail-declaration-shape");
    let mut actual: Vec<String> = UtilShape
        .check(&context)
        .iter()
        .map(|finding| {
            format!(
                "{}:{} {}",
                finding.finding.location.path,
                finding.finding.location.line.expect("finding line"),
                finding.finding.subject
            )
        })
        .collect();
    actual.sort();
    assert_eq!(
        actual,
        ["modules/sample/src/util/values.rs:1 case_sample::util::RuleValues"]
    );
    let context = read_case_context("UtilShape", "pass-declaration-shape");
    assert!(UtilShape.check(&context).is_empty());
}

fn list_findings(context: &RuleContext) -> Vec<String> {
    let mut lines: Vec<String> = UtilShape
        .check(context)
        .iter()
        .map(|finding| {
            format!(
                "{}:{} {}",
                finding.finding.location.path,
                finding.finding.location.line.expect("finding line"),
                finding.finding.subject
            )
        })
        .collect();
    lines.sort();
    lines
}

fn list_lines(context: &RuleContext) -> Vec<u32> {
    let mut lines: Vec<u32> = UtilShape
        .check(context)
        .iter()
        .map(|finding| finding.finding.location.line.expect("finding line"))
        .collect();
    lines.sort_unstable();
    lines
}

fn list_messages(context: &RuleContext) -> Vec<String> {
    let mut lines: Vec<String> = UtilShape
        .check(context)
        .iter()
        .map(|finding| {
            format!(
                "{}:{} {}",
                finding.finding.location.path,
                finding.finding.location.line.expect("finding line"),
                finding.finding.message
            )
        })
        .collect();
    lines.sort();
    lines
}

const OUT_OF_FILE_IMPL_MESSAGE: &str = "an out-of-file inherent impl: a step of the type → a private associated fn in the type's impl; a general operation → util/<type>_ext.rs of the level (arch-package.rs.md)";
const ASYNC_MESSAGE: &str = "util does no I/O: a member of its owner or a contract";

#[test]
fn given_out_of_file_inherent_impl_outside_util_when_checked_then_message_names_both_homes() {
    let context = read_shape_context(
        "mod model { pub(crate) use invoice::Invoice; mod invoice; } mod command { impl crate::model::Invoice {} }",
        &[("model/invoice.rs", "pub struct Invoice;")],
    );
    assert_eq!(
        list_messages(&context),
        [format!(
            "modules/sample/src/lib.rs:1 {OUT_OF_FILE_IMPL_MESSAGE}"
        )]
    );
}

#[test]
fn given_out_of_file_inherent_impl_in_decorator_when_checked_then_decorator_is_exempt() {
    let context = read_shape_context(
        "mod model { pub(crate) use invoice::Invoice; mod invoice; } mod decorator { impl crate::model::Invoice {} }",
        &[("model/invoice.rs", "pub struct Invoice;")],
    );
    assert!(UtilShape.check(&context).is_empty());
}

#[test]
fn given_async_functions_and_methods_in_util_when_checked_then_each_site_reports_once() {
    let context = read_shape_context(
        "mod model { pub(crate) use invoice::Invoice; mod invoice; } mod util { mod fetch_rate; mod invoice_ext; mod slug_ext; }",
        &[
            ("model/invoice.rs", "pub(crate) struct Invoice;"),
            (
                "util/fetch_rate.rs",
                "pub(crate) async fn fetch_rate() -> i64 { 1 }\npub(crate) fn parse_rate(raw: &str) -> i64 { 1 }",
            ),
            (
                "util/invoice_ext.rs",
                "use crate::model::Invoice;\nimpl Invoice {\npub(crate) async fn load(&self) -> i64 { 1 }\npub(crate) fn is_settled(&self) -> bool { true }\n}",
            ),
            (
                "util/slug_ext.rs",
                "use crate::model::Invoice;\npub(crate) trait SlugExt { async fn to_slug(&self) -> i64; }\nimpl SlugExt for Invoice { async fn to_slug(&self) -> i64 { 1 } }",
            ),
        ],
    );
    assert_eq!(
        list_messages(&context),
        [
            format!("modules/sample/src/util/fetch_rate.rs:1 {ASYNC_MESSAGE}"),
            format!("modules/sample/src/util/invoice_ext.rs:3 {ASYNC_MESSAGE}"),
            format!("modules/sample/src/util/slug_ext.rs:3 {ASYNC_MESSAGE}"),
        ]
    );
}

#[test]
fn given_async_function_outside_util_when_checked_then_util_shape_is_silent() {
    let context = read_shape_context(
        "mod command { mod run_command; } mod util { mod parse_rate; }",
        &[
            (
                "command/run_command.rs",
                "pub(crate) async fn run() -> i64 { 1 }",
            ),
            (
                "util/parse_rate.rs",
                "pub(crate) fn parse_rate(raw: &str) -> i64 { 1 }",
            ),
        ],
    );
    assert!(list_messages(&context).is_empty());
}

#[test]
fn given_async_function_in_the_util_blocks_of_the_test_and_fixture_trees_when_checked_then_only_the_src_tree_reports()
 {
    let source = "pub(crate) async fn fetch_rate() -> i64 { 1 }";
    let context = read_shape_context(
        "mod util { mod fetch_rate; }\n#[cfg(any(test, feature = \"fake\"))]\nmod fixture { mod util { mod fetch_rate; } }\n#[cfg(test)]\nmod test { mod util { mod fetch_rate_test; } }",
        &[
            ("util/fetch_rate.rs", source),
            ("fixture/util/fetch_rate.rs", source),
            ("test/util/fetch_rate_test.rs", source),
        ],
    );
    assert_eq!(
        list_messages(&context),
        [format!(
            "modules/sample/src/util/fetch_rate.rs:1 {ASYNC_MESSAGE}"
        )]
    );
}

#[test]
fn given_constants_and_immutable_statics_in_util_when_checked_then_none_reports() {
    let context = read_shape_context(
        "mod util { mod plain_const; mod plain_static; mod compiled_pattern; mod cached_value; }",
        &[
            (
                "util/plain_const.rs",
                "const MAX: i64 = 100;\npub(crate) fn clamp() -> i64 { MAX }",
            ),
            (
                "util/plain_static.rs",
                "static LIMIT: u32 = 100;\npub(crate) fn read_limit() -> u32 { LIMIT }",
            ),
            (
                "util/compiled_pattern.rs",
                "use std::sync::LazyLock;\nstatic PATTERN: LazyLock<Regex> = LazyLock::new(|| Regex::new(\"x\"));\npub(crate) fn pattern_len() -> usize { PATTERN.len() }",
            ),
            (
                "util/cached_value.rs",
                "use std::sync::OnceLock;\nstatic CACHED: OnceLock<u32> = OnceLock::new();\npub(crate) fn peek() -> bool { CACHED.get().is_some() }",
            ),
        ],
    );
    assert!(list_messages(&context).is_empty());
}

#[test]
fn given_util_functions_with_project_trait_parameters_when_checked_then_each_form_reports() {
    let context = read_shape_context(
        "mod api {\npub trait Repository {}\n}\nmod model {\npub struct Invoice;\n}\nmod util {\nuse crate::api::Repository;\nuse std::sync::Arc;\nfn load_all(repository: &dyn Repository) {}\nfn store_all(repository: Arc<dyn Repository>) {}\nfn drop_all(repository: Box<dyn Repository>) {}\nfn scan_all(repository: impl Repository) {}\nfn walk_all<R: Repository>(repository: R) {}\nfn sweep_all<R>(repository: R) where R: Repository {}\n}",
        &[],
    );
    assert_eq!(list_lines(&context), [10, 11, 12, 13, 14, 15]);
}

#[test]
fn given_util_functions_with_nested_and_aliased_trait_parameters_when_checked_then_each_reports() {
    let context = read_shape_context(
        "mod api {\npub trait Repository {}\n}\nmod util {\nuse crate::api::Repository as Contract;\nuse crate::api::Repository;\nfn find_all(repository: Option<&dyn Repository>) {}\nfn load_all(repositories: Vec<Box<dyn Repository>>) {}\nfn scan_all<R: Repository>(repository: Option<&R>) {}\nfn walk_all<R: Clone + Repository>(repository: R) {}\nfn sweep_all<R: Clone>(repository: R) where R: Repository {}\nfn drop_all(repository: &dyn Contract) {}\nfn clone_all<R: Clone>(repository: R) {}\n}",
        &[],
    );
    assert_eq!(list_lines(&context), [7, 8, 9, 10, 11, 12]);
}

#[test]
fn given_util_functions_over_model_host_and_library_types_when_checked_then_none_reports() {
    let context = read_import_context(
        "mod api {\npub trait Repository {}\n}\nmod model {\npub struct Invoice;\n}\nmod usecase {\nuse crate::api::Repository;\nfn invoke(repository: &dyn Repository) {}\n}\nmod fake {\nuse crate::api::Repository;\nfn invoke(repository: &dyn Repository) {}\n}\nmod util {\nuse crate::model::Invoice;\nuse host_api::Player;\nuse std::sync::{Arc, Mutex};\nuse std::time::SystemTime;\nfn compute_total(invoice: &Invoice, rate: u32) -> u64 { 0 }\nfn kick_player(player: &Player) {}\nfn read_moment(moment: SystemTime) {}\nfn count_all(items: &[Invoice], cache: Arc<Mutex<u32>>) {}\nfn apply_step(step: impl Fn(u32) -> u32) {}\nfn run_step<F: Fn(u32) -> u32>(step: F) {}\nfn show_all<T>(value: T) where T: std::fmt::Debug {}\n}",
        Role::Impl,
        &["host"],
        &[],
        "app",
    );
    assert_eq!(list_lines(&context), Vec::<u32>::new());
}

#[test]
fn given_util_method_of_an_out_of_file_impl_with_a_trait_parameter_when_checked_then_the_method_reports()
 {
    let context = read_shape_context(
        "mod api { pub trait Repository {} } mod model { pub(crate) use invoice::Invoice; mod invoice; } mod util { mod invoice_ext; }",
        &[
            ("model/invoice.rs", "pub struct Invoice;"),
            (
                "util/invoice_ext.rs",
                "use crate::api::Repository;\nuse crate::model::Invoice;\nimpl Invoice {\nfn settle(&self, repository: &dyn Repository) {}\nfn is_settled(&self, now: u64) -> bool { true }\n}",
            ),
        ],
    );
    assert_eq!(
        list_findings(&context),
        ["modules/sample/src/util/invoice_ext.rs:4 case_sample::util::settle"]
    );
}

#[test]
fn given_util_function_over_a_contract_of_another_crate_when_checked_then_reports_it() {
    let context = read_workspace_shape_context(&[
        (
            "shop_billing_api",
            "",
            "pub mod api { pub trait InvoiceRepository {} }",
        ),
        (
            "shop_billing_impl",
            "shop_billing_api={path=\"../shop_billing_api\"}",
            "mod util {\nuse shop_billing_api::api::InvoiceRepository;\nfn load_all(repository: &dyn InvoiceRepository) {}\nfn is_blank(text: &str) -> bool { text.is_empty() }\n}",
        ),
    ]);
    assert_eq!(list_lines(&context), [3]);
}

#[test]
fn given_contract_parameter_fixtures_when_checked_then_exact_wrong_functions_report_and_others_pass()
 {
    let context = read_case_context("UtilShape", "fail-contract-parameter");
    assert_eq!(
        list_findings(&context),
        [
            "modules/sample/src/util/invoice_ext.rs:5 case_sample::util::settle",
            "modules/sample/src/util/repository_scan.rs:10 case_sample::util::scan_all",
            "modules/sample/src/util/repository_scan.rs:12 case_sample::util::walk_all",
            "modules/sample/src/util/repository_scan.rs:14 case_sample::util::sweep_all",
            "modules/sample/src/util/repository_scan.rs:4 case_sample::util::load_all",
            "modules/sample/src/util/repository_scan.rs:6 case_sample::util::store_all",
            "modules/sample/src/util/repository_scan.rs:8 case_sample::util::drop_all",
        ]
    );
    let context = read_case_context("UtilShape", "pass-contract-parameter");
    assert!(list_findings(&context).is_empty());
}

#[test]
fn given_same_name_traits_under_exclusive_feature_cfgs_when_checked_then_only_the_function_that_sees_the_api_trait_reports()
 {
    let context = read_shape_context(
        "mod api {\n#[cfg(feature = \"fast\")]\npub trait Repository {}\n}\nmod legacy {\n#[cfg(not(feature = \"fast\"))]\npub trait Repository {}\n}\nmod util {\n#[cfg(feature = \"fast\")]\nuse crate::api::Repository;\n#[cfg(not(feature = \"fast\"))]\nuse crate::legacy::Repository;\n#[cfg(not(feature = \"fast\"))]\nfn load_legacy(repository: &dyn Repository) {}\n#[cfg(feature = \"fast\")]\nfn load_fast(repository: &dyn Repository) {}\n}",
        &[],
    );
    let subjects: Vec<String> = UtilShape
        .check(&context)
        .into_iter()
        .map(|finding| finding.finding.subject)
        .collect();
    assert_eq!(subjects, ["case_sample::util::load_fast"]);
}

#[test]
fn given_contract_parameters_in_the_util_blocks_of_the_test_and_fixture_trees_when_checked_then_only_the_src_tree_reports()
 {
    let function_file = "use crate::api::Repository;\nfn load_all(repository: &dyn Repository) {}";
    let extension_file = "use crate::api::Repository;\nuse crate::model::Invoice;\nimpl Invoice {\nfn settle(&self, repository: &dyn Repository) {}\n}";
    let context = read_shape_context(
        "mod api { pub trait Repository {} }\nmod model { pub struct Invoice; }\nmod util { mod repository_scan; mod invoice_ext; }\n#[cfg(any(test, feature = \"fake\"))]\nmod fixture { mod util { mod repository_scan; mod invoice_ext; } }\n#[cfg(test)]\nmod test { mod util { mod repository_scan_test; mod invoice_ext_test; } }",
        &[
            ("util/repository_scan.rs", function_file),
            ("util/invoice_ext.rs", extension_file),
            ("fixture/util/repository_scan.rs", function_file),
            ("fixture/util/invoice_ext.rs", extension_file),
            ("test/util/repository_scan_test.rs", function_file),
            ("test/util/invoice_ext_test.rs", extension_file),
        ],
    );
    assert_eq!(
        list_findings(&context),
        [
            "modules/sample/src/util/invoice_ext.rs:4 case_sample::util::settle",
            "modules/sample/src/util/repository_scan.rs:2 case_sample::util::load_all",
        ]
    );
}

#[test]
fn given_util_functions_returning_a_future_when_checked_then_each_future_form_reports_and_other_returns_pass()
 {
    let context = read_shape_context(
        "mod model { pub(crate) use invoice::Invoice; mod invoice; } mod util { mod future_returns; mod invoice_ext; }",
        &[
            ("model/invoice.rs", "pub(crate) struct Invoice;"),
            (
                "util/future_returns.rs",
                "pub(crate) fn pending() -> impl Future<Output = i64> { async { 1 } }\npub(crate) fn boxed() -> BoxFuture<'static, i64> { Box::pin(async { 1 }) }\npub(crate) fn local() -> LocalBoxFuture<'static, i64> { Box::pin(async { 1 }) }\npub(crate) fn pinned() -> Pin<Box<dyn Future<Output = i64>>> { Box::pin(async { 1 }) }\npub(crate) fn qualified() -> impl std::future::Future<Output = i64> { async { 1 } }\npub(crate) fn plain() -> Option<Box<i64>> { None }\npub(crate) fn pinned_reference(value: &mut i64) -> Pin<&mut i64> { Pin::new(value) }",
            ),
            (
                "util/invoice_ext.rs",
                "use crate::model::Invoice;\nimpl Invoice {\npub(crate) fn load(&self) -> impl Future<Output = i64> { async { 1 } }\npub(crate) fn is_settled(&self) -> bool { true }\n}",
            ),
        ],
    );
    assert_eq!(
        list_messages(&context),
        [
            format!("modules/sample/src/util/future_returns.rs:1 {ASYNC_MESSAGE}"),
            format!("modules/sample/src/util/future_returns.rs:2 {ASYNC_MESSAGE}"),
            format!("modules/sample/src/util/future_returns.rs:3 {ASYNC_MESSAGE}"),
            format!("modules/sample/src/util/future_returns.rs:4 {ASYNC_MESSAGE}"),
            format!("modules/sample/src/util/future_returns.rs:5 {ASYNC_MESSAGE}"),
            format!("modules/sample/src/util/invoice_ext.rs:3 {ASYNC_MESSAGE}"),
        ]
    );
}

#[test]
fn given_default_bodies_in_an_extension_trait_when_checked_then_async_and_future_returning_defaults_report()
 {
    let context = read_shape_context(
        "mod model { pub(crate) use invoice::Invoice; mod invoice; } mod util { mod slug_ext; }",
        &[
            ("model/invoice.rs", "pub(crate) struct Invoice;"),
            (
                "util/slug_ext.rs",
                "use crate::model::Invoice;\npub(crate) trait SlugExt {\nasync fn to_slug(&self) -> i64 { 1 }\nfn plain(&self) -> i64 { 1 }\nfn pending(&self) -> impl Future<Output = i64> { async { 1 } }\nasync fn declared(&self) -> i64;\n}\nimpl SlugExt for Invoice {}",
            ),
        ],
    );
    assert_eq!(
        list_messages(&context),
        [
            format!("modules/sample/src/util/slug_ext.rs:3 {ASYNC_MESSAGE}"),
            format!("modules/sample/src/util/slug_ext.rs:5 {ASYNC_MESSAGE}"),
        ]
    );
}

#[test]
fn given_async_functions_under_cfg_test_or_test_attributes_in_util_when_checked_then_only_production_reports()
 {
    let context = read_shape_context(
        "mod model { pub(crate) use invoice::Invoice; mod invoice; } mod util { mod fetch_rate; mod invoice_ext; }",
        &[
            ("model/invoice.rs", "pub(crate) struct Invoice;"),
            (
                "util/fetch_rate.rs",
                "pub(crate) async fn fetch_rate() -> i64 { 1 }\n#[cfg(test)]\nasync fn gated() -> i64 { 1 }\n#[cfg(test)]\nmod tests {\nasync fn helper() -> i64 { 1 }\n#[tokio::test]\nasync fn runs() {}\n}\n#[tokio::test]\nasync fn probe() {}",
            ),
            (
                "util/invoice_ext.rs",
                "use crate::model::Invoice;\nimpl Invoice {\npub(crate) async fn load(&self) -> i64 { 1 }\n#[cfg(test)]\nasync fn check(&self) -> i64 { 1 }\n}\n#[cfg(test)]\nimpl Invoice {\nasync fn gated(&self) -> i64 { 1 }\n}",
            ),
        ],
    );
    assert_eq!(
        list_messages(&context),
        [
            format!("modules/sample/src/util/fetch_rate.rs:1 {ASYNC_MESSAGE}"),
            format!("modules/sample/src/util/invoice_ext.rs:3 {ASYNC_MESSAGE}"),
        ]
    );
}
