package com.gtl.enhancedcore.client.afterlight;

import com.mojang.blaze3d.systems.RenderSystem;
import org.lwjgl.opengl.GL;
import static org.lwjgl.opengl.GL33C.*;

/** One full-screen pass. Keep ten-bit planes until conversion to the game's display buffer. */
final class FilmSurface implements AutoCloseable {
    private static final String VERTEX = """
            #version 150
            out vec2 uv;
            void main() {
                vec2 p = vec2((gl_VertexID << 1) & 2, gl_VertexID & 2);
                gl_Position = vec4(p * 2.0 - 1.0, 0.0, 1.0);
                uv = vec2(p.x, 1.0 - p.y);
            }
            """;
    private static final String FRAGMENT = """
            #version 150
            in vec2 uv;
            uniform sampler2D planeY;
            uniform sampler2D planeU;
            uniform sampler2D planeV;
            uniform vec2 fit;
            uniform vec3 transition;
            out vec4 color;
            void main() {
                vec2 p = (uv - 0.5) * fit + 0.5;
                float entering = transition.x;
                float opacity = transition.y;
                float light = transition.z;
                if (any(lessThan(p, vec2(0))) || any(greaterThan(p, vec2(1)))) {
                    color = vec4(0, 0, 0, smoothstep(0.03, 0.78, entering) * opacity);
                    return;
                }
                vec3 raw = vec3(texture(planeY,p).r, texture(planeU,p).r, texture(planeV,p).r);
                vec3 yuv = (raw * 65535.0 - vec3(64,512,512)) / vec3(876,896,896);
                vec3 rgb = yuv.xxx + vec3(1.5748 * yuv.z, -0.187324 * yuv.y - 0.468124 * yuv.z, 1.8556 * yuv.y);
                // Begin over the pickup and let the edges of the altar dissolve a fraction later.
                float edge = length((p - vec2(0.49,0.54)) * vec2(1.3, 0.85));
                float delay = 0.21 * edge;
                float reveal = smoothstep(0.01 + delay, 0.82 + delay, entering);
                color = vec4(clamp(rgb,0.0,1.0) * light, opacity * reveal);
            }
            """;

    private final int[] planes = new int[3];
    private final boolean samplers = GL.getCapabilities().OpenGL33 || GL.getCapabilities().GL_ARB_sampler_objects;
    private int program, vao, fit, transition;
    private final int[] textures = new int[3], previousSamplers = new int[3];
    private int frame = -1;

    FilmSurface() {
        RenderSystem.assertOnRenderThread();
        int previous = glGetInteger(GL_CURRENT_PROGRAM);
        try {
            program = glCreateProgram();
            shader(GL_VERTEX_SHADER, VERTEX);
            shader(GL_FRAGMENT_SHADER, FRAGMENT);
            glLinkProgram(program);
            if (glGetProgrami(program, GL_LINK_STATUS) == GL_FALSE)
                throw new IllegalStateException(glGetProgramInfoLog(program));
            glUseProgram(program);
            glUniform1i(glGetUniformLocation(program, "planeY"), 0);
            glUniform1i(glGetUniformLocation(program, "planeU"), 1);
            glUniform1i(glGetUniformLocation(program, "planeV"), 2);
            fit = glGetUniformLocation(program, "fit");
            transition = glGetUniformLocation(program, "transition");
            vao = glGenVertexArrays();
            glGenTextures(planes);
        } catch (RuntimeException | LinkageError e) {
            close();
            throw e;
        } finally {
            glUseProgram(previous);
        }
    }

    private void shader(int type, String source) {
        int shader = glCreateShader(type);
        try {
            glShaderSource(shader, source);
            glCompileShader(shader);
            if (glGetShaderi(shader, GL_COMPILE_STATUS) == GL_FALSE)
                throw new IllegalStateException(glGetShaderInfoLog(shader));
            glAttachShader(program, shader);
        } finally {
            glDeleteShader(shader);
        }
    }

    int frame() { return frame; }

