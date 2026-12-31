package com.gtl.enhancedcore.common.config;

import java.util.Set;
/** JDK-only: Mixin initializes this before game classloading.
 * Returns -1 to preserve the established policy, 0/1 for narrowly reviewed overrides. */
public final class ForeignStructureMixinBoundary {
    private static final String BASE="com.gtl.enhancedcore.mixin.";
    private static final Set<String> REPLACEMENT_FAMILIES=Set.of(
        "iop","bsl","lic","acv","pcp","dh","eic2","mabs","cd","sbs","aal","se","cal","cri","hs","fef","dfe",
        "avd","mdi","mcn","ct","mex","sal","mpr","mwm","pcb","tta","elp","syf","aio","are","aec","icv","asc","mfh",
        "coal","lcp","lgc","wfc","asl");
    // The listed family namespaces contain only the reviewed per-machine geometry, preview,
    // contact and accompanying paid-presentation hooks. Not enhancement or own-namespace families.
    private static final Set<String> STRUCTURE_ONLY=Set.of(
        "gtceu.client.StellarForgeRendererMixin", "gtceu.Dt3MachineSupplierMixin",
        "gtlcore.Dt3RecipeRegistrationMixin", "gtceu.Dt3RecipeMountMixin", "gtceu.Dt3RecipeRoutingMixin",
        "gtlcore.Dt3UltimateTerminalMixin", "gtlcore.Dt3AdvancedTerminalMixin",
        "gtlcore.NeutronY1EnergyMixin","gtladditions.Elevator22ModulePreviewMixin",
        "gtladditions.client.Elevator22CableMixin");
    // Shared infrastructure must remain installed for our own registered structures.
    // Their native/foreign entry points additionally enforce the structure boundary at runtime.
    private static final Set<String> SHARED=Set.of(
        "gtceu.DraconicVolumeLifecycleMixin",
        "gtceu.client.UhvMachineBoundsMixin","gtceu.client.UhvMachineRegistrationMixin",
        "gtceu.client.UhvMachineTesrMixin","gtceu.FactoryPresentationControllerMixin",
        "gtceu.FactoryPresentationRecipeMixin");
    private ForeignStructureMixinBoundary(){}
    public static int decision(MachineOverrideConfig.Settings settings,String mixinClassName){
        String name=mixinClassName.startsWith(BASE)?mixinClassName.substring(BASE.length()):mixinClassName;
        if(SHARED.contains(name))return 1;
        int dot=name.indexOf('.');
        if(STRUCTURE_ONLY.contains(name)||dot>0&&REPLACEMENT_FAMILIES.contains(name.substring(0,dot)))
            return settings.replaceOriginalStructures()?1:0;
        return -1;
    }
}
