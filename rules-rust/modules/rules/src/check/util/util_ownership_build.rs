use crate::check::model::RuleContext;
use crate::module::util::{
    find_kind_name, find_type_path, format_shape_subject, is_src_util_source,
};
use crate::source::model::{
    CallHead, CfgPredicate, CrateIndex, ImportBinding, IndexedImpl, MethodCallUse, NodeSpan,
    Resolution, WorkspaceNameIndex, WorkspaceUse, WorkspaceUseKind,
};
use crate::source::syn::{BoundPathVisitor, LocalUseVisitor, UsePath};
use crate::source::util::{find_node_span, format_type_label, is_test_gated};
use std::cell::RefCell;
use std::collections::{BTreeMap, BTreeSet};
use syn::ext::IdentExt;
use syn::spanned::Spanned;
use syn::visit::Visit;
use syn::{ImplItem, Item, TraitItem};

#[derive(Clone, PartialEq, Eq, PartialOrd, Ord)]
enum Member {
    Function {
        ordinal: usize,
        item: usize,
    },
    Method {
        ordinal: usize,
        implementation: usize,
        name: String,
    },
    Default {
        ordinal: usize,
        item: usize,
        name: String,
    },
}

enum Scope {
    Anywhere,
    Type {
        items: Vec<usize>,
        is_shape: bool,
        anchors: Vec<usize>,
    },
    Trait {
        item: Option<usize>,
        scoped: RefCell<BTreeMap<(usize, usize), bool>>,
    },
}

fn new_trait_scope(item: Option<usize>) -> Scope {
    Scope::Trait {
        item,
        scoped: RefCell::new(BTreeMap::new()),
    }
}

struct Description {
    ordinal: usize,
    subject: String,
    owner: String,
    file: String,
    line: u32,
    cfg: CfgPredicate,
    is_listed: bool,
    is_public: bool,
    is_test: bool,
    own_definitions: usize,
    scope: Scope,
}

struct Occurrence {
    source_index: usize,
    source_module: usize,
    file: String,
    span: NodeSpan,
    uncertain: bool,
    is_user: bool,
}

struct Gate {
    cfg: CfgPredicate,
    is_test: bool,
}

#[derive(PartialEq, Eq, PartialOrd, Ord)]
struct Terminal {
    file: String,
    owner: Option<String>,
}

struct Evidence {
    terminals: BTreeSet<Terminal>,
    uncertain: bool,
    is_external: bool,
}

fn is_unconditional(cfg: &CfgPredicate) -> bool {
    CfgPredicate::All(Vec::new()).implies(cfg)
}

fn is_in_test_module(index: &CrateIndex, module: usize) -> bool {
    let mut current = Some(module);
    while let Some(identity) = current {
        if index.modules[identity].cfg.requires_test() {
            return true;
        }
        current = index.modules[identity].parent;
    }
    false
}

fn is_non_private(visibility: &syn::Visibility) -> bool {
    match visibility {
        syn::Visibility::Inherited => false,
        syn::Visibility::Restricted(restriction) => !restriction.path.is_ident("self"),
        syn::Visibility::Public(_) => true,
    }
}

fn is_public(visibility: &syn::Visibility) -> bool {
    matches!(visibility, syn::Visibility::Public(_))
}

fn fn_name(identifier: &syn::Ident) -> String {
    identifier.unraw().to_string()
}

fn find_type_label(typed: &syn::Type) -> String {
    find_type_path(typed)
        .and_then(|path| path.segments.last())
        .map_or_else(
            || format_type_label(typed),
            |segment| segment.ident.to_string(),
        )
}

fn is_member_impl(implementation: &syn::ItemImpl) -> bool {
    implementation.trait_.as_ref().is_none_or(|(path, _)| {
        path.segments
            .last()
            .is_some_and(|segment| segment.ident.to_string().ends_with("Ext"))
    })
}

fn is_extension_trait(item: &crate::source::model::IndexedItem) -> bool {
    matches!(item.syntax, Item::Trait(_)) && item.name.ends_with("Ext")
}

fn find_contract_item(index: &CrateIndex, implementation: &IndexedImpl) -> Option<usize> {
    let (path, _) = implementation.syntax.trait_.as_ref()?;
    match index.resolve_path(implementation.module, path) {
        Resolution::Internal(paths) => paths
            .into_iter()
            .filter_map(|resolved| resolved.item)
            .find(|identity| matches!(index.items[*identity].syntax, Item::Trait(_))),
        _ => None,
    }
}

fn list_function_members(context: &RuleContext, ordinal: usize, index: &CrateIndex) -> Vec<Member> {
    index
        .items
        .iter()
        .enumerate()
        .filter(|(_, item)| {
            matches!(item.syntax, Item::Fn(_))
                && is_src_util_source(context, ordinal, item.module, &item.file)
        })
        .map(|(item, _)| Member::Function { ordinal, item })
        .collect()
}

fn list_method_members(context: &RuleContext, ordinal: usize, index: &CrateIndex) -> Vec<Member> {
    index
        .implementations
        .iter()
        .enumerate()
        .filter(|(_, implementation)| {
            is_member_impl(&implementation.syntax)
                && is_src_util_source(
                    context,
                    ordinal,
                    implementation.module,
                    &implementation.file,
                )
        })
        .flat_map(|(identity, implementation)| {
            list_method_names(&implementation.syntax)
                .into_iter()
                .map(move |name| Member::Method {
                    ordinal,
                    implementation: identity,
                    name,
                })
        })
        .collect()
}

fn list_default_members(context: &RuleContext, ordinal: usize, index: &CrateIndex) -> Vec<Member> {
    index
        .items
        .iter()
        .enumerate()
        .filter(|(_, item)| {
            is_extension_trait(item)
                && is_src_util_source(context, ordinal, item.module, &item.file)
        })
        .flat_map(|(identity, item)| {
            list_default_names(&item.syntax)
                .into_iter()
                .map(move |name| Member::Default {
                    ordinal,
                    item: identity,
                    name,
                })
        })
        .collect()
}

fn list_members(context: &RuleContext) -> Vec<Member> {
    let mut members = Vec::new();
    for (ordinal, index) in context.indexes.iter().enumerate() {
        members.extend(list_function_members(context, ordinal, index));
        members.extend(list_method_members(context, ordinal, index));
        members.extend(list_default_members(context, ordinal, index));
    }
    members.retain(|member| !describe(context, member).is_test);
    members
}

fn list_default_names(item: &Item) -> Vec<String> {
    let Item::Trait(contract) = item else {
        return Vec::new();
    };
    contract
        .items
        .iter()
        .filter_map(|member| match member {
            TraitItem::Fn(method) if method.default.is_some() => Some(fn_name(&method.sig.ident)),
            _ => None,
        })
        .collect()
}

fn list_declared_functions(item: &Item) -> Vec<String> {
    match item {
        Item::Fn(function) => vec![fn_name(&function.sig.ident)],
        Item::Trait(contract) => contract
            .items
            .iter()
            .filter_map(|member| match member {
                TraitItem::Fn(method) => Some(fn_name(&method.sig.ident)),
                _ => None,
            })
            .collect(),
        _ => Vec::new(),
    }
}

fn list_method_names(implementation: &syn::ItemImpl) -> Vec<String> {
    implementation
        .items
        .iter()
        .filter_map(|member| match member {
            ImplItem::Fn(method) => Some(fn_name(&method.sig.ident)),
            _ => None,
        })
        .collect()
}

