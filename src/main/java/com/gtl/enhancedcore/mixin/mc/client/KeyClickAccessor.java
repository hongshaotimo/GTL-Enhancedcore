package com.gtl.enhancedcore.mixin.mc.client;

import net.minecraft.client.KeyMapping;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(KeyMapping.class)
public interface KeyClickAccessor {
    @Accessor("clickCount") int enhancedcore$pendingClicks();
    @Accessor("clickCount") void enhancedcore$pendingClicks(int count);
}
