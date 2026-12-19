package com.gtl.enhancedcore.common.machine;

import com.gtladd.gtladditions.api.machine.feature.TierCost;
import java.util.List;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;

/** The actual assembly-line inputs of the displaced controllers, not copies of those controllers. */
public final class NanoForgeUpgradeCost {
    private static final List<TierCost> SECOND=List.of(
            item("gtceu:uev_machine_hull",16),item("gtceu:neutronium_nanoswarm",16),
            item("kubejs:draconic_core",16),item("gtceu:uev_robot_arm",16),
            item("gtceu:uev_conveyor_module",16),item("gtceu:uev_electric_motor",32),
            tag("gtceu:circuits/uev",16),item("gtceu:mithril_octal_wire",16));
    private static final List<TierCost> THIRD=List.of(
            item("gtceu:uxv_machine_hull",16),item("gtceu:draconium_nanoswarm",16),
            item("kubejs:awakened_core",16),item("gtceu:uxv_robot_arm",16),
            item("gtceu:uxv_conveyor_module",16),item("gtceu:uxv_electric_motor",32),
            tag("gtceu:circuits/uxv",16),item("gtceu:taranium_octal_wire",16),
            item("kubejs:wyvern_energy_core",1),item("gtceu:double_celestialtungsten_plate",16));
    private static final List<TierCost> TERMINAL=List.of(
            item("gtceu:opv_buffer",16),item("gtceu:cosmicneutronium_nanoswarm",16),
            item("gtceu:suprachronal_assembly_line",16),item("gtlcore:component_assembly_line_casing_opv",8),
            tag("gtceu:circuits/opv",32),item("gtceu:cosmicneutronium_plate",16));

    private NanoForgeUpgradeCost() {}
    private static ResourceLocation id(String name) { return new ResourceLocation(name); }
    private static TierCost item(String name,long count) { return TierCost.Companion.of(name,count); }
    private static TierCost tag(String name,long count) { return TierCost.Companion.of(TagKey.create(Registries.ITEM,id(name)),count); }
    public static List<TierCost> items(int tier) {
        return switch(tier) { case 2 -> SECOND; case 3 -> THIRD; case 4 -> TERMINAL; default -> List.of(); };
    }
}
