use proc_macro2::token_stream::IntoIter;
use proc_macro2::{Delimiter, Group, Punct, Spacing, TokenStream, TokenTree};
use quote::ToTokens;
use std::iter::Peekable;

const SPACED_KEYWORDS: [&str; 6] = ["dyn", "mut", "const", "impl", "unsafe", "extern"];

#[derive(Clone, Copy, PartialEq, Eq)]
enum Previous {
    Start,
    Keyword,
    Word,
    Closer,
    Spaced,
    Other,
}

pub(crate) fn format_type_label(typed: &impl ToTokens) -> String {
    render(typed.to_token_stream())
}

fn render(stream: TokenStream) -> String {
    let mut text = String::new();
    let mut previous = Previous::Start;
    let mut tokens = stream.into_iter().peekable();
    while let Some(token) = tokens.next() {
        previous = match token {
            TokenTree::Ident(identifier) => push_word(&mut text, &identifier.to_string(), previous),
            TokenTree::Group(group) => push_group(&mut text, &group, previous),
            TokenTree::Punct(first) => push_punct(&mut text, &first, &mut tokens, previous),
            TokenTree::Literal(literal) => push_word(&mut text, &literal.to_string(), previous),
        };
    }
    text
}

fn push_word(text: &mut String, word: &str, previous: Previous) -> Previous {
    if matches!(
        previous,
        Previous::Word | Previous::Keyword | Previous::Closer
    ) {
        text.push(' ');
    }
    text.push_str(word);
    if SPACED_KEYWORDS.contains(&word) {
        Previous::Keyword
    } else {
        Previous::Word
    }
}

fn push_group(text: &mut String, group: &Group, previous: Previous) -> Previous {
    let (open, close) = match group.delimiter() {
        Delimiter::Parenthesis => ("(", ")"),
        Delimiter::Bracket => ("[", "]"),
        Delimiter::Brace => ("{", "}"),
        Delimiter::None => ("", ""),
    };
    if previous == Previous::Keyword && !open.is_empty() {
        text.push(' ');
    }
    text.push_str(open);
    text.push_str(render(group.stream()).trim_end());
    text.push_str(close);
    Previous::Other
}

fn push_punct(
    text: &mut String,
    first: &Punct,
    tokens: &mut Peekable<IntoIter>,
    previous: Previous,
) -> Previous {
    let mut operator = first.as_char().to_string();
    let mut spacing = first.spacing();
    while spacing == Spacing::Joint
        && let Some(TokenTree::Punct(next)) = tokens.peek()
    {
        operator.push(next.as_char());
        spacing = next.spacing();
        tokens.next();
    }
    if operator == "'"
        && let Some(TokenTree::Ident(name)) =
            tokens.next_if(|token| matches!(token, TokenTree::Ident(_)))
    {
        return push_word(text, &format!("'{name}"), previous);
    }
    push_operator(text, &operator)
}

fn push_operator(text: &mut String, operator: &str) -> Previous {
    match operator {
        "," | ";" => {
            text.push_str(operator);
            text.push(' ');
            Previous::Spaced
        }
        "->" | "+" | "=" => {
            text.push_str(&format!(" {operator} "));
            Previous::Spaced
        }
        closers if closers.chars().all(|symbol| symbol == '>') => {
            text.push_str(closers);
            Previous::Closer
        }
        _ => {
            text.push_str(operator);
            Previous::Other
        }
    }
}
