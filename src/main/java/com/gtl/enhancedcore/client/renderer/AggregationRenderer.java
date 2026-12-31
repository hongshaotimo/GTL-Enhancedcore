package com.gtl.enhancedcore.client.renderer;

import com.gtl.enhancedcore.common.structure.ShellImage.Kind;

import com.gtl.enhancedcore.client.renderer.MachineTexture.Spec;
import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.client.config.GalaxyEffectSettings;
import com.gtl.enhancedcore.common.structure.AggregationShell;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterShadersEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL20;

public final class AggregationRenderer {
    private static final ResourceLocation ATLAS = GTLEnhancedcore.id("textures/create_aggregation.png");
    private static ShaderInstance shader;
    private static int transforms, normals;

    private static AggregationModel model;
    public static final MachineResidency.Asset<AggregationModel> RESIDENT = new MachineResidency.Asset<>(
            AggregationModel::new, next -> model = next, 1, Spec.atlas(ATLAS));

    private AggregationRenderer() {}

    // Forge names event wrappers by package and simple class name, omitting the enclosing renderer.
    @Mod.EventBusSubscriber(modid = GTLEnhancedcore.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
    public static final class AggregationShaders {
        @SubscribeEvent
        public static void register(RegisterShadersEvent event) throws java.io.IOException {
            event.registerShader(new ShaderInstance(event.getResourceProvider(), GTLEnhancedcore.id("aggregation"),
                    DefaultVertexFormat.POSITION_TEX_COLOR_NORMAL), loaded -> {
                shader = loaded;
                transforms = GL20.glGetUniformLocation(loaded.getId(), "Parts[0]");
                normals = GL20.glGetUniformLocation(loaded.getId(), "Normals[0]");
                RESIDENT.enable();
            });
        }
    }

    public static void preview(Matrix4f frame, Matrix4f projection) {
        if (shader == null || RESIDENT.model() == null) return;
        try (var pass = new GiantMachinePass()) {
            pass.bind(shader, RESIDENT.texture(0), projection, 1);
            shader.safeGetUniform("ModelViewMat").set(frame);
            shader.apply();
            var model = RESIDENT.model();
            model.begin(frame, projection, transforms, normals);
            model.submit(Vec3.ZERO, Vec3.ZERO, 0, 0);
            model.flush();
        }
    }

    static void render(GiantMachinePass pass, RenderLevelStageEvent event, Matrix4f view, AggregationShell[] looms, float light) {
        if (shader == null || AggregationRenderer.model == null) return;
        var eye = event.getCamera().getPosition();
        float partial = Minecraft.getInstance().isPaused() ? 0 : event.getPartialTick();
        int quality = GalaxyEffectSettings.quality();
        AggregationModel model = null;
        for (var shell : looms) {
            var machine = shell.machine;
            if (!GiantMachinePass.visible(event, machine, shell.renderBounds)) continue;
            if (model == null) {
                pass.bind(shader, RESIDENT.texture(0), event.getProjectionMatrix(), light);
                shader.safeGetUniform("ModelViewMat").set(view);
                shader.apply();
                model = RESIDENT.model();
                model.begin(view, event.getProjectionMatrix(), transforms, normals);
            }
            boolean active = machine.getRecipeLogic().isWorking();
            model.submit(shell.origin, eye, shell.basis, shell.phase() + (active ? partial : 0), active ? quality : 0);
        }
        for (var image : ShellClient.images(Kind.LOOM)) {
            if (!image.visible(event)) continue;
            if (model == null) {
                pass.bind(shader, RESIDENT.texture(0), event.getProjectionMatrix(), light);
                shader.safeGetUniform("ModelViewMat").set(view);
                shader.apply();
                model = RESIDENT.model();
                model.begin(view, event.getProjectionMatrix(), transforms, normals);
            }
            boolean run = image.running();
            float phase = run ? Math.floorMod(image.time(), 480) + partial : image.motion.phase();
            model.submit(image.center, eye, image.basis, phase, run ? quality : 0);
        }
        if (model != null) model.flush();
    }
}
