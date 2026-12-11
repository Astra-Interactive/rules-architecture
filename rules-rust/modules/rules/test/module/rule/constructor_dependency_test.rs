#[test]
fn given_traitless_behavior_when_constructed_by_consumer_then_inject_dependency() {
    for operation in [
        "std::net::TcpStream::connect(\"localhost:25\")",
        "std::fs::write(\"message\", \"sent\")",
    ] {
        crate::test::module::util::assert_di_lines(
            &crate::module::rule::ConstructorDependency,
            &format!(
                "struct SmtpMailSender; impl SmtpMailSender {{ fn new() -> Self {{ Self }} fn send(&self) {{ let _result = {operation}; }} }}\nstruct Reminder; impl Reminder {{ fn new() -> Self {{ let sender = SmtpMailSender::new(); Self }} }}"
            ),
            &[2],
        );
    }
}

#[test]
fn given_traitless_data_codec_when_constructed_then_own_data_is_not_a_dependency() {
    crate::test::module::util::assert_di_lines(
        &crate::module::rule::ConstructorDependency,
        "struct Packet(Vec<u8>); impl Packet { fn new() -> Self { Self(Vec::new()) } fn encode(&self) -> Vec<u8> { self.0.clone() } fn update(&mut self) { self.0.push(1); } } struct Session; impl Session { fn new() -> Self { let packet = Packet::new(); Self } }",
        &[],
    );
}

#[test]
fn given_tdd_constructor_dependency_file_io_client_when_constructed_by_mail_sender_then_reports_factory_call()
 {
    crate::test::module::util::assert_di_lines(
        &crate::module::rule::ConstructorDependency,
        "use std::path::PathBuf;\nuse std::sync::Arc;\nstruct FileClient { path: PathBuf }\nimpl FileClient {\n    fn connect(path: PathBuf) -> Self { Self { path } }\n    fn load(&self) -> std::io::Result<String> { std::fs::read_to_string(&self.path) }\n}\nstruct FileMailSender;\nimpl FileMailSender {\n    fn new(path: PathBuf) -> Self {\n        let _client = Arc::new(FileClient::connect(path));\n        Self\n    }\n}",
        &[11],
    );
}

#[test]
fn given_cfg_exclusive_io_behavior_when_constructed_then_inactive_behavior_is_not_a_dependency() {
    crate::test::module::util::assert_di_lines(
        &crate::module::rule::ConstructorDependency,
        "struct Adapter; impl Adapter { fn new() -> Self { Self } #[cfg(unix)] fn send(&self) { let _result = std::fs::read(\"input\"); } } struct Consumer; #[cfg(not(unix))] impl Consumer { fn new() -> Self { let adapter = Adapter::new(); Self } }",
        &[],
    );
}

#[test]
fn given_real_cargo_rename_and_reexport_when_dependency_constructed_then_identity_and_statement_anchor_match()
 {
    use crate::source::api::SourceReader;
    use crate::workspace::api::WorkspaceReader;
    let directory = std::path::Path::new(env!("CARGO_MANIFEST_DIR"))
        .join("../../cases/code/ConstructorDependency/workspace");
    let mut context = crate::test::declaration::util::read_code_context("");
    context.workspace = crate::workspace::cargo::CargoWorkspaceReader::new(
        crate::workspace::util::resolve_cargo_path(),
    )
    .read_workspace(&directory)
    .expect("Cargo workspace");
    context.project_config =
        crate::config::util::parse_project_config(&context.workspace).expect("configuration");
    context.crates = crate::source::syn::SynSourceReader.read_sources(&context.workspace);
    context.indexes =
        crate::source::syn::CrateIndexBuilder::build_all(&context.crates, &context.workspace);
    assert!(
        context
            .indexes
            .iter()
            .all(|index| index.unanalysable.is_empty())
    );
    let findings =
        crate::check::api::Rule::check(&crate::module::rule::ConstructorDependency, &context);
    let actual = findings
        .iter()
        .map(|finding| {
            format!(
                "{}\t{}:{}\tNode\t{}",
                finding.finding.rule_id.0,
                finding.finding.location.path,
                finding.finding.location.line.expect("line"),
                finding.finding.subject
            )
        })
        .collect::<Vec<_>>()
        .join("\n");
    let expected = std::fs::read_to_string(directory.join("expected.tsv")).expect("exact findings");
    assert_eq!(expected.trim_end(), actual);
}

