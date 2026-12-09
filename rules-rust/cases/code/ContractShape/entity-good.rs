mod invoice {
    pub mod api {
        pub trait InvoiceRepository: Send + Sync {}
    }
    pub mod model {
        pub struct Invoice;
    }
}
mod claim {
    pub mod api {
        pub trait Invoice: Send + Sync {}
    }
    pub mod model {
        pub struct Claim;
    }
}
