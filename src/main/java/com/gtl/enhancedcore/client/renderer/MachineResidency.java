package com.gtl.enhancedcore.client.renderer;

import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.common.structure.DraconicVolumes;
import com.gtl.enhancedcore.common.structure.ShellImage.Kind;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.server.packs.resources.ResourceProvider;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RegisterShadersEvent;
import net.minecraftforge.event.GameShuttingDownEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.NVXGPUMemoryInfo;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.function.Consumer;
import java.util.function.Predicate;

/** Render-thread ownership, shared by world, distant leases and JEI. One decoder and one GL
 * transfer at a time. No world or controller enters a task, and render never waits for I/O. */
@Mod.EventBusSubscriber(modid = GTLEnhancedcore.MOD_ID, value = Dist.CLIENT)
public final class MachineResidency {
    private static long idleBudget = MachineAssetBudget.bytes(Runtime.getRuntime().maxMemory(), 0, 0);
    private static final ArrayList<Asset<?>> ASSETS = new ArrayList<>();
    private static final java.util.concurrent.ExecutorService DECODER = Executors.newSingleThreadExecutor(
            task -> Thread.ofPlatform().daemon(true).priority(Thread.NORM_PRIORITY - 1)
                    .name("Enhancedcore model decoder").unstarted(() -> DecoderArchive.runWorker(task)));
    private static MachineUpload<?> reading, uploading;
    private static long frame;
    private static boolean stopped;

    private MachineResidency() {}

    @FunctionalInterface
    interface Loader<T> { T read(MachineUpload<T> input) throws IOException; }

    static final class DrawClock {
        final long start = System.nanoTime();
        long first, full;
        boolean complete;

        void submitted() {
            if (first == 0) first = System.nanoTime() - start;
            if (complete && full == 0) full = System.nanoTime() - start;
        }
    }

    private static final class Generation<T> {
        final MachineTexture.Bindings maps;
        final DrawClock clock = new DrawClock();
        List<ShmMesh> meshes = List.of();
        T model;
        int next = -1, ready;
        long bytes, hardwareNanos, completeNanos;

        Generation(int count) { maps = new MachineTexture.Bindings(count); }

        void release(Generation<T> keep) {
            MachineUpload.release(meshes);
            maps.release(keep == null ? null : keep.maps, MachineTexture.Stored::release);
        }
    }

    public static final class Asset<T> {
        final Loader<T> loader;
        final MachineTexture.Spec[] maps;
        private final int primary;
        private final Consumer<T> install;
        private Generation<T> live, loading;
        private long seen = -2, requested = -2;
        private boolean enabled, failed, mask;

        Asset(Loader<T> loader, Consumer<T> install, int primary, MachineTexture.Spec... maps) {
            if (primary < 1 || primary > maps.length) throw new IllegalArgumentException("Missing primary atlas");
            this.loader = loader;
            this.install = install;
            this.primary = primary;
            this.maps = maps;
        }

        /** Called only after a successful shader callback, never by a parallel mod initializer. */
        void enable() {
            if (!ASSETS.contains(this)) ASSETS.add(this);
            enabled = true;
            if (live != null || mask && Minecraft.getInstance().level != null) request();
        }

        /** An assembled preview installs its replacement-cell mask once, before the first draw.
         * Keep the matching geometry ready instead of ever publishing a mask without its mesh. */
        void enableForMask() {
            mask = true;
            enable();
        }

        void request() {
            if (!enabled || stopped) return;
            seen = frame;
            if (live == null && loading == null && !failed) loading = new Generation<>(maps.length);
        }

        /** Start on the first visible JEI preparation step, never during material indexing.
         * Only a one-shot mask depends on upload completion. Errors fall back to native blocks. */
        public boolean preparePreview() {
            request();
            requested = frame;
            return !mask || !enabled || failed || live != null;
        }

        public boolean needsMask() { return mask; }

