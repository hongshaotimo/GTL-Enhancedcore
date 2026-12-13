package com.gtl.enhancedcore.common.recipe.iv;

import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.gui.fancy.FancyMachineUIWidget;
import com.gregtechceu.gtceu.api.gui.fancy.IFancyUIProvider;
import com.gregtechceu.gtceu.api.gui.fancy.TabsWidget;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IMultiPart;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.recipe.GTRecipeType;
import com.gregtechceu.gtceu.api.recipe.content.ContentModifier;
import com.gtladd.gtladditions.api.machine.logic.chemical.ExoticChemicalRecipeLogic;
import com.gtladd.gtladditions.api.machine.logic.chemical.ExoticChemicalUnitLogic;
import com.gtladd.gtladditions.common.machine.multiblock.controller.ExoticChemicalComplex;
import com.gtladd.gtladditions.utils.recipe.RecipeCalculationHelper;
import com.lowdragmc.lowdraglib.gui.texture.IGuiTexture;
import com.lowdragmc.lowdraglib.gui.texture.ItemStackTexture;
import com.lowdragmc.lowdraglib.gui.widget.Widget;
import java.math.BigInteger;
import java.util.List;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Items;
import org.gtlcore.gtlcore.api.recipe.IGTRecipe;
import org.gtlcore.gtlcore.common.data.GTLRecipeTypes;
import org.gtlcore.gtlcore.common.machine.multiblock.part.ae.MEPatternBufferPartMachine;
import org.gtlcore.gtlcore.utils.datastructure.Int128;

/** ADD's coordinator owns the complex, but each chemical unit owns its ports, recipe map and limits. */
public final class IvExoticChemical {
    public static final ResourceLocation ID = new ResourceLocation("gtladditions", "exotic_chemical_complex");
    public static final int BASE_THREADS = 256;

    private IvExoticChemical() {}

    static List<IMultiPart> parts(ExoticChemicalUnitLogic unit) {
        var parts = unit.getCoordinator().partsOf$gtladditions(unit.getId());
        return parts == null ? List.of() : parts;
    }

    static List<MEPatternBufferPartMachine> buffers(ExoticChemicalUnitLogic unit) {
        return parts(unit).stream().filter(IvBuffers::compatible).map(MEPatternBufferPartMachine.class::cast).toList();
    }

    public static boolean enabled(ExoticChemicalUnitLogic unit) {
        var host = unit.getCoordinator().getHost$gtladditions();
        return !host.isRemote() && IvMachineScope.nativeTarget(host)
                && parts(unit).stream().anyMatch(IvBuffers::compatible);
    }

    static GTRecipeType[] recipeTypes(WorkableMultiblockMachine machine, MEPatternBufferPartMachine buffer) {
        if (!(machine instanceof ExoticChemicalComplex chemical)) return machine.getDefinition().getRecipeTypes();
        var type = chemical.getUnitRecipeType(buffer);
        return type == null ? new GTRecipeType[0] : new GTRecipeType[]{type};
    }

    static boolean unmetered(ExoticChemicalUnitLogic unit, GTRecipe recipe) {
        int tier = unit.getCoordinator().getHost$gtladditions().getStructureTier();
        if (unit.getId() != 0 && unit.getLimitAll()) return false;
        return tier >= 3 || tier == 2 && IGTRecipe.of(recipe).getEuTier() < GTValues.UV;
    }

    static Component rejection(ExoticChemicalUnitLogic unit, IvJob job) {
        if (job.active()) return null; // ADD also lets a batch finish after a mode or tier change.
        if (!unit.getCoordinator().isUnitUnlocked$gtladditions(unit.getId()) || unit.getRecipeType() != job.recipe.recipeType)
            return Component.translatable("gtl_enhancedcore.diagnostic.iv_exotic_unit", job.recipe.recipeType.registryName.toString());
        long available = unit.getCoordinator().getHost$gtladditions().getCoilType().getCoilTemperature();
        int required = job.recipe.data.getInt("ebf_temp");
        return required > available ? Component.translatable("gtl_enhancedcore.diagnostic.iv_native_temperature", required, available) : null;
    }

    static void boost(ExoticChemicalUnitLogic unit, GTRecipe outputs, long parallel) {
        if (outputs.recipeType != GTLRecipeTypes.DISTORT_RECIPES) return;
        var distorter = unit.getCoordinator().getHost$gtladditions().resolveTSD();
        if (distorter == null) return;
        double factor = distorter.tryConsumeAndGetOutputMultiplier(new Int128(parallel), ExoticChemicalComplex.TSD_COST_COEFFICIENT, false);
        if (factor > 1.0) {
            var modifier = ContentModifier.multiplier(factor);
            outputs.outputs.replaceAll((cap, contents) -> contents.stream()
                    .map(content -> RecipeCalculationHelper.INSTANCE.copyFixBoost(content, cap, modifier)).toList());
        }
    }

    public static void attachOrdersTab(ExoticChemicalComplex host, TabsWidget tabs) {
        if (IvMachineScope.crossRecipeEnabled(host)) tabs.attachSubTab(new OrdersTab(host));
    }

    private record OrdersTab(ExoticChemicalComplex host) implements IFancyUIProvider {
        @Override public Widget createMainPage(FancyMachineUIWidget widget) { return host.createUIWidget(); }
        @Override public boolean hasPlayerInventory() { return host.hasPlayerInventory(); }
        @Override public IGuiTexture getTabIcon() { return new ItemStackTexture(Items.WRITABLE_BOOK.getDefaultInstance()); }
        @Override public Component getTitle() { return Component.translatable("gtl_enhancedcore.gui.iv_exotic_tab"); }
    }

    /** Only the units' server-published order summaries are combined; the coordinator runs no batches. */
    public static CompoundTag summary(ExoticChemicalRecipeLogic coordinator) {
        var result = new CompoundTag();
        var orders = new ListTag();
        var reasons = new ListTag();
        BigInteger remaining = BigInteger.ZERO, running = BigInteger.ZERO;
        int count = 0, active = 0, waiting = 0;
        for (var unit : coordinator.getUnits$gtladditions()) {
            if (!enabled(unit)) continue;
            var state = ((IvNativeAccess)(Object)unit).iv$summary();
            count += state.getInt("count");
            active += state.getInt("active");
            waiting += state.getInt("outputWaiting");
            if (state.contains("remaining")) remaining = remaining.add(new BigInteger(state.getString("remaining")));
            if (state.contains("running")) running = running.add(new BigInteger(state.getString("running")));
            for (var reason : state.getList("reasons", Tag.TAG_STRING)) {
                if (reasons.size() < 8 && !reasons.contains(reason)) reasons.add(reason);
            }
            for (var order : state.getList("orders", Tag.TAG_COMPOUND)) {
                if (orders.size() >= 6) break;
                var row = (CompoundTag)order;
                row.putInt("unit", unit.getId());
                orders.add(row);
            }
        }
        result.putInt("count", count);
        result.putInt("active", active);
        result.putInt("outputWaiting", waiting);
        result.putString("remaining", remaining.toString());
        result.putString("running", running.toString());
        result.put("orders", orders);
        result.put("reasons", reasons);
        return result;
    }
}
