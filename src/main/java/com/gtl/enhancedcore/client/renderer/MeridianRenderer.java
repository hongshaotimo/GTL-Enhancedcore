package com.gtl.enhancedcore.client.renderer;

import com.gtl.enhancedcore.common.structure.ShellImage.Kind;

import com.gtl.enhancedcore.client.renderer.MachineTexture.Spec;
import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.common.machine.MeridianClock;
import com.gtl.enhancedcore.common.structure.MeridianShell;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterShadersEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL20;

import java.io.IOException;

@Mod.EventBusSubscriber(modid = GTLEnhancedcore.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class MeridianRenderer {
    private static final String NAME = MeridianShell.NAME;
    private static final net.minecraft.resources.ResourceLocation ATLAS = GTLEnhancedcore.id("textures/" + NAME + ".png");
    private static final net.minecraft.resources.ResourceLocation VEIN = GTLEnhancedcore.id("textures/" + NAME + "_vein.png");
    private static final Matrix4f FRAME = new Matrix4f();
    private static final Matrix3f NORMAL = new Matrix3f();
    private static ShaderInstance shader;
    private static MeridianModel model;
    private static int parts;

    public static final MachineResidency.Asset<MeridianModel> RESIDENT = new MachineResidency.Asset<>(
            MeridianModel::new, next -> {
                model = next;
                MeridianShell.setClientReady(next != null);
            }, 2, Spec.atlas(ATLAS), Spec.rgba(VEIN, 2048, 2048, true));

    private MeridianRenderer() {}

    @SubscribeEvent
    public static void register(RegisterShadersEvent event) {
        shader = null;
        if (!MeridianShell.enabled()) return;
        var provider = event.getResourceProvider();
        try {
            event.registerShader(new ShaderInstance(provider, GTLEnhancedcore.id(NAME),
                    DefaultVertexFormat.POSITION_TEX_COLOR_NORMAL), loaded -> {
                parts = GL20.glGetUniformLocation(loaded.getId(), "Parts[0]");
                if (parts < 0 || loaded.getUniform("OreFrame") == null || loaded.getUniform("GlowPass") == null) {
                    GTLEnhancedcore.LOGGER.error("Missing Meridian shader uniforms");
                    return;
                }
                shader = loaded;
                RESIDENT.enable();
            });
        } catch (IOException | RuntimeException e) {
            GTLEnhancedcore.LOGGER.error("Could not load Meridian shader", e);
        }
    }

    static void renderWorld(RenderLevelStageEvent event, Matrix4f view, MeridianShell[] shells, float light) {
        if (shader == null || model == null) return;
        var eye = event.getCamera().getPosition();
        var projection = event.getProjectionMatrix();
        var mc = Minecraft.getInstance();
        try (var pass = new GiantMachinePass()) {
            for (var shell : shells) {
                var layout = shell.layout();
                if (layout == null || !GiantMachinePass.visible(event, shell.machine, layout.bounds())) continue;
                var center = layout.placement().center();
                var basis = layout.glbBasis();
                GiantMachinePass.worldFrame(FRAME, view, eye, center.x, center.y, center.z, basis);
                long start = shell.clock.start();
                long elapsed = start == MeridianClock.IDLE ? -1 : Math.max(0, shell.machine.getLevel().getGameTime()-start);
                draw(pass, FRAME, basis, projection, light, elapsed, mc.isPaused() ? 0 : event.getPartialTick());
            }
            for (var image : ShellClient.images(Kind.MERIDIAN)) {
                if (!image.visible(event)) continue;
                long start = image.motion.phase();
                long elapsed = start == MeridianClock.IDLE ? -1 : Math.max(0, image.time() - start);
                draw(pass, image.frame(view, eye), image.basis, projection, light, elapsed,
                        mc.isPaused() ? 0 : event.getPartialTick());
            }
        }
    }

    public static void preview(Matrix4f view, Matrix4f basis, Matrix4f projection) {
        if (shader == null || RESIDENT.model() == null) return;
        try (var pass = new GiantMachinePass()) { draw(pass, view, basis, projection, 1, -1, 0); }
    }

    private static void draw(GiantMachinePass pass, Matrix4f view, Matrix4f basis, Matrix4f projection,
                             float light, long elapsed, float partial) {
        pass.bind(shader, RESIDENT.texture(0), projection, light);
        int activeUnit = GlStateManager._getActiveTexture();
        GlStateManager._activeTexture(GL13.GL_TEXTURE1);
        int originalSampler = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        int equation = GL11.glGetInteger(GL20.GL_BLEND_EQUATION_RGB);
        int alphaEquation = GL11.glGetInteger(GL20.GL_BLEND_EQUATION_ALPHA);
        try {
            boolean active = elapsed >= 0;
            float frame = active ? model.frame(elapsed, partial) : 0;
            shader.setSampler("Sampler1", RESIDENT.texture(1));
            shader.safeGetUniform("ModelViewMat").set(view);
            shader.safeGetUniform("NormalToWorld").set(NORMAL.set(basis));
            shader.safeGetUniform("OreFrame").set(active ? frame : -1);
            model.view(view, projection);
            drawPass(0, active, frame);
            if (active) {
                drawPass(2, true, frame);
                drawPass(3, true, frame);
            }
        } finally {
            // GiantMachinePass.close clears again. Only null makes ShaderInstance skip unit 1.
            shader.setSampler("Sampler1", null);
            GlStateManager._activeTexture(GL13.GL_TEXTURE1);
            GlStateManager._bindTexture(originalSampler);
            GlStateManager._activeTexture(activeUnit);
            GL20.glBlendEquationSeparate(equation,alphaEquation);
        }
    }

    private static void drawPass(int pass, boolean active, float frame) {
        shader.safeGetUniform("GlowPass").set((float) pass);
        shader.apply();
        // The shader itself applies its JSON BlendMode. Override it for the effect passes.
        RenderSystem.depthMask(pass == 0);
        if (pass == 0) RenderSystem.disableBlend();
        else {
            RenderSystem.enableBlend();
            RenderSystem.blendFuncSeparate(GL11.GL_ONE, GL11.GL_ONE, GL11.GL_ZERO, GL11.GL_ONE);
            GL20.glBlendEquationSeparate(GL14.GL_FUNC_ADD, GL14.GL_FUNC_ADD);
        }
        model.draw(parts, pass, active, frame);
    }
}
