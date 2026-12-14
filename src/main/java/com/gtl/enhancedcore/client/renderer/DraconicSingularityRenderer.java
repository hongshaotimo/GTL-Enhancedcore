package com.gtl.enhancedcore.client.renderer;

import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.common.structure.DraconicModel;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterShadersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL20;

import java.io.IOException;
import java.util.Random;

/** Immediate, depth-tested world effect; the caller owns the working state and the world render hook. */
@Mod.EventBusSubscriber(modid = GTLEnhancedcore.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class DraconicSingularityRenderer {
    /** Includes the outward/inward dust; use this sphere for effect culling. */
    public static final double EFFECT_RADIUS = 61.0;
    private static final float TAU = (float) (2.0 * Math.PI);
    private static final int SHADOW = 0, LIGHT = 1, DUST = 2;
    private static final float[][][] HULL = {
            {{1,-1,-1},{1,-1,1},{1,1,1},{1,1,-1}},
            {{-1,-1,1},{-1,-1,-1},{-1,1,-1},{-1,1,1}},
            {{-1,1,-1},{1,1,-1},{1,1,1},{-1,1,1}},
            {{-1,-1,1},{1,-1,1},{1,-1,-1},{-1,-1,-1}},
            {{1,-1,1},{-1,-1,1},{-1,1,1},{1,1,1}},
            {{-1,-1,-1},{1,-1,-1},{1,1,-1},{-1,1,-1}}
    };
    private static final Dust[] PARTICLES = makeDust();
    private static ShaderInstance shader;

    private DraconicSingularityRenderer() {}

    @SubscribeEvent
    public static void registerShader(RegisterShadersEvent event) throws IOException {
        event.registerShader(new ShaderInstance(event.getResourceProvider(), GTLEnhancedcore.id("draconic_singularity"),
                DefaultVertexFormat.POSITION_COLOR_TEX), loaded -> shader = loaded);
    }

    /**
     * The pose contains the camera rotation and center-minus-camera translation.
     * The caller scopes render state with CelestialVfxState and keeps its world target bound.
     */
    static void render(PoseStack pose, Matrix4f projection, Vec3 cameraFromCenter, Matrix4f basis, DraconicPhase phase) {
        if (shader == null || MachineShaders.shadow()) return;
        float scale = phase.scale(), birth = phase.birth(), horizon = phase.horizon();
        boolean creating = phase.creating();
        Matrix4f view = pose.last().pose();
        Matrix4f clip = new Matrix4f(projection).mul(view);
        shader.safeGetUniform("FieldClip").set(clip);
        shader.safeGetUniform("Eye").set((float) cameraFromCenter.x, (float) cameraFromCenter.y, (float) cameraFromCenter.z);
        shader.safeGetUniform("Cycle").set(scale, phase.power(), horizon, creating ? birth : -1.0F);
        shader.safeGetUniform("Clock").set(phase.clock());
        shader.safeGetUniform("Breath").set(phase.breath());

        // The outer state guard restores enable/masks/factors, but not blend equations.
        int equationRgb = GL11.glGetInteger(GL20.GL_BLEND_EQUATION_RGB);
        int equationAlpha = GL11.glGetInteger(GL20.GL_BLEND_EQUATION_ALPHA);
        try {
            RenderSystem.setShader(() -> shader);
            // ShaderInstance caches blend modes; establish the factors even if apply skips them.
            RenderSystem.enableBlend();
            RenderSystem.blendEquation(GL14.GL_FUNC_ADD);
            RenderSystem.blendFuncSeparate(GL11.GL_ONE, GL11.GL_ONE_MINUS_SRC_ALPHA, GL11.GL_ONE, GL11.GL_ONE_MINUS_SRC_ALPHA);
            RenderSystem.enableDepthTest();
            RenderSystem.depthFunc(GL11.GL_LEQUAL);
            RenderSystem.enableCull();
            RenderSystem.colorMask(true, true, true, true);
            float hull = Math.max(13.7F * scale, creating ? 18.0F * birth + 1.2F : 0.0F);
            if (horizon > 0.0F) {
                RenderSystem.depthMask(horizon >= 1.0F);
                drawHull(SHADOW, 4.2F * scale);
            }
            RenderSystem.depthMask(false);
            drawHull(LIGHT, hull);
            drawDust(view, basis, phase);
        } finally {
            GL20.glBlendEquationSeparate(equationRgb, equationAlpha);
        }
    }

    static void drawHull(int pass, float radius) {
        shader.safeGetUniform("Pass").set(pass);
        BufferBuilder buffer = begin();
        // Inward winding draws only the exit faces, even when the camera enters the proxy.
        for (float[][] face : HULL) {
            for (float[] v : face) vertex(buffer, v[0] * radius, v[1] * radius, v[2] * radius, 0.0F, 0.0F, 1.0F);
        }
        BufferUploader.drawWithShader(buffer.end());
    }

    private static void drawDust(Matrix4f view, Matrix4f basis, DraconicPhase phase) {
        float tick = phase.tick(), birth = phase.birth(), collapse = phase.collapse(), clock = phase.clock();
        shader.safeGetUniform("Pass").set(DUST);
        BufferBuilder buffer = begin();
        Vector3f right = new Vector3f(view.m00(), view.m10(), view.m20()).normalize();
        Vector3f up = new Vector3f(view.m01(), view.m11(), view.m21()).normalize();
        // Integrate a speed that grows through annihilation and reverses during creation.
        double progress = Math.min(1.0, tick / 160.0);
        double drift = phase.index() * 0.25 - 0.16 * progress - 0.46 * progress * progress
                - 0.13 * collapse + birth - 0.60 * birth * (1.0 - birth);
        float opacity = tick >= 200.0F ? lerp(0.14F, 0.72F, smooth(birth)) : lerp(0.72F, 0.14F, smooth(collapse));
        for (Dust dust : PARTICLES) {
            double travel = dust.offset + drift;
            float f = (float) (travel - Math.floor(travel));
            float radius = 5.0F + 21.5F * f;
            float angle = dust.angle + clock * 8.0F - radius * 0.21F;
            float x = radius * (float) Math.cos(angle), z = radius * (float) Math.sin(angle);
            float y = dust.height * (1.2F + 6.5F * f);
            float size = dust.size;
            float alpha = opacity * dust.brightness * smooth(clamp(f * 12.0F)) * smooth(clamp((1.0F - f) * 8.0F));
            sprite(buffer, right, up, x, y, z, size, alpha);
        }
        // The pulse leaves the inset conductors and crosses the chamber to the accretion disc.
        var point = new Vector3f();
        float lampPower = phase.lampPower();
        for (int arm = 0; arm < 4; arm++) {
            var tip = DraconicModel.aperture(arm);
            float radius = (float) Math.hypot(tip.x, tip.z);
            float angle = (float) Math.atan2(tip.z, tip.x);
            for (int i = 1; i < 24; i++) {
                float f = i / 24.0F;
                float r = lerp(radius, Math.max(.8F, 8.7F * phase.scale()), f);
                float a = angle + .38F*f*f;
                float y = tip.y * (1-f) + .40F*(float) Math.sin(Math.PI*f);
                point.set(r*(float) Math.cos(a), y, r*(float) Math.sin(a));
                float wave = phase.flow(point.x, point.y, point.z);
                float gate = smooth(f*9) * smooth((1-f)*7);
                float alpha = gate * lampPower * (.46F + .54F*wave*wave);
                point.mulDirection(basis);
                sprite(buffer, right, up, point.x, point.y, point.z, .16F + .21F*wave, alpha);
            }
        }
        BufferUploader.drawWithShader(buffer.end());
    }

    private static void sprite(BufferBuilder buffer, Vector3f right, Vector3f up,
                               float x, float y, float z, float size, float alpha) {
        for (int i = 0; i < 4; i++) {
            float u = i == 1 || i == 2 ? 1.0F : 0.0F;
            float v = i >= 2 ? 1.0F : 0.0F;
            float dx = (u * 2.0F - 1.0F) * size, dy = (v * 2.0F - 1.0F) * size;
            vertex(buffer, x + right.x * dx + up.x * dy, y + right.y * dx + up.y * dy,
                    z + right.z * dx + up.z * dy, u, v, alpha);
        }
    }

    private static BufferBuilder begin() {
        BufferBuilder buffer = MachineEffectGeometry.vertices();
        buffer.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR_TEX);
        return buffer;
    }

    private static void vertex(BufferBuilder buffer, float x, float y, float z, float u, float v, float alpha) {
        buffer.vertex(x, y, z).color(255, 255, 255, Math.round(alpha * 255.0F)).uv(u, v).endVertex();
    }

    private static Dust[] makeDust() {
        Random random = new Random(0xD2AC0C0EL);
        Dust[] result = new Dust[420];
        for (int i = 0; i < result.length; i++) {
            result[i] = new Dust(random.nextFloat(), random.nextFloat() * TAU, random.nextFloat() - 0.5F,
                    lerp(0.055F, 0.155F, random.nextFloat()), lerp(0.35F, 1.0F, random.nextFloat()));
        }
        return result;
    }

    private static float clamp(float value) { return Math.max(0.0F, Math.min(1.0F, value)); }
    private static float smooth(float value) { return value * value * (3.0F - 2.0F * value); }
    private static float lerp(float a, float b, float t) { return a + (b - a) * t; }

    private record Dust(float offset, float angle, float height, float size, float brightness) {}
}
