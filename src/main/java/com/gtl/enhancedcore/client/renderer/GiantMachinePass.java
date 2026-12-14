package com.gtl.enhancedcore.client.renderer;

import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.client.renderer.celestial.CelestialVfxState;
import com.gtl.enhancedcore.common.structure.DraconicVolumes;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL30;

/** Opaque formed models. Only capture GL state once, and only if a shell is actually visible. */
@Mod.EventBusSubscriber(modid = GTLEnhancedcore.MOD_ID, value = Dist.CLIENT)
public final class GiantMachinePass implements AutoCloseable {
    private static final Matrix4f VIEW = new Matrix4f();
    private static boolean ready;
    private CelestialVfxState state;
    private int vao, buffer, active, bound;
    private ShaderInstance shader;

    GiantMachinePass() {}

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        boolean frame = event.getStage() == RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES;
        if (!frame && event.getStage() != RenderLevelStageEvent.Stage.AFTER_LEVEL) return;
        var mc = Minecraft.getInstance();
        if (mc.level == null || MachineShaders.shadow()) return;
        var volumes = DraconicVolumes.of(mc.level);
        var looms = volumes.looms();
        var stations = volumes.stations();
        var terminals = volumes.terminals();
        var presses = volumes.presses();
        if (looms.length == 0 && stations.length == 0 && terminals.length == 0 && presses.length == 0) return;
        boolean pack = MachineShaders.shaderPack();
        // Oculus needs the original world matrix but draws only after its final composite.
        if (frame) {
            VIEW.set(event.getPoseStack().last().pose());
            ready = true;
        }
        if (!ready || frame == pack) return;
        ready = false;
        float light = DraconicFrameLighting.skyExposure(mc.level, event.getPartialTick(), pack);
        try (var pass = new GiantMachinePass()) {
            if (looms.length > 0) AggregationRenderer.render(pass, event, VIEW, looms, light);
            if (stations.length > 0) StellarVortexRenderer.renderWorld(pass, event, VIEW, stations, light);
            if (terminals.length > 0) CausalityRenderer.renderWorld(pass, event, VIEW, terminals, light);
            if (presses.length > 0) ImpulseRenderer.renderWorld(pass, event, VIEW, presses, light);
        }
    }

    // The level owns the loaded controllers. A center-distance cutoff can expose the bare
    // block structure while large parts of its shell are still well inside the view.
    static boolean visible(RenderLevelStageEvent event, MultiblockControllerMachine machine, AABB bounds) {
        return bounds != null && machine.isFormed() && !machine.getHolder().self().isRemoved()
                && event.getFrustum().isVisible(bounds);
    }

    void bind(ShaderInstance next, ResourceLocation atlas, Matrix4f projection, float light) {
        if (shader == next) return;
        if (state == null) {
            vao = GL11.glGetInteger(GL30.GL_VERTEX_ARRAY_BINDING);
            buffer = GL11.glGetInteger(GL15.GL_ARRAY_BUFFER_BINDING);
            active = GlStateManager._getActiveTexture();
            GlStateManager._activeTexture(GL13.GL_TEXTURE0);
            bound = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
            state = new CelestialVfxState();
            RenderSystem.enableDepthTest();
            RenderSystem.depthFunc(GL11.GL_LEQUAL);
            RenderSystem.depthMask(true);
            RenderSystem.disableBlend();
            RenderSystem.disableCull(); // Double-sided GLB materials.
        } else shader.clear();
        shader = next;
        shader.setSampler("Sampler0", Minecraft.getInstance().getTextureManager().getTexture(atlas).getId());
        shader.safeGetUniform("Exposure").set(light);
        shader.safeGetUniform("ProjMat").set(projection);
    }

    @Override public void close() {
        if (state == null) return;
        try (var restore = state) {
            shader.clear();
        } finally {
            GlStateManager._glBindVertexArray(vao);
            GlStateManager._glBindBuffer(GL15.GL_ARRAY_BUFFER, buffer);
            GlStateManager._activeTexture(GL13.GL_TEXTURE0);
            GlStateManager._bindTexture(bound);
            GlStateManager._activeTexture(active);
        }
    }
}
