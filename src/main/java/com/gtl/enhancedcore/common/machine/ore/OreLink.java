package com.gtl.enhancedcore.common.machine.ore;

import appeng.api.config.Actionable;
import appeng.api.networking.*;
import appeng.api.networking.security.IActionSource;
import appeng.api.parts.IPartHost;
import appeng.api.stacks.*;
import appeng.api.storage.MEStorage;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gtl.enhancedcore.GTLEnhancedcore;
import dev.ftb.mods.ftbchunks.api.FTBChunksAPI;
import dev.ftb.mods.ftbchunks.api.Protection;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.gtlcore.gtlcore.common.machine.multiblock.part.ae.MEIOPartMachine;
import org.gtlcore.gtlcore.integration.ae2.storagegraph.SourceKind;
import org.gtlcore.gtlcore.integration.ae2.storagegraph.StorageGraphManager;
import static com.gtl.enhancedcore.common.machine.ore.OreWorks.msg;

/** A link addresses a live node face. Never holds a grid or issues a chunk ticket. */
@Mod.EventBusSubscriber(modid=GTLEnhancedcore.MOD_ID)
public final class OreLink {
    private record Request(net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level> dim,BlockPos pos,long expiry) {}
    private static final Map<ServerPlayer,Request> requests=new WeakHashMap<>();
    private static boolean loaded(ServerLevel l,BlockPos p) {
        return l.getChunkSource().getChunkNow(p.getX()>>4,p.getZ()>>4)!=null;
    }
    private static boolean permitted(ServerPlayer p,BlockPos pos) {
        return p.isAlive() && p.mayBuild() && !p.isSpectator() && loaded(p.serverLevel(),pos)
                && p.serverLevel().mayInteract(p,pos) && !FTBChunksAPI.api().getManager().shouldPreventInteraction(
                        p,InteractionHand.MAIN_HAND,pos,Protection.INTERACT_BLOCK,null);
    }
    static boolean access(OreCenterMachine m,ServerPlayer p) {
        return p.serverLevel()==m.getLevel() && p.distanceToSqr(m.getPos().getCenter())<=64
                && permitted(p,m.getPos()) && (m.owner==null||p.getUUID().equals(m.owner)||p.hasPermissions(2));
    }
    static void begin(OreCenterMachine m,ServerPlayer p) {
        if(!access(m,p))return;
        requests.put(p,new Request(p.serverLevel().dimension(),m.getPos(),p.serverLevel().getGameTime()+1200));
        p.displayClientMessage(msg("binding"),false);
    }
    @SubscribeEvent public static void click(PlayerInteractEvent.RightClickBlock e) {
        if(!(e.getEntity() instanceof ServerPlayer p)||e.getHand()!=InteractionHand.MAIN_HAND||!p.isShiftKeyDown()
                || !p.getMainHandItem().isEmpty()) return;
        var req=requests.get(p);
        if(req==null)return;
        var level=p.serverLevel();
        if(!req.dim.equals(level.dimension())||level.getGameTime()>req.expiry || !loaded(level,req.pos)){requests.remove(p);return;}
        var pos=e.getPos();var face=e.getFace();
        if(face==null || !permitted(p,pos)||!permitted(p,req.pos)
                || p.distanceToSqr(pos.getCenter())>64 || !(MetaMachine.getMachine(level,req.pos) instanceof OreCenterMachine m)
                || (m.owner!=null&&!p.getUUID().equals(m.owner)&&!p.hasPermissions(2)))return;
        var node=node(level,pos,face);
        if(node==null){p.displayClientMessage(msg("no_node"),true);return;}
        requests.remove(p);
        if(m.owner==null)m.owner=p.getUUID();
        m.link.bind(level,pos,face,node);
        m.markDirty();p.displayClientMessage(msg("bound",pos.toShortString()),false);
        e.setCanceled(true);e.setCancellationResult(InteractionResult.SUCCESS);
    }
    private static IGridNode node(ServerLevel l,BlockPos p,Direction face) {
        if(!loaded(l,p))return null;
        var entity=l.getBlockEntity(p);
        if(entity instanceof IPartHost host) {
            var part=host.getPart(face);
            if(part==null)part=host.getPart(null);
            if(part!=null&&part.getGridNode()!=null)return part.getGridNode();
        }
        if(MetaMachine.getMachine(l,p) instanceof MEIOPartMachine me)return me.getMainNode().getNode();
        return GridHelper.getExposedNode(l,p,face);
    }
    BlockPos pos;
    Direction face=Direction.UP;
    String dimension="";
    private UUID nodeOwner;
    private String hostId="";
    private static String host(ServerLevel l,BlockPos p) {
        return net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(l.getBlockState(p).getBlock()).toString();
    }
    void bind(ServerLevel l,BlockPos p,Direction side,IGridNode n) {
        pos=p.immutable();face=side;dimension=l.dimension().location().toString();nodeOwner=n.getOwningPlayerProfileId();hostId=host(l,p);
    }
    void clear(){pos=null;dimension="";nodeOwner=null;hostId="";}
    void write(CompoundTag root) {
        if(pos==null)return;
        root.putLong("anchor",pos.asLong());root.putByte("face",(byte)face.ordinal());
        root.putString("level",dimension);root.putString("host",hostId);
        if(nodeOwner!=null)root.putUUID("profile",nodeOwner);
    }
    void read(CompoundTag root) {
        clear();if(!root.contains("anchor",Tag.TAG_LONG))return;
        pos=BlockPos.of(root.getLong("anchor"));dimension=root.getString("level");face=Direction.from3DDataValue(root.getByte("face"));
        hostId=root.getString("host");nodeOwner=root.hasUUID("profile")?root.getUUID("profile"):null;
    }
    Connection resolve(ServerLevel l) {
        if(pos==null || !l.dimension().location().toString().equals(dimension))return null;
        var n=node(l,pos,face);
        if(n==null||!n.isActive()||!Objects.equals(nodeOwner,n.getOwningPlayerProfileId())||!hostId.equals(host(l,pos)))return null;
        var service=n.getGrid().getStorageService();
        return new Connection(service.getInventory(),IActionSource.ofMachine(()->n),service.getCachedInventory());
    }
    record Connection(MEStorage storage,IActionSource source,KeyCounter cache) {
        long take(AEKey key,long amount,boolean simulate){
            return amount<=0?0:storage.extract(key,amount,simulate?Actionable.SIMULATE:Actionable.MODULATE,source);
        }
        long put(AEKey key,long amount){return storage.insert(key,amount,Actionable.MODULATE,source);}
        Set<AEKey> infinite() {
            Set<AEKey> keys=new HashSet<>();
            var graph=StorageGraphManager.snapshot(storage);
            if(graph!=null) for(var s:graph.sources()){
                if(s.kind()!=SourceKind.INFINITE&&s.kind()!=SourceKind.INFINITE_EXACT)continue;
                var tmp=new KeyCounter();
                for(var v:s.views())v.getAvailableStacks(tmp);
                if(s.views().isEmpty()&&s.physical()!=null)s.physical().getAvailableStacks(tmp);
                for(var e:tmp)if(e.getKey() instanceof AEItemKey)keys.add(e.getKey());
            }
            return keys;
        }
    }
}
