package com.gtl.enhancedcore.client.renderer;

import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.common.structure.AstrographShell;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import org.joml.Matrix4f;
import org.joml.Vector4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;
import org.lwjgl.system.MemoryStack;

/**
 * AA-1 supplies linear HDR shaders. Accumulate into floating-point color while sharing the
 * scene depth attachment (never sample, clear or copy it), then encode once over the scene.
 * No screen, depth, bloom or background image from the offline viewer is used in game.
 */
final class AstrographResolve implements AutoCloseable {
    private static final int TARGET = GL30.GL_DRAW_FRAMEBUFFER;
    private int program, array, target, texture, width, height, previous;
    private boolean warned, srgb;
    private final ModelProjection window = new ModelProjection();
    private Vector4f region;
    private int regionLocation, layerLocation;

    private static int compile(int type, String source) {
        int shader = GL20.glCreateShader(type);
        GL20.glShaderSource(shader, source);
        GL20.glCompileShader(shader);
        if (GL20.glGetShaderi(shader, GL20.GL_COMPILE_STATUS) != GL11.GL_TRUE) {
            String error = GL20.glGetShaderInfoLog(shader);
            GL20.glDeleteShader(shader);
            throw new IllegalStateException("AA-1 resolve: " + error);
        }
        return shader;
    }

    private void init() {
        int v = 0, f = 0;
        try {
            v = compile(GL20.GL_VERTEX_SHADER, """
                    #version 150
                    uniform vec4 Region;
                    void main(){
                        vec2 st = vec2(gl_VertexID & 1, gl_VertexID >> 1);
                        gl_Position = vec4(mix(Region.xy, Region.zw, st), 0., 1.);
                    }
                    """);
            f = compile(GL20.GL_FRAGMENT_SHADER, """
                    #version 150
                    uniform sampler2D Scene;
                    uniform int Layer; // 0 display, 1 opaque material, 2 transparent light
                    out vec4 fragColor;
                    void main(){
                        vec4 c = texelFetch(Scene, ivec2(gl_FragCoord.xy), 0);
                        if (Layer == 1 && c.a < .999 || Layer == 2 && c.a >= .999) discard;
                        vec3 a = max(c.rgb * .96, vec3(0.));
                        vec3 rgb = a*(1.74*a+.118)/(a*(1.69*a+.57)+.168);
                        vec3 mapped = pow(clamp(rgb,0.,1.),vec3(1./2.2));
                        // The add pass has zero coverage. In a display-referred sky an unattenuated
                        // second addition would clip the entire galaxy white; retain its hue instead.
                        float peak = max(mapped.r,max(mapped.g,mapped.b));
                        float coverage = max(clamp(c.a,0.,1.),peak*(1.65-.65*peak));
                        if (Layer == 1) coverage = c.a > 1.001 ? 2. : 1.;
                        if (Layer == 2) coverage = min(coverage, .98);
                        fragColor = vec4(mapped,coverage);
                    }
                    """);
            program = GL20.glCreateProgram();
            GL20.glAttachShader(program, v);
            GL20.glAttachShader(program, f);
            GL20.glLinkProgram(program);
            if (GL20.glGetProgrami(program, GL20.GL_LINK_STATUS) != GL11.GL_TRUE)
                throw new IllegalStateException("AA-1 resolve: " + GL20.glGetProgramInfoLog(program));
            layerLocation = GL20.glGetUniformLocation(program, "Layer");
            regionLocation = GL20.glGetUniformLocation(program, "Region");
            array = GL30.glGenVertexArrays();
            target = GL30.glGenFramebuffers();
            texture = GlStateManager._genTexture();
        } finally {
            if (v != 0) GL20.glDeleteShader(v);
            if (f != 0) GL20.glDeleteShader(f);
        }
    }

    private boolean unsupported() {
        if (!warned) GTLEnhancedcore.LOGGER.warn("AA-1: incompatible depth target, falling back to direct composition");
        warned = true;
        return false;
    }

