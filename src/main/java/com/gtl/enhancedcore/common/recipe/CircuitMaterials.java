package com.gtl.enhancedcore.common.recipe;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability;
import com.gregtechceu.gtceu.api.recipe.content.Content;
import com.gregtechceu.gtceu.api.recipe.ingredient.FluidIngredient;
import com.gregtechceu.gtceu.api.recipe.ingredient.SizedIngredient;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import org.apache.commons.lang3.mutable.MutableObject;

/** Selector cache scoped to one reload. Never resolve item tags from the preceding world's bindings. */
final class CircuitMaterials {
    private static final Pattern CONFIG = Pattern.compile("Configuration[\\\"']?\\s*:\\s*(\\d+)");
    private static final Pattern LASER = Pattern.compile("kubejs:laser_([0-9]{1,2})");
    private final Map<String, Integer> tools = new HashMap<>();
    private final Map<String, Integer> colors = new HashMap<>();
    private final Map<TagKey<?>, Set<String>> tags = new HashMap<>();
    private final Map<JsonElement, ItemKey> items = new HashMap<>();
    private final Object context;
    private final Method getTag;

    CircuitMaterials() {
        // KubeJS is a runtime dependency of this injection, absent from the core's compile classpath.
        try {
            var api = Class.forName("dev.latvian.mods.kubejs.item.ingredient.TagContext");
            context = ((MutableObject<?>) api.getField("INSTANCE").get(null)).getValue();
            getTag = api.getMethod("getTag", TagKey.class);
        } catch (ReflectiveOperationException ex) {
            throw new IllegalStateException("Cannot read KubeJS recipe tag context", ex);
        }
        molds("casting", "ingot plate gear small_gear credit bottle nugget ball cylinder block anvil name rotor pill");
        molds("extruder", "plate rod ingot block gear small_gear ring bolt wire cell tiny_pipe small_pipe normal_pipe large_pipe huge_pipe bottle foil long_rod rotor");
        tools.put("kubejs:ingot_field_shape", 1);
        tools.put("kubejs:ball_field_shape", 2);
        tools.put("kubejs:non_linear_optical_lens", 15);
        tools.put("gtladditions:spacetime_lens", 16);
        int config = 32;
        for (String color : "white black red green brown blue purple cyan light_gray gray pink lime yellow light_blue magenta orange".split(" ")) {
            String tag = "forge:lenses/" + color;
            colors.put(tag, config);
            tools.put("gtceu:" + (color.equals("white") ? "" : color + "_") + "glass_lens", config);
            for (String id : itemTag(tag)) tools.put(id, config);
            config--;
        }
    }

    private void molds(String type, String names) {
        int config = 1;
        for (String name : names.split(" ")) tools.put("gtceu:" + name + "_" + type + "_mold", config++);
    }

    private Set<String> itemTag(String id) {
        return members(TagKey.create(Registries.ITEM, new ResourceLocation(id)));
    }

    private Set<String> members(TagKey<?> key) {
        return tags.computeIfAbsent(key, tag -> {
            Set<String> ids = new TreeSet<>();
            try {
                if (context != null) {
                    for (Object value : (Iterable<?>) getTag.invoke(context, tag)) {
                        ((Holder<?>) value).unwrapKey().ifPresent(k -> ids.add(k.location().toString()));
                    }
                } else if (tag.registry().equals(Registries.ITEM)) {
                    BuiltInRegistries.ITEM.getTagOrEmpty(TagKey.create(Registries.ITEM, tag.location()))
                            .forEach(h -> ids.add(BuiltInRegistries.ITEM.getKey(h.value()).toString()));
                } else {
                    BuiltInRegistries.FLUID.getTagOrEmpty(TagKey.create(Registries.FLUID, tag.location()))
                            .forEach(h -> ids.add(BuiltInRegistries.FLUID.getKey(h.value()).toString()));
                }
            } catch (ReflectiveOperationException ex) {
                throw new IllegalStateException("Cannot resolve " + tag, ex);
            }
            return ids;
        });
    }

    record ItemKey(Object material, int tool, int circuit, boolean producesTool, int wire) {}
    record FluidKey(Object material, Object nbt) {}

