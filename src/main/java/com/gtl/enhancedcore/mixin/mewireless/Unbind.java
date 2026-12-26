package com.gtl.enhancedcore.mixin.mewireless;
import com.gtl.enhancedcore.common.machine.ore.*;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import net.minecraft.server.level.*;
import net.minecraft.core.*;
import net.minecraft.nbt.CompoundTag;
import org.gtlcore.gtlcore.integration.ae2.wireless.WirelessAeNetworkRuntime;
@Mixin(value=WirelessAeNetworkRuntime.class,remap=false)
abstract class Unbind {
 @Inject(method="unbindWithTool",at=@At("HEAD"),cancellable=true,require=1)
 private static void oreUnbind(ServerPlayer p,BlockPos pos,CallbackInfo ci){
  var m=NativeOreEndpoint.target(p.serverLevel(),pos);if(m!=null&&!NativeOreEndpoint.permit(m,p,null)){NativeOreEndpoint.deny(p);ci.cancel();}
 }

 @Inject(method="applyCopiedWirelessBinding",at=@At("HEAD"),cancellable=true,require=1)
 private static void orePaste(ServerPlayer p,ServerLevel level,BlockPos pos,java.util.UUID f,CallbackInfo ci){
  if(p==null||level==null)return;var m=NativeOreEndpoint.target(level,pos);if(m!=null&&!NativeOreEndpoint.permit(m,p,f)){NativeOreEndpoint.deny(p);ci.cancel();}
 }
 @Inject(method="applyCopiedWirelessBinding",at=@At("RETURN"),require=1)
 private static void orePasted(ServerPlayer p,ServerLevel level,BlockPos pos,java.util.UUID f,CallbackInfo ci){
  if(p!=null&&level!=null&&p.serverLevel()==level&&p.distanceToSqr(pos.getCenter())<=64)NativeOreEndpoint.accepted(NativeOreEndpoint.target(level,pos),p,f);
 }
}
