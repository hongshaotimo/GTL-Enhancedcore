package com.gtl.enhancedcore.mixin.tta;
import com.gtl.enhancedcore.common.structure.GtlMegastructurePatterns;
import com.gtl.enhancedcore.mixin.gtceu.BlockPatternAccessor;
import com.gregtechceu.gtceu.api.pattern.BlockPattern;
import com.gregtechceu.gtceu.api.pattern.util.RelativeDirection;
import java.util.Arrays;import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;import org.spongepowered.asm.mixin.injection.*;
@Mixin(value=GtlMegastructurePatterns.class,remap=false)
public abstract class Tta2PatternMixin {
 @Redirect(method="replace",at=@At(value="FIELD",target="Lcom/gregtechceu/gtceu/api/pattern/BlockPattern;aisleRepetitions:[[I",opcode=180),require=1,allow=1)
 private static int[][] tta$fixedSource(BlockPattern owner, ResourceLocation id,BlockPattern original) {
  int[][] actual=owner.aisleRepetitions;
  if(!"gtladditions".equals(id.getNamespace())||!"taixu_turbid_array".equals(id.getPath()))return actual;
  var dims=((BlockPatternAccessor)(Object)owner).gtlEnhancedcore$getBlockMatches();
  if(owner!=original||actual.length!=21||dims.length!=21||dims[0].length!=13||dims[0][0].length!=13||
     !Arrays.equals(owner.structureDir,new RelativeDirection[]{RelativeDirection.RIGHT,RelativeDirection.UP,RelativeDirection.BACK}))throw new IllegalStateException("TTA-2 native repeat/axis contract changed");
  for(int i=0;i<21;i++)if(actual[i].length!=2||actual[i][0]!=1||actual[i][1]!=(i==10?16:1))throw new IllegalStateException("TTA-2 native source no longer has one 1..16 aisle");
  return new int[][]{{1,1}}; // old guard only; no mutation to GT native pattern, counters, angles or snapshot
 }
}