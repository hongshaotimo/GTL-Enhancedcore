
package com.gtl.enhancedcore.common.recipe;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import com.gtl.enhancedcore.common.registration.FusionCoreItems;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Pattern;
import net.minecraft.resources.ResourceLocation;

/** Late remap of actual item IDs preserving all recipe IDs, GT research identifiers, NBT and amounts. */
public final class FusionCoreRecipes {
    private static final Pattern ITEM_ID = Pattern.compile(
            "(?<![a-z0-9_:/.-])gtceu:(?:luv|zpm|uv|uhv|uev)_(?:compressed_)?fusion_reactor(?![a-z0-9_:/.-])");
    private FusionCoreRecipes() {}

    public static Map<ResourceLocation, JsonElement> rewrite(Map<ResourceLocation, JsonElement> source) {
        var out = new LinkedHashMap<ResourceLocation, JsonElement>(source.size());
        source.forEach((key, value) -> out.put(key, replace(value)));
        return out;
    }

    public static JsonObject rewriteOne(JsonObject source) { return replace(source).getAsJsonObject(); }

    private static JsonElement replace(JsonElement value) {
        if (value.isJsonPrimitive() && value.getAsJsonPrimitive().isString()) {
            String text = value.getAsString();
            String exact = FusionCoreItems.replacement(text);
            if (exact != null) return new JsonPrimitive(exact);
            if (!text.startsWith("{") && !text.startsWith("[")) return value;
            // A serialized ItemStack may be in an SNBT string. Match exact registry ID
            // tokens, not old research IDs such as 1x_gtceu_uv_fusion_reactor.
            String next = ITEM_ID.matcher(text).replaceAll(m -> FusionCoreItems.replacement(m.group()));
            return text.equals(next) ? value : new JsonPrimitive(next);
        }
        if (value.isJsonArray()) {
            JsonArray ary = null;
            var original = value.getAsJsonArray();
            for (int i = 0; i < original.size(); i++) {
                JsonElement prior = original.get(i), next = replace(prior);
                if (prior != next && ary == null) ary = original.deepCopy();
                if (prior != next) ary.set(i, next);
            }
            return ary == null ? value : ary;
        }
        if (value.isJsonObject()) {
            JsonObject object = null;
            var original = value.getAsJsonObject();
            for (var entry : original.entrySet()) {
                JsonElement prior = entry.getValue(), next = replace(prior);
                if (prior != next && object == null) object = original.deepCopy();
                if (prior != next) object.add(entry.getKey(), next);
            }
            return object == null ? value : object;
        }
        return value;
    }
}
