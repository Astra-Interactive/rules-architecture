fn total(prices: &[u32]) -> u32 {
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
}
fn parse_all(raws: &[&str]) -> Result<Vec<u32>, std::num::ParseIntError> {
    let mut parsed = Vec::new();
    for raw in raws {
        parsed.push(raw.parse::<u32>()?);
    }
    Ok(parsed)
}
fn checked_sum(vs: &[u32]) -> Result<u32, Error> {
    let mut sum = 0;
    for v in vs {
        sum += check(v)?;
    }
    Ok(sum)
}
fn labelled_sum(vs: &[u32]) -> u32 {
    let mut sum = 0;
    'outer: for v in vs {
        sum += v;
    }
    sum
}
