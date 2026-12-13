package com.gtl.enhancedcore.audit;

import com.gregtechceu.gtceu.api.capability.recipe.FluidRecipeCapability;
import com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.recipe.GTRecipeType;
import com.gtladd.gtladditions.common.machine.multiblock.MultiBlockMachine;
import com.gtladd.gtladditions.common.recipe.GTLAddRecipesTypes;
import com.gregtechceu.gtceu.integration.jei.recipe.GTRecipeTypeCategory;
import com.gtl.enhancedcore.client.gui.ChangelogScreen;
import com.gtl.enhancedcore.client.gui.RecipeViewport;
import com.gtl.enhancedcore.client.gui.GtRecipeGrid;
import com.gregtechceu.gtceu.integration.jei.recipe.GTRecipeWrapper;
import com.lowdragmc.lowdraglib.gui.widget.WidgetGroup;
import mezz.jei.api.gui.ingredient.IRecipeSlotDrawable;
import com.gtl.enhancedcore.common.machine.WorldFragmentCollectorMachine;
import com.gtl.enhancedcore.common.machine.GTLEnhancedcoreMachines;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Set;
import java.util.Objects;
import java.util.stream.Collectors;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import mezz.jei.api.constants.VanillaTypes;
import mezz.jei.api.recipe.RecipeIngredientRole;
import mezz.jei.common.Internal;
import mezz.jei.gui.recipes.IRecipeLayoutWithButtons;
import mezz.jei.gui.recipes.RecipesGui;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.network.chat.Component;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.material.Fluids;
import net.minecraftforge.registries.ForgeRegistries;
import org.gtlcore.gtlcore.common.data.machines.MultiBlockMachineB;
import net.minecraft.world.Difficulty;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.fml.common.Mod;
import org.gtlcore.gtlcore.common.data.GTLMachines;
import org.gtlcore.gtlcore.common.data.GTLRecipeTypes;
import org.lwjgl.glfw.GLFW;

@Mod("enhancedcore_audit")
public final class WorldFragmentClientChecks {
    private static final int OUTPUT_PAGE_SIZE = 40;
    private Path root;
    private CompletableFuture<WorldFragmentCollectorMachine> machine;
    private int processingTicks;
    private GTRecipe rendered;
    private boolean macro;
    private int frames;
    private int page;
    private final Set<IRecipeSlotDrawable> visited = new java.util.HashSet<>();
    private boolean done;

    public WorldFragmentClientChecks() {
        if (Boolean.getBoolean("gtl.worldFragments.audit")) {
            MinecraftForge.EVENT_BUS.addListener(this::tick);
            MinecraftForge.EVENT_BUS.addListener(this::supplyEnergy);
        }
    }

