package com.gtl.enhancedcore.common.production;

import appeng.api.stacks.AEKey;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;

/** The latch belongs to a rule, not to the transient network or screen. Quantities are items or mB. */
final class StockRule {
    UUID id=UUID.randomUUID();
    String type,recipe;
    AEKey target;
    long low,high,limit;
    int priority,slot=-1;
    UUID buffer;
    CompoundTag pattern;
    boolean enabled,active;
    long stored,planned,working,pending,mergedLow,mergedHigh;
    boolean conflict,chance;
    String status="idle",detail="";
    StockRule(String type,String recipe,AEKey target){
        this.type=type;this.recipe=recipe;this.target=target;
    }
    static boolean demand(boolean latched,long count,long low,long high){
        return count<high&&(count<low||latched);
    }
    boolean valid(){
        return ResourceLocation.tryParse(type)!=null&&ResourceLocation.tryParse(recipe)!=null&&target!=null
                &&low>0&&high>=low&&priority>=0&&priority<=3&&limit>0&&limit<=Integer.MAX_VALUE
                &&(slot==-1||slot>=0&&buffer!=null&&pattern!=null);
    }
    CompoundTag save(){
        CompoundTag n=new CompoundTag();
        n.putUUID("id",id);n.putString("type",type);n.putString("recipe",recipe);
        n.put("target",target.toTagGeneric());n.putLong("low",low);n.putLong("high",high);
        n.putInt("priority",priority);n.putLong("limit",limit);n.putBoolean("enabled",enabled);
        n.putBoolean("active",active);n.putInt("slot",slot);
        if(buffer!=null){n.putUUID("buffer",buffer);n.put("pattern",pattern.copy());}
        return n;
    }
    static StockRule load(CompoundTag n){
        var q=new StockRule(n.getString("type"),n.getString("recipe"),AEKey.fromTagGeneric(n.getCompound("target")));
        q.id=n.getUUID("id");q.low=n.getLong("low");q.high=n.getLong("high");q.limit=n.getLong("limit");
        q.priority=n.getInt("priority");q.slot=n.getInt("slot");q.enabled=n.getBoolean("enabled");q.active=n.getBoolean("active");
        if(q.slot>=0){q.buffer=n.getUUID("buffer");q.pattern=n.getCompound("pattern").copy();}
        if(!q.valid())throw new IllegalArgumentException("Invalid stock rule");
        return q;
    }
}
