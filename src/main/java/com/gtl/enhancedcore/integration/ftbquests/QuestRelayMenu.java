package com.gtl.enhancedcore.integration.ftbquests;

import com.gtl.enhancedcore.GTLEnhancedcore;
import dev.ftb.mods.ftbchunks.api.FTBChunksAPI;
import dev.ftb.mods.ftbchunks.api.Protection;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.DataSlot;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

import static com.gtl.enhancedcore.integration.ftbquests.QuestRelayOption.*;

/** The container owns the target. Client button packets contain no block position, player or NBT. */
public final class QuestRelayMenu extends AbstractContainerMenu {
    private static final DeferredRegister<MenuType<?>> MENUS =
            DeferredRegister.create(ForgeRegistries.MENU_TYPES, GTLEnhancedcore.MOD_ID);
    private static final RegistryObject<MenuType<QuestRelayMenu>> TYPE = MENUS.register("me_quest_relay",
            () -> new MenuType<>(QuestRelayMenu::new, FeatureFlags.DEFAULT_FLAGS));
    public static final int TO_INVENTORY = 10, STOP_REMEMBERING = 11, RESET = 12;
    private static final int ONLINE = 1 << 10, HELD = 1 << 11;

    private final QuestRelayEntity relay;
    private final InteractionHand hand;
    private final ItemStack stack;
    private final DataSlot state = DataSlot.standalone();

    static void register(IEventBus bus) { MENUS.register(bus); }
    public static MenuType<QuestRelayMenu> type() { return TYPE.get(); }

    public static Component text(String key, Object... args) {
        return Component.translatable("gui.gtl_enhancedcore.me_quest_relay." + key, args);
    }

    static void open(ServerPlayer player, InteractionHand hand, QuestRelayEntity relay) {
        if (player.isSpectator() || !player.isAlive()) return;
        if (relay != null && !canConfigure(player, hand, relay)) {
            player.displayClientMessage(text("denied"), true);
            return;
        }
        player.openMenu(new SimpleMenuProvider((id, inv, p) -> new QuestRelayMenu(id, inv, hand, relay),
                QuestRelayBlock.BLOCK.get().getName()));
    }

    private QuestRelayMenu(int id, Inventory inventory) {
        this(id, inventory, null, null);
    }

    private QuestRelayMenu(int id, Inventory inventory, InteractionHand hand, QuestRelayEntity relay) {
        super(type(), id);
        this.relay = relay;
        this.hand = hand;
        this.stack = hand != null && relay == null ? inventory.player.getItemInHand(hand) : ItemStack.EMPTY;
        addDataSlot(state);
        refresh();
    }

    private static boolean canConfigure(ServerPlayer player, InteractionHand hand, QuestRelayEntity relay) {
        var level = player.serverLevel();
        var pos = relay.getBlockPos();
        return player.getUUID().equals(relay.owner()) && !relay.isRemoved() && relay.getLevel() == level
                && player.distanceToSqr(pos.getX() + .5, pos.getY() + .5, pos.getZ() + .5) <= 64
                && level.hasChunkAt(pos) && level.getWorldBorder().isWithinBounds(pos)
                && level.getBlockEntity(pos) == relay && level.mayInteract(player, pos)
                && (!ModList.get().isLoaded("ftbchunks") || (FTBChunksAPI.api().isManagerLoaded()
                && !FTBChunksAPI.api().getManager().shouldPreventInteraction(player, hand, pos, Protection.INTERACT_BLOCK, null)));
    }

    @Override public boolean stillValid(Player player) {
        if (!(player instanceof ServerPlayer server)) return true;
        if (server.isSpectator() || !server.isAlive()) return false;
        return relay != null ? canConfigure(server, hand, relay)
                : hand != null && stack == server.getItemInHand(hand) && stack.is(QuestRelayBlock.BLOCK.get().asItem());
    }

    public boolean online() { return (state.get() & ONLINE) != 0; }
    public boolean inHand() { return (state.get() & HELD) != 0; }
    public boolean defaults() { return (state.get() & MASK) == 0; }
    public boolean enabled(QuestRelayOption option) { return option.enabled(state.get()); }

    private void refresh() {
        if (relay != null) state.set(relay.disabled() | (relay.grid() != null ? ONLINE : 0));
        else if (hand != null) state.set(read(stack.getTag()) | HELD);
    }

    @Override public void broadcastChanges() {
        refresh();
        super.broadcastChanges();
    }

    @Override public boolean clickMenuButton(Player player, int button) {
        if (!(player instanceof ServerPlayer server) || server.containerMenu != this || !stillValid(server)) return false;
        int disabled = relay != null ? relay.disabled() : read(stack.getTag());
        if (button >= 0 && button < REMEMBER.id) disabled ^= 1 << button;
        else if (button == DEPOSIT.id) disabled &= ~DEPOSIT.bit;
        else if (button == TO_INVENTORY) disabled |= DEPOSIT.bit;
        else if (button == REMEMBER.id) disabled &= ~REMEMBER.bit;
        else if (button == STOP_REMEMBERING) disabled |= REMEMBER.bit;
        else if (button == RESET) disabled = 0;
        else return false;

        if (relay != null) relay.configure(disabled);
        else {
            write(stack, disabled);
            server.getInventory().setChanged();
            server.inventoryMenu.broadcastChanges();
        }
        broadcastChanges();
        return true;
    }

    @Override public ItemStack quickMoveStack(Player player, int slot) { return ItemStack.EMPTY; }
}
