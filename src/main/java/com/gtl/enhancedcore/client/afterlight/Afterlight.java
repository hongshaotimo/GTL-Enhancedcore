package com.gtl.enhancedcore.client.afterlight;

import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.client.afterlight.stage.AfterlightStage;
import com.gtl.enhancedcore.client.renderer.AfterlightModels;
import com.gtl.enhancedcore.common.structure.ThroneNet;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundSource;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.client.event.sound.PlaySoundEvent;
import net.minecraftforge.client.event.sound.PlayStreamingSourceEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;

/** Only a server-confirmed pickup opens a screen. A nearby ticking altar may warm the first frames. */
@Mod.EventBusSubscriber(modid = GTLEnhancedcore.MOD_ID, value = Dist.CLIENT)
public final class Afterlight {
    private static final long KEEP_READY = 30_000_000_000L;
    private static final long DURATION = 1_000_000_000L * FilmDecoder.FRAMES / FilmDecoder.FPS;
    private static Afterlight pending;
    private static volatile Cinema playing;
    private static UUID lastReward;
    private static long retryAfter;

    private final ClientLevel level;
    private final FilmSpool spool = new FilmSpool();
    private final AfterlightStage stage = new AfterlightStage();
    private FilmSurface surface;
    private int displayed = -1, retainedShot = -1;
    private long lastRequest, pickedUp;

    private Afterlight(ClientLevel level) { this.level = level; }

