package com.gtl.enhancedcore.mixin.gtlcore;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IMultiController;
import com.gtl.enhancedcore.common.detection.TerminalCensus;
import net.minecraft.world.entity.player.Player;
import net.minecraft.server.level.ServerPlayer;
import org.gtlcore.gtlcore.api.pattern.StructureDetection;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
// The GTLCore packet still performs its terminal, loaded-position and reach checks before this entry.
@Mixin(value=StructureDetection.class,remap=false)
public abstract class TerminalCensusDetectMixin {
 @Inject(method="detect",at=@At("HEAD"),cancellable=true,require=1,remap=false)
 private static void gtlEnhancedcore$census(Player p,IMultiController c,boolean legacyFlip,int repeat,CallbackInfo ci){
  if(p instanceof ServerPlayer sp && c!=null){ TerminalCensus.request(sp,c,repeat);ci.cancel(); }
 }
}
