package com.gtl.enhancedcore.common.item;

import static com.gtl.enhancedcore.common.processreview.PatternQuery.*;

import appeng.api.stacks.AEKey;
import appeng.api.stacks.GenericStack;
import com.gtl.enhancedcore.common.item.PatternGeneratorRecipes.Entry;
import com.gtl.enhancedcore.common.processreview.PatternLookup;
import com.gtl.enhancedcore.common.processreview.ReviewData;
import java.util.*;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

/** Incremental second filter. Keeps selection state outside the cache, and never serializes a grid or result into the tool. */
public final class PatternGeneratorReview {
    private List<Entry> input=List.of();
    private final List<Entry> missing=new ArrayList<>();
    private final Set<Identity> unique=new HashSet<>();
    private long version=-1;
    private int poll;
    private Network network=Network.NONE;
    private Status state=Status.SCANNING;
    private int before, processed, present, stored, catalyst, retired, verify, unknown, duplicate, absent;
    private boolean done;
    private record Identity(String type,Map<AEKey,Long> consumed,Map<AEKey,Long> fixed,
                            Map<AEKey,Long> outputs,AEKey primary,int circuit) {
        static Identity of(Entry entry) {
            var ins=new LinkedHashMap<AEKey,Long>();
            var fixed=new LinkedHashMap<AEKey,Long>();
            var outs=new LinkedHashMap<AEKey,Long>();
            for (var s:entry.encodedInputs()) fixed.merge(s.what(),s.amount(),Math::addExact);
            for (GenericStack s:PatternGeneratorRecipes.bufferInputs(entry)) {
                if (com.gtl.enhancedcore.common.recipe.iv.IvBuffers.isCircuit(s.what())) continue;
                ins.merge(s.what(),s.amount(),Math::addExact);
                fixed.merge(s.what(),-s.amount(),Math::addExact);
            }
            fixed.values().removeIf(v->v==0);
            for (var s:entry.encodedOutputs()) outs.merge(s.what(),s.amount(),Math::addExact);
            long scale=0;
            for (var map:List.of(ins,outs)) for (var n:map.values()) {
                long m=n;
                while(m>0) { long rem=scale%m;scale=m;m=rem; }
            }
            if (scale>1) {
                long gcd=scale;
                ins.replaceAll((k,v)->v/gcd); outs.replaceAll((k,v)->v/gcd);
            }
            return new Identity(entry.recipe().recipeType.registryName.toString(),ins,fixed,outs,
                    entry.encodedOutputs().getFirst().what(),entry.circuit());
        }
    }

    public void reset(List<Entry> candidates) {
        input=candidates;before=input.size();poll=0;version=-1;
        clear(Status.SCANNING);
    }
    private void clear(Status next) {
        missing.clear(); unique.clear();
        processed=present=stored=catalyst=retired=verify=unknown=duplicate=absent=0;
        done=false; state=next;
    }
    public List<Entry> matches() { return ready() ? List.copyOf(missing) : List.of(); }
    public boolean ready() { return done && state==null; }
    public long ticket() { return network.ticket(); }
    public Component label() { return network.label(); }
    public Component stateLabel() {
        if (state==null) return ReviewData.tr("net.ready");
        return ReviewData.tr("query."+state.name().toLowerCase(Locale.ROOT));
    }
    public String summary() {
        if (!done) return stateLabel().getString()+"  "+processed+" / "+before;
        return ReviewData.tr("gen.counts",before,present+stored,absent,verify,unknown).getString();
    }
    public String excluded() {
        return ReviewData.tr("gen.excluded",catalyst,retired,stored-catalyst-retired,duplicate).getString();
    }
    public boolean poll(ServerPlayer player,boolean cycle) {
        int now=player.server.getTickCount();
        if (!cycle && poll>now) return false;
        var view=PatternLookup.open(player,cycle);
        var problem=view.state();
        boolean changed=cycle || view.version()!=version || !network.equals(view.network()) ||
                problem!=null && state!=problem || problem==null && state!=null && state!=Status.SCANNING;
        if (changed) {
            version=view.version();network=view.network();clear(problem==null?Status.SCANNING:problem);
        }
        if (problem!=null && problem!=Status.INCOMPLETE) {
            poll=now+(problem==Status.SCANNING?2:10);
            return changed;
        }
        if (done) { poll=now+10;return changed; }
        long until=System.nanoTime()+1_000_000L;
        int end=Math.min(processed+128,before);
        while (processed<end) {
            var entry=input.get(processed++);
            var answer=view.check(entry.recipe());
            switch(answer.status()) {
                case ABSENT -> {
                    try { if (unique.add(Identity.of(entry))) missing.add(entry); else ++duplicate; }
                    catch (RuntimeException malformed) { ++unknown; }
                }
                case PRESENT -> ++present;
                case STORED -> {
                    ++stored;
                    if (answer.use()==Why.CATALYST) ++catalyst;
                    if (answer.use()==Why.RETIRED) ++retired;
                }
                case VERIFY -> ++verify;
                case SCANNING, CHANGED, DENIED, OFFLINE, UNBOUND -> {
                    clear(answer.status());version=-1;return true;
                }
                default -> ++unknown;
            }
            if (System.nanoTime()>=until) break;
        }
        if (processed==before) {
            state=problem;done=true;absent=missing.size();
            poll=now+10;
            return true;
        }
        return changed || now%10==0;
    }

    public boolean confirm(ServerPlayer player) {
        if (!ready()) return false;
        var now=PatternLookup.open(player,false);
        return now.version()==version && now.writable(ticket());
    }
    public void write(FriendlyByteBuf b) {
        network.write(b);
        b.writeNullable(state,FriendlyByteBuf::writeEnum); b.writeBoolean(done);
        for (int value:new int[]{before,processed,present,stored,catalyst,retired,verify,unknown,duplicate,absent}) b.writeVarInt(value);
    }
    public void read(FriendlyByteBuf b) {
        network=Network.read(b);
        state=b.readNullable(buf->buf.readEnum(Status.class));done=b.readBoolean();
        before=b.readVarInt();processed=b.readVarInt();present=b.readVarInt();stored=b.readVarInt();
        catalyst=b.readVarInt();retired=b.readVarInt();verify=b.readVarInt();unknown=b.readVarInt();
        duplicate=b.readVarInt();absent=b.readVarInt();
    }
}
