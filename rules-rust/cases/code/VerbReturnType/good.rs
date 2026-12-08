fn create_order() -> Result<u32, ()> { Ok(1) }
fn parse_order(raw: &str) -> Result<u32, ()> { Ok(1) }
fn find_order(id: u32) -> Option<u32> { Some(id) }
fn find_stored(id: u32) -> Result<Option<u32>, ()> { Ok(Some(id)) }
async fn find_remote(id: u32) -> Option<u32> { Some(id) }
fn is_open(id: u32) -> bool { id > 0 }
fn has_order(id: u32) -> bool { id > 0 }
fn can_pay(id: u32) -> bool { id > 0 }
fn should_retry(id: u32) -> bool { id > 0 }
async fn is_remote_open(id: u32) -> bool { id > 0 }
fn build_order() -> u32 { 1 }
fn finder() -> u32 { 1 }
fn island() {}
#[test]
fn create_in_test() -> u32 { 1 }
struct Row;
trait Reader {
    fn find_row(&self) -> Option<Row>;
    fn is_ready(&self) -> bool;
}
impl Reader for Row {
    fn find_row(&self) -> Option<Row> { None }
    fn is_ready(&self) -> bool { true }
}
