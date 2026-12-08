use proc_macro2::Delimiter;
use proc_macro2::Group;
use proc_macro2::Literal;
use proc_macro2::TokenStream;
use proc_macro2::TokenTree;
use quote::ToTokens;
use std::collections::HashMap;

fn is_string_literal(text: &str) -> bool {
    text.starts_with('"') || text.starts_with("r\"") || text.starts_with("r#")
}

fn count_word(word: &str, counts: &mut HashMap<String, usize>) {
    let starts_like_identifier = word
        .chars()
        .next()
        .is_some_and(|first| first.is_alphabetic() || first == '_');
    if starts_like_identifier {
        let count = counts.entry(word.to_owned()).or_default();
        *count += 1;
    }
}

fn collect_literal_words(literal: &Literal, counts: &mut HashMap<String, usize>) {
    let text = literal.to_string();
    if !is_string_literal(&text) {
        return;
    }
    text.split(|character: char| !(character.is_alphanumeric() || character == '_'))
        .for_each(|word| count_word(word, counts));
}

fn is_doc_attribute_body(group: &Group) -> bool {
    group.delimiter() == Delimiter::Bracket
        && matches!(group.stream().into_iter().next(), Some(TokenTree::Ident(ident)) if ident == "doc")
}

fn collect_idents(tokens: TokenStream, counts: &mut HashMap<String, usize>) {
    let mut follows_hash = false;
    for tree in tokens {
        let is_hash = matches!(&tree, TokenTree::Punct(punct) if punct.as_char() == '#');
        match tree {
            TokenTree::Ident(ident) => count_word(&ident.to_string(), counts),
            TokenTree::Group(group) if follows_hash && is_doc_attribute_body(&group) => {}
            TokenTree::Group(group) => collect_idents(group.stream(), counts),
            TokenTree::Literal(literal) => collect_literal_words(&literal, counts),
            TokenTree::Punct(_) => {}
        }
        follows_hash = is_hash;
    }
}

pub(crate) fn count_ident_mentions(node: &impl ToTokens) -> HashMap<String, usize> {
    let mut counts = HashMap::new();
    collect_idents(node.to_token_stream(), &mut counts);
    counts
}
