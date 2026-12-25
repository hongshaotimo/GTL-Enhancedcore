package com.gtl.enhancedcore.mixin.asl;
import com.gtl.enhancedcore.client.renderer.FactoryAttachmentRenderer;
import com.gtl.enhancedcore.common.structure.AssemblyLineK1;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraftforge.client.event.RegisterShadersEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import java.util.function.Consumer;
@Mixin(value=FactoryAttachmentRenderer.class,remap=false)
public abstract class Asl1RetireLegacyFactoryMixin {
    @Inject(method="layout",at=@At("HEAD"),cancellable=true,require=1)
    private static void asl1$oldLayout(MultiblockControllerMachine m,int inputs,CallbackInfoReturnable<FactoryAttachmentRenderer.Layout> cir){
        if(AssemblyLineK1.ID.equals(m.getDefinition().getId()))cir.setReturnValue(null);
    }
    @WrapOperation(method="shaders",at=@At(value="INVOKE",target="Lnet/minecraftforge/client/event/RegisterShadersEvent;registerShader(Lnet/minecraft/client/renderer/ShaderInstance;Ljava/util/function/Consumer;)V"),require=1)
    private static void asl1$legacyShader(RegisterShadersEvent ev,ShaderInstance shader,Consumer<ShaderInstance> commit,Operation<Void> original){
       String n=shader.getName();
       if("gtl_enhancedcore:assembly_line_alk1".equals(n)||"assembly_line_alk1".equals(n)){
          shader.close();return;
       }
       original.call(ev,shader,commit);
    }
}
