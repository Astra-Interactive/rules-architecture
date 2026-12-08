fn create_order() -> u32 { 1 }
fn parse_order(raw: &str) -> u32 { 1 }
fn find_order(id: u32) -> Vec<u32> { vec![id] }
fn is_open(id: u32) -> u32 { id }
fn has_order(id: u32) -> Option<bool> { Some(true) }
fn can_pay(id: u32) {}
fn should_retry(id: u32) -> Result<bool, ()> { Ok(true) }
struct Cart;
impl Cart {
    fn create_line(&self) -> u32 { 1 }
    fn find_line(&self, id: u32) -> Result<u32, ()> { Ok(id) }
}
trait Reader {
    fn find_row(&self) -> u32;
}
