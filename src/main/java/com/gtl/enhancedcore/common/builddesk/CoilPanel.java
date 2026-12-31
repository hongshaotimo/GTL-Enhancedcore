package com.gtl.enhancedcore.common.builddesk;

import appeng.api.storage.MEStorage;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.feature.IRecipeLogicMachine;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IMultiController;
import com.gregtechceu.gtceu.api.pattern.MultiblockWorldSavedData;
import com.gregtechceu.gtceu.api.pattern.TraceabilityPredicate;
import com.gregtechceu.gtceu.api.pattern.predicates.SimplePredicate;
import com.gregtechceu.gtceu.common.block.CoilBlock;
import com.gtl.enhancedcore.common.acv.Acv1Coils;
import com.gtl.enhancedcore.common.config.GTLConfig;
import com.gtl.enhancedcore.common.detection.DeskGeometry;
import com.gtl.enhancedcore.common.machine.ClaimReplacementTerminalMachine;
import com.gtl.enhancedcore.common.util.BlockReplacementTransaction;
import it.unimi.dsi.fastutil.longs.LongSet;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import org.gtlcore.gtlcore.api.pattern.PatternRetryController;
import java.util.*;
import java.util.stream.Stream;
import static com.gtl.enhancedcore.common.builddesk.CoilLedger.*;
import static com.gtl.enhancedcore.common.builddesk.DeskPage.tr;
import static com.gtl.enhancedcore.common.builddesk.HatchCatalog.id;

/** Only confirmed, exclusively owned heating-coil predicates may originate a replacement. */
final class CoilPanel implements BuildDesk.Panel {
    private enum State { SCAN, SELECT, VERIFY, RUN, PAUSE, REFRESH, END }
    private final BuildDesk s;
    private final ClaimReplacementTerminalMachine station;
    private final IMultiController controller;
    private final CoilLedger ledger;
    private final boolean ae;
    private final MEStorage storage;
    private final BlockPos origin;
    private final String machine;
    private final Map<SimplePredicate,Group> groups=new LinkedHashMap<>();
    private final Map<BlockPos,Integer> indexes=new HashMap<>();
    private DeskGeometry geo;
    private DeskGeometry.Cursor cursor;
    private DeskGeometry.Probe proof;
    private State state;
    private CoilLedger.Order order;
    private Group selected;
    private Component problem;
    private int found, delay;
    private boolean result, started;

    private static final class Group {
        final CoilBlock old;
        final List<CoilBlock> choices;
        final List<BlockPos> positions=new ArrayList<>();
        CoilBlock next;
        Group(CoilBlock old,List<CoilBlock> choices) { this.old=old;this.choices=choices; }
    }

    CoilPanel(BuildDesk s, ClaimReplacementTerminalMachine station,IMultiController c) {
        this.s=s; this.station=station; controller=c;
        origin=c.self().getPos().immutable();
        ledger=CoilLedger.of(s.level);
        machine=c.self().getDefinition().getId().toString();
        ae=station.coilUsesME();
        storage=ae?station.getAeStorage(s.player):null;
        order=ledger.orders.get(origin);
        if (order!=null) {
            if (!order.player.equals(s.player.getUUID())) {order=null;stop("other_order",origin);return;}
            state=State.PAUSE; return;
        }
        if (!c.isFormed()) {stop("incomplete",origin);return;}
        if (DeskAccess.busy(s.player,c)) {stop("busy",origin);return;}
        if (ae && storage==null) {stop("offline",origin);return;}
        try { geo=new DeskGeometry(c,1); }
        catch (IllegalArgumentException unknown) {stop("unconfirmed",origin);return;}
        cursor=geo.new Cursor(); state=State.SCAN;
    }

    @Override public boolean valid() {
        var at=station.getPos();
        return station.getLevel()==s.level && DeskAccess.allowed(s.player,at,false)
                && MetaMachine.getMachine(s.level,at)==station && station.canOperate(s.player)
                && DeskAccess.same(s.player,controller) && s.player.distanceToSqr(origin.getCenter())<=64
                && GTLConfig.CLAIM_REPLACEMENT_ENABLED.get();
    }

