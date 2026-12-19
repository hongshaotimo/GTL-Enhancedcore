package com.gtl.enhancedcore.client.renderer.machine;

import com.gregtechceu.gtceu.GTCEu;
import com.gregtechceu.gtceu.api.machine.IMachineBlockEntity;
import com.gregtechceu.gtceu.client.renderer.machine.WorkableCasingMachineRenderer;
import com.gtl.enhancedcore.client.renderer.CausalityRenderer;
import com.gtl.enhancedcore.common.machine.CausalityTerminalMachine;
import com.gtl.enhancedcore.common.structure.CausalityShell;
import com.lowdragmc.lowdraglib.utils.TrackedDummyWorld;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.joml.Matrix4f;

/** Real worlds draw in the single level pass; offscreen/JEI worlds have their own camera. */
public final class CausalityMachineRenderer extends WorkableCasingMachineRenderer {
    public CausalityMachineRenderer() {
        super(GTCEu.id("block/casings/hpca/high_power_casing"),GTCEu.id("block/multiblock/multiblock_workable"));
    }

    @Override public void render(BlockEntity entity,float partial,PoseStack pose,MultiBufferSource buffers,int light,int overlay) {
        if (entity.getLevel()==Minecraft.getInstance().level || !(entity instanceof IMachineBlockEntity holder)
                || !(holder.getMetaMachine() instanceof CausalityTerminalMachine machine)
                || entity.getLevel() instanceof TrackedDummyWorld || !machine.isFormed()) return;
        var p=CausalityShell.placement(machine);
        var d=p.origin().subtract(entity.getBlockPos());
        var basis=p.basis().scale(-1,1,-1);
        var frame=new Matrix4f(pose.last().pose()).translate(d.getX()+.5f,d.getY()+.5f,d.getZ()+.5f).mul(basis);
        CausalityRenderer.drawOffscreen(frame,basis,RenderSystem.getProjectionMatrix(),machine,partial);
    }

    @Override public boolean hasTESR(BlockEntity entity) { return true; }
    @Override public boolean isGlobalRenderer(BlockEntity entity) { return true; }
    @Override public int getViewDistance() { return com.gtl.enhancedcore.client.renderer.MachineView.controllerDistance(360); }
}
