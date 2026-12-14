package com.gtl.enhancedcore.audit;

import com.gtl.enhancedcore.client.gui.ChangelogScreen;
import com.gtl.enhancedcore.client.plot.CreateWorldPlotScreen;
import com.gtl.enhancedcore.common.world.campus.CampusDeviceBlocks;
import com.gtl.enhancedcore.common.world.plot.CampusPresetRegistry;
import com.gtl.enhancedcore.common.world.plot.FileCampus;
import com.gtl.enhancedcore.common.world.plot.PlotChunkGenerator;
import com.gtl.enhancedcore.common.world.plot.PlotSettings;
import com.google.gson.Gson;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.fml.common.Mod;

@Mod("enhancedcore_audit")
public final class WoodlandCampusClientChecks {
    private static final String ID = "woodland_lakes_v2_refined";
    private static final String WORLD = "woodland-fresh";
    private static final String KEY = "gtl_enhancedcore.create_world_plot." + ID;
    private static final List<View> VIEWS = List.of(
            new View("woodland-junction", 1250, 39, 1253, 1216, 0, 1216),
            new View("woodland-greenway", 47, 27, 656, -15, 0, 634),
            new View("woodland-workshops", -335, 27, 770, -333, 0, 812),
            new View("woodland-collider", 435, 54, 765, 447, 0, 856),
            new View("woodland-machine-yard", -541, 10, 1294, -507, 1, 1338),
            new View("woodland-lakebed", 1693, 44, 844, 1739, -2, 779),
            new View("woodland-ancient-oak", 1476, 126, 803, 1757, 141, 726),
            new View("woodland-canopy", 1467, 217, 826, 1757, 149, 726));
    private record View(String name, double x, double y, double z, double tx, double ty, double tz) {}
    private Path root;
    private PlotSettings settings;
    private int phase, ticks, view, stable;
    private boolean done;

    public WoodlandCampusClientChecks() { MinecraftForge.EVENT_BUS.addListener(this::tick); }

