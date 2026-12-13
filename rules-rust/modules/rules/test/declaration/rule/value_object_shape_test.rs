use crate::check::api::Rule;
use crate::declaration::rule::ValueObjectShape;
use crate::test::declaration::util::FindingMessage;
use crate::test::declaration::util::list_finding_messages;

#[test]
fn given_validated_value_objects_when_checked_then_private_fields_accessors_and_parser_placement_are_enforced()
 {
    crate::test::module::util::assert_di_lines(
        &crate::declaration::rule::ValueObjectShape,
        "mod model { struct Money(i64); impl Money { fn new(cents: i64) -> Self { Self::try_from(cents).expect(\"valid\") } fn cents(&self) -> i64 { self.0 } } impl TryFrom<i64> for Money { type Error = (); fn try_from(cents: i64) -> Result<Self, ()> { Ok(Self(cents)) } } }",
        &[],
    );
    crate::test::module::util::assert_di_lines(
        &crate::declaration::rule::ValueObjectShape,
        "mod model {\n struct Money(pub i64); impl TryFrom<i64> for Money { type Error = (); fn try_from(cents: i64) -> Result<Self, ()> { Ok(Self(cents)) } }\n fn parse_money() -> Money { todo!() } }",
        &[2, 3],
    );
}

#[test]
fn given_accessor_adapting_its_field_by_a_borrow_method_when_checked_then_counts_as_the_accessor() {
    crate::test::module::util::assert_di_lines(
        &crate::declaration::rule::ValueObjectShape,
        "mod model {\nstruct CustomerNote(Option<String>); impl CustomerNote { fn value(&self) -> Option<&str> { self.0.as_deref() } } impl TryFrom<Option<String>> for CustomerNote { type Error = (); fn try_from(value: Option<String>) -> Result<Self, ()> { Ok(Self(value)) } }\nstruct CustomerName(String); impl CustomerName { fn value(&self) -> usize { self.0.len() } } impl TryFrom<String> for CustomerName { type Error = (); fn try_from(value: String) -> Result<Self, ()> { Ok(Self(value)) } }\n}",
        &[3],
    );
}

#[test]
fn given_new_taking_more_than_the_raw_value_when_checked_then_the_value_object_is_accepted() {
    crate::test::module::util::assert_di_lines(
        &crate::declaration::rule::ValueObjectShape,
        "mod model { struct Money(i64); impl Money { fn new(limit: i64, cents: i64) -> Self { Self::try_from(cents.min(limit)).expect(\"valid\") } fn cents(&self) -> i64 { self.0 } } impl TryFrom<i64> for Money { type Error = (); fn try_from(cents: i64) -> Result<Self, ()> { Ok(Self(cents)) } } }",
        &[],
    );
}

#[test]
fn given_persistent_di_policy_pairs_when_checked_then_exact_nodes_and_subjects_match() {
    for half in ["bad", "good"] {
        crate::test::module::util::assert_di_fixture(
            &crate::declaration::rule::ValueObjectShape,
            "ValueObjectShape",
            half,
        );
    }
}
#[test]
fn given_value_object_parser_when_checked_then_it_returns_try_from_as_its_tail() {
    for (signature, body, valid) in [
        (
            "crate::model::Money",
            "crate::model::Money::try_from(raw)",
            false,
        ),
        (
            "Result<crate::model::Money, crate::model::MoneyError>",
            "Ok(crate::model::Money::try_from(raw)?)",
            false,
        ),
        (
            "Result<crate::model::Money, crate::model::MoneyError>",
            "let value = crate::model::Money::try_from(raw); value",
            false,
        ),
        (
            "Result<crate::model::Money, crate::model::MoneyError>",
            "if raw < 0 { return Err(crate::model::MoneyError::Negative); } crate::model::Money::try_from(raw)",
            true,
        ),
    ] {
        crate::test::module::util::assert_di_lines(
            &crate::declaration::rule::ValueObjectShape,
            &format!(
                "mod model {{ pub struct Money(i64); impl Money {{ pub fn cents(&self) -> i64 {{ self.0 }} }} impl TryFrom<i64> for Money {{ type Error = MoneyError; fn try_from(cents: i64) -> Result<Self, MoneyError> {{ Ok(Self(cents)) }} }} pub enum MoneyError {{ Negative }} }}\nmod util {{ fn parse_money(raw: i64) -> {signature} {{ {body} }} }}"
            ),
            if valid { &[] } else { &[2] },
        );
    }
}
#[test]
fn given_an_accessor_that_returns_another_value_when_checked_then_the_value_object_is_rejected() {
    crate::test::module::util::assert_di_lines(
        &crate::declaration::rule::ValueObjectShape,
        "mod model { struct Money(i64); impl Money { fn cents(&self) -> i64 { 0 } } impl TryFrom<i64> for Money { type Error = (); fn try_from(cents: i64) -> Result<Self, ()> { Ok(Self(cents)) } } }",
        &[1],
    );
}

