package com.gtl.enhancedcore.mixin.gtlcore.client;

import java.util.Map;
import java.util.WeakHashMap;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.PartAbility;
import com.gregtechceu.gtceu.api.pattern.BlockPattern;
import com.gtl.enhancedcore.common.structure.AssemblyLineK1;
import com.gtl.enhancedcore.mixin.gtceu.BlockPatternAccessor;
import net.minecraft.core.BlockPos;
import org.gtlcore.gtlcore.client.socketpreview.PatternSockets;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** SocketPreview expands each aisle to its maximum, even if a shorter line is already formed.
 * Limit only the highlighter, never the variable-length server matcher or its cached factory. */
@Mixin(value=PatternSockets.class,remap=false)
public final class SocketLengthMixin {
 @Unique private static final Map<BlockPattern,BlockPattern[]> g2$variants = new WeakHashMap<>();
 @Inject(method="patternFor",at=@At("RETURN"),cancellable=true,require=1)
 private static void g2$actualLength(MultiblockControllerMachine c,CallbackInfoReturnable<BlockPattern> cir){
   var original=cir.getReturnValue();
   if(original==null||!AssemblyLineK1.ID.equals(c.getDefinition().getId())||!AssemblyLineK1.enabled(c)||original.aisleRepetitions.length!=33||original.aisleRepetitions[16][1]!=15)return;
   int length=AssemblyLineK1.matchedInputs(c);
   if(length<4||length>16){
      // Client-side part positions can arrive after the formed packet. Read only the 13
      // authored outlet cells; an absent or ambiguous outlet must not invent a 16-input tail.
      var a=AssemblyLineK1.placement(c);var level=c.getLevel();if(level==null)return;
      int found=0;
      for(int j=4;j<=16;j++){var at=BlockPos.of(a.pos(j,-2,0));if(!level.hasChunkAt(at))continue;
        if(PartAbility.EXPORT_ITEMS.isApplicable(level.getBlockState(at).getBlock())){if(found!=0){found=0;break;}found=j;}}
      length=found==0?4:found;
   }
   if(length==16)return;
   var variants=g2$variants.computeIfAbsent(original,key->new BlockPattern[13]);var view=variants[length-4];
   if(view==null){var r=original.aisleRepetitions.clone();r[16]=new int[]{length-1,length-1};
     var accessor=(BlockPatternAccessor)original;view=new BlockPattern(accessor.gtlEnhancedcore$getBlockMatches(),original.structureDir,r,accessor.enhanced$getCenterOffset().clone());variants[length-4]=view;}
   cir.setReturnValue(view);
 }
}