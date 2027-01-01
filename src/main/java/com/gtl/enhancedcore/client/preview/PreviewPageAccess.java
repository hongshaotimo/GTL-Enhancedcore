package com.gtl.enhancedcore.client.preview;

import com.gregtechceu.gtceu.api.machine.MultiblockMachineDefinition;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IMultiController;
import com.gregtechceu.gtceu.api.pattern.MultiblockShapeInfo;
import com.lowdragmc.lowdraglib.utils.BlockInfo;
import com.lowdragmc.lowdraglib.utils.TrackedDummyWorld;
import java.util.Collection;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** Opaque bridges generated in the target class, where its package-private types are legal. */
public interface PreviewPageAccess {
    Object[] enhanced$newPatterns(int size);
    void enhanced$discoverPageModules(Object page);
    void enhanced$replacePatterns(Object[] patterns);
    TrackedDummyWorld enhanced$previewWorld();
    BlockPos enhanced$nextRegion();
    BlockEntity enhanced$previewController(BlockInfo info, BlockPos position);
    BlockInfo enhanced$plainBlock(BlockState state);
    void enhanced$formPreview(Collection<BlockPos> positions, IMultiController controller);
    void enhanced$gatherDrop(Map<?, ?> parts, Map<?, ?> materials, java.util.IdentityHashMap<?, ?> lastPart,
            Map.Entry<BlockPos, BlockInfo> entry);
    Object enhanced$initializeModule(MultiblockMachineDefinition definition, MultiblockShapeInfo shape,
            BlockPos position, Direction front, Direction up, boolean flipped);
    IMultiController enhanced$moduleController(Object module);
    Set<BlockPos> enhanced$moduleBlocks(Object module);
    Object enhanced$finishPattern(Map<?, ?> blocks, IMultiController controller, Map<?, ?> predicates,
            java.util.List<?> modules);
}
