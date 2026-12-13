package com.gtl.enhancedcore.audit;

import com.google.gson.Gson;
import com.gtl.enhancedcore.client.plot.CreateWorldPlotScreen;
import com.gtl.enhancedcore.common.world.plot.FileCampus;
import com.gtl.enhancedcore.common.world.plot.PlotChunkGenerator;
import com.gtl.enhancedcore.common.world.plot.PlotLayout;
import com.gtl.enhancedcore.common.world.plot.PlotSettings;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;

/** A single muted scenery visit: existing reservations, complete bridges, court grass and lake shores. */
@Mod("enhancedcore_audit")
public final class NaturalWoodlandClientChecks {
    private static final String ID="natural_woodland_v4", WORLD="natural-woodland-polished";
    private static final boolean SHORE_ONLY=Boolean.getBoolean("gtl.enhancedcore.naturalWoodlandShoreOnly");
    private record View(String name, double x, double y, double z, double targetX, double targetY, double targetZ) {}
    private record Bridge(int style, int x, int z, int span, boolean vertical) {
        View view() {
            double along=span*.7+14, side=span*.8+24;
            return new View("bridge-"+style,x+(vertical ? -along : side),span>=30 ? 23 : 16,
                    z+(vertical ? side : -along),x,2,z);
        }
        BlockPos point(int along, int y, int across, int ground) {
            return new BlockPos(x+(vertical ? along : across),ground+y,z+(vertical ? across : along));
        }
    }
    private static final List<Bridge> BRIDGES=SHORE_ONLY ? List.of() : List.of(
            new Bridge(109,-334,159,13,true), new Bridge(110,-201,327,15,false),
            new Bridge(112,-201,910,26,false), new Bridge(116,117,328,15,false),
            new Bridge(121,703,-871,42,false), new Bridge(123,750,92,22,true),
            new Bridge(124,797,-304,25,false), new Bridge(126,874,-599,40,true),
            new Bridge(128,919,-201,22,true), new Bridge(129,931,560,17,true));
    private static final View SHORE=new View("lake-terrace",-327,9,98,-334,0,70);
    private static final List<View> DETAILS=SHORE_ONLY ? List.of(SHORE) : List.of(
            new View("court-meadow",713,21,808,754,0,775),
            SHORE,
            new View("forest-pavilion",-681,16,-831,-705,4,-856),
            new View("timber-pavilion",880,15,859,857,4,832),
            new View("street-garden",-781,17,334,-801,2,312));
    private Path dir;
    private CreateWorldPlotScreen editor;
    private PlotSettings settings;
    private int phase, ticks, stable, viewIndex;
    private View view;
    private boolean done;

    public NaturalWoodlandClientChecks() { MinecraftForge.EVENT_BUS.addListener(this::tick); }

