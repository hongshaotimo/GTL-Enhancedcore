package com.gtl.enhancedcore.client.renderer.machine;

import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.common.machine.OverlimitCraftingStorageMachine;
import com.lowdragmc.lowdraglib.client.renderer.impl.IModelRenderer;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;

public final class OverlimitCraftingStorageRenderer extends IModelRenderer {
    private static final String MODEL = "block/machine/overlimit_crafting_storage";
    private final IModelRenderer active = new IModelRenderer(GTLEnhancedcore.id(MODEL + "_active"));

    public OverlimitCraftingStorageRenderer() { super(GTLEnhancedcore.id(MODEL)); }

    @Override
    public void onAdditionalModel(Consumer<ResourceLocation> registry) {
        super.onAdditionalModel(registry);
        active.onAdditionalModel(registry);
    }

    @Override
    public List<BakedQuad> renderModel(BlockAndTintGetter level, BlockPos pos, BlockState state,
            Direction side, RandomSource random) {
        if (level != null && pos != null
                && MetaMachine.getMachine(level, pos) instanceof OverlimitCraftingStorageMachine storage
                && storage.isCrafting()) return active.renderModel(level, pos, state, side, random);
        return super.renderModel(level, pos, state, side, random);
    }
}
