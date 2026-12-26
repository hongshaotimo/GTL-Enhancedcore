package com.gtl.enhancedcore.mixin.mewireless;
import com.gtl.enhancedcore.common.machine.ore.*;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import net.minecraft.server.level.*;
import net.minecraft.core.*;
import net.minecraft.nbt.CompoundTag;
import org.gtlcore.gtlcore.integration.ae2.wireless.*;
import org.gtlcore.gtlcore.integration.ae2.wireless.WirelessAeSavedData.MemberKey;
import net.minecraft.world.InteractionResult;
import java.util.UUID;
@Mixin(value=WirelessNetworkBindingToolItem.class,remap=false)
abstract class Tool {
 @Inject(method="bindTo",at=@At("HEAD"),cancellable=true,require=1)
 private static void oreCheck(ServerPlayer p,MemberKey key,UUID f,boolean replace,CallbackInfoReturnable<InteractionResult> cir){
  var m=NativeOreEndpoint.target(p,key);if(m!=null&&!NativeOreEndpoint.permit(m,p,f)){NativeOreEndpoint.deny(p);cir.setReturnValue(InteractionResult.FAIL);}
 }
 @Inject(method="bindTo",at=@At("RETURN"),require=1)
 private static void oreAccepted(ServerPlayer p,MemberKey key,UUID f,boolean replace,CallbackInfoReturnable<InteractionResult> cir){
  NativeOreEndpoint.accepted(NativeOreEndpoint.target(p,key),p,f);
 }
}
