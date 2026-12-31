package com.gtl.enhancedcore.audit;

import com.gtl.enhancedcore.common.materialtrace.*;
import java.math.BigInteger;
import java.util.*;
import static com.gtl.enhancedcore.common.materialtrace.MaterialHistory.Kind.*;

/** Pure time series and conservation fixture. Real menu, keys and IV commits are checked separately. */
public final class MaterialTraceChecks {
    private static void check(boolean ok, String label) { if (!ok) throw new AssertionError(label); }
    private static void eq(Object a, Object b) { check(Objects.equals(a,b), a + " != " + b); }
    private static BigInteger n(long v) { return BigInteger.valueOf(v); }
    @SuppressWarnings("unchecked")
    private static void pressure() throws Exception {
        Class<?> type = Class.forName(MaterialHistory.class.getName() + "$Pool");
        var poolConstructor = type.getDeclaredConstructor();
        poolConstructor.setAccessible(true);
        var pool = poolConstructor.newInstance();
        var used = type.getDeclaredMethod("used");
        used.setAccessible(true);
        var create = MaterialHistory.class.getDeclaredConstructor(long.class, type);
        create.setAccessible(true);
        var release = MaterialHistory.class.getDeclaredMethod("release");
        release.setAccessible(true);
        var limited = MaterialHistory.class.getDeclaredMethod("totals", int.class, long.class, long.class);
        limited.setAccessible(true);
        var targets = new ArrayList<MaterialHistory<Integer>>();
        for (int i = 0; i < 256; ++i) {
            var history = (MaterialHistory<Integer>)create.newInstance(0L, pool);
            targets.add(history);
            for (int j = 0; j < 1024; ++j) history.record(OUT, j, 1, 1000L * (j / 64), true);
            eq(n(1024),history.totals(1,16000).out());
            eq(128,history.hits(0,16000,128).size());
            check(history.size() <= 1088, "local bound");
        }
        eq(48 * 1024 * 1024, used.invoke(pool));
        var clipped = (MaterialHistory.Totals<Integer>)limited.invoke(targets.getFirst(), 1, 16000L, Long.MIN_VALUE);
        check(clipped.partial() && clipped.sources().size() < 64 && clipped.out().equals(n(1024)), "deadline and totals");
        check(targets.getLast().totals(1,16000).partial(),"visible capacity");
        for (var history : targets) release.invoke(history);
        eq(0,used.invoke(pool));
        System.out.println("pool 256 targets, 262144 commits, 48 MiB estimated cap, retained totals, partial detail, released=0");
    }
    public static void main(String[] args) throws Exception {
        pressure();
        var h = new MaterialHistory<String>(0);
        long cryo = 256000, operations = cryo / 1000, shards = operations * 16;
        long held = shards - 128 * 16, paid = 64 * 16, ready = 128 * 16 - paid;
        eq(4096L, held + ready + paid);
        eq(2048L, held); eq(1024L, ready); eq(1024L, paid);
        h.record(PRODUCED, "mixer", 64000, 1000, false);
        h.record(DELIVERED, "mixer", 48000, 2000, false);
        h.record(DELIVERED, "mixer", 0, 3000, false);
        h.record(DELIVERED, "mixer", 16000, 16000, false);
        var a = h.totals(1, 16000);
        eq(2, a.sources().size());
        for (var line : a.sources()) eq(n(64000), line.count());
        eq(n(0), a.in());
        System.out.println("mixer held=2048 ready=1024 paid=1024 produced=64000 delivered=48000+16000, no CPU receipt inferred");
        var oxygen = new MaterialHistory<String>(0);
        int[] values = {71760000,49920000,28080000,6240000};
        oxygen.record(PRODUCED, "air", 128000000, 50000, false);
        for (int i=0; i<4; i++) oxygen.record(CONSUMED, "machine" + i, values[i], 60000*(i+1), false);
        oxygen.record(IN, "air",128000000, 60000, false);
        oxygen.record(IN, "external",10000000, 500000, false);
        oxygen.record(OUT, "CPU",156000000, 550000, false);
        var totals=oxygen.totals(10,600000);
        eq(n(-18000000), totals.in().subtract(totals.out()));
        var leader=oxygen.forSource(10,600000,"machine0");
        eq(1, leader.sources().size());
        eq(n(71760000),leader.sources().getFirst().count());
        eq(totals.in(),leader.in());
        eq(totals.out(),leader.out());
        eq(0,oxygen.forSource(10,600000,"not-a-machine").sources().size());
        BigInteger used = totals.sources().stream().filter(l -> l.kind()==CONSUMED)
                .map(MaterialHistory.Line::count).reduce(n(0),BigInteger::add);
        eq(n(156000000),used); eq(n(-28000000),n(128000000).subtract(used));
        eq(List.of(46,32,18,4),totals.sources().stream().filter(l -> l.kind()==CONSUMED)
                .map(l->l.count().multiply(n(100)).divide(used).intValue()).sorted(Comparator.reverseOrder()).toList());
        int[] fractions={46,32,18,4};
        int startPercent=0;
        BigInteger counted=n(0);
        for (int i=0; i<values.length; i++) {
            counted=counted.add(n(values[i]));
            int through=MaterialHistory.percent(counted,used);
            eq(fractions[i],through-startPercent);
            startPercent=through;
        }
        eq(100,startPercent);
        eq(69,MaterialHistory.percent(n(1408),n(2048)));
        eq(31,100-MaterialHistory.percent(n(1408),n(2048)));
        eq(33,MaterialHistory.percent(n(1).shiftLeft(96),n(3).shiftLeft(96)));
        eq(n(0),oxygen.totals(1,600000).in());
        eq(n(138000000),oxygen.totals(60,3600000).in());
        eq(n(10000000),oxygen.totals(60,3700000).in());
        System.out.println("oxygen produced=128000000 consumed=156000000 shares=46/32/18/4 balance=-28000000 ME=-18000000");
        var burst = new MaterialHistory<String>(100);
        for (long v : new long[]{4096,4096,0,-2,1808}) burst.record(OUT,"takes",v,500,true);
        eq(3,burst.hits(0,1000,128).size()); eq(n(10000), burst.totals(1,1000).out());
        for (int i=0; i<7000; i++) burst.record(OUT,"s"+i,Long.MAX_VALUE,1000+i,true);
        eq(n(Long.MAX_VALUE).multiply(n(7000)).add(n(10000)),burst.totals(1,10000).out());
        check(burst.size() <= 1088 && burst.totals(1,10000).partial(),"bounded");
        eq(128,burst.hits(0,10000,128).size());
        eq(0,burst.hits(0,500,128).size());
        eq(n(0),burst.totals(60,3700000).out());
        var rng = new Random(1234567);
        var stream = new MaterialHistory<Integer>(25);
        long t=25;
        var window=new ArrayDeque<long[]>();
        for(int i=0;i<12000;i++) {
            t+=1+rng.nextInt(4000);
            var value=rng.nextInt(65536)+1;
            stream.record(IN,i%3,value,t,false); window.add(new long[]{t,value,i%3});
            while(!window.isEmpty() && window.getFirst()[0]<t-3600000)window.removeFirst();
            if (i%11!=0) continue;
            for(int min:new int[]{1,10,60}) {
                var result=stream.totals(min,t);
                eq(n(window.stream().filter(v->v[0]>=result.since()).mapToLong(v->v[1]).sum()),result.in());
                int source=i%3;
                var slice=stream.forSource(min,t,source);
                eq(result.in(),slice.in());
                eq(result.since(),slice.since());
                eq(result.sources().stream().filter(v->v.source()==source).toList(),slice.sources());
                eq(n(window.stream().filter(v->v[0]>=slice.since() && v[2]==source).mapToLong(v->v[1]).sum()),
                        slice.sources().getFirst().count());
            }
        }
        System.out.println("12000 irregular commits, direct source versus aggregate, 1/10/60 min bins, 7000 wide counters, capped source detail, duplicate takes OK");
        for (long end:new long[]{84000000,22400000,0}) {
            var t1 = new StockTrend();
            long initial=end+28000000;
            for (int i=0; i<=60; ++i) {
                long value=initial-(2800000L*i)/6;
                t1.sample(i*10000,value,n(value-initial));
                if(i<18)check(!t1.estimate(value).known(),"warmup");
            }
            eq(Math.ceilDiv(end,2800000L),t1.estimate(end).minutes());
            eq(2800000L,t1.estimate(end).perMinute());
            check(!t1.estimate(end,430000L).known() && t1.estimate(end,420000L).known(),"personal observation boundary");
            check(!t1.estimate(end+2800000).known(),"reversal");
            if(end>2800000)check(!t1.estimate(end-2800000).known(),"recent one-off");
            t1.sample(650000,end,BigInteger.ZERO); check(!t1.estimate(end).known(),"clock gap");
        }
        var t2=new StockTrend();
        for(int i=0;i<=60;i++)t2.sample(i*10000,i<55?100000:40000,null);
        check(!t2.estimate(40000).known(),"spike");
        var edge=new StockTrend.Edge();
        check(!edge.test(0,99,100)&&edge.test(10000,99,100)&&!edge.test(20000,90,100),"confirm");
        check(!edge.test(30000,110,100)&&!edge.test(40000,110,100)&&!edge.test(50000,99,100)
                &&!edge.test(60000,90,100)&&edge.test(130000,90,100),"cooldown");
        var zero=new StockTrend.Edge();
        check(!zero.test(0,1,0)&&!zero.test(1,0,0)&&zero.test(2,0,0),"zero");
        System.out.println("forecast 30/8/0 min, warmup, reversal, gap, impulse, threshold 0, recovery and cooldown OK");
    }
}
