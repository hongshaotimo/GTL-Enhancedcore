// Reconstructed from the project’s 7.8.24 release (e6053e4b); see docs/核心源码恢复.md.
package com.gtl.enhancedcore.client.renderer;

import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine;
import com.gtl.enhancedcore.client.config.GalaxyEffectSettings;
import com.gtl.enhancedcore.client.renderer.MachineResidency.Asset;
import com.gtl.enhancedcore.common.machine.EicV1Presentation;
import com.gtl.enhancedcore.common.structure.DraconicModel;
import com.gtl.enhancedcore.common.structure.EicV1Structure;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import org.gtlcore.gtlcore.api.machine.IGTLRenderDisabled;
import org.joml.Matrix4f;
import org.joml.Vector3f;

public final class EicV1Renderer {
    private static final long NONE = Long.MIN_VALUE;

    private EicV1Renderer() {
    }

    public static Asset<?> previewAsset() {
        return Eic2Renderer.previewAsset();
    }

    public static EicV1Renderer.Layout layout(MultiblockControllerMachine var0) {
        DraconicModel.Placement var1 = EicV1Structure.placement(var0);
        if (var1 == null) {
            return null;
        } else {
            Matrix4f var2 = var1.basis();
            Vector3f var3 = new Vector3f();
            Vector3f var4 = new Vector3f();
            var2.transformAab(new Vector3f(-21.5F, -0.5F, -13.5F), new Vector3f(21.5F, 34.5F, 11.5F), var3, var4);
            return new EicV1Renderer.Layout(var1.center(), var2, new AABB(var3.x, var3.y, var3.z, var4.x, var4.y, var4.z).move(var1.center()));
        }
    }

    static void world(RenderLevelStageEvent var0, Matrix4f var1, WorkableMultiblockMachine[] var2) {
        Minecraft var3 = Minecraft.getInstance();
        ClientLevel var4 = var3.level;
        if (var4 != null) {
            float var5 = var3.isPaused() ? 0.0F : var0.getPartialTick();
            long var6 = var4.getGameTime();
            boolean var8 = GalaxyEffectSettings.quality() > 0;
            Vec3 var9 = var0.getCamera().getPosition();

            try (GiantMachinePass var10 = new GiantMachinePass()) {
                for (WorkableMultiblockMachine var14 : var2) {
                    if (EicV1Structure.target(var14.getDefinition().getId())
                        && var14.isFormed()
                        && var14.getLevel() == var4
                        && !var14.getHolder().self().isRemoved()) {
                        DraconicModel.Placement var15 = EicV1Structure.placement(var14);
                        if (var15 != null) {
                            EicV1Renderer.Layout var16 = layout(var14);
                            if (MachineView.visible(var0, var16.bounds())) {
                                EicV1Presentation var17 = EicV1Presentation.of(var14);
                                if (var17 != null) {
                                    float var18 = 0.0F;
                                    boolean var19 = var17.start() != Long.MIN_VALUE
                                        && var17.paid() >= var17.start()
                                        && var6 >= var17.start()
                                        && var6 - var17.start() < 74L;
                                    if (var19) {
                                        var18 = ((float)(var6 - var17.start()) + var5) * 2.0F;
                                    }

                                    Matrix4f var20 = new Matrix4f();
                                    GiantMachinePass.worldFrame(var20, var1, var9, var15.origin(), var15.basis());
                                    BlockPos var21 = BlockPos.of(var15.pos(0, 15, 7));
                                    float var22 = 0.22F + 0.78F * var4.getMaxLocalRawBrightness(var21) / 15.0F;
                                    Eic2Renderer.draw(
                                        var10,
                                        var20,
                                        var0.getProjectionMatrix(),
                                        var22,
                                        var18,
                                        var19 && var8 && !IGTLRenderDisabled.isRenderDisabled(var14),
                                        var17.diamond()
                                    );
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    public static void preview(Matrix4f var0, Matrix4f var1, Matrix4f var2) {
        try (GiantMachinePass var3 = new GiantMachinePass()) {
            Eic2Renderer.draw(var3, var0, var2, 1.0F, 0.0F, false, false);
        }
    }

    public record Layout(Vec3 center, Matrix4f basis, AABB bounds) {
    }
}
