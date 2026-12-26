package com.gtl.enhancedcore.common.structure;

import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.common.throne.ThronePlan;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

/** The receipt belongs to the drop, never to the stack a player will carry, place or throw. */
@Mod.EventBusSubscriber(modid = GTLEnhancedcore.MOD_ID)
public final class ThroneReward {
    private static final String PREFIX = GTLEnhancedcore.MOD_ID + ":fa1/";
    private static final ResourceLocation CHEST = new ResourceLocation(ThronePlan.REWARD);

    private ThroneReward() {}

    static void mark(ItemEntity drop) {
        // Entity tags survive saves. Binding the marker to the mint UUID excludes copied drops.
        drop.addTag(PREFIX + drop.getStringUUID());
    }

    public static boolean marked(ItemEntity drop) {
        return !drop.getTags().isEmpty() && drop.getTags().contains(PREFIX + drop.getStringUUID());
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void pickedUp(PlayerEvent.ItemPickupEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || player instanceof FakePlayer ||
                !player.isAlive() || player.isSpectator() || event.getStack().isEmpty()) return;
        var drop = event.getOriginalEntity();
        if (drop.level() != player.level() || !marked(drop) ||
                !CHEST.equals(ForgeRegistries.ITEMS.getKey(event.getStack().getItem()))) return;
        // The Forge post event contains the accepted stack. The original stack can already be empty.
        if (drop.removeTag(PREFIX + drop.getStringUUID())) ThroneNet.play(player, drop.getUUID());
    }
}
