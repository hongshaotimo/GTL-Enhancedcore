package com.gtl.enhancedcore.mixin.client;

import com.gregtechceu.gtceu.api.blockentity.MetaMachineBlockEntity;
import com.gtl.enhancedcore.client.machineaudio.MachineAudio;
import net.minecraft.client.multiplayer.ClientLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Observe block entities once, including controllers whose onLoad omits super. */
@Mixin(value = MetaMachineBlockEntity.class, remap = false)
public abstract class MachineAudioMixin {
    @Inject(method = {"clearRemoved", "m_6339_"}, at = @At("TAIL"), require = 1, allow = 1)
    private void enhanced$startListening(CallbackInfo ci) {
        var entity = (MetaMachineBlockEntity) (Object) this;
        if (entity.getLevel() instanceof ClientLevel level) MachineAudio.attach(level, entity.getMetaMachine());
    }

    @Inject(method = {"setRemoved", "m_7651_"}, at = @At("HEAD"), require = 1, allow = 1)
    private void enhanced$stopListening(CallbackInfo ci) {
        var entity = (MetaMachineBlockEntity) (Object) this;
        if (entity.getLevel() instanceof ClientLevel level) MachineAudio.detach(level, entity.getMetaMachine());
    }
}
