package com.gtl.enhancedcore.common.processreview;

import static com.gtl.enhancedcore.common.processreview.CatalystData.*;
import static com.gtl.enhancedcore.common.processreview.FillData.Reason;

import appeng.api.stacks.*;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine;
import com.gtl.enhancedcore.common.recipe.iv.IvBuffers;
import com.gtl.enhancedcore.mixin.gtceu.MultiblockPartControllerPositionsAccessor;
import java.util.*;
import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.core.BlockPos;
import org.gtlcore.gtlcore.common.machine.multiblock.part.ae.MEPatternBufferPartMachine;

/** A material-only transaction. Neither a pattern nor a retirement rule is written here. */
final class CatalystSession {
    record Task(FillRecipe recipe,int slot,ReviewScanner.Entry installed,int source) {}
    private record Need(Task task,AEKey key,long required,long local,long pool,long virtual,long missing) {}
    private record Move(Need need, CatalystPort port, long before,long take,State status) {
        Line line(long amount,long inserted,long refunded,long held,State result) {
            return new Line(PatternRead.icon(need.key),need.task.slot,port!=null && port.slot()<0,port==null?-1:port.index(),
                    need.required,need.local,need.pool,need.virtual,need.missing,amount,inserted,refunded,held,result);
        }
    }
    private final long token=ThreadLocalRandom.current().nextLong(1,Long.MAX_VALUE);
    private final ReviewScanner scan;
    private final ReviewIndex index;
    private final FillSession filling;
    private final Command request;
    private final CatalystTransfer transfer;
    private final long topology;
    private final List<Task> tasks=new ArrayList<>();
    private final List<Move> moves=new ArrayList<>();
    private final List<Line> lines=new ArrayList<>();
    private FillTarget target;
    private GenericStack refund;
    private boolean canCommit;
    private int cursor;
    private boolean running;

    CatalystSession(ReviewScanner scan,ReviewIndex index,FillSession fill,Command request) {
        this.scan=scan;
        this.index=index;
        this.request=request;
        filling=request.op()==Op.PLAN ? fill : null;
        transfer=new CatalystTransfer(scan);
        topology=GridGeneration.of(scan.grid).enhancedcore$topology();
    }

    static void failure(ReviewScanner scan) {
        ReviewNetwork.send(scan.player,new Update(scan.id,0,State.REVIEW,"",BlockPos.ZERO,false,false,0,0,List.of()));
    }
    boolean accepts(Command c) {
        return canCommit && !running && token==c.token() && (refund==null ? c.op()==Op.COMMIT : c.op()==Op.RETURN);
    }
    boolean running() { return running; }
    boolean reserves(Object buffer) { return target!=null && target.buffer==buffer; }
    private void report(State state) {
        var pos=target==null ? BlockPos.ZERO : target.source.pos();
        var name=target==null ? "" : target.source.name();
        for (int i=0;i<Math.max(1,lines.size());i+=ReviewNetwork.BATCH) {
            var part=List.copyOf(lines.subList(i,Math.min(lines.size(),i+ReviewNetwork.BATCH)));
            ReviewNetwork.send(scan.player,new Update(scan.id,token,state,name,pos,canCommit,filling!=null,i,lines.size(),part));
        }
    }
    private void recovery(long returned,boolean preview) {
        var rest=transfer.held();
        long amount=rest==null ? 0 : rest.amount();
        var original=refund==null ? rest : refund;
        lines.clear();
        if (original!=null) lines.add(new Line(PatternRead.icon(original.what()),-1,false,-1,
                original.amount(),0,0,0,amount,0,0,returned,amount,amount>0?State.BUFFER:State.APPLIED));
        refund=rest;
        canCommit=amount>0 && preview && request.op()==Op.BUFFER;
        report(amount>0?State.BUFFER:returned>0?State.COMPLETE:transfer.occupied()?State.REVIEW:State.EMPTY);
    }

