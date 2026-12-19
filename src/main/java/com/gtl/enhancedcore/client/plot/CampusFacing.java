package com.gtl.enhancedcore.client.plot;

import net.minecraft.network.chat.Component;

/** One description for the map and the matching in-world marker, including rotated module tops. */
public final class CampusFacing {
    private static final String PREFIX = "gtl_enhancedcore.campus.facing.";

    private CampusFacing() {}

    public static Component label(String front, String up) {
        Component direction = Component.translatable(PREFIX + front);
        return up.isEmpty() || "up".equals(up)
                ? Component.translatable(PREFIX + "front", direction)
                : Component.translatable(PREFIX + "axes", direction, Component.translatable(PREFIX + up));
    }
}
