package com.gtl.enhancedcore.client.sky;

import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.client.renderer.MachineShaders;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.logging.LogUtils;
import net.minecraft.Util;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.FogType;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RegisterClientCommandsEvent;
import net.minecraftforge.client.event.RegisterClientReloadListenersEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.event.GameShuttingDownEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;

import java.util.concurrent.CompletableFuture;

/** One celestial scene per client, driven by the clock and read-only team data. */
@Mod.EventBusSubscriber(modid = GTLEnhancedcore.MOD_ID, value = Dist.CLIENT)
public final class CivilSky {
    private static final SkyChronicle HISTORY = new SkyChronicle();
    private static final SkyAcoustics SOUNDS = new SkyAcoustics();
    private static Firmament renderer;
    // Fog and the light texture are prepared before the next sky. Only publish a complete
    // native frame, never the back of a shader pass, a past world or a failed upload.
    private static ClientLevel illuminated;
    private static final Vector4f PACK_DARK = new Vector4f().zero();
    private static final Vector4f PACK_FLUX = new Vector4f().zero(), PACK_AXIS = new Vector4f().zero();
    private static CompletableFuture<VaultAssets> preparing;
    private static int requested = -1, sample;
    private static boolean fault;
    private static long frames, sampled = -1000;
    private static final String PREFIX = "config.gtl_enhancedcore.sky.";
    private CivilSky() {}