#[test]
fn given_constructor_asserting_inside_a_loop_when_checked_then_the_value_object_is_rejected() {
    crate::test::module::util::assert_di_lines(
        &crate::declaration::rule::ValueObjectShape,
        "mod model {\n#[derive(Debug, Clone, PartialEq, Eq, Hash)] pub struct TaxRates { pub percents: Vec<u8>, pub precision: u8 }\nimpl TaxRates { pub fn new(percents: Vec<u8>, precision: u8) -> Self { for percent in &percents { assert!(*percent <= 100); } Self { percents, precision } } }\n}",
        &[2],
    );
}

#[test]
fn given_parsers_returning_try_from_through_question_mark_when_checked_then_only_the_wrapped_result_is_reported()
 {
    crate::test::module::util::assert_di_lines(
        &crate::declaration::rule::ValueObjectShape,
        "mod model {\npub struct Money(i64); impl Money { pub fn cents(&self) -> i64 { self.0 } } impl TryFrom<i64> for Money { type Error = MoneyError; fn try_from(cents: i64) -> Result<Self, MoneyError> { Ok(Self(cents)) } }\npub struct Quantity(i64); impl Quantity { pub fn count(&self) -> i64 { self.0 } } impl TryFrom<i64> for Quantity { type Error = MoneyError; fn try_from(count: i64) -> Result<Self, MoneyError> { Ok(Self(count)) } }\npub struct Rate(i64); impl Rate { pub fn value(&self) -> i64 { self.0 } } impl TryFrom<i64> for Rate { type Error = MoneyError; fn try_from(value: i64) -> Result<Self, MoneyError> { Ok(Self(value)) } } pub enum MoneyError { Negative }\n}\nmod util {\nfn parse_cents(raw: i64) -> Result<i64, crate::model::MoneyError> { if raw < 0 { return Err(crate::model::MoneyError::Negative); } Ok(raw) }\nfn parse_money(raw: i64) -> Result<crate::model::Money, crate::model::MoneyError> { let cents = parse_cents(raw)?; crate::model::Money::try_from(cents) }\nfn parse_quantity(raw: i64) -> Result<crate::model::Quantity, crate::model::MoneyError> { crate::model::Quantity::try_from(raw) }\nfn parse_rate(raw: i64) -> Result<crate::model::Rate, crate::model::MoneyError> { Ok(crate::model::Rate::try_from(raw)?) }\n}",
        &[10],
    );
}

#[test]
fn given_invariant_written_with_the_assert_family_when_checked_then_the_value_object_is_recognised()
{
    crate::test::module::util::assert_di_lines(
        &crate::declaration::rule::ValueObjectShape,
        "mod model {\npub struct Even(pub i64); impl Even { pub fn new(value: i64) -> Self { assert_eq!(value % 2, 0); Self(value) } }\npub struct Positive(pub i64); impl Positive { pub fn new(value: i64) -> Self { debug_assert!(value > 0); Self(value) } }\npub struct Small(pub i64); impl Small { pub fn new(value: i64) -> Self { std::assert!(value < 10); Self(value) } }\npub struct Distinct(pub i64); impl Distinct { pub fn new(value: i64) -> Self { assert_ne!(value, 0); Self(value) } }\npub struct Plain(pub i64); impl Plain { pub fn new(value: i64) -> Self { if value < 0 { panic!(\"negative\"); } Self(value) } }\n}",
        &[2, 3, 4, 5],
    );
}

