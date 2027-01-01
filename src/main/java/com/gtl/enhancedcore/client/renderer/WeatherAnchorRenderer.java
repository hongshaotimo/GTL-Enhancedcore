package com.gtl.enhancedcore.client.renderer;

import com.gtl.enhancedcore.common.structure.ShellImage.Kind;

import com.gtl.enhancedcore.client.renderer.MachineTexture.Spec;
import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.client.config.GalaxyEffectSettings;
import com.gtl.enhancedcore.common.machine.WeatherAnchorModes;
import com.gtl.enhancedcore.common.structure.WeatherAnchorShell;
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
public final class WeatherAnchorRenderer {
    private static final String NAME = WeatherAnchorShell.NAME;
    private static final net.minecraft.resources.ResourceLocation ATLAS = GTLEnhancedcore.id("textures/" + NAME + ".png");
    private static final net.minecraft.resources.ResourceLocation CLOUD = GTLEnhancedcore.id("textures/" + NAME + "_cloud.png");
    private static final Matrix4f FRAME = new Matrix4f();
    private static final Matrix3f NORMAL = new Matrix3f();
    private static ShaderInstance shader;
    private static WeatherAnchorModel model;
    private static int parts;

    public static final MachineResidency.Asset<WeatherAnchorModel> RESIDENT = new MachineResidency.Asset<>(
            WeatherAnchorModel::new, next -> {
                model = next;
                WeatherAnchorShell.setClientReady(next != null);
            }, 2, Spec.atlas(ATLAS), Spec.atlas(CLOUD));

    private WeatherAnchorRenderer() {}

    @SubscribeEvent
    public static void register(RegisterShadersEvent event) {
        shader = null;
        var provider = event.getResourceProvider();
        try {
            event.registerShader(new ShaderInstance(provider, WeatherAnchorShell.ID,
                    DefaultVertexFormat.POSITION_TEX_COLOR_NORMAL), loaded -> {
                parts = GL20.glGetUniformLocation(loaded.getId(), "Parts[0]");
                if (parts < 0 || loaded.getUniform("WeatherMask") == null || loaded.getUniform("WeatherPass") == null
                        || loaded.getUniform("WeatherFrame") == null) {
                    GTLEnhancedcore.LOGGER.error("Missing WeatherAnchor shader uniforms");
                    return;
                }
                shader = loaded;
                RESIDENT.enable();
            });
        } catch (IOException | RuntimeException e) {
            GTLEnhancedcore.LOGGER.error("Could not load WeatherAnchor shader", e);
        }
    }

    static void renderWorld(RenderLevelStageEvent event, Matrix4f view, WeatherAnchorShell[] shells, float light) {
        if (shader == null || model == null) return;
        boolean effects = GalaxyEffectSettings.quality() > 0;
        var eye = event.getCamera().getPosition();
        var projection = event.getProjectionMatrix();
        float partial = Minecraft.getInstance().isPaused() ? 0 : event.getPartialTick();
        try (var pass = new GiantMachinePass()) {
            for (var shell : shells) {
                var layout = shell.layout();
                if (layout == null || !GiantMachinePass.visible(event, shell.machine, layout.bounds())) continue;
                var basis = layout.glbBasis();
                GiantMachinePass.worldFrame(FRAME, view, eye, layout.placement().origin(), basis);
                int modes = shell.machine.getSelectedModes();
                int mask = effects && shell.machine.isAnchoring() && WeatherAnchorModes.isValid(modes) ? modes : 0;
                float frame = mask == 0 ? 0 : ((shell.machine.getLevel().getGameTime() % WeatherAnchorModel.PERIOD)
                        + partial) * 1.2f % 192f;
                draw(pass, FRAME, basis, projection, light, mask, frame);
            }
            for (var image : ShellClient.images(Kind.WEATHER)) {
                if (!image.visible(event)) continue;
                int modes = image.motion.count();
                int mask = effects && image.running() && WeatherAnchorModes.isValid(modes) ? modes : 0;
                float frame = mask == 0 ? 0 : ((image.time() % WeatherAnchorModel.PERIOD) + partial) * 1.2f % 192f;
                draw(pass, image.frame(view, eye), image.basis, projection, light, mask, frame);
            }
        }
    }

    public static void preview(Matrix4f view, Matrix4f basis, Matrix4f projection) {
        if (shader == null || RESIDENT.model() == null) return;
        try (var pass = new GiantMachinePass()) { draw(pass, view, basis, projection, 1, 0, 0); }
    }

    private static void draw(GiantMachinePass scope, Matrix4f view, Matrix4f basis, Matrix4f projection,
                             float light, int mask, float frame) {
        int visible = model.prepare(view, projection, mask, frame);
        if (visible == 0) return;
        scope.bind(shader, RESIDENT.texture(0), projection, light);
        int active = GlStateManager._getActiveTexture();
        GlStateManager._activeTexture(GL13.GL_TEXTURE1);
        int previous = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        int rgb = GL11.glGetInteger(GL20.GL_BLEND_EQUATION_RGB), alpha = GL11.glGetInteger(GL20.GL_BLEND_EQUATION_ALPHA);
        try {
            shader.setSampler("Sampler1", RESIDENT.texture(1));
            shader.safeGetUniform("ModelViewMat").set(view);
            shader.safeGetUniform("NormalToWorld").set(NORMAL.set(basis));
            shader.safeGetUniform("WeatherMask").set((float) mask);
            shader.safeGetUniform("WeatherFrame").set(frame);
            for (int pass = 0; pass < 8; pass++) {
                if ((visible & (1 << pass)) == 0) continue;
                shader.safeGetUniform("WeatherPass").set((float) pass);
                shader.apply();
                RenderSystem.depthMask(pass == 0);
                if (pass == 0) RenderSystem.disableBlend();
                else {
                    RenderSystem.enableBlend();
                    GL20.glBlendEquationSeparate(GL14.GL_FUNC_ADD, GL14.GL_FUNC_ADD);
                    if (pass == 1) RenderSystem.blendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA,
                            GL11.GL_ONE, GL11.GL_ONE_MINUS_SRC_ALPHA);
                    else RenderSystem.blendFuncSeparate(GL11.GL_ONE, GL11.GL_ONE, GL11.GL_ONE, GL11.GL_ONE);
                }
                model.draw(parts, pass);
            }
        } finally {
            shader.clear();
            shader.setSampler("Sampler1", null);
            GlStateManager._activeTexture(GL13.GL_TEXTURE1);
            GlStateManager._bindTexture(previous);
            GlStateManager._activeTexture(active);
            GL20.glBlendEquationSeparate(rgb, alpha);
        }
    }
}
