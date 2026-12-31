package com.gtl.enhancedcore.common.faulthistory;

import static com.gtl.enhancedcore.common.faulthistory.FaultLedger.*;
import com.gtl.enhancedcore.common.faulthistory.FaultLedger.Device;
import java.math.BigInteger;
import java.time.*;
import java.util.*;

/** Run with plain Java 21 and just FaultClock/FaultLedger. No test IDs or callbacks in the shipped mod. */
public final class FaultLedgerChecks {
    static final long START = OffsetDateTime.parse("2026-12-31T14:32:20+08:00").toInstant().toEpochMilli();
    static final UUID A = id(11), B = id(12);
    static UUID id(long n) { return new UUID(10, n); }
    static final Scene MIXER = new Scene("A", "kubejs:mixer/cryo_fuel", "gtceu:mixer", "kubejs:cryo_fuel", "ae",
            5, 301, 64, 64, 20, 20, "t", true, new Link(id(1), id(2), id(3), id(4), id(5), 1), 28800, 1);
    static final Scene TOWER = new Scene("B", "kubejs:fuel_refining/cryo_fuel", "gtlcore:fuel_refining",
            "kubejs:cryo_fuel", "ae", 9, 302, 8, 8, 100, 6400, "t", true,
            new Link(id(6), id(7), id(8), id(9), id(10), 1), 28800, 1);
    static final Reading ZERO = Reading.amount("16384", "0", "EU");
    final FaultClock c = new FaultClock();
    final FaultLedger ledger = new FaultLedger(c);
    final Device device = ledger.device(site(1));
    static Site site(int n) { return new Site(id(n + 99), "minecraft:overworld", n, "gtceu:machine"); }
    FaultLedgerChecks() { c.step(START); }
    static void expect(boolean value, String reason) { if (!value) throw new AssertionError(reason); }
    void tick() { c.step(c.now + 50); }
    void seconds(int seconds, Mode state, Reason reason) {
        for (int i = 0; i < seconds * 20; i++) { device.transition(state, reason); tick(); }
    }
    void refuse(UUID task, Object slot, Phase phase, Reason reason, Reading v) {
        if (!device.continuing(task,slot,phase,reason,v,null)) device.begin(task,slot,phase,reason,MIXER,v,c.tick);
    }
    Totals totals() { return device.totals(c.window(FaultClock.HOUR)); }