fn count_definitions(context: &RuleContext) -> BTreeMap<String, usize> {
    let mut definitions = BTreeMap::new();
    let names = context.indexes.iter().flat_map(|index| {
        let declared = index
            .items
            .iter()
            .flat_map(|item| list_declared_functions(&item.syntax));
        let methods = index
            .implementations
            .iter()
            .flat_map(|implementation| list_method_names(&implementation.syntax));
        declared.chain(methods)
    });
    for name in names {
        *definitions.entry(name).or_insert(0) += 1;
    }
    definitions
}

fn count_trait_declarations(index: &CrateIndex, implementation: &IndexedImpl, name: &str) -> usize {
    let Some(contract) = find_contract_item(index, implementation) else {
        return 0;
    };
    let Item::Trait(declaration) = &index.items[contract].syntax else {
        return 0;
    };
    declaration
        .items
        .iter()
        .filter(
            |member| matches!(member, TraitItem::Fn(method) if fn_name(&method.sig.ident) == name),
        )
        .count()
}

fn count_overrides(index: &CrateIndex, contract: usize, name: &str) -> usize {
    index
        .implementations
        .iter()
        .filter(|implementation| find_contract_item(index, implementation) == Some(contract))
        .flat_map(|implementation| list_method_names(&implementation.syntax))
        .filter(|method| method == name)
        .count()
}

fn describe_function(context: &RuleContext, ordinal: usize, item: usize) -> Description {
    let index = &context.indexes[ordinal];
    let declaration = &index.items[item];
    let (visibility, attributes) = match &declaration.syntax {
        Item::Fn(function) => (Some(&function.vis), function.attrs.as_slice()),
        _ => (None, &[][..]),
    };
    Description {
        ordinal,
        subject: format_shape_subject(index, declaration.module, &declaration.name),
        owner: String::new(),
        file: declaration.file.clone(),
        line: declaration.span.start.line,
        cfg: declaration.cfg.clone(),
        is_listed: visibility.is_some_and(is_non_private),
        is_public: visibility.is_some_and(is_public),
        is_test: is_test_gated(attributes)
            || declaration.cfg.requires_test()
            || is_in_test_module(index, declaration.module),
        own_definitions: 0,
        scope: Scope::Anywhere,
    }
}

fn list_shape_anchors(
    context: &RuleContext,
    ordinal: usize,
    implementation: &IndexedImpl,
) -> Vec<usize> {
    let mut visitor = BoundPathVisitor::default();
    visitor.visit_type(&implementation.syntax.self_ty);
    list_trait_targets(context, ordinal, implementation.module, &visitor.paths)
        .into_iter()
        .filter(|(index, _)| *index == ordinal)
        .map(|(_, item)| item)
        .collect()
}

fn build_type_scope(context: &RuleContext, ordinal: usize, implementation: &IndexedImpl) -> Scope {
    let items = context.indexes[ordinal]
        .resolve_type_items(implementation.module, &implementation.syntax.self_ty);
    let is_shape = find_type_path(&implementation.syntax.self_ty).is_none();
    let anchors = if is_shape {
        list_shape_anchors(context, ordinal, implementation)
    } else {
        items.clone()
    };
    Scope::Type {
        items,
        is_shape,
        anchors,
    }
}

fn describe_method(
    context: &RuleContext,
    ordinal: usize,
    implementation: usize,
    name: &str,
) -> Description {
    let index = &context.indexes[ordinal];
    let indexed = &index.implementations[implementation];
    let method = indexed.syntax.items.iter().find_map(|member| match member {
        ImplItem::Fn(method) if fn_name(&method.sig.ident) == name => Some(method),
        _ => None,
    });
    let label = find_type_label(&indexed.syntax.self_ty);
    let contract = find_contract_item(index, indexed);
    let (visibility, scope) = if indexed.syntax.trait_.is_some() {
        let declared = contract.and_then(|identity| match &index.items[identity].syntax {
            Item::Trait(declaration) => Some(&declaration.vis),
            _ => None,
        });
        (declared, new_trait_scope(contract))
    } else {
        (
            method.map(|method| &method.vis),
            build_type_scope(context, ordinal, indexed),
        )
    };
    let attributes = method.map_or(&[][..], |method| method.attrs.as_slice());
    Description {
        ordinal,
        subject: format_shape_subject(index, indexed.module, &format!("{label}::{name}")),
        owner: label,
        file: indexed.file.clone(),
        line: method.map_or(indexed.span.start.line, |method| {
            find_node_span(method.span()).start.line
        }),
        cfg: indexed.cfg.and(&CfgPredicate::from_attributes(attributes)),
        is_listed: visibility.is_some_and(is_non_private),
        is_public: visibility.is_some_and(is_public),
        is_test: is_test_gated(attributes)
            || indexed.cfg.requires_test()
            || is_in_test_module(index, indexed.module),
        own_definitions: 1 + count_trait_declarations(index, indexed, name),
        scope,
    }
}

fn describe_default(context: &RuleContext, ordinal: usize, item: usize, name: &str) -> Description {
    let index = &context.indexes[ordinal];
    let declaration = &index.items[item];
    let method = match &declaration.syntax {
        Item::Trait(contract) => contract.items.iter().find_map(|member| match member {
            TraitItem::Fn(method) if fn_name(&method.sig.ident) == name => Some(method),
            _ => None,
        }),
        _ => None,
    };
    let visibility = match &declaration.syntax {
        Item::Trait(contract) => Some(&contract.vis),
        _ => None,
    };
    let attributes = method.map_or(&[][..], |method| method.attrs.as_slice());
    Description {
        ordinal,
        subject: format_shape_subject(
            index,
            declaration.module,
            &format!("{}::{name}", declaration.name),
        ),
        owner: declaration.name.clone(),
        file: declaration.file.clone(),
        line: method.map_or(declaration.span.start.line, |method| {
            find_node_span(method.span()).start.line
        }),
        cfg: declaration
            .cfg
            .and(&CfgPredicate::from_attributes(attributes)),
        is_listed: visibility.is_some_and(is_non_private),
        is_public: visibility.is_some_and(is_public),
        is_test: is_test_gated(attributes)
            || declaration.cfg.requires_test()
            || is_in_test_module(index, declaration.module),
        own_definitions: 1 + count_overrides(index, item, name),
        scope: new_trait_scope(Some(item)),
    }
}

fn describe(context: &RuleContext, member: &Member) -> Description {
    match member {
        Member::Function { ordinal, item } => describe_function(context, *ordinal, *item),
        Member::Method {
            ordinal,
            implementation,
            name,
        } => describe_method(context, *ordinal, *implementation, name),
        Member::Default {
            ordinal,
            item,
            name,
        } => describe_default(context, *ordinal, *item, name),
    }
}

fn resolves_to(
    context: &RuleContext,
    source: (usize, usize),
    segments: &[String],
    target: (usize, usize),
) -> bool {
    context
        .resolve_workspace_segments(source.0, source.1, segments)
        .iter()
        .any(|resolved| resolved.index == target.0 && resolved.path.item == Some(target.1))
}

fn list_member_segments(path: &[String], name: &str) -> Vec<String> {
    let mut segments = path.to_vec();
    segments.push(name.to_string());
    segments
}