    @Mod.EventBusSubscriber(modid = GTLEnhancedcore.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
    public static final class Reload {
        @SubscribeEvent
        public static void changed(net.minecraftforge.fml.event.config.ModConfigEvent.Reloading event) {
            if (event.getConfig().getSpec() == com.gtl.enhancedcore.common.config.GTLConfig.COMMON_SPEC)
                Minecraft.getInstance().execute(SkyOptions::load);
        }

        @SubscribeEvent
        public static void register(RegisterClientReloadListenersEvent e) {
            e.registerReloadListener((ResourceManagerReloadListener) manager -> release());
        }
    }

    private static boolean supported(ClientLevel level) {
        if (level == null) return false;
        var id = level.dimension().location();
        return level.dimension() == Level.OVERWORLD
                || (id.getNamespace().equals(GTLEnhancedcore.MOD_ID) && id.getPath().startsWith("personal_plot/"));
    }

    private static boolean enabled(ClientLevel level) {
        return !fault && SkyOptions.active().enabled() && supported(level);
    }

    private static void release() {
        if (!RenderSystem.isOnRenderThread()) {
            RenderSystem.recordRenderCall(CivilSky::release);
            return;
        }
        illuminated = null;
        SOUNDS.clear();
        if (renderer != null) {
            renderer.close();
            renderer = null;
        }
        preparing = null;
        requested = -1;
        sample = 0;
        fault = false;
    }

    /** Temporary presentation gate. The director cannot raise the player's sound levels. */
    public static void directorAudio(boolean enabled) { SOUNDS.director(enabled); }

    public static void settingsChanged() {
        illuminated = null;
        SOUNDS.clear();
        HISTORY.reset();
        if (!SkyOptions.active().enabled() || requested != SkyOptions.active().quality() || fault) release();
    }

    @SubscribeEvent
    public static void leave(ClientPlayerNetworkEvent.LoggingOut event) {
        HISTORY.reset();
        release();
        sampled = frames - 1000;
    }

    @SubscribeEvent
    public static void shutdown(GameShuttingDownEvent event) {
        release();
    }

    private static final ResourceLocation SUN = GTLEnhancedcore.id("textures/firmament/dawn.png");
    private static final ResourceLocation MOON = GTLEnhancedcore.id("textures/firmament/tides.png");
    public static ResourceLocation disc(ResourceLocation original) {
        if (sample == 0 || !original.getNamespace().equals("minecraft")) return original;
        return switch (original.getPath()) {
            case "textures/environment/sun.png" -> SUN;
            case "textures/environment/moon_phases.png" -> MOON;
            default -> original;
        };
    }

    public static boolean replacesClouds() {
        return sample != 0 && !MachineShaders.shaderPack() && enabled(Minecraft.getInstance().level);
    }
    // Align the terrain's far colour with the lower sky when the observer is far above the
    // loaded chunks. Do not change the distance, fluid fog, status effects or a pack's lighting.
    @SubscribeEvent
    public static void distantFog(ViewportEvent.ComputeFogColor event) {
        if (renderer == null || MachineShaders.shaderPack()) return;
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        Camera camera = event.getCamera();
        if (!enabled(level) || camera.getFluidInCamera() != FogType.NONE) return;
        if (camera.getEntity() instanceof LivingEntity viewer
                && (viewer.hasEffect(MobEffects.BLINDNESS) || viewer.hasEffect(MobEffects.DARKNESS))) return;
        var pos = camera.getPosition();
        if (level.effects().isFoggyAt((int) Math.floor(pos.x), (int) Math.floor(pos.z))
                || mc.gui.getBossOverlay().shouldCreateWorldFog()) return;
        double height = pos.y - level.getLevelData().getHorizonHeight(level);
        float ramp = (float) Math.clamp((height - 32.) / (36. + 5. * mc.options.getEffectiveRenderDistance()), 0., 1.);
        if (ramp == 0 && illuminated != level) return;
        float night = Math.clamp(((float) -Math.cos(level.getSunAngle((float) event.getPartialTick())) - .05f) * 4, 0f, 1f);
        float weight = ramp * ramp * (3 - 2 * ramp) * night;
        event.setRed(Math.max(event.getRed(), .087f * weight));
        event.setGreen(Math.max(event.getGreen(), .136f * weight));
        event.setBlue(Math.max(event.getBlue(), .227f * weight));
        if (illuminated != level || !SkyOptions.active().resonance()) return;
        SkyResponse light = renderer.response;
        // Only the far fog changes. A gradual falloff across the compass matches the
        // sky bank while keeping the silhouette visible from the opposite direction.
        float towards = Math.max(0, camera.getLookVector().dot(light.axis));
        float amount = (.081f+.21f*towards*towards)*(1-.63f*light.totality);
        float grey = light.shade;
        event.setRed(Math.min(1f, event.getRed()*(1-.72f*grey)+amount*light.flux.x));
        event.setGreen(Math.min(1f, event.getGreen()*(1-.66f*grey)+amount*light.flux.y));
        event.setBlue(Math.min(1f, event.getBlue()*(1-.53f*grey)+amount*light.flux.z));
    }

    /** Called only for vanilla's 16x16 client light texture. Never changes a light level in the world. */
    public static void lightColour(ClientLevel level, int block, int sky, Vector3f colour) {
        if (illuminated == null || illuminated != level || sky == 0 || block >= 15) return;
        if (MachineShaders.shaderPack() || MachineShaders.shadow()) return;
        renderer.response.colour(block, sky, colour);
    }

    // Called from the specific deferred program, not from a guessed texture unit.
    /** Describe an inactive shader bridge without forcing a costly pack reload on Apply. */
    public static String packNotice() {
        if (!MachineShaders.shaderPack()) return null;
        if (SkyOptions.active().enabled() && !SkyCompatibility.allowPack()) return "sky.protected";
        return supported(Minecraft.getInstance().level) && frames - sampled > 2 ? "sky.page.reload_pack" : null;
    }

    // Oculus samples these alongside the existing sky texture, before AFTER_LEVEL.
    // Its uniform cache copies the values. Empty/failed/skipped frames always read zero.
    public static Vector4f packFlux() { return sample == 0 ? PACK_DARK : PACK_FLUX; }
    public static Vector4f packAxis() { return sample == 0 ? PACK_DARK : PACK_AXIS; }

    public static int sample() {
        if (!SkyCompatibility.allowPack()) return 0;
        sampled = frames;
        return sample;
    }

    @SubscribeEvent
    public static void finish(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_LEVEL || MachineShaders.shadow()) return;
        frames++;
        if (sample == 0) {
            illuminated = null;
            SOUNDS.skipped();
        }
        sample = 0;
        if (requested != -1 && !supported(Minecraft.getInstance().level)) release();
    }

    private static final class Pack {
        static float tilt() {
            var pipeline = net.irisshaders.iris.Iris.getPipelineManager().getPipelineNullable();
            return pipeline == null ? 0f : (float) Math.toRadians(pipeline.getSunPathRotation());
        }
    }

