package com.gtl.enhancedcore.mixin.mc;

import com.gtl.enhancedcore.common.structure.DraconicVolumes;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(Level.class)
public abstract class DraconicVolumeLevelMixin implements DraconicVolumes.Access {
    @Unique private final DraconicVolumes enhancedcore$volumes = new DraconicVolumes();

    @Override
    public DraconicVolumes enhancedcore$draconicVolumes() { return enhancedcore$volumes; }
}
