package com.gtl.enhancedcore.mixin.vcm;
import com.gregtechceu.gtceu.api.pattern.*;
import com.gtl.enhancedcore.common.data.machines.multiblock.VoidConstrainedMiningFieldStructure.VoidConstrainedMiningFieldStructure;
import com.gtl.enhancedcore.integration.terminal.LampPlacement;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
@Mixin(value=VoidConstrainedMiningFieldStructure.class,remap=false)
public class Vcm1PatternMixin {
 @Inject(method="create",at=@At("RETURN")) private static void vcm$extend(CallbackInfoReturnable<FactoryBlockPattern> r){
  Block t=ForgeRegistries.BLOCKS.getValue(new ResourceLocation("gtceu","robust_machine_casing")),o=ForgeRegistries.BLOCKS.getValue(new ResourceLocation("gtceu","yellow_lamp"));
  if(t==null||t==Blocks.AIR||o==null||o==Blocks.AIR)throw new IllegalStateException("VCM-1 registered casing/lamp missing");
  r.getReturnValue().where('T',Predicates.blocks(t)).where('O',LampPlacement.invertedStructureLamp(o)).where('H',Predicates.air());
 }
}