    public static boolean draw(Matrix4f basis, Matrix4f projection, float partial, Camera camera) {
        if (MachineShaders.shadow()) return false;
        sample = 0;
        illuminated = null;
        var mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (!enabled(level)) return false;
        boolean pack = MachineShaders.shaderPack();
        if (pack && !SkyCompatibility.allowPack()) {
            if (requested != -1) release();
            return false;
        }
        if (pack && frames - sampled > 2) return false;
        int w = mc.getMainRenderTarget().width, h = mc.getMainRenderTarget().height;
        if (w <= 0 || h <= 0) return false;
        SkyOptions opts = SkyOptions.active();
        try {
            if (requested != opts.quality()) {
                release();
                int lod = requested = opts.quality();
                var manager = mc.getResourceManager();
                preparing = CompletableFuture.supplyAsync(
                        ()
                                -> VaultAssets.prepare(
                                        path -> manager.open(GTLEnhancedcore.id("shaders/firmament/" + path)), lod),
                        Util.backgroundExecutor());
            }
            if (preparing != null && !preparing.isDone()) return false;
            if (renderer == null) renderer = new Firmament(requested);
            long ticks = level.getGameTime();
            float angle = level.getSunAngle(partial);
            float tilt = pack ? Pack.tilt() : 0;
            float altitude = (float) Math.cos(angle);
            Vector3f sun = new Vector3f(
                    (float) -Math.sin(angle), altitude * (float) Math.cos(tilt), -altitude * (float) Math.sin(tilt));
            Matrix4f clip = VaultFrame.directions(projection, basis);
            float[] color = RenderSystem.getShaderFogColor();
            var pos = camera.getPosition();
            var observer = new VaultFrame.Observer(pos.x, pos.y - level.getLevelData().getHorizonHeight(level),
                    pos.z, 16f * mc.options.getEffectiveRenderDistance());
            float light = Math.clamp((altitude + .17f) * 2.9f, 0f, 1f);
            int stage = HISTORY.stage(ticks, opts);
            float ceremony = HISTORY.progress(ticks, partial);
            var show = HISTORY.activity(level, ticks, partial, stage, opts);
            stage = Math.max(stage, show.kind().stage);
            float flash = level.getSkyFlashTime() > 0 ? .66f : 0f;
            VaultFrame frame = new VaultFrame(clip, sun, new Vector3f(color[0], color[1], color[2]),
                    (ticks + (double) partial) / 20., level.getRainLevel(partial), level.getThunderLevel(partial),
                    observer, stage, requested, SkyOptions.visibleLayers(), opts.clouds(),
                    pack, ceremony, level.getMoonPhase(), light * light * (3 - 2 * light), flash, show,
                    HISTORY.path(ticks, stage), HISTORY.portFade(ticks, partial));
            renderer.render(frame, preparing != null ? preparing.join() : null, w, h);
            preparing = null;
            sample = renderer.texture();
            SkyResponse response = renderer.response;
            if (pack) {
                float gain = (1-response.totality)*(1+2.6f*frame.daylight());
                PACK_FLUX.set(response.flux, response.shade).mul(gain,gain,gain,1);
                PACK_AXIS.set(response.axis, response.power);
            } else if (sample != 0 && response.power > .0001f) illuminated = level;
            SOUNDS.frame(mc, level, camera, frame, opts.gain());
            return !pack;
        } catch (RuntimeException ex) {
            release();
            fault = true;
            LogUtils.getLogger().error("Civilization sky suspended until the next resource reload", ex);
            return false;
        }
    }