    private void tick(TickEvent.ClientTickEvent event) {
        if (done || event.phase!=TickEvent.Phase.END || !Boolean.getBoolean("gtl.enhancedcore.naturalWoodlandClient")) return;
        var mc=Minecraft.getInstance();
        if (mc.getOverlay()!=null) return;
        try {
            if (++ticks>3200) throw new IllegalStateException("Timed out at phase "+phase+" view "+viewIndex);
            switch (phase) {
                case 0 -> {
                    if (mc.screen==null || mc.level!=null) return;
                    dir=mc.gameDirectory.toPath();
                    require(Files.isRegularFile(dir.resolve("natural-woodland.marker")) && !Files.exists(dir.resolve("saves/"+WORLD)),"Fresh instance required");
                    require(Files.readAllLines(dir.resolve("options.txt")).stream().filter(s -> s.startsWith("soundCategory_master:"))
                            .toList().equals(List.of("soundCategory_master:0.0")),"Client must remain muted");
                    Files.createDirectories(dir.resolve("screenshots"));
                    mc.options.guiScale().set(2);
                    GLFW.glfwSetWindowSize(mc.getWindow().getWindow(),1280,800); mc.resizeDisplay();
                    editor=new CreateWorldPlotScreen(mc.screen,PlotSettings.defaults(),Component.translatable("gtl_enhancedcore.create_world_plot.title"),
                            Component.translatable("gtl_enhancedcore.create_world_plot.confirm"),ignored -> {});
                    mc.setScreen(editor); advance();
                }
                case 1 -> {
                    if (ticks<15) return;
                    String label=Component.translatable("gtl_enhancedcore.create_world_plot."+ID).getString();
                    Screen screen=editor;
                    var option=screen.children().stream().filter(AbstractWidget.class::isInstance).map(AbstractWidget.class::cast)
                            .filter(w -> w.getMessage().getString().equals(label)).findFirst().orElseThrow();
                    require(screen.mouseClicked(option.getX()+option.getWidth()/2.0,option.getY()+option.getHeight()/2.0,0),"Cannot select preset");
                    advance();
                }
                case 2 -> {
                    var field=CreateWorldPlotScreen.class.getDeclaredField("draft"); field.setAccessible(true);
                    settings=(PlotSettings)field.get(editor);
                    if (!settings.campusPresetId().equals(ID) || ticks<30) return;
                    var park=FileCampus.of(ID); var previous=FileCampus.of("natural_woodland_v3");
                    require(park.plots().size()==216 && park.plots().equals(previous.plots()) && park.markers().equals(previous.markers()),"Existing reservations changed");
                    var rules=new GameRules();
                    rules.getRule(GameRules.RULE_DAYLIGHT).set(false,null);
                    rules.getRule(GameRules.RULE_WEATHER_CYCLE).set(false,null);
                    rules.getRule(GameRules.RULE_RANDOMTICKING).set(0,null);
                    mc.createWorldOpenFlows().createFreshLevel(WORLD,new LevelSettings("Natural Woodland Park",GameType.CREATIVE,
                                    false,Difficulty.PEACEFUL,true,rules,WorldDataConfiguration.DEFAULT),new WorldOptions(4122026L,false,false),
                            registry -> registry.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT)
                                    .value().createWorldDimensions().replaceOverworldGenerator(registry,
                                            new PlotChunkGenerator(registry.registryOrThrow(Registries.BIOME).getHolderOrThrow(Biomes.PLAINS),settings)));
                    advance();
                }
                case 3 -> {
                    if (mc.level==null || mc.player==null || mc.getSingleplayerServer()==null || mc.screen!=null) return;
                    mc.options.hideGui=true; nextView(mc); advance();
                }
                case 4 -> {
                    if (!rendered(mc)) return;
                    capture(mc,view.name());
                    if (viewIndex<BRIDGES.size()) inspectBridge(mc,BRIDGES.get(viewIndex));
                    if (view.name().equals("court-meadow")) inspectMeadow(mc);
                    viewIndex++;
                    if (viewIndex==BRIDGES.size()+DETAILS.size()) {
                        mc.level.disconnect(); mc.clearLevel(); finish(mc,"PASS","");
                    } else { nextView(mc); ticks=0; stable=0; }
                }
            }
        } catch (Throwable failure) { failure.printStackTrace(); finish(mc,"FAIL",failure.toString()); }
    }

    private void inspectBridge(Minecraft mc,Bridge bridge) {
        double previous=0;
        int ground=settings.surfaceY();
        for (int x=-bridge.span()-7;x<=bridge.span()+7;x++) {
            double height=0;
            for (int y=1;y<=8;y++) {
                var pos=bridge.point(x,y,0,ground); var state=mc.level.getBlockState(pos);
                require(!state.getBlock().toString().contains("trapdoor"),"Unattached bridge decoration remains");
                var shape=state.getCollisionShape(mc.level,pos);
                if (!shape.isEmpty()) height=Math.max(height,y-1+shape.max(net.minecraft.core.Direction.Axis.Y));
            }
            require(height>0 && (x==-bridge.span()-7 || Math.abs(height-previous)<=.501),"Broken bridge grade at "+bridge.style()+":"+x);
            previous=height;
        }
    }
    private void inspectMeadow(Minecraft mc) {
        int planted=0;
        for (int z=772;z<=780;z++) for (int x=740;x<=750;x++)
            if (!mc.level.getBlockState(new BlockPos(x,settings.surfaceY()+1,z)).isAir()) planted++;
        require(planted>8,"Court fringe is still bare");
        var station=FileCampus.of(ID).plots().stream().filter(p -> p.id().equals("gtladditions:light_hunter_space_station") && p.slotIndex()==1)
                .findFirst().orElseThrow();
        for (int z=station.z();z<=station.maxZ();z+=12) for (int x=station.x();x<=station.maxX();x+=18)
            require(PlotLayout.blockIdAt(settings,x,settings.surfaceY()+1,z).equals("minecraft:air"),"Plants entered machine floor");
    }
    private void nextView(Minecraft mc) {
        view=viewIndex<BRIDGES.size() ? BRIDGES.get(viewIndex).view() : DETAILS.get(viewIndex-BRIDGES.size());
        var server=mc.getSingleplayerServer();
        server.execute(() -> {
            server.getPlayerList().setViewDistance(8);
            var player=server.getPlayerList().getPlayers().getFirst();
            player.setGameMode(GameType.SPECTATOR); player.serverLevel().setDayTime(3500);
            player.teleportTo(player.serverLevel(),view.x(),settings.surfaceY()+view.y(),view.z(),
                    (float)Math.toDegrees(Math.atan2(view.x()-view.targetX(),view.targetZ()-view.z())),
                    (float)Math.toDegrees(Math.atan2(view.y()-view.targetY(),Math.hypot(view.targetX()-view.x(),view.targetZ()-view.z()))));
        });
    }
    private boolean rendered(Minecraft mc) {
        if (ticks<85 || Math.abs(mc.player.getX()-view.x())>1 || Math.abs(mc.player.getZ()-view.z())>1) return false;
        if (!mc.level.hasChunk((int)view.targetX()>>4,(int)view.targetZ()>>4)) return false;
        stable=mc.levelRenderer.hasRenderedAllChunks() && mc.levelRenderer.countRenderedChunks()>16 ? stable+1 : 0;
        return stable>=8;
    }
    private void advance() { phase++; ticks=0; stable=0; }
    private void capture(Minecraft mc,String file) throws Exception {
        try (var image=Screenshot.takeScreenshot(mc.getMainRenderTarget())) { image.writeToFile(dir.resolve("screenshots/"+file+".png")); }
    }
    private void finish(Minecraft mc,String status,String failure) {
        done=true;
        if (dir!=null) try { Files.writeString(dir.resolve("survey-checks.json"),new Gson().toJson(Map.of("status",status,"failure",failure,"preset",ID))); }
        catch (Exception error) { error.printStackTrace(); }
        mc.stop();
    }
    private static void require(boolean ok,String reason) { if (!ok) throw new IllegalStateException(reason); }
}
