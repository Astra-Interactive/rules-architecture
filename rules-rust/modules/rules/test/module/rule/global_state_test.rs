#[test]
fn given_subscriber_builder_bound_to_a_local_when_installed_outside_main_then_it_is_reported() {
    crate::test::module::util::assert_di_lines(
        &crate::module::rule::GlobalState,
        "fn start_logging() {\n    let builder = tracing_subscriber::fmt();\n    builder.init();\n}\nfn configure(builder: Builder) {\n    builder.init();\n}\nstruct Builder;\nimpl Builder { fn init(&self) {} }",
        &[3],
    );
}

#[test]
fn given_logger_installed_in_main_when_checked_then_only_an_entry_point_main_installs_it() {
    let mut context = crate::test::module::util::read_di_context(
        "fn main() { tracing_subscriber::fmt().init(); }",
    );
    context.project_config.crates[0].role = Some(crate::config::model::Role::EntryPoint);
    assert!(crate::check::api::Rule::check(&crate::module::rule::GlobalState, &context).is_empty());
    context.project_config.crates[0].role = Some(crate::config::model::Role::Context);
    let lines: Vec<Option<u32>> =
        crate::check::api::Rule::check(&crate::module::rule::GlobalState, &context)
            .iter()
            .map(|finding| finding.finding.location.line)
            .collect();
    assert_eq!(lines, [Some(1)]);
}

#[test]
fn given_static_trait_object_or_reference_to_a_service_when_checked_then_each_is_reported() {
    crate::test::module::util::assert_di_lines(
        &crate::module::rule::GlobalState,
        "mod api { pub trait Clock { fn now(&self) -> u64; } }\nstruct SystemClock;\nimpl crate::api::Clock for SystemClock { fn now(&self) -> u64 { 0 } }\nstatic DEFAULT_CLOCK: &dyn crate::api::Clock = &SystemClock;\nstatic BY_REFERENCE: &SystemClock = &SystemClock;\nstatic NAMES: &[&str] = &[\"a\"];\nstatic LIMIT: u64 = 1;",
        &[4, 5],
    );
}

#[test]
fn given_logging_installations_when_checked_then_binary_main_is_the_only_installation_boundary() {
    crate::test::module::util::assert_di_lines(
        &crate::module::rule::GlobalState,
        "use tracing::subscriber::set_global_default as install;\nfn configure() { install(todo!()); }\nfn helper() { tracing_subscriber::fmt().init(); }",
        &[2, 3],
    );
    let mut context = crate::test::module::util::read_di_context(
        "fn main() { tracing_subscriber::fmt().init(); } ",
    );
    context.project_config.crates[0].role = Some(crate::config::model::Role::EntryPoint);
    assert!(crate::check::api::Rule::check(&crate::module::rule::GlobalState, &context).is_empty());
    crate::test::module::util::assert_di_lines(
        &crate::module::rule::GlobalState,
        "struct Builder; impl Builder { fn init(&self) {} } fn configure(builder: Builder) { builder.init(); }",
        &[],
    );
}

#[test]
fn given_global_state_alias_and_unrelated_mutex_when_checked_then_only_resolved_standard_state_is_reported()
 {
    crate::test::module::util::assert_di_lines(
        &crate::module::rule::GlobalState,
        "type Shared = std::sync::Mutex<u64>;\nstatic BAD: Shared = todo!();\nmod local { pub struct Mutex; } static GOOD: local::Mutex = local::Mutex;",
        &[2],
    );
    crate::test::module::util::assert_di_lines(
        &crate::module::rule::GlobalState,
        "static VALUE: u64 = 1;",
        &[],
    );
}

#[test]
fn given_immutable_static_service_when_checked_then_it_is_reported_and_plain_number_is_not() {
    crate::test::module::util::assert_di_lines(
        &crate::module::rule::GlobalState,
        "mod api { pub trait Client { fn read(&self) -> std::io::Result<String>; } }\nstruct FileClient;\nimpl crate::api::Client for FileClient { fn read(&self) -> std::io::Result<String> { std::fs::read_to_string(\"input\") } }\nstatic CLIENT: FileClient = FileClient;\nstatic LIMIT: u64 = 1;",
        &[4],
    );
}

