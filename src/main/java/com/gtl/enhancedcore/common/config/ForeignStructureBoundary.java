package com.gtl.enhancedcore.common.config;

import com.gregtechceu.gtceu.api.machine.MetaMachine;
import net.minecraft.resources.ResourceLocation;
import java.util.Set;
/** Foreign geometry may be replaced only after an affirmative startup setting.
 * The namespace, not a model filename or an enhanced recipe, distinguishes own machines. */
public final class ForeignStructureBoundary {
    private static final String ROOT="/data/gtl_enhancedcore/structures/";
    // Audited own, non-gtl entries in the hollow review manifest. Explicit resolve(source,false)
    // still means raw data; only the automatic resolver keeps the own structure's normal policy.
    private static final Set<String> OWN_HOLLOW=Set.of(
      "bxjljzstructure","dragonfieldproliferationcorestructure","extreme_reactor",
      "hadron_catalytic_refinery","hydrothermal_leaching_complex","integrated_universal_factory",
      "plasma_machine_tool","qdys","quantum_mass_spectrum_array","star_core_stripper",
      "stellarconfinementfusionreactorstructure","superconducting_fusion_assembler","weather_anchor");
    private ForeignStructureBoundary(){}
    public static boolean allow(ResourceLocation id){
        return MachineOverrideConfig.current().replaceOriginalStructures()||id!=null&&"gtl_enhancedcore".equals(id.getNamespace());
    }
    public static boolean allowMachine(MetaMachine m){return m!=null&&allow(m.getDefinition().getId());}
    public static boolean ownHollow(String source){
        if(source==null||!source.startsWith(ROOT)||!source.endsWith(".pattern.gz"))return false;
        String name=source.substring(ROOT.length(),source.length()-".pattern.gz".length());
        return OWN_HOLLOW.contains(name);
    }
}
