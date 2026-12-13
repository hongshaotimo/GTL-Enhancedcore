package com.gtl.enhancedcore.client.renderer;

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
            });
        }
    }

    public static void preview(Matrix4f frame, Matrix4f projection) {
        if (shader == null) return;
        try (var pass = new GiantMachinePass()) {
            pass.bind(shader, ATLAS, projection, 1);
            shader.safeGetUniform("ModelViewMat").set(frame);
            shader.apply();
            var model = AggregationModel.INSTANCE;
            model.begin(frame, projection, transforms, normals);
            model.submit(Vec3.ZERO, Vec3.ZERO, 0, 0);
            model.flush();
        }
    }

    static void render(GiantMachinePass pass, RenderLevelStageEvent event, Matrix4f view, AggregationShell[] looms, float light) {
        if (shader == null) return;
        var eye = event.getCamera().getPosition();
        float partial = Minecraft.getInstance().isPaused() ? 0 : event.getPartialTick();
        int quality = GalaxyEffectSettings.quality();
        AggregationModel model = null;
        for (var shell : looms) {
            var machine = shell.machine;
            if (!GiantMachinePass.visible(event, machine, shell.renderBounds)) continue;
            if (model == null) {
                pass.bind(shader, ATLAS, event.getProjectionMatrix(), light);
                shader.safeGetUniform("ModelViewMat").set(view);
                shader.apply();
                model = AggregationModel.INSTANCE;
                model.begin(view, event.getProjectionMatrix(), transforms, normals);
            }
            boolean active = machine.getRecipeLogic().isWorking();
            model.submit(shell.origin, eye, shell.phase() + (active ? partial : 0), active ? quality : 0);
        }
        if (model != null) model.flush();
    }
}
