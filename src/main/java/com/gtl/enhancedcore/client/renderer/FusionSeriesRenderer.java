// Reconstructed from the project’s 7.8.24 release (e6053e4b); see docs/核心源码恢复.md.
package com.gtl.enhancedcore.client.renderer;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine;
import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.client.config.GalaxyEffectSettings;
import com.gtl.enhancedcore.client.preview.FormedMachinePreview;
import com.gtl.enhancedcore.client.preview.FormedMachinePreview.SceneAccess;
import com.gtl.enhancedcore.client.renderer.MachineResidency.Asset;
import com.gtl.enhancedcore.client.renderer.MachineTexture.Spec;
import com.gtl.enhancedcore.common.machine.FusionSeriesVisual;
import com.gtl.enhancedcore.common.machine.Frs1Clock.Reactor;
import com.gtl.enhancedcore.common.machine.Frs1Clock.Rotor;
import com.gtl.enhancedcore.common.structure.Frs1Contacts;
import com.gtl.enhancedcore.common.structure.DraconicModel.Placement;
import com.lowdragmc.lowdraglib.gui.widget.SceneWidget;
import com.lowdragmc.lowdraglib.utils.TrackedDummyWorld;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceProvider;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterShadersEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.level.LevelEvent.Unload;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;
import org.gtlcore.gtlcore.api.machine.IGTLRenderDisabled;
import org.joml.Matrix4f;
import org.joml.Vector3f;

@EventBusSubscriber(
    modid = "gtl_enhancedcore",
    value = {Dist.CLIENT}
)
public final class FusionSeriesRenderer {
    private static final String NAME = "fusion_reactor_series";
    private static final ResourceLocation TARGET = GTLEnhancedcore.id("fusion_reactor_series");
    private static final String MESH_SHA = "e989ad8e8aa365b229609330c38ef2e9ec2b9b2578199ad84ffd1866fa55997a";
    private static final String LAYOUT_SHA = "cf2bbcbfd2b3c4b7a4cb0c791e611d0908e0d5bd7608cf2a69348aa8bd18ed53";
    private static final int[] STAGE = new int[]{1, 1, 1, 2, 2, 2, 3, 3, 4, 4, 5, 5, 5};
    private static final int[] MODE = new int[]{0, 1, 2, 0, 1, 2, 0, 2, 0, 2, 0, 1, 2};
    private static final int[] SPIN = new int[]{0, 1, -2, 0, -1, 0, 0, 0, 0, 0, 0, -1, 1};
    private static final int[] AIR = new int[]{563, 528, 1037, 454, 564};
    private static final int[] RX = new int[]{9, 12, 18, 18, 19};
    private static final int[] MINZ = new int[]{-18, -20, -20, -26, -26};
    private static final int[] MAXZ = new int[]{0, 2, 2, 2, 2};
    private static final int[] HEIGHT = new int[]{8, 13, 19, 24, 31};
    private static final Asset<FusionSeriesRenderer.Model> ASSET = new Asset<>(
        FusionSeriesRenderer.Model::new, var0 -> {}, 1, Spec.mip(GTLEnhancedcore.id("textures/formed/fusion_reactor_series.png"), 6)
    );
    private static final Map<FusionSeriesVisual, FusionSeriesRenderer.Motion> CLOCKS = new WeakHashMap<>();
    private static ShaderInstance program;

    private FusionSeriesRenderer() {
    }

    private static JsonObject json(ResourceProvider var0, String var1) throws IOException {
        JsonObject var3;
        try (InputStreamReader var2 = new InputStreamReader(
                var0.open(GTLEnhancedcore.id("formed_metadata/fusion_reactor_series" + var1)), StandardCharsets.UTF_8
            )) {
            var3 = JsonParser.parseReader(var2).getAsJsonObject();
        }

        return var3;
    }

    private static Placement placement(WorkableMultiblockMachine var0) {
        return Frs1Contacts.placement(var0);
    }

    private static AABB bounds(Placement var0, int var1) {
        int var2 = var1 - 1;
        int var3 = RX[var2];
        Vector3f var4 = new Vector3f();
        Vector3f var5 = new Vector3f();
        var0.basis()
            .transformAab(
                new Vector3f(-var3 - 0.5F, -1.5F, MINZ[var2] - 0.5F), new Vector3f(var3 + 0.5F, HEIGHT[var1 - 1] - 0.5F, MAXZ[var2] + 0.5F), var4, var5
            );
        return new AABB(var4.x, var4.y, var4.z, var5.x, var5.y, var5.z).move(var0.center());
    }

