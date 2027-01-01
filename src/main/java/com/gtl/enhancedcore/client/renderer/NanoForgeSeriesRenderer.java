// Reconstructed from the project’s 7.8.24 release (e6053e4b); see docs/核心源码恢复.md.
package com.gtl.enhancedcore.client.renderer;

import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine;
import com.gregtechceu.gtceu.api.pattern.BlockPattern;
import com.gregtechceu.gtceu.api.pattern.TraceabilityPredicate;
import com.gregtechceu.gtceu.api.pattern.util.RelativeDirection;
import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.client.config.GalaxyEffectSettings;
import com.gtl.enhancedcore.client.renderer.MachineResidency.Asset;
import com.gtl.enhancedcore.client.renderer.MachineTexture.Spec;
import com.gtl.enhancedcore.common.machine.NanoForgeSeriesMachine;
import com.gtl.enhancedcore.common.structure.DraconicModel;
import com.gtl.enhancedcore.common.structure.Nfs1Contacts;
import com.gtl.enhancedcore.common.structure.Nfs1Motion;
import com.gtl.enhancedcore.mixin.gtceu.BlockPatternAccessor;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import java.io.IOException;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.stream.IntStream;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterShadersEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber.Bus;
import org.gtlcore.gtlcore.api.machine.IGTLRenderDisabled;
import org.joml.Matrix4f;
import org.joml.Vector3f;

@EventBusSubscriber(
    modid = "gtl_enhancedcore",
    value = {Dist.CLIENT},
    bus = Bus.MOD
)
public final class NanoForgeSeriesRenderer {
    private static final RelativeDirection[] AXES = new RelativeDirection[]{RelativeDirection.LEFT, RelativeDirection.UP, RelativeDirection.FRONT};
    private static final Asset<Boolean> PALETTE = new Asset<>(var0 -> Boolean.TRUE, var0 -> {}, 24, maps());
    private static final List<Asset<NanoForgeSeriesMesh>> STAGES = IntStream.rangeClosed(1, 4)
        .mapToObj(
            var0 -> new Asset<NanoForgeSeriesMesh>(
                var1 -> new NanoForgeSeriesMesh(var1, var0), var0x -> {}, 1, Spec.mip(GTLEnhancedcore.id("textures/formed/nano_forge_series/grain.png"), 8)
            )
        )
        .toList();
    private static ShaderInstance program;
    private static final float[][] EX = new float[][]{
        {-10.5F, -16.5F, -11.5F, 10.5F, 16.5F, 26.5F},
        {-29.5F, -16.5F, -11.5F, 29.5F, 16.5F, 26.5F},
        {-29.5F, -41.5F, -11.5F, 29.5F, 41.5F, 26.5F},
        {-40.5F, -68.5F, -43.5F, 40.5F, 68.5F, 33.5F}
    };

    static Spec[] maps() {
        Spec[] var0 = new Spec[24];

        for (int var1 = 0; var1 < 12; var1++) {
            String var2 = "textures/formed/nano_forge_series/" + NanoForgeSeriesMesh.METALS[var1].toLowerCase(Locale.ROOT);
            var0[2 * var1] = Spec.mip(GTLEnhancedcore.id(var2 + ".png"), 9);
            var0[2 * var1 + 1] = Spec.mip(GTLEnhancedcore.id(var2 + "_orm.png"), 9);
        }

        return var0;
    }

    @SubscribeEvent
    public static void shaders(RegisterShadersEvent var0) {
        program = null;

        try {
            var0.registerShader(
                new ShaderInstance(var0.getResourceProvider(), GTLEnhancedcore.id("nano_forge_series"), DefaultVertexFormat.POSITION_TEX_COLOR_NORMAL), var0x -> {
                    for (String var4 : new String[]{"Mode", "ModelViewMat", "ProjMat", "Light", "Weights0", "Weights1", "OpticalSurface"}) {
                        if (var0x.getUniform(var4) == null) {
                            return;
                        }
                    }

                    program = var0x;
                    PALETTE.enable();

                    for (Asset var6 : STAGES) {
                        var6.enable();
                    }
                }
            );
        } catch (RuntimeException | IOException var2) {
            GTLEnhancedcore.LOGGER.warn("NFS-1 shader unavailable; retaining blocks", var2);
        }
    }

