package com.gtl.enhancedcore.audit;

import com.gtl.enhancedcore.client.item.AstralFlightVisuals;
import com.gtl.enhancedcore.client.item.AstralWingTrails;
import com.gtl.enhancedcore.common.data.GTLEnhancedcoreItems;
import com.gtl.enhancedcore.common.item.AstralWings;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.protocol.game.ServerboundPlayerAbilitiesPacket;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.*;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.fml.common.Mod;

import java.net.ServerSocket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Paired launcher, integrated server and one remote LAN client in separate game directories. */
@Mod("enhancedcore_audit")
public final class AstralWingsRemoteChecks {
    private static final String FLYER = "OrbitalFlyer";
    private static final String OBSERVER = "OrbitalObserver";
    private final String role = System.getProperty("gtl.orbital.wingsRole", "");
    private final Map<String, Object> evidence = new LinkedHashMap<>();
    private Path shared, directory;
    private int stage, ticks;
    private int collecting;
    private long lastRemoteDraw;
    private Vec3 flightStart;
    private boolean observerSkinSet;
    private final long started = System.nanoTime();

    public AstralWingsRemoteChecks() {
        if (!role.isEmpty()) MinecraftForge.EVENT_BUS.addListener(this::tick);
        if (role.equals("observer")) MinecraftForge.EVENT_BUS.addListener(this::playerRendered);
    }

    private void playerRendered(net.minecraftforge.client.event.RenderPlayerEvent.Post event) {
        if (event.getEntity().getGameProfile().getName().equals(FLYER)) lastRemoteDraw = System.nanoTime();
    }

