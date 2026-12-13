fn double(value: u32) -> u32 {
    value * 2
}
pub fn run() -> u32 {
    double(4)
}
mod inner {
    fn twice(value: u32) -> u32 {
        value * 2
    }
    pub fn run() -> u32 {
        twice(3)
    }
}
fn parse(raw: &str) -> usize {
    raw.len()
}
pub fn lengths(items: &[&str]) -> Vec<usize> {
    items.iter().map(|item| parse(item)).collect()
}
fn first(value: u32) -> u32 {
    value + 1
}
fn second(value: u32) -> u32 {
    value + 2
}
pub fn run() -> u32 {
    first(1) + second(2)
}
