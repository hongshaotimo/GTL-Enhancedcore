package com.gtl.enhancedcore.mixin.lgc;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gtl.enhancedcore.common.lgc.Lgc1Site;
import com.gtl.enhancedcore.common.structure.DraconicVolumes;
import com.gtl.enhancedcore.common.structure.Lgc1Contacts;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
/** Native formation is also a controller lifetime boundary. A just-placed or re-formed LGC
 * may not have gone through the ordinary chunk onLoad callback yet. Track idempotently. */
@Mixin(value=MultiblockControllerMachine.class,remap=false)
public abstract class Lgc1FormationMixin {
    @Inject(method="onStructureFormed",at=@At("RETURN"))
    private void enhancedcore$lgc1Formed(CallbackInfo ci) {
        var m=(MultiblockControllerMachine)(Object)this;
        if(m.getLevel()!=null && m.isFormed() && Lgc1Site.ID.equals(m.getDefinition().getId()) &&
                Lgc1Site.matches(m)) {
            ((Lgc1Contacts.Access)(Object)DraconicVolumes.of(m.getLevel())).enhancedcore$lgc1Index().track(m);
            Lgc1Site.track(m);
        }
    }
}
