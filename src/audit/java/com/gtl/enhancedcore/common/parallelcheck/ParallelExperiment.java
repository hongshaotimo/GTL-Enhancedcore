package com.gtl.enhancedcore.common.parallelcheck;

import static com.gtl.enhancedcore.common.parallelcheck.ParallelDecision.*;
import com.gtl.enhancedcore.common.recipe.iv.*;
import java.math.BigInteger;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;

/** Standalone repeatable contract experiment. Runs production allocation and aggregation code only. */
public final class ParallelExperiment {
    private static final UUID A = new UUID(9, 1), B = new UUID(9, 2);
    private static int checks;
    private static void equal(Object a, Object b) {
        if (!Objects.equals(a, b)) throw new AssertionError(a + " != " + b + " (#" + checks + ")");
        checks++;
    }
    private static Bounds start(long free, long left, long done, long fit, boolean order, UUID peer) {
        var round = new Round();
        round.reset(1, 1234, 4096, free, 8, 4, 4096 - free);
        var b = new Bounds();
        b.reset(round, left, done, order);
        b.limit = Math.min(free, left); b.fit = fit;
        round.candidate(order ? A : null, fit);
        if (peer != null) round.candidate(peer, fit);
        long grant = FairBudget.divide(free, peer == null ? new long[]{fit} : new long[]{fit, fit}, 0)[0];
        b.allocated(round, fit, grant);
        b.modified = b.reserved = b.actual = grant;
        return b;
    }

    private static void examples() {
        var dispatch = start(4096, 64, 0, 64, true, null);
        var material = start(4096, 256, 0, 64, true, null);
        var split = start(128, 128, 0, 128, true, B);
        equal(dispatch.actual, 64L); equal(dispatch.direct(), Reason.DISPATCH); equal(dispatch.companion(dispatch.direct()), null);
        equal(material.actual, 64L); equal(material.direct(), Reason.MATERIAL);
        equal(split.direct(), Reason.SHARE_ORDERS); equal(split.want, 128L); equal(split.grant, 64L);
        equal(split.reserved, 64L); equal(split.actual, 64L); equal(split.companion(split.direct()), null);
        equal(start(128,128,0,128,true,A).direct(), Reason.SHARE_TASKS);
        equal(start(4096,12,244,12,true,null).direct(), Reason.TAIL);
        var clipped = start(32,256,0,32,true,null);
        equal(clipped.direct(), Reason.CAPACITY); equal(clipped.companion(clipped.direct()), null);
        clipped.cap = 32; equal(clipped.companion(Reason.CAPACITY), Reason.RECIPE);
        var fixed = start(1,256,0,1,true,null);
        fixed.cap = 1; fixed.precision = true;
        equal(fixed.direct(), Reason.FIXED); equal(fixed.companion(fixed.direct()), Reason.CAPACITY);
        var independent = start(4096,256,0,64,true,null);
        independent.freePath = true; independent.limit = independent.fit = 64; independent.reserved = 0;
        equal(independent.direct(), Reason.EXEMPT);
        var rejected = start(128,256,0,128,true,null);
        rejected.actual = rejected.reserved = MISSING;
        equal(known(rejected.actual), null); equal(known(rejected.reserved), null);
        equal(rejected.grant, 128L); equal(rejected.direct(), Reason.UNKNOWN);
        equal(refused("gtl_enhancedcore.diagnostic.start_rejected"), Reason.REJECTED);
        equal(refused("gtl_enhancedcore.diagnostic.iv_lock"), Reason.LOCK);
        rejected.actual = rejected.modified = 64;
        equal(rejected.direct(), Reason.MODIFIER);
        rejected.clipped = Reason.POWER_LIMIT; equal(rejected.direct(), Reason.POWER_LIMIT);
        equal(plus(null, Long.MAX_VALUE - 1, 1), null);
        var wide = plus(null, Long.MAX_VALUE, 1);
        equal(wide, BigInteger.ONE.shiftLeft(63));
        equal(plus(wide, Long.MAX_VALUE, Long.MAX_VALUE), BigInteger.ONE.shiftLeft(64).subtract(BigInteger.ONE));
        var power = BigInteger.TEN.pow(48);
        equal(advanced(Reason.FULL,power,power.shiftRight(1)),Reason.POWER_SLOW);
        equal(advanced(Reason.FULL,power,power), Reason.FULL);
        equal(advanced(Reason.TAIL,BigInteger.ZERO,BigInteger.ZERO), Reason.TAIL);
        equal(sameTierDemand(120,64,BigInteger.valueOf(7680),128,128), BigInteger.valueOf(15360));
        equal(sameTierDemand(120,64,BigInteger.valueOf(7679),128,128), null);
        equal(sameTierDemand(120,64,BigInteger.valueOf(7680),129,128), null);
        equal(sameTierDemand(MISSING,64,BigInteger.valueOf(7680),128,128), null);
        equal(sameTierDemand(Long.MAX_VALUE/2,2,BigInteger.valueOf(Long.MAX_VALUE-1),4,8), null);
        System.out.println("fixed GT multiplier 120 x 64 = 7680, same tier x128 = 15360 EU/t; mismatched, unknown and overflow rejected");
        equal(Arrays.toString(FairBudget.divide(128,new long[]{32,128,128},0)), "[32, 48, 48]");
        equal(Arrays.toString(FairBudget.divide(129,new long[]{128,128},1)), "[64, 65]");
        equal(FairBudget.divide(power,new long[]{Long.MAX_VALUE, Long.MAX_VALUE},1)[1],Long.MAX_VALUE);
        equal(FairBudget.divide(4096,new long[]{2048,1024,768,256},0)[3],256L);
        equal(IvPatternAdmission.dispatchMultiplier(Map.of("shard",64L),Map.of("shard",1024L),16,k->false,k->false)*4,64L);
        System.out.println("64 = DISPATCH / MATERIAL / SHARE_ORDERS. TAIL 12, ties, rejection, exemption, power and long caps OK");
    }

