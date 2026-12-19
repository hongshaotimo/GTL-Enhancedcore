package com.gtl.enhancedcore.client.renderer.machine;

import com.gregtechceu.gtceu.api.machine.IMachineBlockEntity;
import com.gregtechceu.gtceu.client.renderer.machine.WorkableCasingMachineRenderer;
import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.client.config.GalaxyEffectSettings;
import com.gtl.enhancedcore.client.renderer.StellarVortexRenderer;
import com.gtl.enhancedcore.common.machine.galaxy.StellarVortexSpaceStationMachine;
import com.gtl.enhancedcore.common.structure.StellarShell;
import com.lowdragmc.lowdraglib.utils.TrackedDummyWorld;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.joml.Matrix4f;

public final class StellarVortexMachineRenderer extends WorkableCasingMachineRenderer {
    public StellarVortexMachineRenderer() {
        super(new ResourceLocation("gtlcore", "block/casings/dimensionally_transcendent_casing"), GTLEnhancedcore.id("block/multiblock/stellar_vortex"));
    }

    /** Only non-JEI offscreen worlds use the BER. Real levels submit once through the world stage. */
    @Override public void render(BlockEntity entity,float partial,PoseStack pose,MultiBufferSource buffers,int light,int overlay) {
        if (entity.getLevel() == Minecraft.getInstance().level || !(entity instanceof IMachineBlockEntity holder)
                || !(holder.getMetaMachine() instanceof StellarVortexSpaceStationMachine station)) return;
        if (entity.getLevel() instanceof TrackedDummyWorld || !station.isFormed()) return;
        var placement = StellarShell.placement(station);
        var delta = placement.origin().subtract(entity.getBlockPos());
        var frame = new Matrix4f(pose.last().pose())
                .translate(delta.getX()+.5F,delta.getY()+.5F,delta.getZ()+.5F).mul(placement.basis());
        int quality = station.isFieldActive() ? GalaxyEffectSettings.quality() : 0;
        float ticks = quality == 0 ? 0 : Math.floorMod(entity.getLevel().getGameTime()-station.getFieldStart(),480)+partial;
        StellarVortexRenderer.draw(frame,RenderSystem.getProjectionMatrix(),ticks,quality,station.installedArrays(),1);
    }
    @Override public boolean hasTESR(BlockEntity entity) { return true; }
    @Override public boolean isGlobalRenderer(BlockEntity entity) { return true; }
    @Override public int getViewDistance() { return com.gtl.enhancedcore.client.renderer.MachineView.controllerDistance(400); }
}
