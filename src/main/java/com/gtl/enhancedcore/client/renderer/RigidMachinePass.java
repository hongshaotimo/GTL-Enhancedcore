package com.gtl.enhancedcore.client.renderer;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL20;
import org.lwjgl.system.MemoryStack;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

/** A single save/restore boundary for adjacent rigid-machine draws. Never cross a foreign draw. */
final class RigidMachinePass implements AutoCloseable {
    private final GiantMachinePass pass = new GiantMachinePass();
    private final Matrix3f normals = new Matrix3f();
    private int active, one, two, rgb, alpha, front, cull;
    private boolean started, red, green, blue, alphaWrite;

    static boolean compatible(ResourceLocation source, int program) {
        String path = "/assets/" + source.getNamespace() + "/shaders/core/" + source.getPath() + ".vsh";
        try (var stream = RigidMachinePass.class.getResourceAsStream(path)) {
            if (stream == null || !MeshCoverage.compatible(program, new String(stream.readAllBytes(), StandardCharsets.UTF_8)))
                return false;
            MeshCoverage.initialize();
            return true;
        } catch (IOException | RuntimeException | LinkageError e) {
            // An overridden/opaque program can always use the original stream.
            return false;
        }
    }

    private static int bound(int unit) {
        GlStateManager._activeTexture(unit);
        return GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
    }

    void begin(ShaderInstance hardware, Matrix4f projection, float light, Matrix4f basis, int detail, int texture) {
        if (!started) {
            active = GlStateManager._getActiveTexture();
            one = bound(GL13.GL_TEXTURE1);
            two = bound(GL13.GL_TEXTURE2);
            GlStateManager._activeTexture(active);
            rgb = GL11.glGetInteger(GL20.GL_BLEND_EQUATION_RGB);
            alpha = GL11.glGetInteger(GL20.GL_BLEND_EQUATION_ALPHA);
            front = GL11.glGetInteger(GL11.GL_FRONT_FACE);
            cull = GL11.glGetInteger(GL11.GL_CULL_FACE_MODE);
            try (var scratch = MemoryStack.stackPush()) {
                var mask = scratch.malloc(4);
                GL11.glGetBooleanv(GL11.GL_COLOR_WRITEMASK, mask);
                red = mask.get(0) != 0; green = mask.get(1) != 0;
                blue = mask.get(2) != 0; alphaWrite = mask.get(3) != 0;
            }
            started = true;
        } else {
            // A prior optical layer or HDR composite can leave depth and culling in a different state.
            RenderSystem.enableDepthTest();
            RenderSystem.depthFunc(GL11.GL_LEQUAL);
            RenderSystem.depthMask(true);
            RenderSystem.disableBlend();
            RenderSystem.disableCull();
            RenderSystem.colorMask(red, green, blue, alphaWrite);
            GL20.glBlendEquationSeparate(rgb, alpha);
            GL11.glFrontFace(front);
            GL11.glCullFace(cull);
        }
        pass.begin(hardware, projection, light);
        hardware.setSampler("Sampler0", texture);
        hardware.safeGetUniform("NormalToWorld").set(normals.set(basis));
        hardware.safeGetUniform("Effects").set(detail > 0 ? 1f : 0f);
    }

    void optics(ShaderInstance optics, Matrix4f projection) { pass.begin(optics, projection, 1); }

    static void apply(ShaderInstance shader, Matrix4f view, float seconds, float drive) {
        shader.safeGetUniform("ModelViewMat").set(view);
        shader.safeGetUniform("Seconds").set(seconds);
        shader.safeGetUniform("Drive").set(drive);
        shader.apply();
        RenderSystem.disableBlend();
        RenderSystem.depthMask(true);
    }

    @Override public void close() {
        if (!started) return;
        try {
            pass.close();
        } finally {
            GL20.glBlendEquationSeparate(rgb, alpha);
            GL11.glFrontFace(front);
            GL11.glCullFace(cull);
            GlStateManager._activeTexture(GL13.GL_TEXTURE1);
            GlStateManager._bindTexture(one);
            GlStateManager._activeTexture(GL13.GL_TEXTURE2);
            GlStateManager._bindTexture(two);
            GlStateManager._activeTexture(active);
        }
    }
}
