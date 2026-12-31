package com.gtl.enhancedcore.common.builddesk;

import appeng.api.stacks.AEItemKey;
import com.gtl.enhancedcore.integration.terminal.LampPlacement;

import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IMultiPart;
import com.gregtechceu.gtceu.api.pattern.TraceabilityPredicate;
import com.gregtechceu.gtceu.api.pattern.predicates.SimplePredicate;
import com.gtl.enhancedcore.common.detection.DeskGeometry;
import com.gtl.enhancedcore.common.recipe.iv.IvBuffers;
import com.gtl.enhancedcore.common.recipe.iv.IvNativeHatches;
import com.gtl.enhancedcore.mixin.gtceu.MultiblockPartControllerPositionsAccessor;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import org.gtlcore.gtlcore.common.item.UltimateTerminalBehavior.AutoBuildSetting;
import java.util.*;
import static com.gtl.enhancedcore.common.builddesk.DeskPage.tr;
import static com.gtl.enhancedcore.common.builddesk.HatchCatalog.*;

/** Project one live controller into replaceable sockets and immutable installed parts.
 * Counters are keyed by the native predicate object, never by the display role. */
final class HatchPlan {
    record Site(int layer,BlockPos local,BlockPos pos,BlockState before,Options options,Block installed,
                Direction facing,boolean blocked) {
        boolean free() { return installed==null && !blocked; }
        boolean fits(Block b) { return free() && options.ports().containsKey(b); }
        Block shell() { return before.isAir() ? options.body()==null?null:options.body().getBlock() : before.getBlock(); }
    }
    // Only empty cells with alternative, counted solid branches need reconciliation.
    record Flexible(int slice,BlockPos pos,Options options) {}
    private final List<Flexible> flexible=new ArrayList<>();
    private final Map<BlockPos,BlockState> chosenBodies=new HashMap<>();
    private boolean bodiesReady;
    record Port(Block block, int face, boolean locked) {}
    record Change(BlockPos pos, BlockState before, BlockState after, Direction facing) {
        boolean port() { return facing!=null; }
    }
    record Key(SimplePredicate rule,int layer) {
        int max() { return layer<0?rule.maxCount:rule.maxLayerCount; }
        int min() { return layer<0?rule.minCount:rule.minLayerCount; }
    }

    final DeskGeometry geo;
    final HatchCatalog catalog;
    final ServerPlayer player;
    final Map<BlockPos,Site> sites=new LinkedHashMap<>();
    final Map<Block,Block> conversions=new LinkedHashMap<>();
    final Map<Block,Integer> held=new LinkedHashMap<>(), wanted=new LinkedHashMap<>();
    final Map<BlockPos,Port> pins=new LinkedHashMap<>(), assigned=new LinkedHashMap<>();
    final Set<BlockPos> excluded=new HashSet<>();
    private final Map<BlockPos,Change> body=new LinkedHashMap<>();
    private final Map<AEItemKey,Integer> bodyCost=new LinkedHashMap<>();
    private final Map<BlockState,AEItemKey> materials=new IdentityHashMap<>();
    final List<Component> manualReasons=new ArrayList<>();
    final Map<BlockPos,Change> changes=new LinkedHashMap<>();
    final Map<AEItemKey,Integer> cost=new LinkedHashMap<>(), returns=new LinkedHashMap<>();
    final Map<Key,Integer> baseline=new LinkedHashMap<>(), used=new HashMap<>();
    // Large machines offer hundreds of variants for the same casing. Store each socket once.
    private final IdentityHashMap<Options,List<Site>> freeGroups = new IdentityHashMap<>();
    private final Map<Block,List<List<Site>>> sockets = new HashMap<>();
    private static final int MAX_SITES = 131072;
    final Map<Block,Integer> capacities=new HashMap<>();
    final Map<Block,AdaptivePlacement.Stick> bindings=new HashMap<>();
    final Map<Block,AdaptivePlacement.Grant> checked=new HashMap<>();
    final Set<Block> unboundIntent=new HashSet<>();
    int manual;
    Component obstacle, error;
    private final DeskGeometry.Probe existing;
    private final Map<BlockPos,BlockState> occupied=new HashMap<>();

    HatchPlan(ServerPlayer p,DeskGeometry geometry,AutoBuildSetting setting) {
        geo=geometry;
        player=p;
        catalog=new HatchCatalog(geo,setting);
        existing=geo.new Probe();
    }

