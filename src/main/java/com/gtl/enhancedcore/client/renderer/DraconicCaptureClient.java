package com.gtl.enhancedcore.client.renderer;

import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.common.structure.DraconicCapturePath;
import com.gtl.enhancedcore.network.DraconicCapturePacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.DeathScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.MovementInputUpdateEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = GTLEnhancedcore.MOD_ID, value = Dist.CLIENT)
public final class DraconicCaptureClient {
    private static final int IMPLOSION_TICK = DraconicCapturePath.PULL_TICKS;
    private static final SoundEvent PULL = SoundEvent.createVariableRangeEvent(GTLEnhancedcore.id("draconic_pull"));
    private static Capture capture;

    private DraconicCaptureClient() {}

    public static void receive(DraconicCapturePacket packet) {
        var mc = Minecraft.getInstance();
        clear(mc);
        if (packet.path() == null || mc.level == null || mc.player == null || !mc.player.isAlive()) return;
        var player = mc.player;
        var next = new Capture(player, mc.level, packet.path(), mc.level.getGameTime() - packet.elapsedTicks(),
                player.getYRot(), player.getXRot());
        capture = next;
        if (packet.elapsedTicks() < IMPLOSION_TICK) {
            next.hum = new PullSound(next);
            mc.getSoundManager().play(next.hum);
        } else if (packet.elapsedTicks() > IMPLOSION_TICK + 4) {
            next.imploded = true;
        }
    }

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || capture == null) return;
        var mc = Minecraft.getInstance();
        var shot = current();
        if (shot == null) {
            clear(mc);
            return;
        }
        if (mc.isPaused()) return;
        float age = shot.age(1);
        var player = shot.player;
        var eye = shot.path.eye(age);
        player.setPos(eye.x, eye.y - player.getEyeHeight(), eye.z);
        player.setDeltaMovement(Vec3.ZERO);
        player.resetFallDistance();
        if (!shot.imploded && age >= IMPLOSION_TICK) {
            shot.imploded = true;
            mc.getSoundManager().play(new SimpleSoundInstance(GTLEnhancedcore.id("draconic_implosion"),
                    SoundSource.PLAYERS, .85F, 1F, player.getRandom(), false, 0,
                    SimpleSoundInstance.Attenuation.NONE, 0, 0, 0, true));
        }
    }

    @SubscribeEvent
    public static void movement(MovementInputUpdateEvent event) {
        var shot = current();
        if (shot == null || event.getEntity() != shot.player) return;
        var input = event.getInput();
        input.leftImpulse = input.forwardImpulse = 0;
        input.up = input.down = input.left = input.right = input.jumping = input.shiftKeyDown = false;
    }

    public static boolean controlsCamera(Entity entity) {
        var shot = current();
        return shot != null && entity == shot.player;
    }

    @SubscribeEvent
    public static void camera(ViewportEvent.ComputeCameraAngles event) {
        var shot = current();
        if (shot == null || event.getCamera().getEntity() != shot.player) return;
        float age = shot.age((float) event.getPartialTick());
        var toward = shot.path.sight(age, event.getCamera().getPosition());
        float settle = DraconicCaptureOverlay.ease(0, 24, age);
        event.setYaw(Mth.rotLerp(settle, shot.entryYaw, DraconicCapturePath.yaw(toward, shot.entryYaw)));
        event.setPitch(Mth.lerp(settle, shot.entryPitch, DraconicCapturePath.pitch(toward, shot.entryPitch)));
        float motion = Minecraft.getInstance().options.screenEffectScale().get().floatValue();
        event.setRoll(event.getRoll() - 4.0F * motion * settle * DraconicCaptureOverlay.ease(32, 91, age));
    }

    @SubscribeEvent
    public static void fov(ViewportEvent.ComputeFov event) {
        var shot = current();
        if (shot == null || !event.usedConfiguredFov() || event.getCamera().getEntity() != shot.player) return;
        float age = shot.age((float) event.getPartialTick());
        double strength = Minecraft.getInstance().options.fovEffectScale().get();
        event.setFOV(event.getFOV() * (1.0 - .18 * strength * DraconicCaptureOverlay.ease(24, 94, age)));
    }

    public static void render(GuiGraphics graphics, float partialTick) {
        var shot = current();
        if (shot != null) DraconicCaptureOverlay.draw(graphics, shot.age(partialTick),
                Minecraft.getInstance().options.screenEffectScale().get().floatValue());
    }

    private static Capture current() {
        var mc = Minecraft.getInstance();
        var shot = capture;
        return shot != null && mc.player == shot.player && mc.level == shot.level && shot.player.isAlive()
                && !(mc.screen instanceof DeathScreen) ? shot : null;
    }

    private static void clear(Minecraft mc) {
        if (capture != null && capture.hum != null) mc.getSoundManager().stop(capture.hum);
        capture = null;
    }

    private static final class Capture {
        final LocalPlayer player;
        final ClientLevel level;
        final DraconicCapturePath path;
        final long start;
        final float entryYaw, entryPitch;
        PullSound hum;
        boolean imploded;

        Capture(LocalPlayer player, ClientLevel level, DraconicCapturePath path, long start, float yaw, float pitch) {
            this.player = player;
            this.level = level;
            this.path = path;
            this.start = start;
            this.entryYaw = yaw;
            this.entryPitch = pitch;
        }

        float age(float partialTick) { return Math.max(0, (level.getGameTime() - start) - 1 + partialTick); }
    }

    private static final class PullSound extends AbstractTickableSoundInstance {
        private final Capture shot;

        PullSound(Capture shot) {
            super(PULL, SoundSource.PLAYERS, shot.player.getRandom());
            this.shot = shot;
            this.relative = true;
            this.attenuation = Attenuation.NONE;
            this.looping = true;
            envelope(shot.age(1));
        }

        @Override
        public void tick() {
            float age = shot.age(1);
            if (current() != shot || age >= IMPLOSION_TICK) stop();
            else envelope(age);
        }

        private void envelope(float age) {
            volume = (.09F + .66F * DraconicCaptureOverlay.ease(0, 91, age))
                    * (1 - .88F * DraconicCaptureOverlay.ease(95, 100, age));
            pitch = .72F + .60F * DraconicCaptureOverlay.ease(5, 98, age);
        }
    }
}
