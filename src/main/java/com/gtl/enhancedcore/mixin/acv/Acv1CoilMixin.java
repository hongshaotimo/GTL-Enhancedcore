package com.gtl.enhancedcore.mixin.acv;
import com.gregtechceu.gtceu.api.pattern.*;
import com.gtl.enhancedcore.common.acv.Acv1Coils;
import com.llamalad7.mixinextras.injector.wrapoperation.*;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import com.google.gson.JsonObject;
import java.util.*;
import com.gtl.enhancedcore.common.structure.Acv1Pattern;
import org.spongepowered.asm.mixin.injection.At;
@Mixin(value=com.gtl.enhancedcore.common.structure.GtlMegastructurePatterns.class,remap=false)
public abstract class Acv1CoilMixin {
 @Shadow @Final private static Map<BlockPattern,ResourceLocation> REPLACEMENTS;
 @Shadow @Final private static JsonObject MANIFEST;
 @Shadow private static TraceabilityPredicate literal(JsonObject binding){throw new AssertionError();}
 @Inject(method="replace",at=@At("HEAD"),cancellable=true)
 private static void acv$runtimeVariant(ResourceLocation id,BlockPattern original,CallbackInfoReturnable<BlockPattern> ci){
   if(!Acv1Coils.ID.equals(id))return;
   if(id.equals(REPLACEMENTS.get(original))){ci.setReturnValue(original);return;}
   var a=((com.gtl.enhancedcore.mixin.gtceu.BlockPatternAccessor)(Object)original).gtlEnhancedcore$getBlockMatches();
   if(a.length!=6||a[0].length!=3||a[0][0].length!=3)return;
   var result=Acv1Pattern.compact(original,MANIFEST.getAsJsonObject(id.getPath()),Acv1CoilMixin::literal);
   REPLACEMENTS.put(result,id);ci.setReturnValue(result);
 }
 @WrapOperation(method="replace",at=@At(value="INVOKE",target="Lcom/gregtechceu/gtceu/api/pattern/FactoryBlockPattern;where(CLcom/gregtechceu/gtceu/api/pattern/TraceabilityPredicate;)Lcom/gregtechceu/gtceu/api/pattern/FactoryBlockPattern;"),require=1)
 private static FactoryBlockPattern acv$physicalCoil(FactoryBlockPattern builder,char symbol,TraceabilityPredicate p,Operation<FactoryBlockPattern> original,@Local(argsOnly=true) ResourceLocation id){
   return original.call(builder,symbol,symbol=='T'&&Acv1Coils.ID.equals(id)?Acv1Coils.make():p);}
}