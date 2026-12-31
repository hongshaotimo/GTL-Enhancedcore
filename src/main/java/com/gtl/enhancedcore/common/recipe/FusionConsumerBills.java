package com.gtl.enhancedcore.common.recipe;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.recipe.content.Content;
import com.gregtechceu.gtceu.api.recipe.ingredient.SizedIngredient;
import com.gtl.enhancedcore.common.structure.FusionDirectBudget;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.crafting.Ingredient;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Four production recipes used dismantled, individually paid tier-V controllers as raw materials.
 * Reuse the real tier-V upgrade bill. No proxy item, controller output, research ID, or upgrade rule changes. */
public final class FusionConsumerBills {
    private FusionConsumerBills() {}
    private record Spec(boolean compressed, int number) {}
    private static final Map<ResourceLocation, Spec> RULES = Map.of(
        recipe("assembly_line/macro_atomic_resonant_fragment_stripper"), new Spec(true, 64),
        recipe("assembler_module/black_hole_seed"), new Spec(true, 64),
        recipe("suprachronal_assembly_line/heliofusion_exoticizer"), new Spec(true, 64),
        recipe("suprachronal_assembly_line/heliothermal_plasma_fabricator"), new Spec(false, 256));
    private static ResourceLocation recipe(String path) { return new ResourceLocation("gtladditions", path); }
    public static boolean applies(ResourceLocation id) { return id != null && RULES.containsKey(id); }

    private static boolean paid(Ingredient leaf, boolean compressed) {
        JsonElement value = leaf.toJson();
        if (!value.isJsonObject()) return false;
        JsonObject j = value.getAsJsonObject();
        String family = compressed ? "compressed_" : "";
        if (j.size() == 1 && j.has("item"))
            return ("gtceu:uev_" + family + "fusion_reactor").equals(j.get("item").getAsString());
        return j.size()==3 && j.has("type") && j.has("item") && j.has("nbt") &&
            "forge:partial_nbt".equals(j.get("type").getAsString()) &&
            ("gtl_enhancedcore:" + family + "fusion_reactor_series").equals(j.get("item").getAsString()) &&
            "{gtladditionsStructureTier:{payment:[L;],unlocked:5}}".equals(j.get("nbt").getAsString());
    }
    private record Slot(JsonElement ingredient, int chance, int maxChance, int boost, String slot, String ui) {}
    private static boolean plain(Content c) {
        return c.chance == c.maxChance && c.chance > 0 && c.tierChanceBoost == 0
            && (c.slotName == null || c.slotName.isEmpty()) && (c.uiName == null || c.uiName.isEmpty());
    }
    private static void append(List<Content> rows, Map<Slot,Integer> slots, Ingredient base, int amount, Content row) {
        Slot key = new Slot(base.toJson(), row.chance, row.maxChance, row.tierChanceBoost, row.slotName, row.uiName);
        Integer at = slots.putIfAbsent(key, rows.size());
        if (at != null)
            amount = Math.addExact(amount, ((SizedIngredient) rows.get(at).content).getAmount());
        Content entry = new Content(SizedIngredient.create(base, amount), row.chance, row.maxChance, row.tierChanceBoost, row.slotName, row.uiName);
        if (at == null) rows.add(entry); else rows.set(at,entry);
    }
    public static void expand(ResourceLocation id, GTRecipe r) {
        if (r == null || !applies(id)) return;
        Spec spec = RULES.get(id);
        var cap = ItemRecipeCapability.CAP;
        List<Content> original = r.inputs.get(cap);
        if (original == null) return;
        var rows = new ArrayList<Content>();
        var slots = new HashMap<Slot,Integer>();
        Content shape = null;
        int amount = 0;
        for (var c : original) {
            if (!(cap.of(c.content) instanceof SizedIngredient si)) {rows.add(c); continue;}
            if (paid(si.getInner(), spec.compressed())) {
                if (!plain(c)) throw new IllegalStateException("Tier-controller input is no longer a regular consumed item in " + id);
                shape = c; amount = Math.addExact(amount, si.getAmount());
            } else if (plain(c)) append(rows,slots,si.getInner(),si.getAmount(),c);
            else rows.add(c);
        }
        if (amount == 0) return; // already expanded, or pack author has replaced this recipe
        if (amount != spec.number()) throw new IllegalStateException("Unexpected number of paid controllers in " + id + ": " + amount);
        for (var cost : FusionDirectBudget.itemCosts(spec.compressed(), 5)) {
            int count = Math.toIntExact(Math.multiplyExact(cost.getAmount(), (long)amount));
            Ingredient base = cost.getTag() != null ? Ingredient.of(cost.getTag()) : cost.getIngredient();
            append(rows,slots,base,count,shape);
        }
        r.inputs.put(cap,rows);
    }
}
