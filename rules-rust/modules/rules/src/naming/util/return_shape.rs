use crate::naming::model::ExpectedReturn;
use crate::source::model::{CrateIndex, Resolution};
use syn::punctuated::Punctuated;

pub(crate) fn find_expected_return(name: &str) -> Option<ExpectedReturn> {
    if name.starts_with("create_") || name.starts_with("parse_") {
        return Some(ExpectedReturn::Result);
    }
    if name.starts_with("find_") {
        return Some(ExpectedReturn::Option);
    }
    ["is_", "has_", "can_", "should_"]
        .iter()
        .any(|prefix| name.starts_with(prefix))
        .then_some(ExpectedReturn::Bool)
}

pub(crate) fn describe_expected_return(expected: ExpectedReturn) -> &'static str {
    match expected {
        ExpectedReturn::Result => {
            "Return Result from a create_ or parse_ function (function-naming.rs.md)"
        }
        ExpectedReturn::Option => {
            "Return Option, or Result of Option, from a find_ function (function-naming.rs.md)"
        }
        ExpectedReturn::Bool => {
            "Return bool from an is_, has_, can_ or should_ function (function-naming.rs.md)"
        }
    }
}

pub(crate) fn has_expected_return(
    index: &CrateIndex,
    module: usize,
    output: &syn::ReturnType,
    expected: ExpectedReturn,
) -> bool {
    let syn::ReturnType::Type(_, returned) = output else {
        return false;
    };
    let returned = peel_future(returned);
    match expected {
        ExpectedReturn::Result => names_type(index, module, returned, "Result", 0),
        ExpectedReturn::Option => {
            names_type(index, module, returned, "Option", 0)
                || (names_type(index, module, returned, "Result", 0)
                    && find_first_type_argument(returned)
                        .is_some_and(|value| names_type(index, module, value, "Option", 0)))
        }
        ExpectedReturn::Bool => {
            matches!(returned, syn::Type::Path(path) if path.path.is_ident("bool"))
        }
    }
}

fn names_type(
    index: &CrateIndex,
    module: usize,
    typed: &syn::Type,
    name: &str,
    depth: usize,
) -> bool {
    if depth > 8 {
        return false;
    }
    let syn::Type::Path(path) = typed else {
        return false;
    };
    let Some(last) = path.path.segments.last() else {
        return false;
    };
    match index.resolve_path(module, &path.path) {
        Resolution::Local => path.path.segments.len() == 1 && last.ident == name,
        Resolution::External(external) => external.rsplit("::").next() == Some(name),
        Resolution::ExternalGlob | Resolution::Unresolved => last.ident == name,
        Resolution::Internal(targets) => targets
            .iter()
            .filter_map(|target| target.item.map(|identity| &index.items[identity]))
            .any(|item| {
                matches!(&item.syntax, syn::Item::Type(alias)
                    if names_type(index, item.module, &alias.ty, name, depth + 1))
            }),
    }
}

fn find_first_type_argument(typed: &syn::Type) -> Option<&syn::Type> {
    let syn::Type::Path(path) = typed else {
        return None;
    };
    let syn::PathArguments::AngleBracketed(arguments) = &path.path.segments.last()?.arguments
    else {
        return None;
    };
    arguments.args.iter().find_map(|argument| match argument {
        syn::GenericArgument::Type(value) => Some(value),
        _ => None,
    })
}

fn peel_future(typed: &syn::Type) -> &syn::Type {
    find_future_output(typed).unwrap_or(typed)
}

fn find_future_output(typed: &syn::Type) -> Option<&syn::Type> {
    match typed {
        syn::Type::Paren(inner) => find_future_output(&inner.elem),
        syn::Type::Group(inner) => find_future_output(&inner.elem),
        syn::Type::ImplTrait(bounds) => find_output_binding(&bounds.bounds),
        syn::Type::TraitObject(bounds) => find_output_binding(&bounds.bounds),
        syn::Type::Path(path) => {
            let segment = path.path.segments.last()?;
            match segment.ident.to_string().as_str() {
                "Pin" | "Box" => find_first_type_argument(typed).and_then(find_future_output),
                "BoxFuture" | "LocalBoxFuture" => find_first_type_argument(typed),
                _ => None,
            }
        }
        _ => None,
    }
}

fn find_output_binding(
    bounds: &Punctuated<syn::TypeParamBound, syn::Token![+]>,
) -> Option<&syn::Type> {
    bounds.iter().find_map(|bound| {
        let syn::TypeParamBound::Trait(bound) = bound else {
            return None;
        };
        let segment = bound.path.segments.last()?;
        if segment.ident != "Future" {
            return None;
        }
        let syn::PathArguments::AngleBracketed(arguments) = &segment.arguments else {
            return None;
        };
        arguments.args.iter().find_map(|argument| match argument {
            syn::GenericArgument::AssocType(binding) if binding.ident == "Output" => {
                Some(&binding.ty)
            }
            _ => None,
        })
    })
}
