package com.gtl.enhancedcore.mixin.frs;
import com.gtl.enhancedcore.common.machine.*;
import com.lowdragmc.lowdraglib.syncdata.annotation.DescSynced;
import org.spongepowered.asm.mixin.*;import org.spongepowered.asm.mixin.injection.*;import org.spongepowered.asm.mixin.injection.callback.*;
@Mixin(value=FusionSeriesMachine.class,remap=false)
public abstract class Frs1ClockMixin implements Frs1Clock.Reactor {
    @Shadow private long pulse; @Shadow private int activeStage(){throw new AssertionError();}
    @Unique @DescSynced private int frs1$tier;
    @Unique @DescSynced private double frs1$shift,frs1$load;
    @Override public Frs1Clock.Rotor rotor(long tick,float partial){return Frs1Clock.rotor(false,tick,partial,pulse,frs1$shift,frs1$load);}
    @Inject(method="refreshActiveTier",at=@At("RETURN")) private void frs1$publishTier(CallbackInfo ci){
        var m=(FusionSeriesMachine)(Object)this;
        if(m.getLevel() instanceof net.minecraft.server.level.ServerLevel) frs1$tier=m.isFormed()?activeStage():0;}
    @Inject(method="onStructureFormed",at=@At("RETURN")) private void frs1$formed(CallbackInfo ci){
        var m=(FusionSeriesMachine)(Object)this;if(m.getLevel() instanceof net.minecraft.server.level.ServerLevel)frs1$tier=activeStage();}
    @Inject(method="fusionVisualTier",at=@At("HEAD"),cancellable=true) private void frs1$syncedTier(CallbackInfoReturnable<Integer> ci){
        var m=(FusionSeriesMachine)(Object)this;
        if(m.isRemote())ci.setReturnValue(m.isFormed()?frs1$tier:0);}
    @Inject(method="onWorking",at=@At(value="FIELD",target="Lcom/gtl/enhancedcore/common/machine/FusionSeriesMachine;pulse:J",opcode=181)) private void frs1$paid(CallbackInfoReturnable<Boolean> ci){
        long t=((FusionSeriesMachine)(Object)this).getLevel().getGameTime();var r=rotor(t,0);frs1$shift=r.shift();frs1$load=r.load();}
    @Inject(method="setWorkingEnabled",at=@At("HEAD")) private void frs1$stop(boolean enabled,CallbackInfo ci){
        var m=(FusionSeriesMachine)(Object)this;if(!enabled&&m.getLevel() instanceof net.minecraft.server.level.ServerLevel level){frs1$shift=rotor(level.getGameTime(),0).shift();frs1$load=0;}}
    @Inject(method="onStructureInvalid",at=@At("HEAD")) private void frs1$reset(CallbackInfo ci){frs1$tier=0;frs1$shift=frs1$load=0;}
}