    public static boolean prepareFrsPreview() {
        return ASSET.preparePreview();
    }

    public static void configureFrsPreview(SceneWidget var0, MultiblockControllerMachine var1, int var2, int var3) {
        if (var0.getRenderer().world instanceof TrackedDummyWorld && var1.getLevel() instanceof TrackedDummyWorld) {
            SceneAccess var4 = (SceneAccess)var0.getRenderer();
            var4.enhanced$setFormedModel(null, -1);
            var4.enhanced$setTierFrame(null);
            if (var2 == -1 && var3 >= 1 && var3 <= 5 && var1.isFormed()) {
                Placement var5 = Frs1Contacts.placement(var1);
                AABB var6 = bounds(var5, var3);
                var4.enhanced$setFormedModel(
                    () -> {
                        FusionSeriesRenderer.Model var2x = ASSET.model();
                        if (var2x != null && program != null) {
                            Vec3 var3x = var5.center();
                            Matrix4f var4x = new Matrix4f(RenderSystem.getModelViewMatrix())
                                .translate((float)var3x.x, (float)var3x.y, (float)var3x.z)
                                .mul(var5.basis());

                            try (GiantMachinePass var5x = new GiantMachinePass()) {
                                var5x.bind(program, ASSET.texture(0), RenderSystem.getProjectionMatrix(), 1.0F);
                                program.safeGetUniform("ModelViewMat").set(var4x);
                                program.safeGetUniform("EyeLocal").set(23.0F, 30.0F, 33.0F);
                                program.safeGetUniform("KeyLocal").set(0.38F, 0.79F, -0.52F);
                                program.safeGetUniform("UpLocal").set(0.0F, 1.0F, 0.0F);
                                program.safeGetUniform("LightRGB").set(1.0F, 1.0F, 1.0F);
                                program.safeGetUniform("Phase").set(0.0F);
                                program.safeGetUniform("Load").set(0.0F);
                                program.safeGetUniform("Emission").set(1.0F);
                                program.safeGetUniform("Turns").set(0.0F);
                                program.apply();

                                for (int var6x = 0; var6x < var2x.meshes.length; var6x++) {
                                    if (STAGE[var6x] <= var3 && MODE[var6x] != 2) {
                                        var2x.meshes[var6x].draw();
                                    }
                                }
                            }
                        }
                    },
                    Math.max(0, (int)Math.ceil(var1.getPos().getY() - var6.minY))
                );
                var4.enhanced$setTierFrame(var6);
                FormedMachinePreview.refitTier(var0);
            }
        }
    }

    @SubscribeEvent
    public static void unload(Unload var0) {
        if (var0.getLevel() instanceof ClientLevel) {
            CLOCKS.clear();
        }
    }

