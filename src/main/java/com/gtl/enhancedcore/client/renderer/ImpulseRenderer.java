package com.gtl.enhancedcore.client.renderer;

import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.common.machine.InfinitySingularityCompressorMachine;
import com.gtl.enhancedcore.common.structure.ImpulseShell;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterShadersEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL20;

import java.io.IOException;

@Mod.EventBusSubscriber(modid = GTLEnhancedcore.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class ImpulseRenderer {
    private static final String NAME = "infinity_singularity_compressor";
    private static final net.minecraft.resources.ResourceLocation ATLAS = GTLEnhancedcore.id("textures/" + NAME + ".png");
    private static final Matrix4f FRAME = new Matrix4f();
    private static final Matrix3f NORMAL = new Matrix3f();
    private static ShaderInstance shader;
    private static ImpulseModel model;
    private static int parts;

    private ImpulseRenderer() {}

    @SubscribeEvent
    public static void register(RegisterShadersEvent event) {
        try {
            var provider = event.getResourceProvider();
            provider.getResourceOrThrow(ATLAS);
            event.registerShader(new ShaderInstance(provider, GTLEnhancedcore.id(NAME), DefaultVertexFormat.POSITION_TEX_COLOR_NORMAL), loaded -> {
                ImpulseShell.setClientReady(false);
                if (model != null) model.close();
                model = null;
                shader = loaded;
                parts = GL20.glGetUniformLocation(loaded.getId(), "Parts[0]");
                try {
                    if (parts < 0 || loaded.getUniform("PressFrame") == null || loaded.getUniform("GlowPass") == null)
                        throw new IOException("Impulse-2 shader uniforms missing");
                    model = new ImpulseModel(provider);
                    ImpulseShell.setClientReady(true);
                } catch (IOException | RuntimeException failure) {
                    GTLEnhancedcore.LOGGER.error("Could not load Impulse-2 model", failure);
                }
            });
        } catch (IOException | RuntimeException failure) {
            ImpulseShell.setClientReady(false);
            if (model != null) model.close();
            model = null;
            shader = null;
            GTLEnhancedcore.LOGGER.error("Could not load Impulse-2 shader or atlas", failure);
        }
    }

    static void renderWorld(GiantMachinePass pass, RenderLevelStageEvent event, Matrix4f view,
                            ImpulseShell[] shells, float exposure) {
        if (model == null) return;
        var eye = event.getCamera().getPosition();
        var projection = event.getProjectionMatrix();
        for (var shell : shells) {
            var layout = shell.layout();
            if (layout == null || !GiantMachinePass.visible(event, shell.machine, layout.bounds())) continue;
            var center = layout.placement().center();
            FRAME.set(view).translate((float) (center.x - eye.x), (float) (center.y - eye.y), (float) (center.z - eye.z))
                    .mul(layout.glbBasis());
            var gameTime = shell.machine.getLevel().getGameTime();
            long start = shell.machine.pressStart();
            boolean active = start != InfinitySingularityCompressorMachine.IDLE;
            pass.bind(shader, ATLAS, projection, exposure);
            draw(FRAME, layout.glbBasis(), projection, gameTime, active ? Math.max(0, gameTime - start) : 0,
                    event.getPartialTick(), active);
        }
    }

    public static void preview(Matrix4f view, Matrix4f basis, Matrix4f projection, float partial) {
        if (model == null) return;
        try (var pass = new GiantMachinePass()) {
            pass.bind(shader, ATLAS, projection, 1);
            draw(view, basis, projection, System.nanoTime() / 50_000_000L, 0, partial, false);
        }
    }

    private static void draw(Matrix4f view, Matrix4f basis, Matrix4f projection, long time, long elapsed,
                             float partial, boolean active) {
        float press = active ? model.frame(elapsed, partial) : 0;
        float top = model.frame(time, partial);
        shader.safeGetUniform("ModelViewMat").set(view);
        shader.safeGetUniform("NormalToWorld").set(NORMAL.set(basis));
        shader.safeGetUniform("PressFrame").set(press);
        model.view(view, projection);
        drawPass(0, active, press, top);
        if (!active) return;
        int equation = GL11.glGetInteger(GL20.GL_BLEND_EQUATION_RGB);
        int alphaEquation = GL11.glGetInteger(GL20.GL_BLEND_EQUATION_ALPHA);
        try {
            GL20.glBlendEquationSeparate(GL14.GL_FUNC_ADD, GL14.GL_FUNC_ADD);
            drawPass(2, true, press, top);
            drawPass(3, true, press, top);
        } finally {
            RenderSystem.disableBlend();
            RenderSystem.depthMask(true);
            GL20.glBlendEquationSeparate(equation, alphaEquation);
        }
    }

    private static void drawPass(int pass, boolean active, float press, float top) {
        shader.safeGetUniform("GlowPass").set((float) pass);
        shader.apply();
        RenderSystem.depthMask(pass == 0);
        if (pass == 0) RenderSystem.disableBlend();
        else {
            RenderSystem.enableBlend();
            RenderSystem.blendFuncSeparate(GL11.GL_ONE, GL11.GL_ONE, GL11.GL_ONE, GL11.GL_ONE);
        }
        model.draw(parts, pass, active, press, top);
    }
}
