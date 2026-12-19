package com.gtl.enhancedcore.client.renderer;

import com.gtl.enhancedcore.common.structure.ShellImage.Kind;

import com.gtl.enhancedcore.client.renderer.MachineTexture.Spec;
import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.common.machine.CausalityTerminalMachine;
import com.gtl.enhancedcore.common.structure.CausalityShell;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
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

public final class CausalityRenderer {
    private static final ResourceLocation ATLAS=GTLEnhancedcore.id("textures/causality_terminal.png");
    private static final Matrix4f FRAME=new Matrix4f();
    private static final Matrix3f NORMAL=new Matrix3f();
    private static ShaderInstance shader;
    private static int parts;

    private static CausalityModel model;
    public static final MachineResidency.Asset<CausalityModel> RESIDENT = new MachineResidency.Asset<>(
            CausalityModel::new, next -> model = next, 1, Spec.atlas(ATLAS));

    private CausalityRenderer() {}

    @Mod.EventBusSubscriber(modid=GTLEnhancedcore.MOD_ID,value=Dist.CLIENT,bus=Mod.EventBusSubscriber.Bus.MOD)
    public static final class CausalityShaders {
        @SubscribeEvent
        public static void register(RegisterShadersEvent event) throws java.io.IOException {
            event.registerShader(new ShaderInstance(event.getResourceProvider(),GTLEnhancedcore.id("causality_terminal"),
                    DefaultVertexFormat.POSITION_TEX_COLOR_NORMAL),loaded -> {
                shader=loaded;
                parts=GL20.glGetUniformLocation(loaded.getId(),"Parts[0]");
                RESIDENT.enable();
            });
        }
    }

    static void renderWorld(GiantMachinePass pass,RenderLevelStageEvent event,Matrix4f view,CausalityShell[] shells,float exposure) {
        if (shader == null || CausalityRenderer.model == null) return;
        var eye=event.getCamera().getPosition();
        var projection=event.getProjectionMatrix();
        for (var shell:shells) {
            if (!GiantMachinePass.visible(event,shell.machine,shell.bounds)) continue;
            GiantMachinePass.worldFrame(FRAME, view, eye, shell.placement().origin(), shell.glbBasis);
            pass.bind(shader,RESIDENT.texture(0),projection,exposure);
            draw(FRAME,shell.glbBasis,projection,shell.machine,event.getPartialTick());
        }
        for (var image : ShellClient.images(Kind.TERMINAL)) {
            if (!image.visible(event)) continue;
            pass.bind(shader, RESIDENT.texture(0), projection, exposure);
            var frame = image.frame(view, eye);
            bindFrame(frame, image.basis);
            model.draw(frame, projection, parts, image.time(), event.getPartialTick(),
                    image.motion.phase(), (byte)image.motion.count(), image.motion.event());
        }
    }

    public static void drawOffscreen(Matrix4f frame,Matrix4f basis,Matrix4f projection,CausalityTerminalMachine machine,float partial) {
        if (shader == null || RESIDENT.model() == null) return;
        try (var pass=new GiantMachinePass()) {
            pass.bind(shader,RESIDENT.texture(0),projection,1);
            draw(frame,basis,projection,machine,partial);
        }
    }

    public static void preview(Matrix4f frame, Matrix4f basis, Matrix4f projection) {
        if (shader == null || RESIDENT.model() == null) return;
        try (var pass = new GiantMachinePass()) {
            pass.bind(shader, RESIDENT.texture(0), projection, 1);
            bindFrame(frame, basis);
            model.draw(frame, projection, parts, 0, 0, -1, (byte) 0, 0);
        }
    }

    private static void draw(Matrix4f frame,Matrix4f basis,Matrix4f projection,CausalityTerminalMachine machine,float partial) {
        bindFrame(frame, basis);
        model.draw(frame,projection,parts,machine.getLevel().getGameTime(),partial,
                machine.getActiveStart(),machine.getVerdictKind(),machine.getVerdictTick());
    }

    private static void bindFrame(Matrix4f frame, Matrix4f basis) {
        shader.safeGetUniform("ModelViewMat").set(frame);
        shader.safeGetUniform("NormalToWorld").set(NORMAL.set(basis));
        shader.apply();
    }
}
