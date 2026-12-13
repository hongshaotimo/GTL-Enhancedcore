package com.gtl.enhancedcore.client.renderer.machine;

import com.gtladd.gtladditions.api.client.scene.PartBlend;
import com.gtladd.gtladditions.api.client.scene.PartBounds;
import com.gregtechceu.gtceu.GTCEu;
import com.gregtechceu.gtceu.api.machine.IMachineBlockEntity;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableElectricMultiblockMachine;
import com.gregtechceu.gtceu.client.renderer.machine.WorkableCasingMachineRenderer;
import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.client.renderer.NeutronStarRenderTypes;
import com.gtl.enhancedcore.common.machine.WeatherAnchorMachine;
import com.lowdragmc.lowdraglib.utils.TrackedDummyWorld;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.client.model.data.ModelData;
import org.gtlcore.gtlcore.client.ClientUtil;
import org.gtlcore.gtlcore.utils.RenderUtil;
import org.joml.Matrix3f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import java.util.function.Consumer;

/** Fields are anchored to the same local coordinates used by the structure predicates. */
@OnlyIn(Dist.CLIENT)
public final class MachineFieldRenderer extends WorkableCasingMachineRenderer implements MachineEffectPass<WorkableElectricMultiblockMachine> {
    private static final ResourceLocation WEATHER = GTLEnhancedcore.id("obj/weather_phase_field");
    private static final ResourceLocation WEATHER_CORE = GTLEnhancedcore.id("obj/weather_phase_core");
    private static final float[][] MODE_COLORS = {
            {1.0F, 0.82F, 0.38F}, {0.40F, 0.54F, 1.0F}, {0.42F, 1.0F, 0.86F},
            {0.38F, 0.70F, 1.0F}, {0.78F, 0.57F, 1.0F}
    };
    public MachineFieldRenderer() {
        super(GTCEu.id("block/casings/hpca/high_power_casing"),
                GTCEu.id("block/multiblock/multiblock_workable"));
    }

    @Override
    public void render(BlockEntity entity, float partialTicks, PoseStack pose,
                       MultiBufferSource buffer, int light, int overlay) {
        if (!(entity instanceof IMachineBlockEntity holder)
                || !(holder.getMetaMachine() instanceof WorkableElectricMultiblockMachine machine)
                || !machine.isFormed()) return;
        boolean preview = entity.getLevel() instanceof TrackedDummyWorld;
        if (!(machine instanceof WeatherAnchorMachine weather) || (!weather.isAnchoring() && !preview)) return;
        renderEffect(entity, machine, partialTicks, pose, buffer);
    }

    @Override
    public PartBounds effectBounds(BlockEntity entity, WorkableElectricMultiblockMachine machine) {
        return MachineEffectPass.sphere(entity, effectOffset(machine), 7);
    }

    @Override public PartBlend effectBlend() { return PartBlend.ADDITIVE; }

    private double[] effectOffset(WorkableElectricMultiblockMachine machine) {
        return offset(machine, 0, 17, -11);
    }

    @Override
    public void drawEffect(BlockEntity entity, WorkableElectricMultiblockMachine machine, float partialTicks,
                           PoseStack pose, MultiBufferSource buffer) {
        boolean preview = entity.getLevel() instanceof TrackedDummyWorld;
        float time = RenderUtil.getSmoothTick(machine, partialTicks);
        pose.pushPose();
        double[] offset = effectOffset(machine);
        boolean world = entity.getLevel() == Minecraft.getInstance().level;
        RenderType energy = world ? NeutronStarRenderTypes.WORLD_ENERGY : NeutronStarRenderTypes.ENERGY;
        pose.translate(offset[0] + 0.5, offset[1] + 0.5, offset[2] + 0.5);
        Vector3f x = vector(offset(machine,1,0,0));
        Vector3f y = vector(offset(machine,0,1,0));
        Vector3f z = vector(offset(machine,0,0,1));
        Matrix3f basis = new Matrix3f().setColumn(0,x).setColumn(1,y).setColumn(2,z);
        boolean mirrored = basis.determinant() < 0;
        if (mirrored) basis.setColumn(0,x.negate());
        pose.mulPose(new Quaternionf().setFromNormalized(basis));
        if (mirrored) pose.scale(-1,1,1);
        float[] color = MODE_COLORS[Math.floorMod(machine.getActiveRecipeType(),MODE_COLORS.length)];
        pose.mulPose(new Quaternionf().fromAxisAngleDeg(0,1,0,(time * 0.75F) % 360));
        renderModel(WEATHER_CORE,pose,buffer,energy,color[0],color[1],color[2]);
        renderModel(WEATHER,pose,buffer,energy,color[0],color[1],color[2]);
        pose.popPose();
    }

    private static double[] offset(WorkableElectricMultiblockMachine machine,double x,double y,double z) {
        return NeutronStarInfinityRenderer.toActualRelativeOffset(machine.getPattern(),x,y,z,
                machine.getFrontFacing(),machine.getUpwardsFacing(),machine.isFlipped());
    }

    private static Vector3f vector(double[] v) {
        return new Vector3f((float)v[0],(float)v[1],(float)v[2]);
    }

    private static void renderModel(ResourceLocation model,PoseStack pose,MultiBufferSource buffer,
                                    RenderType type,float r,float g,float b) {
        // Keep the model's original quad selection while changing only the draw target.
        RenderType modelType = type;
        if (type == NeutronStarRenderTypes.WORLD_ENERGY) modelType = NeutronStarRenderTypes.ENERGY;
        ClientUtil.modelRenderer().renderModel(pose.last(),buffer.getBuffer(type),null,
                ClientUtil.getBakedModel(model),r,g,b,0xF000F0,
                OverlayTexture.NO_OVERLAY,ModelData.EMPTY,modelType);
    }

    @Override
    public void onAdditionalModel(Consumer<ResourceLocation> registry) {
        super.onAdditionalModel(registry);
        registry.accept(WEATHER);
        registry.accept(WEATHER_CORE);
    }

    @Override public boolean hasTESR(BlockEntity entity) { return true; }
    @Override public boolean isGlobalRenderer(BlockEntity entity) { return true; }
    @Override public int getViewDistance() { return 128; }
}
