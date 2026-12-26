use crate::check::model::RuleContext;
use crate::check::model::RuleFinding;
use crate::check::util::build_node_finding;
use crate::check::util::format_module_path;
use crate::source::model::SourceFile;
use crate::source::util::find_node_span;
use syn::ext::IdentExt;
use syn::spanned::Spanned;
use syn::visit::Visit;

pub(crate) struct NameVisitor<'source> {
    context: &'source RuleContext,
    file: &'source SourceFile,
    rule: &'static str,
    technology_words: &'source [String],
    module_path: Vec<String>,
    scope: Option<ModuleScope>,
    findings: Vec<RuleFinding>,
}

impl<'source> NameVisitor<'source> {
    fn find_scope(context: &RuleContext, file: &SourceFile) -> Option<ModuleScope> {
        let (ordinal, index) = context.indexes.iter().enumerate().find(|(_, index)| {
            index.crate_name == file.module.crate_name && index.target == file.module.target
        })?;
        let module = index
            .modules
            .iter()
            .find(|module| module.module == file.module)?;
        Some(ModuleScope {
            ordinal,
            module: module.id,
        })
    }

    fn new(
        context: &'source RuleContext,
        file: &'source SourceFile,
        rule: &'static str,
        technology_words: &'source [String],
    ) -> Self {
        Self {
            context,
            file,
            rule,
            technology_words,
            module_path: file.module.path.clone(),
            scope: Self::find_scope(context, file),
            findings: Vec::new(),
        }
    }

    fn find_child_scope(&self, parent: ModuleScope, item: &syn::ItemMod) -> ModuleScope {
        let span = find_node_span(item.span());
        self.context.indexes[parent.ordinal]
            .modules
            .iter()
            .find(|module| module.parent == Some(parent.module) && module.span == span)
            .map_or(parent, |module| ModuleScope {
                ordinal: parent.ordinal,
                module: module.id,
            })
    }

    fn is_tokio_item(&self, path: &syn::Path, name: &str) -> bool {
        let is_written_out = path.segments.len() == 2
            && path.segments[0].ident == "tokio"
            && path.segments[1].ident == name;
        is_written_out
            || self.scope.is_some_and(|scope| {
                self.context
                    .resolve_external_call_paths(scope.ordinal, scope.module, path)
                    .iter()
                    .any(|resolved| resolved.format_path() == format!("tokio::{name}"))
            })
    }

    fn report_name(&mut self, ident: &syn::Ident, message: &str) {
        let module = format_module_path(&self.file.module.crate_name, &self.module_path);
        self.findings.push(build_node_finding(
            self.rule,
            &self.file.path,
            find_node_span(ident.span()),
            format!("{module}::{}", ident.unraw()),
            message.to_owned(),
        ));
    }

    pub(crate) fn has_interface_prefix(name: &str) -> bool {
        let letters: Vec<char> = name.chars().take(3).collect();
        matches!(letters.as_slice(), ['I', upper, lower] if upper.is_uppercase() && lower.is_lowercase())
    }

    fn has_service_word(name: &str) -> bool {
        name.match_indices("Service").any(|(position, word)| {
            let rest = &name[position + word.len()..];
            rest == "s" || rest.chars().next().is_none_or(|next| !next.is_lowercase())
        })
    }

    fn has_impl_prefix(name: &str) -> bool {
        name.strip_prefix("Impl")
            .and_then(|rest| rest.chars().next())
            .is_some_and(char::is_uppercase)
    }

    fn check_type(&mut self, ident: &syn::Ident, is_trait: bool) {
        let name = ident.unraw().to_string();
        let has_bad_suffix =
            name.ends_with("Impl") || name.ends_with("Interface") || Self::has_impl_prefix(&name);
        let has_interface_prefix = is_trait && Self::has_interface_prefix(&name);
        if self.rule == "ImplementationName" && (has_bad_suffix || has_interface_prefix) {
            self.report_name(ident, Self::IMPLEMENTATION_NAME_MESSAGE);
        }
        if self.rule != "KindNameInPackage" {
            return;
        }
        let segments: Vec<&str> = self
            .file
            .module
            .crate_name
            .split('-')
            .chain(self.module_path.iter().map(String::as_str))
            .collect();
        let is_domain_model = segments
            .iter()
            .position(|segment| *segment == "model")
            .is_some_and(|position| {
                !segments[..position]
                    .iter()
                    .any(|segment| self.technology_words.iter().any(|word| word == segment))
            });
        let is_roleless = ["Helper", "Util", "Utils", "Manager", "Controller"]
            .iter()
            .any(|suffix| name.ends_with(suffix));
        let repeats_model_kind =
            is_domain_model && (name.ends_with("Model") || name.ends_with("Entity"));
        let misplaced_service = !self.module_path.iter().any(|segment| segment == "service")
            && Self::has_service_word(&name);
        let vague_contract = is_trait
            && segments.contains(&"api")
            && ["Api", "Dao", "Krate", "Storage"]
                .iter()
                .any(|suffix| name.ends_with(suffix));
        if is_roleless || repeats_model_kind || misplaced_service || vague_contract {
            self.report_name(ident, "Name a type by its role without a utility suffix or a repeated domain model kind (domain-shape.md, Forbidden names; Repository contract names)");
        }
    }

