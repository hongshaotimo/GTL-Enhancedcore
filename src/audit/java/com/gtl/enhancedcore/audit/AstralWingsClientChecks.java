package com.gtl.enhancedcore.audit;

import com.gtl.enhancedcore.client.gui.ChangelogScreen;
import com.gtl.enhancedcore.client.item.AstralFlightVisuals;
import com.gtl.enhancedcore.common.item.AstralFlightNetwork;
import com.gtl.enhancedcore.common.item.AstralWings;
import com.gtl.enhancedcore.common.data.GTLEnhancedcoreItems;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.protocol.game.ServerboundPlayerAbilitiesPacket;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.fml.common.Mod;

import java.nio.file.Files;
import java.nio.file.Path;

/** Production wing item, packets, abilities and third-person renderer in one fresh survival world. */
@Mod("enhancedcore_audit")
public final class AstralWingsClientChecks {
    private static final String WORLD = "astral-wings-check";
    private static final int[] SPEEDS = {1, 2, 4, 8, 12, 16, 20};
    private int step;
    private int tier;
    private long stepStarted = System.nanoTime();
    private boolean done;
    private Path directory;
    private Vec3 start;
    private int frame;
    private int lastFrameTick;
    private int lowSpeedFrames;
    private int highSpeedFrames;
    private final StringBuilder motion = new StringBuilder("mode,frame,tick,blocksPerTick\n");
    private Vec3 previousFramePosition;
    private int previousFrameTick;

    public AstralWingsClientChecks() {
        if (Boolean.getBoolean("gtl.enhancedcore.astralWingsCheck")) MinecraftForge.EVENT_BUS.addListener(this::tick);
    }

