package com.gtl.enhancedcore.client.sky;

import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL33C;
import org.lwjgl.system.MemoryStack;
import static org.lwjgl.opengl.GL32C.*;

/**
 * Use raw GL in a closed scope so neither Mojang nor Oculus sees a stale state cache.
 * Do not touch texture units beyond the four declared inputs.
 */
final class VaultState implements AutoCloseable {
    private final int target = glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING);
    private final int read = glGetInteger(GL_READ_FRAMEBUFFER_BINDING);
    private final int[] samplers = GL.getCapabilities().OpenGL33 ? new int[4] : null;
    private final boolean multisample = glIsEnabled(GL_MULTISAMPLE);
    private final int rb = glGetInteger(GL_RENDERBUFFER_BINDING);
    private final int vao = glGetInteger(GL_VERTEX_ARRAY_BINDING);
    private final int array = glGetInteger(GL_ARRAY_BUFFER_BINDING);
    private final int unpackBuffer = glGetInteger(GL_PIXEL_UNPACK_BUFFER_BINDING);
    private static final int[] UNPACK = {GL_UNPACK_ROW_LENGTH, GL_UNPACK_SKIP_ROWS, GL_UNPACK_SKIP_PIXELS,
            GL_UNPACK_IMAGE_HEIGHT, GL_UNPACK_SKIP_IMAGES, GL_UNPACK_ALIGNMENT};
    private int[] unpack;
    private final int active = glGetInteger(GL_ACTIVE_TEXTURE);
    private final int program = glGetInteger(GL_CURRENT_PROGRAM);
    private final int depth = glGetInteger(GL_DEPTH_FUNC);
    private final int src = glGetInteger(GL_BLEND_SRC_RGB), dst = glGetInteger(GL_BLEND_DST_RGB);
    private final int sa = glGetInteger(GL_BLEND_SRC_ALPHA), da = glGetInteger(GL_BLEND_DST_ALPHA);
    private final int rgb = glGetInteger(GL_BLEND_EQUATION_RGB), alpha = glGetInteger(GL_BLEND_EQUATION_ALPHA);
    private final int[] viewport = new int[4], tex = new int[4];
    private final boolean test = glIsEnabled(GL_DEPTH_TEST), write = glGetBoolean(GL_DEPTH_WRITEMASK);
    private final boolean cull = glIsEnabled(GL_CULL_FACE), blend = glIsEnabled(GL_BLEND),
                          scissor = glIsEnabled(GL_SCISSOR_TEST);
    private final boolean srgb = glIsEnabled(GL_FRAMEBUFFER_SRGB);
    private final int mask;
    VaultState() {
        glGetIntegerv(GL_VIEWPORT, viewport);
        try (var stack = MemoryStack.stackPush()) {
            var rgba = stack.malloc(4);
            glGetBooleanv(GL_COLOR_WRITEMASK, rgba);
            mask = rgba.get(0) + rgba.get(1) * 2 + rgba.get(2) * 4 + rgba.get(3) * 8;
        }
        for (int i = 0; i < 4; i++) {
            glActiveTexture(GL_TEXTURE0 + i);
            if (samplers != null) {
                samplers[i] = glGetInteger(GL33C.GL_SAMPLER_BINDING);
                if (samplers[i] != 0) GL33C.glBindSampler(i, 0);
            }
            tex[i] = glGetInteger(i == 1 ? GL_TEXTURE_BINDING_3D : GL_TEXTURE_BINDING_2D);
        }
        // A null glTexImage pointer must mean allocation, even on a target resize.
        if (unpackBuffer != 0) glBindBuffer(GL_PIXEL_UNPACK_BUFFER, 0);
        glEnable(GL_MULTISAMPLE);
        glColorMask(true, true, true, true);
        glDisable(GL_SCISSOR_TEST);
        glDisable(GL_FRAMEBUFFER_SRGB);
        glDisable(GL_CULL_FACE);
        glDisable(GL_DEPTH_TEST);
        glDisable(GL_BLEND);
    }

    // NativeImage sub-rectangle uploads can leave row strides and offsets set. Our packed
    // density buffers have no padding beyond the last voxel. Do this only on first upload.
    void prepareUpload() {
        unpack = new int[UNPACK.length];
        for (int i = 0; i < UNPACK.length; i++) {
            unpack[i] = glGetInteger(UNPACK[i]);
            glPixelStorei(UNPACK[i], UNPACK[i] == GL_UNPACK_ALIGNMENT ? 1 : 0);
        }
    }

    void target() {
        glBindFramebuffer(GL_DRAW_FRAMEBUFFER, target);
        glViewport(viewport[0], viewport[1], viewport[2], viewport[3]);
    }

    static void enable(int key, boolean on) {
        if (on)
            glEnable(key);
        else
            glDisable(key);
    }

    @Override
    public void close() {
        target();
        glBindFramebuffer(GL_READ_FRAMEBUFFER, read);
        glUseProgram(program);
        glBindVertexArray(vao);
        glBindBuffer(GL_ARRAY_BUFFER, array);
        if (unpack != null)
            for (int i = 0; i < UNPACK.length; i++) glPixelStorei(UNPACK[i], unpack[i]);
        if (unpackBuffer != 0) glBindBuffer(GL_PIXEL_UNPACK_BUFFER, unpackBuffer);
        glBindRenderbuffer(GL_RENDERBUFFER, rb);
        for (int i = 0; i < 4; i++) {
            glActiveTexture(GL_TEXTURE0 + i);
            if (samplers != null && samplers[i] != 0) GL33C.glBindSampler(i, samplers[i]);
            glBindTexture(i == 1 ? GL_TEXTURE_3D : GL_TEXTURE_2D, tex[i]);
        }
        glActiveTexture(active);
        glColorMask((mask & 1) != 0, (mask & 2) != 0, (mask & 4) != 0, (mask & 8) != 0);
        glDepthMask(write);
        glDepthFunc(depth);
        glBlendEquationSeparate(rgb, alpha);
        glBlendFuncSeparate(src, dst, sa, da);
        enable(GL_DEPTH_TEST, test);
        enable(GL_CULL_FACE, cull);
        enable(GL_BLEND, blend);
        enable(GL_SCISSOR_TEST, scissor);
        enable(GL_FRAMEBUFFER_SRGB, srgb);
        enable(GL_MULTISAMPLE, multisample);
    }
}
