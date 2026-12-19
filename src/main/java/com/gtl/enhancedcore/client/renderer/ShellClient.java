package com.gtl.enhancedcore.client.renderer;

import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.client.config.GalaxyEffectSettings;
import com.gtl.enhancedcore.common.structure.AstrographShell;
import com.gtl.enhancedcore.common.structure.HarmonyShell;
import com.gtl.enhancedcore.common.structure.OrbitalMachineShell;
import com.gtl.enhancedcore.common.structure.ShellBridge;
import com.gtl.enhancedcore.common.structure.ShellImage;
import com.gtl.enhancedcore.common.structure.ShellImage.Kind;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;

import static com.gtl.enhancedcore.common.structure.ShellImage.*;

/** Client-thread visual leases. A real controller always wins. The only mutable distant state
 * is the same short animation clock used locally, never a reference to a GT holder or level. */
@Mod.EventBusSubscriber(modid = GTLEnhancedcore.MOD_ID, value = Dist.CLIENT)
public final class ShellClient {
    private static final Long2ObjectOpenHashMap<Visual> BY_ID = new Long2ObjectOpenHashMap<>();
    private static final Long2ObjectOpenHashMap<Visual> BY_POS = new Long2ObjectOpenHashMap<>();
    private static final Kind[] KINDS = Kind.values();
    private static final Visual[] EMPTY = new Visual[0];
    private static final Visual[][] GROUPS = new Visual[KINDS.length][];
    private static long revision, age, frame;
    static { java.util.Arrays.fill(GROUPS, EMPTY); }
    private ShellClient() {}

    static boolean any() { return !BY_ID.isEmpty(); }
    static boolean has(Kind kind) { return GROUPS[kind.ordinal()].length != 0; }
    static boolean has(Kind kind, int variant) {
        for (var visual : images(kind)) if (visual.shape.variant() == variant) return true;
        return false;
    }
    static Visual[] images(Kind kind) { return GROUPS[kind.ordinal()]; }
    static void beginFrame() { frame++; }

    static void claim(BlockPos pos) {
        if (!any()) return;
        var image = BY_POS.get(pos.asLong());
        if (image != null) image.claim = frame;
    }

    /** Called after each native animation step. On first reattachment, move its primitive
     * clock back before the next frame. During overlap copy forward without sharing a holder. */
    static void pair(AstrographShell local) {
        if (!any()) return;
        var v = BY_POS.get(local.machine.getPos().asLong());
        if (v == null || v.chart == null) return;
        if (v.distant) local.animation.copyFrom(v.chart);
        else v.chart.copyFrom(local.animation);
        v.distant = false;
    }
    static void pair(HarmonyShell local) {
        if (!any()) return;
        var v = BY_POS.get(local.machine.getPos().asLong());
        if (v == null || v.eye == null) return;
        if (v.distant) local.animation.copyFrom(v.eye);
        else v.eye.copyFrom(local.animation);
        v.distant = false;
    }
    static void pair(OrbitalMachineShell local) {
        if (!any()) return;
        var v = BY_POS.get(local.machine.getPos().asLong());
        if (v == null || v.orbit == null) return;
        if (v.distant) local.animation.copyFrom(v.orbit);
        else v.orbit.copyFrom(local.animation);
        v.distant = false;
    }

    public static void receive(ShellBridge.Delta delta) {
        var level = Minecraft.getInstance().level;
        if (!ShellBridge.ENABLED || level == null || !level.dimension().location().equals(delta.dimension())
                || delta.revision() <= revision) return;
        revision = delta.revision();
        boolean changed = false;
        for (long id : delta.removed()) {
            var old = BY_ID.remove(id);
            if (old != null) { old.close(); changed = true; }
        }
        for (var update : delta.updates()) {
            var shape = update.shape();
            var visual = BY_ID.get(shape.identity());
            if (visual == null) {
                var old = BY_POS.get(shape.controller().asLong());
                if (old != null) {
                    BY_ID.remove(old.shape.identity());
                    old.close();
                    changed = true;
                }
                if (BY_ID.size() >= ShellBridge.CAPACITY) continue;
                visual = new Visual(shape);
                BY_ID.put(shape.identity(), visual);
                BY_POS.put(shape.controller().asLong(), visual);
                changed = true;
            }
            visual.motion = update.motion();
            visual.last = age;
        }
        if (changed) regroup();
    }

