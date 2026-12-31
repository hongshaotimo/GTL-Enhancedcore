package com.gtl.enhancedcore.common.integration;

import net.minecraftforge.fml.ModList;

/** Exact upstream versions whose malformed builder calls were checked against the packaged bytecode. */
public final class LegacyRecipeInputs {
    public static final boolean GTCEU_144 = matches("gtceu", "1.4.4");
    // MachineRecipe, AlloySmelter and source registration are byte-identical in fix1 and fix2.
    // Keep this list exact so a later upstream correction can take effect.
    public static final boolean CORE_1234 = matches("gtlcore", "1.2.3.4")
            || matches("gtlcore", "1.2.3.4-fix1") || matches("gtlcore", "1.2.3.4-fix2");

    private LegacyRecipeInputs() {}

    private static boolean matches(String id, String version) {
        return ModList.get().getModContainerById(id)
                .map(mod -> version.equals(mod.getModInfo().getVersion().toString())).orElse(false);
    }
}
