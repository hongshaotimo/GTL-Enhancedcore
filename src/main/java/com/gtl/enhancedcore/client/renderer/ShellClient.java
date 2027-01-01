// Reconstructed from the project’s 7.8.24 release (e6053e4b); see docs/核心源码恢复.md.
package com.gtl.enhancedcore.client.renderer;

import com.gtl.enhancedcore.client.config.GalaxyEffectSettings;
import com.gtl.enhancedcore.common.structure.AstrographShell;
import com.gtl.enhancedcore.common.structure.HarmonyShell;
import com.gtl.enhancedcore.common.structure.OrbitalMachineShell;
import com.gtl.enhancedcore.common.structure.ShellBridge;
import com.gtl.enhancedcore.common.structure.ShellImage;
import com.gtl.enhancedcore.common.structure.AstrographShell.Animation;
import com.gtl.enhancedcore.common.structure.ShellBridge.Delta;
import com.gtl.enhancedcore.common.structure.ShellImage.Kind;
import com.gtl.enhancedcore.common.structure.ShellImage.Motion;
import com.gtl.enhancedcore.common.structure.ShellImage.Shape;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.objects.ObjectIterator;
import java.util.Arrays;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent.LoggingOut;
import net.minecraftforge.event.TickEvent.ClientTickEvent;
import net.minecraftforge.event.TickEvent.Phase;
import net.minecraftforge.event.level.LevelEvent.Unload;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;
import org.joml.Matrix4f;

@EventBusSubscriber(
    modid = "gtl_enhancedcore",
    value = {Dist.CLIENT}
)
public final class ShellClient {
    private static final Long2ObjectOpenHashMap<ShellClient.Visual> BY_ID = new Long2ObjectOpenHashMap<>();
    private static final Long2ObjectOpenHashMap<ShellClient.Visual> BY_POS = new Long2ObjectOpenHashMap<>();
    private static final Kind[] KINDS = Kind.values();
    private static final ShellClient.Visual[] EMPTY = new ShellClient.Visual[0];
    private static final ShellClient.Visual[][] GROUPS = new ShellClient.Visual[KINDS.length][];
    private static long revision;
    private static long age;
    private static long frame;

    private ShellClient() {
    }

    static boolean any() {
        return !BY_ID.isEmpty();
    }

    static boolean has(Kind kind) {
        return GROUPS[kind.ordinal()].length != 0;
    }

    static boolean has(Kind kind, int variant) {
        for (ShellClient.Visual visual : images(kind)) {
            if (visual.shape.variant() == variant) {
                return true;
            }
        }

        return false;
    }

    static ShellClient.Visual[] images(Kind kind) {
        return GROUPS[kind.ordinal()];
    }

    static void beginFrame() {
        frame++;
    }

    static void claim(BlockPos pos) {
        if (any()) {
            ShellClient.Visual image = BY_POS.get(pos.asLong());
            if (image != null) {
                image.claim = frame;
            }
        }
    }

    static void pair(AstrographShell local) {
        if (any()) {
            ShellClient.Visual v = BY_POS.get(local.machine.getPos().asLong());
            if (v != null && v.chart != null) {
                if (v.distant) {
                    local.animation.copyFrom(v.chart);
                } else {
                    v.chart.copyFrom(local.animation);
                }

                v.distant = false;
            }
        }
    }

    static void pair(HarmonyShell local) {
        if (any()) {
            ShellClient.Visual v = BY_POS.get(local.machine.getPos().asLong());
            if (v != null && v.eye != null) {
                if (v.distant) {
                    local.animation.copyFrom(v.eye);
                } else {
                    v.eye.copyFrom(local.animation);
                }

                v.distant = false;
            }
        }
    }

    static void pair(OrbitalMachineShell local) {
        if (any()) {
            ShellClient.Visual v = BY_POS.get(local.machine.getPos().asLong());
            if (v != null && v.orbit != null) {
                if (v.distant) {
                    local.animation.copyFrom(v.orbit);
                } else {
                    v.orbit.copyFrom(local.animation);
                }

                v.distant = false;
            }
        }
    }

    public static void receive(Delta delta) {
        ClientLevel level = Minecraft.getInstance().level;
        if (ShellBridge.ENABLED && level != null && level.dimension().location().equals(delta.dimension()) && delta.revision() > revision) {
            revision = delta.revision();
            boolean changed = false;

            for (long id : delta.removed()) {
                ShellClient.Visual old = BY_ID.remove(id);
                if (old != null) {
                    old.close();
                    changed = true;
                }
            }

            for (ShellImage update : delta.updates()) {
                Shape shape = update.shape();
                ShellClient.Visual visual = BY_ID.get(shape.identity());
                if (visual == null) {
                    ShellClient.Visual old = BY_POS.get(shape.controller().asLong());
                    if (old != null) {
                        BY_ID.remove(old.shape.identity());
                        old.close();
                        changed = true;
                    }

                    if (BY_ID.size() >= 256) {
                        continue;
                    }

                    visual = new ShellClient.Visual(shape);
                    BY_ID.put(shape.identity(), visual);
                    BY_POS.put(shape.controller().asLong(), visual);
                    changed = true;
                }

                visual.motion = update.motion();
                visual.last = age;
            }

            if (changed) {
                regroup();
            }
        }
    }

