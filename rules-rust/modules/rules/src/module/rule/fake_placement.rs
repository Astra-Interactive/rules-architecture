use crate::check::api::Rule;
use crate::check::model::{Anchor, Finding, Location, RuleContext, RuleFinding, RuleId};
use crate::check::util::{build_node_finding, format_module_path};
use crate::module::util::{
    build_shape_item_finding, build_shape_module_finding, find_kind_name, item_concept,
    owns_implementation,
};
use crate::source::model::{CrateIndex, IndexedItem, IndexedModule, SourceTree};
use crate::workspace::model::TomlValue;
use std::collections::BTreeSet;
use syn::Visibility;

pub(crate) struct FakePlacement;

impl FakePlacement {
    fn check_fake(
        context: &RuleContext,
        ordinal: usize,
        identity: usize,
        item: &IndexedItem,
    ) -> Option<RuleFinding> {
        let index = &context.indexes[ordinal];
        let syn::Item::Struct(value) = &item.syntax else {
            return None;
        };
        if !item.name.starts_with("Fake") {
            return None;
        }
        let tree = index.modules[item.module].tree;
        let in_fake = find_kind_name(context, ordinal, item.module) == "fake";
        let correct_visibility = match tree {
            SourceTree::Fixture => matches!(value.vis, Visibility::Public(_)),
            SourceTree::Test => {
                matches!(&value.vis, Visibility::Restricted(restricted) if restricted.in_token.is_none() && restricted.path.is_ident("crate"))
            }
            _ => false,
        };
        let concept = item_concept(context, ordinal, item.module);
        let wrong_concept = index
            .implementations
            .iter()
            .filter(|implementation| owns_implementation(index, identity, implementation))
            .any(|implementation| {
                let Some((path, _)) = &implementation.syntax.trait_ else {
                    return false;
                };
                context
                    .resolve_workspace_path(ordinal, implementation.module, path)
                    .iter()
                    .any(|target| {
                        let Some(contract) = target
                            .path
                            .item
                            .map(|identity| &context.indexes[target.index].items[identity])
                        else {
                            return false;
                        };
                        matches!(contract.syntax, syn::Item::Trait(_))
                            && target.path.cfg.and(&implementation.cfg).is_satisfiable()
                            && (concept != item_concept(context, target.index, contract.module)
                                || target.index != ordinal)
                    })
            });
        let duplicate = index.items.iter().any(|other| {
            let other_tree = index.modules[other.module].tree;
            item.name == other.name
                && concept == item_concept(context, ordinal, other.module)
                && matches!(
                    (tree, other_tree),
                    (SourceTree::Test, SourceTree::Fixture)
                        | (SourceTree::Fixture, SourceTree::Test)
                )
                && item.cfg.and(&other.cfg).is_satisfiable()
        });
        (!in_fake || !correct_visibility || wrong_concept || duplicate).then(|| build_shape_item_finding(index, item, "FakePlacement", "A fake lives once in its trait's concept/fake tree, pub(crate) in test or pub in fixture (package-layout.rs.md, Tests)"))
    }

    fn check_fake_file(
        context: &RuleContext,
        ordinal: usize,
        module: &IndexedModule,
    ) -> Option<RuleFinding> {
        let index = &context.indexes[ordinal];
        let is_double_tree = matches!(module.tree, SourceTree::Test | SourceTree::Fixture);
        if !is_double_tree
            || !module.is_file_module
            || find_kind_name(context, ordinal, module.id) != "fake"
        {
            return None;
        }
        let declares_fake = index.items.iter().any(|item| {
            item.module == module.id
                && matches!(item.syntax, syn::Item::Struct(_) | syn::Item::Enum(_))
                && item.name.starts_with("Fake")
        });
        if declares_fake {
            return None;
        }
        build_shape_module_finding(
            context,
            ordinal,
            module.id,
            "FakePlacement",
            "A file of the fake kind declares a Fake type: a double under another name is renamed, or, when it only stores values, is an InMemory type in memory (package-layout.rs.md, Tests)",
        )
    }

    fn feature_finding(context: &RuleContext, crate_name: &str) -> Option<RuleFinding> {
        let member = context
            .workspace
            .members
            .iter()
            .find(|member| member.name == crate_name)?;
        let feature = member.manifest.root.find(&["features", "fake"]);
        let fixture = context
            .indexes
            .iter()
            .filter(|index| index.crate_name == crate_name)
            .any(|index| {
                index
                    .modules
                    .iter()
                    .any(|module| module.tree == SourceTree::Fixture)
            });
        let valid_feature =
            feature.is_some_and(|value| value.as_array().is_some_and(<[TomlValue]>::is_empty));
        let mismatch = (fixture && !valid_feature) || (!fixture && feature.is_some());
        mismatch.then(|| RuleFinding {
            finding: Finding { rule_id: RuleId("FakePlacement".to_owned()), location: Location { path: member.manifest.path.clone(), line: feature.map(|feature| feature.line) }, subject: format!("{crate_name} features.fake"), message: "The fixture block and an empty fake = [] feature must be declared together (package-layout.rs.md, Tests)".to_owned() },
            anchor: Anchor::Crate(member.name.clone()),
        })
    }

