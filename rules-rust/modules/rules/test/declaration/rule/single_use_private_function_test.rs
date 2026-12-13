use crate::check::api::Rule;
use crate::check::model::RuleContext;
use crate::declaration::rule::SingleUsePrivateFunction;
use crate::source::model::SourceTree;
use crate::source::syn::CrateIndexBuilder;
use crate::source::syn::ModuleTreeWalker;
use crate::test::check::usecase::read_case_context;
use crate::test::declaration::util::assert_code_findings;
use crate::test::declaration::util::assert_code_fixture;
use crate::test::declaration::util::read_code_context;
use std::fs;

fn build_lets(prefix: &str, count: usize) -> String {
    (0..count)
        .map(|index| format!("    let {prefix}{index} = {index};\n"))
        .collect()
}

fn build_offsets_source(caller_lets: usize) -> String {
    format!(
        "fn offsets() -> u32 {{\n{}    a0\n}}\npub fn run() -> u32 {{\n{}    offsets()\n}}",
        build_lets("a", 10),
        build_lets("b", caller_lets),
    )
}

fn read_code_context_with_child_files(source: &str, child_files: &[&str]) -> RuleContext {
    let mut context = read_case_context("ImplementationName", "pass-syntax");
    let directory = tempfile::tempdir().expect("temporary source directory");
    fs::create_dir(directory.path().join("src")).expect("source directory");
    fs::write(directory.path().join("src/lib.rs"), source).expect("source file");
    for child in child_files {
        let path = directory.path().join(child);
        let parent = path.parent().expect("child parent directory");
        fs::create_dir_all(parent).expect("child source directory");
        fs::write(&path, "").expect("child source file");
    }
    let crate_name = context.crates[0].crate_name.clone();
    let target = context.crates[0].target.clone();
    context.crates = vec![
        ModuleTreeWalker::new(directory.path().to_owned(), crate_name, target)
            .walk_crate("src/lib.rs", SourceTree::Src),
    ];
    let dependencies = [
        "tokio",
        "futures",
        "futures_executor",
        "async_trait",
        "serde",
        "parking_lot",
        "tracing",
        "log",
        "uuid",
        "vendor",
    ]
    .into_iter()
    .map(str::to_owned)
    .collect::<Vec<_>>();
    context.indexes = context
        .crates
        .iter()
        .map(|sources| CrateIndexBuilder::new(sources, dependencies.clone()).build())
        .collect();
    context
}

#[test]
fn given_persistent_code_fixtures_when_checked_then_match_exact_anchors() {
    assert_code_fixture(&SingleUsePrivateFunction, "SingleUsePrivateFunction", "bad");
    assert_code_fixture(
        &SingleUsePrivateFunction,
        "SingleUsePrivateFunction",
        "good",
    );
}

#[test]
fn given_private_free_fn_called_once_when_checked_then_reports_its_line() {
    assert_code_findings(
        &SingleUsePrivateFunction,
        "SingleUsePrivateFunction",
        r#"fn double(value: u32) -> u32 {
    value * 2
}
pub fn run() -> u32 {
    double(4)
}"#,
        &[1],
    );
}

#[test]
fn given_private_method_called_once_when_checked_then_passes() {
    assert_code_findings(
        &SingleUsePrivateFunction,
        "SingleUsePrivateFunction",
        r#"struct Counter { count: u32 }
impl Counter {
    fn next_count(&self) -> u32 {
        self.count + 1
    }
    pub fn advance(&self) -> u32 {
        self.next_count()
    }
}"#,
        &[],
    );
}

#[test]
fn given_private_assoc_fn_called_once_when_checked_then_passes() {
    assert_code_findings(
        &SingleUsePrivateFunction,
        "SingleUsePrivateFunction",
        r#"struct Label;
impl Label {
    fn prefix() -> &'static str {
        "id-"
    }
    pub fn render(&self) -> String {
        Self::prefix().to_owned()
    }
}"#,
        &[],
    );
}