        T model() {
            request();
            requested = frame;
            return live == null ? null : live.model;
        }

        int texture(int slot) { return live.maps.ids[slot]; }
        /** ShaderInstance takes Object. Reuse the wrapper owned by this exact GL generation. */
        Integer sampler(int slot) {
            var texture = live.maps.slots[slot];
            return texture == null ? Integer.valueOf(0) : texture.sampler;
        }
        boolean complete() { return live != null && live.ready == maps.length; }
        boolean failed() { return failed; }

        private boolean active() { return seen >= frame - 1 || mask; }

        boolean recentlyVisible() {
            return enabled && complete() && seen >= frame - 1;
        }

        /** Prefer returning to a recently visible model, without pinning it above the
         * cache budget. Only restore an evicted model when the world is about to appear. */
        void rememberForReturn(boolean imminent) {
            if (imminent) request();
            else if (live != null && seen < frame - 2) seen = frame - 2;
        }
        private long weight() {
            if (live == null) return loading == null ? 0 : loading.bytes;
            if (loading == null || loading == live) return live.bytes;
            return live.bytes + loading.bytes - loading.maps.sharedBytes(live.maps);
        }

        private boolean eligible() { return enabled && loading != null && loading.next < maps.length; }

        private int priority() {
            // An actual view outranks speculative work; get all requested hulls on screen before extra maps.
            int cost = loading.next < primary ? 0 : 1;
            return cost + (requested >= frame - 1 ? 0 : active() ? 2 : 4);
        }

        private MachineUpload<T> schedule(ResourceProvider source) {
            return new MachineUpload<>(source, this, loading.next++, loading.maps.ids, loading.clock);
        }

        // Scheduled on the render thread; never pass a GL context or a stored handle to the hash worker.
        MachineTexture.Fingerprint previous(int slot) {
            if (slot < 0 || live == null || live == loading) return null;
            var previous = live.maps.slots[slot];
            return previous != null && previous.usable() ? previous.fingerprint() : null;
        }

        void bind(int slot, MachineTexture image, MachineTexture.Stored pinned) {
            loading.maps.install(slot, image.take(live == null ? null : live.maps.slots[slot], pinned));
        }

        void accept(int slot, T model, List<ShmMesh> meshes, long bytes) {
            var batch = loading;
            batch.bytes += bytes;
            if (slot < 0) {
                batch.model = model;
                batch.meshes = meshes;
                return;
            }
            batch.ready = slot + 1;
            if (batch.ready == primary) batch.hardwareNanos = System.nanoTime() - batch.clock.start;
            boolean complete = batch.ready == maps.length;
            if (complete) {
                batch.clock.complete = true;
                batch.completeNanos = System.nanoTime() - batch.clock.start;
                loading = null;
            }
            // On cold entry publish validated hardware as soon as its maps exist. On reload
            // keep the entire old set drawable until the new generation is complete.
            if (batch != live && (complete || live == null && batch.ready == primary)) {
                var old = live;
                live = batch;
                install.accept(batch.model);
                if (old != null) old.release(batch);
            }
        }

        private void cancelLoading() {
            if (loading != null && live != loading) loading.release(live);
            loading = null;
        }

        private void release() {
            cancelLoading();
            if (live != null) {
                install.accept(null);
                live.release(null);
                live = null;
            }
        }

        private void reset(boolean reload) {
            cancelLoading();
            failed = false;
            if (!reload || !active()) {
                release();
                seen = requested = -2;
            }
            if (reload) {
                enabled = false;
                if (live != null) loading = new Generation<>(maps.length);
            }
        }
    }

    private static <S> boolean present(Kind kind, S[] local, Predicate<S> formed) {
        if (ShellClient.has(kind)) return true;
        for (S shell : local) if (formed.test(shell)) return true;
        return false;
    }