    fn is_test_name(name: &str) -> bool {
        let is_snake_case = name.bytes().all(|character| {
            character.is_ascii_lowercase() || character.is_ascii_digit() || character == b'_'
        });
        if !is_snake_case {
            return false;
        }
        let Some(state) = name.strip_prefix("given_") else {
            return false;
        };
        state.match_indices("_when_").any(|(position, _)| {
            if position == 0 {
                return false;
            }
            let action_text = &state[position + 6..];
            action_text.match_indices("_then_").any(|(action, _)| {
                let has_action = action > 0;
                let has_outcome = action + 6 < action_text.len();
                has_action && has_outcome
            })
        })
    }

    fn reads_own_field(expression: &syn::Expr, name: &syn::Ident) -> bool {
        match expression {
            syn::Expr::Reference(reference) => Self::reads_own_field(&reference.expr, name),
            syn::Expr::MethodCall(call) if call.method == "clone" && call.args.is_empty() => {
                Self::reads_own_field(&call.receiver, name)
            }
            syn::Expr::Field(field) => {
                let is_self =
                    matches!(&*field.base, syn::Expr::Path(path) if path.path.is_ident("self"));
                is_self && matches!(&field.member, syn::Member::Named(member) if member == name)
            }
            _ => false,
        }
    }

    pub(crate) fn is_field_accessor(item: &syn::ImplItemFn) -> bool {
        item.sig.receiver().is_some()
            && matches!(item.block.stmts.as_slice(),
                [syn::Stmt::Expr(expression, None)] if Self::reads_own_field(expression, &item.sig.ident))
    }

    fn check_function(&mut self, signature: &syn::Signature, attributes: &[syn::Attribute]) {
        if self.rule != "TestFunctionName" {
            return;
        }
        let name = signature.ident.unraw().to_string();
        let is_test = attributes.iter().any(|attribute| {
            let path = attribute.path();
            path.is_ident("test") || self.is_tokio_item(path, "test")
        });
        if is_test && !Self::is_test_name(&name) {
            self.report_name(
                &signature.ident,
                "Use given_<state>_when_<action>_then_<outcome> for a test (testing-rust skill)",
            );
        }
    }

    fn collect_findings(mut self) -> Vec<RuleFinding> {
        self.visit_file(&self.file.syntax);
        self.findings
    }

    pub(crate) fn check_context(
        context: &'source RuleContext,
        rule: &'static str,
    ) -> Vec<RuleFinding> {
        context
            .crates
            .iter()
            .flat_map(|sources| &sources.files)
            .flat_map(|file| {
                let words = context
                    .project_config
                    .crates
                    .iter()
                    .find(|config| config.name == file.module.crate_name)
                    .map(|config| config.technology_words.as_slice())
                    .unwrap_or(&[]);
                Self::new(context, file, rule, words).collect_findings()
            })
            .collect()
    }

    pub(crate) const IMPLEMENTATION_NAME_MESSAGE: &'static str = "Name a type by its contract or implementation variant, without Impl, Interface or an I-prefix (package-layout.md, Contracts and implementations)";
}

impl<'ast> Visit<'ast> for NameVisitor<'_> {
    fn visit_item_mod(&mut self, item: &'ast syn::ItemMod) {
        let parent_scope = self.scope;
        self.scope = parent_scope.map(|scope| self.find_child_scope(scope, item));
        self.module_path.push(item.ident.unraw().to_string());
        syn::visit::visit_item_mod(self, item);
        self.module_path.pop();
        self.scope = parent_scope;
    }

    fn visit_item_type(&mut self, item: &'ast syn::ItemType) {
        self.check_type(&item.ident, false);
        syn::visit::visit_item_type(self, item);
    }

    fn visit_item_fn(&mut self, item: &'ast syn::ItemFn) {
        self.check_function(&item.sig, &item.attrs);
        syn::visit::visit_item_fn(self, item);
    }

    fn visit_impl_item_fn(&mut self, item: &'ast syn::ImplItemFn) {
        self.check_function(&item.sig, &item.attrs);
        syn::visit::visit_impl_item_fn(self, item);
    }

    fn visit_trait_item_fn(&mut self, item: &'ast syn::TraitItemFn) {
        self.check_function(&item.sig, &item.attrs);
        syn::visit::visit_trait_item_fn(self, item);
    }

    fn visit_item_struct(&mut self, item: &'ast syn::ItemStruct) {
        self.check_type(&item.ident, false);
        syn::visit::visit_item_struct(self, item);
    }

    fn visit_item_enum(&mut self, item: &'ast syn::ItemEnum) {
        self.check_type(&item.ident, false);
        syn::visit::visit_item_enum(self, item);
    }

    fn visit_item_union(&mut self, item: &'ast syn::ItemUnion) {
        self.check_type(&item.ident, false);
        syn::visit::visit_item_union(self, item);
    }

    fn visit_item_trait(&mut self, item: &'ast syn::ItemTrait) {
        self.check_type(&item.ident, true);
        syn::visit::visit_item_trait(self, item);
    }
}

#[derive(Clone, Copy)]
struct ModuleScope {
    ordinal: usize,
    module: usize,
}