    FluidKey fluid(FluidIngredient ingredient) {
        var ids = new TreeSet<String>();
        for (var value : ingredient.values) {
            if (value instanceof FluidIngredient.TagValue tag) ids.addAll(members(tag.getTag()));
            else {
                var json = value.serialize();
                if (!json.has("fluid")) return new FluidKey(ingredient.toJson().getAsJsonObject().get("value"), ingredient.getNbt());
                ids.add(json.get("fluid").getAsString());
            }
        }
        return new FluidKey(ids.isEmpty() ? ingredient.toJson().getAsJsonObject().get("value") : ids, ingredient.getNbt());
    }

    ItemKey item(Content c) {
        var ingredient = ItemRecipeCapability.CAP.of(c.content);
        while (ingredient instanceof SizedIngredient sized) ingredient = sized.getInner();
        return items.computeIfAbsent(ingredient.toJson(), this::describe);
    }

    private ItemKey describe(JsonElement json) {
        var choices = new ArrayList<JsonObject>();
        atoms(json, choices);
        int tool = choices.isEmpty() ? -1 : 33;
        int wire = -1;
        boolean outputTool = false;
        var ids = new TreeSet<String>();
        boolean plain = !choices.isEmpty() && (json.isJsonArray() || !json.getAsJsonObject().has("type"));
        for (var choice : choices) {
            int number = -1;
            plain &= choice.size() == 1;
            if (choice.has("item")) {
                String id = choice.get("item").getAsString();
                ids.add(id);
                if (tools.containsKey(id) || id.endsWith("_casting_mold") || id.endsWith("_extruder_mold")
                        || id.endsWith("_field_shape") || id.endsWith("_lens")) {
                    number = tools.getOrDefault(id, 16);
                    outputTool = true;
                }
                if (id.endsWith("_wire") || id.endsWith("_cable")) {
                    wire = Math.max(wire, id.contains(":fine_") || id.endsWith("_fine_wire") ? 3 : 1);
                }
            } else {
                String tag = choice.get("tag").getAsString();
                var values = itemTag(tag);
                plain &= !values.isEmpty();
                ids.addAll(values);
                if (tag.equals("forge:lenses")) number = 32;
                else if (tag.startsWith("forge:lenses/")) number = colors.getOrDefault(tag, 16);
                else {
                    var laser = LASER.matcher(tag);
                    if (laser.matches()) number = 33 - Integer.parseInt(laser.group(1));
                }
            }
            tool = Math.min(tool, number);
        }
        return new ItemKey(plain ? ids : json, tool, circuit(json), outputTool, wire);
    }

    private static void atoms(JsonElement json, List<JsonObject> out) {
        if (json.isJsonArray()) json.getAsJsonArray().forEach(child -> atoms(child, out));
        if (!json.isJsonObject()) return;
        var obj = json.getAsJsonObject();
        if (obj.has("ingredient")) atoms(obj.get("ingredient"), out);
        else if (obj.has("item") || obj.has("tag")) out.add(obj);
        else if (obj.has("items")) atoms(obj.get("items"), out);
        else if (obj.has("children")) atoms(obj.get("children"), out);
    }

    private static int circuit(JsonElement json) {
        if (!json.isJsonObject()) return -1;
        var obj = json.getAsJsonObject();
        if (obj.has("ingredient")) return circuit(obj.get("ingredient"));
        if (obj.has("type") && "gtceu:circuit".equals(obj.get("type").getAsString())) return obj.get("configuration").getAsInt();
        if (!obj.has("item") || !"gtceu:programmed_circuit".equals(obj.get("item").getAsString())) return -1;
        var nbt = obj.get("nbt");
        if (nbt == null) return -1;
        if (nbt.isJsonObject() && nbt.getAsJsonObject().has("Configuration")) return nbt.getAsJsonObject().get("Configuration").getAsInt();
        var match = CONFIG.matcher(nbt.isJsonPrimitive() ? nbt.getAsString() : nbt.toString());
        return match.find() ? Integer.parseInt(match.group(1)) : -1;
    }
}