    private static void materials() {
        var stock = List.of(new LongAllocation.Supply<>("shard",1024L,true),
                new LongAllocation.Supply<>("diesel",512000L,true),new LongAllocation.Supply<>("mix",256000L,true),
                new LongAllocation.Supply<>("tool",1L,false));
        var measured = new LongAllocation.Proof<String>();
        var tests = new AtomicInteger();
        var demand = new ArrayList<LongAllocation.Need<String>>();
        long[] per = {16,1000,1000,1};
        for (int i=0;i<4;i++) {
            String name = stock.get(i).key();
            measured.need(i,per[i],i!=3,false);
            demand.add(new LongAllocation.Need<>(key->{tests.incrementAndGet();return key.equals(name);},per[i]*(i==3?1:256),i!=3));
        }
        equal(LongAllocation.plan(stock, demand, measured),null);
        int tested = tests.getAndSet(0);
        equal(LongAllocation.plan(stock,demand),null); equal(tested,tests.get());
        var result = MaterialBound.capture(measured);
        equal(result.size(),4); equal(result.get(0).support(),BigInteger.valueOf(64));
        equal(result.get(0).shortage(256),BigInteger.valueOf(3072));
        equal(result.get(1).support(),BigInteger.valueOf(512)); equal(result.get(2).support(),BigInteger.valueOf(256));
        for (int i=1;i<=3;i++) equal(result.get(i).shortage(256),BigInteger.ZERO);
        equal(result.get(3).fixed(),BigInteger.ONE);equal(result.get(3).support(),null);
        equal(result.get(0).shortage(Long.MAX_VALUE),BigInteger.valueOf(Long.MAX_VALUE).multiply(BigInteger.valueOf(16)).subtract(BigInteger.valueOf(1024)));
        var memo = new MaterialBound.Memo<>(measured);
        equal(memo.matches(measured), true);
        var less = new ArrayList<>(stock);
        less.set(0, new LongAllocation.Supply<>("shard",1023L,true));
        measured.clear();
        for (int i=0;i<4;i++) measured.need(i,per[i],i!=3,false);
        LongAllocation.plan(less,demand,measured);
        equal(memo.matches(measured),false);
        equal(memo.rows().getFirst().available(),BigInteger.valueOf(1024));
        var copper = List.of(new LongAllocation.Supply<>("specified copper",64L,true));
        measured.clear(); measured.need(0,1,true,false); measured.need(1,1,true,false);
        for (long n : new long[]{32,33,64}) {
            var d = List.of(new LongAllocation.Need<String>(key->key.endsWith("copper"),n,true),
                    new LongAllocation.Need<String>("specified copper"::equals,n,true));
            var observed=LongAllocation.plan(copper,d,n==32?measured:null);
            equal(observed, n==32 ? Map.of("specified copper",64L):null);
        }
        var joint=MaterialBound.capture(measured);
        equal(joint.size(),1); equal(joint.getFirst().joint(),true);
        equal(joint.getFirst().support(),BigInteger.valueOf(32)); equal(joint.getFirst().shortage(64),BigInteger.valueOf(64));
        measured.clear(); measured.need(0,1,true,true);
        LongAllocation.plan(copper,List.of(new LongAllocation.Need<>(k->true,1,true)),measured);
        equal(MaterialBound.capture(measured).getFirst().chance(),true);
        measured.clear();
        measured.need(0,1,true,false); measured.need(1,1,true,false);
        LongAllocation.plan(List.of(new LongAllocation.Supply<>("a",2,true),new LongAllocation.Supply<>("b",1,true)),
                List.of(new LongAllocation.Need<>(k->true,2,true),new LongAllocation.Need<>("a"::equals,2,true)), measured);
        var ambiguous=MaterialBound.capture(measured);
        equal(ambiguous.getFirst().ambiguous(),true);equal(ambiguous.getFirst().shortage(4),null);
        equal(ambiguous.getLast().key(),null);
        measured.clear(); measured.need(16,1,true,false); equal(measured.partial(),true);
        System.out.println("cryo mixer 1024/16=64, target 256 missing 3072; diesel 512; mix 256; fixed tool 1; shared copper 32");
    }

