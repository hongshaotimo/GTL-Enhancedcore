package com.gtl.enhancedcore.common.processreview;

import static com.gtl.enhancedcore.common.processreview.PatternQuery.*;

import appeng.api.networking.IGrid;
import appeng.api.networking.IGridNode;
import appeng.api.networking.security.IActionHost;
import appeng.helpers.WirelessTerminalMenuHost;
import appeng.items.tools.powered.WirelessTerminalItem;
import appeng.menu.AEBaseMenu;
import appeng.menu.me.common.MEStorageMenu;
import appeng.parts.AEBasePart;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gtl.enhancedcore.common.data.GTLEnhancedcoreItems;
import java.util.*;
import org.gtlcore.gtlcore.integration.ae2.wireless.WirelessAeNetworkRuntime;
import org.gtlcore.gtlcore.integration.ae2.wireless.WirelessNetworkBindingToolItem;
import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;

/** One explicit choice per player. A ticket is a server-side continuity check, never authority. */
final class PatternNetworks {
    record Choice(Access kind, int slot, ReviewAccess.Anchor anchor, UUID coreFrequency) {
        Choice(Access kind, int slot, ReviewAccess.Anchor anchor) { this(kind,slot,anchor,null); }
    }
    record Link(Network info, Status failure, IGridNode node, IGrid grid, InteractionHand hand, long topology) {
        boolean valid() { return failure == null; }
    }
    private final ServerPlayer player;
    private Choice chosen;
    private AEBaseMenu menu;
    private boolean preferMenu;
    private Link prior;
    private static final Map<UUID,PatternNetworks> PLAYERS=new HashMap<>();

    private PatternNetworks(ServerPlayer player) { this.player=player; }
    static PatternNetworks get(ServerPlayer p) {
        var state=PLAYERS.get(p.getUUID());
        if (state==null || state.player!=p) PLAYERS.put(p.getUUID(),state=new PatternNetworks(p));
        return state;
    }
    static void forget(UUID id) { PLAYERS.remove(id); }
    static void clear() { PLAYERS.clear(); }

    static boolean tool(ItemStack stack) {
        return stack.getItem() instanceof ProcessTerminalItem || stack.is(GTLEnhancedcoreItems.PATTERN_GENERATOR.get());
    }
    static void selected(ServerPlayer p, InteractionHand hand) {
        var state=get(p);
        state.chosen=new Choice(Access.TOOL,hand==InteractionHand.MAIN_HAND ? p.getInventory().selected : 40,
                ReviewAccess.anchor(p.getItemInHand(hand)));
        state.prior=null;
        state.preferMenu=false;
    }

    private List<Choice> choices() {
        var choices=new ArrayList<Choice>();
        AEBaseMenu active=player.containerMenu instanceof AEBaseMenu ae ? ae : null;
        if (active!=menu) { menu=active; preferMenu=menu!=null; }
        if (menu!=null) choices.add(new Choice(Access.MENU,-1,null));
        for(int i=0;i<player.getInventory().getContainerSize();i++) {
            ItemStack stack=player.getInventory().getItem(i);
            if (stack.isEmpty()) continue;
            if (tool(stack)) {
                var anchor=ReviewAccess.anchor(stack);
                if (anchor!=null) choices.add(new Choice(Access.TOOL,i,anchor));
            } else if (stack.getItem() instanceof WirelessNetworkBindingToolItem) {
                // The binding is an explicit selection made on this physical tool, not a list of all networks.
                UUID frequency=WirelessNetworkBindingToolItem.savedNetwork(stack);
                if (frequency!=null) choices.add(new Choice(Access.TOOL,i,null,frequency));
            } else if (stack.getItem() instanceof WirelessTerminalItem wireless) {
                var pos=wireless.getLinkedPosition(stack);
                if (pos!=null) choices.add(new Choice(Access.WIRELESS,i,new ReviewAccess.Anchor(
                        pos.dimension().location().toString(),pos.pos(),Direction.UP)));
            }
        }
        return choices;
    }

