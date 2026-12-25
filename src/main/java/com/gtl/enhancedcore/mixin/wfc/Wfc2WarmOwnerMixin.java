package com.gtl.enhancedcore.mixin.wfc;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gtl.enhancedcore.common.structure.DraconicVolumes;
import com.gtl.enhancedcore.common.structure.Wfc2Site;
import java.util.*;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
/** WFC2 only: an onLoad may precede the BE's visibility in the client chunk cache.
 * Let native pruning hide it while absent, then recover the same owner if it attaches.
 * Weak entries never hold discarded controller objects, and no chunk is ever loaded. */
@Mixin(value=DraconicVolumes.class,remap=false)
public abstract class Wfc2WarmOwnerMixin {
    @Shadow @Final private Set<MultiblockControllerMachine> clientOwners;
    @Shadow public abstract void track(MultiblockControllerMachine machine);
    @Unique private final Map<MultiblockControllerMachine,Boolean> wfc2$pending=new WeakHashMap<>();
    @Inject(method="pruneDetachedOwners",at=@At("HEAD"),require=1)
    private void wfc2$remember(CallbackInfo ci){
        for(var m:clientOwners)if(Wfc2Site.matches(m)&&!m.getHolder().self().isRemoved()){
            var level=m.getLevel();if(level==null||!level.isClientSide)continue;
            var p=m.getPos();var chunk=level.getChunkSource().getChunkNow(p.getX()>>4,p.getZ()>>4);
            if(chunk==null||chunk.getBlockEntities().get(p)==null)wfc2$pending.put(m,Boolean.TRUE);
        }
    }
    @Inject(method="update",at=@At("HEAD"),require=1)
    private void wfc2$recover(CallbackInfoReturnable<long[]> ci){
        for(var it=wfc2$pending.keySet().iterator();it.hasNext();){
            var m=it.next();if(m==null||m.getLevel()==null||m.getHolder().self().isRemoved()){it.remove();continue;}
            var p=m.getPos();var chunk=m.getLevel().getChunkSource().getChunkNow(p.getX()>>4,p.getZ()>>4);
            if(chunk==null)continue;var be=chunk.getBlockEntities().get(p);if(be==null)continue;
            it.remove();if(be==m.getHolder().self())track(m);
        }
    }
    @Inject(method="untrack",at=@At("HEAD"),require=1)
    private void wfc2$forget(MultiblockControllerMachine m,CallbackInfo ci){wfc2$pending.remove(m);}
}
