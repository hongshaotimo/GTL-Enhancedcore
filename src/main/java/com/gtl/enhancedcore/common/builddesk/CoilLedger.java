package com.gtl.enhancedcore.common.builddesk;

import appeng.api.config.Actionable;
import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.AEItemKey;
import appeng.api.storage.MEStorage;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraftforge.registries.ForgeRegistries;
import java.util.*;
import static com.gtl.enhancedcore.common.builddesk.HatchCatalog.id;

/** Per-dimension escrow survives a player logout, controller invalidation and terminal unload.
 * Each successful charge transfers exactly one reserved input to one pending return. */
final class CoilLedger extends SavedData {
    final Map<BlockPos,Order> orders=new HashMap<>();
    static CoilLedger of(ServerLevel world) {
        return world.getDataStorage().computeIfAbsent(CoilLedger::read,CoilLedger::new,"gtl_enhancedcore_coil_escrow");
    }
    record Cell(BlockPos pos, String before, String after, String original) {
        Cell(BlockPos pos,BlockState old,Block replacement) { this(pos,id(old.getBlock()),id(replacement),old.toString()); }
        boolean matches(BlockState state,boolean done) {
            return done ? state.is(block(after)) : original.equals(state.toString()) && state.is(block(before));
        }
        CompoundTag save() {
            var t=new CompoundTag();
            t.putLong("pos",pos.asLong()); t.putString("before",before); t.putString("after",after);
            t.putString("state",original); return t;
        }
    }
    static Block block(String key) { return ForgeRegistries.BLOCKS.getValue(new ResourceLocation(key)); }
    static ItemStack stack(String key) { return new ItemStack(block(key)); }
    static int available(ServerPlayer p,MEStorage me,String key,int limit) {
        var item=stack(key);
        if (me!=null) return (int)me.extract(AEItemKey.of(item),limit,Actionable.SIMULATE,IActionSource.ofPlayer(p));
        int n=0;
        for (var s:p.getInventory().items) if (ItemStack.isSameItemSameTags(item,s)) n+=s.getCount();
        return n;
    }

    /** Check a single shadow inventory for all returns, including stacks of different old coils. */
    static boolean room(ServerPlayer p,MEStorage me,Map<String,Integer> incoming) {
        return room(p,me,incoming,Map.of());
    }

    static boolean room(ServerPlayer p,MEStorage me,Map<String,Integer> incoming,Map<String,Integer> withdrawal) {
        // Mirror reserve's slot order without touching real stacks. Taking the last new coil
        // from an otherwise full backpack can itself provide the slot for the old coils.
        var inv=p.getInventory().items.stream().map(ItemStack::copy).toList();
        if (me==null) for (var e:withdrawal.entrySet()) {
            int left=e.getValue();
            var requested=stack(e.getKey());
            for (var current:inv) {
                if (left<=0) break;
                if (!ItemStack.isSameItemSameTags(current,requested)) continue;
                int n=Math.min(left,current.getCount());
                current.shrink(n); left-=n;
            }
            if (left>0) return false;
        }
        int empty=(int)inv.stream().filter(ItemStack::isEmpty).count();
        for (var e:incoming.entrySet()) {
            int count=e.getValue(); var item=stack(e.getKey());
            if (me!=null) count-=(int)me.insert(AEItemKey.of(item),count,Actionable.SIMULATE,IActionSource.ofPlayer(p));
            if (count<=0) continue;
            for (var current:inv) if (ItemStack.isSameItemSameTags(current,item)) count-=current.getMaxStackSize()-current.getCount();
            empty-=Math.max(0,(count+item.getMaxStackSize()-1)/item.getMaxStackSize());
        }
        return empty>=0;
    }

    final class Order {
        final List<Cell> cells=new ArrayList<>();
        final Map<String,Integer> held=new LinkedHashMap<>(), returns=new LinkedHashMap<>();
        final UUID player;
        final BlockPos origin;
        final String machine;
        final boolean ae;
        CompoundTag layout=new CompoundTag();
        private java.lang.ref.WeakReference<MEStorage> destination=new java.lang.ref.WeakReference<>(null);
        int paid,warnings;
        boolean settling;
        BlockPos uncertain;
        Order(UUID owner,BlockPos origin,String machine,boolean ae) {
            this.player=owner; this.origin=origin; this.machine=machine; this.ae=ae;
        }
        boolean active() { return orders.get(origin)==this; }
        int left() { return held.values().stream().mapToInt(n->n).sum(); }
        int pending() { return returns.values().stream().mapToInt(n->n).sum(); }
        Map<String,Integer> amounts(boolean old) {
            Map<String,Integer> amounts=new LinkedHashMap<>();
            for (Cell c:cells) amounts.merge(old?c.before:c.after,1,Integer::sum);
            return amounts;
        }

