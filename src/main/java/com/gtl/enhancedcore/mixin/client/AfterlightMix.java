package com.gtl.enhancedcore.mixin.client;

import com.gtl.enhancedcore.client.afterlight.Afterlight;
import java.util.Map;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.ChannelAccess;
import net.minecraft.client.sounds.SoundEngine;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Fade live channels without changing Options, the listener gain or the position of looping sounds. */
@Mixin(SoundEngine.class)
abstract class AfterlightMix {
    @Shadow @Final private Map<SoundInstance, ChannelAccess.ChannelHandle> instanceToChannel;
    @Shadow private float calculateVolume(SoundInstance instance) { throw new AssertionError(); }
    @Unique private boolean enhancedcore$restoreMix;

    @Inject(method = "tick", at = @At("TAIL"))
    private void enhancedcore$afterlightMix(boolean paused, CallbackInfo ci) {
        boolean active = Afterlight.showing();
        if (!active && !enhancedcore$restoreMix) return;
        enhancedcore$restoreMix = active;
        for (var entry : instanceToChannel.entrySet()) {
            SoundInstance sound = entry.getKey();
            float gain = calculateVolume(sound) * Afterlight.gain(sound);
            entry.getValue().execute(channel -> channel.setVolume(gain));
        }
    }
}
