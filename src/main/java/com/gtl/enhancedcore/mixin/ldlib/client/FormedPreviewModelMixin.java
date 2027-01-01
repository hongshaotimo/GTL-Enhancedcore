package com.gtl.enhancedcore.mixin.ldlib.client;

import com.gtl.enhancedcore.client.preview.FormedMachinePreview;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import com.lowdragmc.lowdraglib.client.scene.WorldSceneRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import org.spongepowered.asm.mixin.Mixin;
import net.minecraft.world.phys.AABB;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// INVOKE injections must outrank GTLCore's renderCacheBuffer overwrite (1000).
@Mixin(value = WorldSceneRenderer.class, priority = 1100, remap = false)
public abstract class FormedPreviewModelMixin implements FormedMachinePreview.SceneAccess {
    @Unique private Runnable enhanced$formedModel;
    @Unique private AABB enhanced$selectedTierFrame;
    @Unique private int enhanced$clearance = -1;
    @Unique private boolean enhanced$beforeGlass, enhanced$drawn;

    @Override public void enhanced$setFormedModel(Runnable model, int clearance) {
        enhanced$formedModel = model;
        enhanced$clearance = clearance;
        enhanced$beforeGlass = false;
    }

    @Override public void enhanced$setTierFrame(AABB frame) { enhanced$selectedTierFrame=frame; }
    @Override public AABB enhanced$tierFrame() { return enhanced$selectedTierFrame; }

    @Override public int enhanced$modelClearance() { return enhanced$clearance; }
    @Override public void enhanced$drawModelBeforeTranslucency() { enhanced$beforeGlass = true; }

    // Stable platform bridge used by both the vanilla LDLib path and the fix1 cache overwrite.
    // Do not redirect the render loop, cancel cache workers, or touch Level.random in real worlds.
    @ModifyVariable(method = "renderBlocksForge", at = @At("HEAD"), argsOnly = true, index = 6, require = 1)
    private static net.minecraft.util.RandomSource enhanced$workerRandom(net.minecraft.util.RandomSource shared,
            @Local(argsOnly = true) net.minecraft.world.level.BlockAndTintGetter scene,
            @Local(argsOnly = true) net.minecraft.world.level.block.state.BlockState state,
            @Local(argsOnly = true) net.minecraft.core.BlockPos pos) {
        return com.gtl.enhancedcore.client.preview.PreviewBakeRandom.forBlock(scene,state,pos,shared);
    }

    @Inject(method = "drawWorld", at = @At("HEAD"))
    private void enhanced$beginScene(CallbackInfo ci) { enhanced$drawn = false; }

    // LDLib 1.0.33.b indexes the cached layers and iterates the immediate layers.
    // Only EIC opts in; its fusion glass must tint, not be overpainted by, the jaws.
    @ModifyExpressionValue(method = "renderCacheBuffer", at = @At(value = "INVOKE",
            target = "Ljava/util/List;get(I)Ljava/lang/Object;"), require = 0)
    private Object enhanced$beforeCachedTranslucency(Object next, @Local(argsOnly = true) MultiBufferSource.BufferSource buffers) {
        return enhanced$beforeTranslucency(next, buffers);
    }

    @ModifyExpressionValue(method = "lambda$drawWorld$0", at = @At(value = "INVOKE",
            target = "Ljava/util/Iterator;next()Ljava/lang/Object;"), require = 0)
    private Object enhanced$beforeImmediateTranslucency(Object next, @Local(argsOnly = true) MultiBufferSource.BufferSource buffers) {
        return enhanced$beforeTranslucency(next, buffers);
    }

    @Unique private Object enhanced$beforeTranslucency(Object next, MultiBufferSource.BufferSource buffers) {
        if (enhanced$beforeGlass && !enhanced$drawn && enhanced$formedModel != null && next == RenderType.translucent()) {
            enhanced$drawn = true;
            buffers.endBatch();
            enhanced$formedModel.run();
        }
        return next;
    }

    @Inject(method = "drawWorld", at = @At("TAIL"), require = 1)
    private void enhanced$drawFormedModel(CallbackInfo ci) {
        // The cached or immediate blocks have drawn; the scene camera and depth are still active.
        if (!enhanced$beforeGlass && enhanced$formedModel != null) enhanced$formedModel.run();
    }
}