    static void draw(RenderLevelStageEvent var0, Matrix4f var1, FusionSeriesVisual[] var2) {
        if (program != null && var2.length != 0) {
            Minecraft var3 = Minecraft.getInstance();
            ClientLevel var4 = var3.level;
            Vec3 var5 = var0.getCamera().getPosition();
            long var6 = var4.getGameTime();
            float var8 = var3.isPaused() ? 0.0F : Math.max(0.0F, Math.min(Math.nextDown(1.0F), var0.getPartialTick()));
            boolean var9 = GalaxyEffectSettings.quality() > 0;
            float var10 = var4.dimensionType().hasSkyLight() ? Math.min(1.0F, Math.max(0.0F, var4.getSkyDarken(var8))) : 0.0F;
            float var11 = var4.getTimeOfDay(var8) * (float) (Math.PI * 2);
            Vector3f var12 = new Vector3f(-((float)Math.sin(var11)), (float)Math.cos(var11), -0.29F).normalize();

            try (GiantMachinePass var13 = new GiantMachinePass()) {
                for (FusionSeriesVisual var17 : var2) {
                    if (var17 instanceof WorkableMultiblockMachine var18
                        && var18.getLevel() == var4
                        && !var18.getHolder().self().isRemoved()
                        && var18.isFormed()
                        && TARGET.equals(var18.getDefinition().getId())
                        && !IGTLRenderDisabled.isRenderDisabled(var18)) {
                        int var19 = var17.fusionVisualTier();
                        if (var19 > 0 && var19 <= 5) {
                            Placement var20 = placement(var18);
                            if (MachineView.visible(var0, bounds(var20, var19))) {
                                FusionSeriesRenderer.Model var21 = ASSET.model();
                                if (var21 == null) {
                                    CLOCKS.remove(var17);
                                } else {
                                    FusionSeriesRenderer.Motion var22 = CLOCKS.get(var17);
                                    if (var22 == null || var22.tier != var19 || !var20.equals(var22.site)) {
                                        var22 = new FusionSeriesRenderer.Motion(var20, var19, var21.required[var19 - 1]);
                                        CLOCKS.put(var17, var22);
                                    }

                                    if (var22.unobstructed(var4, var6)) {
                                        Rotor var23 = ((Reactor)var17).rotor(var6, var8);
                                        var22.phase = var23.turns(false, var6, var8);
                                        var22.load = var9 ? var23.load() : 0.0;
                                        render(var13, var21, var0, var1, var5, var12, var22, var10, var9);
                                    }
                                }
                            }
                        } else {
                            CLOCKS.remove(var17);
                        }
                    } else {
                        CLOCKS.remove(var17);
                    }
                }
            }
        }
    }

    private static void render(
        GiantMachinePass var0,
        FusionSeriesRenderer.Model var1,
        RenderLevelStageEvent var2,
        Matrix4f var3,
        Vec3 var4,
        Vector3f var5,
        FusionSeriesRenderer.Motion var6,
        float var7,
        boolean var8
    ) {
        Placement var9 = var6.site;
        Matrix4f var10 = var9.basis();
        Matrix4f var11 = var10.transpose3x3(new Matrix4f());
        Matrix4f var12 = new Matrix4f();
        GiantMachinePass.worldFrame(var12, var3, var4, var9.origin(), var10);
        var0.bind(program, ASSET.texture(0), var2.getProjectionMatrix(), 1.0F);
        program.safeGetUniform("ModelViewMat").set(var12);
        program.safeGetUniform("EyeLocal").set(var11.transformDirection(var4.subtract(var9.center()).toVector3f()));
        program.safeGetUniform("KeyLocal").set(var11.transformDirection(var5, new Vector3f()));
        program.safeGetUniform("UpLocal").set(var11.transformDirection(new Vector3f(0.0F, 1.0F, 0.0F)));
        float var13 = var7 * var6.sky;
        float var14 = var6.block;
        program.safeGetUniform("LightRGB")
            .set(
                Math.max(0.09F + 0.91F * var13, 0.99F * var14), Math.max(0.1F + 0.9F * var13, 0.83F * var14), Math.max(0.12F + 0.88F * var13, 0.65F * var14)
            );
        program.safeGetUniform("Phase").set((float)var6.phase);
        program.safeGetUniform("Load").set((float)var6.load);
        program.safeGetUniform("Emission").set(var8 ? 1.0F : 0.0F);

        for (int var15 = 0; var15 < var1.meshes.length; var15++) {
            if (STAGE[var15] <= var6.tier && (MODE[var15] != 2 || var8 && !(var6.load <= 0.025))) {
                program.safeGetUniform("Turns").set((float) SPIN[var15]);
                program.apply();
                var1.meshes[var15].draw();
            }
        }
    }

    private static final class Model {
        final ShmMesh[] meshes = new ShmMesh[FusionSeriesRenderer.STAGE.length];
        final BlockPos[][] required = new BlockPos[FusionSeriesRenderer.AIR.length][];