fn is_reached_by_glob(
    context: &RuleContext,
    target: (usize, usize),
    source_index: usize,
    source_module: usize,
) -> bool {
    let name = &context.indexes[target.0].items[target.1].name;
    context.indexes[source_index]
        .imports
        .iter()
        .filter(|import| import.is_glob && import.module == source_module)
        .any(|import| {
            resolves_to(
                context,
                (source_index, source_module),
                &list_member_segments(&import.path, name),
                target,
            )
        })
}

fn is_ancestor_module(index: &CrateIndex, ancestor: usize, module: usize) -> bool {
    let mut current = Some(module);
    while let Some(identity) = current {
        if identity == ancestor {
            return true;
        }
        current = index.modules[identity].parent;
    }
    false
}

fn is_reexported_by_glob(
    context: &RuleContext,
    source: (usize, usize),
    glob_path: &[String],
    target: (usize, usize),
) -> bool {
    let mut visited = BTreeSet::new();
    is_reexported_through(context, source, source, glob_path, target, &mut visited)
}

fn is_reexported_through(
    context: &RuleContext,
    calling: (usize, usize),
    from: (usize, usize),
    glob_path: &[String],
    target: (usize, usize),
    visited: &mut BTreeSet<(usize, usize)>,
) -> bool {
    let origins: Vec<(usize, usize)> = context
        .resolve_workspace_segments(from.0, from.1, glob_path)
        .iter()
        .filter(|resolved| resolved.path.item.is_none())
        .map(|resolved| (resolved.index, resolved.path.module))
        .collect();
    origins.into_iter().any(|origin| {
        visited.insert(origin) && is_exported_by_module(context, calling, origin, target, visited)
    })
}

fn is_exported_by_module(
    context: &RuleContext,
    calling: (usize, usize),
    origin: (usize, usize),
    target: (usize, usize),
    visited: &mut BTreeSet<(usize, usize)>,
) -> bool {
    let sees_private = origin.0 == calling.0
        && is_ancestor_module(&context.indexes[origin.0], origin.1, calling.1);
    let name = &context.indexes[target.0].items[target.1].name;
    let imports: Vec<&ImportBinding> = context.indexes[origin.0]
        .imports
        .iter()
        .filter(|import| import.module == origin.1 && (import.is_public || sees_private))
        .collect();
    imports.into_iter().any(|import| {
        if !import.is_glob {
            return resolves_to(context, origin, &import.path, target);
        }
        resolves_to(
            context,
            origin,
            &list_member_segments(&import.path, name),
            target,
        ) || is_reexported_through(context, calling, origin, &import.path, target, visited)
    })
}

fn scan_local_scope(context: &RuleContext, call: &MethodCallUse) -> LocalUseVisitor {
    let owner = &context.indexes[call.source_index];
    let mut visitor = LocalUseVisitor::new(call.span);
    for item in &owner.items {
        if item.file == call.file && item.span.contains(&call.span) {
            visitor.visit_item(&item.syntax);
        }
    }
    for implementation in &owner.implementations {
        if implementation.file == call.file && implementation.span.contains(&call.span) {
            visitor.visit_item_impl(&implementation.syntax);
        }
    }
    visitor
}

fn is_use_in_scope(
    context: &RuleContext,
    source: (usize, usize),
    target: (usize, usize),
    import: &UsePath,
) -> bool {
    if !import.is_glob {
        return resolves_to(context, source, &import.path, target);
    }
    let name = &context.indexes[target.0].items[target.1].name;
    resolves_to(
        context,
        source,
        &list_member_segments(&import.path, name),
        target,
    ) || is_reexported_by_glob(context, source, &import.path, target)
}

fn is_trait_in_module_scope(
    context: &RuleContext,
    target: (usize, usize),
    source: (usize, usize),
) -> bool {
    let name = &context.indexes[target.0].items[target.1].name;
    resolves_to(context, source, std::slice::from_ref(name), target)
        || context.indexes[source.0]
            .imports
            .iter()
            .filter(|import| import.module == source.1)
            .any(|import| {
                let usage = UsePath {
                    path: import.path.clone(),
                    is_glob: import.is_glob,
                    name: import.name.clone(),
                };
                is_use_in_scope(context, source, target, &usage)
            })
}

fn is_trait_in_scope(
    context: &RuleContext,
    target: (usize, usize),
    scoped: &RefCell<BTreeMap<(usize, usize), bool>>,
    call: &MethodCallUse,
) -> bool {
    let source = (call.source_index, call.source_module);
    let cached = scoped.borrow().get(&source).copied();
    let is_module_scope = cached.unwrap_or_else(|| {
        let computed = is_trait_in_module_scope(context, target, source);
        scoped.borrow_mut().insert(source, computed);
        computed
    });
    is_module_scope
        || scan_local_scope(context, call)
            .uses
            .iter()
            .any(|usage| is_use_in_scope(context, source, target, usage))
}

fn is_trait_callable(
    context: &RuleContext,
    target: (usize, usize),
    scoped: &RefCell<BTreeMap<(usize, usize), bool>>,
    call: &MethodCallUse,
) -> bool {
    is_trait_in_scope(context, target, scoped, call)
        || is_bounded_by_signature(context, target, call)
}

fn visit_signature(visitor: &mut BoundPathVisitor, signature: &syn::Signature) {
    visitor.visit_generics(&signature.generics);
    for input in &signature.inputs {
        visitor.visit_fn_arg(input);
    }
}

fn collect_item_bounds(visitor: &mut BoundPathVisitor, item: &Item, call: &MethodCallUse) {
    match item {
        Item::Fn(function) => visit_signature(visitor, &function.sig),
        Item::Trait(contract) => {
            visitor.visit_generics(&contract.generics);
            for bound in &contract.supertraits {
                visitor.visit_type_param_bound(bound);
            }
            for member in &contract.items {
                if let TraitItem::Fn(method) = member
                    && find_node_span(method.span()).contains(&call.span)
                {
                    visit_signature(visitor, &method.sig);
                }
            }
        }
        _ => {}
    }
}

fn collect_impl_bounds(
    visitor: &mut BoundPathVisitor,
    implementation: &syn::ItemImpl,
    call: &MethodCallUse,
) {
    visitor.visit_generics(&implementation.generics);
    for member in &implementation.items {
        if let ImplItem::Fn(method) = member
            && find_node_span(method.span()).contains(&call.span)
        {
            visit_signature(visitor, &method.sig);
        }
    }
}

fn collect_enclosing_bounds(context: &RuleContext, call: &MethodCallUse) -> BoundPathVisitor {
    let owner = &context.indexes[call.source_index];
    let mut visitor = BoundPathVisitor::default();
    for item in &owner.items {
        if item.file == call.file && item.span.contains(&call.span) {
            collect_item_bounds(&mut visitor, &item.syntax, call);
        }
    }
    for implementation in &owner.implementations {
        if implementation.file == call.file && implementation.span.contains(&call.span) {
            collect_impl_bounds(&mut visitor, &implementation.syntax, call);
        }
    }
    visitor
}

fn collect_item_generics<'a>(
    item: &'a Item,
    call: &MethodCallUse,
    generics: &mut Vec<&'a syn::Generics>,
) {
    match item {
        Item::Fn(function) => generics.push(&function.sig.generics),
        Item::Trait(contract) => {
            generics.push(&contract.generics);
            generics.extend(contract.items.iter().filter_map(|member| match member {
                TraitItem::Fn(method) if find_node_span(method.span()).contains(&call.span) => {
                    Some(&method.sig.generics)
                }
                _ => None,
            }));
        }
        _ => {}
    }
}

