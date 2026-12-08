fn total(prices: &[u32]) -> u32 {
    let mut sum = 0;
    for price in prices {
        sum += price;
    }
    sum
}
fn names(items: &[Item]) -> Vec<String> {
    let mut names = Vec::new();
    for item in items {
        names.push(item.name.clone());
    }
    names
}
fn large(values: &[u32]) -> Vec<u32> {
    let mut big = Vec::new();
    for value in values {
        if *value > 10 {
            big.push(*value);
        }
    }
    big
}
fn join(parts: &[&str]) -> String {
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
}
fn label(level: u32) -> &'static str {
    let mut text = "low";
    if level > 5 {
        text = "high";
    } else if level > 2 {
        text = "mid";
    }
    text
}
fn limit(configured: Option<u32>) -> u32 {
    let mut limit = 10;
    if let Some(value) = configured {
        limit = value;
    }
    limit
}
fn kind(flag: Flag) -> Kind {
    let mut kind = Kind::Plain;
    match flag {
        Flag::A => kind = Kind::Alpha,
        Flag::B => {
            kind = Kind::Beta;
        }
        _ => {}
    }
    kind
}
