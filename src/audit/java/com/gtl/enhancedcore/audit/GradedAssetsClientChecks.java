package com.gtl.enhancedcore.audit;

import com.google.gson.Gson;
import com.gtl.enhancedcore.client.renderer.*;
import com.gtl.enhancedcore.common.structure.OrbitalMachineShell.Spec;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.*;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;

/** A frozen camera and animation clock for comparisons inside a fresh, isolated client world. */
@Mod("enhancedcore_audit")
public final class GradedAssetsClientChecks {
    private static final String WORLD = "asset-check";
    private boolean created, done;
    private int index, waited;
    private final List<View> views = new ArrayList<>();
    private final Map<String,Object> results = new LinkedHashMap<>();
    private interface Draw { void draw(Matrix4f view, Matrix4f axes, Matrix4f projection, int shot); }
    private record View(String name, MachineResidency.Asset<?> asset, float radius, Draw draw) {}

    public GradedAssetsClientChecks() {
        MinecraftForge.EVENT_BUS.addListener(this::tick);
    }

    private void register() {
        views.add(new View("eye_of_harmony", HarmonyRenderer.RESIDENT, 128,
                (v,b,p,i) -> HarmonyRenderer.draw(v,b,p,1,47+90L*i,.5f,1,3)));
        views.add(new View("arcanic_astrograph", AstrographRenderer.RESIDENT, 154,
                (v,b,p,i) -> AstrographRenderer.draw(v,b,p,1,126+39L*i,.5f,1,.12f,.9f,3)));
        views.add(new View("forge_of_the_antichrist", ThroneRenderer.RESIDENT, 104,
                (v,b,p,i) -> ThroneRenderer.preview(0,v,b,p)));
        views.add(new View("door_of_create", GateRenderer.RESIDENT, 128,
                (v,b,p,i) -> GateRenderer.draw(v,b,p,1,182+40L*i,.5f,1,3)));
        views.add(new View("space_infinity_integrated_ore_processor", MeridianRenderer.RESIDENT, 88,
                (v,b,p,i) -> MeridianRenderer.preview(v,b,p)));
        views.add(new View("weather_anchor", WeatherAnchorRenderer.RESIDENT, 94,
                (v,b,p,i) -> WeatherAnchorRenderer.preview(v,b,p)));
        views.add(new View("stellar_shores", StellarVortexRenderer.RESIDENT, 255,
                (v,b,p,i) -> StellarVortexRenderer.preview(v,b,p)));
        for (var spec : List.of(Spec.DRAGON,Spec.BOILER,Spec.STRIPPER,Spec.FUSION,Spec.FACTORY)) {
            float radius = switch (spec) {
                case FACTORY -> 44;
                case BOILER -> 85;
                default -> 165;
            };
            views.add(new View(spec.id.getPath(), OrbitalRenderer.previewAsset(spec), radius,
                    (v,b,p,i) -> OrbitalRenderer.preview(spec,v,b,p)));
        }
    }

    private void tick(TickEvent.RenderTickEvent event) {
        if (done || event.phase != TickEvent.Phase.END || !Boolean.getBoolean("gtl.graded.audit")) return;
        Minecraft mc = Minecraft.getInstance();
        Path root = mc.gameDirectory.toPath();
        if (!Files.isRegularFile(root.resolve("graded.marker"))) return;
        try {
            if (!created) {
                if (!(mc.screen instanceof TitleScreen) || mc.getOverlay()!=null) return;
                if (Files.exists(root.resolve("saves").resolve(WORLD))) throw new IllegalStateException("Fresh world required");
                created = true;
                mc.createWorldOpenFlows().createFreshLevel(WORLD, new LevelSettings(WORLD, GameType.CREATIVE, false,
                        Difficulty.PEACEFUL, true, new GameRules(), WorldDataConfiguration.DEFAULT),
                        new WorldOptions(20261219L,false,false), r -> r.registryOrThrow(Registries.WORLD_PRESET)
                        .getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions());
                return;
            }
            if (mc.level == null || mc.player == null || mc.getOverlay()!=null || mc.player.tickCount < 35) return;
            if (views.isEmpty()) register();
            if (index == views.size()*2) {
                done = true;
                Files.writeString(root.resolve("graded.json"),new Gson().toJson(Map.of("status","PASS","views",results)));
                mc.stop();
                return;
            }
            var tile = views.get(index / 2);
            tile.asset.preparePreview();
            var progress = MachineResidency.progress().stream().filter(x -> x.atlas().endsWith("/"+tile.name+".png"))
                    .findFirst().orElse(null);
            if (++waited > 3600 || progress != null && progress.failed())
                throw new IllegalStateException("Cannot load "+tile.name+" "+ MachineResidency.progress());
            if (progress == null || !progress.live() || progress.maps()!=progress.total()) return;
            waited = 0;
            int i=index%2;
            String key = tile.name+"-"+i;
            var target = new TextureTarget(1440,1080,true,false);
            try {
                target.setClearColor(.065f,.082f,.12f,1f);
                RenderSystem.disableScissor();
                target.clear(false);
                target.bindWrite(true);
                float h = tile.radius * (i==0 ? 1.05f : .41f);
                var basis = new Matrix4f();
                var view = new Matrix4f().translate(0,0,-500).rotateX(i==0?.36f:.16f).rotateY(i==0?-.61f:.18f);
                var proj = new Matrix4f().setOrtho(-h*4/3,h*4/3,-h,h,1,1200);
                tile.draw.draw(view,basis,proj,i);
                try (var image=Screenshot.takeScreenshot(target)) {
                    image.writeToFile(root.resolve(key+".png"));
                }
                results.put(key, progress);
                System.out.println("GRADED CAPTURE "+key+" "+progress);
                index++;
            } finally {
                target.destroyBuffers();
                mc.getMainRenderTarget().bindWrite(true);
            }
        } catch (Throwable error) {
            done = true;
            error.printStackTrace();
            try { Files.writeString(root.resolve("graded.json"), new Gson().toJson(Map.of("status","FAIL","error", error.toString()))); }
            catch (Exception ex) { error.addSuppressed(ex); }
            mc.stop();
        }
    }
}
