package com.gtl.enhancedcore.client.renderer;

import com.gtl.enhancedcore.GTLEnhancedcore;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL20;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterShadersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import java.io.IOException;
import java.util.List;

/** Analytic photosphere plus depth-tested, bounded optical ribbons. No entities or particles. */
@Mod.EventBusSubscriber(modid=GTLEnhancedcore.MOD_ID,bus=Mod.EventBusSubscriber.Bus.MOD,value=Dist.CLIENT)
public final class StellarForgeRenderer {
    private static ShaderInstance star, flow;
    private static final float[][][] BOX = {
            {{1,-1,-1},{1,-1,1},{1,1,1},{1,1,-1}},{{-1,-1,1},{-1,-1,-1},{-1,1,-1},{-1,1,1}},
            {{-1,1,-1},{1,1,-1},{1,1,1},{-1,1,1}},{{-1,-1,1},{1,-1,1},{1,-1,-1},{-1,-1,-1}},
            {{1,-1,1},{-1,-1,1},{-1,1,1},{1,1,1}},{{-1,-1,-1},{1,-1,-1},{1,1,-1},{-1,1,-1}}};
    private StellarForgeRenderer() {}

    @SubscribeEvent public static void register(RegisterShadersEvent event) throws IOException {
        event.registerShader(new ShaderInstance(event.getResourceProvider(),GTLEnhancedcore.id("stellar_forge"),
                DefaultVertexFormat.POSITION),loaded->star=loaded);
        event.registerShader(new ShaderInstance(event.getResourceProvider(),GTLEnhancedcore.id("stellar_flow"),
                DefaultVertexFormat.POSITION_COLOR_TEX),loaded->flow=loaded);
    }
    public static boolean ready() { return star != null && flow != null; }
    static void render(Matrix4f fieldView, Matrix4f projection, double seconds, double distance) {
        if (!ready() || Math.abs(fieldView.determinant()) < 1e-7F) return;
        float phase = StellarForgeCycle.phase(seconds), opacity = 1f;
        var inverse = new Matrix4f(fieldView).invert();
        var eye = inverse.transformPosition(new Vector3f());
        int equation = GL11.glGetInteger(GL20.GL_BLEND_EQUATION_RGB);
        int alphaEquation = GL11.glGetInteger(GL20.GL_BLEND_EQUATION_ALPHA);
        // BufferUploader.drawWithShader overwrites ProjMat with the non-jittered global projection.
        // The immediate buffer below uses the same event projection as the shell and native scene.
        BufferUploader.reset();
        try (var scope = new GiantMachinePass()) {
            scope.begin(star, projection, 1);
            star.safeGetUniform("FieldViewMat").set(fieldView);
            star.safeGetUniform("InverseFieldViewMat").set(inverse);
            star.safeGetUniform("PhaseTime").set((float)seconds);
            star.safeGetUniform("Pressure").set(StellarForgeCycle.pressure(phase));
            star.safeGetUniform("Pulse").set(StellarForgeCycle.pulse(phase));
            star.safeGetUniform("Visibility").set(opacity);
            star.safeGetUniform("Detail").set(distance < 150 ? 1 : 0);
            RenderSystem.enableCull();
            drawStar(0, fieldView.determinant() < 0);
            drawStar(1, fieldView.determinant() < 0);
            RenderSystem.disableCull();
            scope.begin(flow, projection, 1);
            flow.safeGetUniform("FieldViewMat").set(fieldView);
            flow.safeGetUniform("PhaseTime").set((float)seconds);
            flow.safeGetUniform("CyclePhase").set(phase);
            flow.safeGetUniform("Detail").set(distance < 150 ? 1 : 0);
            int stride = StellarForgeCycle.stride(distance);
            begin(0);
            for (var path : StellarForgePaths.ARCS)
                ribbon(path,eye,.23F,.18F,.88F,1F,opacity*(.5F+.38F*StellarForgeCycle.pressure(phase)),stride);
            end();
            begin(1);
            for (var path : StellarForgePaths.FEEDS) ribbon(path,eye,.18F,1F,.87F,.5F,opacity*.92F,1);
            end();
            begin(2);
            for (var path : StellarForgePaths.CHANNELS) ribbon(path,eye,.21F,1F,.70F,.22F,opacity,1);
            end();
            begin(3);
            for (var wave : StellarForgePaths.WAVES) {
                float alpha = opacity*StellarForgeCycle.wave(phase,wave.delay());
                if (alpha > .001F) ribbon(wave.path(),eye,.23F,1F,.64F,.13F,alpha,1);
            }
            end();
        } finally {
            GL20.glBlendEquationSeparate(equation, alphaEquation);
        }
    }

    private static void additive() {
        RenderSystem.depthMask(false);
        RenderSystem.enableBlend();
        GL20.glBlendEquationSeparate(GL14.GL_FUNC_ADD, GL14.GL_FUNC_ADD);
        RenderSystem.blendFuncSeparate(GL11.GL_ONE, GL11.GL_ONE, GL11.GL_ZERO, GL11.GL_ONE);
    }

    private static void drawStar(int pass, boolean mirrored) {
        star.safeGetUniform("Pass").set(pass);
        star.apply();
        if (pass == 0) {
            RenderSystem.depthMask(true);
            RenderSystem.disableBlend();
        } else additive();
        var buffer = MachineEffectGeometry.vertices();
        buffer.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION);
        for (var face : BOX) for (int i = 0; i < 4; i++) {
            var p = face[mirrored ? 3 - i : i];
            buffer.vertex(p[0] * 15.1F, p[1] * 15.1F, p[2] * 15.1F).endVertex();
        }
        BufferUploader.draw(buffer.end());
        BufferUploader.reset();
    }

    private static void begin(int kind) {
        flow.safeGetUniform("Kind").set(kind);
        MachineEffectGeometry.vertices().begin(VertexFormat.Mode.QUADS,DefaultVertexFormat.POSITION_COLOR_TEX);
    }
    private static void end() {
        var data = MachineEffectGeometry.vertices().end();
        if (data.drawState().vertexCount() == 0) {
            data.release();
            return;
        }
        flow.apply();
        additive();
        BufferUploader.draw(data);
        BufferUploader.reset();
    }
    private static void ribbon(List<Vector3f> points,Vector3f eye,float width,float r,float g,float b,float alpha,int stride) {
        float distance=0;
        for (int i=0;i<points.size()-1;) {
            int next=Math.min(points.size()-1,i+stride);
            var a=points.get(i);var c=points.get(next);
            var tangent=new Vector3f(c).sub(a);
            var side=new Vector3f(tangent).cross(new Vector3f(eye).sub(a));
            if (side.lengthSquared()<1e-9F) side.set(0,1,0).cross(tangent);
            if (side.lengthSquared()<1e-9F) side.set(1,0,0);
            side.normalize(width);
            float stop=distance+a.distance(c);
            vertex(a,side,-1,distance,r,g,b,alpha);vertex(a,side,1,distance,r,g,b,alpha);
            vertex(c,side,1,stop,r,g,b,alpha);vertex(c,side,-1,stop,r,g,b,alpha);
            distance=stop;i=next;
        }
    }
    private static void vertex(Vector3f p,Vector3f side,int sign,float u,float r,float g,float b,float alpha) {
        MachineEffectGeometry.vertices().vertex(p.x+side.x*sign,p.y+side.y*sign,p.z+side.z*sign)
                .color(r,g,b,alpha).uv(u,sign).endVertex();
    }
}
