package com.gtl.enhancedcore.audit;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.capability.recipe.FluidRecipeCapability;
import com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability;
import com.gregtechceu.gtceu.api.capability.recipe.RecipeCapability;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.recipe.GTRecipeType;
import com.gregtechceu.gtceu.api.recipe.content.Content;
import com.gregtechceu.gtceu.api.recipe.ingredient.SizedIngredient;
import com.gregtechceu.gtceu.data.recipe.builder.GTRecipeBuilder;
import com.gregtechceu.gtceu.integration.jei.recipe.GTRecipeTypeCategory;
import com.gtl.enhancedcore.common.recipe.RecipeInputAdmission;
import java.io.BufferedWriter;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.*;
import java.util.zip.GZIPOutputStream;
import mezz.jei.api.constants.VanillaTypes;
import mezz.jei.api.recipe.RecipeIngredientRole;
import mezz.jei.common.Internal;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.TransientCraftingContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.*;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.level.material.Fluids;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.items.ItemStackHandler;
import net.minecraftforge.registries.ForgeRegistries;
import org.gtlcore.gtlcore.api.recipe.ingredient.LongIngredient;
import org.gtlcore.gtlcore.common.data.source_tooltip.SourceTooltip;

/**
 * Read the integrated server's final table and actual GT lookup, not a generated data pack.
 * For standalone use set recipeCoverageClient and the absolute recipeCoverageRoot. A combined
 * client may instead call run on the server thread and client on the render thread after login.
 * All inventories are isolated, in-memory fixtures; no live player or machine is edited.
 */
@Mod("enhancedcore_audit")
public final class RecipeCoverageChecks {
    private static final Gson GSON = new GsonBuilder().disableHtmlEscaping().create();
    private static final String PREFIX = "gtl.enhancedcore.recipeCoverage";
    private static final String WORLD = "recipe-coverage";
    private static final Set<String> CATALYSTS = Set.of("avaritia:infinity_catalyst", "avaritia:infinity_catalyst_eternal");
    private static final List<String> WOODS = List.of("oak", "spruce", "birch", "jungle", "acacia", "dark_oak",
            "bamboo", "cherry", "mangrove", "crimson", "warped", "rubber", "treated");
    private Path dir;
    private int frames;
    private boolean done;

    public RecipeCoverageChecks() {
        if (Boolean.getBoolean(PREFIX + "Client")) MinecraftForge.EVENT_BUS.addListener(this::frame);
    }

    private static Path isolated(Path dir) throws Exception {
        Path expected = Path.of(Objects.requireNonNull(System.getProperty(PREFIX + "Root"))).toRealPath();
        if (!dir.toRealPath().equals(expected) || !Files.isRegularFile(expected.resolve("recipe-coverage.marker"))
                || !Boolean.getBoolean("gtl.enhancedcore.memoryAuditProductionTicks")
                || !Files.readAllLines(expected.resolve("options.txt")).stream()
                        .filter(s -> s.startsWith("soundCategory_master:")).toList().equals(List.of("soundCategory_master:0.0"))) {
            throw new IllegalStateException("Isolated muted recipe audit required");
        }
        return expected;
    }

