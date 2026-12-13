fn double(value: u32) -> u32 {
    value * 2
}
pub fn run() -> u32 {
    double(1) + double(2)
}
fn parse(raw: &str) -> usize {
    raw.len()
}
pub fn lengths(items: &[&str]) -> Vec<usize> {
    items.iter().copied().map(parse).collect::<Vec<_>>()
}
fn parse_count(raw: &str) -> Result<u32, std::num::ParseIntError> {
    let count = u32::from_str(raw)?;
    Ok(count)
}
pub fn read_count(raw: &str) -> Result<u32, std::num::ParseIntError> {
    parse_count(raw)
}
fn depth(n: u32) -> u32 { if n == 0 { 0 } else { depth(n - 1) + 1 } }
pub fn run() -> u32 {
    depth(3)
}
struct Buffer { size: usize }
impl Buffer {
    fn size(&self) -> usize {
        self.size
    }
    pub fn grow(&self) -> usize {
        self.size() + self.size
    }
}
