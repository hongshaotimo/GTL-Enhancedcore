package com.gtl.enhancedcore.audit;

import com.google.gson.GsonBuilder;
import com.gregtechceu.gtceu.api.capability.recipe.FluidRecipeCapability;
import com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.integration.jei.recipe.GTRecipeTypeCategory;
import com.gregtechceu.gtceu.integration.jei.recipe.GTRecipeWrapper;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.stream.Collectors;
import mezz.jei.api.constants.RecipeTypes;
import mezz.jei.api.constants.VanillaTypes;
import mezz.jei.api.forge.ForgeTypes;
import mezz.jei.api.recipe.IFocus;
import mezz.jei.api.recipe.RecipeIngredientRole;
import mezz.jei.api.recipe.RecipeType;
import mezz.jei.common.Internal;
import mezz.jei.gui.bookmarks.RecipeBookmark;
import mezz.jei.gui.recipes.RecipesGui;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.Difficulty;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

/** Compare registered recipes with JEI's actual R/U lookups, not just its unfiltered lists. */
@Mod("enhancedcore_audit")
public final class RecipeLookupClientChecks {
    private static final Set<String> TARGETS = Set.of("gtlcore", "gtladditions", "gtl_enhancedcore");
    private static final List<String> SAMPLES = List.of("gtlcore:assembly_line/max_storage",
            "gtladditions:assembly_line/exotic_chemical_complex", "gtl_enhancedcore:assembly_line/equipment/star_core_stripper");
    private final Map<String, Object> report = new LinkedHashMap<>();
    private final Map<String, Integer> totals = new TreeMap<>();
    private final Map<String, Map<ResourceLocation, Boolean>> outputs = new TreeMap<>();
    private final Set<ResourceLocation> missingTargets = new TreeSet<>();
    private final List<String> results = new ArrayList<>();
    private final Map<String, IFocus<ItemStack>> samples = new LinkedHashMap<>();
    private Path dir;
    private int frames, shown;
    private boolean done, scanned;

    public RecipeLookupClientChecks() {
        MinecraftForge.EVENT_BUS.addListener(this::frame);
    }