    @SubscribeEvent
    public static void commands(RegisterClientCommandsEvent event) {
        var builder = Commands.literal("gtlsky").executes(c -> watch(10, false));
        builder.then(Commands.literal("auto").executes(c -> watch(-1, false)));
        builder.then(Commands.argument("stage", IntegerArgumentType.integer(0, 10))
                        .executes(c -> watch(IntegerArgumentType.getInteger(c, "stage"), false)));
        builder.then(Commands.literal("replay").then(Commands.argument("stage", IntegerArgumentType.integer(1, 10))
                        .executes(c -> watch(IntegerArgumentType.getInteger(c, "stage"), true))));
        var preview = Commands.literal("event");
        for (var kind : SkyCalendar.Kind.values()) {
            if (kind == SkyCalendar.Kind.NONE) continue;
            preview.then(Commands.literal(kind.id).executes(c -> watchEvent(kind, 0, 0))
                    .then(Commands.argument("percent", IntegerArgumentType.integer(1, 99))
                            .executes(c -> watchEvent(kind, IntegerArgumentType.getInteger(c, "percent"), 0))
                            .then(Commands.argument("palette", IntegerArgumentType.integer(0, 3))
                                    .executes(c -> watchEvent(kind, IntegerArgumentType.getInteger(c, "percent"),
                                            IntegerArgumentType.getInteger(c, "palette"))))));
        }
        builder.then(preview);
        var branch = Commands.literal("branch");
        for (var path : SkyLineage.values()) {
            if (path == SkyLineage.COMMON) continue;
            branch.then(Commands.literal(path.id).executes(c -> exhibit(path, 10))
                    .then(Commands.argument("level", IntegerArgumentType.integer(VaultFrame.PORT, VaultFrame.GATE))
                            .executes(c -> exhibit(path, IntegerArgumentType.getInteger(c, "level")))));
        }
        builder.then(branch);
        event.getDispatcher().register(builder);
    }

    private static boolean unavailable(Minecraft mc) {
        if (mc.player == null || mc.level == null) return true;
        String error = !SkyOptions.active().enabled()                         ? "disabled"
                : !supported(mc.level)                                             ? "not_here"
                : MachineShaders.shaderPack() && !SkyCompatibility.allowPack()   ? "protected"
                : (fault || (MachineShaders.shaderPack() && frames - sampled > 2)) ? "unavailable"
                                                                                   : null;
        if (error != null) mc.player.displayClientMessage(Component.translatable(PREFIX + error), true);
        return error != null;
    }

    private static VaultFrame.Observer site(Minecraft mc) {
        var pos = mc.gameRenderer.getMainCamera().getPosition();
        return new VaultFrame.Observer(pos.x, pos.y - mc.level.getLevelData().getHorizonHeight(mc.level), pos.z,
                16f * mc.options.getEffectiveRenderDistance());
    }

    private static int watchEvent(SkyCalendar.Kind kind, int percent, int palette) {
        var mc = Minecraft.getInstance();
        if (unavailable(mc)) return 0;
        long ticks = mc.level.getGameTime();
        SOUNDS.cut();
        HISTORY.preview(kind, percent, ticks, palette);
        var current = HISTORY.activity(mc.level, ticks, 0, kind.stage, SkyOptions.active());
        String heading = current.bearing(site(mc));
        String key = kind.nightOnly() && kind != SkyCalendar.Kind.CONJUNCTION ? "at_night" : "preview";
        mc.player.displayClientMessage(Component.translatable(PREFIX + key,
                Component.translatable(PREFIX + "event." + kind.id),
                Component.translatable(PREFIX + "heading." + heading)), true);
        return 1;
    }

    private static int exhibit(SkyLineage path, int stage) {
        var mc = Minecraft.getInstance();
        if (unavailable(mc)) return 0;
        SOUNDS.cut();
        HISTORY.exhibit(path, stage, mc.level.getGameTime());
        String heading = site(mc).bearing(VaultFrame.PORT, 0, false);
        mc.player.displayClientMessage(Component.translatable(PREFIX + "preview",
                Component.translatable(PREFIX + "branch." + path.id), Component.translatable(PREFIX + "heading." + heading)), true);
        return 1;
    }

    private static int watch(int scene, boolean animate) {
        var mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || (scene >= 0 && unavailable(mc))) return 0;
        SOUNDS.cut();
        HISTORY.show(scene, mc.level.getGameTime(), animate);
        String heading = site(mc).bearing(scene, mc.level.getGameTime(), SkyOptions.active().traffic());
        mc.player.displayClientMessage(scene < 0
                        ? Component.translatable(PREFIX + "return")
                        : Component.translatable(PREFIX + "preview", Component.translatable(PREFIX + "stage." + scene),
                                  Component.translatable(PREFIX + "heading." + heading)),
                true);
        return 1;
    }
}
