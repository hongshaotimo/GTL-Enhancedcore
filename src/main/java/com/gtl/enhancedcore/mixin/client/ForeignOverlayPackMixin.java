package com.gtl.enhancedcore.mixin.client;

import com.gtl.enhancedcore.common.config.MachineOverrideConfig;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.IoSupplier;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.resource.PathPackResources;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import java.io.InputStream;
import java.util.Set;

/** The optional front graphics for create_aggregation are shipped in the foreign asset
 * namespace. Suppress only those six resources from OUR mod pack when structure replacement
 * is off, for both direct lookup and directory enumeration. Never filter a user's pack. */
@Mixin(value=PathPackResources.class,remap=false)
public abstract class ForeignOverlayPackMixin {
    @Unique private static final String enhancedcore$prefix="textures/block/multiblock/create_aggregation/";
    @Unique private static final Set<String> enhancedcore$fronts=Set.of(
        "overlay_front.png","overlay_front_active.png","overlay_front_active_emissive.png",
        "overlay_front_emissive.png","overlay_front_paused.png","overlay_front_paused_emissive.png");
    @Unique private static boolean enhancedcore$foreignFront(ResourceLocation id){
        String path=id.getPath();return id.getNamespace().equals("gtceu")&&path.startsWith(enhancedcore$prefix)
                &&enhancedcore$fronts.contains(path.substring(enhancedcore$prefix.length()));
    }
    @Unique private boolean enhancedcore$ownPackDisabled(){
        if(MachineOverrideConfig.current().replaceOriginalStructures())return false;
        var l=ModList.get();if(l==null)return false;
        var f=l.getModFileById("gtl_enhancedcore");if(f==null)return false;
        return ((PathPackResources)(Object)this).getSource().equals(f.getFile().getFilePath());
    }
    @Inject(method={"getResource","m_214146_"},at=@At("HEAD"),cancellable=true,require=1)
    private void enhancedcore$nativeOverlayLookup(PackType type,ResourceLocation id,CallbackInfoReturnable<IoSupplier<InputStream>> ci){
        if(type==PackType.CLIENT_RESOURCES&&enhancedcore$foreignFront(id)&&enhancedcore$ownPackDisabled())ci.setReturnValue(null);
    }
    @ModifyVariable(method={"listResources","m_8031_"},at=@At("HEAD"),argsOnly=true,require=1)
    private PackResources.ResourceOutput enhancedcore$nativeOverlayList(PackResources.ResourceOutput old){
        if(!enhancedcore$ownPackDisabled())return old;
        return (id,supplier)->{if(!enhancedcore$foreignFront(id))old.accept(id,supplier);};
    }
}
