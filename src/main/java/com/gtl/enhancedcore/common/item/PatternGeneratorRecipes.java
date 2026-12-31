package com.gtl.enhancedcore.common.item;

import appeng.api.crafting.PatternDetailsHelper;
import appeng.api.stacks.AEFluidKey;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.GenericStack;
import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.capability.recipe.FluidRecipeCapability;
import com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability;
import com.gregtechceu.gtceu.api.item.MetaMachineItem;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.recipe.GTRecipeType;
import com.gregtechceu.gtceu.api.recipe.RecipeHelper;
import com.gregtechceu.gtceu.api.recipe.content.Content;
import com.gregtechceu.gtceu.api.recipe.ingredient.FluidIngredient;
import com.gregtechceu.gtceu.api.recipe.ingredient.SizedIngredient;
import com.gregtechceu.gtceu.common.item.IntCircuitBehaviour;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import org.gtlcore.gtlcore.api.item.tool.ae2.patternTool.Ae2GtmProcessingPattern;
import org.gtlcore.gtlcore.api.recipe.ingredient.LongIngredient;
import org.gtlcore.gtlcore.integration.ae2.pattern.PatternEncoderMetadata;
import org.gtlcore.gtlcore.integration.ae2.pattern.PatternQuickUploadMetadata;

/** Reads actual registered machines and live server recipes; never changes recipe content. */
public final class PatternGeneratorRecipes {
    private PatternGeneratorRecipes() {}

    public record Entry(GTRecipe recipe, int circuit, List<PatternGeneratorFilter.Material> inputs,
                        List<PatternGeneratorFilter.Material> outputs, List<GenericStack> encodedInputs,
                        List<GenericStack> encodedOutputs) {
        public String id() { return recipe.id.toString(); }

        public boolean matches(PatternGeneratorSettings settings) {
            return PatternGeneratorFilter.matchesCircuit(settings.circuit, circuit)
                    && settings.allowsGhosts(inputs, true)
                    && settings.allowsGhosts(outputs, false)
                    && PatternGeneratorFilter.allows(inputs, PatternGeneratorFilter.keywords(settings.inputWhite),
                            settings.inputNamedItems, settings.inputNamedFluids, java.util.Set.of())
                    && PatternGeneratorFilter.allows(outputs, PatternGeneratorFilter.keywords(settings.outputWhite),
                            settings.outputNamedItems, settings.outputNamedFluids, java.util.Set.of());
        }
    }

    public static List<GTRecipeType> machineTypes(ItemStack machine) {
        if (machine.isEmpty() || !(machine.getItem() instanceof MetaMachineItem item)) return List.of();
        GTRecipeType[] types = item.getDefinition().getRecipeTypes();
        if (types == null) return List.of();
        return Arrays.stream(types).filter(type -> type != null && type.registryName != null).distinct().toList();
    }

    public static String typeTranslation(GTRecipeType type) {
        return type.registryName.getNamespace() + "." + type.registryName.getPath();
    }

    public static List<Entry> recipes(ServerPlayer player, GTRecipeType type) {
        return recipes(player,type,false);
    }

    /** Keep all-mode generation unchanged. Only the guarded mode has an index for GT conversion IDs. */
    public static List<GTRecipe> candidates(ServerPlayer player,GTRecipeType type,boolean conversions) {
        var direct=player.server.getRecipeManager().getAllRecipesFor(type);
        if (!conversions || type.getProxyRecipes().isEmpty()) return direct;
        var byId=new LinkedHashMap<ResourceLocation,GTRecipe>();
        for (var gt:direct) byId.put(gt.id,gt);
        for (var bucket:type.getProxyRecipes().values()) for (var gt:bucket)
            if (gt.recipeType==type && gt.id!=null) byId.putIfAbsent(gt.id,gt);
        // Keep one row for conflicting conversions. ReviewIndex will return VERIFY, never ABSENT.
        return List.copyOf(byId.values());
    }

    public static List<Entry> recipes(ServerPlayer player,GTRecipeType type,boolean conversions) {
        return candidates(player,type,conversions).stream()
                .map(PatternGeneratorRecipes::describe).filter(entry -> !entry.encodedOutputs().isEmpty())
                .sorted(Comparator.comparing(Entry::id)).toList();
    }