#[test]
fn given_workspace_constructors_when_checked_then_own_state_and_di_are_exempt_and_other_implementations_fail()
 {
    crate::test::module::util::assert_di_lines(
        &crate::module::rule::ConstructorDependency,
        "trait Repo {} struct Concrete; impl Repo for Concrete {} impl Concrete { fn new() -> Self { Self } }\n struct Consumer; impl Consumer { fn new() -> Self { let repo = Concrete::new(); Self } }",
        &[2],
    );
    crate::test::module::util::assert_di_lines(
        &crate::module::rule::ConstructorDependency,
        "trait Repo {} struct Concrete; impl Repo for Concrete {} impl Concrete { fn new() -> Self { Concrete } fn helper(&self) {} }\nmod di { struct OwnerModule; impl OwnerModule { fn new() -> Self { let repo = super::Concrete::new(); Self } } }",
        &[],
    );
}

#[test]
fn given_dependency_constructed_inside_macro_argument_when_checked_then_constructor_dependency_is_reported()
 {
    crate::test::module::util::assert_di_lines(
        &crate::module::rule::ConstructorDependency,
        "struct SmtpMailSender; impl SmtpMailSender { fn new() -> Self { Self } fn send(&self) { let _result = std::net::TcpStream::connect(\"localhost:25\"); } }\nstruct InvoiceReminder { senders: Vec<std::sync::Arc<SmtpMailSender>> }\nimpl InvoiceReminder { fn new() -> Self { Self { senders: vec![std::sync::Arc::new(SmtpMailSender::new())] } } }\nstruct SingleReminder { sender: std::sync::Arc<SmtpMailSender> }\nimpl SingleReminder { fn new() -> Self { Self { sender: std::sync::Arc::new(SmtpMailSender::new()) } } }",
        &[3, 5],
    );
}

#[test]
fn given_free_function_new_with_a_nested_function_when_it_constructs_a_dependency_after_it_then_it_is_a_constructor()
 {
    crate::test::module::util::assert_di_lines(
        &crate::module::rule::ConstructorDependency,
        "trait Repo {}\nstruct Concrete;\nimpl Repo for Concrete {}\nimpl Concrete { fn new() -> Self { Self } }\nfn new() { fn helper() {} let repo = Concrete::new(); }",
        &[5],
    );
}

#[test]
fn given_free_function_with_a_nested_function_named_new_when_it_constructs_a_dependency_after_it_then_it_is_not_a_constructor()
 {
    crate::test::module::util::assert_di_lines(
        &crate::module::rule::ConstructorDependency,
        "trait Repo {}\nstruct Concrete;\nimpl Repo for Concrete {}\nimpl Concrete { fn new() -> Self { Self } }\nfn run() { fn new() {} let repo = Concrete::new(); }",
        &[],
    );
}

#[test]
fn given_persistent_di_policy_pairs_when_checked_then_exact_nodes_and_subjects_match() {
    for half in ["bad", "good"] {
        crate::test::module::util::assert_di_fixture(
            &crate::module::rule::ConstructorDependency,
            "ConstructorDependency",
            half,
        );
    }
}
#[test]
fn given_task_scope_built_in_the_new_of_the_type_that_holds_it_when_checked_then_it_is_own_state() {
    crate::test::module::util::assert_di_lines(
        &crate::module::rule::ConstructorDependency,
        "mod task { pub(crate) mod memory { pub(crate) struct TaskScope { jobs: std::sync::Mutex<Vec<u8>> } impl TaskScope { pub(crate) fn new() -> Self { Self { jobs: std::sync::Mutex::new(Vec::new()) } } pub(crate) fn spawn(&self) {} pub(crate) fn abort(&self) {} } } }\nmod feature { pub(crate) struct FeatureParts { scope: crate::task::memory::TaskScope } impl FeatureParts { pub(crate) fn new() -> Self { Self { scope: crate::task::memory::TaskScope::new() } } pub(crate) fn disable(&self) { self.scope.abort(); } } }",
        &[],
    );
}

#[test]
fn given_known_factory_constructors_when_checked_then_dependencies_fail_and_local_state_passes() {
    for constructor in ["with_config", "from_config", "default"] {
        crate::test::module::util::assert_di_lines(
            &crate::module::rule::ConstructorDependency,
            &format!(
                "struct RemoteClient; impl RemoteClient {{ fn {constructor}() -> Self {{ Self }} fn send(&self) {{}} }}\nstruct Consumer; impl Consumer {{ fn new() -> Self {{ let client = RemoteClient::{constructor}(); Self }} }}"
            ),
            &[2],
        );
    }
    crate::test::module::util::assert_di_lines(
        &crate::module::rule::ConstructorDependency,
        "struct State; impl State { fn new() -> Self { Self } fn update(&mut self) {} } struct Consumer; impl Consumer { fn new() -> Self { let state = State::new(); let values = Vec::<u8>::new(); Self } }",
        &[],
    );
}

