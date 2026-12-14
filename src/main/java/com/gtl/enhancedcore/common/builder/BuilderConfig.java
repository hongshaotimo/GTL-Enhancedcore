package com.gtl.enhancedcore.common.builder;

import net.minecraftforge.common.ForgeConfigSpec;

final class BuilderConfig {
    static final ForgeConfigSpec SPEC;
    static final ForgeConfigSpec.IntValue RADAR, LIFT, HOLD, DELIVERY, PER_TICK, PLACEMENTS, CAPACITY, INTERVAL;

    static {
        var b = new ForgeConfigSpec.Builder();
        RADAR = b.comment("Minimum scan duration shown in the builder menu (ticks).").defineInRange("scan_ticks", 75, 40, 600);
        LIFT = b.comment("Time for each block to rise to the array.").defineInRange("summon_ticks", 66, 40, 600);
        HOLD = b.comment("Opening formation hold before continuous delivery.").defineInRange("array_ticks", 94, 40, 1200);
        DELIVERY = b.comment("Base flight time from the array to a target; long flights get extra time.").defineInRange("delivery_ticks", 72, 40, 600);
        PER_TICK = b.comment("Base departures per group for small jobs; larger jobs scale to the placement budget.").defineInRange("blocks_per_tick", 3, 1, 16);
        PLACEMENTS = b.comment("Maximum actual placements per tick; a server time budget may yield earlier.")
                .defineInRange("placements_per_tick", 512, 1, 2048);
        CAPACITY = b.comment("Maximum number of real outstanding targets per builder.")
                .defineInRange("real_target_window", BuilderWire.MAX_WINDOW, 1, BuilderWire.MAX_WINDOW);
        INTERVAL = b.comment("Spacing between groups of visible departures.").defineInRange("group_interval_ticks", 5, 1, 40);
        SPEC = b.build();
    }

    private BuilderConfig() {}
}