    public static Entry describe(GTRecipe recipe) {
        var inputs = new ArrayList<PatternGeneratorFilter.Material>();
        var outputs = new ArrayList<PatternGeneratorFilter.Material>();
        var encodedInputs = new ArrayList<GenericStack>();
        var encodedOutputs = new ArrayList<GenericStack>();
        int circuit = appendItems(recipe.getInputContents(ItemRecipeCapability.CAP), inputs, encodedInputs, true);
        appendItems(recipe.getOutputContents(ItemRecipeCapability.CAP), outputs, encodedOutputs, false);
        appendFluids(recipe.getInputContents(FluidRecipeCapability.CAP), inputs, encodedInputs);
        appendFluids(recipe.getOutputContents(FluidRecipeCapability.CAP), outputs, encodedOutputs);
        return new Entry(recipe, circuit, List.copyOf(inputs), List.copyOf(outputs),
                List.copyOf(encodedInputs), List.copyOf(encodedOutputs));
    }

    public static ItemStack encode(Entry entry, ServerPlayer player) {
        validate(entry, player);
        return encode(entry, player, entry.encodedInputs());
    }

    /**
     * Only used after a real pattern buffer has proved its non-consumed supplies.
     * Keep the programmed circuit in the physical pattern: the buffer extracts its
     * configuration, then removes it from the inputs advertised to AE.
     */
    public static List<GenericStack> bufferInputs(Entry entry) {
        var contents = new ArrayList<Content>();
        var items = entry.recipe().getInputContents(ItemRecipeCapability.CAP);
        var fluids = entry.recipe().getInputContents(FluidRecipeCapability.CAP);
        if (items != null) contents.addAll(items);
        if (fluids != null) contents.addAll(fluids);
        if (contents.size() != entry.encodedInputs().size())
            throw new IllegalArgumentException("Incomplete buffer inputs: " + entry.id());
        List<GenericStack> inputs = new ArrayList<>();
        for (int i = 0; i < contents.size(); i++) {
            var stack = entry.encodedInputs().get(i);
            if (contents.get(i).chance != 0 || stack.what() instanceof AEItemKey key
                    && IntCircuitBehaviour.isIntegratedCircuit(key.toStack())) inputs.add(stack);
        }
        return List.copyOf(inputs);
    }

    public static ItemStack encodeForBuffer(Entry entry, ServerPlayer player) {
        validate(entry, player);
        return encode(entry, player, bufferInputs(entry));
    }

    private static ItemStack encode(Entry entry, ServerPlayer player, List<GenericStack> inputs) {
        ItemStack encoded = PatternDetailsHelper.encodeProcessingPattern(inputs.toArray(GenericStack[]::new),
                entry.encodedOutputs().toArray(GenericStack[]::new));
        if (encoded == null || encoded.isEmpty()) return ItemStack.EMPTY;
        var pattern = new Ae2GtmProcessingPattern(encoded, player, entry.recipe());
        pattern.setLore(Component.translatable("gui.gtlcore.machine_colon")
                .append(Component.translatable(typeTranslation(entry.recipe().recipeType)))
                .append(entry.circuit()==PatternGeneratorFilter.NO_CIRCUIT
                        ? Component.translatable("gtl_enhancedcore.gui.pattern_generator.circuit_none")
                        : Component.translatable("gui.gtlcore.circuit_format", entry.circuit())));
        int tier = Math.max(0, Math.min(GTValues.VN.length - 1, RecipeHelper.getRecipeEUtTier(entry.recipe())));
        pattern.setLore(Component.translatable("gui.gtlcore.voltage_colon", GTValues.VN[tier], RecipeHelper.getInputEUt(entry.recipe())));
        ItemStack result = pattern.getPatternItemStack();
        // Lore re-encodes the AE pattern, so downstream recognition metadata is written last.
        PatternQuickUploadMetadata.writeRecipeTypeId(result, entry.recipe().recipeType.registryName);
        PatternEncoderMetadata.writeEncoder(result, player.getUUID(), player.getName().getString());
        result.getOrCreateTag().putString(com.gtl.enhancedcore.common.processreview.PatternQuery.MARKER, entry.id());
        return result;
    }

