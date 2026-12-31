package com.gtl.enhancedcore.common.production;

import appeng.api.stacks.AEKey;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gtl.enhancedcore.common.recipe.iv.*;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.*;
import net.minecraft.resources.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import org.gtlcore.gtlcore.common.machine.multiblock.part.ae.MEPatternBufferPartMachine;

/**
 * Peer receipts are references, not a second inventory or second counter. A peer cannot
 * reissue for a missing order while its source chunk is unloaded. Never request that chunk.
 */
final class StockFence {
    private record Origin(UUID buffer, ResourceKey<Level> dimension, BlockPos pos) {}
    private record Claim(UUID order, AEKey key) {}
    private final Map<Claim,Origin> claims=new HashMap<>();
    void observe(PassiveHatch h,IvJob job,MEPatternBufferPartMachine b,AEKey key) {
        if(job.producer==null)return;
        var claim=new Claim(job.id,key);
        if(claims.containsKey(claim))return;
        claims.put(claim,new Origin(IvBuffers.state(b).identity,b.getLevel().dimension(),b.getPos().immutable()));
        h.markDirty();
    }
    private static boolean retired(ServerLevel level,Origin source,UUID order){
        var other=level.getServer().getLevel(source.dimension);
        if(other==null)return false;
        var pos=source.pos;
        var chunk=other.getChunkSource().getChunkNow(pos.getX()>>4,pos.getZ()>>4);
        if(chunk==null)return false;
        if(!(MetaMachine.getMachine(chunk,pos) instanceof MEPatternBufferPartMachine buffer))return true;
        var state=IvBuffers.state(buffer);
        return state!=null&&state.healthy()&&(!source.buffer.equals(state.identity)
                ||state.jobs.stream().noneMatch(j->j.id.equals(order)&&!j.done()));
    }
    Set<AEKey> unresolved(PassiveHatch h,Set<UUID> visible) {
        if(claims.isEmpty())return Set.of();
        Set<AEKey> waiting=new HashSet<>();
        for(var it=claims.entrySet().iterator();it.hasNext();){
            var e=it.next();
            if(visible.contains(e.getKey().order))continue;
            if(retired((ServerLevel)h.getLevel(),e.getValue(),e.getKey().order)){
                it.remove();h.markDirty();
            }else waiting.add(e.getKey().key);
        }
        return waiting;
    }
    ListTag save() {
        var entries=new ListTag();
        claims.forEach((claim,origin)->{
            var tag=new CompoundTag();
            tag.putUUID("order",claim.order);tag.put("target",claim.key.toTagGeneric());
            tag.putUUID("source",origin.buffer);tag.putLong("pos",origin.pos.asLong());
            tag.putString("dimension",origin.dimension.location().toString());entries.add(tag);
        });
        return entries;
    }
    void restore(ListTag entries) {
        claims.clear();
        for(var raw:entries){
            var tag=(CompoundTag)raw;
            var key=AEKey.fromTagGeneric(tag.getCompound("target"));
            var id=ResourceLocation.tryParse(tag.getString("dimension"));
            if(id==null||key==null||!tag.contains("pos",Tag.TAG_LONG))throw new IllegalArgumentException("Invalid order receipt");
            claims.put(new Claim(tag.getUUID("order"),key),new Origin(tag.getUUID("source"),
                    ResourceKey.create(Registries.DIMENSION,id),BlockPos.of(tag.getLong("pos"))));
        }
    }
}