    private static DraconicModel.Placement placement(MultiblockControllerMachine var0) {
        if (!(var0 instanceof NanoForgeSeriesMachine)) {
            return null;
        } else {
            BlockPattern var1 = var0.getPattern();
            if (var1 != null && Arrays.equals((Object[])var1.structureDir, (Object[])AXES)) {
                BlockPatternAccessor var2 = (BlockPatternAccessor)var1;
                int[] var3 = var2.enhanced$getCenterOffset();
                TraceabilityPredicate[][][] var4 = var2.gtlEnhancedcore$getBlockMatches();
                return var4.length == 101
                        && var4[0].length == 157
                        && var4[0][0].length == 100
                        && var3[0] == 50
                        && var3[1] == 80
                        && var3[2] == 73
                        && var4[var3[2]][var3[1]][var3[0]].isController
                    ? Nfs1Contacts.placement(var0, var0.getFrontFacing(), var0.getUpwardsFacing(), var0.isFlipped())
                    : null;
            } else {
                return null;
            }
        }
    }

    private static AABB bounds(DraconicModel.Placement var0, Vector3f var1, Vector3f var2) {
        Vector3f var3 = new Vector3f();
        Vector3f var4 = new Vector3f();
        var0.basis().transformAab(var1, var2, var3, var4);
        return new AABB(var3.x, var3.y, var3.z, var4.x, var4.y, var4.z).move(var0.center());
    }

    public static NanoForgeSeriesRenderer.Layout layout(MultiblockControllerMachine var0, int var1) {
        if (var1 >= 1 && var1 <= 4) {
            DraconicModel.Placement var2 = placement(var0);
            if (var2 == null) {
                return null;
            } else {
                float[] var3 = EX[var1 - 1];
                return new NanoForgeSeriesRenderer.Layout(
                    var2.center(), var2.basis(), bounds(var2, new Vector3f(var3[0], var3[1], var3[2]), new Vector3f(var3[3], var3[4], var3[5]))
                );
            }
        } else {
            return null;
        }
    }

    static void world(RenderLevelStageEvent var0, Matrix4f var1, WorkableMultiblockMachine[] var2) {
        Minecraft var3 = Minecraft.getInstance();
        ClientLevel var4 = var3.level;
        if (var4 != null && program != null) {
            float var5 = var3.isPaused() ? 0.0F : Math.min(Math.max(var0.getPartialTick(), 0.0F), Math.nextDown(1.0F));

            try (GiantMachinePass var6 = new GiantMachinePass()) {
                for (WorkableMultiblockMachine var10 : var2) {
                    if (var10 instanceof NanoForgeSeriesMachine var11
                        && var11.getLevel() == var4
                        && var11.isFormed()
                        && !var11.getHolder().self().isRemoved()
                        && !IGTLRenderDisabled.isRenderDisabled(var11)) {
                        int var12 = var11.visualTier();
                        NanoForgeSeriesRenderer.Layout var13 = layout(var11, var12);
                        if (var13 != null && MachineView.visible(var0, var13.bounds)) {
                            long var14 = var4.getGameTime();
                            float var16 = Nfs1Motion.frame(var11, var14, var5);
                            float var17 = Nfs1Motion.gain(var11, var14, var5);
                            Matrix4f var18 = new Matrix4f();
                            Vec3 var19 = var13.center;
                            GiantMachinePass.worldFrame(var18, var1, var0.getCamera().getPosition(), var19.x, var19.y, var19.z, var13.basis);
                            BlockPos var20 = BlockPos.containing(var13.center);
                            float var21 = var4.getBrightness(LightLayer.SKY, var20) / 15.0F;
                            float var22 = var4.getBrightness(LightLayer.BLOCK, var20) / 15.0F;
                            float var23 = var4.dimensionType().hasSkyLight() ? var4.getSkyDarken(var5) : 0.0F;
                            float var24 = 0.16F + 0.84F * Math.max(var22, var21 * var23);
                            NanoForgeSeriesMesh var25 = STAGES.get(var12 - 1).model();
                            if (var25 != null) {
                                float[] var26 = new float[var25.lamps.length];
                                DraconicModel.Placement var27 = placement(var11);

                                for (int var28 = 0; var28 < var26.length; var28++) {
                                    int[] var29 = var25.lamps[var28];
                                    BlockPos var30 = BlockPos.of(var27.pos(var29[0], var29[1], var29[2]));
                                    var26[var28] = var4.hasChunkAt(var30)
                                        ? 0.16F
                                            + 0.84F
                                                * Math.max(var4.getBrightness(LightLayer.BLOCK, var30) / 15.0F, var23 * var4.getBrightness(LightLayer.SKY, var30) / 15.0F)
                                        : var24;
                                }

                                draw(var6, var12, var18, var0.getProjectionMatrix(), var24, var26, var16, GalaxyEffectSettings.quality() > 0 ? var17 : 0.0F);
                            }
                        }
                    }
                }
            }
        }
    }

