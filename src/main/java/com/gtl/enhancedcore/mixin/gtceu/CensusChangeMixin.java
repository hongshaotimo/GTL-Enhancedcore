package com.gtl.enhancedcore.mixin.gtceu;

import com.gtl.enhancedcore.common.detection.TerminalCensus;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Level.class)
public abstract class CensusChangeMixin {
 @Inject(method="markAndNotifyBlock",at=@At("HEAD"),remap=false,require=1)
 private void enhanced$censusChanged(BlockPos pos,LevelChunk chunk,BlockState before,BlockState after,int flags,int recursionLeft,CallbackInfo ci){
  if((Object)this instanceof ServerLevel level&&before!=after)TerminalCensus.changed(level,pos);
 }
}