#[test]
fn given_private_fn_in_inline_module_when_checked_then_reports_its_line() {
    assert_code_findings(
        &SingleUsePrivateFunction,
        "SingleUsePrivateFunction",
        r#"mod inner {
    fn twice(value: u32) -> u32 {
        value * 2
    }
    pub fn run() -> u32 {
        twice(3)
    }
}"#,
        &[2],
    );
}

#[test]
fn given_private_fn_called_inside_closure_when_checked_then_reports_its_line() {
    assert_code_findings(
        &SingleUsePrivateFunction,
        "SingleUsePrivateFunction",
        r#"fn parse(raw: &str) -> usize {
    raw.len()
}
pub fn lengths(items: &[&str]) -> Vec<usize> {
    items.iter().map(|item| parse(item)).collect()
}"#,
        &[1],
    );
}

#[test]
fn given_several_private_fns_called_once_when_checked_then_reports_each_line() {
    assert_code_findings(
        &SingleUsePrivateFunction,
        "SingleUsePrivateFunction",
        r#"fn first(value: u32) -> u32 {
    value + 1
}
fn second(value: u32) -> u32 {
    value + 2
}
pub fn run() -> u32 {
    first(1) + second(2)
}"#,
        &[1, 4],
    );
}

#[test]
fn given_callee_below_size_limit_when_checked_then_reports_its_line() {
    let source = build_offsets_source(20);
    assert_code_findings(
        &SingleUsePrivateFunction,
        "SingleUsePrivateFunction",
        &source,
        &[1],
    );
}

#[test]
fn given_call_site_below_nesting_limit_when_checked_then_reports_its_line() {
    assert_code_findings(
        &SingleUsePrivateFunction,
        "SingleUsePrivateFunction",
        r#"fn pick(v: u32) -> u32 {
    if v > 0 {
        if v > 1 { 2 } else { 3 }
    } else {
        4
    }
}
pub fn run(a: u32) -> u32 {
    pick(a)
}"#,
        &[1],
    );
}

#[test]
fn given_private_fn_called_twice_when_checked_then_passes() {
    assert_code_findings(
        &SingleUsePrivateFunction,
        "SingleUsePrivateFunction",
        r#"fn double(value: u32) -> u32 {
    value * 2
}
pub fn run() -> u32 {
    double(1) + double(2)
}"#,
        &[],
    );
}

#[test]
fn given_public_fns_called_once_when_checked_then_passes() {
    assert_code_findings(
        &SingleUsePrivateFunction,
        "SingleUsePrivateFunction",
        r#"pub fn double(value: u32) -> u32 {
    value * 2
}
pub(crate) fn triple(value: u32) -> u32 {
    value * 3
}
pub fn run() -> u32 {
    double(1) + triple(2)
}"#,
        &[],
    );
}

#[test]
fn given_private_fn_used_as_function_value_when_checked_then_passes() {
    assert_code_findings(
        &SingleUsePrivateFunction,
        "SingleUsePrivateFunction",
        r#"fn parse(raw: &str) -> usize {
    raw.len()
}
pub fn lengths(items: &[&str]) -> Vec<usize> {
    items.iter().copied().map(parse).collect::<Vec<_>>()
}"#,
        &[],
    );
}

#[test]
fn given_private_fn_with_try_operator_when_checked_then_passes() {
    assert_code_findings(
        &SingleUsePrivateFunction,
        "SingleUsePrivateFunction",
        r#"fn parse_count(raw: &str) -> Result<u32, std::num::ParseIntError> {
    let count = u32::from_str(raw)?;
    Ok(count)
}
pub fn read_count(raw: &str) -> Result<u32, std::num::ParseIntError> {
    parse_count(raw)
}"#,
        &[],
    );
}

#[test]
fn given_private_fn_with_early_return_when_checked_then_passes() {
    assert_code_findings(
        &SingleUsePrivateFunction,
        "SingleUsePrivateFunction",
        r#"fn clamp_value(value: u32) -> u32 {
    if value > 10 {
        return 10;
    }
    value
}
pub fn run() -> u32 {
    clamp_value(42)
}"#,
        &[],
    );
}