    private void frame(TickEvent.RenderTickEvent event) {
        if (done || event.phase != TickEvent.Phase.END || !Boolean.getBoolean("gtl.enhancedcore.recipeLookupAudit")) return;
        var mc = Minecraft.getInstance();
        try {
            if (dir == null) {
                if (mc.screen == null || mc.getOverlay() != null) return;
                var path = mc.gameDirectory.toPath().toAbsolutePath().normalize();
                if (!path.startsWith(Path.of(System.getProperty("gtl.enhancedcore.previewNavigationRoot")).toAbsolutePath().normalize())
                        || !Files.isRegularFile(path.resolve("recipe-lookup.marker")) || Files.exists(path.resolve("saves/lookup"))
                        || mc.level != null || !Boolean.getBoolean("gtl.enhancedcore.memoryAuditProductionTicks"))
                    throw new IllegalStateException("Isolated recipe audit required");
                dir = path;
                mc.options.pauseOnLostFocus = false;
                mc.createWorldOpenFlows().createFreshLevel("lookup",
                        new LevelSettings("Recipe lookup", GameType.CREATIVE, false, Difficulty.PEACEFUL, true,
                                new GameRules(), WorldDataConfiguration.DEFAULT), new WorldOptions(20261215L, false, false),
                        registry -> registry.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT)
                                .value().createWorldDimensions());
                return;
            }
            if (mc.level == null || mc.player == null || Internal.getOptionalJeiRuntime().isEmpty() || ++frames < (scanned ? 25 : 150)) return;
            if (!scanned) {
                scan(mc);
                scanned = true;
            } else {
                if (!(mc.screen instanceof RecipesGui)) throw new AssertionError("R did not open JEI");
                try (var image = Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
                    image.writeToFile(dir.resolve("lookup-" + SAMPLES.get(shown - 1).split(":")[0] + ".png"));
                }
            }
            mc.setScreen(null);
            if (shown == SAMPLES.size()) {
                var server = mc.getSingleplayerServer();
                report.put("factory", server.submit(() -> FactoryRecipeProbe.run(server.overworld())).join());
                finish(null);
                return;
            }
            var key = SAMPLES.get(shown++);
            var focus = samples.get(key);
            if (focus == null) throw new AssertionError("No focused category / layout for " + key);
            Internal.getJeiRuntime().getRecipesGui().show(focus);
            frames = 0;
        } catch (Throwable failure) {
            finish(failure);
        }
    }

    private void scan(Minecraft mc) throws Exception {
        var runtime = Internal.getJeiRuntime();
        var manager = runtime.getRecipeManager();
        var factory = runtime.getJeiHelpers().getFocusFactory();
        var server = mc.getSingleplayerServer();
        var serverIds = server.submit(() -> server.getRecipeManager().getRecipes().stream().map(Recipe::getId)
                .collect(Collectors.toSet())).join();
        var clientIds = mc.getConnection().getRecipeManager().getRecipes().stream().map(Recipe::getId).collect(Collectors.toSet());
        report.put("server", serverIds.size());
        report.put("client", clientIds.size());
        var missing = new TreeSet<>(serverIds);
        missing.removeAll(clientIds);
        report.put("notSynced", missing.size());
        Files.write(dir.resolve("not-synced.txt"), missing.stream().map(Object::toString).toList());
        var registered = new HashSet<ResourceLocation>();
        results.add("type\trecipe\trole\tkind\tingredient\tfound");
        for (var category : manager.createRecipeCategoryLookup().get().toList()) {
            if (!(category instanceof GTRecipeTypeCategory gt)) continue;
            var type = gt.getRecipeType();
            var cache = new HashMap<String, Set<GTRecipeWrapper>>();
            for (var wrapper : manager.createRecipeLookup(type).get().toList()) {
                var recipe = wrapper.recipe;
                registered.add(recipe.id);
                // A scanner can display the unlocked product rather than the raw encoded research carrier.
                // Audit both without classifying every blank data stick as a matching research result.
                if (recipe.recipeType.isScanner()) {
                    var layout = manager.createRecipeLayoutDrawable(gt, wrapper, factory.getEmptyFocusGroup()).orElseThrow();
                    var role = RecipeIngredientRole.OUTPUT;
                    var displayed = layout.getRecipeSlotsView().getSlotViews(role).stream().flatMap(slot -> slot.getItemStacks())
                            .filter(stack -> !stack.isEmpty()).toList();
                    if (displayed.isEmpty()) throw new AssertionError("Empty research layout: " + recipe.id);
                    for (var stack : displayed) {
                        lookup(gt, wrapper, factory.createFocus(role, VanillaTypes.ITEM_STACK, stack), "research",
                                ForgeRegistries.ITEMS.getKey(stack.getItem()), stack.getTag(), cache);
                    }
                }
                for (var role : List.of(RecipeIngredientRole.OUTPUT, RecipeIngredientRole.INPUT)) {
                    boolean output = role == RecipeIngredientRole.OUTPUT;
                    var items = output ? recipe.getOutputContents(ItemRecipeCapability.CAP) : recipe.getInputContents(ItemRecipeCapability.CAP);
                    for (var content : items) {
                        var stacks = ItemRecipeCapability.CAP.of(content.content).getItems();
                        if (stacks.length == 0 || stacks[0].isEmpty()) continue;
                        var stack = stacks[0];
                        var item = ForgeRegistries.ITEMS.getKey(stack.getItem());
                        var focus = factory.createFocus(role, VanillaTypes.ITEM_STACK, stack);
                        boolean found = lookup(gt, wrapper, focus, "item", item, stack.getTag(), cache);
                        String id = recipe.id.toString();
                        if (found && output && SAMPLES.contains(id) && serverIds.contains(recipe.id) && clientIds.contains(recipe.id)
                                && manager.createRecipeCategoryLookup().limitFocus(List.of(focus)).get().anyMatch(c -> c == gt)) {
                            var layout = manager.createRecipeLayoutDrawable(gt, wrapper, factory.createFocusGroup(List.of(focus))).orElseThrow();
                            var bookmark = RecipeBookmark.create(layout, runtime.getIngredientManager());
                            if (layout.getRecipe() != wrapper || bookmark == null || bookmark.getRecipe() != wrapper
                                    || layout.getRecipeSlotsView().getSlotViews(role).stream().flatMap(slot -> slot.getItemStacks())
                                    .noneMatch(s -> ItemStack.isSameItemSameTags(s, stack))) throw new AssertionError("Layout or identity mismatch " + id);
                            samples.put(id, focus);
                        }
                    }
                    var fluids = output ? recipe.getOutputContents(FluidRecipeCapability.CAP) : recipe.getInputContents(FluidRecipeCapability.CAP);
                    for (var content : fluids) {
                        var stacks = FluidRecipeCapability.CAP.of(content.content).getStacks();
                        if (stacks.length == 0 || stacks[0].isEmpty()) continue;
                        var stack = stacks[0];
                        var fluid = new net.minecraftforge.fluids.FluidStack(stack.getFluid(), 1, stack.getTag());
                        lookup(gt, wrapper, factory.createFocus(role, ForgeTypes.FLUID_STACK, fluid), "fluid",
                                ForgeRegistries.FLUIDS.getKey(stack.getFluid()), stack.getTag(), cache);
                    }
                }
            }
        }
        report.put("registeredGT", registered.size());
        report.put("samples", samples.keySet());
        var omitted = new TreeSet<String>();
        for (var recipe : mc.getConnection().getRecipeManager().getRecipes()) {
            if (!(recipe instanceof GTRecipe gt) || registered.contains(gt.id)) continue;
            if (TARGETS.contains(gt.id.getNamespace()) && !gt.id.getPath().startsWith("disassembly/")) missingTargets.add(gt.id);
            for (var content : gt.getOutputContents(ItemRecipeCapability.CAP)) {
                var stacks = ItemRecipeCapability.CAP.of(content.content).getItems();
                if (stacks.length != 0 && !stacks[0].isEmpty()) omitted.add(gt.id + "\t" + ForgeRegistries.ITEMS.getKey(stacks[0].getItem()));
            }
        }
        Files.write(dir.resolve("not-registered.tsv"), omitted);
        vanilla(mc, RecipeTypes.CRAFTING, "craft");
        vanilla(mc, RecipeTypes.SMITHING, "smith");
        vanilla(mc, RecipeTypes.SMELTING, "smelt");
        Files.write(dir.resolve("recipe-lookup.tsv"), results);
        var summary = new TreeMap<String, String>();
        outputs.forEach((key, matches) -> summary.put(key,
                matches.values().stream().filter(Boolean::booleanValue).count() + "/" + matches.size()));
        report.put("focusByOutputMod", summary);
        report.put("missingTargetRecipes", missingTargets.size());
        if (!serverIds.equals(clientIds)) throw new AssertionError("Client/server recipe IDs differ");
        if (TARGETS.stream().anyMatch(ns -> !outputs.containsKey(ns + "/item") || !outputs.containsKey(ns + "/craft"))
                || outputs.values().stream().anyMatch(matches -> matches.containsValue(false)) || !missingTargets.isEmpty())
            throw new AssertionError("Missing focused results: " + summary + " " + missingTargets.stream().limit(5).toList());
    }

    private <T extends Recipe<?>> void vanilla(Minecraft mc, RecipeType<T> type, String kind) {
        var runtime = Internal.getJeiRuntime();
        var manager = runtime.getRecipeManager();
        var factory = runtime.getJeiHelpers().getFocusFactory();
        for (var recipe : manager.createRecipeLookup(type).get().toList()) {
            var stack = recipe.getResultItem(mc.level.registryAccess());
            if (stack.isEmpty()) continue;
            var focus = factory.createFocus(RecipeIngredientRole.OUTPUT, VanillaTypes.ITEM_STACK, stack);
            boolean found = manager.createRecipeLookup(type).limitFocus(List.of(focus)).get().anyMatch(r -> r == recipe);
            record(type.getUid().getPath(), recipe.getId(), focus.getRole(), kind, ForgeRegistries.ITEMS.getKey(stack.getItem()), found);
        }
    }

    private boolean lookup(GTRecipeTypeCategory gt, GTRecipeWrapper wrapper, IFocus<?> focus, String kind,
                           ResourceLocation id, Object tag, Map<String, Set<GTRecipeWrapper>> cache) {
        var type = gt.getRecipeType();
        var hits = cache.computeIfAbsent(focus.getRole() + "/" + kind + "/" + id + "/" + tag, unused -> {
            Set<GTRecipeWrapper> matches = Collections.newSetFromMap(new IdentityHashMap<>());
            Internal.getJeiRuntime().getRecipeManager().createRecipeLookup(type).limitFocus(List.of(focus)).get().forEach(matches::add);
            return matches;
        });
        boolean found = hits.contains(wrapper);
        record(type.getUid().toString(), wrapper.recipe.id, focus.getRole(), kind, id, found);
        return found;
    }

    private void record(String type, ResourceLocation recipe, RecipeIngredientRole role, String kind, ResourceLocation id, boolean found) {
        if (!found && (TARGETS.contains(id.getNamespace()) || TARGETS.contains(recipe.getNamespace()) || kind.equals("research")))
            missingTargets.add(recipe);
        if (role == RecipeIngredientRole.OUTPUT && TARGETS.contains(id.getNamespace())) {
            outputs.computeIfAbsent(id.getNamespace() + "/" + kind, unused -> new HashMap<>())
                    .merge(recipe, found, Boolean::logicalAnd);
        }
        totals.merge(role + "_" + kind + (found ? "_hit" : "_miss"), 1, Integer::sum);
        results.add(type + "\t" + recipe + "\t" + role + "\t" + kind + "\t" + id + "\t" + found);
    }

    private void finish(Throwable failure) {
        done = true;
        if (failure != null) failure.printStackTrace();
        try {
            report.put("totals", totals);
            report.put("status", failure == null ? "PASS" : "FAIL");
            report.put("error", failure == null ? "" : failure.toString());
            if (dir != null) Files.writeString(dir.resolve("recipe-lookup.json"), new GsonBuilder().setPrettyPrinting().create().toJson(report));
        } catch (Exception error) { error.printStackTrace(); }
        Minecraft.getInstance().stop();
    }
}
