package com.gtl.enhancedcore.audit;

import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.block.MetaMachineBlock;
import com.gregtechceu.gtceu.api.capability.recipe.IO;
import com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.registry.GTRegistries;
import com.gregtechceu.gtceu.common.data.GTMachines;
import com.gregtechceu.gtceu.common.machine.multiblock.part.ItemBusPartMachine;
import com.gtl.enhancedcore.common.machine.GTLEnhancedcoreMachines;
import com.gtl.enhancedcore.common.machine.IntegratedUniversalFactoryMachine;
import com.gtl.enhancedcore.common.recipe.iv.IvNativeAccess;
import com.gtladd.gtladditions.common.machine.multiblock.controller.HeartOfTheCosmos;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.registries.ForgeRegistries;
import org.gtlcore.gtlcore.api.machine.ISuspendableMachine;
import org.gtlcore.gtlcore.api.machine.trait.IRecipeCapabilityMachine;
import org.gtlcore.gtlcore.api.machine.trait.RecipeHandlePart;
import org.gtlcore.gtlcore.api.recipe.RecipeRunner;
import org.gtlcore.gtlcore.api.recipe.RecipeRunnerHelper;

/** Runs on the isolated integrated server. Use the registered factory, blueprint, IO and pack recipes. */
final class FactoryRecipeProbe {
    static List<String> run(ServerLevel world) {
        if (!world.getServer().isSameThread() || !Boolean.getBoolean("gtl.enhancedcore.recipeLookupAudit"))
            throw new IllegalStateException("Server thread of recipe audit required");
        RecipeRunner.class.getDeclaredMethods(); // force both ADD overwrites and the Core accessors to link
        var checks = new ArrayList<String>();
        var definition = GTLEnhancedcoreMachines.getIntegratedUniversalFactory();
        var shape = definition.getMatchingShapes().getFirst().getBlocks();
        var casing = ForgeRegistries.BLOCKS.getValue(new ResourceLocation("gtlcore:multi_functional_casing"));
        BlockPos core = null;
        for (int x = 0; x < shape.length; x++) for (int z = 0; z < shape[x][0].length; z++) {
            if ((x & 15) == 0 && (z & 15) == 0) world.setChunkForced(x >> 4, z >> 4, true);
            for (int y = 0; y < shape[x].length; y++) {
                var info = shape[x][y][z];
                if (info == null || info.getBlockState().isAir()) continue;
                var pos = new BlockPos(x, 85 + y, z);
                var state = info.getBlockState();
                if (state.is(definition.getBlock())) { core = pos; continue; }
                if (state.getBlock() instanceof MetaMachineBlock) state = casing.defaultBlockState();
                world.setBlock(pos, state, 2 | 16);
            }
        }
        if (core == null) throw new AssertionError("Factory controller missing");
        world.setBlock(core.west(), GTMachines.ITEM_IMPORT_BUS[GTValues.IV].defaultBlockState(), 2 | 16);
        world.setBlock(core.east(), GTMachines.ITEM_EXPORT_BUS[GTValues.IV].defaultBlockState(), 2 | 16);
        world.setBlock(core.above(), GTMachines.ENERGY_INPUT_HATCH[GTValues.IV].defaultBlockState(), 2 | 16);
        world.setBlock(core, definition.defaultBlockState(), 3);
        var factory = (IntegratedUniversalFactoryMachine) MetaMachine.getMachine(world, core);
        var input = ((ItemBusPartMachine) MetaMachine.getMachine(world, core.west())).getInventory();
        var output = ((ItemBusPartMachine) MetaMachine.getMachine(world, core.east())).getInventory();
        var lock = factory.getPatternLock();
        lock.lock();
        try {
            if (!factory.checkPattern()) throw new AssertionError("Factory failed to form: " + factory.getMultiblockState().error);
            factory.onStructureFormed();
        } finally { lock.unlock(); }
        checks.add("formed " + definition.getId() + " " + shape.length + "x" + shape[0].length + "x" + shape[0][0].length);
        var caps = (IRecipeCapabilityMachine) (Object) factory;
        factory.setActiveRecipeType(1);
        factory.setWorkingEnabled(true);
        var logic = factory.getRecipeLogic();
        var raw = (GTRecipe) world.getRecipeManager().byKey(new ResourceLocation("gtceu:compressor/compress_coal_gem_to_block")).orElseThrow();
        for (boolean distinct : List.of(false, true)) {
            caps.setDistinct(distinct);
            if (caps.isDistinct() != distinct) throw new AssertionError("Input mode did not change");
            factory.getEnergyContainer().addEnergy(factory.getEnergyContainer().getEnergyCapacity());
            input.setStackInSlot(0, new ItemStack(Items.COAL, 9));
            caps.upDate();
            logic.findAndHandleRecipe();
            int ticks = 0;
            while (ticks < 256 && output.getStackInSlot(0).isEmpty()) {
                logic.serverTick();
                ticks++;
            }
            var product = output.getStackInSlot(0);
            if (!input.getStackInSlot(0).isEmpty() || !product.is(Items.COAL_BLOCK) || product.getCount() != 1)
                throw new AssertionError("Factory cycle distinct=" + distinct + " input=" + input.getStackInSlot(0) + " output="
                        + product + " status=" + logic.getStatus() + " mode=" + factory.getRecipeType().registryName
                        + " voltage=" + factory.getOverclockVoltage() + " EU=" + factory.getEnergyContainer().getEnergyStored());
            checks.add("distinct=" + distinct + ": 9 coal -> 1 coal block in " + ticks + " ticks");
            logic.resetRecipeLogic();
            output.setStackInSlot(0, ItemStack.EMPTY);
            input.setStackInSlot(0, new ItemStack(Items.COAL, 8));
            caps.upDate();
            if (RecipeRunnerHelper.prepareRecipeInput(factory, raw) != null || input.getStackInSlot(0).getCount() != 8)
                throw new AssertionError("Short input was accepted or consumed");
            input.setStackInSlot(0, new ItemStack(Items.COAL, 18));
            caps.upDate();
            var payment = RecipeRunnerHelper.prepareRecipeInput(factory, raw);
            if (payment == null || input.getStackInSlot(0).getCount() != 18 || !payment.consume(raw) || payment.consume(raw)
                    || input.getStackInSlot(0).getCount() != 9) throw new AssertionError("InputMatch not single-use");
            input.setStackInSlot(0, ItemStack.EMPTY);
            checks.add("distinct=" + distinct + ": short input rejected, prepared payment consumed once");
        }
        factory.setWorkingEnabled(false);
        // Exercise the reported finish callback independently of the generator's structure and wireless grid.
        var bus = (ItemBusPartMachine) MetaMachine.getMachine(world, core.east());
        try {
            checks.add(heartOutput(world, caps.getNormalRecipeHandlePart(IO.OUT), bus));
        } catch (ReflectiveOperationException e) {
            throw new AssertionError("Cannot bind heart output fixture", e);
        }
        return checks;
    }