#[test]
fn given_host_composition_root_and_packet_representation_when_checked_then_neither_is_a_service_dependency()
 {
    crate::test::module::util::assert_di_lines(
        &crate::module::rule::ConstructorDependency,
        "mod di { pub struct RootModule; impl RootModule { pub fn new() -> Self { Self } } } struct Plugin; impl Plugin { fn on_load(&self) { let root = di::RootModule::new(); } } trait ClientboundPacket { fn encode(&self); } struct LoginDisconnect; impl ClientboundPacket for LoginDisconnect { fn encode(&self) {} } impl LoginDisconnect { fn new() -> Self { Self } } struct Session; impl Session { fn send(&self) { let packet = LoginDisconnect::new(); } }",
        &[],
    );
}

#[test]
fn given_entry_main_constructing_workspace_implementation_when_checked_then_reports_only_it() {
    let mut context = crate::test::module::util::read_di_context(
        "mod mail {\n    pub(crate) mod api { pub(crate) trait MailSender: Send + Sync {} }\n    pub(crate) mod smtp { pub(crate) struct SmtpMailSender; impl crate::mail::api::MailSender for SmtpMailSender {} impl SmtpMailSender { pub(crate) fn new() -> Self { Self } } }\n}\nmod di { pub struct RootModule; impl RootModule { pub fn new() -> Self { Self } } }\nfn main() -> std::process::ExitCode {\n    let root = di::RootModule::new();\n    let mail_sender: std::sync::Arc<dyn mail::api::MailSender> = std::sync::Arc::new(mail::smtp::SmtpMailSender::new());\n    std::process::ExitCode::SUCCESS\n}",
    );
    context.project_config.crates[0].role = Some(crate::config::model::Role::EntryPoint);
    let findings =
        crate::check::api::Rule::check(&crate::module::rule::ConstructorDependency, &context);
    let lines: Vec<u32> = findings
        .iter()
        .filter_map(|finding| finding.finding.location.line)
        .collect();
    assert_eq!(vec![8], lines, "{findings:?}");
}

#[test]
fn given_entry_root_functions_constructing_implementation_when_checked_then_reports_roots() {
    let mut context = crate::test::module::util::read_di_context(
        "mod mail {\n    pub(crate) mod api { pub(crate) trait MailSender: Send + Sync {} }\n    pub(crate) mod smtp { pub(crate) struct SmtpMailSender; impl crate::mail::api::MailSender for SmtpMailSender {} impl SmtpMailSender { pub(crate) fn new() -> Self { Self } } }\n}\nmod di { pub struct RootModule; impl RootModule { pub fn new() -> Self { Self } } }\nfn main() {\n    let mail_sender = mail::smtp::SmtpMailSender::new();\n}\nfn start_host() {\n    let mail_sender = mail::smtp::SmtpMailSender::new();\n}\nmod host { pub(crate) fn assemble() { let mail_sender = crate::mail::smtp::SmtpMailSender::new(); } }",
    );
    context.project_config.crates[0].role = Some(crate::config::model::Role::EntryPoint);
    let findings =
        crate::check::api::Rule::check(&crate::module::rule::ConstructorDependency, &context);
    let mut lines: Vec<u32> = findings
        .iter()
        .filter_map(|finding| finding.finding.location.line)
        .collect();
    lines.sort_unstable();
    assert_eq!(vec![7, 10, 12], lines, "{findings:?}");
}

#[test]
fn given_free_function_constructing_implementation_outside_di_when_checked_then_reports_only_it() {
    let context = crate::test::module::util::read_di_context(
        "mod mail {\n    pub(crate) mod api { pub(crate) trait MailSender: Send + Sync {} }\n    pub(crate) mod smtp { pub(crate) struct SmtpMailSender; impl crate::mail::api::MailSender for SmtpMailSender {} impl SmtpMailSender { pub(crate) fn new() -> Self { Self } } pub(crate) fn connect() -> SmtpMailSender { SmtpMailSender::new() } }\n}\nmod di { pub struct RootModule; impl RootModule { pub fn new() -> Self { Self } } pub(crate) fn assemble() { let mail_sender = crate::mail::smtp::SmtpMailSender::new(); } }\nmod command { pub(crate) fn start() { let mail_sender = crate::mail::smtp::SmtpMailSender::new(); } }",
    );
    let findings =
        crate::check::api::Rule::check(&crate::module::rule::ConstructorDependency, &context);
    let lines: Vec<u32> = findings
        .iter()
        .filter_map(|finding| finding.finding.location.line)
        .collect();
    assert_eq!(vec![6], lines, "{findings:?}");
}