        boolean reserve(ServerPlayer p,MEStorage me) {
            if (cells.isEmpty() || !player.equals(p.getUUID()) || ae!=(me!=null) || orders.containsKey(origin)) return false;
            var need=amounts(false);
            for (var e:need.entrySet()) if (available(p,me,e.getKey(),e.getValue())<e.getValue()) return false;
            if (!room(p,me,amounts(true),need)) return false;
            if (orders.putIfAbsent(origin,this)!=null) return false;
            destination=new java.lang.ref.WeakReference<>(me);
            settling=true; setDirty();
            for (var e:need.entrySet()) {
                int remaining=e.getValue();
                var item=stack(e.getKey());
                if (me!=null) {
                    int n=(int)me.extract(AEItemKey.of(item),remaining,Actionable.MODULATE,IActionSource.ofPlayer(p));
                    held.put(e.getKey(),n); remaining-=n;
                } else {
                    var inv=p.getInventory();
                    for (int i=0;i<inv.items.size() && remaining>0;i++) {
                        if (!ItemStack.isSameItemSameTags(inv.items.get(i),item)) continue;
                        int count=inv.removeItem(i,remaining).getCount();
                        held.merge(e.getKey(),count,Integer::sum); remaining-=count;
                    }
                }
                if (remaining!=0) { settle(p,null); return false; }
            }
            settling=false;
            return true;
        }

        boolean charge(Cell cell) {
            if (!active() || settling || paid>=cells.size() || cells.get(paid)!=cell || held.getOrDefault(cell.after,0)<=0) return false;
            held.merge(cell.after,-1,Integer::sum);
            returns.merge(cell.before,1,Integer::sum);
            paid++;
            setDirty();
            return true;
        }

        void inspect(BlockPos pos) { uncertain=pos.immutable(); setDirty(); }
        void warn(BlockPos pos) { warnings++; inspect(pos); }

        MEStorage returnTo(MEStorage current) { return current!=null && current==destination.get()?current:null; }
        boolean canFinish(ServerPlayer p,MEStorage current) {
            return active() && !settling && player.equals(p.getUUID()) && paid>=0 && paid<=cells.size()
                    && left()==cells.size()-paid && pending()==paid && room(p,returnTo(current),amounts(true));
        }
        void settle(ServerPlayer p,MEStorage me) {
            if (!active() || !p.getUUID().equals(player)) return;
            settling=true; setDirty();
            // An identical station position is not proof that a reconnected ME is the original network.
            me=returnTo(me);
            for (var bucket:List.of(returns,held)) for (var entry:bucket.entrySet()) {
                int n=entry.getValue();
                if (n<=0) continue;
                ItemStack item=stack(entry.getKey());
                if (item.isEmpty()) continue;
                if (me!=null && ae) {
                    int received=(int)me.insert(AEItemKey.of(item),n,Actionable.MODULATE,IActionSource.ofPlayer(p));
                    n-=received; entry.setValue(n);
                }
                while (n>0) {
                    int offer=Math.min(item.getMaxStackSize(),n);
                    var out=item.copyWithCount(offer);
                    // Inventory.add can void overflow for creative players. Cap the offer
                    // to actual space first and leave any remainder in SavedData.
                    if (p.isCreative() && !room(p,null,Map.of(entry.getKey(),offer))) break;
                    p.getInventory().add(out);
                    int sent=offer-out.getCount();
                    if (sent<=0) break;
                    n-=sent;entry.setValue(n);
                }
            }
            if (pending()==0 && left()==0) orders.remove(origin,this);
        }

        CompoundTag save() {
            var t=new CompoundTag();
            t.putUUID("owner",player); t.putLong("origin",origin.asLong()); t.putString("machine",machine);
            t.putBoolean("ae",ae); t.putInt("paid",paid); t.putInt("warnings",warnings);
            t.putBoolean("settling",settling); t.put("layout",layout.copy());
            if (uncertain!=null) t.putLong("inspect",uncertain.asLong());
            var list=new ListTag(); cells.forEach(cell->list.add(cell.save())); t.put("cells",list);
            var h=new CompoundTag(); held.forEach(h::putInt); t.put("held",h);
            var r=new CompoundTag(); returns.forEach(r::putInt); t.put("returns",r);
            return t;
        }
    }
    @Override public CompoundTag save(CompoundTag tag) {
        var list=new ListTag();
        orders.values().forEach(order->list.add(order.save()));
        tag.put("orders",list); return tag;
    }
    private static CoilLedger read(CompoundTag tag) {
        var ledger=new CoilLedger();
        for (var value:tag.getList("orders",10)) {
            var t=(CompoundTag)value;
            var order=ledger.new Order(t.getUUID("owner"),BlockPos.of(t.getLong("origin")),t.getString("machine"),t.getBoolean("ae"));
            order.paid=t.getInt("paid"); order.warnings=t.getInt("warnings"); order.layout=t.getCompound("layout").copy();
            order.settling=t.getBoolean("settling");
            if (t.contains("inspect")) order.uncertain=BlockPos.of(t.getLong("inspect"));
            for (var c:t.getList("cells",10)) {
                var point=(CompoundTag)c;
                order.cells.add(new Cell(BlockPos.of(point.getLong("pos")),point.getString("before"),
                        point.getString("after"),point.getString("state")));
            }
            var h=t.getCompound("held"); h.getAllKeys().forEach(k->order.held.put(k,h.getInt(k)));
            var r=t.getCompound("returns"); r.getAllKeys().forEach(k->order.returns.put(k,r.getInt(k)));
            ledger.orders.put(order.origin,order);
        }
        return ledger;
    }
}