fn collect_impl_generics<'a>(
    implementation: &'a syn::ItemImpl,
    call: &MethodCallUse,
    generics: &mut Vec<&'a syn::Generics>,
) {
    generics.push(&implementation.generics);
    generics.extend(
        implementation
            .items
            .iter()
            .filter_map(|member| match member {
                ImplItem::Fn(method) if find_node_span(method.span()).contains(&call.span) => {
                    Some(&method.sig.generics)
                }
                _ => None,
            }),
    );
}

fn list_enclosing_generics<'a>(
    context: &'a RuleContext,
    call: &MethodCallUse,
) -> Vec<&'a syn::Generics> {
    let owner = &context.indexes[call.source_index];
    let mut generics = Vec::new();
    for item in &owner.items {
        if item.file == call.file && item.span.contains(&call.span) {
            collect_item_generics(&item.syntax, call, &mut generics);
        }
    }
    for implementation in &owner.implementations {
        if implementation.file == call.file && implementation.span.contains(&call.span) {
            collect_impl_generics(&implementation.syntax, call, &mut generics);
        }
    }
    generics
}

fn is_enclosing_parameter(context: &RuleContext, call: &MethodCallUse, name: &str) -> bool {
    list_enclosing_generics(context, call)
        .iter()
        .any(|declared| {
            declared
                .type_params()
                .any(|parameter| parameter.ident == name)
        })
}

fn list_bound_paths<'a>(
    bounds: impl IntoIterator<Item = &'a syn::TypeParamBound>,
) -> Vec<syn::Path> {
    bounds
        .into_iter()
        .filter_map(|bound| match bound {
            syn::TypeParamBound::Trait(contract) => Some(contract.path.clone()),
            _ => None,
        })
        .collect()
}

fn list_parameter_bounds(generics: &[&syn::Generics], name: &str) -> Vec<syn::Path> {
    let mut paths = Vec::new();
    for declared in generics {
        for parameter in declared
            .type_params()
            .filter(|parameter| parameter.ident == name)
        {
            paths.extend(list_bound_paths(&parameter.bounds));
        }
        let predicates = declared
            .where_clause
            .iter()
            .flat_map(|clause| clause.predicates.iter());
        for predicate in predicates {
            if let syn::WherePredicate::Type(bounded) = predicate
                && is_named_parameter(&bounded.bounded_ty, name)
            {
                paths.extend(list_bound_paths(&bounded.bounds));
            }
        }
    }
    paths
}

fn is_named_parameter(typed: &syn::Type, name: &str) -> bool {
    matches!(typed, syn::Type::Path(path) if path.qself.is_none() && path.path.is_ident(name))
}

fn is_parameter_bounded(
    context: &RuleContext,
    contract: (usize, usize),
    call: &MethodCallUse,
    name: &str,
) -> bool {
    let generics = list_enclosing_generics(context, call);
    let paths = list_parameter_bounds(&generics, name);
    let pending = list_trait_targets(context, call.source_index, call.source_module, &paths);
    is_reachable_by_supertraits(context, pending, contract)
}

fn list_trait_targets(
    context: &RuleContext,
    index: usize,
    module: usize,
    paths: &[syn::Path],
) -> Vec<(usize, usize)> {
    paths
        .iter()
        .flat_map(|path| context.resolve_workspace_path(index, module, path))
        .filter_map(|resolved| resolved.path.item.map(|item| (resolved.index, item)))
        .collect()
}

fn is_self_type(typed: &syn::Type) -> bool {
    matches!(typed, syn::Type::Path(path) if path.qself.is_none() && path.path.is_ident("Self"))
}

fn list_supertraits(context: &RuleContext, current: (usize, usize)) -> Vec<(usize, usize)> {
    let declaration = &context.indexes[current.0].items[current.1];
    let Item::Trait(contract) = &declaration.syntax else {
        return Vec::new();
    };
    let mut paths = list_bound_paths(&contract.supertraits);
    let predicates = contract
        .generics
        .where_clause
        .iter()
        .flat_map(|clause| clause.predicates.iter());
    for predicate in predicates {
        if let syn::WherePredicate::Type(bounded) = predicate
            && is_self_type(&bounded.bounded_ty)
        {
            paths.extend(list_bound_paths(&bounded.bounds));
        }
    }
    list_trait_targets(context, current.0, declaration.module, &paths)
}

fn is_bounded_by_signature(
    context: &RuleContext,
    target: (usize, usize),
    call: &MethodCallUse,
) -> bool {
    let pending = list_trait_targets(
        context,
        call.source_index,
        call.source_module,
        &collect_enclosing_bounds(context, call).paths,
    );
    is_reachable_by_supertraits(context, pending, target)
}

fn names_type(
    context: &RuleContext,
    ordinal: usize,
    items: &[usize],
    call: &MethodCallUse,
) -> bool {
    let names = context.name_index();
    items.iter().any(|item| {
        names
            .users_of(ordinal, *item)
            .any(|usage| usage.source_index == call.source_index && usage.file == call.file)
            || is_reached_by_glob(
                context,
                (ordinal, *item),
                call.source_index,
                call.source_module,
            )
    })
}

const FOREIGN_HEADS: &[&str] = &[
    "bool", "char", "str", "u8", "u16", "u32", "u64", "u128", "usize", "i8", "i16", "i32", "i64",
    "i128", "isize", "f32", "f64", "String", "Vec", "Option", "Result", "Box",
];

const TRAIT_HEADS: &[&str] = &[
    "Default",
    "Clone",
    "Copy",
    "Send",
    "Sync",
    "Sized",
    "Unpin",
    "Drop",
    "From",
    "Into",
    "TryFrom",
    "TryInto",
    "Iterator",
    "IntoIterator",
    "DoubleEndedIterator",
    "ExactSizeIterator",
    "Extend",
    "FromIterator",
    "AsRef",
    "AsMut",
    "ToOwned",
    "ToString",
    "Fn",
    "FnMut",
    "FnOnce",
    "Eq",
    "PartialEq",
    "Ord",
    "PartialOrd",
    "Debug",
    "Display",
    "Hash",
    "Future",
    "Deref",
    "DerefMut",
];

enum Head {
    Types(Vec<(usize, usize)>),
    Traits(Vec<(usize, usize)>),
    BuiltinTrait,
    Foreign(String),
    Shape(String),
    Generic(String),
    SelfTrait((usize, usize)),
    Unknown,
}

struct Site {
    subject: Head,
    via: Option<Head>,
}

enum Verdict {
    User,
    Uncertain,
    Silent,
}

fn is_shape_type(typed: &syn::Type) -> bool {
    match typed {
        syn::Type::Reference(reference) => is_shape_type(&reference.elem),
        syn::Type::Paren(parenthesized) => is_shape_type(&parenthesized.elem),
        syn::Type::Group(group) => is_shape_type(&group.elem),
        syn::Type::TraitObject(_)
        | syn::Type::Slice(_)
        | syn::Type::Array(_)
        | syn::Type::Tuple(_)
        | syn::Type::FnPtr(_)
        | syn::Type::Ptr(_)
        | syn::Type::Never(_) => true,
        _ => false,
    }
}

