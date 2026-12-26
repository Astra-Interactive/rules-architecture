#[test]
fn given_entry_main_when_checked_then_runtime_root_enable_and_synchronous_disable_are_required() {
    let source = "mod di { pub struct RootModule; impl RootModule { pub fn new() -> Self { Self } } }\n fn main() { let runtime = tokio::runtime::Builder::new_multi_thread().build(); let root = runtime.block_on(async { let root = di::RootModule::new(); root.on_enable(); tokio::signal::ctrl_c().await; root }); root.on_disable(); }";
    let mut context = crate::test::declaration::util::read_code_context(source);
    context.project_config.crates[0].role = Some(crate::config::model::Role::EntryPoint);
    assert!(crate::check::api::Rule::check(&crate::module::rule::MainShape, &context).is_empty());
    let mut context = crate::test::declaration::util::read_code_context("fn main() {} ");
    context.project_config.crates[0].role = Some(crate::config::model::Role::EntryPoint);
    let findings = crate::check::api::Rule::check(&crate::module::rule::MainShape, &context);
    assert_eq!(findings.len(), 1);
    assert_eq!(findings[0].finding.location.line, Some(1));
}

#[test]
fn given_no_shutdown_wait_or_early_runtime_drop_when_checked_then_main_is_rejected() {
    for (wait, drop_runtime) in [
        ("", ""),
        ("tokio::signal::ctrl_c().await;", "drop(runtime);"),
    ] {
        let source = format!(
            "mod di {{ pub struct RootModule; impl RootModule {{ pub fn new() -> Self {{ Self }} }} }} fn main() {{ let runtime = tokio::runtime::Builder::new_multi_thread().build(); let root = runtime.block_on(async {{ let root = di::RootModule::new(); root.on_enable(); {wait} root }}); {drop_runtime} root.on_disable(); }}"
        );
        let mut context = crate::test::declaration::util::read_code_context(&source);
        context.project_config.crates[0].role = Some(crate::config::model::Role::EntryPoint);
        assert_eq!(
            crate::check::api::Rule::check(&crate::module::rule::MainShape, &context).len(),
            1
        );
    }
}

#[test]
fn given_early_exit_between_block_on_and_on_disable_when_checked_then_main_is_rejected() {
    for (early_return, early_try, expected) in [
        (
            "if std::env::var_os(\"SKIP\").is_some() { return Ok(()); }",
            "std::fs::write(\"state\", \"down\")?;",
            vec![Some(2)],
        ),
        (
            "if std::env::var_os(\"SKIP\").is_some() { return Ok(()); }",
            "",
            vec![Some(2)],
        ),
        ("", "std::fs::write(\"state\", \"down\")?;", vec![Some(2)]),
        ("", "", vec![]),
    ] {
        let source = format!(
            "mod di {{ pub struct RootModule; impl RootModule {{ pub fn new() -> Self {{ Self }} }} }}\nfn main() -> Result<(), std::io::Error> {{\n    let runtime = tokio::runtime::Builder::new_multi_thread().build()?;\n    let root = runtime.block_on(async {{ let root = di::RootModule::new(); root.on_enable(); tokio::signal::ctrl_c().await; root }});\n    {early_return}\n    {early_try}\n    root.on_disable();\n    std::fs::write(\"state\", \"done\")?;\n    Ok(())\n}}"
        );
        let mut context = crate::test::declaration::util::read_code_context(&source);
        context.project_config.crates[0].role = Some(crate::config::model::Role::EntryPoint);
        let lines: Vec<Option<u32>> =
            crate::check::api::Rule::check(&crate::module::rule::MainShape, &context)
                .iter()
                .map(|finding| finding.finding.location.line)
                .collect();
        assert_eq!(lines, expected, "{source}");
    }
}

#[test]
fn given_persistent_di_policy_pairs_when_checked_then_exact_nodes_and_subjects_match() {
    for half in ["bad", "good"] {
        crate::test::module::util::assert_di_fixture(
            &crate::module::rule::MainShape,
            "MainShape",
            half,
        );
    }
}

