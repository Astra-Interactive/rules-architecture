use crate::catalogue::util::{find_catalogue_entry, find_retired_rule, list_retired_rules};
use crate::check::di::RuleModule;
use std::collections::BTreeSet;
use std::sync::Arc;

const NEWLY_RETIRED_RULES: [&str; 20] = [
    "SingleUsePrivateFunction",
    "TrivialClosurePath",
    "ReassignedLocal",
    "CalleeBeforeCaller",
    "FunctionVerb",
    "BooleanOperatorWrapping",
    "TypeAliasOnOneLine",
    "InitializerOnDeclarationLine",
    "ClosureSingleIfGuard",
    "FunctionSingleIfGuard",
    "OperatorBeforeTrailingCall",
    "ClosureParameterName",
    "ExplicitItName",
    "UnitReadme",
    "NestedDataStruct",
    "NestedEnum",
    "PluralPackageName",
    "UtilFunctionAsExtension",
    "PluginImplUnit",
    "RustdocFiller",
];

const UNREPLACED_RETIRED_CHAIN: [&str; 5] = [
    "ImplicitItParameter",
    "KDocFiller",
    "LambdaSingleIfGuard",
    "NestedDataClass",
    "TrivialLambdaReference",
];

#[test]
fn given_concept_rule_modules_when_composed_then_all_rules_have_unique_registration_ids() {
    let module = RuleModule::new();
    let ids = module.active_rule_ids();
    assert_eq!(ids.len(), 120);
    assert_eq!(ids.iter().copied().collect::<BTreeSet<_>>().len(), 120);
    assert!(ids.iter().all(|id| find_catalogue_entry(id).is_some()));
    assert!(ids.contains(&"UtilComplexity"));
    assert_eq!(module.rules().len(), ids.len());
}

#[test]
fn given_retired_rules_when_composed_then_none_run_and_all_are_recorded_as_retired() {
    let module = RuleModule::new();
    let ids = module.active_rule_ids();
    for retired in ["XtaskAlias", "ShellAutomation"]
        .into_iter()
        .chain(NEWLY_RETIRED_RULES)
        .chain(UNREPLACED_RETIRED_CHAIN)
    {
        assert!(!ids.contains(&retired), "{retired} still runs");
        assert!(
            find_catalogue_entry(retired).is_none(),
            "{retired} is still in the catalogue"
        );
        let entry =
            find_retired_rule(retired).unwrap_or_else(|| panic!("{retired} is not a retired id"));
        assert_eq!(
            None, entry.replacement,
            "{retired} must have no replacement"
        );
    }
}

#[test]
fn given_all_retired_rules_when_validated_then_every_replacement_exists_in_catalogue_and_no_id_is_active()
 {
    for rule in list_retired_rules() {
        assert!(
            find_catalogue_entry(rule.id).is_none(),
            "retired rule `{}` is still active in catalogue",
            rule.id
        );
        if let Some(replacement) = rule.replacement {
            assert!(
                find_catalogue_entry(replacement).is_some(),
                "retired rule `{}` points to missing replacement `{replacement}`",
                rule.id
            );
        }
    }
}

#[test]
fn given_constructed_rule_modules_when_services_are_requested_twice_then_the_instances_are_shared()
{
    let module = RuleModule::new();
    let first = module.rules();
    let second = module.rules();
    assert!(
        first
            .iter()
            .zip(&second)
            .all(|(first, second)| Arc::ptr_eq(first, second))
    );
}
