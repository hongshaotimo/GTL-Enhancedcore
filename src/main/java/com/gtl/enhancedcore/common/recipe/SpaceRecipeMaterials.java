package com.gtl.enhancedcore.common.recipe;

import java.util.function.Supplier;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.ItemLike;

/** Resolve pack-owned materials before GT constructs research keys, catalyst slots or structure predicates. */
public final class SpaceRecipeMaterials {
    private SpaceRecipeMaterials() {}

    public static String resolve(String id) {
        return switch (id) {
            case "ad_astra:tier_1_rocket" -> "kubejs:disabled_rocket_tier_1";
            case "ad_astra:tier_2_rocket" -> "kubejs:disabled_rocket_tier_2";
            case "ad_astra:tier_3_rocket" -> "kubejs:disabled_rocket_tier_3";
            case "ad_astra:tier_4_rocket" -> "kubejs:disabled_rocket_tier_4";
            case "ad_astra_rocketed:tier_5_rocket" -> "kubejs:disabled_rocket_tier_5";
            case "ad_astra_rocketed:tier_6_rocket" -> "kubejs:disabled_rocket_tier_6";
            case "ad_astra_rocketed:tier_7_rocket" -> "kubejs:disabled_rocket_tier_7";
            case "ad_astra:glowing_iron_pillar", "ad_astra:marked_iron_pillar", "ad_astra:aeronos_cap",
                    "ad_astra:moon_stone", "ad_astra:mars_stone", "ad_astra:venus_stone", "ad_astra:mercury_stone",
                    "ad_astra:glacio_stone", "ad_astra:ice_shard", "ad_astra:calorite_plate", "ad_astra:desh_plate" ->
                    "kubejs:" + id.substring("ad_astra:".length());
            default -> id;
        };
    }

    public static ItemLike material(ItemLike original) {
        var key = BuiltInRegistries.ITEM.getKey(original.asItem());
        if (!key.getNamespace().equals("ad_astra")) return original;
        var id = resolve(key.toString());
        return BuiltInRegistries.ITEM.getOptional(new ResourceLocation(id))
                .orElseThrow(() -> new IllegalStateException("Missing pack material " + id));
    }

    public static Supplier<?> material(Supplier<?> source) {
        var value = source.get();
        if (!(value instanceof ItemLike item)) return source;
        var mapped = material(item);
        return mapped == item ? source : () -> mapped;
    }
}
