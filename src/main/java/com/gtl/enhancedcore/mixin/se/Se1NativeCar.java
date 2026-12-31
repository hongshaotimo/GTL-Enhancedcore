package com.gtl.enhancedcore.mixin.se;
import org.spongepowered.asm.mixin.*;import org.spongepowered.asm.mixin.injection.*;import org.spongepowered.asm.mixin.injection.callback.*;
import com.gregtechceu.gtceu.api.machine.IMachineBlockEntity;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine;
import com.gtl.enhancedcore.common.se.Se1Site;
@Mixin(targets={"org.gtlcore.gtlcore.client.renderer.machine.SpaceElevatorRenderer",
                "com.gtladd.gtladditions.client.render.machine.SpaceElevatorRenderer"},remap=false)
public abstract class Se1NativeCar{
 @Inject(method="render",at=@At("HEAD"),cancellable=true,require=1)
 private void se$native(net.minecraft.world.level.block.entity.BlockEntity holder,float pt,com.mojang.blaze3d.vertex.PoseStack ps,net.minecraft.client.renderer.MultiBufferSource buf,int light,int overlay,CallbackInfo ci){
  // The station's skin is chosen by this holder's actual pattern, not the last visual packet.
  // During formation/revocation a stale holder may render after its world lookup has disappeared.
  // A disabled replacement, another controller or the native pattern keeps its original pass.
  if(holder instanceof IMachineBlockEntity machineHolder
     && machineHolder.getMetaMachine() instanceof WorkableMultiblockMachine machine
     && machine.isFormed() && Se1Site.matches(machine)) ci.cancel();
 }
}