fn classify_shape(typed: &syn::Type) -> Head {
    if is_shape_type(typed) {
        Head::Shape(find_type_label(typed))
    } else {
        Head::Unknown
    }
}

fn expand_alias(
    context: &RuleContext,
    target: (usize, usize),
    alias: &syn::ItemType,
    expanding: &mut Vec<(usize, usize)>,
) -> Head {
    if expanding.contains(&target) {
        return Head::Unknown;
    }
    let Some(path) = find_type_path(&alias.ty) else {
        return classify_shape(&alias.ty);
    };
    expanding.push(target);
    let module = context.indexes[target.0].items[target.1].module;
    let head = classify_expanding(
        context,
        target.0,
        module,
        &CrateIndex::list_segments(path),
        expanding,
    );
    expanding.pop();
    head
}

fn find_item_head(
    context: &RuleContext,
    target: (usize, usize),
    expanding: &mut Vec<(usize, usize)>,
) -> Option<Head> {
    match &context.indexes[target.0].items[target.1].syntax {
        Item::Trait(_) => Some(Head::Traits(vec![target])),
        Item::Struct(_) | Item::Enum(_) | Item::Union(_) => Some(Head::Types(vec![target])),
        Item::Type(alias) => Some(expand_alias(context, target, alias, expanding)),
        _ => None,
    }
}

fn merge_heads(label: &str, heads: Vec<Head>) -> Head {
    let mut types = Vec::new();
    let mut traits = Vec::new();
    let mut others = Vec::new();
    for head in heads {
        match head {
            Head::Types(items) => types.extend(items),
            Head::Traits(items) => traits.extend(items),
            other => others.push(other),
        }
    }
    match (types.is_empty(), traits.is_empty(), others.len()) {
        (true, true, 0) => Head::Foreign(label.to_owned()),
        (false, true, 0) => Head::Types(types),
        (true, false, 0) => Head::Traits(traits),
        (true, true, 1) => others.pop().unwrap_or(Head::Unknown),
        _ => Head::Unknown,
    }
}

fn build_item_head(
    context: &RuleContext,
    label: &str,
    targets: &[(usize, usize)],
    expanding: &mut Vec<(usize, usize)>,
) -> Head {
    let heads = targets
        .iter()
        .filter_map(|target| find_item_head(context, *target, expanding))
        .collect();
    merge_heads(label, heads)
}

fn classify_external(path: &str) -> Head {
    let label = path.rsplit("::").next().unwrap_or(path);
    if TRAIT_HEADS.contains(&label) {
        Head::BuiltinTrait
    } else {
        Head::Foreign(path.to_owned())
    }
}

fn find_canonical_name(name: &str) -> &str {
    let last = name.rsplit("::").next().unwrap_or(name);
    let is_standard = matches!(name.split("::").next(), Some("std" | "core" | "alloc"));
    if is_standard && FOREIGN_HEADS.contains(&last) {
        last
    } else {
        name
    }
}

fn is_same_name(first: &str, second: &str) -> bool {
    find_canonical_name(first) == find_canonical_name(second)
}

fn classify_builtin(segments: &[String]) -> Head {
    match segments {
        [name] if TRAIT_HEADS.contains(&name.as_str()) => Head::BuiltinTrait,
        [name] if FOREIGN_HEADS.contains(&name.as_str()) => Head::Foreign(name.clone()),
        _ => Head::Unknown,
    }
}

fn classify_expanding(
    context: &RuleContext,
    index: usize,
    module: usize,
    segments: &[String],
    expanding: &mut Vec<(usize, usize)>,
) -> Head {
    let paths = context.resolve_workspace_segments(index, module, segments);
    if !paths.is_empty() {
        let targets: Vec<(usize, usize)> = paths
            .iter()
            .filter_map(|resolved| resolved.path.item.map(|item| (resolved.index, item)))
            .collect();
        let label = segments.last().map_or("", String::as_str);
        return build_item_head(context, label, &targets, expanding);
    }
    match context.indexes[index].resolve_segments(module, segments, 0) {
        Resolution::External(path) => classify_external(&path),
        _ => classify_builtin(segments),
    }
}

fn classify_segments(
    context: &RuleContext,
    index: usize,
    module: usize,
    segments: &[String],
) -> Head {
    classify_expanding(context, index, module, segments, &mut Vec::new())
}

fn classify_type(context: &RuleContext, index: usize, module: usize, typed: &syn::Type) -> Head {
    match find_type_path(typed) {
        Some(path) => classify_segments(context, index, module, &CrateIndex::list_segments(path)),
        None => classify_shape(typed),
    }
}

fn resolve_local_head(
    context: &RuleContext,
    call: &MethodCallUse,
    local: &LocalUseVisitor,
    segments: &[String],
) -> Option<Head> {
    let [first, rest @ ..] = segments else {
        return None;
    };
    if rest.is_empty()
        && let Some(alias) = local.aliases.iter().find(|alias| alias.name == *first)
    {
        return Some(classify_type(
            context,
            call.source_index,
            call.source_module,
            &alias.typed,
        ));
    }
    let named = local
        .uses
        .iter()
        .filter(|usage| !usage.is_glob && usage.name.as_deref() == Some(first.as_str()))
        .map(|usage| [usage.path.as_slice(), rest].concat());
    let globbed = local
        .uses
        .iter()
        .filter(|usage| usage.is_glob)
        .map(|usage| [usage.path.as_slice(), segments].concat());
    named
        .chain(globbed)
        .map(|full| classify_segments(context, call.source_index, call.source_module, &full))
        .find(|head| !matches!(head, Head::Unknown))
}

fn classify_path_head(context: &RuleContext, call: &MethodCallUse, segments: &[String]) -> Head {
    if let [name] = segments
        && is_enclosing_parameter(context, call, name)
    {
        return Head::Generic(name.clone());
    }
    resolve_local_head(context, call, &scan_local_scope(context, call), segments).unwrap_or_else(
        || classify_segments(context, call.source_index, call.source_module, segments),
    )
}

fn classify_type_head(context: &RuleContext, call: &MethodCallUse, typed: &syn::Type) -> Head {
    match find_type_path(typed) {
        Some(path) => classify_path_head(context, call, &CrateIndex::list_segments(path)),
        None => classify_shape(typed),
    }
}

fn classify_impl_self(
    context: &RuleContext,
    position: usize,
    implementation: &IndexedImpl,
) -> Head {
    let self_type = &implementation.syntax.self_ty;
    let parameter = find_type_path(self_type)
        .and_then(|path| path.get_ident())
        .filter(|ident| {
            implementation
                .syntax
                .generics
                .type_params()
                .any(|declared| declared.ident == **ident)
        });
    if let Some(ident) = parameter {
        return Head::Generic(ident.to_string());
    }
    classify_type(context, position, implementation.module, self_type)
}

fn classify_self(context: &RuleContext, call: &MethodCallUse) -> Head {
    let owner = &context.indexes[call.source_index];
    let implementation = owner.implementations.iter().find(|implementation| {
        implementation.file == call.file && implementation.span.contains(&call.span)
    });
    if let Some(implementation) = implementation {
        return classify_impl_self(context, call.source_index, implementation);
    }
    owner
        .items
        .iter()
        .position(|item| {
            matches!(item.syntax, Item::Trait(_))
                && item.file == call.file
                && item.span.contains(&call.span)
        })
        .map_or(Head::Unknown, |item| {
            Head::SelfTrait((call.source_index, item))
        })
}