#[test]
fn given_on_enable_on_one_branch_when_checked_then_main_is_rejected() {
    for (enable, expected) in [
        ("if flag { root.on_enable(); }", 1),
        (
            "if flag { root.on_enable(); } else { root.on_enable(); }",
            0,
        ),
    ] {
        let source = format!(
            "mod di {{ pub struct RootModule; impl RootModule {{ pub fn new() -> Self {{ Self }} }} }} fn main() {{ let flag = std::env::args().count() > 1; let runtime = tokio::runtime::Builder::new_multi_thread().build(); let root = runtime.block_on(async {{ let root = di::RootModule::new(); {enable} tokio::signal::ctrl_c().await; root }}); root.on_disable(); }}"
        );
        let mut context = crate::test::declaration::util::read_code_context(&source);
        context.project_config.crates[0].role = Some(crate::config::model::Role::EntryPoint);
        assert_eq!(
            crate::check::api::Rule::check(&crate::module::rule::MainShape, &context).len(),
            expected,
            "{enable}"
        );
    }
}

#[test]
fn given_on_disable_on_one_branch_after_block_on_when_checked_then_main_is_rejected() {
    for (disable, expected) in [
        ("if flag { root.on_disable(); }", 1),
        (
            "if flag { root.on_disable(); } else { root.on_disable(); }",
            0,
        ),
    ] {
        let source = format!(
            "mod di {{ pub struct RootModule; impl RootModule {{ pub fn new() -> Self {{ Self }} }} }} fn main() {{ let flag = std::env::args().count() > 1; let runtime = tokio::runtime::Builder::new_multi_thread().build(); let root = runtime.block_on(async {{ let root = di::RootModule::new(); root.on_enable(); tokio::signal::ctrl_c().await; root }}); {disable} }}"
        );
        let mut context = crate::test::declaration::util::read_code_context(&source);
        context.project_config.crates[0].role = Some(crate::config::model::Role::EntryPoint);
        assert_eq!(
            crate::check::api::Rule::check(&crate::module::rule::MainShape, &context).len(),
            expected,
            "{disable}"
        );
    }
}

#[test]
fn given_signal_family_wait_when_checked_then_shutdown_is_waited_and_unrelated_receive_is_not() {
    for (wait, expected) in [
        (
            "let mut terminate = tokio::signal::unix::signal(tokio::signal::unix::SignalKind::terminate()).unwrap(); terminate.recv().await;",
            0,
        ),
        (
            "let mut terminate = tokio::signal::unix::signal(tokio::signal::unix::SignalKind::terminate()).unwrap(); tokio::select! { _ = tokio::signal::ctrl_c() => {} _ = terminate.recv() => {} }",
            0,
        ),
        (
            "let (sender, mut receiver) = tokio::sync::mpsc::channel::<u8>(1); receiver.recv().await;",
            1,
        ),
    ] {
        let source = format!(
            "mod di {{ pub struct RootModule; impl RootModule {{ pub fn new() -> Self {{ Self }} }} }} fn main() {{ let runtime = tokio::runtime::Builder::new_multi_thread().build(); let root = runtime.block_on(async {{ let root = di::RootModule::new(); root.on_enable(); {wait} root }}); root.on_disable(); }}"
        );
        let mut context = crate::test::declaration::util::read_code_context(&source);
        context.project_config.crates[0].role = Some(crate::config::model::Role::EntryPoint);
        assert_eq!(
            crate::check::api::Rule::check(&crate::module::rule::MainShape, &context).len(),
            expected,
            "{wait}"
        );
    }
}

#[test]
fn given_shutdown_wait_inside_associated_function_when_checked_then_only_the_signal_wait_passes() {
    for (helper, expected) in [
        (
            "if let Err(error) = tokio::signal::ctrl_c().await { drop(error); }",
            0,
        ),
        (
            "let (sender, mut receiver) = tokio::sync::mpsc::channel::<u8>(1); receiver.recv().await;",
            1,
        ),
    ] {
        let source = format!(
            "mod di {{ pub struct RootModule; impl RootModule {{ pub fn new() -> Self {{ Self }} }} }} mod util {{ pub struct ShutdownSignal; impl ShutdownSignal {{ pub async fn wait() {{ {helper} }} }} }} fn main() {{ let runtime = tokio::runtime::Builder::new_multi_thread().build(); let root = runtime.block_on(async {{ let root = di::RootModule::new(); root.on_enable(); util::ShutdownSignal::wait().await; root }}); root.on_disable(); }}"
        );
        let mut context = crate::test::declaration::util::read_code_context(&source);
        context.project_config.crates[0].role = Some(crate::config::model::Role::EntryPoint);
        let findings = crate::check::api::Rule::check(&crate::module::rule::MainShape, &context);
        assert_eq!(findings.len(), expected, "{helper}: {findings:?}");
        for finding in &findings {
            assert_eq!("MainShape", finding.finding.rule_id.0);
            assert_eq!(Some(1), finding.finding.location.line);
        }
    }
}

