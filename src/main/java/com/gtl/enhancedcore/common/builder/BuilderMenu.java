package com.gtl.enhancedcore.common.builder;

import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;

import java.util.UUID;

public final class BuilderMenu extends AbstractContainerMenu {
    public static final int SCAN = 1, RUN = 2, CANCEL = 3, PREVIEW = 4, SLOWER = 6, FASTER = 7,
            BIND = 8, UNBIND = 9, COLLECT = 10, PREV = 11, NEXT = 12, ME_OPEN = 13, ME_PREV = 14, ME_NEXT = 15, ME_CLEAR = 16,
            ME_REFRESH = 17, RESTOCK = 18, ROW = 20, ROWS = 5, FORM_BASE = 32;

    public final BlockPos pos;
    private final BuilderBlockEntity builder;
    private int page;
    private BuilderWire.View last;
    private BuilderWire.Networks choices;
    private Component source;
    private boolean creative;
    private long nextSource;

    BuilderMenu(int id, Inventory inventory, FriendlyByteBuf data) { this(id, data.readBlockPos(), null); }
    BuilderMenu(int id, BlockPos pos, BuilderBlockEntity builder) {
        super(BuilderRegistration.MENU.get(), id);
        this.pos = pos;
        this.builder = builder;
    }

    public static Component text(String key, Object... args) {
        return Component.translatable("builder.gtl_enhancedcore." + key, args);
    }

    @Override public ItemStack quickMoveStack(Player player, int slot) { return ItemStack.EMPTY; }

    @Override public boolean stillValid(Player player) {
        return player.level().getBlockState(pos).is(BuilderRegistration.BLOCK.get())
                && player.distanceToSqr(pos.getX() + .5, pos.getY() + .5, pos.getZ() + .5) <= 64
                && (!(player instanceof ServerPlayer server) || builder != null && builder.usable(server));
    }

    @Override
    public boolean clickMenuButton(Player player, int button) {
        if (!(player instanceof ServerPlayer server) || !stillValid(player)) return false;
        if (button == RESTOCK) {
            builder.restock(server);
            return true;
        }
        if (button >= ME_OPEN && button <= ME_REFRESH) {
            if (!builder.configurable() || button != ME_OPEN && choices == null) return false;
            if (button == ME_CLEAR) builder.wireless(server, null);
            int target = button == ME_OPEN ? 0 : choices.page() + (button == ME_NEXT ? 1 : button == ME_PREV ? -1 : 0);
            sendNetworks(server, target);
        } else if (button == PREV || button == NEXT) page = Math.max(0, Math.min(builder.pages(server) - 1, page + (button == NEXT ? 1 : -1)));
        else if (button >= ROW && button < ROW + ROWS) {
            if (last == null || last.page() != page || last.rows().stream().noneMatch(row -> row.button() == button)) return false;
            builder.select(server, page * ROWS + button - ROW);
            page = 0;
        } else {
            builder.action(server, button);
            if (button == SCAN || button == RUN || button == CANCEL) page = 0;
        }
        nextSource = 0;
        broadcastChanges();
        return true;
    }

    private void sendNetworks(ServerPlayer player, int page) {
        choices = BuilderWireless.page(player, containerId, page, builder.wireless());
        BuilderWire.networks(player, choices);
    }

    void bindWireless(ServerPlayer player, UUID id) {
        if (!stillValid(player) || !builder.configurable() || choices == null
                || choices.entries().stream().noneMatch(entry -> id.equals(entry.id()))) return;
        builder.wireless(player, id); // Rechecks ownership/team access even for a previously offered frequency.
        sendNetworks(player, choices.page());
        nextSource = 0;
        broadcastChanges();
    }

    @Override public void sendAllDataToRemote() { super.sendAllDataToRemote(); broadcastChanges(); }

    @Override public void broadcastChanges() {
        super.broadcastChanges();
        if (builder == null) return;
        var player = builder.ownerOnline();
        if (player == null || player.containerMenu != this) return;
        page = Math.min(page, builder.pages(player) - 1);
        long now = player.serverLevel().getGameTime();
        if (source == null || now >= nextSource || creative != player.isCreative()) {
            source = builder.sourceLine(player);
            creative = player.isCreative();
            nextSource = now + 20;
        }
        var view = builder.view(player, containerId, page, source);
        if (!view.equals(last)) { last = view; BuilderWire.view(player, view); }
    }
}