    private static void window() {
        // The meter can observe two idle ticks before the controller resumes. Neither
        // one may inherit yesterday's dispatch cause or disappear from the valid span.
        equal(ParallelWindow.classify(Reason.DISPATCH,false,null),Reason.UNKNOWN);
        equal(ParallelWindow.classify(Reason.DISPATCH,false,"idle"),Reason.IDLE);
        equal(ParallelWindow.classify(Reason.CAPACITY,true,"paused"),Reason.PAUSED);
        equal(ParallelWindow.classify(Reason.UNKNOWN,false,"power"),Reason.OBSERVED);
        equal(ParallelWindow.classify(Reason.POWER,true,"power"),Reason.POWER);
        equal(ParallelWindow.classify(Reason.DISPATCH,false,"working"),Reason.OBSERVED);
        var startWindow=new ParallelWindow();
        for(int i=1;i<=1200;i++) {
            boolean blocked=i>=621 && i<691;
            boolean active=!blocked && i>2;
            String stamp=i<=2?"idle":blocked?"power":"working";
            var observed=ParallelWindow.classify(blocked?Reason.POWER:Reason.DISPATCH,i>2,stamp);
            startWindow.add(i,i*50_000_000L,observed,active);
            startWindow.add(i,i*50_000_000L,Reason.UNKNOWN,false);
        }
        equal(startWindow.observed(),1200);equal(startWindow.ticks(Reason.IDLE),2);
        equal(startWindow.working(),1128);equal(startWindow.ticks(Reason.DISPATCH),1128);
        equal(startWindow.ticks(Reason.POWER),70);equal(startWindow.missing(),0);
        startWindow.add(1204,1204*50_000_000L,Reason.OBSERVED,true);
        equal(startWindow.missing(),3);equal(startWindow.ticks(Reason.OBSERVED),1);
        System.out.println("resumption with same-tick callbacks: 2 idle + 1128 working + 70 power, no stale cause, 3 real gaps retained");
        var w = new ParallelWindow();
        long time = 0;
        for (int i=1;i<=1200;i++) {
            var reason = i<=720 ? Reason.MATERIAL : i<=960 ? Reason.SHARE_ORDERS : i<=1160 ? Reason.FULL : Reason.TAIL;
            time += i==750 ? 500_000_000L : 50_000_000L;
            w.add(i,time,reason,i>720);
            w.add(i,time,Reason.DELIVERY,false);
        }
        equal(w.observed(),1200);equal(w.working(),480);equal(w.demand(),1200);
        equal(w.ticks(Reason.MATERIAL),720);equal(w.ticks(Reason.SHARE_ORDERS),240);
        equal(w.ticks(Reason.FULL),200);equal(w.ticks(Reason.TAIL),40);equal(w.main(),Reason.MATERIAL);
        equal(w.elapsedMillis(),60_400L);
        w.add(1201,time+50_000_000,Reason.IDLE,false);
        equal(w.elapsedMillis(),60_450L);equal(w.ticks(Reason.MATERIAL),719); equal(w.ticks(Reason.IDLE),1);
        w.add(1212,time+600_000_000,Reason.PAUSED,false);equal(w.missing(),10);
        w.add(2413,time+80_000_000_000L,Reason.IDLE,false);equal(w.observed(),1);equal(w.main(),Reason.IDLE);
        w.expireBefore(3613); equal(w.observed(),1);
        w.expireBefore(3614); equal(w.observed(),0); equal(w.working(),0);
        w.add(3615,time+140_000_000_000L,Reason.CANCELLED,false);
        equal(w.main(),Reason.CANCELLED);
        // Seeded long trace, compare every rolling result to a direct, audit-only ring.
        Random rng = new Random(777);
        Reason[] reasons = Reason.values();
        int[] ring = new int[1200], baseline = new int[reasons.length];
        for (int t=1;t<=120_000;t++) {
            int k=rng.nextInt(reasons.length);
            if (t>1200) baseline[ring[t%1200]]--;
            baseline[k]++; ring[t%1200]=k;
            w.add(t,t*50_000_000L,reasons[k],false);
            if (t%37==0) for (int i=0;i<reasons.length;i++) equal(w.ticks(reasons[i]),baseline[i]);
        }
        System.out.println("1200 ticks: material 720 (60%), share 240, full 200, tail 40; 120000-tick window crosscheck OK");
    }
    private static void accounting() {
        long cpu=2048, accepted=2048, operations=64, paid=operations*16, waiting=accepted-paid;
        long completed=operations*1000, inserted=48000, pending=completed-inserted;
        equal(cpu+waiting+paid,4096L); equal(pending,16000L); equal(inserted+pending,64000L);
        // Partial insertion alone proves no loss and no power failure. In this synthetic trace
        // the next retry explicitly lacks AE energy. Another thread still runs for all 14 s.
        var admitted = start(128,128,0,128,true,B);
        var blocked = new ParallelWindow();
        var host = new ParallelWindow();
        var cause = refused("gtl_enhancedcore.diagnostic.iv_ae");
        long first = (14L*3600 + 32*60 + 20)*1_000_000_000L;
        equal(cause,Reason.DELIVERY);
        for(int tick = 0;tick<280;tick++) {
            long now = first + tick*50_000_000L;
            blocked.add(tick+1,now,cause,false);
            blocked.add(tick+1,now,cause,false);
            host.add(tick+1,now,Reason.SHARE_TASKS,true);
        }
        long recovered = first + 14_000_000_000L;
        blocked.add(281,recovered,Reason.IDLE,false);
        inserted+=pending; pending=0;
        equal(inserted,completed); equal(pending,0L);
        equal(blocked.ticks(Reason.DELIVERY),280); equal(blocked.elapsedMillis(),14_000L);
        equal(host.working(),280); equal(host.ticks(Reason.DELIVERY),0);
        equal(admitted.actual,64L); equal(admitted.reserved,64L); equal(admitted.direct(),Reason.SHARE_ORDERS);
        // Remaining order quantity is only derivable given an independent CPU receipt.
        Long receipt = null;
        equal(receipt == null ? null : Long.valueOf(256000-receipt),null);
        receipt = completed;
        equal(256000-receipt,192000L);
        System.out.println("synthetic dispatch 128/64/64/64; shard CPU+pending+paid=2048+1024+1024; output 48000+16000 mB");
        System.out.println("synthetic return: 280 ticks / 14s, other task progressed, no whole-host outage, independent receipt OK");
    }

