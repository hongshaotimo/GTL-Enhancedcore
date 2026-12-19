package com.gtl.enhancedcore.mixin.gtlcore;

import com.gtl.enhancedcore.common.structure.CreateAggregation;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(targets = "org.gtlcore.gtlcore.integration.kjs.events.C2Tools", remap = false)
public abstract class C2CommandToolsMixin {
    @Inject(method = "commandWand(Lnet/minecraft/server/level/ServerPlayer;)V",
            at = @At("HEAD"), cancellable = true, require = 1)
    private static void enhancedcore$wand(ServerPlayer player, CallbackInfo ci) {
        if (!CreateAggregation.enabled()) return;
        var hit = player.pick(5.0, 1.0F, false);
        if (!(hit instanceof BlockHitResult block) || hit.getType() != HitResult.Type.BLOCK) {
            ci.cancel();
            return;
        }
        var level = player.serverLevel();
        var core = block.getBlockPos();
        var id = BuiltInRegistries.BLOCK.getKey(level.getBlockState(core).getBlock());
        if (!"kubejs:create_aggregatione_core".equals(id.toString())) return;
        ci.cancel();
        CreateAggregation.useWand(level, core, player.getOffhandItem(), player.isSteppingCarefully());
    }

    // C2Events passes core.above(). The enhanced structure owns a different output position.
    @Inject(method = "removeCommandBlock(Lnet/minecraft/server/level/ServerPlayer;Lnet/minecraft/core/BlockPos;)V",
            at = @At("HEAD"), cancellable = true, require = 1)
    private static void enhancedcore$keepAbove(ServerPlayer player, BlockPos above, CallbackInfo ci) {
        if (CreateAggregation.enabled()) ci.cancel();
    }
}
