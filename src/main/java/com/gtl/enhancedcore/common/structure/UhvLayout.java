package com.gtl.enhancedcore.common.structure;

import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gtl.enhancedcore.common.config.MachineOverrideConfig;
import com.gtl.enhancedcore.common.machine.FactoryPresentation;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine;
import com.gtl.enhancedcore.mixin.gtceu.BlockPatternAccessor;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.AABB;

import java.util.HashMap;
import java.util.Map;

/** Explicit anchor contract for art that depends on the layout of one particular blueprint. */
public enum UhvLayout {
    CRYSTAL("crystalline_infinity",105,105,105,75,29,80,1),
    FOCUS("dimensional_focus_engraving_array",109,109,109,54,76,88,1),
    EXTRACTOR("mega_extractor",97,97,61,48,25,60,1),
    SEPARATOR("holy_separator",113,105,53,56,22,39,2),
    BIOSPHERE("biosphere_iii",76,29,72,40,2,24,2),
    PYROLYSE("large_pyrolyse_oven",11,9,5,5,1,4,2),
    FISHING("fishing_ground",11,6,11,5,1,10,1),
    DECAY("decay_hastener",15,9,19,7,1,17,2),
    LANTHANIDE("lanthanide_refining_hub",57,47,71,28,7,69,2);

    private static final Map<ResourceLocation, UhvLayout> IDS = new HashMap<>();
    static {
        for (var layout : values()) {
            String owner = layout == BIOSPHERE ? "gtladditions"
                    : layout == LANTHANIDE ? "gtl_enhancedcore" : "gtceu";
            IDS.put(new ResourceLocation(owner, layout.name), layout);
        }
    }

    public final String name;
    final int w, h, d, x, y, z;
    public final AABB envelope;

    UhvLayout(String name, int w, int h, int d, int x, int y, int z, int reach) {
        this.name = name;
        this.w = w;
        this.h = h;
        this.d = d;
        this.x = x;
        this.y = y;
        this.z = z;
        envelope = new AABB(-x, -y, -z, w-1-x, h-1-y, d-1-z).inflate(reach);
    }

    public static UhvLayout get(ResourceLocation id) { return IDS.get(id); }

    public static UhvLayout active(MultiblockControllerMachine machine) {
        var definition = machine.getDefinition();
        var layout = get(definition.getId());
        if (layout == null) return null;
        // The host deliberately retains ADD's own factory, lookup grid and source attribution.
        if (layout == BIOSPHERE)
            return MachineOverrideConfig.current().replaceOriginalStructures() ? layout : null;
        // Native Enhancedcore layout is not governed by the external GTCEu replacement switch.
        if (layout == LANTHANIDE) return layout.matches(machine) ? layout : null;
        return StructurePatterns.usesReplacement(definition) ? layout : null;
    }

    public boolean matches(MultiblockControllerMachine machine) {
        var access = (BlockPatternAccessor) machine.getPattern();
        if (access == null) return false;
        var c = access.enhanced$getCenterOffset();
        var g = access.gtlEnhancedcore$getBlockMatches();
        return g.length == d && g[0].length == h && g[0][0].length == w
                && c[0] == x && c[1] == y && c[2] == z;
    }

    public boolean moving(WorkableMultiblockMachine machine) {
        if (this == DECAY)
            return FactoryPresentation.fourthBatchWorking(machine, machine.getLevel().getGameTime(), 10);
        var logic = machine.getRecipeLogic();
        return logic != null && logic.isWorkingEnabled() && logic.isWorking() && !logic.isWaiting();
    }

    public static double seconds(WorkableMultiblockMachine machine, float partial) {
        return (machine.getLevel().getGameTime() + (machine.getPos().asLong() & 31L) + partial) / 20.0;
    }
}