    private static void regroup() {
        int[] sizes = new int[KINDS.length];

        for (ShellClient.Visual v : BY_ID.values()) {
            sizes[v.shape.kind().ordinal()]++;
        }

        for (int i = 0; i < sizes.length; i++) {
            GROUPS[i] = sizes[i] == 0 ? EMPTY : new ShellClient.Visual[sizes[i]];
        }

        for (ShellClient.Visual v : BY_ID.values()) {
            int i = v.shape.kind().ordinal();
            GROUPS[i][--sizes[i]] = v;
        }
    }

    @SubscribeEvent
    public static void shellTick(ClientTickEvent event) {
        if (event.phase == Phase.END && any()) {
            Minecraft mc = Minecraft.getInstance();
            if (mc.level == null) {
                clear();
            } else if (!mc.isPaused()) {
                age++;
                boolean changed = false;
                ObjectIterator<ShellClient.Visual> it = BY_ID.values().iterator();

                while (it.hasNext()) {
                    ShellClient.Visual v = it.next();
                    if (age - v.last >= 160L) {
                        it.remove();
                        v.close();
                        changed = true;
                    } else if ((v.chart != null || v.eye != null || v.orbit != null) && v.detached(mc.level)) {
                        v.distant = true;
                        boolean effects = v.quality() > 0;
                        long now = mc.level.getGameTime();
                        if (v.chart != null) {
                            v.chart.tick(now, effects, v.running(), v.motion.has(8), v.motion.event());
                        }

                        if (v.eye != null) {
                            v.eye.drive(now, 0.0F, effects, v.running());
                        }

                        if (v.orbit != null) {
                            v.orbit.frame(v.running(), v.motion.has(4), now, 0.0F);
                        }
                    }
                }

                if (changed) {
                    regroup();
                }
            }
        }
    }

    @SubscribeEvent
    public static void shellUnload(Unload event) {
        if (event.getLevel() instanceof ClientLevel) {
            clear();
        }
    }

    @SubscribeEvent
    public static void shellLogout(LoggingOut event) {
        clear();
    }

    private static void clear() {
        for (ShellClient.Visual visual : BY_ID.values()) {
            visual.close();
        }

        BY_POS.clear();
        BY_ID.clear();
        Arrays.fill(GROUPS, EMPTY);
        frame = 0L;
        age = 0L;
        revision = 0L;
    }

    static {
        Arrays.fill(GROUPS, EMPTY);
    }

    static final class Visual {
        final Shape shape;
        final Matrix4f basis;
        final Matrix4f world = new Matrix4f();
        final Vec3 center;
        final Animation chart;
        final com.gtl.enhancedcore.common.structure.HarmonyShell.Animation eye;
        final OrbitalMachineShell.Animation orbit;
        final DraconicFrameLighting lighting;
        Motion motion;
        long last;
        long claim = -1L;
        boolean distant;

        Visual(Shape shape) {
            this.shape = shape;
            this.center = Vec3.atCenterOf(shape.origin());
            this.basis = shape.basis();
            Kind kind = shape.kind();
            this.chart = kind == Kind.CHART ? new Animation() : null;
            this.eye = kind == Kind.EYE ? new com.gtl.enhancedcore.common.structure.HarmonyShell.Animation() : null;
            this.orbit = kind == Kind.ORBITAL ? new OrbitalMachineShell.Animation(OrbitalMachineShell.Spec.ALL.get(shape.variant())) : null;
            this.lighting = kind == Kind.COLLAPSE ? new DraconicFrameLighting() : null;
        }

        private boolean detached(ClientLevel level) {
            BlockPos p = this.shape.controller();
            return level.getChunkSource().getChunkNow(p.getX() >> 4, p.getZ() >> 4) == null;
        }

        boolean availableBeyondBase() {
            if (this.claim == ShellClient.frame) {
                return false;
            } else {
                ClientLevel level = Minecraft.getInstance().level;
                if (level != null && this.detached(level)) {
                    this.distant = true;
                    return true;
                } else {
                    return false;
                }
            }
        }

        boolean visible(RenderLevelStageEvent event) {
            if (this.claim != ShellClient.frame && MachineView.visible(event, this.shape.bounds())) {
                ClientLevel level = Minecraft.getInstance().level;
                if (level != null && this.detached(level)) {
                    this.distant = true;
                    return true;
                } else {
                    return false;
                }
            } else {
                return false;
            }
        }

        Matrix4f frame(Matrix4f view, Vec3 camera) {
            GiantMachinePass.worldFrame(this.world, view, camera, this.shape.origin(), this.basis);
            return this.world;
        }

        long time() {
            return Minecraft.getInstance().level.getGameTime();
        }

        int quality() {
            return this.motion.has(2) ? 0 : GalaxyEffectSettings.quality();
        }

        boolean running() {
            return this.motion.has(1);
        }

        void close() {
            ShellClient.BY_POS.remove(this.shape.controller().asLong(), this);
            if (this.lighting != null) {
                this.lighting.close();
            }
        }
    }
}
