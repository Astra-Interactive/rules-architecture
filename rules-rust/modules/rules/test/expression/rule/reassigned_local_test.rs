use crate::expression::rule::ReassignedLocal;
use crate::test::declaration::util::assert_code_findings;
use crate::test::declaration::util::assert_code_fixture;

#[test]
fn given_persistent_code_fixtures_when_checked_then_match_exact_anchors() {
    assert_code_fixture(&ReassignedLocal, "ReassignedLocal", "bad");
    assert_code_fixture(&ReassignedLocal, "ReassignedLocal", "good");
}

#[test]
fn given_loop_sum_into_mut_local_when_checked_then_reports_the_let_line() {
    assert_code_findings(
        &ReassignedLocal,
        "ReassignedLocal",
        r#"fn total(prices: &[u32]) -> u32 {
    let mut sum = 0;
    for price in prices {
        sum += price;
    }
    sum
}"#,
        &[2],
    );
}

#[test]
fn given_loop_push_into_mut_vec_when_checked_then_reports_the_let_line() {
    assert_code_findings(
        &ReassignedLocal,
        "ReassignedLocal",
        r#"fn names(items: &[Item]) -> Vec<String> {
    let mut names = Vec::new();
    for item in items {
        names.push(item.name.clone());
    }
    names
}"#,
        &[2],
    );
}

#[test]
fn given_loop_filter_under_if_when_checked_then_reports_the_let_line() {
    assert_code_findings(
        &ReassignedLocal,
        "ReassignedLocal",
        r#"fn large(values: &[u32]) -> Vec<u32> {
    let mut big = Vec::new();
    for value in values {
        if *value > 10 {
            big.push(*value);
        }
    }
    big
}"#,
        &[2],
    );
}

#[test]
fn given_loops_push_str_extend_insert_sum_when_checked_then_reports_each_let() {
    assert_code_findings(
        &ReassignedLocal,
        "ReassignedLocal",
        r#"fn join(parts: &[&str]) -> String {
    let mut text = String::new();
    for part in parts {
        text.push_str(part);
    }
    text
}
fn flatten(groups: &[Vec<u32>]) -> Vec<u32> {
    let mut all = Vec::new();
    for group in groups {
        all.extend(group.iter().copied());
    }
    all
}
fn index(words: &[String]) -> HashSet<String> {
    let mut seen = HashSet::new();
    for word in words {
        seen.insert(word.clone());
    }
    seen
}
fn count(values: &[u32]) -> u32 {
    let mut sum: u32 = 0;
    for value in values {
        sum += value;
    }
    sum
}"#,
        &[2, 9, 16, 23],
    );
}

#[test]
fn given_branch_chain_assignments_when_checked_then_reports_the_let_line() {
    assert_code_findings(
        &ReassignedLocal,
        "ReassignedLocal",
        r#"fn label(level: u32) -> &'static str {
    let mut text = "low";
    if level > 5 {
        text = "high";
    } else if level > 2 {
        text = "mid";
    }
    text
}"#,
        &[2],
    );
}

#[test]
fn given_if_let_assignment_when_checked_then_reports_the_let_line() {
    assert_code_findings(
        &ReassignedLocal,
        "ReassignedLocal",
        r#"fn limit(configured: Option<u32>) -> u32 {
    let mut limit = 10;
    if let Some(value) = configured {
        limit = value;
    }
    limit
}"#,
        &[2],
    );
}

#[test]
fn given_match_arms_with_empty_arm_when_checked_then_reports_the_let_line() {
    assert_code_findings(
        &ReassignedLocal,
        "ReassignedLocal",
        r#"fn kind(flag: Flag) -> Kind {
    let mut kind = Kind::Plain;
    match flag {
        Flag::A => kind = Kind::Alpha,
        Flag::B => {
            kind = Kind::Beta;
        }
        _ => {}
    }
    kind
}"#,
        &[2],
    );
}

#[test]
fn given_accumulation_in_closure_and_nested_block_when_checked_then_reports_both_lets() {
    assert_code_findings(
        &ReassignedLocal,
        "ReassignedLocal",
        r#"fn run(rows: &[Vec<u32>], enabled: bool) {
    let sums = rows.iter().map(|row| {
        let mut sum = 0;
        for value in row {
            sum += value;
        }
        sum
    });
    if enabled {
        let mut names = Vec::new();
        for row in rows {
            names.push(row.len());
        }
        consume(sums, names);
    }
}"#,
        &[3, 10],
    );
}