fn classify_head(context: &RuleContext, call: &MethodCallUse) -> Head {
    if call.via_self {
        return classify_self(context, call);
    }
    match call.head.as_ref() {
        Some(CallHead::Path(segments)) => classify_path_head(context, call, segments),
        Some(CallHead::Type(typed)) => classify_type_head(context, call, typed),
        None => Head::Unknown,
    }
}

fn build_site(context: &RuleContext, call: &MethodCallUse) -> Site {
    let subject = classify_head(context, call);
    if let Some(segments) = &call.contract {
        return Site {
            subject,
            via: Some(classify_path_head(context, call, segments)),
        };
    }
    split_trait_head(subject)
}

fn split_trait_head(subject: Head) -> Site {
    if matches!(subject, Head::Traits(_) | Head::BuiltinTrait) {
        Site {
            subject: Head::Unknown,
            via: Some(subject),
        }
    } else {
        Site { subject, via: None }
    }
}

fn implements_contract(
    context: &RuleContext,
    position: usize,
    implementation: &IndexedImpl,
    contract: (usize, usize),
) -> bool {
    implementation
        .syntax
        .trait_
        .as_ref()
        .is_some_and(|(path, _)| {
            context
                .resolve_workspace_path(position, implementation.module, path)
                .iter()
                .any(|resolved| {
                    resolved.index == contract.0 && resolved.path.item == Some(contract.1)
                })
        })
}

#[derive(Clone, Copy, PartialEq, Eq)]
enum Implementer {
    Proven,
    Possible,
    Absent,
}

fn proven_when(is_match: bool) -> Implementer {
    if is_match {
        Implementer::Proven
    } else {
        Implementer::Absent
    }
}

fn judge_implementing_type(
    context: &RuleContext,
    position: usize,
    implementation: &IndexedImpl,
    subject: &Head,
) -> Implementer {
    match (
        classify_impl_self(context, position, implementation),
        subject,
    ) {
        (Head::Types(own), Head::Types(candidates)) => {
            proven_when(candidates.iter().any(|candidate| own.contains(candidate)))
        }
        (Head::Foreign(own) | Head::Shape(own), Head::Foreign(label) | Head::Shape(label)) => {
            proven_when(is_same_name(&own, label))
        }
        (Head::Generic(_), _) => Implementer::Proven,
        (Head::Unknown, _) => Implementer::Possible,
        _ => Implementer::Absent,
    }
}

fn find_implementer(
    context: &RuleContext,
    contract: (usize, usize),
    subject: &Head,
) -> Implementer {
    let mut found = Implementer::Absent;
    for (position, index) in context.indexes.iter().enumerate() {
        let implementations = index.implementations.iter().filter(|implementation| {
            implements_contract(context, position, implementation, contract)
        });
        for implementation in implementations {
            match judge_implementing_type(context, position, implementation, subject) {
                Implementer::Proven => return Implementer::Proven,
                Implementer::Possible => found = Implementer::Possible,
                Implementer::Absent => {}
            }
        }
    }
    found
}

fn is_reachable_by_supertraits(
    context: &RuleContext,
    mut pending: Vec<(usize, usize)>,
    target: (usize, usize),
) -> bool {
    let mut visited = BTreeSet::new();
    while let Some(current) = pending.pop() {
        if current == target {
            return true;
        }
        if visited.insert(current) {
            pending.extend(list_supertraits(context, current));
        }
    }
    false
}

fn is_member_head_item(context: &RuleContext, usage: &WorkspaceUse) -> bool {
    matches!(
        context.indexes[usage.target_index].items[usage.target_item].syntax,
        Item::Trait(_) | Item::Struct(_) | Item::Enum(_) | Item::Union(_) | Item::Type(_)
    )
}

fn as_uncertain(occurrence: Occurrence) -> Occurrence {
    Occurrence {
        uncertain: true,
        is_user: false,
        ..occurrence
    }
}

fn apply_verdict(verdict: Verdict, occurrence: Occurrence) -> Option<Occurrence> {
    match verdict {
        Verdict::User => Some(occurrence),
        Verdict::Uncertain => Some(as_uncertain(occurrence)),
        Verdict::Silent => None,
    }
}

fn judge_inherent_types(
    description: &Description,
    items: &[usize],
    is_shape: bool,
    types: &[(usize, usize)],
) -> Verdict {
    if is_shape {
        return Verdict::Silent;
    }
    if items.is_empty() {
        return Verdict::Uncertain;
    }
    let is_own = types
        .iter()
        .any(|(index, item)| *index == description.ordinal && items.contains(item));
    if is_own {
        Verdict::User
    } else {
        Verdict::Silent
    }
}

fn judge_inherent_shape(
    description: &Description,
    items: &[usize],
    is_shape: bool,
    label: &str,
) -> Verdict {
    if !is_shape {
        if items.is_empty() {
            Verdict::Uncertain
        } else {
            Verdict::Silent
        }
    } else if label == description.owner {
        Verdict::User
    } else {
        Verdict::Uncertain
    }
}

fn judge_inherent_site(
    description: &Description,
    items: &[usize],
    is_shape: bool,
    site: &Site,
) -> Verdict {
    if site.via.is_some() {
        return Verdict::Silent;
    }
    match &site.subject {
        Head::Types(types) => judge_inherent_types(description, items, is_shape, types),
        Head::Shape(label) => judge_inherent_shape(description, items, is_shape, label),
        Head::Foreign(_) => Verdict::Silent,
        _ => Verdict::Uncertain,
    }
}

fn judge_trait_path(context: &RuleContext, contract: (usize, usize), via: &Head) -> Verdict {
    match via {
        Head::Traits(traits) if traits.contains(&contract) => Verdict::User,
        Head::Traits(traits) => {
            if is_reachable_by_supertraits(context, traits.clone(), contract) {
                Verdict::Uncertain
            } else {
                Verdict::Silent
            }
        }
        Head::BuiltinTrait | Head::Foreign(_) => Verdict::Silent,
        _ => Verdict::Uncertain,
    }
}

fn judge_trait_scope(
    context: &RuleContext,
    contract: (usize, usize),
    scoped: &RefCell<BTreeMap<(usize, usize), bool>>,
    call: &MethodCallUse,
) -> Verdict {
    if is_trait_in_scope(context, contract, scoped, call) {
        Verdict::User
    } else {
        Verdict::Uncertain
    }
}

fn judge_trait_site(
    context: &RuleContext,
    contract: (usize, usize),
    scoped: &RefCell<BTreeMap<(usize, usize), bool>>,
    call: &MethodCallUse,
    site: &Site,
) -> Verdict {
    if let Some(via) = &site.via {
        return judge_trait_path(context, contract, via);
    }
    match &site.subject {
        Head::Types(_) | Head::Foreign(_) | Head::Shape(_) => {
            match find_implementer(context, contract, &site.subject) {
                Implementer::Proven => judge_trait_scope(context, contract, scoped, call),
                Implementer::Possible => Verdict::Uncertain,
                Implementer::Absent if matches!(site.subject, Head::Types(_)) => Verdict::Silent,
                Implementer::Absent => Verdict::Uncertain,
            }
        }
        Head::Generic(name) if is_parameter_bounded(context, contract, call, name) => Verdict::User,
        Head::SelfTrait(own) if is_reachable_by_supertraits(context, vec![*own], contract) => {
            Verdict::User
        }
        _ => Verdict::Uncertain,
    }
}

