mod model {
    struct Value { field: u64 }
    impl Value { fn new(field: u64) -> Self { Self::try_from(field).expect("valid") } fn field(&self) -> u64 { self.field } const LIMIT: u64 = 1; }
    impl TryFrom<u64> for Value { type Error = (); fn try_from(field: u64) -> Result<Self, ()> { if field == 0 { return Err(()); } Ok(Self { field }) } }
    impl std::fmt::Display for Value {}
}