    fn find_block_path(index: &CrateIndex, mut module: usize) -> &[String] {
        while index.modules[module].is_file_module {
            let Some(parent) = index.modules[module].parent else {
                break;
            };
            module = parent;
        }
        &index.modules[module].module.path
    }

    fn check_production_paths(context: &RuleContext) -> Vec<RuleFinding> {
        let mut seen = BTreeSet::new();
        context
            .name_index()
            .uses
            .iter()
            .filter(|usage| !usage.is_test)
            .filter_map(|usage| {
                let target = &context.indexes[usage.target_index];
                let item = &target.items[usage.target_item];
                let is_fixture = target.modules[item.module].tree == SourceTree::Fixture;
                let is_foreign =
                    target.crate_name != context.indexes[usage.source_index].crate_name;
                (is_fixture && is_foreign && seen.insert((usage.file.clone(), usage.span))).then(
                    || {
                        let block = Self::find_block_path(target, item.module);
                        build_node_finding(
                            "FakePlacement",
                            &usage.file,
                            usage.anchor,
                            format!("{}::{}", format_module_path(&target.crate_name, block), item.name),
                            "A path into the fixture tree of another crate is reached from tests only: a test, a fixture tree or tests/it names it, production code never does (package-layout.rs.md, Tests)".to_owned(),
                        )
                    },
                )
            })
            .collect()
    }

    fn reaches_fake(manifest: &TomlValue, start: &str) -> bool {
        let mut pending = vec![start.to_owned()];
        let mut visited = std::collections::BTreeSet::new();
        while let Some(feature) = pending.pop() {
            if !visited.insert(feature.clone()) {
                continue;
            }
            let entries = manifest
                .find(&["features", &feature])
                .and_then(TomlValue::as_array)
                .unwrap_or_default();
            let names: Vec<String> = entries
                .iter()
                .filter_map(TomlValue::as_str)
                .filter(|entry| !entry.contains('/') && !entry.starts_with("dep:"))
                .map(str::to_owned)
                .collect();
            if names.iter().any(|name| name == "fake") {
                return true;
            }
            pending.extend(names);
        }
        false
    }

    fn build_default_finding(context: &RuleContext, crate_name: &str) -> Option<RuleFinding> {
        let member = context
            .workspace
            .members
            .iter()
            .find(|member| member.name == crate_name)?;
        let default = member.manifest.root.find(&["features", "default"])?;
        let enables_fake = Self::reaches_fake(&member.manifest.root, "default");
        enables_fake.then(|| RuleFinding {
            finding: Finding {
                rule_id: RuleId("FakePlacement".to_owned()),
                location: Location {
                    path: member.manifest.path.clone(),
                    line: Some(default.line),
                },
                subject: format!("{crate_name} features.default"),
                message: "A default feature must not enable fake: a release build compiles no fixture tree (package-layout.rs.md, Tests)".to_owned(),
            },
            anchor: Anchor::Crate(member.name.clone()),
        })
    }
}

impl Rule for FakePlacement {
    fn check(&self, context: &RuleContext) -> Vec<RuleFinding> {
        let mut findings: Vec<RuleFinding> = context.workspace.members.iter().filter(|member| {
            member.directory.rsplit('/').next() == Some("fake")
                || member.name.rsplit('-').next() == Some("fake")
        }).map(|member| RuleFinding {
            finding: Finding {
                rule_id: RuleId("FakePlacement".to_owned()),
                location: Location { path: member.manifest.path.clone(), line: None },
                subject: member.name.clone(),
                message: "shared fakes belong to the owning crate's fixture tree behind its fake feature, never a separate crate (package-layout.rs.md, Tests)".to_owned(),
            },
            anchor: Anchor::Crate(member.name.clone()),
        }).collect();
        for (ordinal, index) in context.indexes.iter().enumerate() {
            findings.extend(
                index
                    .items
                    .iter()
                    .enumerate()
                    .filter_map(|(identity, item)| {
                        Self::check_fake(context, ordinal, identity, item)
                    }),
            );
            findings.extend(
                index
                    .modules
                    .iter()
                    .filter_map(|module| Self::check_fake_file(context, ordinal, module)),
            );
            findings.extend(index.modules.iter().filter(|module| module.tree == SourceTree::Src && !module.is_file_module && module.module.path.last().is_some_and(|name| name == "fake")).filter_map(|module| build_shape_module_finding(context, ordinal, module.id, "FakePlacement", "The fake kind exists only in test or fixture trees (package-layout.rs.md, Tests)")));
        }
        findings.extend(Self::check_production_paths(context));
        findings.extend(
            context
                .workspace
                .members
                .iter()
                .filter_map(|member| Self::feature_finding(context, &member.name)),
        );
        findings.extend(
            context
                .workspace
                .members
                .iter()
                .filter_map(|member| Self::build_default_finding(context, &member.name)),
        );
        findings
    }
}
