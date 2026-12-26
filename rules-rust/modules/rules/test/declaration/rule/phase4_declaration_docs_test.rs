use crate::check::api::Rule;
use crate::check::model::{Anchor, RuleContext};
use crate::comment::rule::{DocCommentScope, IntraDocLink};
use crate::declaration::rule::{BareIdentifier, CallbackDeclaration};
use crate::test::declaration::util::read_code_context;
use crate::tuple::rule::AnonymousTuple;

fn assert_lines(rule: &dyn Rule, context: &RuleContext, expected: &[u32]) {
    assert!(
        context
            .indexes
            .iter()
            .all(|index| index.unanalysable.is_empty()),
        "unexpected source blind spot"
    );
    let findings = rule.check(context);
    let mut actual: Vec<_> = findings
        .iter()
        .map(|finding| {
            let Anchor::Node { file, span } = &finding.anchor else {
                panic!("Node expected")
            };
            assert_eq!(&finding.finding.location.path, file);
            assert_eq!(finding.finding.location.line, Some(span.start.line));
            span.start.line
        })
        .collect();
    actual.sort_unstable();
    assert_eq!(expected, actual, "{findings:?}");
}

fn persistent_context(name: &str, half: &str) -> (RuleContext, String) {
    let directory = std::path::Path::new(env!("CARGO_MANIFEST_DIR"))
        .join("../../cases/code")
        .join(name);
    let stem = format!("phase4-declaration-{half}");
    let source = std::fs::read_to_string(directory.join(format!("{stem}.rs"))).expect("fixture");
    let mut context = read_code_context(&source);
    if name == "DocCommentScope" {
        context.workspace.members[0].manifest = crate::workspace::util::parse_toml_file(
            "Cargo.toml",
            "[package]\nname=\"case-sample\"\nversion=\"0.1.0\"",
        )
        .expect("version");
    }
    (
        context,
        std::fs::read_to_string(directory.join(format!("{stem}.tsv"))).expect("expectations"),
    )
}

#[test]
fn given_persistent_phase4_declaration_pairs_when_checked_then_ids_subjects_and_node_anchors_match()
{
    let rules: &[(&str, &dyn Rule)] = &[
        ("BareIdentifier", &BareIdentifier),
        ("CallbackDeclaration", &CallbackDeclaration),
        ("AnonymousTuple", &AnonymousTuple),
        ("DocCommentScope", &DocCommentScope),
        ("IntraDocLink", &IntraDocLink),
    ];
    for (name, rule) in rules {
        for half in ["bad", "good"] {
            let (context, expected) = persistent_context(name, half);
            assert!(
                context
                    .indexes
                    .iter()
                    .all(|index| index.unanalysable.is_empty())
            );
            let mut actual: Vec<_> = rule
                .check(&context)
                .iter()
                .map(|finding| {
                    let Anchor::Node { file, span } = &finding.anchor else {
                        panic!("node")
                    };
                    assert_eq!(finding.finding.location.path, *file);
                    assert_eq!(finding.finding.location.line, Some(span.start.line));
                    format!(
                        "{}\t{}:{}\tNode\t{}",
                        finding.finding.rule_id.0, file, span.start.line, finding.finding.subject
                    )
                })
                .collect();
            actual.sort();
            let mut expected: Vec<_> = expected
                .lines()
                .filter(|line| !line.is_empty())
                .map(str::to_owned)
                .collect();
            expected.sort();
            assert_eq!(expected, actual, "{name}/{half}");
        }
    }
}

#[test]
fn given_single_model_fields_when_checked_then_tuple_serde_and_nonmodel_types_are_distinguished() {
    assert_lines(
        &BareIdentifier,
        &read_code_context(
            "mod model {\nstruct Money { cents: i64 }\nstruct Valid(i64); #[derive(serde::Serialize)] struct Wire { cents: i64 } } mod file { struct Row { value: i64 } }",
        ),
        &[2],
    );
}

#[test]
fn given_callback_fields_when_checked_then_real_aliases_and_generic_bounds_report_but_collections_and_local_fn_pass()
 {
    let source = "type Completion<T: ?Sized> = Box<T>;\nstruct Worker { handler: Completion<dyn Fn()> }\ntrait TimerListener {}\nstruct Timer { listener: std::sync::Arc<dyn TimerListener> }\nstruct Generic<F: Fn()> { handler: F }\nstruct Collection { handlers: Vec<fn()> }\nmod local { trait Fn {} struct Local { handler: Box<dyn Fn> } }\n#[cfg(test)] mod tests { struct Worker { handler: Box<dyn std::ops::Fn()> } }";
    assert_lines(
        &CallbackDeclaration,
        &read_code_context(source),
        &[2, 3, 4, 5],
    );
}

