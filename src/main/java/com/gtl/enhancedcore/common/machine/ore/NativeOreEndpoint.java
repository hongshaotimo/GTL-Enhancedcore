package com.gtl.enhancedcore.common.machine.ore;
import java.util.*;
import appeng.api.features.IPlayerRegistry;
import appeng.api.networking.*;
import appeng.api.networking.security.IActionSource;
import dev.ftb.mods.ftbteams.api.FTBTeamsAPI;
import net.minecraft.core.*;
import net.minecraft.nbt.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.*;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import org.gtlcore.gtlcore.integration.ae2.wireless.*;
import org.gtlcore.gtlcore.integration.ae2.wireless.WirelessAeSavedData.MemberKey;

public final class NativeOreEndpoint {
    final OreCenterMachine m;
    // Never expose a cable side: an unrelated local wired grid must not substitute for the bound radio.
    private IManagedGridNode managed;
    private CompoundTag pending;
    private boolean adopted;
    private long generation;
    private MemberKey member;
    private NativeOreEndpoint(OreCenterMachine m){this.m=m;}
    public static void attach(OreCenterMachine m){ ((NativeOrePort)(Object)m.link).enhancedcore$oreEndpoint(new NativeOreEndpoint(m)); }
    public static NativeOreEndpoint of(OreLink l){return l==null?null:((NativeOrePort)(Object)l).enhancedcore$oreEndpoint();}
    public static NativeOreEndpoint of(OreCenterMachine m){return of(m.link);}
    public void load(){
        if (!(m.getLevel() instanceof ServerLevel l))return;
        long seq=++generation;
        GridHelper.onFirstTick(m.getHolder().self(), be->{
            if(generation!=seq||be.isRemoved()||be.getLevel()!=l||MetaMachine.getMachine(l,m.getPos())!=m)return;
            if(managed==null)managed=GridHelper.createManagedNode(m,(owner,node)->owner.markDirty())
                .setInWorldNode(true).setExposedOnSides(EnumSet.noneOf(Direction.class))
                .setIdlePowerUsage(0.5D).setFlags(GridFlags.REQUIRE_CHANNEL).setVisualRepresentation(m.getBlockState().getBlock())
                .setTagName("oreWirelessNode");
            if(!managed.isReady()){
                if(pending!=null){managed.loadFromNBT(pending);pending=null;}
                ownNode(l);
                managed.create(l,m.getPos());
            }
            var f=frequency(l);if(f!=null)WirelessAeNetworkRuntime.requestReconnect(f);
        });
    }
    public void ownNode(ServerLevel l){if(managed!=null&&m.owner!=null)managed.setOwningPlayerId(IPlayerRegistry.getMapping(l).getPlayerId(m.owner));}
    public IGridNode node(){return managed==null?null:managed.getNode();}
    public void unload(){
        ++generation;
        if(managed!=null){CompoundTag backup=new CompoundTag();managed.saveToNBT(backup);pending=backup;managed.destroy();managed=null;}
        member=null;
    }
    public void read(CompoundTag t){
        adopted=t.getBoolean("oreNativeBindingAdopted");
        if(t.contains("oreWirelessNode",Tag.TAG_COMPOUND)){
            CompoundTag only=new CompoundTag();only.put("oreWirelessNode",t.getCompound("oreWirelessNode").copy());
            if(managed==null||!managed.isReady())pending=only;
        }
    }
    public void write(CompoundTag t){
        if(adopted)t.putBoolean("oreNativeBindingAdopted",true);
        if(managed!=null)managed.saveToNBT(t);
        else if(pending!=null&&pending.contains("oreWirelessNode"))t.put("oreWirelessNode",pending.getCompound("oreWirelessNode").copy());
    }
    private MemberKey key(ServerLevel l){
        if(member==null)member=MemberKey.of(l.dimension(),m.getPos().immutable(),null);
        return member;
    }
    private UUID frequency(ServerLevel l){return WirelessAeSavedData.get(l.getServer()).getExactMemberNetwork(key(l));}
    private void remember(){if(!adopted){adopted=true;m.markDirty();}}
    public boolean nativeOrNew(ServerLevel l){
        if(frequency(l)!=null){remember();return true;}
        // Users of the previous version keep their existing validated node-face until they explicitly switch.
        return adopted||m.link.pos==null;
    }
    private static boolean sameOwnerOrTeam(UUID a,UUID b){
        return a!=null && b!=null && (a.equals(b)||FTBTeamsAPI.api().isManagerLoaded()&&FTBTeamsAPI.api().getManager().arePlayersInSameTeam(a,b));
    }
    public Object connection(ServerLevel l){
        UUID f=frequency(l);
        if(f==null||!sameOwnerOrTeam(m.owner,WirelessAeSavedData.get(l.getServer()).getNetworkOwner(f)))return null;
        var n=node();if(n==null||!n.isActive()||!WirelessAeNetworkRuntime.hasWirelessConnection(f,key(l)))return null;
        var core=WirelessAeNetworkRuntime.getLoadedCore(l.getServer(),f);if(core==null)return null;
        var bridge=WirelessAeNetworkRuntime.findBridgeNode(core);
        if(bridge==null||!bridge.isActive()||bridge.getGrid()!=n.getGrid())return null;
        var service=n.getGrid().getStorageService();
        return new OreLink.Connection(service.getInventory(),IActionSource.ofMachine(()->n),service.getCachedInventory());
    }
    public BlockPos displayPos(){
        if(!(m.getLevel() instanceof ServerLevel l))return null;
        UUID f=frequency(l);
        if(f!=null){GlobalPos p=WirelessAeSavedData.get(l.getServer()).getCore(f);return p==null?m.getPos():p.pos();}
        return adopted?null:m.link.pos;
    }
    public String display(BlockPos p){
        if(m.getLevel() instanceof ServerLevel l){
            UUID f=frequency(l);
            if(f!=null){var d=WirelessAeSavedData.get(l.getServer());return d.getNetworkName(f)+" ["+WirelessAeNetworkRuntime.shortFrequency(f)+"]";}
        }
        return p.toShortString();
    }
    public static void guide(OreCenterMachine m,ServerPlayer p){if(OreLink.access(m,p))p.displayClientMessage(OreWorks.msg("binding"),false);}
    public static OreCenterMachine target(ServerLevel l,BlockPos pos){
        return l.hasChunkAt(pos)&&MetaMachine.getMachine(l,pos) instanceof OreCenterMachine m?m:null;
    }
    public static OreCenterMachine target(ServerPlayer p,MemberKey key){
        if(!p.serverLevel().dimension().equals(key.pos().dimension()))return null;
        return target(p.serverLevel(),key.blockPos());
    }
    public static boolean permit(OreCenterMachine m,ServerPlayer p,UUID f){
        return OreLink.access(m,p)&&(f==null|| (WirelessAeNetworkRuntime.canAccessNetwork(p,f)&&
        sameOwnerOrTeam(m.owner==null?p.getUUID():m.owner,WirelessAeSavedData.get(p.server).getNetworkOwner(f))));
    }
    public static void accepted(OreCenterMachine m,ServerPlayer p,UUID f){
        if(m==null||f==null||!permit(m,p,f))return;
        var e=of(m);if(!f.equals(e.frequency(p.serverLevel())))return;
        if(m.owner==null){m.owner=p.getUUID();e.ownNode(p.serverLevel());m.markDirty();}
        e.remember();m.engine.wake();
    }
    public void unlink(){
        if(!(m.getLevel() instanceof ServerLevel l))return;
        UUID f=frequency(l);
        if(f!=null){
            WirelessAeSavedData.get(l.getServer()).removeMember(f,key(l));
            WirelessAeNetworkRuntime.disconnectMember(f,key(l));WirelessAeNetworkRuntime.requestReconnect(f);
        }
        m.link.clear();remember();m.engine.wake();m.markDirty();
    }
    public static void deny(ServerPlayer p){p.displayClientMessage(Component.translatable("message.gtlcore.wireless_binding_tool.no_access"),true);}
}
