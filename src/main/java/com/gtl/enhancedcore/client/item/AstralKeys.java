package com.gtl.enhancedcore.client.item;

import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.common.item.AstralFlightNetwork;
import com.gtl.enhancedcore.common.item.AstralWings;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.client.settings.KeyConflictContext;
import net.minecraftforge.client.settings.KeyModifier;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;

@Mod.EventBusSubscriber(modid = GTLEnhancedcore.MOD_ID, value = Dist.CLIENT)
public final class AstralKeys {
    private static final String CATEGORY = "key.categories.gtl_enhancedcore.astral";
    private static final KeyMapping SPEED = new KeyMapping("key.gtl_enhancedcore.astral_speed",
            KeyConflictContext.IN_GAME, InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_X, CATEGORY);
    private static final KeyMapping RESET_SPEED = new KeyMapping("key.gtl_enhancedcore.astral_speed_reset",
            KeyConflictContext.IN_GAME, KeyModifier.SHIFT, InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_X, CATEGORY);
    private static final KeyMapping VISION = new KeyMapping("key.gtl_enhancedcore.astral_vision",
            KeyConflictContext.IN_GAME, InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_Z, CATEGORY);

    private AstralKeys() {}

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft client = Minecraft.getInstance();
        boolean canUse = client.screen == null && client.player != null && client.player.isAlive()
                && !client.player.isSpectator() && AstralWings.isEquipped(client.player);
        if (consume(RESET_SPEED) && canUse) AstralFlightNetwork.requestSpeedReset();
        if (consume(SPEED) && canUse) AstralFlightNetwork.requestSpeedCycle();
        if (consume(VISION) && canUse) AstralFlightNetwork.requestVisionToggle();
    }

    private static boolean consume(KeyMapping key) {
        if (!key.consumeClick()) return false;
        while (key.consumeClick()) {
            // At most one request per key per client tick.
        }
        return true;
    }

    @Mod.EventBusSubscriber(modid = GTLEnhancedcore.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
    public static final class Registration {
        @SubscribeEvent
        public static void register(RegisterKeyMappingsEvent event) {
            event.register(SPEED);
            event.register(RESET_SPEED);
            event.register(VISION);
        }
    }
}
