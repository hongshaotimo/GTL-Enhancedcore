package com.gtl.enhancedcore.audit;

import com.gregtechceu.gtceu.common.data.GTRecipeTypes;
import com.gregtechceu.gtceu.integration.jei.recipe.GTRecipeTypeCategory;
import com.gregtechceu.gtceu.integration.jei.recipe.GTRecipeWrapper;
import com.gtl.enhancedcore.client.gui.GtRecipeGrid;
import com.gtl.enhancedcore.client.gui.RecipeViewport;
import com.lowdragmc.lowdraglib.gui.widget.WidgetGroup;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import mezz.jei.api.gui.IRecipeLayoutDrawable;
import mezz.jei.api.gui.ingredient.IRecipeSlotDrawable;
import mezz.jei.api.recipe.RecipeIngredientRole;
import mezz.jei.common.Internal;
import mezz.jei.gui.bookmarks.RecipeBookmark;
import mezz.jei.gui.recipes.IRecipeLayoutWithButtons;
import mezz.jei.gui.recipes.RecipesGui;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import org.gtlcore.gtlcore.common.data.GTLRecipeTypes;
import org.lwjgl.glfw.GLFW;

/** Exercises registered GT recipes after the measured flight, in the marked copy only. */
final class FlightJeiOwnershipProbe {
    private GTRecipeWrapper expected;
    private int step, frames, outputCount;
    private boolean deeperPage;

    boolean tick(Minecraft mc, Path dir) throws Exception {
        if (!Files.isRegularFile(dir.resolve("JEI_AUDIT_START.marker"))) return false;
        var runtime = Internal.getJeiRuntime();
        var manager = runtime.getRecipeManager();
        if (expected == null) {
            var type = GTRecipeTypeCategory.TYPES.apply(switch (step) {
                case 0 -> GTRecipeTypes.CUTTER_RECIPES;
                case 1 -> GTLRecipeTypes.COSMOS_SIMULATION_RECIPES;
                default -> GTLRecipeTypes.FRAGMENT_WORLD_COLLECTION;
            });
            var category = manager.getRecipeCategory(type);
            var focus = runtime.getJeiHelpers().getFocusFactory();
            List<GTRecipeWrapper> recipes = manager.createRecipeLookup(type).get().toList();
            expected = step == 0 ? recipes.getFirst() : recipes.stream().max(Comparator.comparingInt(w ->
                    w.recipe.outputs.values().stream().mapToInt(List::size).sum())).orElseThrow();
            var layout = manager.createRecipeLayoutDrawable(category, expected, focus.getEmptyFocusGroup()).orElseThrow();
            check(layout.getRecipe() == expected, "layout and registered recipe identity match");
            var bookmark = RecipeBookmark.create(layout, runtime.getIngredientManager());
            check(bookmark != null && bookmark.getRecipe() == expected && bookmark.isRecipe(type, expected), "bookmark matches index");
            var outputs = layout.getRecipeSlotsView().getSlotViews(RecipeIngredientRole.OUTPUT);
            outputCount = outputs.size();
            var ingredient = outputs.stream().flatMap(mezz.jei.api.gui.ingredient.IRecipeSlotView::getAllIngredients).findFirst().orElseThrow();
            check(manager.createRecipeLookup(type).limitFocus(List.of(focus.createFocus(RecipeIngredientRole.OUTPUT, ingredient)))
                    .get().anyMatch(w -> w == expected), "indexed output opens the same recipe");
            if (step == 0) {
                long registered = manager.createRecipeCategoryLookup().get().filter(c -> c instanceof GTRecipeTypeCategory)
                        .mapToLong(c -> manager.createRecipeLookup(c.getRecipeType()).get().count()).sum();
                Files.writeString(dir.resolve("jei-registered.txt"), Long.toString(registered));
            }
            int[][] windows = {{960, 600, 2}, {1280, 720, 3}, {640, 480, 2}};
            int[] viewport = windows[step];
            mc.options.guiScale().set(viewport[2]);
            GLFW.glfwSetWindowSize(mc.getWindow().getWindow(), viewport[0], viewport[1]);
            mc.resizeDisplay();
            runtime.getRecipesGui().showRecipes(category, List.of(expected), List.of());
            frames = 0;
            return false;
        }
        if (++frames < 15) return false;
        check(mc.screen instanceof RecipesGui, "native JEI screen open");
        var layouts = field(RecipesGui.class, "layouts").get(mc.screen);
        var cards = (List<?>) field(layouts.getClass(), "recipeLayoutsWithButtons").get(layouts);
        IRecipeLayoutDrawable<?> layout = ((IRecipeLayoutWithButtons<?>) cards.getFirst()).getRecipeLayout();
        check(layout.getRecipe() == expected, "native screen preserves recipe identity");
        check(layout.getRecipeSlotsView().getSlotViews(RecipeIngredientRole.OUTPUT).size() == outputCount, "native output slots preserved");
        String name = switch (step) {
            case 0 -> "ordinary";
            case 1 -> "cosmos";
            default -> "fragment";
        };
        if (step == 1) {
            check(layout instanceof RecipeViewport<?> viewport && viewport.maxScrollY() > 0, "Cosmos viewport can scroll");
        } else if (step == 2) {
            var wrapper = (GTRecipeWrapper) field(layout.getClass(), "recipe").get(layout);
            var grid = ((WidgetGroup) wrapper.getWidget()).widgets.stream().filter(GtRecipeGrid.class::isInstance)
                    .map(GtRecipeGrid.class::cast).findFirst().orElseThrow();
            long visible = layout.getRecipeSlotsView().getSlotViews(RecipeIngredientRole.OUTPUT).stream()
                    .map(IRecipeSlotDrawable.class::cast).filter(slot -> slot.getRect().getX() >= 0 && slot.getRect().getY() >= 0).count();
            check(outputCount > 40 && visible == 40 && grid.outputPage() == (deeperPage ? 1 : 0), "fragment native page and indexed slots agree");
            name += deeperPage ? "-next" : "-first";
            if (!deeperPage) {
                capture(mc, dir, name);
                var button = grid.widgets.stream().filter(w -> (GtRecipeGrid.ID + ".next").equals(w.getId())).findFirst().orElseThrow();
                var area = layout.getRect();
                int x = area.getX() + button.getPositionX() + 7, y = area.getY() + button.getPositionY() + 7;
                mc.screen.mouseClicked(x, y, 0);
                mc.screen.mouseReleased(x, y, 0);
                deeperPage = true;
                frames = 0;
                return false;
            }
        }
        capture(mc, dir, name);
        mc.setScreen(null);
        expected = null;
        if (++step < 3) return false;
        Files.writeString(dir.resolve("JEI_COMPLETE.marker"), "OK\n");
        return true;
    }

    private static java.lang.reflect.Field field(Class<?> type, String name) throws Exception {
        var field = type.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    private static void capture(Minecraft mc, Path dir, String name) throws Exception {
        try (var image = Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
            image.writeToFile(dir.resolve("jei-" + name + ".png"));
        }
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new IllegalStateException(message);
    }
}