#[test]
fn given_maybe_closure_bounds_when_checked_then_only_the_real_bound_makes_a_callback() {
    let source = "struct Inline<F: ?Fn()> { handler: F }\nstruct Real<F: Fn()> { handler: F }\nstruct Clause<F> where F: ?FnMut() { handler: F }\nstruct Object { handler: Box<dyn ?FnOnce()> }";
    assert_lines(&CallbackDeclaration, &read_code_context(source), &[2]);
}

#[test]
fn given_maybe_closure_bounds_on_named_callbacks_when_checked_then_only_the_real_bound_reports() {
    let source = "struct Inline<F: ?Fn()> { on_done: F }\nstruct Real<F: Fn()> { on_done: F }\nstruct Clause<F> where F: ?FnMut() { on_done: F }\nstruct Object { on_done: Box<dyn ?FnOnce()> }\nfn bind<F: ?Fn()>(on_done: F) {}\nfn bind_real<F: Fn()>(on_done: F) {}";
    assert_lines(&CallbackDeclaration, &read_code_context(source), &[2, 6]);
}

#[test]
fn given_tuple_bindings_when_checked_then_destructuring_and_named_channel_values_pass() {
    assert_lines(
        &AnonymousTuple,
        &read_code_context(
            "fn work() {\nlet tuple = (1, 2);\nlet (head, tail) = (1, 2);\nlet channels = tokio::sync::mpsc::channel::<u64>(8);\nlet named = channel();\n} struct Channel { sender: u64, receiver: u64 } fn channel() -> Channel { todo!() }",
        ),
        &[2, 4],
    );
    assert_lines(
        &AnonymousTuple,
        &read_code_context(
            "struct Parts { head: String, tail: String } struct Buffer(String); impl Buffer { fn split_at(&self, index: usize) -> Parts { todo!() } } fn work(buffer: Buffer) { let parts = buffer.split_at(1); }",
        ),
        &[],
    );
}

#[test]
fn given_closure_parameter_destructuring_an_annotated_tuple_when_checked_then_only_the_named_tuple_reports()
 {
    assert_lines(
        &AnonymousTuple,
        &read_code_context(
            "fn names(counts: &std::collections::HashMap<String, u32>) -> Vec<String> {\n    counts.iter().map(|(name, count): (&String, &u32)| format!(\"{name}:{count}\")).collect()\n}\nfn sizes(counts: &std::collections::HashMap<String, u32>) -> usize {\n    counts.iter().map(|pair: (&String, &u32)| pair.1).count()\n}",
        ),
        &[5, 5],
    );
}

#[test]
fn given_published_todo_and_unimplemented_when_checked_then_requires_a_panics_section() {
    let mut context = read_code_context(
        "pub fn export_invoice(total: u64) -> String { unimplemented!() }\npub fn import_invoice(raw: &str) -> u64 { todo!() }\n/// Reads the total.\n///\n/// # Panics\n///\n/// Always: the reader is not written yet.\npub fn read_total(raw: &str) -> u64 { todo!() }\npub fn count(total: u64) -> u64 { total }",
    );
    context.workspace.members[0].manifest = crate::workspace::util::parse_toml_file(
        "Cargo.toml",
        "[package]\nname=\"case-sample\"\nversion=\"0.1.0\"",
    )
    .expect("version");
    assert_lines(&DocCommentScope, &context, &[1, 2]);
}