#[test]
fn given_format_macro_in_pushed_value_when_checked_then_reports_the_let_line() {
    assert_code_findings(
        &ReassignedLocal,
        "ReassignedLocal",
        r#"fn render(parts: &[&str]) -> String {
    let mut text = String::new();
    for part in parts {
        text.push_str(&format!("{part};"));
    }
    text
}"#,
        &[2],
    );
}

#[test]
fn given_compliant_expression_forms_when_checked_then_reports_nothing() {
    assert_code_findings(
        &ReassignedLocal,
        "ReassignedLocal",
        r#"fn total(prices: &[u32]) -> u32 {
    prices.iter().sum::<u32>()
}
fn names(items: &[Item]) -> Vec<String> {
    items.iter().map(|item| item.name.clone()).collect::<Vec<_>>()
}
fn large(values: &[u32]) -> Vec<u32> {
    values.iter().filter(|value| **value > 10).copied().collect::<Vec<_>>()
}
fn label(level: u32) -> &'static str {
    let text = if level > 5 { "high" } else if level > 2 { "mid" } else { "low" };
    text
}
fn kind(flag: Flag) -> Kind {
    let kind = match flag { Flag::A => Kind::Alpha, _ => Kind::Plain };
    kind
}"#,
        &[],
    );
}

#[test]
fn given_loop_body_with_try_operator_when_checked_then_reports_nothing() {
    assert_code_findings(
        &ReassignedLocal,
        "ReassignedLocal",
        r#"fn parse_all(raws: &[&str]) -> Result<Vec<u32>, std::num::ParseIntError> {
    let mut parsed = Vec::new();
    for raw in raws {
        parsed.push(raw.parse::<u32>()?);
    }
    Ok(parsed)
}"#,
        &[],
    );
}

#[test]
fn given_loop_body_with_await_when_checked_then_reports_nothing() {
    assert_code_findings(
        &ReassignedLocal,
        "ReassignedLocal",
        r#"async fn fetch_all(ids: &[u32]) -> Vec<String> {
    let mut results = Vec::new();
    for id in ids {
        results.push(fetch(id).await);
    }
    results
}"#,
        &[],
    );
}

#[test]
fn given_loop_body_with_try_continue_or_return_when_checked_then_reports_nothing() {
    assert_code_findings(
        &ReassignedLocal,
        "ReassignedLocal",
        r#"fn checked_sum(vs: &[u32]) -> Result<u32, Error> {
    let mut sum = 0;
    for v in vs {
        sum += check(v)?;
    }
    Ok(sum)
}
fn skipping_sum(vs: &[Option<u32>]) -> u32 {
    let mut sum = 0;
    for v in vs {
        sum += match v { Some(v) => v, None => continue }
    }
    sum
}
fn returning_sum(vs: &[Option<u32>]) -> u32 {
    let mut sum = 0;
    for v in vs {
        sum += match v { Some(v) => v, None => return 0 }
    }
    sum
}"#,
        &[],
    );
}

#[test]
fn given_loop_body_with_two_statements_when_checked_then_reports_nothing() {
    assert_code_findings(
        &ReassignedLocal,
        "ReassignedLocal",
        r#"fn logged_sum(vs: &[u32]) -> u32 {
    let mut sum = 0;
    for v in vs {
        log(v);
        sum += v;
    }
    sum
}"#,
        &[],
    );
}

#[test]
fn given_other_statement_before_loop_or_branch_when_checked_then_reports_nothing() {
    assert_code_findings(
        &ReassignedLocal,
        "ReassignedLocal",
        r#"fn offset_sum(vs: &[u32]) -> u32 {
    let mut sum = 0;
    let offset = 1;
    for v in vs {
        sum += v;
    }
    sum + offset
}
fn gated(ready: bool) -> u32 {
    let mut sum = 0;
    log();
    if ready {
        sum = 1;
    }
    sum
}"#,
        &[],
    );
}

#[test]
fn given_while_and_loop_accumulation_when_checked_then_reports_nothing() {
    assert_code_findings(
        &ReassignedLocal,
        "ReassignedLocal",
        r#"fn drain(mut stack: Vec<u32>) -> u32 {
    let mut sum = 0;
    while let Some(v) = stack.pop() {
        sum += v;
    }
    sum
}
fn accumulate(next: impl Fn() -> u32) -> u32 {
    let mut total = 0;
    loop {
        total += next();
        if total > 9 {
            break;
        }
    }
    total
}"#,
        &[],
    );
}

