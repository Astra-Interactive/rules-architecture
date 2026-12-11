use crate::source::model::CfgPredicate;

pub(crate) fn is_test_gated(attributes: &[syn::Attribute]) -> bool {
    attributes.iter().any(|attribute| {
        attribute
            .path()
            .segments
            .last()
            .is_some_and(|segment| segment.ident == "test")
    }) || CfgPredicate::from_attributes(attributes).requires_test()
}
