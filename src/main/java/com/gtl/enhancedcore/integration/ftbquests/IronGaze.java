package com.gtl.enhancedcore.integration.ftbquests;

import dev.ftb.mods.ftbquests.quest.ServerQuestFile;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.Map;
import java.util.WeakHashMap;

/** A personal reward. No observation quest, team auto-claim or client submission. */
@Mod.EventBusSubscriber(modid = "gtl_enhancedcore")
public final class IronGaze {
    private static final long TOOLS = 0x2C6F506ADD78F277L;
    private static final ResourceLocation INGOT = new ResourceLocation("gtceu", "wrought_iron_ingot");
    private static final Map<ServerPlayer, Focus> FOCUS = new WeakHashMap<>();

    private IronGaze() {}

    private static final class Focus {
        final ResourceKey<Level> dimension;
        final BlockPos pos;
        int ticks;

        Focus(ServerPlayer player, BlockPos pos) {
            this.dimension = player.level().dimension();
            this.pos = pos.immutable();
        }
    }

    @SubscribeEvent
    public static void tick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer player)
                || player instanceof FakePlayer) return;
        if (!player.isAlive() || player.isSpectator() || player.isSleeping()
                || player.containerMenu != player.inventoryMenu || player.getCamera() != player
                || !(player.pick(player.getBlockReach(), 1F, false) instanceof BlockHitResult hit)
                || hit.getType() != HitResult.Type.BLOCK
                || !player.level().getBlockState(hit.getBlockPos()).is(Blocks.IRON_BLOCK)) {
            FOCUS.remove(player);
            return;
        }

        var focus = FOCUS.get(player);
        if (focus == null || focus.dimension != player.level().dimension() || !focus.pos.equals(hit.getBlockPos())) {
            focus = new Focus(player, hit.getBlockPos());
            FOCUS.put(player, focus);
        }
        if (++focus.ticks < 5) return;
        focus.ticks = 0;
        var file = ServerQuestFile.INSTANCE;
        var tools = file == null ? null : file.getQuest(TOOLS);
        if (tools == null) return;
        var team = file.getOrCreateTeamData(player);
        if (team == null || team.isLocked() || !team.isStarted(tools)) return;
        var ingot = ForgeRegistries.ITEMS.getValue(INGOT);
        // Do not pile up dropped entities when a player keeps looking with a full inventory.
        if (ingot != null) player.getInventory().add(new ItemStack(ingot));
    }
}
