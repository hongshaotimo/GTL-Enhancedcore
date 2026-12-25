package com.gtl.enhancedcore.mixin.se;
import org.spongepowered.asm.mixin.*;import org.spongepowered.asm.mixin.injection.*;import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.client.renderer.Se1Renderer;
@Mixin(targets="com.gtladd.gtladditions.client.render.machine.elevator.SpaceElevatorCableRenderer",remap=false)
public abstract class Se1NativeCable{
 @Inject(method="enqueue",at=@At("HEAD"),cancellable=true,require=1)
 private void se$native(net.minecraft.world.level.block.entity.BlockEntity holder,double x,double y,double z,int n,double time,CallbackInfo ci){if(Se1Renderer.owns(holder))ci.cancel();}
}