#[test]
fn given_shutdown_wait_inside_workspace_helper_when_checked_then_only_the_signal_wait_passes() {
    for (helper, expected) in [
        (
            "if let Err(error) = tokio::signal::ctrl_c().await { drop(error); }",
            0,
        ),
        (
            "let (sender, mut receiver) = tokio::sync::mpsc::channel::<u8>(1); receiver.recv().await;",
            1,
        ),
    ] {
        let source = format!(
            "mod di {{ pub struct RootModule; impl RootModule {{ pub fn new() -> Self {{ Self }} }} }} mod util {{ pub async fn wait_for_shutdown() {{ {helper} }} }} fn main() {{ let runtime = tokio::runtime::Builder::new_multi_thread().build(); let root = runtime.block_on(async {{ let root = di::RootModule::new(); root.on_enable(); util::wait_for_shutdown().await; root }}); root.on_disable(); }}"
        );
        let mut context = crate::test::declaration::util::read_code_context(&source);
        context.project_config.crates[0].role = Some(crate::config::model::Role::EntryPoint);
        let findings = crate::check::api::Rule::check(&crate::module::rule::MainShape, &context);
        assert_eq!(findings.len(), expected, "{helper}: {findings:?}");
        for finding in &findings {
            assert_eq!("MainShape", finding.finding.rule_id.0);
            assert_eq!(Some(1), finding.finding.location.line);
        }
    }
}

#[test]
fn given_shutdown_wait_in_one_match_arm_when_checked_then_main_is_rejected() {
    for (wait, expected) in [
        (
            "match mode { 1 => { tokio::signal::ctrl_c().await; } _ => {} }",
            1,
        ),
        (
            "match mode { 1 => { tokio::signal::ctrl_c().await; } _ => { tokio::signal::ctrl_c().await; } }",
            0,
        ),
    ] {
        let source = format!(
            "mod di {{ pub struct RootModule; impl RootModule {{ pub fn new() -> Self {{ Self }} }} }} fn main() {{ let mode = std::env::args().count(); let runtime = tokio::runtime::Builder::new_multi_thread().build(); let root = runtime.block_on(async {{ let root = di::RootModule::new(); root.on_enable(); {wait} root }}); root.on_disable(); }}"
        );
        let mut context = crate::test::declaration::util::read_code_context(&source);
        context.project_config.crates[0].role = Some(crate::config::model::Role::EntryPoint);
        assert_eq!(
            crate::check::api::Rule::check(&crate::module::rule::MainShape, &context).len(),
            expected,
            "{wait}"
        );
    }
}

#[test]
fn given_token_or_workspace_method_wait_when_checked_then_only_a_shutdown_wait_passes() {
    for (helper, wait, expected) in [
        (
            "tokio::signal::ctrl_c().await;",
            "let token = tokio_util::sync::CancellationToken::new(); token.cancelled().await;",
            vec![],
        ),
        (
            "tokio::signal::ctrl_c().await;",
            "let signal = util::ShutdownSignal::new(); signal.wait().await;",
            vec![],
        ),
        (
            "let (sender, mut receiver) = tokio::sync::mpsc::channel::<u8>(1); receiver.recv().await;",
            "let signal = util::ShutdownSignal::new(); signal.wait().await;",
            vec![Some(3)],
        ),
        (
            "tokio::signal::ctrl_c().await;",
            "let token = vendor::CancellationToken::new(); token.cancelled().await;",
            vec![Some(3)],
        ),
    ] {
        let source = format!(
            "mod di {{ pub struct RootModule; impl RootModule {{ pub fn new() -> Self {{ Self }} }} }}\nmod util {{ pub struct ShutdownSignal; impl ShutdownSignal {{ pub fn new() -> Self {{ Self }} pub async fn wait(&self) {{ {helper} }} }} }}\nfn main() {{ let runtime = tokio::runtime::Builder::new_multi_thread().build(); let root = runtime.block_on(async {{ let root = di::RootModule::new(); root.on_enable(); {wait} root }}); root.on_disable(); }}"
        );
        let mut context = crate::test::declaration::util::read_code_context(&source);
        let mut dependencies = context.indexes[0].dependencies.clone();
        dependencies.push("tokio_util".to_owned());
        context.indexes = vec![
            crate::source::syn::CrateIndexBuilder::new(&context.crates[0], dependencies).build(),
        ];
        context.project_config.crates[0].role = Some(crate::config::model::Role::EntryPoint);
        let lines: Vec<Option<u32>> =
            crate::check::api::Rule::check(&crate::module::rule::MainShape, &context)
                .iter()
                .map(|finding| finding.finding.location.line)
                .collect();
        assert_eq!(lines, expected, "{wait} / {helper}");
    }
}