    private static void regroup() {
        var sizes = new int[KINDS.length];
        for (var v : BY_ID.values()) sizes[v.shape.kind().ordinal()]++;
        for (int i = 0; i < sizes.length; i++)
            GROUPS[i] = sizes[i] == 0 ? EMPTY : new Visual[sizes[i]];
        for (var v : BY_ID.values()) {
            int i = v.shape.kind().ordinal();
            GROUPS[i][--sizes[i]] = v;
        }
    }

    @SubscribeEvent
    public static void shellTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !any()) return;
        var mc = Minecraft.getInstance();
        if (mc.level == null) { clear(); return; }
        if (mc.isPaused()) return;
        age++;
        boolean changed = false;
        var it = BY_ID.values().iterator();
        while (it.hasNext()) {
            var v = it.next();
            if (age - v.last >= ShellBridge.EXPIRE) {
                it.remove();
                v.close();
                changed = true;
            } else if ((v.chart != null || v.eye != null || v.orbit != null) && v.detached(mc.level)) {
                v.distant = true;
                boolean effects = v.quality() > 0;
                long now = mc.level.getGameTime();
                if (v.chart != null) v.chart.tick(now, effects, v.running(), v.motion.has(COMPRESS), v.motion.event());
                if (v.eye != null) v.eye.drive(now, 0, effects, v.running());
                if (v.orbit != null) v.orbit.frame(v.running(), v.motion.has(IDLE), now, 0);
            }
        }
        if (changed) regroup();
    }

    @SubscribeEvent
    public static void shellUnload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ClientLevel) clear();
    }
    @SubscribeEvent
    public static void shellLogout(ClientPlayerNetworkEvent.LoggingOut event) { clear(); }

    private static void clear() {
        for (var visual : BY_ID.values()) visual.close();
        BY_POS.clear();
        BY_ID.clear();
        java.util.Arrays.fill(GROUPS, EMPTY);
        revision = age = frame = 0;
    }

    static final class Visual {
        final ShellImage.Shape shape;
        final Matrix4f basis, world = new Matrix4f();
        final Vec3 center;
        final AstrographShell.Animation chart;
        final HarmonyShell.Animation eye;
        final OrbitalMachineShell.Animation orbit;
        final DraconicFrameLighting lighting;
        Motion motion;
        long last, claim = -1;
        boolean distant;

        Visual(Shape shape) {
            this.shape = shape;
            center = Vec3.atCenterOf(shape.origin());
            basis = shape.basis();
            var kind = shape.kind();
            chart = kind == Kind.CHART ? new AstrographShell.Animation() : null;
            eye = kind == Kind.EYE ? new HarmonyShell.Animation() : null;
            orbit = kind == Kind.ORBITAL ?
                    new OrbitalMachineShell.Animation(OrbitalMachineShell.Spec.ALL.get(shape.variant())) : null;
            lighting = kind == Kind.COLLAPSE ? new DraconicFrameLighting() : null;
        }

        private boolean detached(ClientLevel level) {
            var p = shape.controller();
            return level.getChunkSource().getChunkNow(p.getX() >> 4, p.getZ() >> 4) == null;
        }
        boolean visible(RenderLevelStageEvent event) {
            if (claim == frame || !MachineView.visible(event, shape.bounds())) return false;
            var level = Minecraft.getInstance().level;
            if (level == null || !detached(level)) return false;
            distant = true;
            return true;
        }
        Matrix4f frame(Matrix4f view, Vec3 camera) {
            GiantMachinePass.worldFrame(world, view, camera, shape.origin(), basis);
            return world;
        }
        long time() { return Minecraft.getInstance().level.getGameTime(); }
        int quality() { return motion.has(OFF) ? 0 : GalaxyEffectSettings.quality(); }
        boolean running() { return motion.has(RUN); }
        void close() {
            BY_POS.remove(shape.controller().asLong(), this);
            if (lighting != null) lighting.close();
        }
    }
}