fn judge_site(
    context: &RuleContext,
    description: &Description,
    call: &MethodCallUse,
    site: &Site,
) -> Verdict {
    match &description.scope {
        Scope::Type {
            items, is_shape, ..
        } => judge_inherent_site(description, items, *is_shape, site),
        Scope::Trait {
            item: Some(item),
            scoped,
        } => judge_trait_site(context, (description.ordinal, *item), scoped, call, site),
        Scope::Trait { item: None, .. } => Verdict::Uncertain,
        Scope::Anywhere => Verdict::Silent,
    }
}

fn is_hidden_trait_use(description: &Description, source_index: usize) -> bool {
    matches!(&description.scope, Scope::Trait { item: Some(_), .. })
        && source_index != description.ordinal
        && !description.is_public
}

fn judge_method_call(
    context: &RuleContext,
    description: &Description,
    call: &MethodCallUse,
    occurrence: Occurrence,
) -> Option<Occurrence> {
    match &description.scope {
        Scope::Trait {
            item: Some(item),
            scoped,
        } if !is_trait_callable(context, (description.ordinal, *item), scoped, call) => {
            Some(as_uncertain(occurrence))
        }
        Scope::Trait { item: None, .. } => Some(as_uncertain(occurrence)),
        Scope::Type { anchors, .. } if !names_type(context, description.ordinal, anchors, call) => {
            Some(as_uncertain(occurrence))
        }
        _ => Some(occurrence),
    }
}

fn judge_call(
    context: &RuleContext,
    description: &Description,
    call: &MethodCallUse,
) -> Option<Occurrence> {
    let occurrence = Occurrence {
        source_index: call.source_index,
        source_module: call.source_module,
        file: call.file.clone(),
        span: call.span,
        uncertain: !is_unconditional(&call.cfg),
        is_user: true,
    };
    if is_hidden_trait_use(description, call.source_index) {
        return None;
    }
    if call.head.is_none() && !call.via_self {
        return judge_method_call(context, description, call, occurrence);
    }
    let site = build_site(context, call);
    apply_verdict(judge_site(context, description, call, &site), occurrence)
}

fn build_use_call(usage: &WorkspaceUse, name: &str) -> MethodCallUse {
    MethodCallUse {
        source_index: usage.source_index,
        source_module: usage.source_module,
        file: usage.file.clone(),
        span: usage.span,
        cfg: usage.cfg.clone(),
        name: name.to_owned(),
        is_test: usage.is_test,
        via_self: false,
        path_span: None,
        head: None,
        contract: None,
    }
}

fn list_named_targets(usage: &WorkspaceUse) -> Vec<(usize, usize)> {
    let named: Vec<(usize, usize)> = usage
        .named_targets
        .iter()
        .filter_map(|resolved| resolved.path.item.map(|item| (resolved.index, item)))
        .collect();
    if named.is_empty() {
        vec![(usage.target_index, usage.target_item)]
    } else {
        named
    }
}

fn judge_use(
    context: &RuleContext,
    description: &Description,
    usage: &WorkspaceUse,
    name: &str,
) -> Option<Occurrence> {
    if is_hidden_trait_use(description, usage.source_index) {
        return None;
    }
    let label = usage.path.get(usage.path.len().saturating_sub(2));
    let head = build_item_head(
        context,
        label.map_or("", String::as_str),
        &list_named_targets(usage),
        &mut Vec::new(),
    );
    let occurrence = Occurrence {
        source_index: usage.source_index,
        source_module: usage.source_module,
        file: usage.file.clone(),
        span: usage.span,
        uncertain: usage.ambiguous || !is_unconditional(&usage.cfg),
        is_user: true,
    };
    let call = build_use_call(usage, name);
    let site = split_trait_head(head);
    apply_verdict(judge_site(context, description, &call, &site), occurrence)
}

fn list_projection_spans(names: &WorkspaceNameIndex) -> BTreeSet<(usize, usize, NodeSpan)> {
    names
        .method_calls
        .iter()
        .filter(|call| call.head.as_ref().is_some_and(CallHead::is_projection))
        .filter_map(|call| {
            call.path_span
                .map(|span| (call.source_index, call.source_module, span))
        })
        .collect()
}

fn list_occurrences(
    context: &RuleContext,
    member: &Member,
    description: &Description,
) -> Vec<Occurrence> {
    let names = context.name_index();
    match member {
        Member::Function { ordinal, item } => names
            .users_of(*ordinal, *item)
            .filter(|usage| !usage.is_test && usage.kind != WorkspaceUseKind::Import)
            .map(|usage| Occurrence {
                source_index: usage.source_index,
                source_module: usage.source_module,
                file: usage.file.clone(),
                span: usage.span,
                uncertain: usage.ambiguous || !is_unconditional(&usage.cfg),
                is_user: true,
            })
            .collect(),
        Member::Method { name, .. } | Member::Default { name, .. } => {
            let calls = names
                .method_calls
                .iter()
                .filter(|call| !call.is_test && call.name == *name)
                .filter_map(|call| judge_call(context, description, call));
            let projections = list_projection_spans(names);
            let paths = names
                .uses
                .iter()
                .filter(|usage| {
                    !usage.is_test
                        && usage.kind != WorkspaceUseKind::Import
                        && !projections.contains(&(
                            usage.source_index,
                            usage.source_module,
                            usage.span,
                        ))
                        && usage.path.len() >= 2
                        && usage
                            .path
                            .last()
                            .is_some_and(|last| last.trim_start_matches("r#") == name)
                        && is_member_head_item(context, usage)
                })
                .filter_map(|usage| judge_use(context, description, usage, name));
            calls.chain(paths).collect()
        }
    }
}

fn list_enclosing_attributes(
    context: &RuleContext,
    occurrence: &Occurrence,
) -> Vec<syn::Attribute> {
    let owner = &context.indexes[occurrence.source_index];
    let in_items = owner
        .items
        .iter()
        .filter(|item| item.file == occurrence.file && item.span.contains(&occurrence.span))
        .flat_map(|item| match &item.syntax {
            Item::Fn(function) => function.attrs.clone(),
            Item::Trait(contract) => contract
                .items
                .iter()
                .filter_map(|member| match member {
                    TraitItem::Fn(method)
                        if find_node_span(method.span()).contains(&occurrence.span) =>
                    {
                        Some(method.attrs.clone())
                    }
                    _ => None,
                })
                .flatten()
                .collect(),
            _ => Vec::new(),
        });
    let in_impls = owner
        .implementations
        .iter()
        .filter(|implementation| {
            implementation.file == occurrence.file && implementation.span.contains(&occurrence.span)
        })
        .flat_map(|implementation| {
            implementation
                .syntax
                .items
                .iter()
                .filter_map(|member| match member {
                    ImplItem::Fn(method)
                        if find_node_span(method.span()).contains(&occurrence.span) =>
                    {
                        Some(method.attrs.clone())
                    }
                    _ => None,
                })
                .flatten()
        });
    in_items.chain(in_impls).collect()
}

fn find_gate(context: &RuleContext, occurrence: &Occurrence) -> Gate {
    let attributes = list_enclosing_attributes(context, occurrence);
    Gate {
        cfg: CfgPredicate::from_attributes(&attributes),
        is_test: is_test_gated(&attributes),
    }
}