#[test]
fn given_annotated_local_of_workspace_type_when_its_method_waits_then_only_a_shutdown_wait_passes()
{
    for (helper, expected) in [
        ("tokio::signal::ctrl_c().await;", vec![]),
        (
            "let (sender, mut receiver) = tokio::sync::mpsc::channel::<u8>(1); receiver.recv().await;",
            vec![Some(4)],
        ),
    ] {
        let source = format!(
            "use crate::util::ShutdownSignal;\nmod di {{ pub struct RootModule; impl RootModule {{ pub fn new() -> Self {{ Self }} }} }}\nmod util {{ pub struct ShutdownSignal; impl ShutdownSignal {{ pub fn new() -> Self {{ Self }} pub async fn wait(&self) {{ {helper} }} }} }}\nfn main() {{ let runtime = tokio::runtime::Builder::new_multi_thread().build(); let root = runtime.block_on(async {{ let root = di::RootModule::new(); root.on_enable(); let signal: ShutdownSignal = ShutdownSignal::new(); signal.wait().await; root }}); root.on_disable(); }}"
        );
        let mut context = crate::test::declaration::util::read_code_context(&source);
        context.project_config.crates[0].role = Some(crate::config::model::Role::EntryPoint);
        let lines: Vec<Option<u32>> =
            crate::check::api::Rule::check(&crate::module::rule::MainShape, &context)
                .iter()
                .map(|finding| finding.finding.location.line)
                .collect();
        assert_eq!(lines, expected, "{helper}");
    }
}

#[test]
fn given_main_of_a_binary_entry_point_with_a_library_when_checked_then_it_constructs_the_root_module_of_the_library()
 {
    let context =
        crate::test::check::usecase::read_case_context("CrateTargets", "pass-binary-entry-point");
    assert!(crate::check::api::Rule::check(&crate::module::rule::MainShape, &context).is_empty());
}

const ROOT: &str = "mod di { pub struct RootModule; impl RootModule { pub fn new() -> Self { Self } pub fn run(&self) -> bool { true } } }";

fn build_entry_context(source: &str) -> crate::check::model::RuleContext {
    let mut context = crate::test::declaration::util::read_code_context(source);
    context.project_config.crates[0].role = Some(crate::config::model::Role::EntryPoint);
    context
}

fn list_main_shape_lines(context: &crate::check::model::RuleContext) -> Vec<Option<u32>> {
    crate::check::api::Rule::check(&crate::module::rule::MainShape, context)
        .iter()
        .map(|finding| {
            assert_eq!("MainShape", finding.finding.rule_id.0);
            finding.finding.location.line
        })
        .collect()
}

#[test]
fn given_synchronous_main_with_a_root_without_lifecycle_when_checked_then_the_one_shot_program_passes()
 {
    for main in [
        "fn main() -> std::process::ExitCode { let root = di::RootModule::new(); if root.run() { std::process::ExitCode::SUCCESS } else { std::process::ExitCode::FAILURE } }",
        "fn main() { di::RootModule::new().run(); }",
        "fn main() { let Some(argument) = std::env::args().nth(1) else { return; }; let root = di::RootModule::new(); root.run(); }",
        "fn main() { std::process::exit(i32::from(di::RootModule::new().run())); }",
        "use crate::di::RootModule; fn main() { let root = RootModule::new(); root.run(); }",
    ] {
        let source = format!("{}\n{}", ROOT, main);
        let expected: Vec<Option<u32>> = vec![];
        let lines = list_main_shape_lines(&build_entry_context(&source));
        assert_eq!(lines, expected, "{source}");
    }
}