    void preview() {
        if (request.op()==Op.BUFFER || transfer.occupied()) { recovery(0,true);return; }
        if (request.op()==Op.PLAN && filling!=null) target=filling.prepareCatalysts(request.token(),tasks);
        else if (request.op()==Op.INSTALLED) {
            State problem=installed();
            if (problem!=null) { report(problem);return; }
        }
        if (target==null || tasks.isEmpty() || !valid()) { report(State.CHANGED);return; }
        var needs=new ArrayList<Need>();
        for (var task:tasks) {
            State problem=inspect(task,needs);
            if (problem!=null) { report(problem);return; }
        }
        if (needs.isEmpty()) { report(State.EMPTY);return; }
        reserve(needs);
        for (var move:moves) {
            lines.add(move.line(move.take,0,0,0,move.status));
            canCommit|=move.take>0;
        }
        report(State.PREVIEW);
    }

    private State installed() {
        if (request.row()<0 || request.row()>=scan.entries.size()) return State.CHANGED;
        var entry=scan.entries.get(request.row());
        var src=entry.source();
        if (!(src.owner() instanceof MEPatternBufferPartMachine b) || !src.readable(scan.player,scan.hand,scan.grid)) return State.REVIEW;
        var hosts=((MultiblockPartControllerPositionsAccessor)b).enhancedcore$getControllerPositions();
        if (hosts.size()!=1 || !(ReviewAccess.machine(src.level(),hosts.iterator().next()) instanceof WorkableMultiblockMachine m)
                || !scan.canService(m) || !FillTarget.attached(scan,m,src)) return State.CHANGED;
        target=new FillTarget(scan,m,List.of(src),0);
        if (target.available()!=Reason.OK) return State.BUSY;
        if (!target.snapshot()) return State.CHANGED;
        var stack=src.inventory().getStackInSlot(entry.slot());
        if (!entry.pattern().matches(stack)) return State.CHANGED;
        var read=PatternRead.read(src,entry.slot(),stack);
        var finding=index.analyze(read,src,entry.finding().options());
        if (finding.current()==null || finding.current()!=entry.finding().current()
                || finding.state()!=ReviewData.State.CATALYST && finding.state()!=ReviewData.State.MATCH) return State.REVIEW;
        var recipe=new FillRecipe(index,finding.current(),entry.primary());
        if (recipe.amount<=0 || read.amount()%recipe.amount!=0 || index.parse(recipe.recipe).omitsOutputs(read)
                || read.recipeId!=null && !read.recipeId.equals(recipe.recipe.id)) return State.REVIEW;
        var paid=new LinkedHashMap<>(read.inputs);
        paid.keySet().removeIf(IvBuffers::isCircuit);
        var expected=new HashMap<>(recipe.published.inputs());
        expected.replaceAll((key,n)->Math.multiplyExact(n,read.amount()/recipe.amount));
        if (!paid.equals(expected)) return State.BILLED;
        if (recipe.program!=null && !recipe.program.equals(AEItemKey.of(b.getCircuitForRecipe(entry.slot())))) return State.REVIEW;
        tasks.add(new Task(recipe,entry.slot(),entry,-1));
        return null;
    }

    private PatternRead supplies(Task task) {
        var p=PatternRead.supplies(target.buffer,task.slot);
        if (task.installed!=null) {
            var actual=PatternRead.read(target.source,task.slot,target.source.inventory().getStackInSlot(task.slot));
            p.virtual.putAll(actual.virtual);
        }
        return p;
    }

    private Need measure(Task task,AEKey key,long required,PatternRead now) {
        boolean program=IvBuffers.isCircuit(key);
        long local=now.physical.getOrDefault(key,0L);
        long pool=program?0:now.shared.getOrDefault(key,0L);
        long virtual=program || now.virtualInSlot.contains(key) || now.virtual.containsKey(key) ? required : 0;
        long missing=required-Math.min(required,local);
        missing-=Math.min(missing,pool);
        missing-=Math.min(missing,virtual);
        return new Need(task,key,required,local,pool,virtual,missing);
    }

