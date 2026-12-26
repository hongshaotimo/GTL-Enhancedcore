package com.gtl.enhancedcore.client.afterlight.stage;

import org.lwjgl.opengl.GL;
import org.lwjgl.system.MemoryStack;

import static org.lwjgl.opengl.GL33C.*;

/** Raw GL is used only between these boundaries, never across a game renderer call. */
final class StageState implements AutoCloseable {
    private final int program = glGetInteger(GL_CURRENT_PROGRAM), vao = glGetInteger(GL_VERTEX_ARRAY_BINDING);
    private final int draw = glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING), read = glGetInteger(GL_READ_FRAMEBUFFER_BINDING);
    private final int unit = glGetInteger(GL_ACTIVE_TEXTURE);
    private final int[] textures = new int[2], samplers = new int[2], viewport = new int[4];
    private final int array;
    private final boolean samplerObjects = GL.getCapabilities().OpenGL33 || GL.getCapabilities().GL_ARB_sampler_objects;
    private final boolean depth = glIsEnabled(GL_DEPTH_TEST), write = glGetBoolean(GL_DEPTH_WRITEMASK);
    private final boolean blend = glIsEnabled(GL_BLEND), cull = glIsEnabled(GL_CULL_FACE);
    private final boolean clip = glIsEnabled(GL_SCISSOR_TEST), stencil = glIsEnabled(GL_STENCIL_TEST);
    private final boolean srgb = glIsEnabled(GL_FRAMEBUFFER_SRGB);
    private final int func = glGetInteger(GL_DEPTH_FUNC);
    private final int src = glGetInteger(GL_BLEND_SRC_RGB), dst = glGetInteger(GL_BLEND_DST_RGB);
    private final int sa = glGetInteger(GL_BLEND_SRC_ALPHA), da = glGetInteger(GL_BLEND_DST_ALPHA);
    private final int rgb = glGetInteger(GL_BLEND_EQUATION_RGB), alpha = glGetInteger(GL_BLEND_EQUATION_ALPHA);
    private final boolean red, green, blue, coverage;

    StageState() {
        glGetIntegerv(GL_VIEWPORT, viewport);
        try (var stack = MemoryStack.stackPush()) {
            var mask = stack.malloc(4);
            glGetBooleanv(GL_COLOR_WRITEMASK, mask);
            red = mask.get(0) != 0;
            green = mask.get(1) != 0;
            blue = mask.get(2) != 0;
            coverage = mask.get(3) != 0;
        }
        for (int i = 0; i < 2; i++) {
            glActiveTexture(GL_TEXTURE0 + i);
            textures[i] = glGetInteger(GL_TEXTURE_BINDING_2D);
            if (samplerObjects) samplers[i] = glGetInteger(GL_SAMPLER_BINDING);
        }
        array = glGetInteger(GL_TEXTURE_BINDING_2D_ARRAY);
        glActiveTexture(unit);
    }

    void begin(int triangle) {
        if (samplerObjects) {
            glBindSampler(0, 0);
            glBindSampler(1, 0);
        }
        glBindVertexArray(triangle);
        glDisable(GL_STENCIL_TEST);
        glDisable(GL_SCISSOR_TEST);
        glDisable(GL_FRAMEBUFFER_SRGB);
        glDisable(GL_BLEND);
        glDisable(GL_CULL_FACE);
        glDisable(GL_DEPTH_TEST);
        glColorMask(true, true, true, true);
        glDepthMask(true);
    }

    private static void restore(int attribute, boolean active) {
        if (active) glEnable(attribute);
        else glDisable(attribute);
    }

    // Reconcile all cached state before GiantMachinePass uses GlStateManager.
    // Keep the private colour/depth target and its viewport for the model.
    void beforeModel() {
        glUseProgram(program);
        glBindVertexArray(vao);
        for (int i = 0; i < 2; i++) {
            glActiveTexture(GL_TEXTURE0 + i);
            glBindTexture(GL_TEXTURE_2D, textures[i]);
            if (samplerObjects) glBindSampler(i, samplers[i]);
        }
        glBindTexture(GL_TEXTURE_2D_ARRAY, array);
        glActiveTexture(unit);
        glDepthFunc(func);
        glDepthMask(write);
        glColorMask(red, green, blue, coverage);
        glBlendFuncSeparate(src, dst, sa, da);
        glBlendEquationSeparate(rgb, alpha);
        restore(GL_DEPTH_TEST, depth);
        restore(GL_CULL_FACE, cull);
        restore(GL_BLEND, blend);
    }

    void target() {
        glBindFramebuffer(GL_DRAW_FRAMEBUFFER, draw);
        glBindFramebuffer(GL_READ_FRAMEBUFFER, read);
        glViewport(viewport[0], viewport[1], viewport[2], viewport[3]);
    }

    @Override public void close() {
        target();
        beforeModel();
        restore(GL_SCISSOR_TEST, clip);
        restore(GL_STENCIL_TEST, stencil);
        restore(GL_FRAMEBUFFER_SRGB, srgb);
    }

    static final class Upload implements AutoCloseable {
        private final int unit = glGetInteger(GL_ACTIVE_TEXTURE);
        private final int pbo = glGetInteger(GL_PIXEL_UNPACK_BUFFER_BINDING);
        private final int alignment = glGetInteger(GL_UNPACK_ALIGNMENT);
        private final int length = glGetInteger(GL_UNPACK_ROW_LENGTH), height = glGetInteger(GL_UNPACK_IMAGE_HEIGHT);
        private final int skip = glGetInteger(GL_UNPACK_SKIP_PIXELS), rows = glGetInteger(GL_UNPACK_SKIP_ROWS);
        private final int images = glGetInteger(GL_UNPACK_SKIP_IMAGES);
        private final int old, array;
        Upload() {
            glActiveTexture(GL_TEXTURE0);
            old = glGetInteger(GL_TEXTURE_BINDING_2D);
            array = glGetInteger(GL_TEXTURE_BINDING_2D_ARRAY);
            if (pbo != 0) glBindBuffer(GL_PIXEL_UNPACK_BUFFER, 0);
            glPixelStorei(GL_UNPACK_ALIGNMENT, 1);
            glPixelStorei(GL_UNPACK_ROW_LENGTH, 0);
            glPixelStorei(GL_UNPACK_IMAGE_HEIGHT, 0);
            glPixelStorei(GL_UNPACK_SKIP_PIXELS, 0);
            glPixelStorei(GL_UNPACK_SKIP_ROWS, 0);
            glPixelStorei(GL_UNPACK_SKIP_IMAGES, 0);
        }

        @Override public void close() {
            glPixelStorei(GL_UNPACK_ALIGNMENT, alignment);
            glPixelStorei(GL_UNPACK_ROW_LENGTH, length);
            glPixelStorei(GL_UNPACK_IMAGE_HEIGHT, height);
            glPixelStorei(GL_UNPACK_SKIP_PIXELS, skip);
            glPixelStorei(GL_UNPACK_SKIP_ROWS, rows);
            glPixelStorei(GL_UNPACK_SKIP_IMAGES, images);
            if (pbo != 0) glBindBuffer(GL_PIXEL_UNPACK_BUFFER, pbo);
            glBindTexture(GL_TEXTURE_2D, old);
            glBindTexture(GL_TEXTURE_2D_ARRAY, array);
            glActiveTexture(unit);
        }
    }
}