    private void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || done) return;
        Minecraft mc = Minecraft.getInstance();
        try {
            if (System.nanoTime() - stepStarted > (step <= 1 ? 180L : 90L) * 1_000_000_000L) {
                throw new AssertionError("Waiting for astral wing step " + step + ", speed index " + tier);
            }
            if (mc.getOverlay() != null) return;
            if (step == 0) {
                if (mc.screen instanceof ChangelogScreen) { mc.screen.onClose(); return; }
                if (!(mc.screen instanceof TitleScreen)) return;
                Path root = mc.gameDirectory.toPath().toAbsolutePath().normalize();
                if (!Files.isRegularFile(root.resolve("astral-wings.marker")) || Files.exists(root.resolve("saves/" + WORLD))) {
                    throw new IllegalStateException("Expected a fresh isolated instance");
                }
                directory = root;
                var rules = new GameRules();
                rules.getRule(GameRules.RULE_DAYLIGHT).set(false, null);
                next();
                mc.createWorldOpenFlows().createFreshLevel(WORLD,
                        new LevelSettings("Astral Wings", GameType.SURVIVAL, false, Difficulty.PEACEFUL, true,
                                rules, WorldDataConfiguration.DEFAULT), new WorldOptions(20261205L, false, false),
                        registries -> registries.registryOrThrow(Registries.WORLD_PRESET)
                                .getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions());
                return;
            }
            var player = mc.player;
            var server = mc.getSingleplayerServer();
            if (player == null || mc.gameMode == null || server == null) return;
            var uuid = player.getUUID();
            var abilities = player.getAbilities();
            switch (step) {
                case 1 -> {
                    mc.setScreen(null);
                    mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
                    server.execute(() -> {
                        var owner = server.getPlayerList().getPlayer(uuid);
                        owner.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(GTLEnhancedcoreItems.ASTRAL_WINGS.get()));
                        owner.teleportTo(owner.serverLevel(), 0.5, 75, 0.5, 0, 0);
                        owner.serverLevel().setDayTime(6000);
                    });
                    next();
                }
                case 2 -> {
                    if (!player.getMainHandItem().is(GTLEnhancedcoreItems.ASTRAL_WINGS.get())) return;
                    mc.gameMode.useItem(player, InteractionHand.MAIN_HAND);
                    next();
                }
                case 3 -> {
                    if (!AstralWings.isEquipped(player) || !abilities.mayfly || !player.hasEffect(MobEffects.NIGHT_VISION)) return;
                    abilities.flying = true;
                    player.connection.send(new ServerboundPlayerAbilitiesPacket(abilities));
                    next();
                }
                case 4 -> {
                    if (!abilities.flying || elapsed() < 800_000_000L) return;
                    if (frame == 0) {
                        if (AstralFlightVisuals.poseProgress(player, 1) != 0) throw new AssertionError("Hover must stay upright");
                        mc.options.hideGui = true;
                        capture(mc, "hover.png");
                        mc.options.keyUp.setDown(true);
                        mc.options.keySprint.setDown(true);
                        frame = 1;
                        return;
                    }
                    if (AstralFlightVisuals.poseProgress(player, 1) < 0.9F) return;
                    if (!captureFlight(mc, "low")) return;
                    lowSpeedFrames = frame - 1;
                    frame = 0;
                    mc.options.keyUp.setDown(false);
                    mc.options.keySprint.setDown(false);
                    next();
                }
                case 5 -> {
                    if (!speed(abilities.getFlyingSpeed(), SPEEDS[tier])) return;
                    if (++tier == SPEEDS.length) {
                        start = player.position();
                        mc.options.keyUp.setDown(true);
                        next();
                    } else {
                        AstralFlightNetwork.requestSpeedCycle();
                        stepStarted = System.nanoTime();
                    }
                }
                case 6 -> {
                    if (AstralFlightVisuals.poseProgress(player, 1) < 0.9F || player.position().distanceTo(start) < 20) return;
                    if (frame == 0) frame = 1;
                    if (!captureFlight(mc, "high")) return;
                    highSpeedFrames = frame - 1;
                    capture(mc, "boost.png");
                    mc.options.keyUp.setDown(false);
                    AstralFlightNetwork.requestSpeedReset();
                    AstralFlightNetwork.requestVisionToggle();
                    next();
                }
                case 7 -> {
                    if (!speed(abilities.getFlyingSpeed(), 1) || player.hasEffect(MobEffects.NIGHT_VISION)) return;
                    AstralFlightNetwork.requestVisionToggle();
                    next();
                }
                case 8 -> {
                    if (!player.hasEffect(MobEffects.NIGHT_VISION)) return;
                    server.execute(() -> server.getPlayerList().getPlayer(uuid).setItemSlot(EquipmentSlot.CHEST,
                            ItemStack.EMPTY));
                    next();
                }
                case 9 -> {
                    if (AstralWings.isEquipped(player) || abilities.mayfly || abilities.flying || player.hasEffect(MobEffects.NIGHT_VISION)) return;
                    finish(mc, null);
                }
            }
        } catch (Throwable failure) { finish(mc, failure); }
    }

    private void next() { step++; stepStarted = System.nanoTime(); }
    private long elapsed() { return System.nanoTime() - stepStarted; }
    private static boolean speed(float actual, int multiplier) { return Math.abs(actual - 0.05F * multiplier) < 0.00001F; }

    private void capture(Minecraft mc, String name) throws Exception {
        try (var image = Screenshot.takeScreenshot(mc.getMainRenderTarget())) { image.writeToFile(directory.resolve(name)); }
    }

    private boolean captureFlight(Minecraft mc, String mode) throws Exception {
        int tick = mc.player.tickCount;
        if (tick - lastFrameTick < 4) return false;
        capture(mc, mode + "-" + String.format("%02d", frame) + ".png");
        double speed = previousFramePosition == null ? 0
                : mc.player.position().distanceTo(previousFramePosition) / (tick - previousFrameTick);
        motion.append(mode).append(',').append(frame).append(',').append(tick).append(',').append(speed).append('\n');
        previousFramePosition = mc.player.position();
        previousFrameTick = lastFrameTick = tick;
        return frame++ >= 32;
    }

    private void finish(Minecraft mc, Throwable failure) {
        done = true;
        if (failure != null) failure.printStackTrace();
        try {
            if (directory != null) {
                Files.writeString(directory.resolve("motion.csv"), motion);
                Files.writeString(directory.resolve("checks.json"),
                        "{\"status\":\"" + (failure == null ? "PASS" : "FAIL") + "\",\"step\":" + step
                                + ",\"lowSpeedFrames\":" + lowSpeedFrames + ",\"highSpeedFrames\":" + highSpeedFrames + "}");
            }
        } catch (Exception error) { throw new IllegalStateException(error); }
        finally { mc.stop(); }
    }
}