    boolean begin(Matrix4f view, Matrix4f projection) {
        previous = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
        if (previous == 0 || GL11.glGetInteger(GL13.GL_SAMPLES) > 0) return unsupported();
        int kind = GL30.glGetFramebufferAttachmentParameteri(TARGET, GL30.GL_DEPTH_ATTACHMENT, GL30.GL_FRAMEBUFFER_ATTACHMENT_OBJECT_TYPE);
        if (kind != GL11.GL_TEXTURE && kind != GL30.GL_RENDERBUFFER) return unsupported();
        int depth = GL30.glGetFramebufferAttachmentParameteri(TARGET, GL30.GL_DEPTH_ATTACHMENT, GL30.GL_FRAMEBUFFER_ATTACHMENT_OBJECT_NAME);
        try (var stack = MemoryStack.stackPush()) {
            var viewport = stack.mallocInt(4);
            GL11.glGetIntegerv(GL11.GL_VIEWPORT, viewport);
            int w = viewport.get(0) + viewport.get(2), h = viewport.get(1) + viewport.get(3);
            if (w <= 0 || h <= 0) return unsupported();
            if (program == 0) init();
            // Only the final unfiltered read is bounded. Preserve full HDR resolution, scene depth,
            // attachment lifetime, viewport, caller scissor and all transparent draw order.
            region = viewport.get(0) == 0 && viewport.get(1) == 0
                    && !GL11.glIsEnabled(GL11.GL_STENCIL_TEST) && !GL11.glIsEnabled(GL11.GL_COLOR_LOGIC_OP)
                    ? window.rectangle(view, projection, AstrographShell.MODEL_BOUNDS, w, h) : window.full();
            GlStateManager._glBindFramebuffer(TARGET, target);
            boolean ready = false;
            try {
                if (w > width || h > height) {
                    width = Math.max(width, w);
                    height = Math.max(height, h);
                    GlStateManager._activeTexture(GL13.GL_TEXTURE0);
                    GlStateManager._bindTexture(texture);
                    GlStateManager._texImage2D(GL11.GL_TEXTURE_2D, 0, GL30.GL_RGBA16F, width, height, 0, GL11.GL_RGBA, GL11.GL_FLOAT, null);
                    GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
                    GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
                    GL30.glFramebufferTexture2D(TARGET, GL30.GL_COLOR_ATTACHMENT0, GL11.GL_TEXTURE_2D, texture, 0);
                }
                if (kind == GL11.GL_TEXTURE)
                    GL30.glFramebufferTexture2D(TARGET, GL30.GL_DEPTH_ATTACHMENT, GL11.GL_TEXTURE_2D, depth, 0);
                else GL30.glFramebufferRenderbuffer(TARGET, GL30.GL_DEPTH_ATTACHMENT, GL30.GL_RENDERBUFFER, depth);
                if (GL30.glCheckFramebufferStatus(TARGET) != GL30.GL_FRAMEBUFFER_COMPLETE) return unsupported();
                srgb = GL11.glIsEnabled(GL30.GL_FRAMEBUFFER_SRGB);
                RenderSystem.colorMask(true, true, true, true);
                GL30.glClearBufferfv(GL11.GL_COLOR, 0, stack.floats(0, 0, 0, 0));
                ready = true;
                return true;
            } finally {
                if (!ready) detach();
            }
        }
    }

    private void detach() {
        GL30.glFramebufferRenderbuffer(TARGET, GL30.GL_DEPTH_ATTACHMENT, GL30.GL_RENDERBUFFER, 0);
        GlStateManager._glBindFramebuffer(TARGET, previous);
    }

    void finish() {
        detach();
        int current = GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM);
        try {
            if (srgb) GL11.glDisable(GL30.GL_FRAMEBUFFER_SRGB);
            RenderSystem.disableCull();
            RenderSystem.disableDepthTest();
            RenderSystem.depthMask(false);
            RenderSystem.enableBlend();
            GL14.glBlendEquation(GL14.GL_FUNC_ADD);
            RenderSystem.blendFunc(GL11.GL_ONE, GL11.GL_ONE_MINUS_SRC_ALPHA);
            GlStateManager._activeTexture(GL13.GL_TEXTURE0);
            GlStateManager._bindTexture(texture);
            GlStateManager._glBindVertexArray(array);
            GlStateManager._glUseProgram(program);
            GL20.glUniform4f(regionLocation, region.x, region.y, region.z, region.w);
            // A planet can be partly covered by translucent rings. Preserve its optical
            // marker through the local HDR resolve, without using 2 as a blend factor.
            boolean materials = GiantMachinePass.writingMaterials();
            if (materials) {
                RenderSystem.disableBlend();
                GL20.glUniform1i(layerLocation, 1);
                GL11.glDrawArrays(GL11.GL_TRIANGLE_STRIP, 0, 4);
                RenderSystem.enableBlend();
            }
            GL20.glUniform1i(layerLocation, materials ? 2 : 0);
            GL11.glDrawArrays(GL11.GL_TRIANGLE_STRIP, 0, 4);
        } finally {
            GlStateManager._glUseProgram(current);
            if (srgb) GL11.glEnable(GL30.GL_FRAMEBUFFER_SRGB);
        }
    }

    @Override public void close() {
        if (target != 0) GL30.glDeleteFramebuffers(target);
        if (texture != 0) GlStateManager._deleteTexture(texture);
        if (array != 0) GL30.glDeleteVertexArrays(array);
        if (program != 0) GL20.glDeleteProgram(program);
    }
}