    public static void preview(int var0, Matrix4f var1, Matrix4f var2, Matrix4f var3) {
        if (var0 >= 1 && var0 <= 4 && program != null) {
            try (Nfs1PreviewPass var4 = new Nfs1PreviewPass(program)) {
                draw(null, var0, var1, var3, 1.0F, null, 0.0F, 0.0F);
            }
        }
    }

    static boolean draw(GiantMachinePass var0, int var1, Matrix4f var2, Matrix4f var3, float var4, float[] var5, float var6, float var7) {
        ShaderInstance var8 = program;
        if (var8 == null) {
            return false;
        } else {
            NanoForgeSeriesMesh var9 = STAGES.get(var1 - 1).model();
            Boolean var10 = PALETTE.model();
            if (var9 != null && var10 != null) {
                if (var0 != null) {
                    var0.begin(var8, var3, var4);
                } else {
                    var8.safeGetUniform("Exposure").set(var4);
                    GlStateManager._glUseProgram(var8.getId());
                }

                var8.setSampler("GrainMap", STAGES.get(var1 - 1).texture(0));
                var8.safeGetUniform("Light").set(var4);
                var8.safeGetUniform("ProjMat").set(var3);
                var8.safeGetUniform("OpticalSurface").set(var0 != null && GiantMachinePass.writingMaterials() ? 2.0F : 1.0F);

                for (int var11 = 0; var11 < var9.groupIndex.length; var11++) {
                    int var12 = var9.groupIndex[var11];
                    var9.pose[var11].set(var2).translate(Nfs1Motion.slide(var12, var6), 0.0F, 0.0F).rotateY(Nfs1Motion.angle(var12, var6));
                }

                int var23 = -1;

                for (NanoForgeSeriesMesh.Solid var13 : var9.solids) {
                    int var14 = var13.mat();
                    if (var13.group() != var23) {
                        var23 = var13.group();
                        var8.safeGetUniform("Light").set(var5 == null ? var4 : var5[var23]);
                        var8.safeGetUniform("ModelViewMat").set(var9.pose[var23]);
                    }

                    if (var14 < 12) {
                        var8.setSampler("BaseMap", PALETTE.texture(var14 * 2));
                        var8.setSampler("OrmMap", PALETTE.texture(var14 * 2 + 1));
                        var8.safeGetUniform("Mode").set(0);
                    } else {
                        var8.safeGetUniform("Mode").set(1);
                    }

                    float[] var15 = var9.colors[var14];
                    var8.safeGetUniform("Emission").set(var15[0], var15[1], var15[2], var15[3]);
                    var8.apply();
                    var13.mesh().riftRange(var13.first(), var13.count());
                }

                if (var7 <= 1.0E-5F) {
                    return true;
                } else {
                    int[] var25 = NanoForgeSeriesMesh.KEYS;
                    int var26 = 0;

                    while (var26 < 14 && var6 >= var25[var26 + 1]) {
                        var26++;
                    }

                    int var27 = var26 / 5;
                    float var28 = (var6 - var25[var26]) / (var25[var26 + 1] - var25[var26]);
                    float[] var16 = new float[6];
                    var16[var26 % 5] = 1.0F - var28;
                    var16[var26 % 5 + 1] = var28;
                    var8.safeGetUniform("ModelViewMat").set(var2);
                    var8.safeGetUniform("Weights0").set(var16[0], var16[1], var16[2], var16[3]);
                    var8.safeGetUniform("Weights1").set(var16[4], var16[5], 0.0F);
                    var8.safeGetUniform("Mode").set(5);
                    RenderSystem.depthMask(false);
                    RenderSystem.enableBlend();
                    GlStateManager._blendFuncSeparate(1, 1, 0, 1);

                    try {
                        for (NanoForgeSeriesMesh.Field var18 : var9.fields) {
                            if (var18.segment() == var27) {
                                float[] var19 = var9.colors[var18.mat()];
                                var8.safeGetUniform("Emission").set(var19[0], var19[1], var19[2], var19[3] * var7);
                                var8.apply();
                                var18.mesh().aepRange(0, var18.mesh().indexCount());
                            }
                        }
                    } finally {
                        RenderSystem.depthMask(true);
                        RenderSystem.disableBlend();
                    }

                    return true;
                }
            } else {
                return false;
            }
        }
    }

    private NanoForgeSeriesRenderer() {
    }

    public record Layout(Vec3 center, Matrix4f basis, AABB bounds) {
    }
}
