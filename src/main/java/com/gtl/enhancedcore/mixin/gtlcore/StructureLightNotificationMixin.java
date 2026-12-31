package com.gtl.enhancedcore.mixin.gtlcore;

import com.bawnorton.mixinsquared.TargetHandler;
import com.gregtechceu.gtceu.api.block.ActiveBlock;
import com.gregtechceu.gtceu.api.pattern.MultiblockState;
import com.gtl.enhancedcore.common.performance.structure.StructureHeight;
import it.unimi.dsi.fastutil.longs.LongSet;
import java.util.Set;
import java.util.function.IntFunction;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Only the formed-structure notification is eligible. Keep block events, lighting and retry listeners intact. */
@Mixin(value = Level.class, priority = 1100, remap = false)
public abstract class StructureLightNotificationMixin {
    @Unique private static final MultiblockState[] enhancedcore$noChanges = new MultiblockState[0];

    @TargetHandler(mixin = "org.gtlcore.gtlcore.mixin.mc.LevelMixin", name = "gtceu$updateChunkMultiBlocks")
    @Redirect(method = "@MixinSquared:Handler", at = @At(value = "INVOKE",
            target = "Ljava/util/Set;toArray(Ljava/util/function/IntFunction;)[Ljava/lang/Object;"),
            require = 1, allow = 1)
    private Object[] enhancedcore$checkActiveLights(Set<MultiblockState> states,
            IntFunction<MultiblockState[]> snapshot, BlockPos pos, LevelChunk chunk,
            BlockState oldState, BlockState newState, int flags, int depth, CallbackInfo ci) {
        if (oldState.getBlock() == newState.getBlock() && newState.getBlock() instanceof ActiveBlock
                && (Object) this instanceof ServerLevel level && level.getServer().isSameThread()) {
            // GTLCore ignores a formed machine's own vaBlocks. If even one overlapping
            // structure can react, let Core snapshot and dispatch the entire original set.
            for (var state : states) {
                if (StructureHeight.outside(state.cache, pos.getY())) continue;
                var controller = state.lastController;
                if (state.world != level || controller == null || controller.self().isInValid()
                        || !controller.isFormed() || state.controllerPos.equals(pos)) return states.toArray(snapshot);
                if (!state.isPosInCache(pos)) continue;
                LongSet active = state.getMatchContext().get("vaBlocks");
                if (active == null || !active.contains(pos.asLong())) return states.toArray(snapshot);
            }
            return enhancedcore$noChanges;
        }
        return states.toArray(snapshot);
    }
}
