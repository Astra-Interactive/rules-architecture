mod api {
    pub trait Rules {
        fn exceeds(&self, limit: &crate::model::Rate) -> Self;
        fn is_zero(&self) -> bool;
        fn limit(&self) -> Option<u8>;
    }
}
mod model {
    struct Money(i64);
    struct Rate(i64);
    impl crate::api::Rules for Money {
        fn exceeds(&self, limit: &Rate) -> Self { todo!() }
        fn is_zero(&self) -> bool { self.0 == 0 }
        fn limit(&self) -> Option<u8> { None }
    }
}
