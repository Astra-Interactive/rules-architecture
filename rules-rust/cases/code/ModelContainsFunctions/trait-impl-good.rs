mod api {
    pub trait Describe {
        fn describe(&self) -> String;
        fn merge(self, other: crate::model::Money) -> crate::model::Money;
    }
    pub trait Decide {
        fn is_zero(&self) -> bool;
    }
}
mod model {
    struct Money(i64);
    impl std::fmt::Display for Money {
        fn fmt(&self, formatter: &mut std::fmt::Formatter<'_>) -> std::fmt::Result { Ok(()) }
    }
    impl crate::api::Describe for Money {
        fn describe(&self) -> String { String::new() }
        fn merge(self, other: Money) -> Money { self }
    }
}
mod util {
    impl crate::api::Decide for crate::model::Money {
        fn is_zero(&self) -> bool { true }
    }
}
