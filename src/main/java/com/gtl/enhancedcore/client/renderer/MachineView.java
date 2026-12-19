package com.gtl.enhancedcore.client.renderer;

import com.gtl.enhancedcore.common.structure.MachineViewRange;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.client.event.RenderLevelStageEvent;

/** The same world-space envelope is used with and without a locally tracked controller. */
public final class MachineView {
    private MachineView() {}

    public static int controllerDistance(int overhang) {
        var mc = Minecraft.getInstance();
        if (mc == null || mc.options == null) return 1024; // renderer bootstrap, not a live camera
        return MachineViewRange.controllerDistance(mc.options.getEffectiveRenderDistance(),
                mc.level == null ? 384 : mc.level.getHeight(), overhang);
    }

    static boolean visible(RenderLevelStageEvent event, AABB bounds) {
        var eye = event.getCamera().getPosition();
        return MachineViewRange.intersects(Minecraft.getInstance().options.getEffectiveRenderDistance(),
                eye.x, eye.z, bounds.minX, bounds.minZ, bounds.maxX, bounds.maxZ)
                && event.getFrustum().isVisible(bounds);
    }
}
