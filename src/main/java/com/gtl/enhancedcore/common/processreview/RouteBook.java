package com.gtl.enhancedcore.common.processreview;

import com.gtl.enhancedcore.GTLEnhancedcore;
import java.util.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;
import org.gtlcore.gtlcore.integration.ae2.graph.GtlPatternCatalog;

/** Server ledger. The mutable records and live block references never reach AE's worker threads. */
final class RouteBook extends SavedData {
    private static final int MAX_ACTIVE=2048, KEEP_RESTORED=128;
    private static final String KEY="gtl_enhancedcore_process_routes";
    private final List<RouteRule> records=new ArrayList<>();
    private final Map<RouteRule,RoutePlans.Link> live=new LinkedHashMap<>();
    private int cursor, revision, outstanding;
    private boolean incomplete;

    static RouteBook get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(RouteBook::load,RouteBook::new,KEY);
    }

    List<RouteRule> history() { return List.copyOf(records); }
    int revision() { return revision; }
    boolean active(RouteRule rule) { return live.containsKey(rule); }
    boolean needsChecks() { return outstanding>0; }

    /** A rule spans separate SavedData and block saves. Keep both endpoints pinned across sorts. */
    BitSet protectedSlots(String dimension, net.minecraft.core.BlockPos pos, int size) {
        var result=new BitSet(size);
        if (incomplete) result.set(0,size);
        for (var rule:records) if (rule.restored==0) {
            protect(rule.target.address(),dimension,pos,size,result);
            for (var from:rule.origins) protect(from.address(),dimension,pos,size,result);
        }
        return result;
    }
    private static void protect(RouteSite.Address address,String dim,net.minecraft.core.BlockPos pos,int size,BitSet slots) {
        if (address.dimension().equals(dim) && address.pos().equals(pos) && address.slot()>=0 && address.slot()<size)
            slots.set(address.slot());
    }

    PatternQuery.Why routing(RouteSite.Address where, ReviewAccess.Source source, net.minecraft.world.item.ItemStack stack) {
        if (outstanding==0) return null;
        for (var rule:records) if (rule.restored==0) for (var old:rule.origins)
            if (where.equals(old.address()) && old.fingerprint().equals(RouteSite.digest(source.owner(),stack)))
                return active(rule) ? PatternQuery.Why.RETIRED : PatternQuery.Why.FALLBACK;
        return null;
    }

    static RouteBook load(CompoundTag nbt) {
        var result=new RouteBook();
        var list=nbt.getList("routes",Tag.TAG_COMPOUND);
        try {
            if (nbt.getInt("schema")!=1 || !nbt.contains("routes",Tag.TAG_LIST) || list.size()>MAX_ACTIVE+KEEP_RESTORED)
                throw new IllegalArgumentException("Unexpected route data");
            for (int i=0;i<list.size();i++) result.records.add(RouteRule.load(list.getCompound(i)));
            result.outstanding=(int)result.records.stream().filter(r->r.restored==0).count();
            if (result.outstanding>MAX_ACTIVE) throw new IllegalArgumentException("Too many active routes");
        } catch (RuntimeException bad) {
            result.records.clear();
            result.outstanding=0;
            result.incomplete=true;
            GTLEnhancedcore.LOGGER.warn("Ignoring unreadable process routes. Original patterns remain available",bad);
        }
        return result;
    }

    @Override public CompoundTag save(CompoundTag nbt) {
        var list=new ListTag();
        for (var rule:records) list.add(rule.save());
        nbt.putInt("schema",1); nbt.put("routes",list);
        return nbt;
    }

    void invalidate() {
        records.forEach(RouteRule::reset);
        revision++;
        if (!live.isEmpty()) {
            live.clear();
            publish();
        }
    }

    /** Refresh over a bounded number of links per tick. No chunk requests or graph walks. */
    void tick(MinecraftServer server, ReviewIndex index, long until) {
        if (records.isEmpty()) return;
        boolean dirty=false;
        int now=server.getTickCount();
        int checked=0;
        for (int i=0;i<records.size() && checked<16;i++) {
            if (cursor>=records.size()) cursor=0;
            var rule=records.get(cursor++);
            if (rule.restored!=0 || rule.retryAt!=0 && now-rule.retryAt<0) continue;
            checked++;
            RoutePlans.Link link=null;
            try { link=rule.check(server,index,false); }
            catch (RuntimeException invalid) {
                if (live.containsKey(rule)) GTLEnhancedcore.LOGGER.warn("Restoring normal planning for {}",rule.recipe,invalid);
            }
            if (link==null) {
                if (live.remove(rule)!=null) dirty=true;
                rule.reset();
                rule.retryAt=now+10;
            } else if (!link.equals(live.get(rule))) {
                rule.retryAt=0;
                live.put(rule,link);
                dirty=true;
            }
            if (System.nanoTime()>=until) break;
        }
        if (dirty) publish();
    }

    RetireData.Status validate(Collection<RouteRule> selected, boolean restoring) {
        if (incomplete) return RetireData.Status.FAILED;
        if (selected.isEmpty()) return RetireData.Status.EMPTY;
        if (restoring) {
            for (var rule:selected) if (rule.restored!=0 || !records.contains(rule)) return RetireData.Status.CHANGED;
            return RetireData.Status.READY;
        }
        var origins=new HashSet<RouteSite>();
        var targets=new HashSet<RouteSite>();
        for (var rule:records) if (rule.restored==0) {
            origins.addAll(rule.origins);
            targets.add(rule.target);
        }
        if (outstanding+selected.size()>MAX_ACTIVE) return RetireData.Status.LIMIT;
        for (var rule:selected) {
            if (origins.contains(rule.target)) return RetireData.Status.CONFLICT;
            targets.add(rule.target);
            for (var source:rule.origins)
                if (!origins.add(source) || targets.contains(source)) return RetireData.Status.CONFLICT;
        }
        return RetireData.Status.READY;
    }

    /** All checks precede this single server-thread publication. Restoring needs no replacement machine. */
    void apply(Map<RouteRule,RoutePlans.Link> selected, boolean restoring) {
        long now=System.currentTimeMillis();
        for (var rule:selected.keySet()) {
            if (restoring) {
                rule.restored=now;
                rule.reset();
                live.remove(rule);
            } else {
                rule.committed(now);
                live.put(rule,Objects.requireNonNull(selected.get(rule)));
                records.add(rule);
            }
        }
        if (restoring) {
            var archived=records.stream().filter(r->r.restored!=0)
                    .sorted(Comparator.comparingLong(r->-r.restored)).skip(KEEP_RESTORED).toList();
            records.removeAll(archived);
        }
        outstanding+=restoring ? -selected.size() : selected.size();
        revision++;
        setDirty();
        publish();
    }

    private void publish() {
        revision++;
        RoutePlans.publish(live.values());
        // The graph planner retains normalized candidates across requests, including when the grid did not change.
        GtlPatternCatalog.dataReloaded();
    }
}