    private void frame(TickEvent.RenderTickEvent event) {
        if (done || event.phase != TickEvent.Phase.END) return;
        var mc = Minecraft.getInstance();
        try {
            if (dir == null) {
                if (mc.screen == null || mc.getOverlay() != null) return;
                dir = isolated(mc.gameDirectory.toPath());
                if (mc.level != null || Files.exists(dir.resolve("saves").resolve(WORLD))) {
                    throw new IllegalStateException("Refusing to reuse a world");
                }
                mc.options.pauseOnLostFocus = false;
                mc.createWorldOpenFlows().createFreshLevel(WORLD,
                        new LevelSettings("Recipe coverage", GameType.CREATIVE, false, Difficulty.PEACEFUL, true,
                                new GameRules(), WorldDataConfiguration.DEFAULT), new WorldOptions(20261215L, false, false),
                        registry -> registry.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT)
                                .value().createWorldDimensions());
                return;
            }
            if (mc.level == null || mc.player == null || Internal.getOptionalJeiRuntime().isEmpty() || ++frames < 100) return;
            done = true;
            var server = Objects.requireNonNull(mc.getSingleplayerServer());
            var result = server.submit(() -> {
                try { return run(server, dir); }
                catch (Exception error) { throw new IllegalStateException(error); }
            }).join();
            var front = client(mc, dir);
            write(dir, "recipe-finished.json", Map.of("records", result.get("records"), "client", front));
        } catch (Throwable failure) {
            done = true;
            failure.printStackTrace();
            if (dir == null) return;
            try { write(dir, "recipe-failure.json", Map.of("failure", failure.toString())); }
            catch (Exception error) { error.printStackTrace(); }
        }
        mc.stop();
    }

    private static void write(Path root, String file, Object value) throws Exception {
        Files.writeString(root.resolve(file), GSON.toJson(value), StandardOpenOption.CREATE_NEW);
    }

    /** Save exactly the controls, conditions, chance maps, NBT and tick IO used by the live table. */
    public static JsonObject describe(GTRecipe recipe) {
        var b = new GTRecipeBuilder(recipe.id, recipe.recipeType);
        var row = new JsonObject();
        row.addProperty("id", recipe.id.toString());
        row.addProperty("type", recipe.recipeType.registryName.toString());
        row.addProperty("ticks", recipe.duration);
        if (recipe.isFuel()) row.addProperty("fuel", true);
        row.add("in", b.capabilitiesToJson(recipe.inputs));
        row.add("out", b.capabilitiesToJson(recipe.outputs));
        row.add("perIn", b.capabilitiesToJson(recipe.tickInputs));
        row.add("perOut", b.capabilitiesToJson(recipe.tickOutputs));
        if (!recipe.inputChanceLogics.isEmpty()) row.add("inLogic", b.chanceLogicsToJson(recipe.inputChanceLogics));
        if (!recipe.outputChanceLogics.isEmpty()) row.add("outLogic", b.chanceLogicsToJson(recipe.outputChanceLogics));
        if (!recipe.tickInputChanceLogics.isEmpty()) row.add("perInLogic", b.chanceLogicsToJson(recipe.tickInputChanceLogics));
        if (!recipe.tickOutputChanceLogics.isEmpty()) row.add("perOutLogic", b.chanceLogicsToJson(recipe.tickOutputChanceLogics));
        var conditions = new JsonArray();
        for (var c : recipe.conditions) {
            var check = new JsonObject();
            check.addProperty("type", c.getClass().getName());
            check.addProperty("reverse", c.isReverse());
            check.add("value", c.serialize());
            conditions.add(check);
        }
        row.add("conditions", conditions);
        row.addProperty("data", recipe.data.toString());
        return row;
    }

    public static Map<String, Object> run(MinecraftServer server, Path root) throws Exception {
        var dir = isolated(root);
        if (!server.isSameThread()) throw new IllegalStateException("Run on the integrated server thread");
        var manager = server.getRecipeManager();
        var indexed = new IdentityHashMap<GTRecipeType, Set<ResourceLocation>>();
        var failures = new TreeMap<String, String>();
        var types = new TreeMap<String, Integer>();
        var seen = new HashSet<ResourceLocation>();
        int gtCount = 0, byType = 0, inTree = 0;
        try (var writer = new BufferedWriter(new OutputStreamWriter(new GZIPOutputStream(
                Files.newOutputStream(dir.resolve("recipe-final.jsonl.gz"), StandardOpenOption.CREATE_NEW)), StandardCharsets.UTF_8))) {
            for (var r : manager.getRecipes()) {
                var id = r.getId();
                var row = new JsonObject();
                row.addProperty("id", id.toString());
                try {
                    if (!seen.add(id) || manager.byKey(id).orElse(null) != r) throw new AssertionError("duplicate / by-key mismatch");
                    if (r instanceof GTRecipe gt) {
                        gtCount++;
                        row = describe(gt);
                        if (gt.recipeType.getRecipe(manager, id) == gt) byType++;
                        else row.addProperty("wrongTypeIndex", true);
                        var ids = indexed.computeIfAbsent(gt.recipeType, type -> {
                            var set = new HashSet<ResourceLocation>();
                            type.getLookup().getLookup().getRecipes(false).forEach(recipe -> set.add(recipe.id));
                            return set;
                        });
                        if (ids.contains(id)) inTree++;
                        else row.addProperty("notInTree", true);
                        inspect(gt, row);
                    } else {
                        inspect(server, r, row);
                    }
                    types.merge(row.get("type").getAsString(), 1, Integer::sum);
                } catch (Exception | AssertionError error) {
                    failures.put(id.toString(), error.toString());
                    row.addProperty("error", error.toString());
                }
                writer.write(GSON.toJson(row));
                writer.newLine();
            }
        }
        var summary = new TreeMap<String, Object>();
        summary.put("records", seen.size());
        summary.put("gt", gtCount);
        summary.put("byType", byType);
        summary.put("inTree", inTree);
        summary.put("types", types);
        summary.put("errors", failures);
        summary.put("VA", GTValues.VA);
        summary.put("V", GTValues.V);
        summary.put("ownItems", ForgeRegistries.ITEMS.getKeys().stream().filter(id -> id.getNamespace().equals("gtl_enhancedcore"))
                .map(Object::toString).sorted().toList());
        for (var id : List.of("gtl_enhancedcore", "gtlcore", "gtceu", "gtladditions", "avaritia")) {
            ModList.get().getModContainerById(id).ifPresent(mod -> summary.put(id, mod.getModInfo().getVersion().toString()));
        }
        write(dir, "recipe-coverage.json", summary);
        return summary;
    }

    private static void inspect(GTRecipe gt, JsonObject row) {
        var flags = new JsonArray();
        for (var part : Map.of("in", gt.inputs, "out", gt.outputs, "perIn", gt.tickInputs, "perOut", gt.tickOutputs).entrySet()) {
            var values = new JsonObject();
            for (var branch : part.getValue().entrySet()) {
                var cap = branch.getKey();
                var list = new JsonArray();
                for (var c : branch.getValue()) {
                    String key = part.getKey() + "." + cap.name + "." + list.size();
                    if (c.maxChance <= 0 || c.chance < 0 || c.chance > c.maxChance) flags.add("chance:" + key);
                    var entry = new JsonObject();
                    long amount;
                    if (cap == ItemRecipeCapability.CAP) {
                        var predicate = ItemRecipeCapability.CAP.of(c.content);
                        amount = predicate instanceof LongIngredient large ? large.getActualAmount()
                                : predicate instanceof SizedIngredient sized ? sized.getAmount() : 1;
                        var ids = accepted(predicate);
                        if (ids.isEmpty()) flags.add("item:" + key);
                        entry.add("ids", ids);
                    } else if (cap == FluidRecipeCapability.CAP) {
                        var predicate = FluidRecipeCapability.CAP.of(c.content);
                        amount = predicate.getAmount();
                        var ids = new JsonArray();
                        for (var stack : predicate.getStacks()) {
                            if (!stack.isEmpty() && predicate.test(stack)) ids.add(BuiltInRegistries.FLUID.getKey(stack.getFluid()).toString());
                        }
                        if (ids.isEmpty()) flags.add("fluid:" + key);
                        entry.add("ids", ids);
                    } else if (c.content instanceof Number number) {
                        amount = number.longValue();
                    } else {
                        amount = 1;
                    }
                    if (amount <= 0) flags.add("amount:" + key);
                    entry.addProperty("n", amount);
                    list.add(entry);
                }
                values.add(cap.name, list);
            }
            if (values.size() != 0) row.add(part.getKey() + "Match", values);
        }
        if (gt.duration <= 0) flags.add("duration");
        if (gt.outputs.isEmpty() && gt.tickOutputs.isEmpty()) flags.add("emptyOutput");
        // Production aggregation without any RNG: the exact consumed entries must survive, including duplicates.
        var admitted = new LinkedHashMap<RecipeCapability<?>, List<Content>>();
        var gate = new RecipeInputAdmission();
        gate.include(null, gt, false);
        gate.writeTo(admitted);
        for (var branch : gt.inputs.entrySet()) {
            var wanted = branch.getValue();
            var have = admitted.getOrDefault(branch.getKey(), List.of());
            if (!wanted.stream().filter(c -> c.chance != 0).toList().equals(have.stream().filter(c -> c.chance != 0).toList())) {
                flags.add("consumption:" + branch.getKey().name);
            }
            if (wanted.size() != have.size()) row.addProperty("shared." + branch.getKey().name, wanted.size() - have.size());
        }
        if (flags.size() != 0) row.add("flags", flags);
    }

    private static JsonArray accepted(Ingredient predicate) {
        var ids = new JsonArray();
        for (var stack : predicate.getItems()) {
            if (!stack.isEmpty() && predicate.test(stack)) ids.add(BuiltInRegistries.ITEM.getKey(stack.getItem()).toString());
        }
        return ids;
    }

    private static void inspect(MinecraftServer server, Recipe<?> recipe, JsonObject row) throws Exception {
        var id = recipe.getId();
        var key = id.toString();
        var type = BuiltInRegistries.RECIPE_TYPE.getKey(recipe.getType());
        row.addProperty("type", type == null ? recipe.getType().toString() : type.toString());
        row.addProperty("serializer", Objects.toString(BuiltInRegistries.RECIPE_SERIALIZER.getKey(recipe.getSerializer())));
        var product = recipe.getResultItem(server.registryAccess());
        if (!product.isEmpty()) {
            row.addProperty("result", BuiltInRegistries.ITEM.getKey(product.getItem()).toString());
            row.addProperty("count", product.getCount());
            if (product.hasTag()) row.addProperty("nbt", product.getTag().toString());
        }
        if (recipe instanceof AbstractCookingRecipe cook) {
            row.addProperty("ticks", cook.getCookingTime());
            row.addProperty("xp", cook.getExperience());
        }
        var inputs = new JsonArray();
        for (var ingredient : recipe.getIngredients()) {
            var entry = new JsonObject();
            if (!ingredient.isEmpty()) {
                entry.add("ids", accepted(ingredient));
                entry.add("raw", ingredient.toJson());
            }
            inputs.add(entry);
        }
        row.add("ingredients", inputs);
        if (CATALYSTS.contains(key)) {
            catalyst(recipe, product, row);
        } else if (recipe instanceof CraftingRecipe craft && (id.getNamespace().equals("gtl_enhancedcore")
                || key.startsWith("minecraft:kjs/gtmthings_creative_") || key.startsWith("kubejs:rocket_upgrade_")
                || key.equals("gtceu:shaped/mv_circuit_assembler") || key.equals("kubejs:fluid_pipe_duct")
                || key.endsWith("iron_pillar") && id.getNamespace().equals("kubejs"))) {
            var menu = new AbstractContainerMenu(null, -1) {
                @Override public ItemStack quickMoveStack(Player player, int slot) { return ItemStack.EMPTY; }
                @Override public boolean stillValid(Player player) { return false; }
            };
            var grid = new TransientCraftingContainer(menu, 3, 3);
            int width = craft instanceof ShapedRecipe shaped ? shaped.getWidth() : 3;
            int remove = -1;
            for (int i = 0; i < craft.getIngredients().size(); i++) {
                var ingredient = craft.getIngredients().get(i);
                if (ingredient.isEmpty()) continue;
                remove = i / width * 3 + i % width;
                grid.setItem(remove, ingredient.getItems()[0].copy());
            }
            boolean exact = craft.matches(grid, server.overworld()) && equal(product, craft.assemble(grid, server.registryAccess()));
            grid.setItem(remove, ItemStack.EMPTY);
            row.addProperty("trial", exact && !craft.matches(grid, server.overworld()));
        } else if (recipe instanceof SmithingRecipe smith && key.startsWith("minecraft:kjs/space_fermium_")) {
            // The vanilla smithing serializer does not have to expose its slots through getIngredients().
            try (var input = com.gtl.enhancedcore.GTLEnhancedcore.class.getResourceAsStream("/data/minecraft/recipes/" + id.getPath() + ".json");
                 var reader = new InputStreamReader(Objects.requireNonNull(input), StandardCharsets.UTF_8)) {
                var spec = JsonParser.parseReader(reader).getAsJsonObject();
                var slots = new SimpleContainer(3);
                int i = 0;
                for (var part : List.of("template", "base", "addition")) {
                    var ingredient = Ingredient.fromJson(spec.get(part));
                    slots.setItem(i++, ingredient.getItems()[0].copy());
                }
                boolean exact = smith.matches(slots, server.overworld()) && equal(product, smith.assemble(slots, server.registryAccess()));
                slots.setItem(2, ItemStack.EMPTY);
                row.addProperty("trial", exact && !smith.matches(slots, server.overworld()));
            }
        } else if (recipe instanceof AbstractCookingRecipe cook && (id.getNamespace().equals("fastsmelting")
                || id.getNamespace().equals("fastblasting"))) {
            var inv = new SimpleContainer(cook.getIngredients().get(0).getItems()[0].copy());
            boolean exact = cook.matches(inv, server.overworld()) && equal(product, cook.assemble(inv, server.registryAccess()));
            inv.setItem(0, ItemStack.EMPTY);
            row.addProperty("trial", exact && !cook.matches(inv, server.overworld()));
        }
    }

    private static boolean equal(ItemStack expected, ItemStack actual) {
        return !expected.isEmpty() && expected.getCount() == actual.getCount() && ItemStack.isSameItemSameTags(expected, actual);
    }

    private static void catalyst(Recipe<?> recipe, ItemStack product, JsonObject row) throws Exception {
        var slots = new ItemStackHandler(81);
        int count = recipe.getIngredients().size();
        for (int i = 0; i < count; i++) slots.setStackInSlot(i, recipe.getIngredients().get(i).getItems()[0].copy());
        // Re-Avaritia provides a handler overload, without the unsupported vanilla Container cast.
        var matches = recipe.getClass().getMethod("matches", IItemHandler.class);
        var assemble = recipe.getClass().getMethod("assemble", IItemHandler.class);
        boolean exact = Boolean.TRUE.equals(matches.invoke(recipe, slots)) && equal(product, (ItemStack) assemble.invoke(recipe, slots));
        boolean rejects = true;
        for (int i = 0; i < count; i++) {
            var saved = slots.getStackInSlot(i);
            slots.setStackInSlot(i, ItemStack.EMPTY);
            rejects &= Boolean.FALSE.equals(matches.invoke(recipe, slots));
            slots.setStackInSlot(i, saved);
        }
        // The ordinary JSON contributes seven inputs. This pack adds the singularity before play.
        var last = recipe.getId().getPath().endsWith("_eternal") ? "avaritia:eternal_singularity" : "avaritia:singularity";
        row.addProperty("exact", exact);
        row.addProperty("rejectsMissing", rejects);
        row.addProperty("trial", exact && rejects && count == 8
                && last.equals(BuiltInRegistries.ITEM.getKey(slots.getStackInSlot(count - 1).getItem()).toString())
                && "avaritia:infinity_catalyst".equals(row.get("result").getAsString()) && product.getCount() == 1);
    }

    /** Read the actual client registry and R-key index. Do not treat JEI's category totals as a lookup test. */
    public static Map<String, Object> client(Minecraft mc, Path root) throws Exception {
        var dir = isolated(root);
        if (!mc.isSameThread()) throw new IllegalStateException("Run on the render thread");
        var ids = new TreeSet<String>();
        for (var r : mc.getConnection().getRecipeManager().getRecipes()) ids.add(r.getId().toString());
        Files.write(dir.resolve("recipe-client-ids.txt"), ids, StandardOpenOption.CREATE_NEW);
        var runtime = Internal.getJeiRuntime();
        var manager = runtime.getRecipeManager();
        var factory = runtime.getJeiHelpers().getFocusFactory();
        var focused = new TreeMap<String, Boolean>();
        var visible = new TreeSet<String>();
        var selected = new HashSet<String>();
        for (var wood : WOODS) selected.add("gtceu:assembler/" + wood + "_hanging_sign");
        selected.addAll(List.of("gtceu:assembler/wood_distillation", "gtceu:assembly_line/advanced_neutron_activator",
                "gtceu:assembler/block_bus", "gtceu:assembler/conversion_simulate_card",
                "gtceu:alloy_smelter/pulsating_alloy_ingot", "gtceu:alloy_smelter/conductive_alloy_ingot",
                "kubejs:alloy_smelter/calorite_ingot"));
        selected.add("gtceu:assembler/ulv_power_transformer");
        for (var tier : List.of("uv", "uhv", "uev", "uiv", "uxv", "opv")) {
            for (var direction : List.of("input", "output")) {
                selected.add("gtceu:research_station/1_x_gtceu_" + tier + "_energy_" + direction + "_hatch");
            }
        }
        for (var category : manager.createRecipeCategoryLookup().get().toList()) {
            if (!(category instanceof GTRecipeTypeCategory gt)) continue;
            var type = gt.getRecipeType();
            for (var wrapper : manager.createRecipeLookup(type).get().toList()) {
                String id = wrapper.recipe.id.toString();
                visible.add(id);
                if (!selected.contains(id) && !id.startsWith("gtl_enhancedcore:") && !id.startsWith("lens_module:")
                        && !id.startsWith("mold_module:") && !id.startsWith("gtladditions:assembly_line/")) continue;
                int slot = 0;
                for (var item : wrapper.recipe.getOutputContents(ItemRecipeCapability.CAP)) {
                    var stacks = ItemRecipeCapability.CAP.of(item.content).getItems();
                    var k = id + "#item" + slot++;
                    if (stacks.length == 0 || stacks[0].isEmpty()) { focused.put(k, false); continue; }
                    var focus = factory.createFocus(RecipeIngredientRole.OUTPUT, VanillaTypes.ITEM_STACK, stacks[0]);
                    focused.put(k, manager.createRecipeLookup(type).limitFocus(List.of(focus)).get().anyMatch(w -> w == wrapper));
                }
                slot = 0;
                for (var fluid : wrapper.recipe.getOutputContents(FluidRecipeCapability.CAP)) {
                    var stacks = FluidRecipeCapability.CAP.of(fluid.content).getStacks();
                    var k = id + "#fluid" + slot++;
                    if (stacks.length == 0 || stacks[0].isEmpty()) { focused.put(k, false); continue; }
                    var probe = new net.minecraftforge.fluids.FluidStack(stacks[0].getFluid(), 1, stacks[0].getTag());
                    var focus = factory.createFocus(RecipeIngredientRole.OUTPUT, mezz.jei.api.forge.ForgeTypes.FLUID_STACK, probe);
                    focused.put(k, manager.createRecipeLookup(type).limitFocus(List.of(focus)).get().anyMatch(w -> w == wrapper));
                }
            }
        }
        Files.write(dir.resolve("recipe-jei-ids.txt"), visible, StandardOpenOption.CREATE_NEW);
        write(dir, "recipe-focus.json", focused);
        var summary = new TreeMap<String, Object>();
        summary.put("client", ids.size());
        summary.put("jei", visible.size());
        summary.put("focuses", focused.size());
        summary.put("missing", focused.entrySet().stream().filter(e -> !e.getValue()).map(Map.Entry::getKey).toList());
        summary.put("sources", sources());
        write(dir, "recipe-client.json", summary);
        return summary;
    }

    // Read the registered component by identity. Calling get_or_create$always here would alter the evidence.
    private static Map<String, Boolean> sources() throws Exception {
        var result = new TreeMap<String, Boolean>();
        var register = Class.forName("org.gtlcore.gtlcore.common.data.source_tooltip.register.SourceTooltipRegister$AlloySmelter");
        var fluidComponent = register.getDeclaredField("component_alloy_blast_smelter");
        var itemComponent = register.getDeclaredField("component_alloy_smelter");
        fluidComponent.setAccessible(true);
        itemComponent.setAccessible(true);
        for (var metal : List.of("bronze", "cupronickel", "tin_alloy", "invar", "brass", "electrum", "battery_alloy",
                "red_alloy", "blue_alloy", "magnalium", "pulsating_alloy", "conductive_alloy", "calorite")) {
            String stem = (metal.equals("calorite") ? "ad_astra:" : "gtceu:") + metal;
            var item = ForgeRegistries.ITEMS.getValue(new ResourceLocation(stem + "_ingot"));
            var fluid = ForgeRegistries.FLUIDS.getValue(new ResourceLocation(stem));
            result.put(stem + "_ingot", has(SourceTooltip.item_source_tooltips.get(item), itemComponent.get(null)));
            if (fluid != null && fluid != Fluids.EMPTY) {
                result.put(stem, has(SourceTooltip.fluid_source_tooltips.get(fluid), fluidComponent.get(null)));
            }
        }
        result.put("noFalseWater", !has(SourceTooltip.fluid_source_tooltips.get(Fluids.WATER), fluidComponent.get(null)));
        return result;
    }

    private static boolean has(Object tooltip, Object expected) throws Exception {
        if (tooltip == null) return false;
        var field = SourceTooltip.class.getDeclaredField("component$always");
        field.setAccessible(true);
        var always = field.get(tooltip);
        if (always == null) return false;
        var components = always.getClass().getDeclaredField("components");
        components.setAccessible(true);
        return ((List<?>) components.get(always)).stream().anyMatch(value -> value == expected);
    }
}