#[test]
fn given_parsers_whose_error_is_not_a_workspace_enum_when_checked_then_reports_all_but_the_enum() {
    let value_object = |name: &str| {
        format!(
            "pub struct {name}(i64); impl {name} {{ pub fn value(&self) -> i64 {{ self.0 }} }} impl TryFrom<i64> for {name} {{ type Error = PriceError; fn try_from(value: i64) -> Result<Self, PriceError> {{ Ok(Self(value)) }} }}"
        )
    };
    crate::test::module::util::assert_di_lines(
        &crate::declaration::rule::ValueObjectShape,
        &format!(
            "mod model {{\n{}\n{}\n{}\n{}\n{}\n{}\npub enum PriceError {{ Negative }}\n}}\nmod util {{\nfn parse_money(raw: i64) -> Result<crate::model::Money, String> {{ if raw < 0 {{ return Err(String::new()); }} crate::model::Money::try_from(raw) }}\nfn parse_quantity(raw: i64) -> Result<crate::model::Quantity, &'static str> {{ if raw < 0 {{ return Err(\"negative\"); }} crate::model::Quantity::try_from(raw) }}\nfn parse_rate(raw: i64) -> Result<crate::model::Rate, ()> {{ if raw < 0 {{ return Err(()); }} crate::model::Rate::try_from(raw) }}\nfn parse_level(raw: i64) -> Result<crate::model::Level, u8> {{ if raw < 0 {{ return Err(0); }} crate::model::Level::try_from(raw) }}\nfn parse_weight(raw: i64) -> Result<crate::model::Weight, std::io::Error> {{ if raw < 0 {{ return Err(std::io::Error::other(\"negative\")); }} crate::model::Weight::try_from(raw) }}\nfn parse_price(raw: i64) -> Result<crate::model::Price, crate::model::PriceError> {{ if raw < 0 {{ return Err(crate::model::PriceError::Negative); }} crate::model::Price::try_from(raw) }}\n}}",
            value_object("Money"),
            value_object("Quantity"),
            value_object("Rate"),
            value_object("Level"),
            value_object("Weight"),
            value_object("Price"),
        ),
        &[11, 12, 13, 14, 15],
    );
}

#[test]
fn given_parsers_returning_result_aliases_when_checked_then_reports_only_the_non_enum_error() {
    let value_object = |name: &str| {
        format!(
            "pub struct {name}(i64); impl {name} {{ pub fn value(&self) -> i64 {{ self.0 }} }} impl TryFrom<i64> for {name} {{ type Error = MoneyError; fn try_from(value: i64) -> Result<Self, MoneyError> {{ Ok(Self(value)) }} }}"
        )
    };
    crate::test::module::util::assert_di_lines(
        &crate::declaration::rule::ValueObjectShape,
        &format!(
            "mod model {{\n{}\n{}\n{}\npub enum MoneyError {{ Negative }}\n}}\nmod util {{\npub type Result<T> = std::result::Result<T, crate::model::MoneyError>;\npub type MoneyParse = std::result::Result<crate::model::Price, crate::model::MoneyError>;\npub type TextResult<T> = std::result::Result<T, String>;\nfn parse_money(raw: i64) -> Result<crate::model::Money> {{ if raw < 0 {{ return Err(crate::model::MoneyError::Negative); }} crate::model::Money::try_from(raw) }}\nfn parse_price(raw: i64) -> MoneyParse {{ if raw < 0 {{ return Err(crate::model::MoneyError::Negative); }} crate::model::Price::try_from(raw) }}\nfn parse_text(raw: i64) -> TextResult<crate::model::Text> {{ if raw < 0 {{ return Err(String::new()); }} crate::model::Text::try_from(raw) }}\n}}",
            value_object("Money"),
            value_object("Price"),
            value_object("Text"),
        ),
        &[13],
    );
}

#[test]
fn given_try_from_value_object_without_an_accessor_when_checked_then_only_that_type_is_reported() {
    crate::test::module::util::assert_di_lines(
        &crate::declaration::rule::ValueObjectShape,
        "mod model {\nstruct Money(u64); impl TryFrom<u64> for Money { type Error = (); fn try_from(cents: u64) -> Result<Self, ()> { Ok(Self(cents * 100)) } }\nstruct Price(u64); impl Price { fn cents(&self) -> u64 { self.0 } } impl TryFrom<u64> for Price { type Error = (); fn try_from(cents: u64) -> Result<Self, ()> { Ok(Self(cents * 100)) } }\n}",
        &[2],
    );
}

