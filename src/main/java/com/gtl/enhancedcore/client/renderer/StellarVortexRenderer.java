package com.gtl.enhancedcore.client.renderer;

import com.gtl.enhancedcore.common.structure.ShellImage.Kind;

import com.gtl.enhancedcore.client.renderer.MachineTexture.Spec;
import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.client.config.GalaxyEffectSettings;
import com.gtl.enhancedcore.common.structure.StellarShell;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterShadersEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL20;

/** Opaque station geometry is independent of the controller's chunk render list. */
public final class StellarVortexRenderer {
    private static final ResourceLocation ATLAS = GTLEnhancedcore.id("textures/stellar_shores.png");
    private static final Matrix4f ROOT = new Matrix4f();
    private static final Matrix3f NORMAL = new Matrix3f();
    private static ShaderInstance shader;
    private static int transforms;

    private static StellarShoresModel model;
    public static final MachineResidency.Asset<StellarShoresModel> RESIDENT = new MachineResidency.Asset<>(
            StellarShoresModel::new, next -> model = next, 1, Spec.atlas(ATLAS));

    private StellarVortexRenderer() {}

    // Forge names event wrappers by package and simple class name, omitting the enclosing renderer.
    @Mod.EventBusSubscriber(modid = GTLEnhancedcore.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
    public static final class StellarVortexShaders {
        @SubscribeEvent
        public static void register(RegisterShadersEvent event) throws java.io.IOException {
            event.registerShader(new ShaderInstance(event.getResourceProvider(), GTLEnhancedcore.id("stellar_vortex"),
                    DefaultVertexFormat.POSITION_TEX_COLOR_NORMAL), loaded -> {
                shader = loaded;
                transforms = GL20.glGetUniformLocation(shader.getId(), "Parts[0]");
                RESIDENT.enable();
            });
        }
    }

    static void renderWorld(GiantMachinePass pass, RenderLevelStageEvent event, Matrix4f view, StellarShell[] stations, float light) {
        if (shader == null || StellarVortexRenderer.model == null) return;
        var eye = event.getCamera().getPosition();
        var level = Minecraft.getInstance().level;
        for (var shell : stations) {
            var m = shell.machine;
            if (!GiantMachinePass.visible(event, m, shell.bounds)) continue;
            var p = shell.center;
            GiantMachinePass.worldFrame(ROOT, view, eye, p.x, p.y, p.z, shell.basis);
            int quality = m.isFieldActive() ? GalaxyEffectSettings.quality() : 0;
            // Drop only fine dust and survey arcs well beyond the nearest edge, never the star or hull.
            if (quality > 1 && shell.bounds.distanceToSqr(eye) > 224*224) quality = 1;
            float ticks = quality == 0 ? 0 : StellarVortexMotion.ticks(level.getGameTime(), m.getFieldStart(), event.getPartialTick());
            pass.bind(shader, RESIDENT.texture(0), event.getProjectionMatrix(), light);
            draw(ROOT, event.getProjectionMatrix(), ticks, quality, m.installedArrays(), shell.basis);
        }
        for (var image : ShellClient.images(Kind.STATION)) {
            if (!image.visible(event)) continue;
            int quality = image.running() ? GalaxyEffectSettings.quality() : 0;
            if (quality > 1 && image.shape.bounds().distanceToSqr(eye) > 224*224) quality = 1;
            float ticks = quality == 0 ? 0 : StellarVortexMotion.ticks(level.getGameTime(),
                    image.motion.phase(), event.getPartialTick());
            pass.bind(shader, RESIDENT.texture(0), event.getProjectionMatrix(), light);
            draw(image.frame(view, eye), event.getProjectionMatrix(), ticks, quality,
                    image.motion.count(), image.basis);
        }
    }

    /** The assembled structure preview uses the real basis but no powered star array. */
    public static void preview(Matrix4f frame, Matrix4f basis, Matrix4f projection) {
        if (shader == null || RESIDENT.model() == null) return;
        try (var pass = new GiantMachinePass()) {
            pass.bind(shader, RESIDENT.texture(0), projection, 1);
            draw(frame, projection, 0, 0, 0, basis);
        }
    }

    /** Other offscreen worlds draw independently of the level pass. */
    public static void draw(Matrix4f pose, Matrix4f projection, float ticks, int quality, int arrays, float light) {
        if (shader == null || RESIDENT.model() == null) return;
        try (var pass = new GiantMachinePass()) {
            pass.bind(shader, RESIDENT.texture(0), projection, light);
            draw(pose, projection, ticks, quality, arrays, null);
        }
    }

    private static void draw(Matrix4f pose, Matrix4f projection, float ticks, int quality, int arrays, Matrix4f basis) {
        var view = ROOT.set(pose).scale(1,1,-1);
        shader.safeGetUniform("ModelViewMat").set(view);
        shader.safeGetUniform("NormalToWorld").set(basis == null ? NORMAL.set(view).normal() : NORMAL.set(basis).scale(1,1,-1));
        shader.apply();
        model.draw(view, projection, transforms, quality == 0 ? 0 : ticks, quality, Math.clamp(arrays,0,64));
    }
}