    @SuppressWarnings("unchecked")
    private static String heartOutput(ServerLevel world, List<RecipeHandlePart> handlers, ItemBusPartMachine bus)
            throws ReflectiveOperationException {
        var pos = new BlockPos(8, 150, 8);
        var definition = GTRegistries.MACHINES.get(new ResourceLocation("gtladditions:heart_of_the_cosmos"));
        world.setBlock(pos, definition.defaultBlockState(), 3);
        var heart = (HeartOfTheCosmos) MetaMachine.getMachine(world, pos);
        var logic = heart.getRecipeLogic();
        var registered = (GTRecipe) world.getRecipeManager().byKey(new ResourceLocation(
                "gtladditions:genesis_engine/eternity_dark_matter")).orElseThrow();
        // Deterministic output on a private recipe copy only. Do not change the registry or reroll until success.
        var recipe = registered.copy();
        var product = recipe.getOutputContents(ItemRecipeCapability.CAP).getFirst();
        if (product == registered.getOutputContents(ItemRecipeCapability.CAP).getFirst())
            throw new AssertionError("Shared output content");
        product.chance = product.maxChance;
        var expected = ItemRecipeCapability.CAP.of(product.content).getItems()[0];
        var inventory = bus.getInventory();
        if (handlers.isEmpty() || !inventory.getStackInSlot(0).isEmpty()) throw new AssertionError("Expected empty output bus");
        // Lend the formed factory's real output bus for this synchronous callback, not a fake recipe runner.
        var field = WorkableMultiblockMachine.class.getDeclaredField("normalCapabilities");
        field.setAccessible(true);
        var parts = (Map<IO, List<RecipeHandlePart>>) field.get(heart);
        if (parts.putIfAbsent(IO.OUT, handlers) != null) throw new AssertionError("Unexpected heart output handlers");
        try (var ignored = ((IvNativeAccess) (Object) logic).iv$recipeContext(recipe, registered, recipe.duration, recipe.duration)) {
            ((ISuspendableMachine) (Object) heart).gtlcore$setSuspendAfterFinish(true);
            logic.onRecipeFinish();
            var stack = inventory.getStackInSlot(0);
            if (!ItemStack.isSameItemSameTags(stack, expected) || stack.getCount() != 1)
                throw new AssertionError("Heart output: " + stack);
            return definition.getId() + " onRecipeFinish: " + stack.getCount() + " " + ForgeRegistries.ITEMS.getKey(stack.getItem())
                    + " (controller + borrowed bus, deterministic recipe copy)";
        } finally {
            parts.remove(IO.OUT, handlers);
        }
    }
}