    private State inspect(Task task,List<Need> demands) {
        var recipe=task.recipe;
        if (recipe.eligible(scan.player,target.host,target.buffer)!=Reason.OK) return State.REVIEW;
        var now=supplies(task);
        var fixed=new LinkedHashMap<AEKey,Long>();
        for (var line:recipe.fixed) {
            if (line.alternatives() || !(line.key() instanceof AEItemKey || line.key() instanceof AEFluidKey)
                    || line.key() instanceof AEFluidKey f && f.getTag()!=null) return State.REVIEW;
            fixed.merge(line.key(),line.amount(),Math::addExact);
        }
        for (var entry:fixed.entrySet()) {
            var key=entry.getKey(); long required=entry.getValue();
            var reading=measure(task,key,required,now);
            demands.add(reading);
            if (reading.missing>0) PatternRead.add(now.local,key,reading.missing);
        }
        return recipe.check(now,target.isolated).reason()==Reason.OK ? null : State.REVIEW;
    }

    /** A common addition is the maximum residual requirement, never the sum over recipes.
     *  Only use shared stock when every unrelated installed route can be proven unchanged. */
    private boolean canShare(AEKey key,long extra) {
        for (var entry:scan.entries) if (entry.source()==target.source) {
            var finding=entry.finding();
            if (finding.state()!=ReviewData.State.MATCH || finding.current()==null) return false;
            var p=PatternRead.read(entry.source(),entry.slot(),entry.pattern().toStack());
            if (index.parse(finding.current()).fixed().stream().anyMatch(line->line.accepts().test(key))) return false;
            PatternRead.add(p.shared,key,extra);
            var after=index.analyze(p,entry.source(),finding.options());
            if (after.state()!=finding.state() || after.current()!=finding.current()) return false;
        }
        for (var task:tasks) {
            var projected=supplies(task);
            PatternRead.add(projected.shared,key,extra);
            for (var line:task.recipe.fixed) if (!IvBuffers.isCircuit(line.key()) && !line.key().equals(key)) {
                long diff=line.amount()-Math.min(line.amount(),projected.conditions().getOrDefault(line.key(),0L));
                PatternRead.add(projected.local,line.key(),diff);
            }
            if (task.recipe.check(projected,target.isolated).reason()!=Reason.OK) return false;
        }
        return true;
    }

    private void reserve(List<Need> needs) {
        var count=new HashMap<AEKey,Integer>();
        var max=new HashMap<AEKey,Long>();
        for (var need:needs) if (need.missing>0) {
            count.merge(need.key,1,Integer::sum);max.merge(need.key,need.missing,Math::max);
        }
        var reserved=new HashSet<CatalystPort>();
        var used=new HashMap<AEKey,Long>();
        var shared=new HashMap<AEKey,CatalystPort>();
        for (var need:needs) {
            var key=need.key;
            if (need.missing==0) {
                moves.add(new Move(need,null,0,0,IvBuffers.isCircuit(key) ? State.PROGRAM : State.COVERED));continue;
            }
            if (shared.containsKey(key)) {
                moves.add(new Move(need,shared.get(key),0,0,State.PREVIEW));continue;
            }
            long want=need.missing;
            CatalystPort port=null;
            if (count.get(key)>1 && canShare(key,max.get(key))) {
                port=CatalystPort.choose(target.buffer,-1,key,max.get(key),reserved);
                if (port!=null) { shared.put(key,port);want=max.get(key); }
            }
            if (port==null) port=CatalystPort.choose(target.buffer,need.task.slot,key,want,reserved);
            if (port==null) { moves.add(new Move(need,null,0,0,State.FULL));continue; }
            long prior=used.getOrDefault(key,0L);
            long take=Math.max(0,Math.min(want,transfer.simulate(key,Math.addExact(want,prior))-prior));
            used.merge(key,take,Math::addExact);
            moves.add(new Move(need,port,port.count(target.buffer,key),take,take<want?State.SHORT:State.PREVIEW));
        }
    }