    /** Called before culling by the single existing world pass, including a remote-only frame.
     * A layout may itself require a resident model, so don't wait for layout() to become non-null. */
    static void prefetch(DraconicVolumes volumes) {
        if (present(Kind.LOOM, volumes.looms(), s -> s.machine.isFormed())) AggregationRenderer.RESIDENT.request();
        if (present(Kind.STATION, volumes.stations(), s -> s.machine.isFormed())) StellarVortexRenderer.RESIDENT.request();
        if (present(Kind.TERMINAL, volumes.terminals(), s -> s.machine.isFormed())) CausalityRenderer.RESIDENT.request();
        if (present(Kind.PRESS, volumes.presses(), s -> s.machine.isFormed())) ImpulseRenderer.RESIDENT.request();
        if (present(Kind.MERIDIAN, volumes.meridians(), s -> s.machine.isFormed())) MeridianRenderer.RESIDENT.request();
        if (present(Kind.CHART, volumes.charts(), s -> s.machine.isFormed())) AstrographRenderer.RESIDENT.request();
        if (present(Kind.EYE, volumes.eyes(), s -> s.machine.isFormed())) HarmonyRenderer.RESIDENT.request();
        if (present(Kind.GATE, volumes.gates(), s -> s.machine.isFormed())) GateRenderer.RESIDENT.request();
        if (present(Kind.WEATHER, volumes.weatherAnchors(), s -> s.machine.isFormed())) WeatherAnchorRenderer.RESIDENT.request();
        if (present(Kind.THRONE, volumes.thrones(), s -> s.machine.isFormed())) ThroneRenderer.RESIDENT.request();
        OrbitalRenderer.prefetch(volumes.orbital());
        dispatch();
    }

    private static void dispatch() {
        if (stopped || reading != null) return;
        Asset<?> first = null;
        for (var entry : ASSETS) {
            if (!entry.eligible()) continue;
            if (first == null || entry.priority() < first.priority()
                    || entry.priority() == first.priority() && entry.loading.clock.start < first.loading.clock.start)
                first = entry;
        }
        if (first != null) {
            reading = first.schedule(Minecraft.getInstance().getResourceManager());
            DECODER.execute(reading);
        }
    }

    private static void cancel(Asset<?> owner) {
        if (reading != null && (owner == null || reading.owner == owner)) {
            reading.cancel();
            reading = null;
        }
        if (uploading != null && (owner == null || uploading.owner == owner)) {
            uploading.cancel();
            uploading = null;
        }
    }

    private static void fail(MachineUpload<?> ticket, Throwable cause) {
        var entry = ticket.owner;
        cancel(entry);
        entry.cancelLoading();
        entry.failed = true;
        var path = entry.maps[Math.max(ticket.slot, 0)].file();
        GTLEnhancedcore.LOGGER.error("Could not prepare formed model {} (texture slot {}, -1 = geometry)",
                path, ticket.slot, cause);
    }

    private static void transfer() {
        if (uploading == null && reading != null && reading.prepared()) {
            uploading = reading;
            reading = null;
            if (uploading.failure != null) {
                fail(uploading, uploading.failure);
                return;
            }
            dispatch(); // overlap exactly one CPU decode with this GPU upload
        }
        if (uploading == null) return;
        try {
            if (uploading.upload()) {
                uploading.commit();
                uploading = null;
            }
        } catch (RuntimeException error) {
            fail(uploading, error);
        }
    }

    private static void trim() {
        long bytes = 0;
        Asset<?> oldest = null;
        for (var entry : ASSETS) {
            if (!entry.enabled) {
                entry.release();
                continue;
            }
            if (entry.live == null && entry.loading != null && !entry.active()) {
                cancel(entry); // a closed preview no longer holds the single decoder queue
                entry.cancelLoading();
            }
            long weight = entry.weight();
            bytes += weight;
            if (weight != 0 && !entry.active() && (oldest == null || entry.seen < oldest.seen)) oldest = entry;
        }
        // No TTL: a turn, view-distance change or short absence must not throw away a hot set.
        // The finite active set always wins over the cache budget. Drain at most one cold set per frame.
        if (bytes - MachineTexture.sharedBytes() > idleBudget && oldest != null) {
            cancel(oldest);
            oldest.release();
        }
    }

