package com.gtl.enhancedcore.client.sky;

import com.gtl.enhancedcore.GTLEnhancedcore;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.LightLayer;
import org.joml.Vector3f;

import java.util.Locale;

/** One transient, attached to the world-space bearing, never to the player's head rotation. */
final class SkyAcoustics {
    private final SkyCues clock = new SkyCues();
    private Echo current;
    private ClientLevel world;
    private boolean audition, ready, muted, failed;
    private int missed;

    private void silence() {
        if (current == null) return;
        Minecraft.getInstance().getSoundManager().stop(current);
        current = null;
    }

    void clear() {
        silence();
        clock.reset();
        world = null;
        missed = 0;
        ready = audition = failed = false;
    }

    void cut() {
        silence();
        clock.reset();
        muted = audition = false;
        ready = true;
    }

    void director(boolean enable) {
        muted = !enable;
        audition = ready && enable;
        if (muted) silence();
    }

    void skipped() {
        if (++missed == 3) {
            silence();
            clock.reset();
            ready = audition = false;
        }
    }

    void frame(Minecraft mc, ClientLevel level, Camera camera, VaultFrame frame, int volume) {
        if (failed) return;
        try {
            if (world != null && level != world) clear();
            missed = 0;
            world = level;
            var show = frame.show();
            var kind = show.kind();
            var track = SkyCues.select(kind, frame.stage(), frame.ceremony());
            float phase = kind == SkyCalendar.Kind.NONE ? frame.ceremony() : show.phase();
            var cue = clock.advance(track, phase, audition && !muted);
            ready = audition = false;
            if (cue == null || muted || volume == 0 || mc.player == null || mc.isPaused()) return;
            // A muted game still advances the clock. Never queue a delayed effect on unmute.
            if (mc.options.getSoundSourceVolume(SoundSource.MASTER) <= 0
                    || mc.options.getSoundSourceVolume(SoundSource.AMBIENT) <= 0) return;
            if ((kind.nightOnly() && frame.sun().y > -.035f) || (kind.solar() && frame.sun().y < .05f)) return;
            if (kind != SkyCalendar.Kind.NONE && show.strength() < .45f) return;
            BlockPos pos = camera.getBlockPosition();
            if (!level.hasChunkAt(pos)) return;
            int light = level.getBrightness(LightLayer.SKY, pos);
            if (light < 3) return;
            float exposure = level.canSeeSky(pos) ? 1 : .26f * light / 15f;
            float gain = cue.gain() * exposure * volume * .01f * (1f - .87f * frame.rain());
            if (gain < .018f) return;
            Vector3f direction = frame.bearing();
            if (!direction.isFinite() || direction.y < -.04f) return;
            Echo echo = new Echo(level, camera, direction, cue, gain);
            if (mc.getSoundManager().getSoundEvent(echo.getLocation()) == null) return;
            silence();
            current = echo;
            mc.getSoundManager().play(echo);
        } catch (RuntimeException ex) {
            failed = true;
            LogUtils.getLogger().warn("Sky audio suspended until the next reload", ex);
        }
    }

    private static final class Echo extends AbstractTickableSoundInstance {
        private final ClientLevel owner;
        private final Vector3f offset;

        Echo(ClientLevel level, Camera camera, Vector3f direction, SkyCues.Cue cue, float gain) {
            super(SoundEvent.createVariableRangeEvent(GTLEnhancedcore.id("sky_" +
                    cue.voice().name().toLowerCase(Locale.ROOT))), SoundSource.AMBIENT, SoundInstance.createUnseededRandom());
            owner = level;
            offset = direction.mul(12);
            attenuation = Attenuation.NONE;
            volume = gain;
            pitch = cue.speed();
            locate(camera);
        }

        private void locate(Camera camera) {
            var eye = camera.getPosition();
            x = eye.x + offset.x;
            y = eye.y + offset.y;
            z = eye.z + offset.z;
        }

        @Override public void tick() {
            var mc = Minecraft.getInstance();
            if (mc.level != owner || mc.player == null || !mc.player.isAlive()) stop();
            else locate(mc.gameRenderer.getMainCamera());
        }
    }
}