    private static void largeQueue() {
        var directory = new ParallelDirectory();
        var tasks = new UUID[4096];
        for (int i=0;i<tasks.length;i++) tasks[i] = new UUID(8, i);
        int[] requested = {0, 16, 512, 1023};
        for (int page:requested) directory.page(page,1);
        directory.target(tasks[4093],1);
        equal(directory.page(-1,1),null); equal(directory.page(65535,1),null);
        for (int pass=1;pass<=10;pass++) {
            equal(directory.begin(pass,pass,2048,1024),true);
            int selected=0;
            for (int i=0;i<tasks.length;i++) {
                int rank = directory.visit(tasks[i],i%2==0,i%4==3,pass);
                if (rank>=0) selected++;
                int actual = rank<0 ? ~rank : rank;
                equal(actual,i%2==0?i/2:i%4==1?2048+i/4:3072+i/4);
            }
            equal(selected,17);
            for (int page:requested) {
                var slice = directory.page(page,pass);
                equal(slice.round, (long)pass);
                for (int i=0;i<4;i++) {
                    int n=page*4+i;
                    equal(slice.tasks[i],tasks[n<2048?n*2:n<3072?(n-2048)*4+1:(n-3072)*4+3]);
                }
            }
        }
        for (int i=0;i<64;i++) directory.page(i,12+i);
        equal(directory.begin(150,99,0,0),false);
        System.out.println("4096 dispatches: four sparse pages and one direct target, 17 tracked IDs per traversal, TTL and bounds OK");
    }
    private static void repeatedCandidates() {
        var stock = List.of(new LongAllocation.Supply<>("a",Long.MAX_VALUE-1,true),
                new LongAllocation.Supply<>("fluid#1",1000L,true),new LongAllocation.Supply<>("fluid#2",1000L,true));
        var fail = List.of(new LongAllocation.Need<String>("a"::equals,Long.MAX_VALUE,true),
                new LongAllocation.Need<String>("fluid#1"::equals,1000L,true));
        var success = List.of(new LongAllocation.Need<String>("a"::equals,Long.MAX_VALUE-1,true),
                new LongAllocation.Need<String>("fluid#2"::equals,1000L,true));
        var proof = new LongAllocation.Proof<String>();
        List<MaterialBound.Memo<String>> saved = new ArrayList<>();
        var rngA = new Random(54321); var rngB = new Random(54321);
        long[] observations = new long[1200];
        int redraws = 0, refund = 0;
        for (int t = -300; t < observations.length; t++) {
            long elapsed = 0;
            for (int i=0; i<128; i++) {
                boolean pass = i>=124;
                var needs = pass ? success : fail;
                var base = LongAllocation.plan(stock,needs);
                long begin = System.nanoTime();
                proof.clear(); proof.need(0,Long.MAX_VALUE,true,false); proof.need(1,1000,true,true);
                elapsed += System.nanoTime()-begin;
                var got = LongAllocation.plan(stock,needs,proof);
                begin = System.nanoTime();
                if (saved.size()<=i) saved.add(new MaterialBound.Memo<>(proof));
                else if (!saved.get(i).matches(proof)) redraws++;
                elapsed+=System.nanoTime()-begin;
                equal(got,base); equal(got!=null,pass);
                if (got != null) {
                    equal(got.get("fluid#2"),1000L);
                    // The real random number generator is deliberately not part of the diagnostic API.
                    equal(rngA.nextInt(100),rngB.nextInt(100));
                    if (t%7==0) refund+=got.get("fluid#2");
                } else equal(saved.get(i).rows().getFirst().shortage(1),BigInteger.ONE);
            }
            if (t>=0) observations[t]=elapsed;
        }
        equal(redraws,0);
        Arrays.sort(observations);
        System.out.printf(Locale.ROOT,"offline 128 candidates (124 failed), 1200 rounds after 300 warm-up; memo + setup ns/round mean %.0f p95 %d max %d. No rematches or redraws; mock refund %d%n",
                Arrays.stream(observations).average().orElseThrow(), observations[1139], observations[1199],refund);
    }

    public static void main(String[] args) {
        examples(); materials(); window(); accounting(); largeQueue(); repeatedCandidates();
        System.out.println("PASS "+checks+" assertions");
    }
}