    private boolean operational() {
        return valid() && !station.isReplacing() && station.coilUsesME()==ae && (!ae || storage!=null && station.getAeStorage(s.player)==storage)
                && !DeskAccess.busy(s.player,controller) && DeskAccess.allowed(s.player,origin,true);
    }

    private boolean stop(String why,BlockPos pos) {
        problem=switch (why) {
            case "shared","protected","rule","unloaded","changed" -> tr(why,pos.toShortString());
            default -> tr(why).append("  "+pos.toShortString());
        };
        if (order!=null && order.active() && !pos.equals(origin)) order.inspect(pos);
        state=order!=null && order.active()?State.PAUSE:State.END;
        s.refresh(); return false;
    }

    private boolean owns(BlockPos pos) {
        var state=controller.getMultiblockState();
        var mapping=MultiblockWorldSavedData.getOrCreate(s.level);
        var members=mapping.chunkPosMapping.get(new net.minecraft.world.level.ChunkPos(pos));
        return controller.isFormed() && state.isPosInCache(pos) && members!=null && members.contains(state)
                && state.getMatchContext().get("vaBlocks") instanceof LongSet set && set.contains(pos.asLong());
    }

    private boolean allowed(BlockPos pos) {
        return DeskAccess.ready(s.level,pos) && DeskAccess.allowed(s.player,pos,true)
                && station.stillOwnsClaim(s.level,s.player,pos) && !geo.shared(pos);
    }

    private boolean visit(int slice,BlockPos local,BlockPos pos,TraceabilityPredicate trace) {
        if (!DeskAccess.ready(s.level,pos)) return stop("unloaded",pos);
        var live=s.level.getBlockState(pos);
        if (state==State.VERIFY) {
            Integer index=indexes.get(pos);
            if (index==null) return proof.match(slice,pos,trace,null) || stop("incomplete",pos);
            var cell=order.cells.get(index);
            found++;
            if (!cell.matches(live,index<order.paid)) return stop("changed",pos);
            if (!allowed(pos) || live.hasBlockEntity() || !order.active() && !owns(pos)) return stop("protected",pos);
            if (index>=order.paid && !DeskAccess.breakable(s.player,pos)) return stop("protected",pos);
            var replacement=block(cell.after());
            if (!(replacement instanceof CoilBlock) || !proof.match(slice,pos,trace,replacement.defaultBlockState()))
                return stop("rule",pos);
            return true;
        }
        if (!(live.getBlock() instanceof CoilBlock old)) return true;
        SimplePredicate recognized=null;
        List<CoilBlock> candidates=null;
        for (var rule:Stream.concat(trace.common.stream(),trace.limited.stream()).toList()) {
            if (rule.candidates==null) continue;
            var infos=rule.candidates.get();
            if (infos==null || infos.length<2) continue;
            var variants=new LinkedHashSet<CoilBlock>();
            for (var info:infos) if (info!=null && info.getBlockState().getBlock() instanceof CoilBlock coil
                    && coil.asItem() instanceof BlockItem item && item.getBlock()==coil) variants.add(coil);
            if (!variants.contains(old) || variants.size()<2) continue;
            if (recognized!=null) return stop("ambiguous",pos);
            recognized=rule; candidates=List.copyOf(variants);
        }
        if (recognized==null) return true;
        if (!owns(pos) || geo.shared(pos) || live.hasBlockEntity()) return stop("shared",pos);
        var group=groups.get(recognized);
        if (group==null) {
            group=new Group(old,candidates);
            groups.put(recognized,group);
        }
        if (group.old!=old || group.positions.size()>=65536) return stop("ambiguous",pos);
        group.positions.add(pos);
        return true;
    }