    public static void prepare(BlockPos controller) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || mc.player.isSpectator() ||
                !controller.closerToCenterThan(mc.player.position(), 72) || playing != null) return;
        long now = System.nanoTime();
        if (retryAfter != 0 && now - retryAfter < 0) return;
        if (pending == null) pending = new Afterlight(mc.level);
        pending.lastRequest = now;
    }

    public static void play(ThroneNet.Screening message) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || !mc.player.isAlive() || mc.player.isSpectator() ||
                !mc.level.dimension().location().equals(message.level()) || message.reward().equals(lastReward)) return;
        lastReward = message.reward();
        if (playing != null) return;
        if (pending != null && pending.level != mc.level) pending.release();
        if (pending == null) pending = new Afterlight(mc.level);
        pending.pickedUp = pending.lastRequest = System.nanoTime();
    }

    private boolean valid(Minecraft mc) {
        return mc.level == level && mc.player != null && mc.player.isAlive() && !mc.player.isSpectator();
    }

    private void release() {
        if (pending == this) pending = null;
        spool.close();
        try {
            stage.close();
        } finally {
            if (surface != null) {
                surface.close();
                surface = null;
            }
        }
    }

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        long now = System.nanoTime();
        if (playing != null && !playing.film.valid(mc)) playing.finish();
        Afterlight film = pending;
        if (film == null) return;
        if (film.spool.failed() || !film.valid(mc) || now - film.lastRequest > KEEP_READY) {
            if (film.spool.failed()) retryAfter = now + KEEP_READY;
            film.release();
            return;
        }
        // Give the vanilla pickup particle and sound their attack. Never interrupt a live server menu.
        if (film.pickedUp == 0 || now - film.pickedUp < 100_000_000L || film.surface == null ||
                mc.screen != null || mc.getOverlay() != null) return;
        try {
            Cinema screen = new Cinema(film);
            mc.setScreen(screen);
            if (mc.screen != screen) film.release();
        } catch (RuntimeException | LinkageError ex) {
            GTLEnhancedcore.LOGGER.warn("Unable to open Afterlight. The reward is unaffected.", ex);
            if (playing != null) playing.finish();
            else film.release();
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void render(TickEvent.RenderTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.getOverlay() != null) return;
        try {
            Afterlight film = pending;
            if (film != null && film.surface == null && film.valid(mc) && film.spool.ready()) {
                film.surface = new FilmSurface();
                try (var first = film.spool.take(0)) { film.surface.upload(first); }
            }
            if (playing != null && mc.screen == playing) playing.draw(System.nanoTime());
        } catch (RuntimeException | LinkageError e) {
            GTLEnhancedcore.LOGGER.warn("Afterlight display unavailable. Returning control to the player.", e);
            retryAfter = System.nanoTime() + KEEP_READY;
            if (pending != null) pending.release();
            if (playing != null) playing.finish();
        }
    }

    @SubscribeEvent
    public static void leave(ClientPlayerNetworkEvent.LoggingOut event) {
        if (pending != null) pending.release();
        if (playing != null) playing.finish();
        lastReward = null;
        retryAfter = 0;
    }

    @SubscribeEvent
    public static void hideHud(RenderGuiEvent.Pre event) {
        if (playing != null) event.setCanceled(true);
    }

    @SubscribeEvent
    public static void streaming(PlayStreamingSourceEvent event) {
        if (event.getSound() instanceof FilmSound track) track.started = System.nanoTime();
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void quiet(PlaySoundEvent event) {
        Cinema current = playing;
        if (current != null && !(event.getSound() instanceof FilmSound) && current.world <= 0)
            event.setSound(null);
    }

    public static boolean showing() { return playing != null; }

    public static boolean coversWorld() {
        Cinema current = playing;
        return current != null && current.opaque && current.skip == 0 &&
                Minecraft.getInstance().screen == current && Minecraft.getInstance().getOverlay() == null;
    }

    public static float gain(SoundInstance sound) {
        Cinema current = playing;
        return current == null ? 1 : sound instanceof FilmSound ? current.music : current.world;
    }

    private static float ease(float v) {
        float t = Math.max(0, Math.min(1, v));
        return t * t * (3 - 2 * t);
    }

    private static final class Cinema extends Screen {
        private final Afterlight film;
        private final FilmSound track;
        private long start, skip, lastFrame;
        private int previousCursor;
        private boolean waiting, opaque, returnToAltar;
        private volatile float world = 1, music = 1;

        private Cinema(Afterlight film) {
            super(Component.empty());
            this.film = film;
            track = new FilmSound(film.spool.soundtrack());
        }

        @Override
        protected void init() {
            if (playing == this) return;
            returnToAltar = AfterlightModels.altarVisible();
            pending = null;
            playing = this;
            long window = minecraft.getWindow().getWindow();
            previousCursor = GLFW.glfwGetInputMode(window, GLFW.GLFW_CURSOR);
            GLFW.glfwSetInputMode(window, GLFW.GLFW_CURSOR, GLFW.GLFW_CURSOR_HIDDEN);
            start = lastFrame = System.nanoTime();
            if (minecraft.options.getSoundSourceVolume(SoundSource.MASTER) > 0 &&
                    minecraft.options.getSoundSourceVolume(SoundSource.MUSIC) > 0) {
                waiting = true;
                minecraft.getSoundManager().play(track);
            }
        }

        @Override public boolean isPauseScreen() { return true; }

        @Override
        public void onClose() {
            if (skip == 0) skip = System.nanoTime();
        }

        private void draw(long now) {
            if (!film.valid(minecraft) || film.spool.failed()) { finish(); return; }
            if (waiting) {
                if (track.started != 0) {
                    start = track.started;
                    waiting = false;
                } else if (now - start > 250_000_000L) waiting = false;
            }
            long elapsed = waiting ? 0 : Math.max(0, now - start);
            float intro = Math.min(1, elapsed / 930_000_000f);
            float returnToWorld = ease((elapsed - DURATION) / 850_000_000f);
            float light = 1;
            if (skip != 0) {
                float t = (now - skip) / 1_000_000_000f;
                light = 1 - ease(t / .30f);
                returnToWorld = Math.max(returnToWorld, ease((t - .25f) / .44f));
                music = 1 - ease(t / .38f);
            }
            if (returnToWorld >= 1) { finish(); return; }
            // Keep a live image until the dissolve finishes. Warm the world before it becomes visible again.
            opaque = intro >= 1 && elapsed < DURATION - 300_000_000L;
            if (returnToAltar)
                AfterlightModels.rememberAltar(skip != 0 || elapsed >= DURATION - 5_000_000_000L);
            world = Math.max(1 - ease(intro * 1.3f), returnToWorld);
            int wanted = (int) Math.min(FilmDecoder.FRAMES - 1L, elapsed * FilmDecoder.FPS / 1_000_000_000L);
            // The live segment carries one backup image per shot, not a video frame every 33 ms.
            // Advance the same clock through both media, including escape dissolves.
            boolean live = wanted >= AfterlightStage.FIRST && wanted < AfterlightStage.END;
            var target = minecraft.getMainRenderTarget();
            if (live) lastFrame = now;
            if (wanted >= AfterlightStage.FIRST) {
                int retain = live ? FilmDecoder.shotStart(wanted) : AfterlightStage.END;
                if (film.retainedShot != retain) {
                    film.spool.discardBefore(retain);
                    film.retainedShot = retain;
                    lastFrame = now;
                }
            }
            if (film.stage.draw(wanted, target.viewWidth, target.viewHeight, light, 1 - returnToWorld)) {
                film.displayed = wanted;
                return;
            }
            if (film.surface.frame() < (live ? film.retainedShot : wanted)) {
                try (var next = film.spool.take(wanted)) {
                    if (next != null) {
                        film.surface.upload(next);
                        lastFrame = now;
                    } else if (now - lastFrame > 2_500_000_000L) {
                        finish();
                        return;
                    }
                }
            }
            // On unsupported hardware or late uploads show the matching authored still,
            // never a blank screen or a spinning world waiting for the next model.
            film.surface.draw(target.viewWidth, target.viewHeight, intro, 1 - returnToWorld, light);
            film.displayed = live ? wanted : film.surface.frame();
        }

        private void finish() {
            if (minecraft.screen == this) minecraft.setScreen(null);
            else if (playing == this) removed();
        }

        @Override
        public void removed() {
            if (playing != this) return;
            playing = null;
            try {
                minecraft.getSoundManager().stop(track);
            } finally {
                GLFW.glfwSetInputMode(minecraft.getWindow().getWindow(), GLFW.GLFW_CURSOR, previousCursor);
                film.release();
            }
        }
    }
}