    private void issue(String key,BlockPos pos) {
        manual++;
        if (manualReasons.size()<32) manualReasons.add(tr(key,pos.toShortString()));
        if (obstacle==null) obstacle=manualReasons.getFirst();
    }

    boolean scan(int slice,BlockPos local,BlockPos pos,TraceabilityPredicate trace) {
        if (!DeskAccess.ready(geo.level,pos)) { issue("unloaded",pos); return false; }
        var state=geo.level.getBlockState(pos);
        if (trace.isController || pos.equals(geo.origin)) return true;
        if (trace.isAir()) {
            if (!state.isAir()) issue("conflict",pos);
            return true;
        }
        var opt=catalog.get(trace);
        // A zero-match minimum is just as binding as a partially satisfied one.
        increment(baseline,trace.limited,slice,0);
        boolean air=state.isAir();
        if (air && opt.bodyChoices().size()>1 && !trace.limited.isEmpty())
            flexible.add(new Flexible(slice,pos,opt));
        var machine=state.hasBlockEntity()?MetaMachine.getMachine(geo.level,pos):null;
        boolean part=machine instanceof IMultiPart;
        boolean socket=!opt.ports().isEmpty();
        boolean busy=socket && geo.shared(pos);
        if (part && machine instanceof MultiblockPartControllerPositionsAccessor a)
            busy|=a.enhancedcore$getControllerPositions().stream().anyMatch(other->!other.equals(geo.origin));
        boolean valid=air || existing.match(slice,pos,trace,null);
        boolean wrong=!air && (!valid || part && !opt.ports().containsKey(state.getBlock()));
        if (!air) occupied.put(pos,state);
        if (socket) {
            if (sites.size()>=MAX_SITES) { issue("too_many",pos); return false; }
            boolean fixed=!air && !part && (state.hasBlockEntity() || !opt.bodies().containsKey(state.getBlock())
                    || !state.getFluidState().isEmpty() || state.getDestroySpeed(geo.level,pos)<0);
            boolean blocked=wrong || busy || fixed || !DeskAccess.allowed(player,pos,!part);
            var site=new Site(slice,local,pos,state,opt,part?state.getBlock():null,
                    part?machine.getFrontFacing():geo.outward(local),blocked);
            sites.put(local,site);
            if (part) {
                held.merge(state.getBlock(),1,Integer::sum);
                if (!busy && !wrong) pins.put(local,new Port(state.getBlock(),geo.localFace(site.facing),true));
            } else if (site.free()) {
                freeGroups.computeIfAbsent(opt, options -> {
                    List<Site> group = new ArrayList<>();
                    for (Block b : options.ports().keySet()) {
                        if (catalog.types.containsKey(b)) sockets.computeIfAbsent(b, ignored -> new ArrayList<>()).add(group);
                    }
                    return group;
                }).add(site);
            }
            if (busy && part && !((IMultiPart)machine).canShared()) issue("shared",pos);
            if (blocked && air) issue("protected",pos);
        } else if (air) {
            if (opt.body()==null) issue("manual",pos);
            else {
                body.put(pos,new Change(pos,state,opt.body(),null));
                bodyCost.merge(material(opt.body()),1,Integer::sum);
            }
        }
        if (wrong) issue("conflict",pos);
        Block base=air ? opt.body()==null?null:opt.body().getBlock():state.getBlock();
        increment(baseline,part?opt.ports().get(base):opt.bodies().get(base),slice,1);
        return true;
    }

    boolean unchanged(BlockPos pos,BlockState now) {
        BlockState old=occupied.get(pos);
        if (old==null) return now.isAir();
        if (old==now) return true;
        return old.is(now.getBlock()) && old.hasProperty(com.gregtechceu.gtceu.api.block.BlockProperties.SERVER_TICK)
                && old.setValue(com.gregtechceu.gtceu.api.block.BlockProperties.SERVER_TICK,
                now.getValue(com.gregtechceu.gtceu.api.block.BlockProperties.SERVER_TICK))==now;
    }

    void reset(boolean read) {
        clear(read);
        solve();
    }

    void clear(boolean read) {
        wanted.clear(); conversions.clear(); bindings.clear(); unboundIntent.clear(); pins.clear(); excluded.clear();
        if (read) wanted.putAll(held);
        capacities.clear();
    }