#[test]
fn given_recursive_private_fn_when_checked_then_passes() {
    assert_code_findings(
        &SingleUsePrivateFunction,
        "SingleUsePrivateFunction",
        r#"fn depth(n: u32) -> u32 { if n == 0 { 0 } else { depth(n - 1) + 1 } }
pub fn run() -> u32 {
    depth(3)
}"#,
        &[],
    );
}

#[test]
fn given_inline_or_cfg_attributed_fn_when_checked_then_passes() {
    assert_code_findings(
        &SingleUsePrivateFunction,
        "SingleUsePrivateFunction",
        r#"#[inline]
fn scale(value: u32) -> u32 {
    value * 3
}
#[cfg(unix)]
fn platform() -> u32 {
    1
}
pub fn run() -> u32 {
    scale(2) + platform()
}"#,
        &[],
    );
}

#[test]
fn given_trait_impl_method_and_helper_when_checked_then_passes() {
    assert_code_findings(
        &SingleUsePrivateFunction,
        "SingleUsePrivateFunction",
        r#"struct Id(u32);
impl std::fmt::Display for Id {
    fn fmt(&self, f: &mut std::fmt::Formatter<'_>) -> std::fmt::Result {
        write!(f, "{}", self.0)
    }
}
impl Greeter for Id {
    fn greet(&self) -> String {
        self.helper()
    }
    fn helper(&self) -> String {
        format!("id {}", self.0)
    }
}"#,
        &[],
    );
}

#[test]
fn given_private_async_fn_awaited_once_when_checked_then_passes() {
    assert_code_findings(
        &SingleUsePrivateFunction,
        "SingleUsePrivateFunction",
        r#"async fn load() -> u32 {
    1
}
pub async fn run() -> u32 {
    load().await
}"#,
        &[],
    );
}

#[test]
fn given_generic_fn_and_impl_trait_param_when_checked_then_passes() {
    assert_code_findings(
        &SingleUsePrivateFunction,
        "SingleUsePrivateFunction",
        r#"fn id<T>(value: T) -> T {
    value
}
fn show(value: impl Display) -> String {
    value.to_string()
}
pub fn run() -> String {
    show(id(1))
}"#,
        &[],
    );
}

#[test]
fn given_call_inside_macro_argument_when_checked_then_passes() {
    assert_code_findings(
        &SingleUsePrivateFunction,
        "SingleUsePrivateFunction",
        r#"fn render() -> String {
    String::new()
}
pub fn run() {
    println!("{}", render());
}"#,
        &[],
    );
}

#[test]
fn given_field_and_method_with_same_name_when_checked_then_passes() {
    assert_code_findings(
        &SingleUsePrivateFunction,
        "SingleUsePrivateFunction",
        r#"struct Buffer { size: usize }
impl Buffer {
    fn size(&self) -> usize {
        self.size
    }
    pub fn grow(&self) -> usize {
        self.size() + self.size
    }
}"#,
        &[],
    );
}

#[test]
fn given_private_fn_in_util_module_when_checked_then_passes() {
    assert_code_findings(
        &SingleUsePrivateFunction,
        "SingleUsePrivateFunction",
        "mod util { fn once(v: u32) -> u32 { v + 1 } pub fn run() -> u32 { once(1) } }",
        &[],
    );
}

#[test]
fn given_private_fn_in_test_tree_when_checked_then_passes() {
    let source = "fn helper() -> u32 { 1 }\npub fn run() -> u32 { helper() }";
    let mut context = read_code_context(source);
    for module in &mut context.indexes[0].modules {
        module.tree = SourceTree::Test;
    }
    assert!(SingleUsePrivateFunction.check(&context).is_empty());
}