    Link resolve(boolean cycle) {
        if (player.isSpectator() || !player.isAlive() || player.isRemoved()) return failed(Network.NONE,Status.DENIED);
        var all=choices();
        Choice pick=preferMenu && menu!=null ? all.getFirst() : chosen;
        if (cycle && !all.isEmpty()) {
            pick=all.get((all.indexOf(pick)+1)%all.size());
            preferMenu=pick.kind==Access.MENU;
            if (!preferMenu) chosen=pick;
        } else if (pick==null && all.size()==1 && all.getFirst().kind==Access.TOOL) {
            chosen=pick=all.getFirst(); // Binding the sole tool was already an explicit choice.
        }
        if (pick==null || !all.contains(pick)) return failed(new Network(Access.NONE,-1,"",BlockPos.ZERO,all.size(),0),
                pick==null ? Status.UNBOUND : Status.CHANGED);
        InteractionHand hand=pick.slot==40 ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
        IGridNode node;
        Network info;
        if (pick.kind==Access.MENU) {
            if (menu.getPlayer()!=player || !menu.isValidMenu() || !player.containerMenu.stillValid(player))
                return failed(Network.NONE,Status.DENIED);
            node=menu.getTarget() instanceof IActionHost host ? host.getActionableNode()
                    : menu instanceof MEStorageMenu me ? me.getNetworkNode()
                    : menu.getActionSource().machine().map(IActionHost::getActionableNode).orElse(null);
            if (node==null || menu instanceof MEStorageMenu me && !me.isPowered())
                return failed(new Network(Access.MENU,-1,"",BlockPos.ZERO,all.size(),0),Status.OFFLINE);
            var pos=switch (node.getOwner()) {
                case BlockEntity be -> be.getBlockPos();
                case MetaMachine machine -> machine.getPos();
                case AEBasePart part when part.getBlockEntity()!=null -> part.getBlockEntity().getBlockPos();
                default -> null;
            };
            if (pos!=null && !ReviewAccess.mayRead(player,hand,node.getLevel(),pos))
                return failed(Network.NONE,Status.DENIED);
            info=new Network(Access.MENU,player.containerMenu.containerId,node.getLevel().dimension().location().toString(),
                    pos==null ? BlockPos.ZERO : pos,all.size(),0);
        } else if (pick.coreFrequency!=null) {
            // choices() has just reread this slot and its native frequency. Never use client-supplied
            // coordinates or cached permissions; a foreign, removed, unloaded, or disconnected core cannot grant access.
            var frequency=pick.coreFrequency;
            if (!WirelessAeNetworkRuntime.canAccessNetwork(player,frequency)) return failed(Network.NONE,Status.DENIED);
            var core=WirelessAeNetworkRuntime.getLoadedCore(player.server,frequency);
            if (core==null || !(core.getLevel() instanceof net.minecraft.server.level.ServerLevel level))
                return failed(Network.NONE,Status.OFFLINE);
            var pos=core.getBlockPos();
            if (!ReviewAccess.mayRead(player,hand,level,pos)
                    || !ReviewAccess.mayRead(player,hand,level,pos.relative(core.getConnectionSide())))
                return failed(Network.NONE,Status.DENIED);
            info=new Network(Access.TOOL,pick.slot,level.dimension().location().toString(),pos,all.size(),0);
            node=WirelessAeNetworkRuntime.findBridgeNode(core);
        } else {
            var anchor=pick.anchor;
            info=new Network(pick.kind,pick.slot,anchor.dimension(),anchor.pos(),all.size(),0);
            var dim=ResourceLocation.tryParse(anchor.dimension());
            var level=dim==null ? null : player.server.getLevel(ResourceKey.create(Registries.DIMENSION,dim));
            var pos=anchor.pos();
            if (level==null || pick.kind==Access.TOOL && level!=player.serverLevel()
                    || level.getChunkSource().getChunkNow(pos.getX()>>4,pos.getZ()>>4)==null)
                return failed(info,Status.OFFLINE);
            if (!ReviewAccess.mayRead(player,hand,level,pos)) return failed(info,Status.DENIED);
            if (pick.kind==Access.WIRELESS) {
                var stack=player.getInventory().getItem(pick.slot);
                var wireless=(WirelessTerminalItem)stack.getItem();
                if (!wireless.hasPower(player,0.5,stack) || wireless.getLinkedGrid(stack,player.serverLevel(),player)==null)
                    return failed(info,Status.OFFLINE);
                var host=new WirelessTerminalMenuHost(player,pick.slot,stack,(p,m)->{});
                node=host.getActionableNode();
            } else node=ReviewAccess.node(level,pos,anchor.face());
        }
        if (node==null || !node.isActive() || node.getGrid()==null) return failed(info,Status.OFFLINE);
        var grid=node.getGrid();
        long topology=GridGeneration.of(grid).enhancedcore$topology();
        boolean same=prior!=null && prior.node==node && prior.grid==grid && prior.topology==topology
                && prior.info.access()==info.access() && prior.info.slot()==info.slot() && prior.info.pos().equals(info.pos());
        long ticket=same ? prior.info.ticket() : ThreadLocalRandom.current().nextLong(1,Long.MAX_VALUE);
        return prior=new Link(new Network(info.access(),info.slot(),info.dimension(),info.pos(),all.size(),ticket),
                null,node,grid,hand,topology);
    }

    private Link failed(Network info,Status why) {
        prior=null;
        return new Link(info,why,null,null,null,0);
    }
}
