use crate::catalogue::model::RetiredRule;

fn build_retired_rule(id: &'static str, replacement: &'static str) -> RetiredRule {
    RetiredRule {
        id,
        replacement: Some(replacement),
    }
}

fn build_unreplaced_rule(id: &'static str) -> RetiredRule {
    RetiredRule {
        id,
        replacement: None,
    }
}

fn list_replaced_retired_rules() -> Vec<RetiredRule> {
    vec![
        build_retired_rule("ActualFileSuffix", "PlatformFileSuffix"),
        build_retired_rule("CallbackFlowShape", "CallbackBridgeShape"),
        build_retired_rule("ClockSystemOutsideDi", "SystemClockOutsideDi"),
        build_retired_rule("CompanionFactoryFunction", "AssociatedFactoryFunction"),
        build_retired_rule("ConstantOutsideCompanion", "ConstantOutsideImpl"),
        build_retired_rule("DataClassContainsFunctions", "ModelContainsFunctions"),
        build_retired_rule("DataClassDefaultValue", "StructDefaultValue"),
        build_retired_rule("DataClassShouldBeImmutable", "ModelShouldBeImmutable"),
        build_retired_rule("GlobalCoroutineUsage", "DetachedTask"),
        build_retired_rule("ImpureUpdateLambda", "ImpureUpdateClosure"),
        build_retired_rule("KDocHtmlTag", "RustdocHtmlTag"),
        build_retired_rule("LocalOrInnerClass", "LocalItem"),
        build_retired_rule("NamespaceObject", "NamespaceType"),
        build_retired_rule("RedundantVisibilityModifier", "VisibilityTier"),
        build_retired_rule("RolelessClassName", "RolelessTypeName"),
        build_retired_rule("RunBlockingInTest", "BlockOnInTest"),
        build_retired_rule("RunBlockingOutsideBoundary", "BlockOnOutsideBoundary"),
        build_retired_rule("SealedFamilyFile", "EnumFamilyFile"),
        build_retired_rule("StateFlowTimeout", "WatchTimeout"),
    ]
}

fn list_unreplaced_retired_rules() -> Vec<RetiredRule> {
    vec![
        build_unreplaced_rule("BooleanOperatorWrapping"),
        build_unreplaced_rule("CalleeBeforeCaller"),
        build_unreplaced_rule("ClosureParameterName"),
        build_unreplaced_rule("ClosureSingleIfGuard"),
        build_unreplaced_rule("ExplicitItName"),
        build_unreplaced_rule("FunctionSingleIfGuard"),
        build_unreplaced_rule("FunctionVerb"),
        build_unreplaced_rule("ImplicitItParameter"),
        build_unreplaced_rule("InitializerOnDeclarationLine"),
        build_unreplaced_rule("KDocFiller"),
        build_unreplaced_rule("LambdaSingleIfGuard"),
        build_unreplaced_rule("NestedDataClass"),
        build_unreplaced_rule("NestedDataStruct"),
        build_unreplaced_rule("NestedEnum"),
        build_unreplaced_rule("OperatorBeforeTrailingCall"),
        build_unreplaced_rule("PluginImplUnit"),
        build_unreplaced_rule("PluralPackageName"),
        build_unreplaced_rule("ReassignedLocal"),
        build_unreplaced_rule("RustdocFiller"),
        build_unreplaced_rule("ShellAutomation"),
        build_unreplaced_rule("SingleUsePrivateFunction"),
        build_unreplaced_rule("TrivialClosurePath"),
        build_unreplaced_rule("TrivialLambdaReference"),
        build_unreplaced_rule("TypeAliasOnOneLine"),
        build_unreplaced_rule("UnitReadme"),
        build_unreplaced_rule("UtilFunctionAsExtension"),
        build_unreplaced_rule("XtaskAlias"),
    ]
}

pub(crate) fn list_retired_rules() -> Vec<RetiredRule> {
    let mut rules = list_replaced_retired_rules();
    rules.extend(list_unreplaced_retired_rules());
    rules
}