#[test]
fn given_synchronous_main_that_constructs_no_root_module_when_checked_then_main_is_rejected() {
    for (line, main) in [
        (ROOT, r#"fn main() { println!("done"); }"#),
        (ROOT, "fn main() { let root = di::RootModule; root.run(); }"),
        (ROOT, "fn main() { let build = || di::RootModule::new(); }"),
        (
            ROOT,
            "fn main() { fn build() -> di::RootModule { di::RootModule::new() } }",
        ),
        (
            "mod di { pub struct BillingModule; impl BillingModule { pub fn new() -> Self { Self } pub fn run(&self) -> bool { true } } }",
            "fn main() { di::BillingModule::new().run(); }",
        ),
        (
            "mod model { pub struct RootModule; impl RootModule { pub fn new() -> Self { Self } pub fn run(&self) -> bool { true } } }",
            "fn main() { model::RootModule::new().run(); }",
        ),
    ] {
        let source = format!("{}\n{}", line, main);
        let expected: Vec<Option<u32>> = vec![Some(2)];
        let lines = list_main_shape_lines(&build_entry_context(&source));
        assert_eq!(lines, expected, "{source}");
    }
}

#[test]
fn given_synchronous_main_with_a_lifecycle_root_when_checked_then_main_is_rejected() {
    let default_main = "fn main() { di::RootModule::new().run(); }";
    for (implementation, main) in [
        (
            "trait Lifecycle { fn on_enable(&self); fn on_disable(&self); } impl Lifecycle for di::RootModule { fn on_enable(&self) {} fn on_disable(&self) {} }",
            default_main,
        ),
        (
            "trait Lifecycle { fn on_enable(&self); fn on_disable(&self); } impl Lifecycle for di::RootModule { fn on_enable(&self) {} fn on_disable(&self) {} }",
            "fn main() { let root = di::RootModule::new(); root.on_enable(); root.run(); root.on_disable(); }",
        ),
        (
            "mod lifecycle { pub trait Lifecycle { fn on_enable(&self); } } mod wiring { use crate::lifecycle::Lifecycle as Startable; impl Startable for crate::di::RootModule { fn on_enable(&self) {} } }",
            default_main,
        ),
        (
            "trait Lifecycle { fn on_enable(&self); } #[cfg(unix)] impl Lifecycle for di::RootModule { fn on_enable(&self) {} }",
            default_main,
        ),
    ] {
        let source = format!("{} {}\n{}", ROOT, implementation, main);
        let expected: Vec<Option<u32>> = vec![Some(2)];
        let lines = list_main_shape_lines(&build_entry_context(&source));
        assert_eq!(lines, expected, "{source}");
    }
    let cfg_split_roots = "trait Lifecycle { fn on_enable(&self); } mod di { #[cfg(unix)] pub struct RootModule; #[cfg(unix)] impl RootModule { pub fn new() -> Self { Self } pub fn run(&self) -> bool { true } } #[cfg(not(unix))] pub struct RootModule; #[cfg(not(unix))] impl RootModule { pub fn new() -> Self { Self } pub fn run(&self) -> bool { true } } #[cfg(not(unix))] impl crate::Lifecycle for RootModule { fn on_enable(&self) {} } }";
    let source = format!("{}\n{}", cfg_split_roots, default_main);
    let expected: Vec<Option<u32>> = vec![Some(2)];
    let lines = list_main_shape_lines(&build_entry_context(&source));
    assert_eq!(lines, expected, "{source}");
}

#[test]
fn given_lifecycle_of_another_type_or_another_trait_of_the_root_when_checked_then_the_one_shot_program_passes()
 {
    let main = "fn main() { di::RootModule::new().run(); }";
    for implementation in [
        "trait Lifecycle { fn on_enable(&self); } struct Session; impl Lifecycle for Session { fn on_enable(&self) {} }",
        "impl Drop for di::RootModule { fn drop(&mut self) {} }",
    ] {
        let source = format!("{} {}\n{}", ROOT, implementation, main);
        let expected: Vec<Option<u32>> = vec![];
        let lines = list_main_shape_lines(&build_entry_context(&source));
        assert_eq!(lines, expected, "{source}");
    }
}

#[test]
fn given_configured_lifecycle_traits_when_checked_then_only_a_root_with_a_configured_trait_is_rejected()
 {
    let main = "fn main() { di::RootModule::new().run(); }";
    for (implementation, expected) in [
        (
            "trait Startable { fn on_enable(&self); } impl Startable for di::RootModule { fn on_enable(&self) {} }",
            vec![Some(2)],
        ),
        (
            "trait Lifecycle { fn on_enable(&self); } impl Lifecycle for di::RootModule { fn on_enable(&self) {} }",
            vec![],
        ),
    ] {
        let source = format!("{} {}\n{}", ROOT, implementation, main);
        let mut context = build_entry_context(&source);
        context.workspace.root_manifest = crate::workspace::util::parse_toml_file(
            "Cargo.toml",
            "[workspace.metadata.klibs-rules]\nlifecycle-traits = ['Startable']",
        )
        .expect("manifest");
        let lines = list_main_shape_lines(&context);
        assert_eq!(lines, expected, "{source}");
    }
}

#[test]
fn given_configured_root_module_name_when_checked_then_only_its_construction_makes_a_one_shot_program()
 {
    let source_root = "mod di { pub struct RootModule; impl RootModule { pub fn new() -> Self { Self } pub fn run(&self) -> bool { true } } pub struct CompositionRoot; impl CompositionRoot { pub fn new() -> Self { Self } pub fn run(&self) -> bool { true } } }";
    for (main, expected) in [
        ("fn main() { di::CompositionRoot::new().run(); }", vec![]),
        ("fn main() { di::RootModule::new().run(); }", vec![Some(2)]),
    ] {
        let source = format!("{}\n{}", source_root, main);
        let mut context = build_entry_context(&source);
        context.workspace.root_manifest = crate::workspace::util::parse_toml_file(
            "Cargo.toml",
            "[workspace.metadata.klibs-rules]\nroot-module = 'CompositionRoot'",
        )
        .expect("manifest");
        let lines = list_main_shape_lines(&context);
        assert_eq!(lines, expected, "{source}");
    }
}

#[test]
fn given_synchronous_main_that_uses_an_async_runtime_when_checked_then_main_is_rejected() {
    for runtime in [
        "let runtime = tokio::runtime::Builder::new_current_thread().build();",
        "let runtime = tokio::runtime::Runtime::new();",
        "let guard = tokio::runtime::Handle::current().enter();",
        "use tokio::runtime::Runtime; let runtime = Runtime::new();",
        "let start = || tokio::runtime::Runtime::new(); start();",
        "fn start() { let runtime = tokio::runtime::Runtime::new(); } start();",
        "let runtimes = vec![tokio::runtime::Runtime::new()];",
        "futures::executor::block_on(async {});",
        "let handle = vendor::Handle::new(); handle.block_on(async {});",
        "let wait = |handle: vendor::Handle| handle.block_on(async {});",
        "assert!(vendor::block_on(async { true }));",
    ] {
        let main = format!("fn main() {{ {} di::RootModule::new().run(); }}", runtime);
        let source = format!("{}\n{}", ROOT, main);
        let expected: Vec<Option<u32>> = vec![Some(2)];
        let lines = list_main_shape_lines(&build_entry_context(&source));
        assert_eq!(lines, expected, "{source}");
    }
}

#[test]
fn given_async_main_with_a_root_without_lifecycle_when_checked_then_main_is_rejected() {
    for main in [
        "#[tokio::main] async fn main() { di::RootModule::new().run(); }",
        "#[vendor::main] async fn main() { di::RootModule::new().run(); }",
    ] {
        let source = format!("{}\n{}", ROOT, main);
        let expected: Vec<Option<u32>> = vec![Some(2)];
        let lines = list_main_shape_lines(&build_entry_context(&source));
        assert_eq!(lines, expected, "{source}");
    }
}
