package com.gtl.enhancedcore.common.machine.ore;

import appeng.api.stacks.*;
import it.unimi.dsi.fastutil.objects.Object2LongLinkedOpenHashMap;
import java.math.BigInteger;
import java.util.*;
import java.util.function.Function;
import net.minecraft.nbt.*;

/** Authoritative ledger. A batch holds rolled outputs and unpaid energy; no recipe is replayed on load. */
final class OreBook {
    static final int HOLD=-2, INHERIT=-1, FIXED=0, ALL=0;
    static final class Stock {
        long amount, reserve;
        int policy=INHERIT, circuit=1, priority;
        boolean infinite, awaitingReturn;
        long in,used,rateIn,rateOut;
        String state="";
        long available(){return awaitingReturn?0:Math.max(0,amount-reserve);}
    }
    static final class Target {
        long low,high,observed;
        boolean active;
        void watch(long now) {
            observed=now;
            if(now>=high)active=false;
            else if(now<low)active=true;
        }
        long need(){return active?Math.max(0,high-observed):0;}
    }
    final Map<AEItemKey,Stock> stock=new LinkedHashMap<>();
    final Object2LongLinkedOpenHashMap<AEKey> delivery=new Object2LongLinkedOpenHashMap<>();
    final OreBlacklist filter=new OreBlacklist();
    final OreMetrics metrics=new OreMetrics();
    // Fluid credits only contain leftovers of an interrupted input transfer.
    final Map<AEFluidKey,Long> credit=new LinkedHashMap<>();
    final Map<AEKey,Target> targets=new LinkedHashMap<>();
    boolean collecting=true,process=true,demand,boost,wireless=true;
    int policy,circuit=1,remaining,length,running;
    // Anchor each priority to the last ore actually served, even across save/reload.
    final AEItemKey[] lastServed=new AEItemKey[4];
    long parallel;
    BigInteger debt=BigInteger.ZERO;
    String status="offline";
    long lastEU,rateIn,rateUsed,received,used;
    private final long[] collected=new long[60],consumed=new long[60];
    private int sample;
    static long plus(long a,long b){return Long.MAX_VALUE-a<b?Long.MAX_VALUE:a+b;}
    Stock slot(AEItemKey key){return stock.computeIfAbsent(key,k->new Stock());}
    boolean busy(){return remaining>0||!delivery.isEmpty()||debt.signum()>0;}
    boolean showingBatch(){return remaining>0||"working".equals(status);}
    void receive(Stock s,long n){
        s.amount=Math.addExact(s.amount,n);
        s.in=plus(s.in,n);received=plus(received,n);
    }
    void consume(Stock s,long n){
        if(n<0||n>s.available())throw new IllegalStateException("ME Ore Center input underflow");
        s.amount-=n;s.used=plus(s.used,n);used=plus(used,n);
    }
    void sample() {
        for(var s:stock.values()){
            s.rateIn=s.in;s.in=0;s.rateOut=s.used;s.used=0;
        }
        rateIn=received;rateUsed=used;received=used=0;
        collected[sample]=rateIn;consumed[sample]=rateUsed;sample=(sample+1)%60;
    }
    long history(boolean inputs,int age){return (inputs?collected:consumed)[(sample+60+age)%60];}
    private static <K extends AEKey,V> ListTag save(Map<K,V> source,Function<V,CompoundTag> value) {
        var out=new ListTag();
        source.forEach((k,v)->{var tag=value.apply(v);if(tag!=null){tag.put("key",k.toTagGeneric());out.add(tag);}});
        return out;
    }
    private static CompoundTag count(long n){var t=new CompoundTag();t.putLong("n",n);return t;}
    CompoundTag save() {
        var tag=new CompoundTag();
        tag.put("ores",save(stock,s->{
            if(s.amount==0&&s.reserve==0&&s.policy==INHERIT&&s.priority==0)return null;
            var t=count(s.amount);if(s.awaitingReturn&&s.amount>0)t.putBoolean("awaitingReturn",true);t.putLong("keep",s.reserve);t.putInt("mode",s.policy);
            t.putInt("circuit",s.circuit);t.putInt("priority",s.priority);return t;
        }));
        tag.put("targets",save(targets,v->{
            var t=count(v.high);t.putLong("low",v.low);t.putBoolean("active",v.active);return t;
        }));
        tag.put("delivery",save(delivery,OreBook::count));tag.put("credit",save(credit,OreBook::count));
        tag.putInt("ticks",remaining);tag.putInt("length",length);tag.putByteArray("eu",debt.toByteArray());
        tag.putInt("running",running);tag.putLong("parallel",parallel);
        tag.putBoolean("intake",collecting);tag.putBoolean("work",process);
        tag.putBoolean("auto",demand);tag.putBoolean("boost",boost);tag.putBoolean("wireless",wireless);
        tag.putInt("policy",policy);tag.putInt("circuit",circuit);
        for(int p=0;p<lastServed.length;p++)
            if(lastServed[p]!=null)tag.put("lastOre"+p,lastServed[p].toTagGeneric());
        filter.save(tag);
        return tag;
    }
    void load(CompoundTag tag) {
        stock.clear();delivery.clear();credit.clear();targets.clear();
        for(int p=0;p<lastServed.length;p++){
            var key=tag.contains("lastOre"+p,Tag.TAG_COMPOUND)?AEKey.fromTagGeneric(tag.getCompound("lastOre"+p)):null;
            lastServed[p]=key instanceof AEItemKey item?item:null;
        }
        filter.load(tag);
        for(String name:List.of("ores","delivery","credit","targets")) {
            var list=tag.getList(name,Tag.TAG_COMPOUND);
            for(int i=0;i<list.size();i++){
                var t=list.getCompound(i);
                AEKey k=AEKey.fromTagGeneric(t.getCompound("key"));
                long n=Math.max(0,t.getLong("n"));
                if(k==null)continue;
                switch(name) {
                    case "ores" -> {
                        if(!(k instanceof AEItemKey key))continue;
                        var s=slot(key);
                        s.amount=n;s.awaitingReturn=n>0&&t.getBoolean("awaitingReturn");s.reserve=Math.max(0,t.getLong("keep"));
                        s.policy=Math.clamp(t.getInt("mode"),HOLD,5);
                        s.circuit=Math.clamp(t.getInt("circuit"),0,32);
                        s.priority=Math.clamp(t.getInt("priority"),0,3);
                    }
                    case "delivery" -> {if(n>0)delivery.put(k,n);}
                    case "credit" -> {if(k instanceof AEFluidKey f&&n>0)credit.put(f,n);}
                    case "targets" -> {
                        if(n==0)continue;
                        var v=new Target();v.high=n;v.low=Math.clamp(t.getLong("low"),1L,n);
                        v.active=t.getBoolean("active");targets.put(k,v);
                    }
                }
            }
        }
        length=Math.clamp(tag.getInt("length"),0,40);remaining=Math.clamp(tag.getInt("ticks"),0,length);
        byte[] bytes=tag.getByteArray("eu");debt=bytes.length==0?BigInteger.ZERO:new BigInteger(bytes).max(BigInteger.ZERO);
        parallel=tag.getLong("parallel");running=tag.getInt("running");
        collecting=tag.getBoolean("intake");process=tag.getBoolean("work");demand=tag.getBoolean("auto");
        boost=tag.getBoolean("boost");wireless=tag.getBoolean("wireless");
        policy=Math.clamp(tag.getInt("policy"),0,5);circuit=Math.clamp(tag.getInt("circuit"),0,32);
    }
}
