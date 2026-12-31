package com.gtl.enhancedcore.mixin.ldlib;

import com.gtl.enhancedcore.common.performance.SmallCompoundTag;
import com.lowdragmc.lowdraglib.syncdata.payload.ArrayPayload;
import net.minecraft.nbt.CompoundTag;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** LDLib writes just a type byte and an optional payload per element, even for 1,800-slot buffers. */
@Mixin(value = ArrayPayload.class, remap = false)
public abstract class LargeArrayTagMixin {
    @Redirect(method = "serializeNBT()Lnet/minecraft/nbt/Tag;", at = @At(value = "NEW",
            target = "()Lnet/minecraft/nbt/CompoundTag;"), require = 1, allow = 1)
    private CompoundTag enhancedcore$payloadEnvelope() {
        var array = (ArrayPayload) (Object) this;
        return array.getClass() == ArrayPayload.class && array.getPayload().length >= 64
                ? new SmallCompoundTag() : new CompoundTag();
    }
}