    private static void increment(Map<Key,Integer> map,List<SimplePredicate> rules,int layer,int n) {
        if (rules==null) return;
        for (var rule:rules) {
            if (rule.minCount>=0 || rule.maxCount>=0) map.merge(new Key(rule,-1),n,Integer::sum);
            if (rule.minLayerCount>=0 || rule.maxLayerCount>=0) map.merge(new Key(rule,layer),n,Integer::sum);
        }
    }

    private BlockState fill(Site s) { return chosenBodies.getOrDefault(s.pos,s.options.body()); }
    private Block shell(Site s) {
        return s.before.isAir() ? fill(s)==null?null:fill(s).getBlock() : s.before.getBlock();
    }

    // Number of violations contributed by this key. A switch may cure either a global
    // limit or the current aisle's limit, but cannot create a new violation elsewhere.
    private static int violation(Key k,int n) {
        return Math.max(0,k.min()-n)+(k.max()<0?0:Math.max(0,n-k.max()));
    }
    private int improvement(Options o,int layer,BlockState a,BlockState b) {
        var delta=new HashMap<Key,Integer>();
        increment(delta,o.bodies().get(a.getBlock()),layer,-1);
        increment(delta,o.bodies().get(b.getBlock()),layer,1);
        int gain=0;
        for(var e:delta.entrySet()) {
            if(e.getValue()==0) continue;
            var k=e.getKey(); int n=baseline.getOrDefault(k,0);
            int step=violation(k,n)-violation(k,n+e.getValue());
            if(step<0) return -1;
            gain+=step;
        }
        return gain;
    }
    // Scan the whole structure first: an already installed coil on the final alternative
    // satisfies the same quota as a coil on the first. Never move an existing block.
    private void reconcileBodies() {
        if (bodiesReady) return;
        bodiesReady=true;
        // Reverse stable traversal preserves the original preferred block on the first
        // legal cells; casing alternatives replace only the surplus. No world writes.
        for (int i=flexible.size()-1;i>=0;i--) {
            var s=flexible.get(i);var o=s.options;var from=o.body();var best=from;
            int max=0;
            for (var to:o.bodyChoices()) if (to!=from) {
                int gain=improvement(o,s.slice,from,to);
                if (gain>max) { max=gain;best=to; }
            }
            if (best==from) continue;
            increment(baseline,o.bodies().get(from.getBlock()),s.slice,-1);
            increment(baseline,o.bodies().get(best.getBlock()),s.slice,1);
            chosenBodies.put(s.pos,best);
            var old=body.get(s.pos);
            if(old!=null) {
                body.put(s.pos,new Change(s.pos,old.before,best,null));
                bodyCost.compute(material(from),(k,v)->v==null||v<=1?null:v-1);
                bodyCost.merge(material(best),1,Integer::sum);
            }
        }
        flexible.clear();
    }

    private void apply(Site site,Block b,int delta) {
        increment(used,site.options.bodies().get(shell(site)),site.layer,-delta);
        increment(used,site.options.ports().get(b),site.layer,delta);
    }
    private int score(Site s,Block b) {
        if (!s.fits(b) || assigned.containsKey(s.local) || excluded.contains(s.local)) return Integer.MIN_VALUE;
        int score=shell(s)==null?100000:0;
        for (var r:s.options.ports().get(b)) {
            int n=used.getOrDefault(new Key(r,-1),0), k=used.getOrDefault(new Key(r,s.layer),0);
            if (r.maxCount>=0 && n>=r.maxCount || r.maxLayerCount>=0 && k>=r.maxLayerCount) return Integer.MIN_VALUE;
            if (r.minLayerCount>k) score+=40000;
            if (r.minCount>n) score+=10000;
        }
        for (var rule:s.options.bodies().getOrDefault(shell(s),List.of())) {
            if (rule.minCount>0 && used.getOrDefault(new Key(rule,-1),0)<=rule.minCount ||
                    rule.minLayerCount>0 && used.getOrDefault(new Key(rule,s.layer),0)<=rule.minLayerCount)
                return Integer.MIN_VALUE;
        }
        return score;
    }

    private int count(Block b) { return Math.max(wanted.getOrDefault(b,0),held.getOrDefault(b,0)); }
    private void conflict(Component why) { if (error==null) error=why; }

