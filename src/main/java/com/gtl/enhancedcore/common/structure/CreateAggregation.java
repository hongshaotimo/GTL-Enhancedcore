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

/** GTLCore fixes north, disables extended facing and forbids mirroring. */
public final class CreateAggregation {
    public static final ResourceLocation ID = new ResourceLocation("gtceu", "create_aggregation");
    private static final ResourceLocation CREATE = new ResourceLocation("kubejs", "create");
    private static final String CORE = "kubejs:create_aggregatione_core";
    private static final String OWNER = "gtl_enhancedcore:aggregation_controller";
    private static final BlockPos OFFSET = new BlockPos(0, -54, 32);

    public static final String PREVIEW = "gtl_enhancedcore_aggregation_preview";

    private CreateAggregation() {}

    public static void registerPreview(Consumer<FinishedRecipe> provider) {
        if (enabled()) GTLRecipeTypes.CREATE_AGGREGATION_RECIPES.recipeBuilder(GTLEnhancedcore.id("dirt_preview"))
                .notConsumable(Items.DIRT).addData(PREVIEW, 1).duration(20).save(provider);
    }

    public static boolean enabled() { return MachineOverrideConfig.current().replaceOriginalStructures(); }
    public static BlockPos center(BlockPos controller) { return controller.offset(OFFSET); }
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

    public static boolean place(Level level, BlockPos pos, BlockState state) {
        if (!level.setBlockAndUpdate(pos, state)) return false;
        if (enabled() && level.getBlockEntity(pos) instanceof CommandBlockEntity command) {
            command.getPersistentData().putLong(OWNER, pos.subtract(OFFSET).asLong());
            command.setChanged();
        }
        return true;
    }

    /** KubeJS bridge: either stabilizer targets the same formed machine, never its neighbour. */
    public static BlockPos fromCore(Level level, BlockPos core) {
        if (!canWork(level) || !level.getBlockState(core).is(requiredBlockBlock(CORE))) return null;
        for (int dy : new int[]{-29, 26}) {
            var pos = core.above(dy);
            var controller = pos.subtract(OFFSET);
            if (level.isLoaded(controller) && MetaMachine.getMachine(level, controller) instanceof WorkableMultiblockMachine machine
                    && ID.equals(machine.getDefinition().getId()) && machine.isFormed()) return pos;
        }
        return null;
    }

    public static void useWand(ServerLevel level, BlockPos core, ItemStack stack, boolean recover) {
        var pos = fromCore(level, core);
        if (pos == null) return;
        if (recover) {
            recoverOwned(level, pos);
        } else if (!stack.isEmpty() && level.isEmptyBlock(pos)) {
            var block = Block.byItem(stack.getItem());
            if ((block == Blocks.COMMAND_BLOCK || block == Blocks.CHAIN_COMMAND_BLOCK || block == Blocks.REPEATING_COMMAND_BLOCK)
                    && place(level, pos, block.defaultBlockState())) stack.shrink(1);
        }
    }

    // Defer until the next tick: a cancelled break, replaced output or AE pickup must not duplicate items.
    public static void afterBreak(ServerLevel level, BlockPos core, BlockPos pos) {
        if (level.isLoaded(core) && !level.getBlockState(core).is(requiredBlockBlock(CORE))) recoverOwned(level, pos);
    }

    private static void recoverOwned(ServerLevel level, BlockPos pos) {
        if (!(level.getBlockEntity(pos) instanceof CommandBlockEntity command)) return;
        var data = command.getPersistentData();
        if (!data.contains(OWNER) || data.getLong(OWNER) != pos.subtract(OFFSET).asLong()) return;
        var item = new ItemStack(command.getBlockState().getBlock());
        if (level.removeBlock(pos, false)) Block.popResource(level, pos, item);
    }
}
