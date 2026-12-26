package com.gtl.enhancedcore.mixin.mewireless;
import com.gtl.enhancedcore.common.machine.ore.*;
import org.gtlcore.gtlcore.integration.ae2.wireless.*;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import net.minecraftforge.network.NetworkEvent;
@Mixin(value=WirelessAePackets.ConnectTargetPacket.class,remap=false)
abstract class Picker {
 @Inject(method="lambda$handle$0",at=@At(value="INVOKE",target="Lorg/gtlcore/gtlcore/integration/ae2/wireless/WirelessAeNetworkRuntime;resolveWirelessTarget(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/core/BlockPos;Lnet/minecraft/core/Direction;Lnet/minecraft/world/phys/Vec3;)Lorg/gtlcore/gtlcore/integration/ae2/wireless/WirelessAeSavedData$MemberKey;"),cancellable=true,require=1)
 private static void centerMenu(NetworkEvent.Context ctx,WirelessAePackets.ConnectTargetPacket req,CallbackInfo ci){
  var p=ctx.getSender();if(p==null)return;
  var k=WirelessAeNetworkRuntime.resolveWirelessTarget(p.serverLevel(),req.targetPos(),req.targetSide(),req.hitLocation());var m=NativeOreEndpoint.target(p,k);
  if(m!=null&&!NativeOreEndpoint.permit(m,p,req.disconnect()?null:req.frequency())){NativeOreEndpoint.deny(p);ci.cancel();}
 }
 @Inject(method="lambda$handle$0",at=@At("RETURN"),require=1)
 private static void oreSelected(NetworkEvent.Context ctx,WirelessAePackets.ConnectTargetPacket req,CallbackInfo ci){
  var p=ctx.getSender();if(p==null||req.disconnect()||p.distanceToSqr(req.targetPos().getCenter())>64)return;
  var m=NativeOreEndpoint.target(p.serverLevel(),req.targetPos());if(m!=null)NativeOreEndpoint.accepted(m,p,req.frequency());
 }
}