#[test]
fn given_local_in_element_iterator_or_condition_when_checked_then_reports_nothing() {
    assert_code_findings(
        &ReassignedLocal,
        "ReassignedLocal",
        r#"fn names(items: &[Item]) -> Vec<usize> {
    let mut names = Vec::new();
    for item in items {
        names.push(names.len());
    }
    names
}
fn bounded() -> u32 {
    let mut sum = 0;
    for v in 0..sum {
        sum += v;
    }
    sum
}
fn flip() -> u32 {
    let mut x = 1;
    if x > 0 {
        x = 2;
    }
    x
}"#,
        &[],
    );
}

#[test]
fn given_branch_not_a_single_plain_assignment_when_checked_then_reports_nothing() {
    assert_code_findings(
        &ReassignedLocal,
        "ReassignedLocal",
        r#"fn logged_label(c: bool) -> &'static str {
    let mut text = "none";
    if c {
        log();
        text = "a";
    }
    text
}
fn other_target(c: bool, mut other: &'static str) -> &'static str {
    let mut text = "none";
    if c {
        other = "b";
    }
    text
}
fn counted(c: bool) -> u32 {
    let mut total = 0;
    if c {
        total += 1;
    }
    total
}
fn parsed(raw: &str, c: bool) -> Result<u32, Error> {
    let mut value = 0;
    if c {
        value = read(raw)?;
    }
    Ok(value)
}
fn kinded(flag: Flag) -> Kind {
    let mut kind = Kind::Plain;
    match flag {
        Flag::A => kind = Kind::Alpha,
        Flag::B => return Kind::Beta,
        _ => {}
    }
    kind
}"#,
        &[],
    );
}

#[test]
fn given_loop_pushing_to_another_collection_when_checked_then_reports_nothing() {
    assert_code_findings(
        &ReassignedLocal,
        "ReassignedLocal",
        r#"fn collect_values(vs: &[u32], other: &mut Vec<u32>) -> u32 {
    let mut sum = 0;
    for v in vs {
        other.push(*v);
    }
    sum
}"#,
        &[],
    );
}

#[test]
fn given_custom_macro_in_loop_body_when_checked_then_reports_nothing() {
    assert_code_findings(
        &ReassignedLocal,
        "ReassignedLocal",
        r#"fn total(prices: &[u32]) -> u32 {
    let mut sum = 0;
    for price in prices {
        sum += tally!(price);
    }
    sum
}"#,
        &[],
    );
}

#[test]
fn given_plain_assignment_or_tuple_pattern_when_checked_then_reports_nothing() {
    assert_code_findings(
        &ReassignedLocal,
        "ReassignedLocal",
        r#"fn last_value(vs: &[u32]) -> u32 {
    let mut last = 0;
    for v in vs {
        last = *v;
    }
    last
}
fn first_sum(pair: (u32, u32), vs: &[u32]) -> u32 {
    let (mut a, b) = pair;
    for v in vs {
        a += v;
    }
    a + b
}"#,
        &[],
    );
}

#[test]
fn given_local_without_initializer_when_checked_then_reports_nothing() {
    assert_code_findings(
        &ReassignedLocal,
        "ReassignedLocal",
        r#"fn pick(c: bool) -> u32 {
    let mut x;
    if c { x = 1; } else { x = 2; }
    x
}"#,
        &[],
    );
}

#[test]
fn given_labelled_loop_when_checked_then_reports_nothing() {
    assert_code_findings(
        &ReassignedLocal,
        "ReassignedLocal",
        r#"fn labelled_sum(vs: &[u32]) -> u32 {
    let mut sum = 0;
    'outer: for v in vs {
        sum += v;
    }
    sum
}"#,
        &[],
    );
}

#[test]
fn given_user_builder_type_with_push_when_checked_then_reports_nothing() {
    assert_code_findings(
        &ReassignedLocal,
        "ReassignedLocal",
        r#"fn build(nodes: &[Node]) -> Tree {
    let mut tree = Tree::new();
    for node in nodes {
        tree.push(node.clone());
    }
    tree
}"#,
        &[],
    );
}

#[test]
fn given_annotated_non_std_type_with_push_when_checked_then_reports_nothing() {
    assert_code_findings(
        &ReassignedLocal,
        "ReassignedLocal",
        r#"fn build(nodes: &[Node]) -> Tree {
    let mut tree: Tree = make_tree();
    for node in nodes {
        tree.push(node.clone());
    }
    tree
}"#,
        &[],
    );
}

