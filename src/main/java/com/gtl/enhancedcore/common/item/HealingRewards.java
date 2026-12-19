package com.gtl.enhancedcore.common.item;

import com.gtl.enhancedcore.GTLEnhancedcore;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Counts actual health gained, including fractional hearts. Respawning is not healing. */
@Mod.EventBusSubscriber(modid = GTLEnhancedcore.MOD_ID)
public final class HealingRewards {
    private static final String KEY = "gtl_enhancedcore.healing";
    private static final int STEEL_PER_TICK = 256;
    private static final ResourceLocation STEEL = new ResourceLocation("gtceu:steel_ingot");
    private record Reward(int health, ResourceLocation item, int count) {
        Reward(int health, String id, int count) { this(health, new ResourceLocation(id), count); }
    }
    private static final Reward[] REWARDS = {
            new Reward(20, "gtceu:gold_credit", 10), new Reward(200, "gtceu:ancient_gold_coin", 128),
            new Reward(2000, "gtladditions:super_parallel_hatch", 5), new Reward(20000, "gtladditions:astral_array", 64),
            new Reward(200000, "expatternprovider:fishbig", 1)
    };

    private HealingRewards() {}

    private static CompoundTag child(CompoundTag parent, String name) {
        if (!parent.contains(name, CompoundTag.TAG_COMPOUND)) parent.put(name, new CompoundTag());
        return parent.getCompound(name);
    }

    @SubscribeEvent public static void respawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) player.getPersistentData().remove(KEY);
    }

    @SubscribeEvent public static void tick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer player)
                || player instanceof FakePlayer || !player.isAlive()) return;
        float current = player.getHealth();
        if (!Float.isFinite(current)) return;
        var tag = player.getPersistentData();
        var persisted = tag.contains(Player.PERSISTED_NBT_TAG, CompoundTag.TAG_COMPOUND)
                ? tag.getCompound(Player.PERSISTED_NBT_TAG) : null;
        var progress = persisted != null && persisted.contains(KEY, CompoundTag.TAG_COMPOUND)
                ? persisted.getCompound(KEY) : null;
        long pending = progress == null ? 0 : Math.max(0L, progress.getLong("pendingSteel"));
        float last = tag.contains(KEY) ? tag.getFloat(KEY) : current;
        if (last == current && tag.contains(KEY) && pending == 0) return;
        tag.putFloat(KEY, current);
        double gain = (double) Math.min(current, player.getMaxHealth()) - last;
        if (!(gain > 0) || !Double.isFinite(gain)) {
            if (pending > 0) paySteel(player, progress, pending);
            return;
        }
        progress = child(child(tag, Player.PERSISTED_NBT_TAG), KEY);
        double before = progress.getDouble("total");
        if (!Double.isFinite(before) || before < 0) before = 0;
        double total = before + gain;
        progress.putDouble("total", total);
        long steel = (long) (Math.floor(total / 2) - Math.floor(before / 2));
        if (steel > 0 || pending > 0) paySteel(player, progress, pending + Math.min(steel, Long.MAX_VALUE - pending));
        int next = Math.max(0, progress.getInt("next"));
        while (next < REWARDS.length && total >= REWARDS[next].health) {
            var reward = REWARDS[next++];
            give(player, reward.item, reward.count);
            progress.putInt("next", next);
            player.sendSystemMessage(Component.translatable("gtl_enhancedcore.healing.milestone", reward.health / 2));
        }
    }

    private static void paySteel(ServerPlayer player, CompoundTag progress, long pending) {
        int count = (int) Math.min(STEEL_PER_TICK, pending);
        give(player, STEEL, count);
        if (pending == count) progress.remove("pendingSteel");
        else progress.putLong("pendingSteel", pending - count);
    }

    private static void give(ServerPlayer player, ResourceLocation key, int count) {
        var item = BuiltInRegistries.ITEM.getOptional(key).orElseThrow(() -> new IllegalStateException("Missing healing reward " + key));
        while (count > 0) {
            var stack = new ItemStack(item);
            int part = Math.min(count, Math.max(1, stack.getMaxStackSize()));
            stack.setCount(part);
            count -= part;
            player.getInventory().add(stack);
            if (!stack.isEmpty()) player.drop(stack, false);
        }
    }
}
