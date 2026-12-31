package com.gtl.enhancedcore.common.builddesk;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Block;
import net.minecraftforge.registries.ForgeRegistries;
import java.util.*;
import static com.gtl.enhancedcore.common.builddesk.HatchCatalog.id;

/** Private library of relative choices. No stack serialization or master/network identifiers. */
final class HatchPresets {
    private static final String LIBRARY="EnhancedHatchLayouts";
    private final ServerPlayer owner;
    HatchPresets(ServerPlayer owner) { this.owner=owner; }
    ListTag list() { return owner.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG).getList(LIBRARY,Tag.TAG_COMPOUND); }
    private void store(ListTag list) {
        var user=owner.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG);
        user.put(LIBRARY,list);
        owner.getPersistentData().put(Player.PERSISTED_NBT_TAG,user);
    }
    private boolean usable(String name,int except) {
        var book=list();
        if (name.isBlank() || name.length()>32) return false;
        for (int i=0;i<book.size();i++) if (i!=except && name.equals(book.getCompound(i).getString("name"))) return false;
        return true;
    }
    boolean rename(int i,String name) {
        var book=list();
        if (!usable(name,i) || i<0 || i>=book.size()) return false;
        book.getCompound(i).putString("name",name);
        store(book); return true;
    }
    void toggle(int i) {
        var book=list();
        if (i<0 || i>=book.size()) return;
        var entry=book.getCompound(i);
        entry.putBoolean("off",!entry.getBoolean("off"));
        store(book);
    }
    boolean save(HatchPlan plan,String name) {
        var book=list();
        if (book.size()>=32 || !usable(name,-1) || plan.hasBadLocks()) return false;
        for (var e:plan.wanted.entrySet()) {
            long placed=plan.assigned.values().stream().filter(p->p.block()==e.getKey()).count();
            if (placed+plan.held.getOrDefault(e.getKey(),0)<e.getValue()) return false;
        }
        var entry=new CompoundTag();
        var ports=new ListTag();
        for (var site:plan.sites.values()) {
            var port=plan.assigned.get(site.local());
            Block b=site.installed()!=null ? site.installed() : port==null?null:port.block();
            if (b==null) continue;
            var t=new CompoundTag();
            t.putString("block",id(b));
            t.putLong("at",site.local().asLong());
            t.putInt("face",port==null ? plan.geo.localFace(site.facing()) : port.face());
            t.putBoolean("lock",port!=null && port.locked());
            t.putBoolean("unbound",AdaptivePlacement.NONE.equals(plan.bindings.get(b)));
            ports.add(t);
        }
        if (ports.isEmpty() || ports.size()>1024) return false;
        entry.putString("name",name);
        entry.put("ports",ports);
        entry.putLongArray("skip",plan.excluded.stream().mapToLong(BlockPos::asLong).toArray());
        if (book.sizeInBytes()+entry.sizeInBytes()>1_000_000) return false;
        book.add(entry); store(book); return true;
    }

    boolean apply(HatchPlan plan,int i) {
        var book=list();
        if (i<0 || i>=book.size()) return false;
        var entry=book.getCompound(i);
        if (entry.getBoolean("off")) return false;
        var ports=entry.getList("ports",Tag.TAG_COMPOUND);
        var request=new LinkedHashMap<BlockPos,HatchPlan.Port>();
        var intent=new HashSet<Block>();
        var legacy=new HashMap<>(plan.held);
        var converted=new LinkedHashMap<Block,Block>();
        for (int j=0;j<ports.size();j++) {
            var value=ports.getCompound(j);
            var key=ResourceLocation.tryParse(value.getString("block"));
            Block b=key==null?null:ForgeRegistries.BLOCKS.getValue(key);
            int face=value.getInt("face");
            if (!(b instanceof com.gregtechceu.gtceu.api.block.IMachineBlock) || face<0 || face>5) return false;
            if (HatchCatalog.retired(b)) {
                if (legacy.getOrDefault(b,0)>0) legacy.merge(b,-1,Integer::sum);
                else {
                    var current=HatchCatalog.current(b);
                    if (plan.catalog.types.containsKey(current)) {
                        converted.put(b,current);
                        b=current;
                    }
                }
            }
            request.put(BlockPos.of(value.getLong("at")),new HatchPlan.Port(b,face,value.getBoolean("lock")));
            if (value.getBoolean("unbound")) intent.add(b);
        }
        plan.reset(false);
        plan.unboundIntent.addAll(intent);
        plan.conversions.putAll(converted);
        for (long packed:entry.getLongArray("skip")) {
            var loc=BlockPos.of(packed);
            if (plan.sites.containsKey(loc)) plan.excluded.add(loc);
        }
        var credit=new HashMap<>(plan.held);
        for (var e:request.entrySet()) {
            var site=plan.sites.get(e.getKey());
            if (site!=null && site.installed()==e.getValue().block()) credit.merge(site.installed(),-1,Integer::sum);
        }
        for (var e:request.entrySet()) {
            var site=plan.sites.get(e.getKey());
            var port=e.getValue();
            plan.wanted.merge(port.block(),1,Integer::sum);
            if (site!=null && site.installed()==port.block()) {
                if (port.locked() && port.face()!=plan.geo.localFace(site.facing())) plan.pins.put(e.getKey(),port);
                continue;
            }
            if (!port.locked() && credit.getOrDefault(port.block(),0)>0) { credit.merge(port.block(),-1,Integer::sum); continue; }
            if (port.locked() || site!=null && site.fits(port.block())) plan.pins.put(e.getKey(),port);
        }
        plan.solve();
        return true;
    }
}
