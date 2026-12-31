package com.gtl.enhancedcore.common.structure;

import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.PartAbility;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine;
import com.gregtechceu.gtceu.api.pattern.BlockPattern;
import com.gregtechceu.gtceu.api.pattern.Predicates;
import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.common.config.MachineOverrideConfig;
import com.gtladd.gtladditions.api.machine.GTLAddPartAbility;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.data.recipes.FinishedRecipe;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.CommandBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.gtlcore.gtlcore.common.data.GTLRecipeTypes;

import java.util.function.Consumer;

import static com.gtl.enhancedcore.common.registration.MachineRegistrationSupport.requiredBlock;
import static com.gtl.enhancedcore.common.registration.MachineRegistrationSupport.requiredBlockBlock;

/** The controller has no front property. The matched pattern selects a horizontal orientation. */
public final class CreateAggregation {
    public static final ResourceLocation ID = new ResourceLocation("gtceu", "create_aggregation");
    private static final ResourceLocation CREATE = new ResourceLocation("kubejs", "create");
    private static final String CORE = "kubejs:create_aggregatione_core";
    private static final String OWNER = "gtl_enhancedcore:aggregation_controller";
    private static final int DROP = 54, DEPTH = 32;

    public static final String PREVIEW = "gtl_enhancedcore_aggregation_preview";

    private CreateAggregation() {}

    public static void registerPreview(Consumer<FinishedRecipe> provider) {
        if (enabled()) GTLRecipeTypes.CREATE_AGGREGATION_RECIPES.recipeBuilder(GTLEnhancedcore.id("dirt_preview"))
                .notConsumable(Items.DIRT).addData(PREVIEW, 1).duration(20).save(provider);
    }

    public static boolean enabled() { return MachineOverrideConfig.current().replaceOriginalStructures(); }
    /** North-authored preview. World consumers must use the formed controller. */
    public static BlockPos center(BlockPos controller) { return controller.below(DROP).south(DEPTH); }
    public static BlockPos workCell(WorkableMultiblockMachine machine) {
        return machine.getPos().below(DROP).relative(FormedFacing.of(machine), -DEPTH);
    }

    static DraconicModel.Placement placement(WorkableMultiblockMachine machine, Direction front) {
        return DraconicModel.Placement.at(machine, front, machine.getUpwardsFacing(), machine.isFlipped(), -DROP, -DEPTH);
    }
    public static boolean canWork(Level level) {
        return level instanceof ServerLevel && CREATE.equals(level.dimension().location());
    }

    public static BlockPattern pattern() {
        return StructurePatterns.start("/data/gtl_enhancedcore/structures/create_aggregation.pattern.gz")
                .where('@', Predicates.controller(requiredBlock(ID.toString())))
                .where('I', Predicates.abilities(PartAbility.IMPORT_ITEMS).setExactLimit(1))
                .where('E', Predicates.abilities(PartAbility.INPUT_ENERGY).setExactLimit(1))
                .where('R', Predicates.abilities(PartAbility.COMPUTATION_DATA_RECEPTION).setExactLimit(1))
                .where('H', requiredBlock("gtlcore:dimension_connection_casing").or(Predicates.abilities(
                        GTLAddPartAbility.INSTANCE.getTHREAD_MODIFIER()).setMaxGlobalLimited(1).setPreviewCount(1)))
                .where('D', requiredBlock("gtlcore:dimension_connection_casing"))
                .where('C', requiredBlock("gtlcore:create_casing"))
                .where('F', requiredBlock(CORE))
                .where('K', requiredBlock("kubejs:spacetime_compression_field_generator"))
                .where('T', requiredBlock("kubejs:dimensional_bridge_casing"))
                .where('O', requiredBlock("gtlcore:enhance_hyper_mechanical_casing"))
                .where('V', requiredBlock("gtlcore:lafium_mechanical_casing"))
                .where('A', requiredBlock("gtlcore:degenerate_rhenium_constrained_casing"))
                .where('L', requiredBlock("kubejs:glowing_iron_pillar"))
                .where('Q', requiredBlock("gtlcore:iridium_casing"))
                .where('G', requiredBlock("gtlcore:graviton_field_constraint_casing"))
                .where('P', requiredBlock("gtlcore:dimension_injection_casing"))
                .where('B', requiredBlock("gtlcore:hyper_mechanical_casing"))
                .build();
    }

    public static boolean place(Level level, BlockPos pos, BlockState state, BlockPos owner) {
        if (!level.setBlockAndUpdate(pos, state)) return false;
        if (enabled() && level.getBlockEntity(pos) instanceof CommandBlockEntity command) {
            command.getPersistentData().putLong(OWNER, owner.asLong());
            command.setChanged();
        }
        return true;
    }

    /** KubeJS bridge: either stabilizer targets the same formed machine, never its neighbour. */
    private static WorkableMultiblockMachine ownerOfCore(Level level, BlockPos core) {
        if (!canWork(level) || !level.getBlockState(core).is(requiredBlockBlock(CORE))) return null;
        for (int dy : new int[]{-29, 26}) {
            var pos = core.above(dy);
            for (Direction front : Direction.Plane.HORIZONTAL) {
                var controller = pos.above(DROP).relative(front, DEPTH);
                if (level.isLoaded(controller) && MetaMachine.getMachine(level, controller) instanceof WorkableMultiblockMachine machine
                        && ID.equals(machine.getDefinition().getId()) && machine.isFormed()
                        && FormedFacing.of(machine) == front) return machine;
            }
        }
        return null;
    }

    public static BlockPos fromCore(Level level, BlockPos core) {
        var owner = ownerOfCore(level, core);
        return owner == null ? null : workCell(owner);
    }

    public static void useWand(ServerLevel level, BlockPos core, ItemStack stack, boolean recover) {
        var owner = ownerOfCore(level, core);
        if (owner == null) return;
        var pos = workCell(owner);
        if (recover) {
            recoverOwned(level, pos, owner.getPos());
        } else if (!stack.isEmpty() && level.isEmptyBlock(pos)) {
            var block = Block.byItem(stack.getItem());
            if ((block == Blocks.COMMAND_BLOCK || block == Blocks.CHAIN_COMMAND_BLOCK || block == Blocks.REPEATING_COMMAND_BLOCK)
                    && place(level, pos, block.defaultBlockState(), owner.getPos())) stack.shrink(1);
        }
    }

    // Defer until the next tick: a cancelled break, replaced output or AE pickup must not duplicate items.
    public static void afterBreak(ServerLevel level, BlockPos core, BlockPos pos) {
        if (!level.isLoaded(core) || level.getBlockState(core).is(requiredBlockBlock(CORE))) return;
        if (!(level.getBlockEntity(pos) instanceof CommandBlockEntity command)) return;
        var owner = BlockPos.of(command.getPersistentData().getLong(OWNER));
        // The core may already be gone, but the controller retains its last committed orientation.
        if (level.isLoaded(owner) && MetaMachine.getMachine(level, owner) instanceof WorkableMultiblockMachine machine
                && ID.equals(machine.getDefinition().getId()) && workCell(machine).equals(pos)) {
            recoverOwned(level, pos, owner);
        }
    }

    private static void recoverOwned(ServerLevel level, BlockPos pos, BlockPos owner) {
        if (!(level.getBlockEntity(pos) instanceof CommandBlockEntity command)) return;
        var data = command.getPersistentData();
        if (!data.contains(OWNER) || data.getLong(OWNER) != owner.asLong()) return;
        var item = new ItemStack(command.getBlockState().getBlock());
        if (level.removeBlock(pos, false)) Block.popResource(level, pos, item);
    }
}