#[test]
fn given_private_fn_in_fixture_tree_when_checked_then_passes() {
    let source = "fn helper() -> u32 { 1 }\npub fn run() -> u32 { helper() }";
    let mut context = read_code_context(source);
    for module in &mut context.indexes[0].modules {
        module.tree = SourceTree::Fixture;
    }
    assert!(SingleUsePrivateFunction.check(&context).is_empty());
}

#[test]
fn given_private_fn_in_cfg_test_module_when_checked_then_passes() {
    assert_code_findings(
        &SingleUsePrivateFunction,
        "SingleUsePrivateFunction",
        r#"#[cfg(test)]
mod tests {
    fn helper() -> u32 {
        1
    }
    fn run() -> u32 {
        helper()
    }
}"#,
        &[],
    );
}

#[test]
fn given_merged_body_over_line_limit_when_checked_then_passes() {
    let source = build_offsets_source(55);
    assert_code_findings(
        &SingleUsePrivateFunction,
        "SingleUsePrivateFunction",
        &source,
        &[],
    );
}

#[test]
fn given_merged_depth_over_nesting_limit_when_checked_then_passes() {
    assert_code_findings(
        &SingleUsePrivateFunction,
        "SingleUsePrivateFunction",
        r#"fn pick(v: u32) -> u32 {
    if v > 0 {
        if v > 1 { 2 } else { 3 }
    } else {
        4
    }
}
pub fn run(a: bool, b: bool, c: bool) -> u32 {
    if a {
        if b {
            if c {
                return pick(1);
            }
        }
    }
    0
}"#,
        &[],
    );
}

#[test]
fn given_private_fn_never_called_when_checked_then_passes() {
    assert_code_findings(
        &SingleUsePrivateFunction,
        "SingleUsePrivateFunction",
        r#"fn unused() -> u32 {
    1
}
pub fn run() -> u32 {
    2
}"#,
        &[],
    );
}

#[test]
fn given_doc_commented_private_fn_called_once_when_checked_then_reports_its_line() {
    assert_code_findings(
        &SingleUsePrivateFunction,
        "SingleUsePrivateFunction",
        r#"/// Doubles the value.
fn double(value: u32) -> u32 {
    value * 2
}
pub fn run() -> u32 {
    double(4)
}"#,
        &[2],
    );
}

#[test]
fn given_main_fn_called_once_when_checked_then_passes() {
    assert_code_findings(
        &SingleUsePrivateFunction,
        "SingleUsePrivateFunction",
        r#"fn main() -> u32 {
    1
}
pub fn run() -> u32 {
    main()
}"#,
        &[],
    );
}

#[test]
fn given_lifetime_generic_and_where_clause_fns_called_once_when_checked_then_passes() {
    assert_code_findings(
        &SingleUsePrivateFunction,
        "SingleUsePrivateFunction",
        r#"fn first<'a>(items: &'a [u32]) -> &'a u32 {
    &items[0]
}
fn same(value: u32) -> u32 where u32: Copy {
    value
}
pub fn run(items: &[u32]) -> u32 {
    *first(items) + same(1)
}"#,
        &[],
    );
}

#[test]
fn given_const_fn_called_once_when_checked_then_passes() {
    assert_code_findings(
        &SingleUsePrivateFunction,
        "SingleUsePrivateFunction",
        r#"const fn twice(v: u32) -> u32 {
    v * 2
}
pub fn run() -> u32 {
    twice(2)
}"#,
        &[],
    );
}

#[test]
fn given_unsafe_fn_called_once_when_checked_then_passes() {
    assert_code_findings(
        &SingleUsePrivateFunction,
        "SingleUsePrivateFunction",
        r#"unsafe fn raw() -> u32 {
    1
}
pub fn run() -> u32 {
    unsafe { raw() }
}"#,
        &[],
    );
}

#[test]
fn given_extern_c_fn_called_once_when_checked_then_passes() {
    assert_code_findings(
        &SingleUsePrivateFunction,
        "SingleUsePrivateFunction",
        r#"extern "C" fn callback() -> u32 {
    1
}
pub fn run() -> u32 {
    callback()
}"#,
        &[],
    );
}