#[test]
fn given_doc_scope_rules_when_checked_then_impl_docs_labels_and_published_panic_contracts_are_precise()
 {
    let mut context = read_code_context(
        "trait Contract { fn run(&self); } struct Handler; impl Contract for Handler {\n/// # Errors\n/// Never fails.\nfn run(&self) {} }\n/// Errors: not a heading.\nfn wrong() {}\npub fn panic_on_input(value: bool) { assert!(value); }\n/// # Panics\n/// Panics on missing input.\npub fn valid(value: bool) { assert!(value); }",
    );
    context.workspace.members[0].manifest = crate::workspace::util::parse_toml_file(
        "Cargo.toml",
        "[package]\nname=\"case-sample\"\nversion=\"0.1.0\"\n",
    )
    .expect("published metadata");
    assert_lines(&DocCommentScope, &context, &[2, 5, 7]);
    context = read_code_context(
        "/// Wrong.\nfn wrong() {}\n/// # Errors\n/// Returns [`Failure`] for missing input.\nfn valid() {}\n/// Platform issue: [details](https://example.invalid/issue).\nfn reason() {}",
    );
    context.workspace.members[0].manifest =
        crate::workspace::util::parse_toml_file("Cargo.toml", "[package]\nname=\"case-sample\"\n")
            .expect("application metadata");
    assert_lines(&DocCommentScope, &context, &[1]);
}

#[test]
fn given_published_unwrap_and_custom_expect_when_checked_then_only_known_panicking_receivers_require_panics()
 {
    let mut context = read_code_context(
        "pub fn value(input: Option<u64>) -> u64 { input.unwrap() }\npub struct Counter; impl Counter { pub fn expect(&self) -> u64 { 1 } }\npub fn count(counter: &Counter) -> u64 { counter.expect() }",
    );
    context.workspace.members[0].manifest = crate::workspace::util::parse_toml_file(
        "Cargo.toml",
        "[package]\nname=\"case-sample\"\nversion=\"0.1.0\"",
    )
    .expect("version");
    assert_lines(&DocCommentScope, &context, &[1]);
}

#[test]
fn given_doc_code_spans_when_checked_then_only_resolved_unlinked_candidates_report() {
    assert_lines(
        &IntraDocLink,
        &read_code_context(
            "struct Order; impl Order { fn load() {} }\n/// `Order` and `Order::load`, but `Order::missing` and `Unknown`.\n/// [`Order`] already links it.\n/// ```rust\n/// `Order` in a fenced example.\n/// ```\n/// Escaped \\`Order\\` stays text.\nfn work() {}",
        ),
        &[2, 2],
    );
}

#[test]
fn given_doc_self_members_and_private_scope_when_checked_then_real_member_identity_is_used() {
    // `Self::run` in the doc of `run` itself is not reported: a comment does not link the item it
    // documents (the docs-rust skill, What to write).
    assert_lines(
        &IntraDocLink,
        &read_code_context(
            "mod model { pub struct Order; }\nmod api { use crate::model::Order as Purchase;\n/// `Purchase` resolves this alias.\nfn helper() {} }\nstruct Handler; impl Handler {\n/// `Self::run` exists and `Self::missing` does not.\nfn run(&self) {} }",
        ),
        &[3],
    );
    assert_lines(
        &IntraDocLink,
        &read_code_context(
            "struct Handler; impl Handler {\nfn run(&self) {}\n/// `Self::run` exists and `Self::missing` does not.\nfn stop(&self) {} }",
        ),
        &[3],
    );
}

#[test]
fn given_doc_alias_members_escaping_and_cfg_when_checked_then_markdown_and_semantic_scopes_are_distinct()
 {
    assert_lines(
        &IntraDocLink,
        &read_code_context(
            "struct Order; impl Order { fn load() {} } type Purchase = Order;\n/// ``Purchase::load`` exists.\n/// [the `Order` type](https://example.invalid) already links it.\n/// \\[ `Order` ] is an escaped bracket, not a link.\n/// ```Order``` is an inline span, not a fence info string.\nfn work() {}\n#[cfg(unix)] struct Missing;\n#[cfg(not(unix))]\n/// `Missing` is unavailable in this scope.\nfn other() {}",
        ),
        &[2, 4, 5],
    );
}

#[test]
fn given_tdd_intra_doc_link_resolved_multisegment_path_when_written_as_code_then_reports_doc_line()
{
    let mut context = read_code_context(
        "pub mod sample { pub mod util { pub fn compute_value() -> u32 { 1 } } }\n/// See `crate::sample::util::compute_value`.\npub fn run() {}",
    );
    context.workspace.members[0].manifest = crate::workspace::util::parse_toml_file(
        "Cargo.toml",
        "[package]\nname=\"case-sample\"\nversion=\"0.1.0\"",
    )
    .expect("published manifest");
    assert_lines(&IntraDocLink, &context, &[2]);
}