    void window() {
        seconds(2536, Mode.WORK, Reason.UNKNOWN);
        seconds(512, Mode.BLOCKED, Reason.ENERGY);
        seconds(312, Mode.BLOCKED, Reason.OUTPUT);
        seconds(180, Mode.BLOCKED, Reason.INGREDIENT);
        seconds(60, Mode.PAUSED, Reason.DISABLED);
        var all = totals();
        expect(all.observed == 3600000 && all.work() == 2536000 && all.rate() == 704
                && all.ticks == 72000 && all.down == 1004000 && all.incidents == 1
                && all.reasons[Reason.ENERGY.ordinal()] == 512000
                && all.reasons[Reason.OUTPUT.ordinal()] == 312000
                && all.reasons[Reason.INGREDIENT.ordinal()] == 180000
                && Arrays.stream(all.times).sum() == all.observed, "full hour");
        var minute = device.totals(c.window(60000));
        expect(minute.down == 0 && minute.observed == 60000 && minute.rate() == 0, "pause excluded from failure");
        var ten = device.totals(c.window(600000));
        expect(ten.down == 540000 && ten.incidents == 1 && ten.observed == 600000, "clip long event");
        expect(device.totals(c.window(60019)).down == 19, "subtick clip");
        var clipped = device.totals(c.between(START + 2535985, START + 2536007));
        expect(clipped.work()==15 && clipped.down==7 && clipped.observed==22 && clipped.incidents==1, "both ends clipped");
        System.out.println("3600s work=2536 energy=512 output=312 supply=180 pause=60 rateTenths=" + all.rate()
                + " intervals=" + all.incidents + " last10minDown=" + ten.down);
    }
    void coverage() throws Exception {
        expect(totals().rate() == -1, "empty");
        seconds(1800, Mode.WORK, Reason.UNKNOWN);
        seconds(480, Mode.IDLE, Reason.UNKNOWN);
        device.disconnect(End.INTERRUPTED);
        c.step(c.now + 1320000);
        var t = totals();
        expect(t.observed == 2280000 && t.rate() == 789 && t.down == 0 && t.work() == 1800000, "partial denominator");
        var bytes = c.save();
        var after = FaultClock.read(bytes);
        long from = after.first;
        after.step(after.now + 180000);
        expect(after.duration(from,after.tick) == t.observed, "restart not observed");
        after.step(after.now + 50);
        expect(after.duration(from,after.tick) == t.observed + 50, "restart resumes");
        boolean corrupt = false;
        try { FaultClock.read(new byte[4]); } catch (java.io.IOException expected) { corrupt = true; }
        expect(corrupt, "clock corruption");
        System.out.println("coverage=2280s work=1800s unknown=1320s rateTenths=" + t.rate()
                + " clockBytes=" + bytes.length + " restartGap=180s billed=0");
    }
    void mixer() {
        int goal = 256000, per = 1000, ingredient = 16, acquired = goal / per * ingredient;
        int dispatched = 128 * ingredient, allocation = 128 / 2, paid = allocation * ingredient;
        int cpu = acquired - dispatched, held = dispatched - paid;
        expect(cpu == 2048 && held == 1024 && paid == 1024 && cpu + held + paid == 4096, "input accounting");
        long complete = allocation * per, partial = 48000, left = complete - partial;
        expect(left == 16000 && !TOWER.recipe().equals(MIXER.recipe()) && TOWER.material().equals(MIXER.material())
                && !TOWER.link().order().equals(MIXER.link().order()), "routes");
        var slot = "kubejs:cryo_fuel";
        expect(device.activeCount == 0, "prior receipt");
        var evidence = new Reading("", "", "", "", "mB", 0, left, left, 0);
        for (int i=0; i<280; i++) {
            if (i%5 == 0) refuse(A,slot,Phase.OUTPUT,Reason.ME_POWER,evidence);
            device.lastWork = c.tick;
            device.cycle(2, true);
            tick();
        }
        device.finish(A,slot,End.RECOVERED,new Reading("", "", "", "", "mB", left,0,-1,Double.NaN));
        var event = device.closed.getFirst();
        var t = totals();
        expect(device.closed.size()==1 && event.at == START && event.endedAt == START + 14000 && event.ticks == 280
                && event.attempts == 56 && event.elapsed == 14000 && event.first.remaining()==left
                && event.result.inserted() + partial == complete && t.down == 0 && t.incidents == 0 && t.partial == 14000
                && t.rate()==1000 && t.local==1 && event.scene.actual()==64 && event.scene.batch()==301, "partial work");
        System.out.println("mixer=256000mB cpu=" + cpu + " machine=" + held + " paid=" + paid + " actual=64 completed=" + complete
                + " partial=" + partial + " remaining=" + left + " ME_POWER 14:32:20..14:32:34 elapsed=" + event.elapsed
                + " attempts=" + event.attempts + " incidents=1 down=" + t.down + " partialMs=" + t.partial + " cpuAck=unknown");
    }
    void causes() {
        var cost = BigInteger.valueOf(300000);
        var floor = BigInteger.valueOf(10000000);
        expect(gridDenial(cost, BigInteger.valueOf(200000), floor)==Reason.GRID_LOW
                && gridDenial(cost, BigInteger.valueOf(10200000), floor)==Reason.GRID_RESERVE
                && gridDenial(cost, BigInteger.valueOf(10400000), floor)==Reason.GRID_RESUME,
                "balance vs reserve vs hysteresis after actual denial");
        var first = new Reading("300000","10200000","10000000","12000000","EU",-1,-1,-1,Double.NaN);
        var next = new Reading("300000","10100000","10000000","12000000","EU",-1,-1,-1,Double.NaN);
        for (int i=0; i<100; i++) {
            refuse(A,null,Phase.RUN,Reason.GRID_RESERVE,i == 0 ? first : next);
            refuse(B,null,Phase.PREPARE,Reason.CATALYST,Reading.amount("1","0","item"));
            device.cycle(2,true); tick();
        }
        expect(device.activeCount==2 && device.root()==Reason.MULTIPLE, "two distinct causes");
        device.finish(B,null,End.RECOVERED,Reading.NONE);
        for(int i=0;i<10;i++) { device.lastWork=c.tick; device.cycle(2,true); tick(); }
        refuse(A,null,Phase.RUN,Reason.PAYMENT,ZERO);
        var prev = device.closed.getLast();
        expect(prev.outcome==End.CHANGED && prev.attempts==100 && prev.first.equals(first) && prev.latest.equals(next)
                && prev.minimum.equals("10100000") && prev.maximum.equals("300000")
                && new BigInteger(prev.first.available()).subtract(new BigInteger(prev.first.reserve())).longValue()==200000,
                "preserve rejection");
        device.cycle(1,true);tick();
        device.finish(A,null,End.RECOVERED,Reading.NONE);
        device.cycle(0,true);tick();
        refuse(A,null,Phase.RUN,Reason.PAYMENT,ZERO);
        device.cycle(1,true);tick();
        device.retire(A,End.CANCELLED);
        device.cycle(0,true); tick();
        var t = totals();
        expect(t.down==5100 && t.partial==500 && t.incidents==3 && device.closed.size()==4
                && device.closed.getLast().outcome==End.CANCELLED, "cause changes, cancellation and recurrence");
        for(int i=0;i<19;i++){ expect(device.suspectedStall()<0, "weak blip");tick(); }
        expect(device.activeCount==0 && device.closed.size()==4, "no speculative fault");
        var key = "item-with-tag";
        refuse(A,key,Phase.OUTPUT,Reason.ME_LIMIT,Reading.NONE);
        refuse(A,"another",Phase.OUTPUT,Reason.ME_STORAGE,Reading.NONE);
        refuse(A,new Refund(key),Phase.REFUND,Reason.REFUND,Reading.NONE);
        expect(device.tasks==1 && device.activeCount==3, "task vs material");
        device.finish(A,key,End.ACCEPTING,new Reading("","","","","item",5,21,-1,Double.NaN));
        expect(device.activeCount==2 && device.find(A,"another")!=null && device.find(A,new Refund(key))!=null,
                "a key success cannot clear another");
        device.disconnect(End.INTERRUPTED);
        expect(device.activeCount==0 && device.closed.getLast().outcome==End.INTERRUPTED,"unload");
        System.out.println("twoTasks reserveRetries=100 once catalyst=1 partialMs=500 downMs=" + t.down
                + " cancel=separate weak19=noIncident keyedOutputs=isolated");
    }
    void controlOnly() {
        var change=device.note(A,Reason.PATTERN,MIXER,Reading.NONE,End.SNAPSHOT);
        var repeated=device.note(A,Reason.PATTERN,MIXER,Reading.NONE,End.SNAPSHOT);
        expect(change==repeated && !change.fault() && device.closed.size()==1 && ledger.recent.isEmpty(),
                "a pattern edit is a single control fact");
        Object token=new Object();
        var ref=device.bind(token,A);
        device.begin(ref,null,Phase.RUN,Reason.ENERGY,MIXER,ZERO,c.tick,null);
        var energy=device.find(ref,null);
        device.cycle(1,true);tick();
        var mode=device.note(MACHINE,Reason.MODE,MIXER,Reading.amount("1","2","mode"),End.SWITCHED);
        expect(device.find(ref,null)==energy && mode.elapsed(c)==0 && !mode.fault(),"control preserves active cause");
        device.retire(ref,End.CANCELLED);
        device.transition(Mode.PAUSED,Reason.REDSTONE);
        tick();tick();
        expect(ledger.disrupted.isEmpty() && totals().incidents==1 && totals().down==50
                && totals().times[Mode.PAUSED.ordinal()]==100, "control and cancellation");
        System.out.println("control pattern=1 snapshot kept, mode change separate, 50ms down + 100ms paused, active bindings=0");
    }
    void sharedUuid() {
        Object first=new Object(),second=new Object(),third=new Object(),key=new Object();
        var a=device.bind(first,A);
        device.begin(a,null,Phase.RUN,Reason.ENERGY,MIXER,ZERO,c.tick,null);
        var b=device.bind(second,A);
        device.begin(b,null,Phase.RUN,Reason.ENERGY,TOWER,ZERO,c.tick,null);
        device.begin(b,key,Phase.RETURN,Reason.ME_POWER,TOWER,ZERO,c.tick,null);
        expect(a!=b && device.tasks==2 && device.activeCount==3 && ledger.disrupted.size()==2
                && device.binding(first)==a && device.binding(second)==b && device.binding(third)==null,"distinct live slots");
        device.cycle(2,true);tick();
        expect(device.continuing(device.bind(first,A),null,Phase.RUN,Reason.ENERGY,ZERO,null)
                && device.find(a,null).attempts==2 && device.find(b,null).attempts==1,"same UUID retries only one");
        device.finish(device.binding(first),null,End.RECOVERED,Reading.NONE);
        device.finish(device.binding(second),null,End.RECOVERED,Reading.NONE);
        device.retire(device.binding(first),End.CANCELLED);
        expect(device.binding(first)==null && device.binding(second)==b && device.tasks==1
                && device.find(b,key).scene==TOWER && ledger.disrupted.size()==1,"separate recovery and output");
        device.retire(b,End.CANCELLED);
        expect(ledger.disrupted.isEmpty() && device.tasks==0 && device.activeCount==0 && device.closed.size()==3
                && device.closed.getLast().outcome==End.CANCELLED,"cleanup of same-id task bindings");
        System.out.println("same UUID, two buffers, only the first retried, separate recovery and cancellation, active bindings=0");
    }
    void activeLimit() {
        Object[] tokens=new Object[MAX_LIVE+1];
        Arrays.setAll(tokens,i -> new Object());
        for (int i=0;i<MAX_LIVE;i++)
            device.begin(device.bind(tokens[i],id(5+i)),null,Phase.RUN,Reason.ENERGY,MIXER,ZERO,c.tick,null);
        expect(device.bind(tokens[MAX_LIVE],A)==null && ledger.active==MAX_LIVE,"refuse extra live allocation");
        device.cycle(tokens.length,true);tick();
        expect(totals().clipped && totals().observed==0 && totals().down==0 && device.mode==Mode.UNKNOWN,
                "uncertain coverage is neither queue nor full downtime");
        var first=device.binding(tokens[0]);
        expect(device.continuing(first,null,Phase.RUN,Reason.ENERGY,ZERO,null),"retry at cap");
        device.finish(first,null,End.RECOVERED,Reading.NONE);
        device.begin(device.bind(tokens[MAX_LIVE],A),null,Phase.RUN,Reason.ENERGY,MIXER,ZERO,c.tick,null);
        device.cycle(MAX_LIVE,true);tick();
        expect(totals().down==50 && totals().incidents==1 && totals().observed==50 && !device.missingLive,
                "resume coverage after a slot is reclaimed");
        for (int i=1;i<=MAX_LIVE;i++) device.retire(device.binding(tokens[i]),End.RECOVERED);
        expect(ledger.active==0 && ledger.disrupted.isEmpty() && device.closed.size()==MAX_HISTORY,
                "bounded history at active limit");
        System.out.println("active cap 128+1: 50ms unknown, 50ms confirmed outage, 1 incident, history=32, live=0");
    }
    void pausedRefund() {
        refuse(MACHINE,Phase.CONTROL,Phase.CONTROL,Reason.DISABLED,Reading.NONE);
        device.cycle(0,false);
        expect(device.root()==Reason.UNKNOWN && device.newestFault(START,true)==null,"only a pause");
        var key=new Refund("gtceu:explosivehydrazine");
        for (int i=0;i<140;i++) {
            refuse(A,key,Phase.REFUND,Reason.REFUND,Reading.NONE);
            device.cycle(0,false);
            tick();
        }
        var event=device.newestFault(START,true);
        expect(event!=null && event.reason==Reason.REFUND && event.attempts==140 && device.root()==Reason.REFUND
                && totals().times[Mode.PAUSED.ordinal()]==7000 && totals().down==0 && totals().incidents==0,
                "active refund with no full stop");
        device.finish(A,key,End.RECOVERED,Reading.NONE);
        expect(device.newestFault(START,true)==null && device.newestFault(START,false)==event
                && device.newestFault(c.now+1,false)==null,"only in the affected window");
        System.out.println("refund while paused=7000ms attempts=140 taskOnly=1 fullStops=0 downtime=0");
    }
    void missedCallbacks() {
        // Exact relative sequence of a live controller with three unobserved ticks.
        for (int i = 0; i < 88; i++) {
            if (i != 1 && i != 42 && i != 80) {
                refuse(A,null,Phase.RUN,Reason.ENERGY,ZERO);
                device.cycle(1,true);
            }
            tick();
        }
        device.finish(A,null,End.RECOVERED,Reading.NONE);
        device.lastWork = c.tick;
        device.cycle(1,true);
        device.transition(Mode.IDLE,Reason.UNKNOWN);
        tick(); tick();
        var t = totals();
        expect(device.closed.size() == 1 && device.closed.getLast().attempts == 85
                && t.down == 4250 && t.incidents == 1 && t.work() == 50 && t.observed == 4350,
                "callback gaps do not prove a new incident or downtime, last work tick stands");
        System.out.println("gap3 unknownMs=150 incident=1 retries=85 blockedMs=4250 lastWorkMs=50 idleMs=50");
    }
    void limits() {
        for (int i=0;i<64;i++) refuse(id(400+i),null,Phase.RUN,Reason.ENERGY,ZERO);
        for (int i=0;i<40;i++) { device.cycle(64,true);tick(); }
        expect(totals().incidents==1 && totals().down==2000, "64 concurrent");
        device.disconnect(End.INTERRUPTED);
        expect(device.closed.size()==32 && device.lost==32 && totals().down==2000, "retention independent");
        expect(ledger.device(new Site(device.site.id(),"other",0,"other"))==null,"moved identity");
        expect(ledger.device(new Site(id(999),"minecraft:overworld",1,device.site.type())).activeCount==0,"replacement");
        long[] burst = new long[32];
        for(int group=0;group<burst.length;group++) {
            long begin=System.nanoTime();
            for(int i=0;i<64;i++){
                var d = ledger.device(site(1000+group*64+i));
                d.begin(d.bind(d.site,A),null,Phase.RUN,Reason.ENERGY,MIXER,ZERO,c.tick,null);
                d.cycle(1,true);
            }
            burst[group]=System.nanoTime()-begin;
        }
        expect(ledger.active==2048 && ledger.recent.size()==2049,"simultaneous outage");
        tick();
        for (var d : ledger.recent.values()) d.finish(d.binding(d.site),null,End.RECOVERED,Reading.NONE);
        for(int i=0;i<18000;i++) {
            var d=ledger.device(site(1000+i%2048));
            d.begin(A,null,Phase.RUN,Reason.ENERGY,MIXER,ZERO,c.tick);
            d.finish(A,null,End.RECOVERED,Reading.NONE);
        }
        expect(ledger.active==0 && ledger.archived.size()<=MAX_CLOSED && ledger.memory<=MAX_MEMORY, "global bounds");
        System.out.println("outage=2048 sameTick sample64ns=" + Arrays.toString(burst) + " liveAfter=0 history="
                +ledger.archived.size()+" bytesEstimate="+ledger.memory+" memoryBound="+MAX_MEMORY);
    }
    private static String times(long[] times) {
        Arrays.sort(times);
        return String.format(Locale.ROOT, "%.3f/%.3f/%.3f", Arrays.stream(times).average().orElseThrow()/1e6,
                times[(int)Math.ceil(times.length*.95)-1]/1e6, times[times.length-1]/1e6);
    }
    // Time whole ledger batches; warm up both the index and the bounded archive before sampling.
    void surge() {
        Device[] devices = new Device[2048];
        for (int i=0;i<devices.length;i++) {
            devices[i]=ledger.device(site(200+i));
            devices[i].transition(Mode.WORK,Reason.UNKNOWN);
        }
        tick();
        final int rounds=60, retries=20;
        long[] outbreak=new long[rounds], retry=new long[rounds*retries], restored=new long[rounds];
        for (int round=-24; round<rounds; round++) {
            long start=System.nanoTime();
            for (var d:devices) {
                d.begin(d.bind(d.site,A),null,Phase.RUN,Reason.ENERGY,MIXER,ZERO,c.tick,null);
                d.cycle(1,true);
            }
            if (round>=0) outbreak[round]=System.nanoTime()-start;
            expect(ledger.active==devices.length,"one fault per machine");
            tick();
            for (int turn=0;turn<retries;turn++) {
                start=System.nanoTime();
                for (var d:devices) {
                    expect(d.continuing(d.bind(d.site,A),null,Phase.RUN,Reason.ENERGY,ZERO,null),"retry");
                    d.cycle(1,true);
                }
                if (round>=0) retry[round*retries+turn]=System.nanoTime()-start;
                tick();
            }
            start=System.nanoTime();
            for (var d:devices) {
                d.finish(d.binding(d.site),null,End.RECOVERED,Reading.NONE);
                d.lastWork=c.tick;
                d.cycle(1,true);
            }
            if (round>=0) restored[round]=System.nanoTime()-start;
            expect(ledger.active==0 && ledger.disrupted.isEmpty() && ledger.memory<=MAX_MEMORY && ledger.archived.size()<=MAX_CLOSED,
                    "bounded after restore");
            tick();
        }
        var tail=devices[0].closed.getLast();
        expect(tail.attempts==retries+1 && devices[0].incident(tail.id)==tail, "closed incident lookup");
        System.out.println("syntheticLedger deviceCount=2048 samples=60/1200/60 msMean/P95/max outage="+times(outbreak)
                +" repeat="+times(retry)+" recover="+times(restored)+" history="+ledger.archived.size()
                +" spans="+ledger.spans+" liveAfter="+ledger.active);
    }
    void longFault() {
        refuse(A,null,Phase.RUN,Reason.ENERGY,ZERO);
        for (int i=0;i<150000;i++) {device.cycle(1,true);tick();}
        var event = device.find(A,null);
        expect(event.elapsed(c)==7500000 && event.ticks(c)==150000 && totals().down==FaultClock.HOUR,
                "event elapsed since before ring");
        device.finish(A,null,End.RECOVERED,Reading.NONE);
        expect(event.elapsed(c)==7500000 && event.ticks(c)==150000, "close after wrap");
        System.out.println("clockWrap=150000 observedMs=7500000 lastHourBlocked=3600000 bothEnds=15msWork+7msBlocked");
    }
    void partialRanking() {
        expect(!ledger.incomplete(60000), "clean ranking");
        ledger.drop();
        expect(ledger.incomplete(60000), "missing device not silently omitted");
        c.step(c.now + 60000);
        expect(!ledger.incomplete(60000) && ledger.incomplete(FaultClock.HOUR), "window dependent coverage");
        c.step(c.now + FaultClock.HOUR);
        expect(!ledger.incomplete(FaultClock.HOUR), "aged clipping flag");
        System.out.println("rank truncation reflects the requested window, expired after one hour");
    }
    public static void main(String[] args) throws Exception {
        new FaultLedgerChecks().window();
        new FaultLedgerChecks().coverage();
        new FaultLedgerChecks().mixer();
        new FaultLedgerChecks().causes();
        new FaultLedgerChecks().controlOnly();
        new FaultLedgerChecks().sharedUuid();
        new FaultLedgerChecks().activeLimit();
        new FaultLedgerChecks().pausedRefund();
        new FaultLedgerChecks().missedCallbacks();
        new FaultLedgerChecks().longFault();
        new FaultLedgerChecks().partialRanking();
        new FaultLedgerChecks().limits();
        new FaultLedgerChecks().surge();
        System.out.println("PASS");
    }
}