    private void tick(TickEvent.ClientTickEvent event) {
        if (done || event.phase != TickEvent.Phase.END || !Boolean.getBoolean("gtl.enhancedcore.woodlandCampusAudit")) return;
        Minecraft mc = Minecraft.getInstance();
        try {
            if (++ticks > 6000) throw new IllegalStateException("Timed out at woodland stage " + phase + " view " + view);
            if (mc.getOverlay() != null) return;
            switch (phase) {
                case 0 -> {
                    if (mc.screen instanceof ChangelogScreen) { mc.screen.onClose(); return; }
                    if (!(mc.screen instanceof TitleScreen) || mc.level != null) return;
                    Path dir = mc.gameDirectory.toPath().toRealPath();
                    if (!Files.isRegularFile(dir.resolve("woodland-campus.marker")) || Files.exists(dir.resolve("saves/" + WORLD)))
                        throw new IllegalStateException("A fresh isolated instance is required");
                    root = dir;
                    Files.createDirectories(root.resolve("screenshots"));
                    settings = PlotSettings.fileCampus(ID);
                    for (String suffix : List.of("", "_hint", "_ae_hint", "_districts_hint", "_controller_hint", "_authored", "_materials"))
                        require(!Component.translatable(KEY + suffix).getString().equals(KEY + suffix), "Missing localized text " + suffix);
                    require(CampusPresetRegistry.creationDefinitions().stream().noneMatch(d -> d.id().equals("woodland_lakes_v2") || d.id().equals("woodland_lakes_v2_rebuilt")),
                            "Retired landscape still selectable for new creation");
                    Screen editor = new CreateWorldPlotScreen(mc.screen, settings, Component.translatable("gtl_enhancedcore.create_world_plot.title"),
                            Component.translatable("gtl_enhancedcore.create_world_plot.confirm"), ignored -> {});
                    mc.setScreen(editor);
                    String label = Component.translatable(KEY).getString();
                    var button = editor.children().stream().filter(AbstractWidget.class::isInstance).map(AbstractWidget.class::cast)
                            .filter(w -> w.getMessage().getString().equals(label)).findFirst().orElseThrow();
                    var content = CreateWorldPlotScreen.class.getDeclaredField("contentY");
                    content.setAccessible(true);
                    var scroll = CreateWorldPlotScreen.class.getDeclaredMethod("updateScroll", int.class);
                    scroll.setAccessible(true);
                    scroll.invoke(editor, ((Map<?,?>) content.get(editor)).get(button));
                    require(editor.mouseClicked(button.getX()+button.getWidth()/2.0, button.getY()+button.getHeight()/2.0, 0),
                            "Cannot select V2 in the production editor");
                    phase = 1; ticks = 0;
                }
                case 1 -> {
                    if (ticks < 85) return;
                    capture(mc, "woodland-creation");
                    var rules = new GameRules();
                    rules.getRule(GameRules.RULE_DAYLIGHT).set(false,null);
                    rules.getRule(GameRules.RULE_WEATHER_CYCLE).set(false,null);
                    rules.getRule(GameRules.RULE_RANDOMTICKING).set(0,null);
                    mc.createWorldOpenFlows().createFreshLevel(WORLD,
                            new LevelSettings("Woodland Lakes V2",GameType.CREATIVE,false,Difficulty.PEACEFUL,true,rules,
                                    WorldDataConfiguration.DEFAULT),new WorldOptions(885093L,false,false),
                            registry -> registry.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT)
                                    .value().createWorldDimensions().replaceOverworldGenerator(registry,
                                            new PlotChunkGenerator(registry.registryOrThrow(Registries.BIOME).getHolderOrThrow(Biomes.PLAINS),settings)));
                    phase = 2; ticks = 0;
                }
                case 2 -> {
                    if (mc.level == null || mc.player == null || mc.getSingleplayerServer() == null || mc.screen != null) return;
                    mc.options.hideGui = true;
                    move(mc);
                    phase = 3;
                }
                case 3 -> {
                    View v = VIEWS.get(view);
                    if (ticks < 85 || Math.abs(mc.player.getX()-v.x)>1 || Math.abs(mc.player.getZ()-v.z)>1) return;
                    int cx=(int)v.tx>>4, cz=(int)v.tz>>4;
                    for (int x=cx-1; x<=cx+1; x++) for (int z=cz-1; z<=cz+1; z++) if (!mc.level.hasChunk(x,z)) return;
                    stable = mc.levelRenderer.hasRenderedAllChunks() && mc.levelRenderer.countRenderedChunks()>16 ? stable+1 : 0;
                    if (stable < 10) return;
                    sample(mc, v.name);
                    capture(mc, v.name);
                    if (++view < VIEWS.size()) move(mc);
                    else {
                        mc.level.disconnect();
                        mc.clearLevel();
                        finish(mc, "PASS", "");
                    }
                }
            }
        } catch (Throwable failure) {
            failure.printStackTrace();
            finish(mc,"FAIL",failure.toString());
        }
    }

    private void move(Minecraft mc) {
        View v=VIEWS.get(view);
        ticks=stable=0;
        int distance = v.name.equals("woodland-ancient-oak") || v.name.equals("woodland-canopy") ? 28 : 10;
        if (mc.options.renderDistance().get() != distance) {
            mc.options.renderDistance().set(distance);
            mc.options.broadcastOptions();
        }
        var server=mc.getSingleplayerServer();
        server.execute(() -> {
            server.getPlayerList().setViewDistance(distance);
            server.getPlayerList().setSimulationDistance(5);
            var player=server.getPlayerList().getPlayers().getFirst();
            player.setGameMode(GameType.SPECTATOR);
            player.serverLevel().setDayTime(3500L);
            double dx=v.tx-v.x, dy=v.ty-v.y, dz=v.tz-v.z;
            player.teleportTo(player.serverLevel(),v.x,settings.surfaceY()+v.y,v.z,
                    (float)Math.toDegrees(Math.atan2(-dx,dz)),(float)-Math.toDegrees(Math.atan2(dy,Math.hypot(dx,dz))));
        });
    }

    private void sample(Minecraft mc, String name) {
        int y=settings.surfaceY();
        if (name.equals("woodland-junction")) {
            for (var p : List.of(new BlockPos(1216,y,1216), new BlockPos(1205,y,1205), new BlockPos(1230,y,1230)))
                require(mc.level.getBlockState(p).is(Blocks.GRAY_CONCRETE), "Road join is not flush at " + p);
        } else if (name.equals("woodland-greenway")) {
            require(mc.level.getBlockState(new BlockPos(0,y,634)).is(Blocks.LIGHT_GRAY_CONCRETE),"Missing trail crosswalk");
            for (int x : new int[] { -16, 16 })
                require(mc.level.getBlockState(new BlockPos(x,y,634)).is(Blocks.CUT_SANDSTONE),"Missing curb cut");
        } else if (name.equals("woodland-machine-yard")) {
            var plot = FileCampus.of(ID).plots().stream().filter(p -> p.id().equals("gtceu:mage_assembler"))
                    .findFirst().orElseThrow();
            for (int x=plot.controllerX()-5; x<=plot.controllerX()+5; x++)
                for (int z=plot.z()-28; z<plot.z(); z++)
                    for (int height=1; height<=8; height++)
                        require(mc.level.getBlockState(new BlockPos(x,y+height,z)).isAir(),"Machine access apron obstructed");
            require(mc.level.getBlockState(new BlockPos(plot.controllerX(),y+plot.controllerY(),plot.controllerZ()))
                    .is(CampusDeviceBlocks.VIRTUAL_MARKER.get()),"Machine controller marker moved or missing");
        } else if (name.equals("woodland-ancient-oak")) {
            require(mc.level.getBlockState(new BlockPos(1757,y+5,726)).is(Blocks.OAK_WOOD),"Landmark trunk missing");
            require(mc.level.getBlockState(new BlockPos(1769,y+285,719)).is(Blocks.OAK_LEAVES)
                    || mc.level.getBlockState(new BlockPos(1745,y+285,719)).is(Blocks.OAK_LEAVES),"Landmark canopy clipped");
        }
    }

    private void capture(Minecraft mc, String name) throws Exception {
        try (var image=Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
            image.writeToFile(root.resolve("screenshots/"+name+".png"));
        }
    }

    private static void require(boolean condition, String reason) {
        if (!condition) throw new IllegalStateException(reason);
    }

    private void finish(Minecraft mc, String status, String failure) {
        done=true;
        if (root!=null) try {
            Files.writeString(root.resolve("woodland-campus-checks.json"),new Gson().toJson(Map.of("status",status,"failure",failure)));
        } catch (Exception error) { error.printStackTrace(); }
        mc.stop();
    }
}
