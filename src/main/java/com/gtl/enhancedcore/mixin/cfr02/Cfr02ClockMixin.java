package com.gtl.enhancedcore.mixin.cfr02;
import com.gtl.enhancedcore.common.machine.*;
import com.lowdragmc.lowdraglib.syncdata.annotation.DescSynced;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;import org.spongepowered.asm.mixin.injection.callback.*;
@Mixin(value=CompressedFusionSeriesMachine.class,remap=false)
public abstract class Cfr02ClockMixin implements Cfr02Clock {
 @Unique @DescSynced private long cfr02$stamp=Long.MIN_VALUE;
 @Unique @DescSynced private double cfr02$phase,cfr02$height;
 @Unique @DescSynced private boolean cfr02$working;
 @Unique @DescSynced private int cfr02$visible;
 public long cfr02$time(){return cfr02$stamp;}public double cfr02$shift(){return cfr02$phase;}
 public double cfr02$load(){return cfr02$height;}public boolean cfr02$drive(){return cfr02$working;}public int cfr02$tier(){return cfr02$visible;}
 @Unique private CompressedFusionSeriesMachine cfr02$machine(){return (CompressedFusionSeriesMachine)(Object)this;}
 @Unique private void cfr02$edge(long t,boolean on){var v=cfr02$pose(t,0);cfr02$phase=v.shift();cfr02$height=v.load();cfr02$working=on;cfr02$stamp=t;}
 @Inject(method="onWorking",at=@At("RETURN")) private void cfr02$paid(CallbackInfoReturnable<Boolean> ci){var m=cfr02$machine();if(!m.isRemote()&&ci.getReturnValueZ()&&m.getRecipeLogic().isWorking()&&m.fusionVisualPulse()==m.getLevel().getGameTime())cfr02$edge(m.getLevel().getGameTime(),true);}
 @Inject(method="setWorkingEnabled",at=@At("RETURN")) private void cfr02$stop(boolean enabled,CallbackInfo ci){var m=cfr02$machine();if(!enabled&&!m.isRemote()&&cfr02$working)cfr02$edge(m.getLevel().getGameTime(),false);}
 @Inject(method="refreshActiveTier",at=@At("RETURN")) private void cfr02$tier(CallbackInfo ci){var m=cfr02$machine();if(m.getLevel()!=null&&!m.isRemote())cfr02$visible=m.getStructureTierTrait().getStructureTier();}
 @Inject(method="onStructureFormed",at=@At("RETURN")) private void cfr02$form(CallbackInfo ci){var m=cfr02$machine();if(!m.isRemote())cfr02$visible=m.getStructureTierTrait().getStructureTier();}
 @Inject(method="onStructureInvalid",at=@At("RETURN")) private void cfr02$clear(CallbackInfo ci){var m=cfr02$machine();if(!m.isRemote()){cfr02$visible=0;cfr02$working=false;cfr02$height=0;cfr02$phase=0;cfr02$stamp=Long.MIN_VALUE;}}
}