    private boolean valid() {
        return scan.valid() && topology==GridGeneration.of(scan.grid).enhancedcore$topology() &&
                target.available()==Reason.OK && target.unchanged() && !target.host.getRecipeLogic().isWorking();
    }
    private long remaining(Need need) {
        long supplied=supplies(need.task).conditions().getOrDefault(need.key,0L);
        return IvBuffers.isCircuit(need.key) ? 0 : need.required-Math.min(need.required,supplied);
    }
    private boolean unchanged(Move move) {
        if (!valid() || move.port.count(target.buffer,move.need.key)!=move.before) return false;
        var task=move.need.task;
        if (task.installed==null && !scan.unchanged(scan.entries.get(task.source))) return false;
        if (task.recipe.eligible(scan.player,target.host,target.buffer)!=Reason.OK) return false;
        var fresh=new ArrayList<Need>();
        if (inspect(task,fresh)!=null || !fresh.contains(move.need)) return false;
        if (move.port.slot()<0) {
            long max=0;
            for (var other:moves) if (other.need.key.equals(move.need.key)) {
                if (remaining(other.need)!=other.need.missing) return false;
                max=Math.max(max,other.need.missing);
            }
            return move.take<=max && canShare(move.need.key,max);
        }
        return move.take<=remaining(move.need);
    }

    void commit() {
        canCommit=false;
        if (refund!=null) {
            if (!refund.equals(transfer.held()) || !transfer.sameNetwork()) { report(State.CHANGED);return; }
            long returned=transfer.recover();
            recovery(returned,false);return;
        }
        if (transfer.occupied() || !valid()) { report(State.CHANGED);return; }
        running=true;cursor=0;lines.clear();
    }

    void tick(long end) {
        int budget=8;
        do {
            var move=moves.get(cursor++);
            if (move.take==0) lines.add(move.line(0,0,0,0,move.status));
            else if (transfer.occupied() || !unchanged(move)) lines.add(move.line(0,0,0,0,State.CHANGED));
            else {
                var receipt=transfer.move(target.buffer,move.port,move.need.key,move.take,()->unchanged(move));
                State status=receipt.held()>0 ? State.BUFFER : receipt.accepted()==0 ? State.REFUSED :
                        remaining(move.need)>0 ? State.SHORT : State.APPLIED;
                lines.add(move.line(receipt.taken(),receipt.accepted(),receipt.refunded(),receipt.held(),status));
            }
        } while (cursor<moves.size() && --budget>0 && System.nanoTime()<end);
        if (cursor<moves.size()) return;
        running=false;
        boolean done=valid();
        if (done) {
            var actual=new IdentityHashMap<Task,PatternRead>();
            for (int i=0;i<moves.size();i++) {
                var move=moves.get(i);
                var old=move.need;
                var stock=actual.computeIfAbsent(old.task,this::supplies);
                var now=measure(old.task,old.key,old.required,stock);
                var receipt=lines.get(i);
                State status=receipt.result();
                if (status==State.PREVIEW || status==State.COVERED || status==State.SHORT) {
                    status=now.missing>0?State.SHORT:receipt.accepted()>0?State.APPLIED:State.COVERED;
                }
                lines.set(i,new Move(now,move.port,move.before,move.take,status).line(receipt.take(),receipt.accepted(),
                        receipt.returned(),receipt.held(),status));
            }
        }
        if (done) for (var task:tasks) {
            if (task.recipe.check(supplies(task),target.isolated).reason()!=Reason.OK) { done=false;break; }
        }
        if (filling!=null) filling.afterCatalysts();
        report(transfer.occupied()?State.BUFFER:done?State.COMPLETE:State.SHORT);
    }
}