    @SubscribeEvent
    public static void renderTick(TickEvent.RenderTickEvent event) {
        if (stopped) return;
        if (event.phase == TickEvent.Phase.START) {
            frame++;
            transfer();
        } else {
            trim();
            // A verified resident handle needs no GL upload. Let one such slot finish
            // before the next frame without waiting, polling or increasing the upload budget.
            if (uploading == null && reading != null && reading.reusedTextureReady()) transfer();
            dispatch();
        }
    }

    private static void reset(boolean reload) {
        cancel(null);
        for (var entry : ASSETS) entry.reset(reload);
    }

    @Mod.EventBusSubscriber(modid = GTLEnhancedcore.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
    public static final class MachineResidencyReload {
        @SubscribeEvent(priority = EventPriority.HIGHEST)
        public static void beforeShaders(RegisterShadersEvent event) { reset(true); }
    }

    // Assets contain only client resource data and GL handles, not world state. A same-session
    // dimension switch discards visual leases in ShellClient, not hundreds of MiB of identical
    // warm meshes and maps. Disconnect still releases all generations, even below budget.
    @SubscribeEvent
    public static void loggedOut(ClientPlayerNetworkEvent.LoggingOut event) {
        Minecraft.getInstance().execute(() -> reset(false));
    }

    @SubscribeEvent
    public static void enterLevel(LevelEvent.Load event) {
        if (event.getLevel() instanceof ClientLevel) Minecraft.getInstance().execute(() -> {
            // No driver query on the draw path. Unsupported or invalid telemetry uses the old
            // heap heuristic; the active set always wins over this idle-cache limit.
            int dedicated = 0, available = 0;
            if (RenderSystem.isOnRenderThread() && GL.getCapabilities().GL_NVX_gpu_memory_info) {
                dedicated = GL11.glGetInteger(NVXGPUMemoryInfo.GL_GPU_MEMORY_INFO_DEDICATED_VIDMEM_NVX);
                available = GL11.glGetInteger(NVXGPUMemoryInfo.GL_GPU_MEMORY_INFO_CURRENT_AVAILABLE_VIDMEM_NVX);
            }
            idleBudget = MachineAssetBudget.bytes(Runtime.getRuntime().maxMemory(), dedicated, available);
            for (var entry : ASSETS) if (entry.mask) entry.request();
            dispatch();
        });
    }

    @SubscribeEvent
    public static void shutdown(GameShuttingDownEvent event) {
        if (RenderSystem.isOnRenderThread()) stopDecoder();
        else RenderSystem.recordRenderCall(MachineResidency::stopDecoder);
    }

    private static void stopDecoder() {
        stopped = true;
        reset(false);
        DECODER.shutdownNow();
    }

    /** Render-thread audit snapshot only; no per-frame logging or world references. */
    public record Progress(String atlas, boolean live, boolean updating, int maps, int total, boolean failed,
                           long bytes, long hardwareNanos, long completeNanos, long firstDrawNanos, long fullDrawNanos) {}

    public static List<Progress> progress() {
        RenderSystem.assertOnRenderThread();
        var result = new ArrayList<Progress>();
        for (var entry : ASSETS) {
            var data = entry.loading == null ? entry.live : entry.loading;
            if (data == null && !entry.failed) continue;
            result.add(new Progress(entry.maps[0].file().toString(), entry.live != null, entry.loading != null,
                    data == null ? 0 : data.ready, entry.maps.length, entry.failed, entry.weight(),
                    data == null ? 0 : data.hardwareNanos, data == null ? 0 : data.completeNanos,
                    data == null ? 0 : data.clock.first, data == null ? 0 : data.clock.full));
        }
        return result;
    }
}
