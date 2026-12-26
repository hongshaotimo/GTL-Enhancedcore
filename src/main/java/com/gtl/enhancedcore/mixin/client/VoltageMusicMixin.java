package com.gtl.enhancedcore.mixin.client;

import com.gtl.enhancedcore.client.afterlight.Afterlight;
import com.gtl.enhancedcore.client.music.VoltageMusic;
import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.client.Minecraft;
import net.minecraft.client.sounds.MusicManager;
import net.minecraft.core.Holder;
import net.minecraft.sounds.Music;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MusicManager.class)
abstract class VoltageMusicMixin {
    @Shadow private int nextSongDelay;
    @Unique private final VoltageMusic enhancedcore$playlist = new VoltageMusic();
    @Unique private Music enhancedcore$timing;
    @Unique private boolean enhancedcore$inWorld;

    @Inject(method = "tick", at = @At("HEAD"), cancellable = true, require = 1)
    private void enhancedcore$pauseForFilm(CallbackInfo ci) {
        if (Afterlight.showing()) ci.cancel();
    }

    // Keep vanilla's single channel and end-of-track detection. A scene change must not
    // interrupt the voltage track just because its ID differs from menu or boss music.
    @ModifyVariable(method = "tick", at = @At("STORE"), ordinal = 0, require = 1, allow = 1)
    private Music enhancedcore$musicTiming(Music scene) {
        Minecraft mc = Minecraft.getInstance();
        boolean inWorld = mc.player != null && mc.level != null;
        if (enhancedcore$timing == null || inWorld != enhancedcore$inWorld) {
            enhancedcore$inWorld = inWorld;
            nextSongDelay = ThreadLocalRandom.current().nextInt(15 * 20, 30 * 20 + 1);
            enhancedcore$timing = new Music(Holder.direct(SoundEvents.EMPTY), 60 * 20, 180 * 20, false);
        }
        return enhancedcore$timing;
    }

    // Resolve quest progress only when MusicManager actually starts the next song.
    @ModifyArg(method = "startPlaying", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/resources/sounds/SimpleSoundInstance;forMusic(Lnet/minecraft/sounds/SoundEvent;)Lnet/minecraft/client/resources/sounds/SimpleSoundInstance;"),
            index = 0, require = 1, allow = 1)
    private SoundEvent enhancedcore$selectMusic(SoundEvent event) {
        return enhancedcore$playlist.select();
    }
}
