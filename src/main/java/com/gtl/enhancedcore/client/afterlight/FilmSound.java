package com.gtl.enhancedcore.client.afterlight;

import com.gtl.enhancedcore.GTLEnhancedcore;
import com.mojang.blaze3d.audio.OggAudioStream;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.Sound;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.AudioStream;
import net.minecraft.client.sounds.SoundBufferLibrary;
import net.minecraft.sounds.SoundSource;

/** Stream from the preloaded mix through Minecraft's normal device, master and music controls. */
final class FilmSound extends SimpleSoundInstance {
    private final byte[] mix;
    volatile long started;

    FilmSound(byte[] mix) {
        super(GTLEnhancedcore.id("afterlight"), SoundSource.MUSIC, 1, 1, SoundInstance.createUnseededRandom(),
                false, 0, Attenuation.NONE, 0, 0, 0, true);
        this.mix = mix;
    }

    @Override
    public CompletableFuture<AudioStream> getStream(SoundBufferLibrary library, Sound sound, boolean loop) {
        try {
            return CompletableFuture.completedFuture(new OggAudioStream(new ByteArrayInputStream(mix)));
        } catch (IOException e) {
            GTLEnhancedcore.LOGGER.warn("Cannot read Afterlight soundtrack", e);
            return CompletableFuture.failedFuture(e);
        }
    }
}
