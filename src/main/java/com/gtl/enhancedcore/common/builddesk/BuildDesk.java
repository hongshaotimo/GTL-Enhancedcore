package com.gtl.enhancedcore.common.builddesk;

import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IMultiController;
import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.common.machine.ClaimReplacementTerminalMachine;
import com.lowdragmc.lowdraglib.gui.modular.ModularUIContainer;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.gtlcore.gtlcore.common.item.UltimateTerminalBehavior;
import org.gtlcore.gtlcore.common.item.UltimateTerminalBehavior.AutoBuildSetting;

import java.util.*;
import java.util.function.Consumer;
import java.util.function.Function;
import static com.gtl.enhancedcore.common.builddesk.DeskPage.tr;

/** Server-only sessions. World selection is a real right-click, never a coordinate packet. */
@Mod.EventBusSubscriber(modid = GTLEnhancedcore.MOD_ID)
public final class BuildDesk {
    private static final Map<UUID, BuildDesk> LIVE = new HashMap<>();
    public interface Panel {
        DeskPage view();
        boolean valid();
        default void tick() {}
        default void closed() {}
    }
    public final ServerPlayer player;
    public final ServerLevel level;
    final ItemStack tool;
    final ItemStack snapshot;
    private final boolean ultimate;
    private Panel panel;
    private boolean background;
    private Consumer<BlockPos> picking;
    private boolean returnOnSneak;
    private DeskPage page;
    private final long session=UUID.randomUUID().getLeastSignificantBits();
    private long token, expires;
    private boolean redraw;
    private static boolean clientPicking;
    public static void clientSelection(boolean enabled) { clientPicking = enabled; }

    private BuildDesk(ServerPlayer player, boolean ultimate) {
        this.player = player;
        level = player.serverLevel();
        this.ultimate = ultimate;
        tool = player.getMainHandItem();
        snapshot = tool.copy();
        expire(player.getUUID());
        LIVE.put(player.getUUID(),this);
        expires = now()+6000;
        if (player.containerMenu != player.inventoryMenu) player.closeContainer();
    }

    private long now() { return level.getGameTime(); }
    public static BuildDesk begin(ServerPlayer p) { return new BuildDesk(p,false); }

    public static void ultimate(ServerPlayer p, boolean hatches, Function<ItemStack,AutoBuildSetting> read) {
        ultimate(p, hatches, read, false);
    }

    static void ultimate(ServerPlayer p, boolean hatches, Function<ItemStack,AutoBuildSetting> read, boolean loadout) {
        if (!(p.containerMenu instanceof ModularUIContainer) || !UltimateTerminalBehavior.isUltimateTerminal(p.getMainHandItem())) return;
        BuildDesk s = new BuildDesk(p,true);
        s.pick(hatches ? "choose_machine" : "choose_source", pos -> {
            if (!(MetaMachine.getMachine(s.level,pos) instanceof IMultiController c)) { s.fail("controller"); return; }
            try { s.show(hatches ? new HatchPanel(s,c,read.apply(s.tool),loadout) : new SettingsPanel(s,c)); }
            catch (IllegalArgumentException unknown) { s.finish(tr("unconfirmed").append("  "+pos.toShortString())); }
        });
    }

    public static void coils(ServerPlayer p, ClaimReplacementTerminalMachine station) {
        if (!station.canOperate(p) || station.isReplacing() || !DeskAccess.allowed(p,station.getPos(),false)
                || !(p.containerMenu instanceof ModularUIContainer menu) || menu.getModularUI().holder != station) return;
        var s = begin(p);
        var recovery=new CoilRecovery(s,station);
        if (recovery.any()) s.show(recovery);
        else s.selectCoils(station);
    }

    void selectCoils(ClaimReplacementTerminalMachine station) {
        var s=this;
        s.pick("choose_coils",pos -> {
            if (!(MetaMachine.getMachine(s.level,pos) instanceof IMultiController c)) { s.fail("controller"); return; }
            s.show(new CoilPanel(s,station,c));
        });
    }

    // Called in the original server build branch, after grid binding and special controller handlers.
    public static boolean configured(ServerPlayer p, IMultiController c, AutoBuildSetting setting) {
        var tool = p.getMainHandItem();
        if (!UltimateTerminalBehavior.isUltimateTerminal(tool) || setting.isDismantleMode()
                || setting.isNoHatchMode() || setting.isReplaceMode()) return false;
        var kit = new TerminalLoadout(tool);
        if (kit.paused || kit.total() == 0) return false;
        var pos = c.self().getPos();
        if (p.containerMenu != p.inventoryMenu || LIVE.containsKey(p.getUUID())) return true;
        if (p.distanceToSqr(pos.getCenter()) > 64 || !DeskAccess.allowed(p,pos,false)) {
            p.displayClientMessage(tr("protected",pos.toShortString()),true);
            return true;
        }
        if (DeskAccess.busy(p,c)) { p.displayClientMessage(tr("busy"),true); return true; }
        var s = new BuildDesk(p,true);
        s.background = true;
        s.safe(() -> {
            try { s.panel = new AutomaticHatches(s,c,setting,kit); }
            catch (IllegalArgumentException unknown) { s.finish(tr("unconfirmed").append("  "+pos.toShortString())); }
        });
        return true;
    }