#[test]
fn given_static_mut_when_checked_then_it_is_reported_and_plain_static_is_not() {
    crate::test::module::util::assert_di_lines(
        &crate::module::rule::GlobalState,
        "pub static mut COUNTER: u64 = 0;\nstatic LIMIT: u64 = 1;",
        &[1],
    );
}

#[test]
fn given_function_local_statics_when_checked_then_each_is_reported_once() {
    crate::test::module::util::assert_di_lines(
        &crate::module::rule::GlobalState,
        "use std::sync::atomic::{AtomicU64, Ordering};\nstatic GLOBAL: std::sync::Mutex<u64> = std::sync::Mutex::new(0);\nfn next_id() -> u64 {\n    static NEXT: AtomicU64 = AtomicU64::new(0);\n    NEXT.fetch_add(1, Ordering::Relaxed)\n}\nfn instance() -> &'static String {\n    static CELL: std::sync::OnceLock<String> = std::sync::OnceLock::new();\n    CELL.get_or_init(String::new)\n}",
        &[2, 4, 8],
    );
}

#[test]
fn given_logging_install_spellings_outside_main_when_checked_then_each_is_reported() {
    crate::test::module::util::assert_di_lines(
        &crate::module::rule::GlobalState,
        "fn first() { tracing_subscriber::fmt::init(); }\nfn second() { tracing_subscriber::fmt().try_init(); }\nfn third() { log::set_logger(todo!()); }\nfn helper() { tracing_subscriber::fmt().init(); }",
        &[1, 2, 3, 4],
    );
}

#[test]
fn given_thread_local_state_when_checked_then_reports_the_static_and_not_constant_data() {
    let context = crate::test::module::util::read_placement_context(&[
        ("src/lib.rs", "mod state;"),
        (
            "src/state.rs",
            "thread_local! {\n    static CURRENT_USER: std::cell::RefCell<Option<u32>> = const { std::cell::RefCell::new(None) };\n}\nthread_local! {\n    static DEPTH: u32 = 0;\n}",
        ),
    ]);
    crate::test::module::util::assert_placement_findings(
        &crate::module::rule::GlobalState,
        "GlobalState",
        &context,
        &[("src/state.rs", 2, "Node")],
    );
}

fn list_util_global_state_lines(source: &str, files: &[(&str, &str)]) -> Vec<String> {
    let context = crate::test::module::util::read_shape_context(source, files);
    let mut lines: Vec<String> =
        crate::check::api::Rule::check(&crate::module::rule::GlobalState, &context)
            .iter()
            .map(|finding| {
                format!(
                    "{}:{}",
                    finding.finding.location.path,
                    finding.finding.location.line.expect("finding line")
                )
            })
            .collect();
    lines.sort();
    lines
}

#[test]
fn given_static_mut_lock_and_atomic_statics_in_util_when_checked_then_global_state_reports_each() {
    let lines = list_util_global_state_lines(
        "mod util { mod state_mut; mod state_mutex; mod state_rwlock; mod state_atomic; }",
        &[
            (
                "util/state_mut.rs",
                "static mut LIMIT: i64 = 1;\npub(crate) fn read_limit() -> i64 { unsafe { LIMIT } }",
            ),
            (
                "util/state_mutex.rs",
                "use std::sync::Mutex;\nstatic GUARD: Mutex<i64> = Mutex::new(1);\npub(crate) fn poisoned() -> bool { GUARD.is_poisoned() }",
            ),
            (
                "util/state_rwlock.rs",
                "use std::sync::RwLock;\nstatic SHARED: RwLock<i64> = RwLock::new(1);\npub(crate) fn poisoned() -> bool { SHARED.is_poisoned() }",
            ),
            (
                "util/state_atomic.rs",
                "use std::sync::atomic::AtomicUsize;\nstatic COUNTER: AtomicUsize = AtomicUsize::new(0);\npub(crate) fn peek() -> usize { let _ = &COUNTER; 1 }",
            ),
        ],
    );
    assert_eq!(
        lines,
        [
            "modules/sample/src/util/state_atomic.rs:2",
            "modules/sample/src/util/state_mut.rs:1",
            "modules/sample/src/util/state_mutex.rs:2",
            "modules/sample/src/util/state_rwlock.rs:2",
        ]
    );
}