    private void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || stage < 0) return;
        var mc = Minecraft.getInstance();
        try {
            if (directory == null) {
                directory = mc.gameDirectory.toPath().toAbsolutePath().normalize();
                if (!Files.isRegularFile(directory.resolve("astral-remote.marker"))) throw new AssertionError("Missing isolation marker");
                shared = directory.resolveSibling(directory.getFileName() + "-link");
                if (role.equals("observer")) shared = directory.resolveSibling(directory.getFileName().toString().replaceFirst("-observer$", "-link"));
            }
            if (System.nanoTime() - started > 400_000_000_000L) throw new AssertionError("Timed out role=" + role + " stage=" + stage + " screen=" + mc.screen);
            if (mc.getOverlay() != null) return;
            ticks++;
            if (role.equals("host")) host(mc);
            else observer(mc);
        } catch (Throwable error) {
            error.printStackTrace();
            evidence.put("error", error.toString());
            finish(mc, "FAIL");
        }
    }

    private void host(Minecraft mc) throws Exception {
        if (stage == 0) {
            if (!(mc.screen instanceof TitleScreen)) return;
            var rules = new GameRules();
            rules.getRule(GameRules.RULE_DAYLIGHT).set(false, null);
            mc.createWorldOpenFlows().createFreshLevel("astral-remote", new LevelSettings("Astral Remote", GameType.SURVIVAL,
                    false, Difficulty.PEACEFUL, true, rules, WorldDataConfiguration.DEFAULT), new WorldOptions(1220, false, false),
                    r -> r.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions());
            advance();
            return;
        }
        var server = mc.getSingleplayerServer();
        var player = mc.player;
        if (server == null || player == null) return;
        var id = player.getUUID();
        if (stage == 1) {
            int port;
            try (var socket = new ServerSocket(0, 1, java.net.InetAddress.getLoopbackAddress())) { port = socket.getLocalPort(); }
            if (!server.publishServer(GameType.SURVIVAL, false, port)) throw new AssertionError("Could not publish isolated LAN world");
            Files.writeString(shared.resolve("port"), Integer.toString(port));
            mc.options.hideGui = true;
            advance();
        } else if (stage == 2 && Files.exists(shared.resolve("joined"))) {
            server.execute(() -> {
                var flyer = server.getPlayerList().getPlayer(id);
                var observer = server.getPlayerList().getPlayerByName(OBSERVER);
                observer.setGameMode(GameType.SPECTATOR);
                observer.teleportTo(flyer.serverLevel(), 5, 79, -11, 0, 0);
                flyer.teleportTo(flyer.serverLevel(), 0.5, 76, 0.5, 0, 0);
                flyer.serverLevel().setDayTime(6000);
                flyer.setItemSlot(EquipmentSlot.CHEST, new ItemStack(GTLEnhancedcoreItems.ASTRAL_WINGS.get()));
            });
            advance();
        } else if (stage == 3 && player.getAbilities().mayfly && AstralWings.isEquipped(player)) {
            player.getAbilities().flying = true;
            player.connection.send(new ServerboundPlayerAbilitiesPacket(player.getAbilities()));
            flightStart = player.position();
            advance();
        } else if (stage == 4 && Files.exists(shared.resolve("hover"))) {
            mc.options.keyUp.setDown(true);
            mc.options.keySprint.setDown(true);
            advance();
        } else if (stage == 5) {
            player.setYRot(ticks * 5f);
            player.setXRot(24f);
            if (Files.exists(shared.resolve("boost"))) {
                evidence.put("flyerTravel", player.position().distanceTo(flightStart));
                mc.options.keyUp.setDown(false);
                mc.options.keySprint.setDown(false);
                advance();
            }
        } else if (stage == 6 && Files.exists(shared.resolve("released"))) {
            // Test the first-person model gate while the same normal wing item remains equipped.
            mc.options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON);
            player.setXRot(55f);
            player.xRotO = 55f;
            if (ticks < 8 || ticks % 5 != 0) return;
            capture(mc, "first-person");
            evidence.put("firstPersonCaptured", true);
            server.execute(() -> {
                var flyer = server.getPlayerList().getPlayer(id);
                flyer.getAbilities().flying = false;
                flyer.onUpdateAbilities();
                var floor = flyer.serverLevel().getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING,
                        (int) flyer.getX(), (int) flyer.getZ());
                flyer.teleportTo(flyer.serverLevel(), flyer.getX(), floor, flyer.getZ(), flyer.getYRot(), 0);
                server.getPlayerList().getPlayerByName(OBSERVER).teleportTo(flyer.serverLevel(),
                        flyer.getX()+5, floor+2, flyer.getZ()-6, 0, 0);
            });
            advance();
        } else if (stage == 7) {
            if (!player.getAbilities().flying && player.onGround()) mc.options.keyShift.setDown(true);
            if (Files.exists(shared.resolve("crouch"))) {
                mc.options.keyShift.setDown(false);
                server.execute(() -> {
                    var flyer = server.getPlayerList().getPlayer(id);
                    var water = flyer.blockPosition().above(4);
                    for (int x = -2; x <= 2; x++) for (int y = 0; y <= 2; y++) for (int z = -2; z <= 2; z++)
                        flyer.serverLevel().setBlockAndUpdate(water.offset(x, y, z), net.minecraft.world.level.block.Blocks.WATER.defaultBlockState());
                    flyer.teleportTo(flyer.serverLevel(), water.getX()+.5, water.getY()+.2, water.getZ()+.5, 0, 0);
                    server.getPlayerList().getPlayerByName(OBSERVER).teleportTo(flyer.serverLevel(),
                            water.getX()+4, water.getY()+2.5, water.getZ()-4, 0, 0);
                });
                advance();
            }
        } else if (stage == 8) {
            if (player.isInWater()) {
                mc.options.keySprint.setDown(true);
                mc.options.keyUp.setDown(true);
            }
            if (Files.exists(shared.resolve("swim"))) {
                mc.options.keySprint.setDown(false);
                mc.options.keyUp.setDown(false);
                server.execute(() -> {
                    var flyer = server.getPlayerList().getPlayer(id);
                    flyer.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.ELYTRA));
                    flyer.teleportTo(flyer.serverLevel(), flyer.getX()+16, flyer.getY()+25, flyer.getZ(), 0, 20);
                    server.getPlayerList().getPlayerByName(OBSERVER).teleportTo(flyer.serverLevel(),
                            flyer.getX()+4, flyer.getY()+3, flyer.getZ()-8, 0, 0);
                });
                advance();
            }
            if (ticks > 20 && ticks % 20 == 0 && player.isInWater()) {
                player.setSprinting(true);
                player.setYRot(player.getYRot() + 120);
            }
        } else if (stage == 9) {
            if (player.getItemBySlot(EquipmentSlot.CHEST).is(Items.ELYTRA) && !player.onGround() && !player.isFallFlying())
                player.connection.send(new net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket(player,
                        net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket.Action.START_FALL_FLYING));
            if (Files.exists(shared.resolve("elytra"))) advance();
        } else if (stage == 10 && Files.exists(shared.resolve("done"))) {
            finish(mc, "PASS");
        }
    }

    private void observer(Minecraft mc) throws Exception {
        if (stage == 0) {
            if (!(mc.screen instanceof TitleScreen) || !Files.exists(shared.resolve("port"))) return;
            var address = "127.0.0.1:" + Files.readString(shared.resolve("port"));
            ConnectScreen.startConnecting(mc.screen, mc, ServerAddress.parseString(address), new ServerData("AW Audit", address, true), false);
            advance();
            return;
        }
        if (mc.player == null || mc.level == null) return;
        if (stage == 1) {
            Files.writeString(shared.resolve("joined"), "1");
            mc.options.hideGui = true;
            advance();
        }
        if (mc.screen != null) return;
        var remote = mc.level.players().stream().filter(p -> p.getGameProfile().getName().equals(FLYER)).findFirst().orElse(null);
        if (remote == null || remote == mc.player) return;
        if (!observerSkinSet) {
            setOfflineSkinAndCape(mc, remote);
            observerSkinSet = true;
            evidence.put("remoteSlimModel", remote.getModelName());
            evidence.put("localSyntheticCape", remote.getCloakTextureLocation().toString());
        }
        var view = remote.getEyePosition().subtract(mc.player.getEyePosition());
        mc.player.setYRot((float) Math.toDegrees(Math.atan2(-view.x, view.z)));
        mc.player.setXRot((float) -Math.toDegrees(Math.atan2(view.y, view.horizontalDistance())));
        mc.player.yRotO = mc.player.getYRot();
        mc.player.xRotO = mc.player.getXRot();
        if (stage == 2 && ticks > 25 && AstralWings.isEquipped(remote) && !remote.onGround()) {
            evidence.put("remoteEquipment", remote.getItemBySlot(EquipmentSlot.CHEST).getItem().toString());
            evidence.put("remoteAirborneWingOpen", open(remote));
            if (open(remote) < .95f) return;
            record(mc, "hover");
        } else if (stage == 3 && AstralFlightVisuals.isBoosting(remote)
                && AstralFlightVisuals.poseProgress(remote, 1) > .85 && trailTips(remote) == 4) {
            evidence.put("remoteBoostHistoryTips", 4);
            record(mc, "boost");
        } else if (stage == 4 && !AstralFlightVisuals.isBoosting(remote)
                && AstralFlightVisuals.poseProgress(remote, 1) == 0 && trailTips(remote) == 0) {
            evidence.put("boostReleasedAndHistoryCleared", true);
            record(mc, "released");
        } else if (stage == 5 && view.length() < 12 && remote.isCrouching() && AstralWings.isEquipped(remote)) {
            record(mc, "crouch");
        } else if (stage == 6 && view.length() < 12 && remote.isSwimming() && AstralWings.isEquipped(remote)) {
            record(mc, "swim");
        } else if (stage == 7 && view.length() < 27 && remote.isFallFlying() && remote.getItemBySlot(EquipmentSlot.CHEST).is(Items.ELYTRA)
                && !AstralWings.isEquipped(remote) && trailTips(remote) == 0) {
            record(mc, "elytra");
            if (stage != 8) return;
            Files.writeString(shared.resolve("done"), "1");
            finish(mc, "PASS");
        }
    }

    private static float open(AbstractClientPlayer remote) throws Exception {
        var method = com.gtl.enhancedcore.client.item.AstralWingLayer.class.getDeclaredMethod(
                "openAmount", AbstractClientPlayer.class, float.class);
        method.setAccessible(true);
        return (float) method.invoke(null, remote, 1f);
    }

    @SuppressWarnings("unchecked")
    private static void setOfflineSkinAndCape(Minecraft mc, AbstractClientPlayer remote) throws Exception {
        var info = mc.getConnection().getPlayerInfo(remote.getUUID());
        if (info == null) throw new AssertionError("Remote skin metadata not present");
        // The isolated session does not contact Mojang. Give the normal renderer a local slim skin and cape.
        var textureField = java.util.Arrays.stream(info.getClass().getDeclaredFields())
                .filter(f -> f.getType() == Map.class).findFirst().orElseThrow();
        var skinField = java.util.Arrays.stream(info.getClass().getDeclaredFields())
                .filter(f -> f.getType() == String.class).findFirst().orElseThrow();
        textureField.setAccessible(true);
        skinField.setAccessible(true);
        var textures = (Map<com.mojang.authlib.minecraft.MinecraftProfileTexture.Type, net.minecraft.resources.ResourceLocation>) textureField.get(info);
        var cape = new com.mojang.blaze3d.platform.NativeImage(64, 32, true);
        cape.fillRect(0, 0, 64, 32, 0xff284ee9);
        cape.fillRect(4, 0, 3, 32, 0xfff5dc4b);
        textures.put(com.mojang.authlib.minecraft.MinecraftProfileTexture.Type.SKIN,
                new net.minecraft.resources.ResourceLocation("minecraft", "textures/entity/player/slim/alex.png"));
        textures.put(com.mojang.authlib.minecraft.MinecraftProfileTexture.Type.CAPE,
                mc.getTextureManager().register("orbital-audit-cape", new net.minecraft.client.renderer.texture.DynamicTexture(cape)));
        skinField.set(info, "slim");
    }

    private static int trailTips(AbstractClientPlayer remote) throws Exception {
        var tracks = AstralWingTrails.class.getDeclaredField("TRACKS");
        tracks.setAccessible(true);
        var track = ((Map<?, ?>) tracks.get(null)).get(remote);
        if (track == null) return 0;
        var points = track.getClass().getDeclaredField("points");
        points.setAccessible(true);
        var samples = (List<?>) points.get(track);
        if (samples.size() < 2) return -1;
        var tips = samples.getLast().getClass().getDeclaredField("tips");
        tips.setAccessible(true);
        return ((Vec3[]) tips.get(samples.getLast())).length;
    }

    private void advance() { stage++; ticks = 0; collecting = 0; }

    private void record(Minecraft mc, String name) throws Exception {
        if (++collecting < (name.equals("elytra") ? 2 : 4)
                || System.nanoTime() - lastRemoteDraw > 250_000_000L) return;
        capture(mc, name);
        evidence.put(name, true);
        Files.writeString(shared.resolve(name), "1");
        advance();
    }

    private void capture(Minecraft mc, String name) throws Exception {
        try (var image = Screenshot.takeScreenshot(mc.getMainRenderTarget())) { image.writeToFile(directory.resolve(name + ".png")); }
    }

    private void finish(Minecraft mc, String status) {
        evidence.put("status", status);
        evidence.put("stage", stage);
        try { Files.writeString(directory.resolve("checks.json"), new com.google.gson.GsonBuilder().setPrettyPrinting().create().toJson(evidence)); }
        catch (Exception e) { e.printStackTrace(); }
        stage = -1;
        mc.stop();
    }
}
