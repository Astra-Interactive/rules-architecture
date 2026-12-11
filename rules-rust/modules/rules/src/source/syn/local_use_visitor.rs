use crate::source::model::NodeSpan;
use crate::source::util::find_node_span;
use syn::ext::IdentExt;
use syn::spanned::Spanned;
use syn::visit::{self, Visit};

pub(crate) struct UsePath {
    pub(crate) path: Vec<String>,
    pub(crate) is_glob: bool,
    pub(crate) name: Option<String>,
}

pub(crate) struct LocalAlias {
    pub(crate) name: String,
    pub(crate) typed: syn::Type,
}

pub(crate) struct LocalUseVisitor {
    target: NodeSpan,
    pub(crate) uses: Vec<UsePath>,
    pub(crate) aliases: Vec<LocalAlias>,
}

impl LocalUseVisitor {
    pub(crate) fn new(target: NodeSpan) -> Self {
        Self {
            target,
            uses: Vec::new(),
            aliases: Vec::new(),
        }
    }

    fn collect(&mut self, tree: &syn::UseTree, prefix: Vec<String>) {
        match tree {
            syn::UseTree::Path(segment) => {
                let mut next = prefix;
                next.push(segment.ident.unraw().to_string());
                self.collect(&segment.tree, next);
            }
            syn::UseTree::Name(name) => self.push_name(&name.ident, &name.ident, prefix),
            syn::UseTree::Rename(rename) => self.push_name(&rename.ident, &rename.rename, prefix),
            syn::UseTree::Glob(_) => self.uses.push(UsePath {
                path: prefix,
                is_glob: true,
                name: None,
            }),
            syn::UseTree::Group(group) => {
                for child in &group.items {
                    self.collect(child, prefix.clone());
                }
            }
        }
    }

    fn push_name(&mut self, ident: &syn::Ident, binding: &syn::Ident, mut path: Vec<String>) {
        if ident != "self" {
            path.push(ident.unraw().to_string());
        }
        let name = if binding == "self" {
            path.last().cloned()
        } else {
            Some(binding.unraw().to_string())
        };
        self.uses.push(UsePath {
            path,
            is_glob: false,
            name,
        });
    }
}

impl<'ast> Visit<'ast> for LocalUseVisitor {
    fn visit_block(&mut self, block: &'ast syn::Block) {
        if find_node_span(block.span()).contains(&self.target) {
            for statement in &block.stmts {
                match statement {
                    syn::Stmt::Item(syn::Item::Use(declaration)) => {
                        self.collect(&declaration.tree, Vec::new());
                    }
                    syn::Stmt::Item(syn::Item::Type(alias)) => self.aliases.push(LocalAlias {
                        name: alias.ident.unraw().to_string(),
                        typed: (*alias.ty).clone(),
                    }),
                    _ => {}
                }
            }
        }
        visit::visit_block(self, block);
    }
}
