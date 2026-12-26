package com.gtl.enhancedcore.mixin.mewireless;
import com.gtl.enhancedcore.common.machine.ore.*;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import net.minecraft.server.level.*;
import net.minecraft.core.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
@Mixin(value=OreLink.class,remap=false)
abstract class Link implements NativeOrePort {
 @Unique private NativeOreEndpoint enhancedcore$nativeOre;
 public NativeOreEndpoint enhancedcore$oreEndpoint(){return enhancedcore$nativeOre;}
 public void enhancedcore$oreEndpoint(NativeOreEndpoint e){enhancedcore$nativeOre=e;}
 @Inject(method="begin",at=@At("HEAD"),cancellable=true,require=1) private static void oreGuide(OreCenterMachine m,ServerPlayer p,CallbackInfo ci){NativeOreEndpoint.guide(m,p);ci.cancel();}
 @Inject(method="write",at=@At("HEAD"),require=1) private void oreWrite(CompoundTag t,CallbackInfo ci){if(enhancedcore$nativeOre!=null)enhancedcore$nativeOre.write(t);}
 @Inject(method="read",at=@At("RETURN"),require=1) private void oreRead(CompoundTag t,CallbackInfo ci){if(enhancedcore$nativeOre!=null)enhancedcore$nativeOre.read(t);}
 @Inject(method="resolve",at=@At("HEAD"),cancellable=true,require=1) private void oreResolve(ServerLevel l,CallbackInfoReturnable<Object> cir){
  if(enhancedcore$nativeOre!=null&&enhancedcore$nativeOre.nativeOrNew(l))cir.setReturnValue(enhancedcore$nativeOre.connection(l));
 }
}