    boolean badLock(BlockPos at,Port pin) {
        if (!pin.locked()) return false;
        var site=sites.get(at);
        if (site!=null && site.installed()==pin.block()) return geo.localFace(site.facing())!=pin.face();
        return !pin.equals(assigned.get(at));
    }
    boolean hasBadLocks() { return pins.entrySet().stream().anyMatch(e->badLock(e.getKey(),e.getValue())); }
    void releaseBadLocks() { pins.entrySet().removeIf(e->badLock(e.getKey(),e.getValue())); }

    void solve() {
        solve(true,null);
        // Imported unlocked sites are preferences. Retry on the new geometry with only hard locks.
        if (error!=null && obstacle==null && pins.values().stream().anyMatch(p->!p.locked())) solve(false,null);
    }

    boolean offers(Block b) {
        return catalog.types.containsKey(b) && sockets.containsKey(b);
    }

    // Favorites are soft targets. Only the loadout path may trim excess counts.
    // Required slots, per-layer minima, casing counts and the final predicate probe remain mandatory.
    void fit(Map<Block,Integer> skipped) { solve(false,skipped); }

    private void solve(boolean preferred, Map<Block,Integer> skipped) {
        capacities.clear();
        assigned.clear(); changes.clear(); cost.clear(); returns.clear(); checked.clear();
        reconcileBodies();
        used.clear(); used.putAll(baseline);
        error=obstacle;
        var pending=new LinkedHashMap<Block,Integer>();
        Set<Block> blocks=new LinkedHashSet<>(held.keySet());
        blocks.addAll(wanted.keySet());
        int threads=0;
        boolean normal=false,isolation=false;
        for (var b:blocks) {
            int n=count(b);
            if (n<=0) continue;
            if (thread(b)) threads+=n;
            if (isolated(b)) isolation=true;
            else if (IvNativeHatches.materials(b)) normal=true;
            int add=n-held.getOrDefault(b,0);
            if (add>0) {
                if (!catalog.types.containsKey(b)) conflict(tr(retired(b)?"retired":"wrong_part",b.getName()));
                else pending.put(b,add);
            }
        }
        if (threads>1) conflict(tr("thread_limit"));
        if (normal && isolation && IvBuffers.targetController(geo.controller)) conflict(tr("exclusive"));
        for (var e:pins.entrySet().stream().sorted(Comparator.comparing(p->!p.getValue().locked())).toList()) {
            Site site=sites.get(e.getKey());
            Port port=e.getValue();
            if (!preferred && !port.locked()) continue;
            if (site!=null && site.installed==port.block) {
                if (badLock(site.local,port)) conflict(tr("locked",site.local.toShortString()));
                continue;
            }
            if (site==null || !site.fits(port.block) || pending.getOrDefault(port.block,0)<=0
                    || score(site,port.block)==Integer.MIN_VALUE) {
                if (port.locked()) conflict(tr("locked",e.getKey().toShortString()));
                continue;
            }
            assigned.put(site.local,port); apply(site,port.block,1); pending.merge(port.block,-1,Integer::sum);
        }
        // Dedicated and mandatory slots before optional slots, tightest domains first within each pass.
        var order=new ArrayList<>(pending.keySet());
        order.sort(Comparator.comparingInt(b -> sockets.getOrDefault(b,List.of()).stream().mapToInt(List::size).sum()));
        for (int pass=0;pass<2;pass++) for (Block b:order) {
            while (pending.get(b)>0) {
                Site best=null;
                int max=Integer.MIN_VALUE;
                for (var group:sockets.getOrDefault(b,List.of())) for (var site:group) {
                    int priority=score(site,b);
                    if (priority>max || (priority==max && best!=null
                            && site.pos.distSqr(geo.origin)<best.pos.distSqr(geo.origin))) {
                        max=priority; best=site;
                    }
                }
                if (pass==0 && max<=0) break;
                if (best==null) {
                    if (skipped == null) conflict(blocked(b,pending.get(b)));
                    else {
                        int rest = pending.get(b);
                        skipped.merge(b,rest,Integer::sum);
                        int fitted = count(b)-rest;
                        if (fitted == 0) wanted.remove(b);
                        else wanted.put(b,fitted);
                    }
                    break;
                }
                pending.merge(b,-1,Integer::sum);
                apply(best,b,1);
                assigned.put(best.local,new Port(b,geo.localFace(best.facing),false));
            }
        }
        // A plus/minus click only changes sockets. Reuse the surveyed bill for the fixed body.
        cost.putAll(bodyCost);
        for (var s:sites.values()) {
            var port=assigned.get(s.local);
            if (port!=null) {
                var face=geo.worldFace(port.face);
                BlockState state=orient(port.block.defaultBlockState(),face);
                if (state==null) { conflict(tr("face",s.pos.toShortString())); continue; }
                add(new Change(s.pos,s.before,state,face));
            } else if (s.before.isAir()) {
                if (fill(s)==null) conflict(tr("required",s.pos.toShortString()));
                else if (!s.blocked) add(new Change(s.pos,s.before,fill(s),null));
            }
        }
        for (var e:used.entrySet()) {
            Key key=e.getKey();
            int n=e.getValue();
            if (n<key.min() || key.max()>=0 && n>key.max())
                conflict(tr("constraint",geo.ruleName(key.rule),key.layer<0?tr("whole"):tr("slice",key.layer+1),
                        n,Math.max(0,key.min()),key.max()<0?"∞":key.max()));
        }
    }