    private void supplyEnergy(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.START || machine == null || !machine.isDone() || machine.isCompletedExceptionally()) return;
        var energy = machine.join().energyContainer;
        energy.addEnergy(energy.getEnergyCanBeInserted());
    }

    private void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || done) return;
        var mc = Minecraft.getInstance();
        try {
            if (root == null) {
                if (mc.getOverlay() != null) return;
                if (mc.screen instanceof ChangelogScreen) { mc.screen.onClose(); return; }
                if (!(mc.screen instanceof TitleScreen)) return;
                root = mc.gameDirectory.toPath();
                require(Files.isRegularFile(root.resolve("world-fragments.marker")), "Isolated fixture");
                mc.createWorldOpenFlows().createFreshLevel("fragments", new LevelSettings("Fragments", GameType.CREATIVE,
                        false, Difficulty.PEACEFUL, true, new GameRules(), WorldDataConfiguration.DEFAULT),
                        new WorldOptions(42, false, false), registries -> registries.registryOrThrow(Registries.WORLD_PRESET)
                                .getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions());
                return;
            }
            var server = mc.getSingleplayerServer();
            if (mc.player == null || server == null || Internal.getOptionalJeiRuntime().isEmpty()) return;
            var runtime = Internal.getJeiRuntime();
            if (machine == null) {
                machine = server.submit(() -> checkMachine(server));
                return;
            }
            if (!machine.isDone()) return;
            var collector = machine.join();
            if (rendered == null) {
                if (collector.exportItems.isEmpty()) {
                    require(++processingTicks < 240, "Collector did not finish a real recipe without a circuit: "
                            + collector.getRecipeLogic().getStatus());
                    return;
                }
                long occupiedSlots = java.util.stream.IntStream.range(0, collector.exportItems.getSlots())
                        .filter(slot -> !collector.exportItems.storage.getStackInSlot(slot).isEmpty()).count();
                require(occupiedSlots > 12, "Actual recipe produced more than 12 output stacks");
                var type = GTRecipeTypeCategory.TYPES.apply(macro ? macroType() : GTLRecipeTypes.FRAGMENT_WORLD_COLLECTION);
                var wrapper = runtime.getRecipeManager().createRecipeLookup(type).get()
                        .filter(candidate -> !candidate.recipe.getOutputContents(FluidRecipeCapability.CAP).isEmpty())
                        .max(Comparator.comparingInt(candidate -> outputCount(candidate.recipe))).orElseThrow();
                rendered = wrapper.recipe;
                resize(mc);
                runtime.getRecipesGui().showRecipes(runtime.getRecipeManager().getRecipeCategory(type), List.of(wrapper), List.of());
                return;
            }
            if (++frames < 15) return;
            require(mc.screen instanceof RecipesGui, "Native JEI screen");
            var layouts = field(RecipesGui.class, "layouts").get(mc.screen);
            var cards = (List<?>) field(layouts.getClass(), "recipeLayoutsWithButtons").get(layouts);
            var layout = ((IRecipeLayoutWithButtons<?>) cards.getFirst()).getRecipeLayout();
            require(!(layout instanceof RecipeViewport<?>), "Native JEI card without a scrollbar");
            var owner = (com.gtl.enhancedcore.client.gui.GtRecipeUiOwnership.Layout) layout;
            var wrapper = (GTRecipeWrapper) owner.enhancedcore$getDisplayRecipe();
            var grid = ((WidgetGroup) wrapper.getWidget()).widgets.stream().filter(GtRecipeGrid.class::isInstance)
                    .map(GtRecipeGrid.class::cast).findFirst().orElseThrow();
            var area = layout.getRect();
            var transfer = layout.getRecipeTransferButtonArea();
            require(transfer.getX() >= area.getWidth(), "JEI side buttons stay outside the recipe card");
            var border = layout.getRectWithBorder();
            require(border.getY() >= 0 && border.getY() + border.getHeight() + transfer.getHeight() / 2 <= mc.getWindow().getGuiScaledHeight()
                            && area.getX() + transfer.getX() + transfer.getWidth() <= mc.getWindow().getGuiScaledWidth(),
                    "JEI card and side buttons fit the narrow window");
            var viewed = layout.getRecipeSlotsView();
            var outputs = viewed.getSlotViews(RecipeIngredientRole.OUTPUT).stream().map(IRecipeSlotDrawable.class::cast).toList();
            require(outputs.size() == outputCount(rendered), "JEI indexes every output");
            require(viewed.getSlotViews(RecipeIngredientRole.INPUT).stream().flatMap(slot -> slot.getIngredients(VanillaTypes.ITEM_STACK))
                    .noneMatch(stack -> stack.getItem().getDescriptionId().contains("programmed_circuit")), "No circuit shown");
            int count = 0;
            for (var slot : outputs) {
                var rect = slot.getRect();
                if (rect.getX() < 0 || rect.getY() < 0) continue;
                int x = rect.getX() + area.getX() + 8, y = rect.getY() + area.getY() + 8;
                require(layout.getRecipeSlotUnderMouse(x, y).orElseThrow() == slot, "Visible output has correct JEI hover target");
                visited.add(slot);
                count++;
            }
            require(grid.outputPage() == page && count == Math.min(OUTPUT_PAGE_SIZE, outputs.size() - page * OUTPUT_PAGE_SIZE),
                    "Only current output page is interactive");
            int last = (outputs.size() - 1) / OUTPUT_PAGE_SIZE;
            if (!macro) require(outputs.size() == 96, "Overworld outputs show 40/40/16");
            if (page == 0 || page == last) {
                try (var image = Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
                    image.writeToFile(root.resolve("jei-" + (macro ? "macro" : "collector") + (page == 0 ? "-first" : "-last") + ".png"));
                }
            }
            if (page < last) {
                clickPage(mc, grid, area, "next");
                page++;
                frames = 12;
                return;
            }
            require(visited.size() == outputs.size(), "Every item and fluid was visible across pages");
            if (last > 0) {
                clickPage(mc, grid, area, "previous");
                require(grid.outputPage() == last - 1, "Previous output page");
                clickPage(mc, grid, area, "next");
                clickPage(mc, grid, area, "next");
                require(grid.outputPage() == 0, "Page navigation wraps to the first output");
            }
            visited.clear();
            page = 0;
            if (macro) finish(null);
            else { macro = true; rendered = null; frames = 0; }
        } catch (Throwable error) { finish(error); }
    }

    private static void clickPage(Minecraft mc, GtRecipeGrid grid, net.minecraft.client.renderer.Rect2i area, String direction) {
        var button = grid.widgets.stream().filter(w -> (GtRecipeGrid.ID + "." + direction).equals(w.getId())).findFirst().orElseThrow();
        int x = area.getX() + button.getPositionX() + 7, y = area.getY() + button.getPositionY() + 7;
        mc.screen.mouseClicked(x, y, 0);
        mc.screen.mouseReleased(x, y, 0);
    }

    private void resize(Minecraft mc) {
        mc.options.guiScale().set(2);
        GLFW.glfwSetWindowSize(mc.getWindow().getWindow(), 640, 480);
        mc.resizeDisplay();
    }

    private static GTRecipeType macroType() { return GTLAddRecipesTypes.INSTANCE.getSTAR_CORE_STRIPPER(); }

    private static int outputCount(GTRecipe recipe) {
        return recipe.getOutputContents(ItemRecipeCapability.CAP).size() + recipe.getOutputContents(FluidRecipeCapability.CAP).size();
    }

    private static WorldFragmentCollectorMachine checkMachine(MinecraftServer server) {
        var world = server.overworld();
        var pos = world.getSharedSpawnPos().above(5);
        world.setBlockAndUpdate(pos, GTLMachines.FRAGMENT_WORLD_COLLECTION_MACHINE[0].defaultBlockState());
        var collector = (WorldFragmentCollectorMachine) MetaMachine.getMachine(world, pos);
        var type = GTLRecipeTypes.FRAGMENT_WORLD_COLLECTION;
        require(Arrays.stream(GTLMachines.FRAGMENT_WORLD_COLLECTION_MACHINE).filter(Objects::nonNull)
                        .allMatch(def -> Arrays.asList(def.getRecipeTypes()).contains(type))
                && Arrays.asList(MultiBlockMachineB.LARGE_FRAGMENT_WORLD_COLLECTION_MACHINE.getRecipeTypes()).contains(type)
                && Arrays.asList(GTLEnhancedcoreMachines.getStarCoreStripper().getRecipeTypes()).contains(type), "Shared machine recipe type");
        var macro = MultiBlockMachine.INSTANCE.getMACRO_ATOMIC_RESONANT_FRAGMENT_STRIPPER();
        require(Arrays.asList(macro.getRecipeTypes()).containsAll(List.of(macroType(), GTLRecipeTypes.ELEMENT_COPYING_RECIPES)),
                "Macro keeps both native recipe modes");
        for (var def : List.of(GTLMachines.FRAGMENT_WORLD_COLLECTION_MACHINE[0],
                MultiBlockMachineB.LARGE_FRAGMENT_WORLD_COLLECTION_MACHINE, GTLEnhancedcoreMachines.getStarCoreStripper(), macro)) {
            var lines = new ArrayList<Component>();
            var stack = new ItemStack(def.getItem());
            def.getTooltipBuilder().accept(stack, lines);
            require(lines.stream().anyMatch(line -> com.gtl.enhancedcore.common.util.MachineTooltips.containsKey(line,
                    "tooltip.gtl_enhancedcore.world_fragment_collection.merge")), "Merged recipe tooltip on " + def.getId());
        }
        var recipes = server.getRecipeManager().getAllRecipesFor(type);
        var macroRecipes = server.getRecipeManager().getAllRecipesFor(macroType());
        require(java.util.stream.Stream.concat(recipes.stream(), macroRecipes.stream())
                .flatMap(candidate -> candidate.getInputContents(ItemRecipeCapability.CAP).stream())
                .flatMap(content -> Arrays.stream(ItemRecipeCapability.CAP.of(content.content).getItems()))
                .noneMatch(stack -> stack.getItem().getDescriptionId().contains("programmed_circuit")), "No circuit required");
        var overworld = recipes.stream().filter(candidate -> candidate.getId().getPath().endsWith("/sky_block_digging_1_1"))
                .findFirst().orElseThrow();
        require(overworld.getOutputContents(ItemRecipeCapability.CAP).stream().anyMatch(content -> content.chance == 5
                && content.maxChance == 10000 && content.tierChanceBoost == 5), "Original 0.05% item drop and tier boost");
        require(overworld.getOutputContents(FluidRecipeCapability.CAP).stream().anyMatch(content -> content.chance == 500
                && content.maxChance == 10000), "Original 5% fluid drop");
        var planets = Set.of("gtlcore:world_fragments_pluto", "gtlcore:world_fragments_enceladus", "gtlcore:world_fragments_titan");
        require(recipes.stream().anyMatch(candidate -> candidate.getOutputContents(ItemRecipeCapability.CAP).stream()
                .map(content -> ForgeRegistries.ITEMS.getKey(ItemRecipeCapability.CAP.of(content.content).getItems()[0].getItem()).toString())
                .collect(Collectors.toSet()).containsAll(planets)), "Three scripted circuit routes merged");
        var fragment = ForgeRegistries.ITEMS.getValue(new net.minecraft.resources.ResourceLocation("gtlcore", "world_fragments_overworld"));
        collector.importItems.storage.insertItem(0, new ItemStack(fragment), false);
        var stargate = macroRecipes.stream().filter(candidate -> candidate.getId().getPath().endsWith("/for_stargate"))
                .findFirst().orElseThrow();
        require(stargate.getOutputContents(ItemRecipeCapability.CAP).stream().anyMatch(content -> content.chance == 500
                && content.maxChance == 10000), "Macro retains its original 5% crystal drop");
        var macroLookup = macroType().getLookup().getRecipeIterator(collector, candidate -> true);
        require(macroLookup.hasNext() && macroLookup.next() == stargate, "Macro finds its own no-circuit route through parallel lookup");
        collector.energyContainer.addEnergy(collector.energyContainer.getEnergyCapacity());
        var recipeId = new net.minecraft.resources.ResourceLocation("gtceu", "fragment_world_collection/sky_block_digging_1_1");
        var lookup = type.getLookup().getRecipeIterator(collector, candidate -> true);
        require(lookup.hasNext() && lookup.next().getId().equals(recipeId) && !lookup.hasNext(), "Plain overworld fragment lookup");
        require(type.getLookup().find(collector, candidate -> true).getId().equals(recipeId), "Direct fragment lookup");
        return collector;
    }

    private static java.lang.reflect.Field field(Class<?> owner, String name) throws ReflectiveOperationException {
        var field = owner.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    private void finish(Throwable error) {
        done = true;
        if (error != null) error.printStackTrace();
        try { Files.writeString(root.resolve("world-fragments.json"), error == null ? "{\"status\":\"PASS\"}" : "{\"status\":\"FAIL\"}"); }
        catch (Exception problem) { problem.printStackTrace(); }
        Minecraft.getInstance().stop();
    }
}