fn find_enclosing_function(context: &RuleContext, occurrence: &Occurrence) -> Option<Member> {
    let owner = &context.indexes[occurrence.source_index];
    owner
        .items
        .iter()
        .position(|item| {
            matches!(item.syntax, Item::Fn(_))
                && item.file == occurrence.file
                && item.span.contains(&occurrence.span)
                && is_src_util_source(context, occurrence.source_index, item.module, &item.file)
        })
        .map(|item| Member::Function {
            ordinal: occurrence.source_index,
            item,
        })
}

fn find_enclosing_method(context: &RuleContext, occurrence: &Occurrence) -> Option<Member> {
    let owner = &context.indexes[occurrence.source_index];
    owner
        .implementations
        .iter()
        .enumerate()
        .filter(|(_, implementation)| {
            implementation.file == occurrence.file
                && implementation.span.contains(&occurrence.span)
                && is_member_impl(&implementation.syntax)
                && is_src_util_source(
                    context,
                    occurrence.source_index,
                    implementation.module,
                    &implementation.file,
                )
        })
        .find_map(|(identity, implementation)| {
            implementation
                .syntax
                .items
                .iter()
                .find_map(|member| match member {
                    ImplItem::Fn(method)
                        if find_node_span(method.span()).contains(&occurrence.span) =>
                    {
                        Some(Member::Method {
                            ordinal: occurrence.source_index,
                            implementation: identity,
                            name: fn_name(&method.sig.ident),
                        })
                    }
                    _ => None,
                })
        })
}

fn find_enclosing_default(context: &RuleContext, occurrence: &Occurrence) -> Option<Member> {
    let owner = &context.indexes[occurrence.source_index];
    owner
        .items
        .iter()
        .enumerate()
        .filter(|(_, item)| {
            is_extension_trait(item)
                && item.file == occurrence.file
                && item.span.contains(&occurrence.span)
                && is_src_util_source(context, occurrence.source_index, item.module, &item.file)
        })
        .find_map(|(identity, item)| match &item.syntax {
            Item::Trait(contract) => contract.items.iter().find_map(|member| match member {
                TraitItem::Fn(method)
                    if method.default.is_some()
                        && find_node_span(method.span()).contains(&occurrence.span) =>
                {
                    Some(Member::Default {
                        ordinal: occurrence.source_index,
                        item: identity,
                        name: fn_name(&method.sig.ident),
                    })
                }
                _ => None,
            }),
            _ => None,
        })
}

fn find_enclosing_member(context: &RuleContext, occurrence: &Occurrence) -> Option<Member> {
    find_enclosing_function(context, occurrence)
        .or_else(|| find_enclosing_method(context, occurrence))
        .or_else(|| find_enclosing_default(context, occurrence))
}

fn find_owner_label(context: &RuleContext, occurrence: &Occurrence) -> Option<String> {
    context.indexes[occurrence.source_index]
        .implementations
        .iter()
        .find(|implementation| {
            implementation.file == occurrence.file && implementation.span.contains(&occurrence.span)
        })
        .map(|implementation| find_type_label(&implementation.syntax.self_ty))
}

fn collect_evidence(
    context: &RuleContext,
    definitions: &BTreeMap<String, usize>,
    member: &Member,
    visited: &mut BTreeSet<Member>,
    evidence: &mut Evidence,
) {
    if !visited.insert(member.clone()) {
        return;
    }
    let description = describe(context, member);
    let shared_name = match member {
        Member::Method { name, .. } | Member::Default { name, .. } => {
            definitions.get(name).copied().unwrap_or(0) > description.own_definitions
        }
        Member::Function { .. } => false,
    };
    evidence.uncertain |= shared_name || !is_unconditional(&description.cfg);
    evidence.is_external |= is_external(context, &description);
    for occurrence in list_occurrences(context, member, &description) {
        let gate = find_gate(context, &occurrence);
        if gate.is_test {
            continue;
        }
        evidence.uncertain |= occurrence.uncertain || !is_unconditional(&gate.cfg);
        if !occurrence.is_user {
            continue;
        }
        if find_kind_name(context, occurrence.source_index, occurrence.source_module) == "di" {
            continue;
        }
        match find_enclosing_member(context, &occurrence) {
            Some(enclosing) if enclosing == *member => {}
            Some(enclosing) => {
                collect_evidence(context, definitions, &enclosing, visited, evidence)
            }
            None => {
                evidence.terminals.insert(Terminal {
                    file: occurrence.file.clone(),
                    owner: find_owner_label(context, &occurrence),
                });
            }
        }
    }
}

fn is_external(context: &RuleContext, description: &Description) -> bool {
    let index = &context.indexes[description.ordinal];
    let root = index
        .modules
        .iter()
        .find(|module| module.parent.is_none())
        .map(|module| module.file.as_str());
    description.is_public
        && context
            .workspace
            .members
            .iter()
            .find(|candidate| candidate.name == index.crate_name)
            .is_some_and(|candidate| {
                candidate.is_published(&context.workspace)
                    && candidate.targets.iter().any(|target| {
                        target.is_rust_library() && Some(target.src_path.as_str()) == root
                    })
            })
}

fn render_member(
    context: &RuleContext,
    definitions: &BTreeMap<String, usize>,
    member: &Member,
) -> Option<String> {
    let description = describe(context, member);
    if !description.is_listed {
        return None;
    }
    let mut evidence = Evidence {
        terminals: BTreeSet::new(),
        uncertain: context.name_index().has_blind_spots,
        is_external: false,
    };
    collect_evidence(
        context,
        definitions,
        member,
        &mut BTreeSet::new(),
        &mut evidence,
    );
    let status = if evidence.is_external {
        "EXTERNAL"
    } else {
        evidence.classify()
    };
    Some(format_entry(status, &description, &evidence))
}

impl Evidence {
    fn classify(&self) -> &'static str {
        if self.uncertain {
            "UNCERTAIN"
        } else if self.terminals.is_empty() {
            "UNKNOWN"
        } else if self.terminals.len() == 1 {
            "CANDIDATE"
        } else {
            "RETAIN"
        }
    }

    fn format_users(&self) -> String {
        self.terminals
            .iter()
            .map(|terminal| match &terminal.owner {
                Some(owner) => format!("{}[{owner}]", terminal.file),
                None => terminal.file.clone(),
            })
            .collect::<Vec<_>>()
            .join(",")
    }
}

fn format_entry(status: &str, description: &Description, evidence: &Evidence) -> String {
    let mut entry = format!(
        "UTIL {status}\t{}\t{}:{}\tusers={}\tuncertain={}\n",
        description.subject,
        description.file,
        description.line,
        evidence.format_users(),
        evidence.uncertain
    );
    if status == "CANDIDATE"
        && let Some(terminal) = evidence.terminals.iter().next()
    {
        let label = terminal.owner.as_ref().unwrap_or(&terminal.file);
        entry.push_str(&format!(
            "{}:{}: only {label} uses it — check: a step of that type → its private associated fn; a general operation → stays in util (arch-package.rs.md)\n",
            description.file, description.line
        ));
    }
    entry
}

pub(crate) fn build_util_ownership(context: &RuleContext) -> String {
    let definitions = count_definitions(context);
    let mut entries = list_members(context)
        .iter()
        .filter_map(|member| render_member(context, &definitions, member))
        .collect::<Vec<_>>();
    entries.sort();
    entries.dedup();
    entries.concat()
}