#[test]
fn given_try_from_value_object_with_named_fields_when_checked_then_each_field_needs_its_accessor() {
    crate::test::module::util::assert_di_lines(
        &crate::declaration::rule::ValueObjectShape,
        "mod model {\nstruct Span { start: u32, end: u32 } impl Span { fn start(&self) -> u32 { self.start } } impl TryFrom<SpanParts> for Span { type Error = (); fn try_from(parts: SpanParts) -> Result<Self, ()> { Ok(Self { start: parts.start, end: parts.end }) } }\nstruct Window { start: u32, end: u32 } impl Window { fn start(&self) -> u32 { self.start } fn end(&self) -> u32 { self.end } } impl TryFrom<SpanParts> for Window { type Error = (); fn try_from(parts: SpanParts) -> Result<Self, ()> { Ok(Self { start: parts.start, end: parts.end }) } }\nstruct SpanParts { pub(crate) start: u32, pub(crate) end: u32 }\n}",
        &[2],
    );
}

#[test]
fn given_asserting_new_beside_try_from_when_checked_then_the_second_copy_of_the_check_is_reported()
{
    crate::test::module::util::assert_di_lines(
        &crate::declaration::rule::ValueObjectShape,
        "mod model {\nstruct Money(i64); impl Money { fn new(cents: i64) -> Self { assert!(cents >= 0); Self(cents) } fn cents(&self) -> i64 { self.0 } } impl TryFrom<i64> for Money { type Error = (); fn try_from(cents: i64) -> Result<Self, ()> { Ok(Self(cents)) } }\nstruct Level { value: u8 } impl Level { fn new(value: u8) -> Self { Self::try_from(value).unwrap_or_else(|error| panic!(\"{error:?}\")) } fn value(&self) -> u8 { self.value } } impl TryFrom<u8> for Level { type Error = (); fn try_from(value: u8) -> Result<Self, ()> { Ok(Self { value }) } }\n}",
        &[2],
    );
}

#[test]
fn given_every_assert_family_macro_in_new_beside_try_from_when_checked_then_each_type_is_reported()
{
    crate::test::module::util::assert_di_lines(
        &crate::declaration::rule::ValueObjectShape,
        "mod model {\nstruct Even(i64); impl Even { fn new(value: i64) -> Self { assert_eq!(value % 2, 0); Self(value) } fn value(&self) -> i64 { self.0 } } impl TryFrom<i64> for Even { type Error = (); fn try_from(value: i64) -> Result<Self, ()> { Ok(Self(value)) } }\nstruct Positive(i64); impl Positive { fn new(value: i64) -> Self { debug_assert!(value > 0); Self(value) } fn value(&self) -> i64 { self.0 } } impl TryFrom<i64> for Positive { type Error = (); fn try_from(value: i64) -> Result<Self, ()> { Ok(Self(value)) } }\nstruct Small(i64); impl Small { fn new(value: i64) -> Self { std::assert!(value < 10); Self(value) } fn value(&self) -> i64 { self.0 } } impl TryFrom<i64> for Small { type Error = (); fn try_from(value: i64) -> Result<Self, ()> { Ok(Self(value)) } }\nstruct Distinct(i64); impl Distinct { fn new(value: i64) -> Self { assert_ne!(value, 0); Self(value) } fn value(&self) -> i64 { self.0 } } impl TryFrom<i64> for Distinct { type Error = (); fn try_from(value: i64) -> Result<Self, ()> { Ok(Self(value)) } }\nstruct Plain(i64); impl Plain { fn new(value: i64) -> Self { Self::try_from(value).unwrap_or_else(|_| panic!(\"negative\")) } fn value(&self) -> i64 { self.0 } } impl TryFrom<i64> for Plain { type Error = (); fn try_from(value: i64) -> Result<Self, ()> { Ok(Self(value)) } }\n}",
        &[2, 3, 4, 5],
    );
}

