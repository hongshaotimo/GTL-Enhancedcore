package com.gtl.enhancedcore.client.renderer;

import com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine;
import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.client.config.GalaxyEffectSettings;
import com.gtl.enhancedcore.client.renderer.celestial.CelestialVfxState;
import com.gtl.enhancedcore.common.structure.DraconicModel;
import com.gtl.enhancedcore.common.structure.DraconicVolumes;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;

import java.util.IdentityHashMap;

@Mod.EventBusSubscriber(modid = GTLEnhancedcore.MOD_ID, value = Dist.CLIENT)
public final class DraconicCollapseEffects {
    public static final ResourceLocation ID = DraconicModel.ID;
    private static final double VIEW_DISTANCE = 192;
    private static final double SOUND_RADIUS = 64;
    private static final ResourceLocation AMBIENCE = GTLEnhancedcore.id("draconic_ambience");
    private static final IdentityHashMap<WorkableMultiblockMachine, Track> TRACKS = new IdentityHashMap<>();
    // The Forge 1.20.1 AFTER_LEVEL event supplies a projection pose, not the world view pose.
    private static final Matrix4f PACK_VIEW = new Matrix4f();
    private static boolean packViewReady;

    private DraconicCollapseEffects() {}

    public static void track(ClientLevel level, WorkableMultiblockMachine machine) {
        TRACKS.computeIfAbsent(machine, ignored -> new Track(level));
    }

    public static void untrack(WorkableMultiblockMachine machine) {
        var track = TRACKS.remove(machine);
        if (track != null) track.lighting.close();
    }

    @SubscribeEvent
    public static void unload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ClientLevel level) {
            TRACKS.values().removeIf(track -> {
                if (track.level != level) return false;
                track.lighting.close();
                return true;
            });
            packViewReady = false;
        }
    }

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        var mc = Minecraft.getInstance();
        if (mc.level == null || mc.isPaused()) return;
        long[] dirty = DraconicVolumes.of(mc.level).update();
        if (dirty != null) for (long section : dirty) {
            mc.levelRenderer.setSectionDirtyWithNeighbors(SectionPos.x(section), SectionPos.y(section), SectionPos.z(section));
        }
        long now = mc.level.getGameTime();
        TRACKS.forEach((machine, track) -> {
            if (track.level != mc.level) return;
            track.place(machine);
            boolean formed = machine.isFormed() && !machine.getHolder().self().isRemoved();
            track.ticks = formed ? now : 0;
            var center = track.center;
            if (!formed || mc.player == null || mc.player.distanceToSqr(center) > SOUND_RADIUS*SOUND_RADIUS) {
                track.soundPlayed = false;
            } else if (!track.soundPlayed || now - track.lastSoundTick >= 80) {
                mc.getSoundManager().play(new SimpleSoundInstance(AMBIENCE, SoundSource.AMBIENT, 1.0F, .62F,
                        mc.level.random, false, 0, SoundInstance.Attenuation.LINEAR, center.x, center.y, center.z, false));
                track.lastSoundTick = now;
                track.soundPlayed = true;
            }
        });
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (TRACKS.isEmpty()) return;
        var stage = event.getStage();
        boolean frame = stage == RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES;
        boolean effect = stage == RenderLevelStageEvent.Stage.AFTER_PARTICLES;
        boolean afterLevel = stage == RenderLevelStageEvent.Stage.AFTER_LEVEL;
        if ((!frame && !effect && !afterLevel) || MachineShaders.shadow()) return;
        boolean pack = MachineShaders.shaderPack();
        var pose = event.getPoseStack();
        if (pack) {
            if (frame) {
                PACK_VIEW.set(pose.last().pose());
                packViewReady = true;
                return;
            }
            if (!afterLevel || !packViewReady) return;
            packViewReady = false;
            // Draw after Oculus' final world composite, not into Photon material/normal targets.
            pose = new PoseStack();
            pose.mulPoseMatrix(PACK_VIEW);
            draw(event, pose, true, pack);
            draw(event, pose, false, pack);
        } else if (frame || effect) {
            draw(event, pose, frame, pack);
        }
    }

    private static void draw(RenderLevelStageEvent event, PoseStack pose, boolean frame, boolean pack) {
        boolean effects = GalaxyEffectSettings.quality() > 0;
        if (!frame && !effects) return;
        var mc = Minecraft.getInstance();
        var camera = event.getCamera().getPosition();
        float partialTick = mc.isPaused() ? 0 : event.getPartialTick();
        for (var entry : TRACKS.entrySet()) {
            var machine = entry.getKey(); var track = entry.getValue();
            if (track.level != mc.level || machine.getHolder().self().isRemoved() || !machine.isFormed()) continue;
            track.place(machine);
            var fromCamera = track.center.subtract(camera);
            if (fromCamera.lengthSqr() > VIEW_DISTANCE*VIEW_DISTANCE || !event.getFrustum().isVisible(
                    frame ? track.frameBounds : track.opticalBounds)) continue;
            double time = track.ticks + partialTick;
            var phase = DraconicPhase.at(time);
            pose.pushPose();
            try (var state = new CelestialVfxState()) {
                pose.translate(fromCamera.x, fromCamera.y, fromCamera.z);
                if (frame) {
                    pose.mulPoseMatrix(track.basis);
                    DraconicFrameRenderer.render(pose, event.getProjectionMatrix(), track.basis, track.level,
                            track.origin, track.lighting, partialTick, pack, time, phase, effects);
                } else {
                    DraconicSingularityRenderer.render(pose, event.getProjectionMatrix(), fromCamera.reverse(), track.basis, phase);
                }
            } finally {
                pose.popPose();
            }
        }
    }

    private static final class Track {
        private final ClientLevel level;
        private final DraconicFrameLighting lighting = new DraconicFrameLighting();
        private Direction front, up;
        private boolean flipped;
        private long ticks;
        private long lastSoundTick;
        private boolean soundPlayed;
        private net.minecraft.world.phys.Vec3 center;
        private BlockPos origin;
        private Matrix4f basis;
        private AABB frameBounds, opticalBounds;

        private Track(ClientLevel level) { this.level = level; }

        private void place(WorkableMultiblockMachine machine) {
            var f = machine.getFrontFacing(); var u = machine.getUpwardsFacing(); boolean flip = machine.isFlipped();
            if (basis != null && front == f && up == u && flipped == flip) return;
            front = f; up = u; flipped = flip;
            var placement = DraconicModel.Placement.of(machine, f, u, flip);
            origin = placement.origin();
            basis = placement.basis();
            center = placement.center();
            double radius = 2 * DraconicModel.RADIUS;
            double optical = 2 * DraconicSingularityRenderer.EFFECT_RADIUS;
            frameBounds = AABB.ofSize(center, radius, radius, radius);
            opticalBounds = AABB.ofSize(center, optical, optical, optical);
        }
    }
}