        Model(MachineUpload<FusionSeriesRenderer.Model> var1) throws IOException {
            JsonObject var2 = FusionSeriesRenderer.json(var1, ".json");
            JsonObject var3 = FusionSeriesRenderer.json(var1, ".cells.json");
            if ("FRS-1".equals(var2.get("revision").getAsString())
                && "FRS-01".equals(var2.get("schema").getAsString())
                && "FRS-01".equals(var3.get("schema").getAsString())
                && FusionSeriesRenderer.TARGET.toString().equals(var2.get("machine").getAsString())
                && FusionSeriesRenderer.TARGET.toString().equals(var3.get("machine").getAsString())
                && "e989ad8e8aa365b229609330c38ef2e9ec2b9b2578199ad84ffd1866fa55997a".equals(var2.get("sha256").getAsString())
                && "e989ad8e8aa365b229609330c38ef2e9ec2b9b2578199ad84ffd1866fa55997a".equals(var3.get("meshSHA").getAsString())
                && "cf2bbcbfd2b3c4b7a4cb0c791e611d0908e0d5bd7608cf2a69348aa8bd18ed53".equals(var3.get("layoutSHA").getAsString())) {
                JsonArray var4 = var2.getAsJsonArray("groups");
                if (var4.size() != FusionSeriesRenderer.STAGE.length) {
                    throw new IOException("Wrong FRS batch count");
                } else {
                    var1.check();
                    DirectSeriesMeshIntegrity.read(
                        var1.open(GTLEnhancedcore.id("models/formed/fusion_reactor_series.bin.gz")),
                        2200000,
                        7929350,
                        "674609f4ca1494f9251131481872861518590b496519ebee9e8d869e5a2d00b7",
                        var3x -> {
                            int var4x = 0;
                            if (var3x.readInt() == 1397247281
                                && var3x.readUnsignedShort() == this.meshes.length
                                && var3x.readUnsignedShort() == this.meshes.length
                                && var3x.readUnsignedShort() == 0) {
                                for (int var5x = 0; var5x < this.meshes.length; var5x++) {
                                    var1.check();
                                    JsonObject var6x = var4.get(var5x).getAsJsonObject();
                                    this.meshes[var5x] = ShmMesh.read(var3x, var1);
                                    int var7x = this.meshes[var5x].indexCount() / 3;
                                    var4x += var7x;
                                    if (var6x.get("tier").getAsInt() != FusionSeriesRenderer.STAGE[var5x]
                                        || var6x.get("mode").getAsInt() != FusionSeriesRenderer.MODE[var5x]
                                        || var6x.get("turns").getAsInt() != FusionSeriesRenderer.SPIN[var5x]
                                        || var6x.get("triangles").getAsInt() != var7x) {
                                        throw new IOException("FRS-01 batch mismatch " + var5x);
                                    }
                                }

                                if (var4x != 180504) {
                                    throw new IOException("Invalid FRS-01 trailer");
                                }
                            } else {
                                throw new IOException("Invalid FRS-01 SHM1 header");
                            }
                        }
                    );
                    var1.check();
                    JsonArray var5 = var3.getAsJsonArray("stages");
                    if (var5.size() != FusionSeriesRenderer.AIR.length) {
                        throw new IOException("FRS-01 clearance count");
                    } else {
                        ArrayList<BlockPos> var6 = new ArrayList<>();
                        HashSet<BlockPos> var7 = new HashSet<>();

                        for (int var8 = 0; var8 < FusionSeriesRenderer.AIR.length; var8++) {
                            JsonArray var9 = var5.get(var8).getAsJsonArray();
                            if (var9.size() != FusionSeriesRenderer.AIR[var8]) {
                                throw new IOException("FRS-01 clearance stage " + (var8 + 1));
                            }

                            for (JsonElement var11 : var9) {
                                JsonArray var12 = var11.getAsJsonArray();
                                if (var12.size() != 3) {
                                    throw new IOException("FRS-01 bad cell");
                                }

                                int var13 = var12.get(0).getAsInt();
                                int var14 = var12.get(1).getAsInt();
                                int var15 = var12.get(2).getAsInt();
                                BlockPos var16 = new BlockPos(var13, var14, var15);
                                if (var13 < -FusionSeriesRenderer.RX[var8]
                                    || var13 > FusionSeriesRenderer.RX[var8]
                                    || var14 < -1
                                    || var14 >= FusionSeriesRenderer.HEIGHT[var8] - 1
                                    || var15 < FusionSeriesRenderer.MINZ[var8]
                                    || var15 > FusionSeriesRenderer.MAXZ[var8]
                                    || !var7.add(var16)) {
                                    throw new IOException("FRS-01 out-of-envelope or duplicate cell");
                                }

                                var6.add(var16);
                            }

                            this.required[var8] = var6.toArray(BlockPos[]::new);
                        }
                    }
                }
            } else {
                throw new IOException("FRS-01 metadata does not match the active shape");
            }
        }
    }

