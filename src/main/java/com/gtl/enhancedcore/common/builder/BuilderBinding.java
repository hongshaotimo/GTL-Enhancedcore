package com.gtl.enhancedcore.common.builder;

import com.gtl.enhancedcore.GTLEnhancedcore;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

@Mod.EventBusSubscriber(modid = GTLEnhancedcore.MOD_ID)
final class BuilderBinding {
    private record Selection(GlobalPos builder, long until) {}
    private static final Map<UUID, Selection> pending = new HashMap<>();

    private BuilderBinding() {}

    static void arm(ServerPlayer player, BuilderBlockEntity builder) {
        pending.put(player.getUUID(), new Selection(GlobalPos.of(player.level().dimension(), builder.getBlockPos()),
                player.serverLevel().getGameTime() + 600));
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void use(PlayerInteractEvent.RightClickBlock event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !player.isShiftKeyDown() || !event.getItemStack().isEmpty()) return;
        var selection = pending.remove(player.getUUID());
        if (selection == null) return;
        var level = player.serverLevel();
        var builderPos = selection.builder().pos();
        if (selection.builder().dimension() != level.dimension() || level.getGameTime() > selection.until()
                || !level.isLoaded(builderPos) || !(level.getBlockEntity(builderPos) instanceof BuilderBlockEntity builder)
                || !builder.usable(player)) return;
        builder.bind(player, event.getPos(), event.getFace());
        event.setCancellationResult(InteractionResult.CONSUME);
        event.setCanceled(true);
    }

    @SubscribeEvent
    public static void logout(PlayerEvent.PlayerLoggedOutEvent event) { pending.remove(event.getEntity().getUUID()); }
}
