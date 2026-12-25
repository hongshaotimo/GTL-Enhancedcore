package com.gtl.enhancedcore.common.recipe;

import com.google.gson.*;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import java.util.*;
import net.minecraft.nbt.*;
import net.minecraft.resources.ResourceLocation;

/** Changes acquisition and the identity of real inputs only. No changes to research IDs,
 * recipe costs, catalysts, durations, or the four structure-series' upgrade/payment logic. */
public final class FusionCoreRecipes {
    private FusionCoreRecipes() {}
    private record Part(String controller, int tier) {}
    private static final Map<String, Part> PARTS;
    static {
        Map<String,Part> p = new HashMap<>();
        String[] vs = {"luv","zpm","uv","uhv","uev"};
        for (boolean compressed : new boolean[]{false,true}) for (int i=0; i<vs.length; ++i) {
            String v = vs[i];
            Part part = new Part("gtl_enhancedcore:"+(compressed?"compressed_":"")+"fusion_reactor_series",i+1);
            p.put("gtceu:"+v+(compressed?"_compressed":"")+"_fusion_reactor",part);
            p.put("gtl_enhancedcore:fusion_"+(compressed?"compressed":"ordinary")+"_core_"+v,part);
        }
        PARTS = Map.copyOf(p);
    }
    private static Part part(JsonElement x) {
        return x!=null && x.isJsonPrimitive() && x.getAsJsonPrimitive().isString() ? PARTS.get(x.getAsString()) : null;
    }
    private static CompoundTag paid(int tier) {
        var r = new CompoundTag();
        r.putInt("unlocked",tier);
        r.putLongArray("payment",new long[0]);
        return r;
    }
    private static JsonObject tagged(Part p) {
        var x = new JsonObject(); x.addProperty("type","forge:partial_nbt"); x.addProperty("item",p.controller());
        var tag = new CompoundTag(); tag.put("gtladditionsStructureTier",paid(p.tier()));
        x.addProperty("nbt",tag.toString()); return x;
    }
    private static JsonElement ingredient(Part p) {
        if (p.tier()!=1) return tagged(p);
        // A newly crafted base has no tag. Also accept an actually dismantled tier I,
        // but never consume a paid tier II-V as a cheap base ingredient.
        var blank = new JsonObject(); blank.addProperty("type","forge:nbt"); blank.addProperty("item",p.controller());
        var a = new JsonArray(); a.add(blank); a.add(tagged(p)); return a;
    }
    private static boolean mayContainStack(String s) {
        return s.startsWith("{") && (s.contains("fusion_reactor")||s.contains("fusion_ordinary_core_")||s.contains("fusion_compressed_core_"));
    }
    /** Serialized stack data only; unrelated strings (especially research IDs) are not IDs. */
    private static boolean rewriteTag(Tag t) {
        if (t instanceof CompoundTag c) {
            boolean changed=false;
            if (c.contains("id",Tag.TAG_STRING) && c.contains("Count",Tag.TAG_ANY_NUMERIC)) {
                Part p=PARTS.get(c.getString("id"));
                if (p!=null) {
                    c.putString("id",p.controller());
                    if (p.tier()>1) {
                        var extra=c.getCompound("tag"); extra.put("gtladditionsStructureTier",paid(p.tier())); c.put("tag",extra);
                    }
                    changed=true;
                }
            }
            for (String k:c.getAllKeys()) changed |= rewriteTag(c.get(k));
            return changed;
        }
        if (t instanceof ListTag l) { boolean changed=false; for(var child:l) changed |= rewriteTag(child); return changed; }
        return false;
    }
    private enum Slot { OTHER, IN, OUT }
    private static boolean upper(JsonElement x) {
        if (x==null || x.isJsonNull()) return false;
        var p=part(x); if(p!=null) return p.tier()>1;
        if (x.isJsonArray()) for (var e:x.getAsJsonArray()) {if (upper(e)) return true;}
        if (x.isJsonObject()) for (var entry:x.getAsJsonObject().entrySet()) {if (upper(entry.getValue())) return true;}
        return false;
    }
    public static boolean obsolete(JsonObject o) {
        return upper(o.get("outputs")) || upper(o.get("result")) || upper(o.get("tickOutputs"));
    }
    private static JsonElement walk(JsonElement e, Slot slot) {
        if (e.isJsonArray()) {
            var a=e.getAsJsonArray(); JsonArray copy=null;
            for(int i=0;i<a.size();i++){var old=a.get(i);var n=walk(old,slot);if(n!=old){if(copy==null)copy=a.deepCopy();copy.set(i,n);}}
            return copy==null?e:copy;
        }
        if (e.isJsonObject()) {
            var o=e.getAsJsonObject(); JsonObject copy=null;
            Part p=part(o.get("item"));
            if (p!=null && slot==Slot.IN) {
                // Only actual vanilla ItemValue leaves. Reject unexpected legacy predicates rather
                // than silently losing another predicate or unexpectedly broadening the input.
                if(o.size()!=1) throw new IllegalStateException("Unexpected legacy fusion ingredient: "+o);
                return ingredient(p);
            }
            for(var ent:o.entrySet()) {
                var k=ent.getKey(); var old=ent.getValue();
                Slot next=switch(k){case "inputs","tickInputs","ingredients","key" -> Slot.IN;
                    case "outputs","tickOutputs","result" -> Slot.OUT; default -> slot;};
                var n=walk(old,next);
                if(n!=old){if(copy==null)copy=o.deepCopy();copy.add(k,n);}
            }
            return copy==null?e:copy;
        }
        if (e.isJsonPrimitive() && e.getAsJsonPrimitive().isString()) {
            Part p=part(e);
            if(p!=null) {
                if(slot==Slot.IN && p.tier()>1) throw new IllegalStateException("Unqualified tiered fusion input: "+e);
                return new JsonPrimitive(p.controller());
            }
            String s=e.getAsString();
            if(mayContainStack(s)) try {
                var t=TagParser.parseTag(s);
                if(rewriteTag(t))return new JsonPrimitive(t.toString());
            } catch(CommandSyntaxException ex){throw new IllegalStateException("Invalid fusion stack data",ex);}
        }
        return e;
    }
    public static JsonObject rewriteOne(JsonObject source) { return walk(source,Slot.OTHER).getAsJsonObject(); }
    public static Map<ResourceLocation, JsonElement> rewrite(Map<ResourceLocation, JsonElement> source) {
        var out=new LinkedHashMap<ResourceLocation,JsonElement>(source.size());
        source.forEach((id,v)->{
            if (!v.isJsonObject()) out.put(id,v);
            else if (!obsolete(v.getAsJsonObject())) out.put(id,rewriteOne(v.getAsJsonObject()));
        });
        return out;
    }
}
