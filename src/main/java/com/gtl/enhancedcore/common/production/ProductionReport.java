package com.gtl.enhancedcore.common.production;

import java.math.BigInteger;
import net.minecraft.nbt.*;

final class ProductionReport {
    private ProductionReport(){}
    static void rules(CompoundTag tag,PassiveHatch hatch){
        tag.putLong("revision",hatch.revision);
        tag.putString("state",hatch.controller()==null?"controller":hatch.network()==null?"offline":hatch.state);
        ListTag list=new ListTag();
        for(var q:hatch.rules){
            var row=new CompoundTag();
            row.putString("recipe",q.recipe);row.putString("type",q.type);row.put("target",q.target.toTagGeneric());
            row.putBoolean("enabled",q.enabled);row.putBoolean("active",q.active);
            row.putBoolean("conflict",q.conflict);row.putBoolean("chance",q.chance);
            row.putInt("priority",q.priority);row.putInt("slot",q.slot);
            row.putLong("low",q.low);row.putLong("high",q.high);row.putLong("limit",q.limit);
            row.putLong("mergedLow",q.mergedLow);row.putLong("mergedHigh",q.mergedHigh);
            row.putLong("stored",q.stored);row.putLong("planned",q.planned);row.putLong("working",q.working);row.putLong("pending",q.pending);
            row.putString("status",q.enabled?q.status:"disabled");row.putString("detail",q.detail);
            list.add(row);
        }
        tag.put("rules",list);
    }
    static void write(CompoundTag data,String name,ProductionMeter.Report r){
        if(r==null)return;
        var tag=new CompoundTag();data.put(name,tag);
        tag.putString("address",r.address);tag.putInt("ticks",r.ticks);tag.putInt("batches",r.batches);
        tag.putInt("crossing",r.crossing);tag.putInt("unfinished",r.unfinished);tag.putLong("millis",r.elapsed/1_000_000);
        tag.putString("state",r.state);tag.putString("eu",r.energy.toString());
        tag.putBoolean("unknownEU",r.unknownEU);tag.putBoolean("unknownME",r.unknownME);
        tag.putBoolean("unknownInput",r.unknownInput);tag.putBoolean("unknownOutput",r.unknownOutput);
        tag.putBoolean("unknownCapacity",r.unknownCapacity);
        tag.putString("parallel",r.parallel.toString());tag.putString("threads",r.threads.toString());
        tag.putString("maxParallel",r.maxParallel.toString());tag.putString("maxThreads",r.maxThreads.toString());
        r.states.forEach((k,v)->tag.putInt("ticks."+k,v));
        ListTag list=new ListTag();tag.put("items",list);
        r.amounts.forEach((k,c)->{
            var row=new CompoundTag();row.put("key",k.toTagGeneric());row.putString("used",c.used.toString());
            row.putString("done",c.done.toString());row.putString("out",c.out.toString());
            row.putString("me",c.me.toString());row.putString("held",c.done.subtract(c.out).toString());
            row.putString("old",c.prior.toString());list.add(row);
        });
    }
}
