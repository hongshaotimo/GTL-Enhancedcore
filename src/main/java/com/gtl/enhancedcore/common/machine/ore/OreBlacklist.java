package com.gtl.enhancedcore.common.machine.ore;

import appeng.api.stacks.AEItemKey;
import java.util.*;
import net.minecraft.nbt.*;
import net.minecraft.resources.ResourceLocation;

/** Per-controller intake policy. Existing stock/paid batches are intentionally not discarded or stopped. */
final class OreBlacklist {
    private final Set<ResourceLocation> ids=new LinkedHashSet<>();
    // An explicit return blocks this item even when the global filter is disabled.
    // Other dormant filter entries must not be activated implicitly.
    private final Set<ResourceLocation> returned=new LinkedHashSet<>();
    void blockReturn(ResourceLocation id){
        set(id,true);
        if(returned.add(id))revision++;
    }
    private boolean enabled;
    private long revision;
    boolean enabled(){return enabled;}
    long revision(){return revision;}
    Set<ResourceLocation> ids(){return Collections.unmodifiableSet(ids);}
    boolean blocks(AEItemKey key){return returned.contains(key.getId())||enabled&&ids.contains(key.getId());}
    void setEnabled(boolean value){if(enabled!=value){enabled=value;revision++;}}
    void set(ResourceLocation id,boolean listed){if(!listed&&returned.remove(id))revision++;if(listed?ids.add(id):ids.remove(id))revision++;}
    void clear(){if(!ids.isEmpty()){ids.clear();returned.clear();revision++;}}
    void save(CompoundTag tag){
        tag.putBoolean("blacklistEnabled",enabled);
        var list=new ListTag();
        for(var id:ids)list.add(StringTag.valueOf(id.toString()));
        tag.put("oreBlacklist",list);var keep=new ListTag();for(var id:returned)keep.add(StringTag.valueOf(id.toString()));tag.put("returnedOreBlacklist",keep);
    }
    void load(CompoundTag tag){
        enabled=tag.getBoolean("blacklistEnabled");
        ids.clear();
        var list=tag.getList("oreBlacklist",Tag.TAG_STRING);
        for(int i=0;i<list.size();i++){
            var id=ResourceLocation.tryParse(list.getString(i));
            if(id!=null)ids.add(id);
        }
        returned.clear();
        var keep=tag.getList("returnedOreBlacklist",Tag.TAG_STRING);
        for(int i=0;i<keep.size();i++){var id=ResourceLocation.tryParse(keep.getString(i));if(id!=null&&ids.contains(id))returned.add(id);}
        revision++;
    }
}
