fn run() {
    if ready {
        first();
        second();
    }
}
struct Worker;
impl Worker {
    fn work(&self) {
        if let Some(value) = pending() {
            first(value);
            second(value);
        }
    }
}
trait Job {
    fn finish(&self) {
        if ready { first(); second(); }
    }
}
async fn fetch() { if ready { first(); second(); } }
