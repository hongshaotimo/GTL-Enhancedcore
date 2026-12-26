package com.gtl.enhancedcore.mixin.mewireless;
import com.gtl.enhancedcore.common.machine.ore.*;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import net.minecraft.server.level.*;
import net.minecraft.core.*;
import net.minecraft.nbt.CompoundTag;
import appeng.api.networking.IGridNode;
import appeng.api.networking.security.IActionHost;
@Mixin(value=OreCenterMachine.class,remap=false)
abstract class Machine implements IActionHost {
 @Unique private OreCenterMachine enhancedcore$self(){return (OreCenterMachine)(Object)this;}
 @Inject(method="<init>",at=@At("RETURN"),require=1) private void oreInit(CallbackInfo ci){NativeOreEndpoint.attach(enhancedcore$self());}
 @Inject(method="onLoad",at=@At("RETURN"),require=1) private void oreLoad(CallbackInfo ci){NativeOreEndpoint.of(enhancedcore$self()).load();}
 @Inject(method="onUnload",at=@At("HEAD"),require=1) private void oreUnload(CallbackInfo ci){NativeOreEndpoint.of(enhancedcore$self()).unload();}
 @Inject(method="onMachinePlaced",at=@At("RETURN"),require=1) private void orePlaced(CallbackInfo ci){
  var m=enhancedcore$self();if(m.getLevel() instanceof ServerLevel l)NativeOreEndpoint.of(m).ownNode(l);
 }
 public IGridNode getActionableNode(){var e=NativeOreEndpoint.of(enhancedcore$self());return e==null?null:e.node();}
}
