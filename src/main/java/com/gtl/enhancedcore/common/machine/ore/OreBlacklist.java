package com.gtl.enhancedcore.common.machine.ore;

import appeng.api.stacks.AEItemKey;
import java.util.*;
import net.minecraft.nbt.*;
import net.minecraft.resources.ResourceLocation;

/** Per-controller intake policy. Existing stock/paid batches are intentionally not discarded or stopped. */
final class OreBlacklist {
    private final Set<ResourceLocation> ids=new LinkedHashSet<>();
    private boolean enabled;
    private long revision;
    boolean enabled(){return enabled;}
    long revision(){return revision;}
    Set<ResourceLocation> ids(){return Collections.unmodifiableSet(ids);}
    boolean blocks(AEItemKey key){return enabled&&ids.contains(key.getId());}
    void setEnabled(boolean value){if(enabled!=value){enabled=value;revision++;}}
    void set(ResourceLocation id,boolean listed){if(listed?ids.add(id):ids.remove(id))revision++;}
    void clear(){if(!ids.isEmpty()){ids.clear();revision++;}}
    void save(CompoundTag tag){
        tag.putBoolean("blacklistEnabled",enabled);
        var list=new ListTag();
        for(var id:ids)list.add(StringTag.valueOf(id.toString()));
        tag.put("oreBlacklist",list);
    }
    void load(CompoundTag tag){
        enabled=tag.getBoolean("blacklistEnabled");
        ids.clear();
        var list=tag.getList("oreBlacklist",Tag.TAG_STRING);
        for(int i=0;i<list.size();i++){
            var id=ResourceLocation.tryParse(list.getString(i));
            if(id!=null)ids.add(id);
        }
        revision++;
    }
}