    void upload(FilmDecoder.Picture picture) {
        RenderSystem.assertOnRenderThread();
        int unit = glGetInteger(GL_ACTIVE_TEXTURE);
        glActiveTexture(GL_TEXTURE0);
        int old = glGetInteger(GL_TEXTURE_BINDING_2D);
        int pbo = glGetInteger(GL_PIXEL_UNPACK_BUFFER_BINDING);
        int length = glGetInteger(GL_UNPACK_ROW_LENGTH);
        int alignment = glGetInteger(GL_UNPACK_ALIGNMENT);
        int skip = glGetInteger(GL_UNPACK_SKIP_PIXELS);
        int rows = glGetInteger(GL_UNPACK_SKIP_ROWS);
        try {
            if (pbo != 0) glBindBuffer(GL_PIXEL_UNPACK_BUFFER, 0);
            glPixelStorei(GL_UNPACK_ALIGNMENT, 2);
            glPixelStorei(GL_UNPACK_SKIP_PIXELS, 0);
            glPixelStorei(GL_UNPACK_SKIP_ROWS, 0);
            for (int i = 0; i < 3; i++) {
                int w = FilmDecoder.WIDTH / (i == 0 ? 1 : 2);
                int h = FilmDecoder.HEIGHT / (i == 0 ? 1 : 2);
                glBindTexture(GL_TEXTURE_2D, planes[i]);
                glPixelStorei(GL_UNPACK_ROW_LENGTH, (int) picture.stride(i) / 2);
                if (frame < 0) {
                    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_LINEAR);
                    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_LINEAR);
                    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
                    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
                    glTexImage2D(GL_TEXTURE_2D, 0, GL_R16, w, h, 0, GL_RED, GL_UNSIGNED_SHORT, picture.pixels(i));
                } else {
                    glTexSubImage2D(GL_TEXTURE_2D, 0, 0, 0, w, h, GL_RED, GL_UNSIGNED_SHORT, picture.pixels(i));
                }
            }
            frame = picture.index();
        } finally {
            glPixelStorei(GL_UNPACK_ROW_LENGTH, length);
            glPixelStorei(GL_UNPACK_ALIGNMENT, alignment);
            glPixelStorei(GL_UNPACK_SKIP_PIXELS, skip);
            glPixelStorei(GL_UNPACK_SKIP_ROWS, rows);
            if (pbo != 0) glBindBuffer(GL_PIXEL_UNPACK_BUFFER, pbo);
            glBindTexture(GL_TEXTURE_2D, old);
            glActiveTexture(unit);
        }
    }

    // This pass runs after the GUI. Restore the exact incoming state, including shader-pack sampler bindings.
    void draw(int width, int height, float intro, float opacity, float light) {
        if (frame < 0 || width < 1 || height < 1) return;
        RenderSystem.assertOnRenderThread();
        int prevProgram = glGetInteger(GL_CURRENT_PROGRAM), prevVao = glGetInteger(GL_VERTEX_ARRAY_BINDING);
        int unit = glGetInteger(GL_ACTIVE_TEXTURE);
        boolean blend = glIsEnabled(GL_BLEND), depth = glIsEnabled(GL_DEPTH_TEST), cull = glIsEnabled(GL_CULL_FACE);
        boolean scissor = glIsEnabled(GL_SCISSOR_TEST), srgb = glIsEnabled(GL_FRAMEBUFFER_SRGB);
        int src = glGetInteger(GL_BLEND_SRC_RGB), dst = glGetInteger(GL_BLEND_DST_RGB);
        int sa = glGetInteger(GL_BLEND_SRC_ALPHA), da = glGetInteger(GL_BLEND_DST_ALPHA);
        int eq = glGetInteger(GL_BLEND_EQUATION_RGB), eqa = glGetInteger(GL_BLEND_EQUATION_ALPHA);
        int bound = 0;
        try {
            glUseProgram(program);
            glBindVertexArray(vao);
            glDisable(GL_DEPTH_TEST);
            glDisable(GL_CULL_FACE);
            glDisable(GL_SCISSOR_TEST);
            glDisable(GL_FRAMEBUFFER_SRGB);
            glEnable(GL_BLEND);
            glBlendEquation(GL_FUNC_ADD);
            glBlendFuncSeparate(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA, GL_ONE, GL_ONE_MINUS_SRC_ALPHA);
            for (int i = 0; i < 3; i++) {
                glActiveTexture(GL_TEXTURE0 + i);
                textures[i] = glGetInteger(GL_TEXTURE_BINDING_2D);
                if (samplers) {
                    previousSamplers[i] = glGetInteger(GL_SAMPLER_BINDING);
                    glBindSampler(i, 0);
                }
                bound++;
                glBindTexture(GL_TEXTURE_2D, planes[i]);
            }
            float ratio = (float) width * FilmDecoder.HEIGHT / ((float) height * FilmDecoder.WIDTH);
            glUniform2f(fit, Math.max(1, ratio), Math.max(1, 1 / ratio));
            glUniform3f(transition, intro, opacity, light);
            glDrawArrays(GL_TRIANGLES, 0, 3);
        } finally {
            for (int i = 0; i < bound; i++) {
                glActiveTexture(GL_TEXTURE0 + i);
                glBindTexture(GL_TEXTURE_2D, textures[i]);
                if (samplers) glBindSampler(i, previousSamplers[i]);
            }
            glActiveTexture(unit);
            glBlendFuncSeparate(src, dst, sa, da);
            glBlendEquationSeparate(eq, eqa);
            if (!blend) glDisable(GL_BLEND);
            if (depth) glEnable(GL_DEPTH_TEST);
            if (cull) glEnable(GL_CULL_FACE);
            if (scissor) glEnable(GL_SCISSOR_TEST);
            if (srgb) glEnable(GL_FRAMEBUFFER_SRGB);
            glBindVertexArray(prevVao);
            glUseProgram(prevProgram);
        }
    }

    @Override
    public void close() {
        RenderSystem.assertOnRenderThread();
        glDeleteTextures(planes);
        if (vao != 0) glDeleteVertexArrays(vao);
        if (program != 0) glDeleteProgram(program);
    }
}
