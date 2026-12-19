package com.gtl.enhancedcore.client;

import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.mixin.mc.client.KeyClickAccessor;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;

/** Repair a lost perspective click only; vanilla still cycles the camera and updates rendering. */
@Mod.EventBusSubscriber(modid = GTLEnhancedcore.MOD_ID, value = Dist.CLIENT)
public final class PerspectiveInput {
    private static CameraType before;
    private static InputConstants.Key pressed;
    private PerspectiveInput() {}

    private static boolean inGame(Minecraft mc) {
        return mc.player != null && mc.screen == null && mc.getOverlay() == null;
    }

    @SubscribeEvent
    public static void key(InputEvent.Key event) {
        if (event.getAction() != GLFW.GLFW_PRESS) return;
        var mc = Minecraft.getInstance();
        if (!inGame(mc) || !mc.options.keyTogglePerspective.matches(event.getKey(), event.getScanCode())) return;
        var key = InputConstants.getKey(event.getKey(), event.getScanCode());
        if (!mc.options.keyTogglePerspective.isActiveAndMatches(key)
                || InputConstants.isKeyDown(mc.getWindow().getWindow(), GLFW.GLFW_KEY_F3)) return;
        pressed = key;
        before = mc.options.getCameraType();
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.START || pressed == null) return;
        var key = pressed;
        pressed = null;
        var mc = Minecraft.getInstance();
        if (!inGame(mc) || mc.options.getCameraType() != before || !mc.options.keyTogglePerspective.getKey().equals(key)) return;
        var mapping = (KeyClickAccessor) mc.options.keyTogglePerspective;
        if (mapping.enhancedcore$pendingClicks() == 0) mapping.enhancedcore$pendingClicks(1);
    }
}