    private void verify(boolean resume) {
        if (!operational()) { stop("stale",origin);return; }
        if (!resume) {
            if (!controller.isFormed() || !geo.same() || ledger.orders.containsKey(origin)) {stop("stale",origin);return;}
            order=ledger.new Order(s.player.getUUID(),origin,machine,ae);
            order.layout=geo.snapshot();
            for (var group:groups.values()) if (group.next!=null) for (var pos:group.positions) {
                if (!DeskAccess.ready(s.level,pos) || !s.level.getBlockState(pos).is(group.old)) {stop("changed",pos);return;}
                order.cells.add(new Cell(pos,s.level.getBlockState(pos),group.next));
            }
        } else {
            if (!order.active() || order.settling || !machine.equals(order.machine) || ae!=order.ae) {stop("stale",origin);return;}
            try { geo=new DeskGeometry(controller,1,order.layout); }
            catch (IllegalArgumentException | IllegalStateException changed) { stop("unconfirmed",origin); return; }
        }
        indexes.clear();
        for (int i=0;i<order.cells.size();i++) indexes.put(order.cells.get(i).pos(),i);
        found=0;problem=null;
        proof=geo.new Probe(at->{
            Integer index=indexes.get(at);
            return index==null?null:block(order.cells.get(index).after()).defaultBlockState();
        });
        cursor=geo.new Cursor();state=State.VERIFY;
    }

    @Override public void tick() {
        if (state==State.REFRESH) {
            if (--delay>0) return;
            var absent=geo.firstUnloaded();
            if (absent!=null) {stop("unloaded",absent);return;}
            result=valid() && controller.isFormed() && controller.checkPatternWithTryLock();
            state=order.active()?State.PAUSE:State.END; s.refresh(); return;
        }
        if (state==State.PAUSE || state==State.END || state==State.SELECT) return;
        if (!operational()) {stop("stale",origin);return;}
        if (state==State.SCAN || state==State.VERIFY) {
            if (!geo.same()) {stop("stale",origin);return;}
            if (!cursor.step(this::visit) || problem!=null) return;
            var absent=geo.firstUnloaded();
            if (absent!=null) {stop("unloaded",absent);return;}
            if (state==State.SCAN) {
                if (groups.isEmpty()) {stop("no_coils",origin);return;}
                selected=groups.values().iterator().next();state=State.SELECT;
            } else {
                if (found!=order.cells.size() || proof.finish()!=null) {stop("rule",origin);return;}
                if (!order.active() && !room(s.player,storage,order.amounts(true),order.amounts(false))) {
                    var need=order.amounts(false);
                    boolean missing=need.entrySet().stream().anyMatch(e->available(s.player,storage,e.getKey(),e.getValue())<e.getValue());
                    stop(missing?"reserve":"return_space",origin);return;
                }
                if (!operational() || !order.active() && !order.reserve(s.player,storage)) {stop("reserve",origin);return;}
                if (!order.canFinish(s.player,storage)) {stop("return_space",origin);return;}
                if (order.warnings==0 && order.uncertain!=null) { order.uncertain=null; ledger.setDirty(); }
                state=State.RUN;started=true;
            }
            s.refresh();return;
        }
        if (state==State.RUN) {
            var absent=geo.firstUnloaded();
            if (absent!=null) {stop("unloaded",absent);return;}
            if (!order.active() || order.settling || !geo.same()) {stop("stale",origin);return;}
            for (int n=0;n<8 && order.paid<order.cells.size();n++) {
                var cell=order.cells.get(order.paid);
                if (!commit(cell)) return;
            }
            s.refresh();
            if (order.paid==order.cells.size()) {
                order.settle(s.player,storage);
                if (controller instanceof PatternRetryController retry) retry.gtlcore$onStructureBlockChanged(false);
                if (controller instanceof IRecipeLogicMachine machine) machine.getRecipeLogic().markLastRecipeDirty();
                state=State.REFRESH;delay=40;
            }
        }
    }