#[test]
fn given_pub_super_fn_called_once_when_checked_then_passes() {
    assert_code_findings(
        &SingleUsePrivateFunction,
        "SingleUsePrivateFunction",
        r#"mod inner {
    pub(super) fn helper() -> u32 {
        1
    }
}
pub fn run() -> u32 {
    inner::helper()
}"#,
        &[],
    );
}

#[test]
fn given_fn_in_file_with_out_of_line_child_module_when_checked_then_passes() {
    let source = r#"mod leaf;
fn double(value: u32) -> u32 {
    value * 2
}
pub fn run() -> u32 {
    double(4)
}"#;
    let context = read_code_context_with_child_files(source, &["src/leaf.rs"]);
    assert!(SingleUsePrivateFunction.check(&context).is_empty());
}

#[test]
fn given_fn_in_inline_module_with_out_of_line_child_when_checked_then_passes() {
    let source = r#"mod outer {
    mod leaf;
    fn double(value: u32) -> u32 {
        value * 2
    }
    pub fn run() -> u32 {
        double(4)
    }
}"#;
    let context = read_code_context_with_child_files(source, &["src/outer/leaf.rs"]);
    assert!(SingleUsePrivateFunction.check(&context).is_empty());
}

#[test]
fn given_only_call_in_static_initializer_when_checked_then_passes() {
    assert_code_findings(
        &SingleUsePrivateFunction,
        "SingleUsePrivateFunction",
        r#"fn base() -> u32 {
    1
}
static START: u32 = base();"#,
        &[],
    );
}

#[test]
fn given_only_call_in_const_initializer_when_checked_then_passes() {
    assert_code_findings(
        &SingleUsePrivateFunction,
        "SingleUsePrivateFunction",
        r#"fn base() -> u32 {
    1
}
const BEGIN: u32 = base();"#,
        &[],
    );
}

#[test]
fn given_only_call_in_trait_default_method_when_checked_then_passes() {
    assert_code_findings(
        &SingleUsePrivateFunction,
        "SingleUsePrivateFunction",
        r#"fn base() -> u32 {
    1
}
trait Runner {
    fn run(&self) -> u32 {
        base()
    }
}"#,
        &[],
    );
}

#[test]
fn given_only_call_in_test_module_when_checked_then_passes() {
    assert_code_findings(
        &SingleUsePrivateFunction,
        "SingleUsePrivateFunction",
        r#"fn helper() -> u32 {
    1
}
#[cfg(test)]
mod tests {
    fn run() -> u32 {
        super::helper()
    }
}"#,
        &[],
    );
}

#[test]
fn given_nested_fn_called_once_when_checked_then_passes() {
    assert_code_findings(
        &SingleUsePrivateFunction,
        "SingleUsePrivateFunction",
        r#"pub fn run() -> u32 {
    fn local(value: u32) -> u32 {
        value
    }
    local(1)
}"#,
        &[],
    );
}

#[test]
fn given_mention_in_string_literal_when_checked_then_passes() {
    assert_code_findings(
        &SingleUsePrivateFunction,
        "SingleUsePrivateFunction",
        r#"fn default_port() -> u16 {
    8080
}
pub struct Config {
    #[serde(default = "default_port")]
    pub port: u16,
}
pub fn run() -> u16 {
    default_port()
}"#,
        &[],
    );
}

#[test]
fn given_format_capture_mention_when_checked_then_passes() {
    assert_code_findings(
        &SingleUsePrivateFunction,
        "SingleUsePrivateFunction",
        r#"fn label() -> String {
    String::new()
}
pub fn run() -> String {
    let value = label();
    format!("{value}-{label}")
}"#,
        &[],
    );
}

#[test]
fn given_same_shape_without_format_capture_when_checked_then_reports_its_line() {
    assert_code_findings(
        &SingleUsePrivateFunction,
        "SingleUsePrivateFunction",
        r#"fn label() -> String {
    String::new()
}
pub fn run() -> String {
    label()
}"#,
        &[1],
    );
}
