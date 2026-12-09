mod model {
    struct Money(i64);
    impl Money { fn cents(&self) -> i64 { self.0 } }
    impl TryFrom<i64> for Money { type Error = (); fn try_from(cents: i64) -> Result<Self, ()> { Ok(Self(cents)) } }
    struct Span { start: u32, end: u32 }
    impl Span { fn start(&self) -> u32 { self.start } fn end(&self) -> u32 { self.end } }
    impl TryFrom<SpanParts> for Span { type Error = (); fn try_from(parts: SpanParts) -> Result<Self, ()> { Ok(Self { start: parts.start, end: parts.end }) } }
    struct SpanParts { pub(crate) start: u32, pub(crate) end: u32 }
}
