package com.gtl.enhancedcore.audit;

import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.registries.ForgeRegistries;

/** The two official ADD variants have the same progression, but mutually exclusive hub IDs. */
final class AddHubFixture {
    private static final String MAIN = "light_hunter_space_station";
    private static final String SUBSPACE = "subspace_corridor_nexus_industrial_array";
    // Preview lists are static and may be initialized before the item registry is complete.
    static final String ID = "gtladditions:" + (AddHubFixture.class.getClassLoader().getResource(
            "com/gtladd/gtladditions/common/machine/multiblock/controller/LightHunterSpaceStation.class") != null
            ? MAIN : SUBSPACE);

    private AddHubFixture() {}

    static String registeredPath() {
        boolean main = ForgeRegistries.ITEMS.containsKey(new ResourceLocation("gtladditions", MAIN));
        boolean subspace = ForgeRegistries.ITEMS.containsKey(new ResourceLocation("gtladditions", SUBSPACE));
        if (main == subspace) throw new AssertionError("Expected exactly one ADD hub: main=" + main + " subspace=" + subspace);
        String path = main ? MAIN : SUBSPACE;
        if (!ID.equals("gtladditions:" + path)) throw new AssertionError("ADD preview does not match registered hub: " + path);
        return path;
    }
}
