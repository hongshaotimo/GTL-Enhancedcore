package com.gtl.enhancedcore.mixin.ftbquests;

import dev.ftb.mods.ftblibrary.config.ConfigGroup;
import dev.ftb.mods.ftblibrary.config.Tristate;
import dev.ftb.mods.ftbquests.quest.task.FluidTask;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Preserve the pack's tri-state fluid rules across editing, disk and server sync. */
@Mixin(value = FluidTask.class, remap = false)
public abstract class RelayFluidMixin {
    @Unique private Tristate enhanced$consumeFluid = Tristate.DEFAULT;

    @Inject(method = "consumesResources", at = @At("HEAD"), cancellable = true, require = 1)
    private void enhanced$consume(CallbackInfoReturnable<Boolean> cir) {
        var task = (FluidTask) (Object) this;
        cir.setReturnValue(enhanced$consumeFluid.get(task.getQuest().getChapter().consumeItems()));
    }

    @Inject(method = "readData", at = @At("TAIL"), require = 1)
    private void enhanced$read(CompoundTag tag, CallbackInfo ci) {
        enhanced$consumeFluid = switch (tag.getString("consume_fluid")) {
            case "TRUE" -> Tristate.TRUE;
            case "FALSE" -> Tristate.FALSE;
            default -> Tristate.DEFAULT;
        };
    }

    @Inject(method = "writeData", at = @At("TAIL"), require = 1)
    private void enhanced$write(CompoundTag tag, CallbackInfo ci) {
        tag.putString("consume_fluid", enhanced$consumeFluid.name());
    }

    @Inject(method = "readNetData", at = @At("TAIL"), require = 1)
    private void enhanced$readNet(FriendlyByteBuf buf, CallbackInfo ci) {
        enhanced$consumeFluid = buf.readEnum(Tristate.class);
    }

    @Inject(method = "writeNetData", at = @At("TAIL"), require = 1)
    private void enhanced$writeNet(FriendlyByteBuf buf, CallbackInfo ci) {
        buf.writeEnum(enhanced$consumeFluid);
    }

    @Inject(method = "fillConfigGroup", at = @At("TAIL"), require = 1)
    private void enhanced$config(ConfigGroup group, CallbackInfo ci) {
        group.addEnum("consume_fluid", enhanced$consumeFluid, v -> enhanced$consumeFluid = v, Tristate.NAME_MAP);
    }
}