    private static int appendItems(List<Content> contents, List<PatternGeneratorFilter.Material> materials,
                                   List<GenericStack> encoded, boolean input) {
        int circuit = PatternGeneratorFilter.NO_CIRCUIT;
        if (contents == null) return circuit;
        for (Content content : contents) {
            if (content == null) continue;
            Ingredient ingredient = ItemRecipeCapability.CAP.of(content.getContent());
            if (ingredient == null || ingredient.isEmpty()) continue;
            ItemStack[] stacks = ingredient.getItems();
            if (stacks.length == 0 || stacks[0].isEmpty()) continue;
            for (ItemStack stack : stacks) if (!stack.isEmpty()) {
                materials.add(new PatternGeneratorFilter.Material(BuiltInRegistries.ITEM.getKey(stack.getItem()).toString(),
                        false, BuiltInRegistries.ITEM.getId(stack.getItem())));
            }
            ItemStack chosen = input ? chooseCircuit(ingredient, stacks[0]) : stacks[0];
            long amount = content.getContent() instanceof LongIngredient longIngredient ? longIngredient.getActualAmount()
                    : content.getContent() instanceof SizedIngredient sized ? sized.getAmount() : stacks[0].getCount();
            encoded.add(new GenericStack(AEItemKey.of(chosen), Math.max(1L, amount)));
            if (IntCircuitBehaviour.isIntegratedCircuit(chosen)) circuit = IntCircuitBehaviour.getCircuitConfiguration(chosen);
        }
        return circuit;
    }

    private static void appendFluids(List<Content> contents, List<PatternGeneratorFilter.Material> materials,
                                     List<GenericStack> encoded) {
        if (contents == null) return;
        for (Content content : contents) {
            if (content == null) continue;
            FluidIngredient ingredient = FluidRecipeCapability.CAP.of(content.getContent());
            if (ingredient == null || ingredient.isEmpty()) continue;
            var stacks = ingredient.getStacks();
            if (stacks.length == 0 || stacks[0].isEmpty()) continue;
            for (var stack : stacks) if (!stack.isEmpty()) {
                materials.add(new PatternGeneratorFilter.Material(BuiltInRegistries.FLUID.getKey(stack.getFluid()).toString(),
                        true, BuiltInRegistries.FLUID.getId(stack.getFluid())));
            }
            var chosen = stacks[0];
            AEFluidKey key = chosen.hasTag() ? AEFluidKey.of(chosen.getFluid(), chosen.getTag()) : AEFluidKey.of(chosen.getFluid());
            encoded.add(new GenericStack(key, Math.max(1L, ingredient.getAmount())));
        }
    }

    private static ItemStack chooseCircuit(Ingredient ingredient, ItemStack fallback) {
        // Only use a tier's universal circuit if the original ingredient itself accepts it.
        // This also preserves fixed circuit items and integrated-circuit NBT configurations.
        // The generator's circuit policy is deliberately narrow: only the pack's
        // universal circuit items are candidates, and only when the recipe ingredient accepts them.
        for (String tier : GTValues.VN) {
            var id = new ResourceLocation("kubejs", tier.toLowerCase(Locale.ROOT) + "_universal_circuit");
            if (!BuiltInRegistries.ITEM.containsKey(id)) continue;
            var candidate = new ItemStack(BuiltInRegistries.ITEM.get(id));
            if (ingredient.test(candidate)) return candidate;
        }
        return fallback;
    }

    /** Server-side validation runs again immediately before encoding, including direct-to-hatch batches. */
    public static void validate(Entry entry, ServerPlayer player) {
        if (entry.recipe().recipeType == null || entry.recipe().recipeType.registryName == null || entry.encodedOutputs().isEmpty()
                || com.gtl.enhancedcore.common.processreview.PatternLookup.resolve(player,
                        entry.recipe().recipeType.registryName.toString(),entry.id()) != entry.recipe())
            throw new IllegalArgumentException("Recipe missing or changed: " + entry.id());
        Entry canonical = describe(entry.recipe());
        if (!canonical.encodedInputs().equals(entry.encodedInputs())
                || !canonical.encodedOutputs().equals(entry.encodedOutputs()) || canonical.circuit() != entry.circuit())
            throw new IllegalArgumentException("Recipe contents changed: " + entry.id());
        for (GenericStack input : entry.encodedInputs()) {
            if (input == null || input.what() == null || input.amount() <= 0)
                throw new IllegalArgumentException("Invalid encoded input: " + entry.id());
        }
        for (GenericStack output : entry.encodedOutputs()) {
            if (output == null || output.what() == null || output.amount() <= 0)
                throw new IllegalArgumentException("Invalid encoded output: " + entry.id());
        }
    }
}