#[test]
fn given_model_with_try_from_in_its_file_when_checked_then_an_exposed_field_is_reported() {
    crate::test::module::util::assert_di_lines(
        &crate::declaration::rule::ValueObjectShape,
        "mod model {\nstruct Money(pub i64); impl TryFrom<i64> for Money { type Error = (); fn try_from(cents: i64) -> Result<Self, ()> { Ok(Self(cents)) } }\npub struct Level { pub(crate) value: u8 } impl TryFrom<u8> for Level { type Error = (); fn try_from(value: u8) -> Result<Self, ()> { Ok(Self { value }) } }\nstruct Safe(i64); impl Safe { fn cents(&self) -> i64 { self.0 } } impl TryFrom<i64> for Safe { type Error = (); fn try_from(cents: i64) -> Result<Self, ()> { Ok(Self(cents)) } }\nstruct Plain(pub i64);\nstruct Standard(pub i64); impl std::convert::TryFrom<i64> for Standard { type Error = (); fn try_from(cents: i64) -> Result<Self, ()> { Ok(Self(cents)) } }\nstruct MoneyParts { pub(crate) cents: i64 }\n}",
        &[2, 3, 6],
    );
}

#[test]
fn given_try_from_validated_value_object_when_its_parser_is_checked_then_it_lives_in_util() {
    crate::test::module::util::assert_di_lines(
        &crate::declaration::rule::ValueObjectShape,
        "mod model {\npub struct Money(i64); impl Money { pub fn cents(&self) -> i64 { self.0 } } impl TryFrom<i64> for Money { type Error = MoneyError; fn try_from(cents: i64) -> Result<Self, MoneyError> { Ok(Self(cents)) } }\npub enum MoneyError { Negative }\nfn parse_money(raw: i64) -> Result<Money, MoneyError> { Money::try_from(raw) }\n}\nmod util {\nfn parse_money(raw: i64) -> Result<crate::model::Money, crate::model::MoneyError> { if raw < 0 { return Err(crate::model::MoneyError::Negative); } crate::model::Money::try_from(raw) }\n}",
        &[4],
    );
}

#[test]
fn given_try_from_policy_fixtures_when_checked_then_exact_nodes_and_subjects_match() {
    for half in [
        "try-from-bad",
        "try-from-good",
        "try-from-accessor-bad",
        "try-from-accessor-good",
        "assert-new-bad",
    ] {
        crate::test::module::util::assert_di_fixture(
            &crate::declaration::rule::ValueObjectShape,
            "ValueObjectShape",
            half,
        );
    }
}

#[test]
fn given_util_parser_without_a_try_from_tail_when_checked_then_the_message_prescribes_the_tail() {
    let context = crate::test::module::util::read_di_context(
        "mod model {\npub struct Money(i64); impl Money { pub fn cents(&self) -> i64 { self.0 } } impl TryFrom<i64> for Money { type Error = MoneyError; fn try_from(cents: i64) -> Result<Self, MoneyError> { Ok(Self(cents)) } } pub enum MoneyError { Negative }\n}\nmod util {\nfn parse_money(raw: i64) -> Result<crate::model::Money, crate::model::MoneyError> { Ok(crate::model::Money::try_from(raw)?) }\n}",
    );
    assert_eq!(
        vec![FindingMessage {
            line: 5,
            message: "a value-object parser lives in util, returns a Result with a workspace enum error and ends with Type::try_from(…) as its tail (domain-shape.rs.md, Parsers)".to_owned(),
        }],
        list_finding_messages(&ValueObjectShape.check(&context))
    );
}

#[test]
fn given_asserting_new_when_checked_then_the_message_prescribes_try_from() {
    let context = crate::test::module::util::read_di_context(
        "mod model {\nstruct Money(i64); impl Money { fn new(cents: i64) -> Self { assert!(cents >= 0); Self(cents) } fn cents(&self) -> i64 { self.0 } }\n}",
    );
    assert_eq!(
        vec![FindingMessage {
            line: 2,
            message: "a type with an invariant keeps its one check in impl TryFrom<Raw> for the type; new is try_from plus a panic, never a second copy of the check (domain-shape.rs.md, Invariants)".to_owned(),
        }],
        list_finding_messages(&ValueObjectShape.check(&context))
    );
}