#[test]
fn given_annotated_std_type_with_arbitrary_init_when_checked_then_reports_the_let_line() {
    assert_code_findings(
        &ReassignedLocal,
        "ReassignedLocal",
        r#"fn names(items: &[Item]) -> Vec<String> {
    let mut names: Vec<String> = make_names();
    for item in items {
        names.push(item.name.clone());
    }
    names
}"#,
        &[2],
    );
}

#[test]
fn given_std_collection_initializers_when_checked_then_reports_each_let() {
    assert_code_findings(
        &ReassignedLocal,
        "ReassignedLocal",
        r#"fn collect_ids(ids: &[u32]) -> Vec<u32> {
    let mut out = vec![];
    for id in ids {
        out.push(*id);
    }
    out
}
fn names(items: &[Item]) -> Vec<String> {
    let mut names = Vec::with_capacity(items.len());
    for item in items {
        names.push(item.name.clone());
    }
    names
}
fn text(parts: &[&str]) -> String {
    let mut text = String::default();
    for part in parts {
        text.push_str(part);
    }
    text
}
fn index(items: &[Item]) -> BTreeMap<u32, Item> {
    let mut index = BTreeMap::new();
    for item in items {
        index.insert(item.id, item.clone());
    }
    index
}"#,
        &[2, 9, 16, 23],
    );
}

#[test]
fn given_compound_operators_when_checked_then_reports_each_let() {
    assert_code_findings(
        &ReassignedLocal,
        "ReassignedLocal",
        r#"fn product(values: &[u32]) -> u32 {
    let mut product = 1;
    for v in values {
        product *= v;
    }
    product
}
fn difference(values: &[u32]) -> u32 {
    let mut x = 1;
    for v in values {
        x -= v;
    }
    x
}
fn either(values: &[u32]) -> u32 {
    let mut x = 0;
    for v in values {
        x |= v;
    }
    x
}
fn shifted(values: &[u32]) -> u32 {
    let mut x = 1;
    for v in values {
        x <<= v;
    }
    x
}"#,
        &[2, 9, 16, 23],
    );
}

#[test]
fn given_let_else_and_sub_pattern_bindings_when_checked_then_reports_nothing() {
    assert_code_findings(
        &ReassignedLocal,
        "ReassignedLocal",
        r#"fn total_after_first(first: Option<u32>, vs: &[u32]) -> u32 {
    let Some(mut sum) = first else { return 0; };
    for v in vs {
        sum += v;
    }
    sum
}
fn ref_total(vs: &[u32]) -> u32 {
    let ref mut total = 0;
    for v in vs {
        total += v;
    }
    total
}
fn at_total(vs: &[u32]) -> u32 {
    let mut total @ _ = 0;
    for v in vs {
        total += v;
    }
    total
}"#,
        &[],
    );
}

#[test]
fn given_else_if_let_chain_assignment_when_checked_then_reports_the_let_line() {
    assert_code_findings(
        &ReassignedLocal,
        "ReassignedLocal",
        r#"fn limit(a: Option<u32>, b: Option<u32>) -> u32 {
    let mut limit = 10;
    if let Some(value) = a {
        limit = value;
    } else if let Some(other) = b {
        limit = other;
    }
    limit
}"#,
        &[2],
    );
}

#[test]
fn given_match_arm_guard_without_local_when_checked_then_reports_the_let_line() {
    assert_code_findings(
        &ReassignedLocal,
        "ReassignedLocal",
        r#"fn pick(value: Option<u32>) -> u32 {
    let mut chosen = 0;
    match value {
        Some(number) if number > 3 => chosen = number,
        _ => {}
    }
    chosen
}"#,
        &[2],
    );
}

#[test]
fn given_match_arm_guard_mentioning_local_when_checked_then_reports_nothing() {
    assert_code_findings(
        &ReassignedLocal,
        "ReassignedLocal",
        r#"fn pick(value: Option<u32>) -> u32 {
    let mut chosen = 0;
    match value {
        Some(number) if number > chosen => chosen = number,
        _ => {}
    }
    chosen
}"#,
        &[],
    );
}

#[test]
fn given_break_as_only_exit_when_checked_then_reports_nothing() {
    assert_code_findings(
        &ReassignedLocal,
        "ReassignedLocal",
        r#"fn sum_until_none(vs: &[Option<u32>]) -> u32 {
    let mut sum = 0;
    for v in vs {
        sum += match v { Some(v) => v, None => break }
    }
    sum
}"#,
        &[],
    );
}