    private boolean commit(Cell cell) {
        var pos=cell.pos();
        if (!DeskAccess.ready(s.level,pos)) return stop("unloaded",pos);
        if (!cell.matches(s.level.getBlockState(pos),false)) return stop("changed",pos);
        if (!allowed(pos) || !DeskAccess.breakable(s.player,pos)) return stop("protected",pos);
        var previous=s.level.getBlockState(pos);
        var next=block(cell.after()).defaultBlockState();
        var payment=stack(cell.after());
        var res=BlockReplacementTransaction.place(s.level,s.player,pos,next,()->{
            if (s.level.getBlockState(pos)!=previous || !s.level.setBlock(pos,next,3)) return false;
            next.getBlock().setPlacedBy(s.level,pos,next,s.player,payment);
            return true;
        },at->at.equals(pos) && allowed(pos),()->operational() && order.charge(cell));
        if (res!=BlockReplacementTransaction.Result.PLACED && res!=BlockReplacementTransaction.Result.PLACED_WITH_WARNING)
            return stop("protected",pos);
        if (res==BlockReplacementTransaction.Result.PLACED_WITH_WARNING) order.warn(pos);
        ClaimReplacementTerminalMachine.refreshCoilControllers(s.level,pos,previous,s.level.getBlockState(pos));
        if (!cell.matches(s.level.getBlockState(pos),true)) {order.warn(pos);return stop("changed",pos);}
        return true;
    }

    private String storageName() {
        return ae && (order==null || !order.active() || order.returnTo(storage)!=null)?"me_return":"inventory";
    }

    private Component heat(CoilBlock block) {
        int temp=block.coilType.getCoilTemperature();
        if (machine.equals(Acv1Coils.ID.toString())) return tr("heat_parallel",temp,(int)Math.pow(2,temp/900.0));
        return tr("heat",temp);
    }

    @Override public DeskPage view() {
        var v=new DeskPage("coils",tr("coil_source",controller.self().getDefinition().getBlock().getName(),origin.toShortString(),tr(storageName())));
        if (ae) v.me();
        if (state==State.SELECT) {
            var needs=new LinkedHashMap<CoilBlock,Integer>();
            for (var g:groups.values()) {
                if (g.next!=null) needs.merge(g.next,g.positions.size(),Integer::sum);
                v.row(g.old,tr("group",g.old.getName(),g.positions.size(),g.next==null?tr("keep_old"):g.next.getName()),
                        heat(g.old),selected==g,()->selected=g);
            }
            boolean enough=!needs.isEmpty();
            for (var coil:selected.choices) if (coil!=selected.old) {
                int n=selected.positions.size()+needs.getOrDefault(coil,0)-(selected.next==coil?selected.positions.size():0);
                int has=available(s.player,storage,id(coil),n);
                v.row(coil,coil.getName().copy().append("  ").append(heat(coil)),tr("stock",has,n,Math.max(0,n-has)),
                        coil==selected.next,()->selected.next=selected.next==coil?null:coil);
            }
            for (var e:needs.entrySet()) if (available(s.player,storage,id(e.getKey()),e.getValue())<e.getValue()) enough=false;
            v.note("coil_hint",tr(storageName()));
            v.button("refresh",()->{if(!operational()) stop("stale",origin);});
            v.primary("replace",enough?()->verify(false):null);
        } else if (state==State.SCAN || state==State.VERIFY) v.note("checking",cursor.progress());
        else if (order!=null) {
            v.row(null,tr("account",order.paid,order.cells.size(),order.left(),order.pending()),
                    order.uncertain==null?tr("warnings",order.warnings)
                            :tr("warning",order.warnings,order.uncertain.toShortString()),false,null);
            if (state==State.RUN) v.button("pause",()->state=State.PAUSE);
            else if (state==State.PAUSE) {
                v.primary("resume",order.settling?null:()->verify(true));
                v.button("settle",()->{order.settle(s.player,null);if (!order.active()) s.fail("settled",order.paid);});
                v.note("paused");
            } else if (state==State.END && started) {
                var type=controller.getMultiblockState().getMatchContext().get("CoilType");
                v.note("coil_result",tr(result?"yes":"no"),type instanceof com.gregtechceu.gtceu.api.block.ICoilType coil
                        ? coil.getCoilTemperature():"–",order.warnings);
            } else v.note("refreshing");
        }
        if (problem!=null) v.text("note",problem);
        return v;
    }
}