#[test]
fn given_cell_and_once_or_lazy_wrapped_statics_in_util_when_checked_then_global_state_reports_each()
{
    let lines = list_util_global_state_lines(
        "mod util { mod state_refcell; mod state_cell; mod state_once_mutex; mod state_lazy_mutex; }",
        &[
            (
                "util/state_refcell.rs",
                "use std::cell::RefCell;\nstatic SLOT: RefCell<i64> = RefCell::new(1);\npub(crate) fn peek() -> i64 { let _ = &SLOT; 1 }",
            ),
            (
                "util/state_cell.rs",
                "use std::cell::Cell;\nstatic FLAG: Cell<i64> = Cell::new(1);\npub(crate) fn peek() -> i64 { FLAG.get() }",
            ),
            (
                "util/state_once_mutex.rs",
                "use std::sync::{Mutex, OnceLock};\nstatic REGISTRY: OnceLock<Mutex<i64>> = OnceLock::new();\npub(crate) fn peek() -> bool { REGISTRY.get().is_some() }",
            ),
            (
                "util/state_lazy_mutex.rs",
                "use std::sync::{LazyLock, Mutex};\nstatic SHARED: LazyLock<Mutex<i64>> = LazyLock::new(|| Mutex::new(1));\npub(crate) fn peek() -> bool { SHARED.is_poisoned() }",
            ),
        ],
    );
    assert_eq!(
        lines,
        [
            "modules/sample/src/util/state_cell.rs:2",
            "modules/sample/src/util/state_lazy_mutex.rs:2",
            "modules/sample/src/util/state_once_mutex.rs:2",
            "modules/sample/src/util/state_refcell.rs:2",
        ]
    );
}

#[test]
fn given_lazy_pattern_and_thread_local_in_util_when_checked_then_global_state_reports_them_and_not_plain_data()
 {
    let lines = list_util_global_state_lines(
        "mod util { mod compiled_pattern; mod hit_count; mod plain_const; mod plain_static; }",
        &[
            (
                "util/compiled_pattern.rs",
                "use std::sync::LazyLock;\nstatic PATTERN: LazyLock<Regex> = LazyLock::new(|| Regex::new(\"x\"));\npub(crate) fn pattern_len() -> usize { PATTERN.len() }",
            ),
            (
                "util/hit_count.rs",
                "use std::cell::Cell;\nthread_local! {\n    static HITS: Cell<u32> = Cell::new(0);\n}\npub(crate) fn peek() -> u32 { 1 }",
            ),
            (
                "util/plain_const.rs",
                "const MAX: i64 = 100;\npub(crate) fn clamp() -> i64 { MAX }",
            ),
            (
                "util/plain_static.rs",
                "static LIMIT: u32 = 100;\npub(crate) fn read_limit() -> u32 { LIMIT }",
            ),
        ],
    );
    assert_eq!(
        lines,
        [
            "modules/sample/src/util/compiled_pattern.rs:2",
            "modules/sample/src/util/hit_count.rs:3",
        ]
    );
}

#[test]
fn given_persistent_di_policy_pairs_when_checked_then_exact_nodes_and_subjects_match() {
    for half in ["bad", "good"] {
        crate::test::module::util::assert_di_fixture(
            &crate::module::rule::GlobalState,
            "GlobalState",
            half,
        );
    }
}
