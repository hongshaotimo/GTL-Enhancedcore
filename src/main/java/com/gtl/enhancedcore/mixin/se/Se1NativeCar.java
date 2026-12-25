package com.gtl.enhancedcore.mixin.se;
import org.spongepowered.asm.mixin.*;import org.spongepowered.asm.mixin.injection.*;import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.client.renderer.Se1Renderer;
@Mixin(targets="org.gtlcore.gtlcore.client.renderer.machine.SpaceElevatorRenderer",remap=false)
public abstract class Se1NativeCar{
 @Inject(method="render",at=@At("HEAD"),cancellable=true,require=1)
 private void se$native(net.minecraft.world.level.block.entity.BlockEntity holder,float pt,com.mojang.blaze3d.vertex.PoseStack ps,net.minecraft.client.renderer.MultiBufferSource buf,int light,int overlay,CallbackInfo ci){if(Se1Renderer.owns(holder))ci.cancel();}
}