    private static final class Motion {
        final Placement site;
        final int tier;
        final BlockPos[] air;
        final BlockPos[] world;
        final BlockPos[] probes;
        double phase;
        double load;
        long sample = Long.MIN_VALUE;
        long extended = Long.MIN_VALUE;
        boolean clear;
        float sky;
        float block;

        Motion(Placement var1, int var2, BlockPos[] var3) {
            this.site = var1;
            this.tier = var2;
            this.air = var3;
            this.world = new BlockPos[var3.length];

            for (int var4 = 0; var4 < this.world.length; var4++) {
                BlockPos var5 = var3[var4];
                this.world[var4] = BlockPos.of(var1.pos(var5.getX(), var5.getY(), var5.getZ()));
            }

            int var6 = FusionSeriesRenderer.HEIGHT[var2 - 1] - 1;
            int var7 = FusionSeriesRenderer.RX[var2 - 1] + 1;
            this.probes = new BlockPos[]{
                BlockPos.of(var1.pos(0, 2, 1)),
                BlockPos.of(var1.pos(0, var6, -9)),
                BlockPos.of(var1.pos(-var7, 2, -9)),
                BlockPos.of(var1.pos(var7, 2, -9)),
                BlockPos.of(var1.pos(0, 2, FusionSeriesRenderer.MINZ[var2 - 1] - 1)),
                BlockPos.of(var1.pos(0, 3, -9))
            };
        }

        boolean unobstructed(ClientLevel var1, long var2) {
            if (var2 == this.sample) {
                return this.clear;
            } else {
                this.sample = var2;

                for (BlockPos var7 : this.world) {
                    if (!var1.hasChunkAt(var7) || !var1.getBlockState(var7).isAir()) {
                        return this.clear = false;
                    }
                }

                if (!this.clear || var2 < this.extended || this.extended == Long.MIN_VALUE || var2 - this.extended >= 20L) {
                    this.extended = var2;
                    if (!FactoryAttachmentRenderer.clear(var1, this.site, this.air)) {
                        return this.clear = false;
                    }
                }

                int var11 = 0;
                int var12 = 0;
                int var13 = 0;

                for (BlockPos var10 : this.probes) {
                    if (var1.hasChunkAt(var10)) {
                        var11 += var1.getBrightness(LightLayer.SKY, var10);
                        var12 += var1.getBrightness(LightLayer.BLOCK, var10);
                        var13++;
                    }
                }

                this.sky = var13 == 0 ? 0.0F : var11 / (15.0F * var13);
                this.block = var13 == 0 ? 0.0F : var12 / (15.0F * var13);
                return this.clear = true;
            }
        }
    }

    public static final class Registration {
        private Registration() {
        }

        @SubscribeEvent
        public static void shaders(RegisterShadersEvent var0) {
            GTLEnhancedcore.LOGGER.info("FRS-1 shader registration");
            FusionSeriesRenderer.program = null;
            FusionSeriesRenderer.CLOCKS.clear();

            try {
                var0.registerShader(
                    new ShaderInstance(var0.getResourceProvider(), FusionSeriesRenderer.TARGET, DefaultVertexFormat.POSITION_TEX_COLOR_NORMAL),
                    var0x -> {
                        for (String var4 : new String[]{
                            "Phase", "Turns", "Load", "EyeLocal", "UpLocal", "KeyLocal", "LightRGB", "Emission", "ProjMat", "ModelViewMat"
                        }) {
                            if (var0x.getUniform(var4) == null) {
                                GTLEnhancedcore.LOGGER.warn("FRS-01: missing uniform {}", var4);
                                return;
                            }
                        }

                        FusionSeriesRenderer.program = var0x;
                        FusionSeriesRenderer.ASSET.enable();
                        GTLEnhancedcore.LOGGER.info("FRS-1 shader and asset enabled");
                    }
                );
            } catch (RuntimeException | IOException var2) {
                GTLEnhancedcore.LOGGER.error("FRS-01: shader unavailable; leaving hardware blocks intact", var2);
            }
        }
    }
}