    private Component blocked(Block b,int remaining) {
        for (var group:sockets.getOrDefault(b,List.of())) for (var site:group) {
            if (assigned.containsKey(site.local) || excluded.contains(site.local)) continue;
            for (boolean shell:List.of(false,true)) {
                var rules=shell?site.options.bodies().getOrDefault(shell(site),List.of()):site.options.ports().get(b);
                for (var rule:rules) for (int layer:new int[]{site.layer,-1}) {
                    Key key=new Key(rule,layer);
                    int count=used.getOrDefault(key,0);
                    if (shell ? key.min()<=0 || count>key.min() : key.max()<0 || count<key.max()) continue;
                    return tr(shell?"casing_limit":"shared_limit",b.getName(),
                            layer<0?tr("whole"):tr("slice",layer+1),geo.ruleName(rule),shell?key.min():key.max());
                }
            }
        }
        return tr("no_room",b.getName(),remaining,capacity(b));
    }

    int capacity(Block b) {
        return capacities.computeIfAbsent(b,key->{
            int cap=held.getOrDefault(b,0);
            for (var part:assigned.values()) if (part.block==b) cap++;
            if (thread(b)) {
                if (cap>0) return 1;
                if (held.keySet().stream().anyMatch(HatchCatalog::thread)
                        || assigned.values().stream().anyMatch(p->thread(p.block))) return 0;
            }
            var saved=new HashMap<>(used);
            groups: for (var group:sockets.getOrDefault(b,List.of())) for (var s:group) {
                if (score(s,b)==Integer.MIN_VALUE) continue;
                apply(s,b,1); cap++;
                if (thread(b)) break groups;
            }
            used.clear(); used.putAll(saved);
            return cap;
        });
    }

    private static BlockState orient(BlockState s,Direction face) {
        if (s.getBlock() instanceof com.gregtechceu.gtceu.api.block.MetaMachineBlock machine
                && (s.hasProperty(BlockStateProperties.FACING) || s.hasProperty(BlockStateProperties.HORIZONTAL_FACING))
                && !machine.rotationState.test(face)) return null;
        if (s.hasProperty(BlockStateProperties.FACING)) return s.setValue(BlockStateProperties.FACING,face);
        if (s.hasProperty(BlockStateProperties.HORIZONTAL_FACING))
            return face.getAxis().isHorizontal()?s.setValue(BlockStateProperties.HORIZONTAL_FACING,face):null;
        return s;
    }

    int changeCount() { return body.size()+changes.size(); }
    Change changeAt(BlockPos at) { return changes.getOrDefault(at,body.get(at)); }
    List<Change> work() {
        var result=new ArrayList<Change>(changeCount());
        result.addAll(body.values());
        for (var change:changes.values()) if (!change.port()) result.add(change);
        for (var change:changes.values()) if (change.port()) result.add(change);
        return result;
    }
    private AEItemKey material(BlockState state) {
        return materials.computeIfAbsent(state,k->AEItemKey.of(LampPlacement.returnedStack(k)));
    }
    private void add(Change move) {
        changes.put(move.pos,move);
        cost.merge(material(move.after),1,Integer::sum);
        if (!move.before.isAir()) returns.merge(material(move.before),1,Integer::sum);
    }
}