    public void show(Panel panel) { this.panel = panel; draw(); }
    public void refresh() { redraw = true; }

    void pick(String key, Consumer<BlockPos> accept) { pick(key,accept,false); }

    void pick(String key, Consumer<BlockPos> accept, boolean multiple) {
        returnOnSneak=multiple;
        picking = accept;
        page = null;
        expires = now()+1200;
        token = UUID.randomUUID().getLeastSignificantBits();
        var data = new CompoundTag();
        data.putString("pick",key);
        data.putLong("session",session);
        data.putLong("token",token);
        BuildChannel.send(player,data);
        if (!multiple) player.sendSystemMessage(tr(key));
    }

    public boolean authorized() {
        return LIVE.get(player.getUUID()) == this && player.serverLevel() == level && player.isAlive()
                && !player.isRemoved() && !player.hasDisconnected() && !player.isSpectator()
                && player.containerMenu == player.inventoryMenu && now() < expires
                && (!ultimate || player.getMainHandItem() == tool && ItemStack.matches(tool,snapshot)
                && UltimateTerminalBehavior.isUltimateTerminal(tool));
    }

    // Large builds can exceed the idle timeout. A real commit only extends this same live session.
    void committed() {
        if (background && LIVE.get(player.getUUID())==this) expires = now()+6000;
    }

    private void draw() {
        if (picking != null || panel == null || LIVE.get(player.getUUID()) != this) return;
        if (!authorized() || !panel.valid()) { fail("stale"); return; }
        redraw = false;
        page = panel.view();
        if (page == null) return;
        token = UUID.randomUUID().getLeastSignificantBits();
        page.data.putLong("token",token);
        page.data.putLong("session",session);
        if (page.data.sizeInBytes() > 1_800_000) { fail("too_large"); return; }
        BuildChannel.send(player,page.data);
    }

    static void click(ServerPlayer p,long token,int index,String text) {
        if (p == null) return;
        BuildDesk s = LIVE.get(p.getUUID());
        if (s == null || s.player != p) return;
        // Close may race a progress redraw. It invalidates only this session, never a later tool.
        if (index == -1) { if (token==s.session) expire(p.getUUID()); return; }
        if (token != s.token || s.page == null) return;
        var actions = s.page.actions;
        if (index < 0 || index >= actions.size()) return;
        s.page = null;
        s.safe(() -> {
            if (!s.authorized() || !s.panel.valid()) { s.fail("stale"); return; }
            s.expires = s.now()+6000;
            actions.get(index).accept(net.minecraft.SharedConstants.filterText(text).strip());
            if (s.page == null) s.draw();
        });
    }

    private void safe(Runnable action) {
        try { action.run(); }
        catch (RuntimeException e) {
            GTLEnhancedcore.LOGGER.warn("Stopped a build desk operation at {}",player.blockPosition(),e);
            fail("uncertain");
        }
    }

    public void fail(String key,Object... args) { finish(tr(key,args)); }
    public void finish(Component message) {
        if (LIVE.get(player.getUUID()) != this) return;
        expire(player.getUUID());
        if (!player.hasDisconnected()) {
            if (background) { player.displayClientMessage(message,true); return; }
            player.sendSystemMessage(message);
            BuildChannel.send(player,new CompoundTag());
        }
    }

    @SubscribeEvent(priority=EventPriority.HIGHEST)
    public static void choose(PlayerInteractEvent.RightClickBlock event) {
        if (event.getHand() != InteractionHand.MAIN_HAND) return;
        if (event.getLevel().isClientSide) {
            if (!clientPicking) return;
        } else if (event.getEntity() instanceof ServerPlayer p) {
            var s = LIVE.get(p.getUUID());
            if (s == null || s.picking == null) return;
            var pick = s.picking;
            s.picking = null;
            var pos = event.getPos().immutable();
            s.safe(() -> {
                if (!s.authorized()) { s.fail("stale"); return; }
                if (p.isShiftKeyDown()) {
                    if (s.returnOnSneak) s.draw(); else s.fail("cancel");
                    return;
                }
                if (p.distanceToSqr(pos.getCenter()) > 64 || !DeskAccess.allowed(p,pos,false)) {
                    s.fail("protected",pos.toShortString()); return;
                }
                pick.accept(pos);
                if (s.page == null) s.draw();
            });
        } else return;
        event.setCancellationResult(InteractionResult.SUCCESS);
        event.setCanceled(true);
    }

    @SubscribeEvent
    public static void tick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || LIVE.isEmpty()) return;
        for (var s : List.copyOf(LIVE.values())) s.safe(() -> {
            if (!s.authorized()) { s.fail("stale"); return; }
            if (s.panel == null || s.picking != null) return;
            s.panel.tick();
            if (s.redraw) s.draw();
        });
    }

    private static void expire(UUID id) {
        var s = LIVE.remove(id);
        if (s != null && s.panel != null) s.panel.closed();
    }

    @SubscribeEvent public static void logout(PlayerEvent.PlayerLoggedOutEvent e) {
        if (e.getEntity() instanceof ServerPlayer p) expire(p.getUUID());
        else clientPicking = false;
    }
    @SubscribeEvent public static void stopped(ServerStoppedEvent event) { LIVE.clear(); }
}
