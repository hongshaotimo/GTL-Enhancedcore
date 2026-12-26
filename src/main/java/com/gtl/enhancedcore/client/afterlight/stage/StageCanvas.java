package com.gtl.enhancedcore.client.afterlight.stage;

import com.gtl.enhancedcore.client.renderer.AfterlightModels;
import org.joml.Matrix4f;
import org.lwjgl.BufferUtils;
import org.lwjgl.system.MemoryStack;

import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.util.Random;

import static org.lwjgl.opengl.GL33C.*;

/** Owned target for the 40:17 camera. The world framebuffer is used only for the final composite. */
final class StageCanvas implements AutoCloseable {
    private static final int UPDATE_ROWS = 64;
    private final ByteBuffer transfer = BufferUtils.createByteBuffer(UPDATE_ROWS * StageShell.ROW_WIDTH * 8);
    private final IntBuffer integers = transfer.asIntBuffer();
    private final Matrix4f view = new Matrix4f(), projection = new Matrix4f(), matrix = new Matrix4f();
    private final float[] uniforms = new float[16];
    private int triangle, framebuffer, image, depth, atlas, morning, noise;
    private int sky, shell, resolve, invCamera, weather, camera, anchor, dusk, fit, fade;
    private int width, height, cached = -1;
    private boolean submitted;

    private static int link(String vertex, String fragment) {
        int program = glCreateProgram();
        try {
            attach(program, GL_VERTEX_SHADER, vertex);
            attach(program, GL_FRAGMENT_SHADER, fragment);
            glLinkProgram(program);
            if (glGetProgrami(program, GL_LINK_STATUS) == GL_FALSE)
                throw new IllegalStateException(glGetProgramInfoLog(program));
            return program;
        } catch (RuntimeException | Error e) {
            glDeleteProgram(program);
            throw e;
        }
    }

    private static void attach(int program, int type, String text) {
        int shader = glCreateShader(type);
        try {
            glShaderSource(shader, text);
            glCompileShader(shader);
            if (glGetShaderi(shader, GL_COMPILE_STATUS) == GL_FALSE)
                throw new IllegalStateException(glGetShaderInfoLog(shader));
            glAttachShader(program, shader);
        } finally {
            glDeleteShader(shader);
        }
    }

    // Issue just one link or texture group per render tick while the opening is playing.
    boolean prepare(StageReel reel) {
        if (triangle != 0) return true;
        int previous = glGetInteger(GL_CURRENT_PROGRAM);
        try {
            if (sky == 0) {
                sky = link(reel.screen, reel.sky);
                glUseProgram(sky);
                glUniform1i(glGetUniformLocation(sky, "field"), 0);
                invCamera = glGetUniformLocation(sky, "inverseCamera");
                weather = glGetUniformLocation(sky, "weather");
            } else if (shell == 0) {
                shell = link(reel.faces, reel.metal);
                glUseProgram(shell);
                glUniform1i(glGetUniformLocation(shell, "faces"), 0);
                glUniform1i(glGetUniformLocation(shell, "surfaces"), 1);
                anchor = glGetUniformLocation(shell, "anchor");
                camera = glGetUniformLocation(shell, "camera");
                dusk = glGetUniformLocation(shell, "dusk");
            } else if (resolve == 0) {
                resolve = link(reel.screen, reel.resolve);
                glUseProgram(resolve);
                glUniform1i(glGetUniformLocation(resolve, "film"), 0);
                glUniform1i(glGetUniformLocation(resolve, "morning"), 1);
                fit = glGetUniformLocation(resolve, "fit");
                fade = glGetUniformLocation(resolve, "fade");
            } else {
                try (var ignored = new StageState.Upload()) {
                    noise = glGenTextures();
                    glBindTexture(GL_TEXTURE_2D, noise);
                    filter(GL_TEXTURE_2D, GL_LINEAR_MIPMAP_LINEAR, GL_LINEAR);
                    byte[] values = new byte[256 * 256];
                    new Random(0x4c554d45L).nextBytes(values);
                    glTexImage2D(GL_TEXTURE_2D, 0, GL_R8, 256, 256, 0, GL_RED, GL_UNSIGNED_BYTE, bytes(values));
                    glGenerateMipmap(GL_TEXTURE_2D);
                    morning = glGenTextures();
                    glBindTexture(GL_TEXTURE_2D, morning);
                    filter(GL_TEXTURE_2D, GL_LINEAR, GL_LINEAR);
                    clamp(GL_TEXTURE_2D);
                    glTexImage2D(GL_TEXTURE_2D, 0, GL_RGB8, StageReel.WIDTH, StageReel.HEIGHT, 0,
                            GL_RGB, GL_UNSIGNED_BYTE, bytes(reel.morning));
                    atlas = glGenTextures();
                    glBindTexture(GL_TEXTURE_2D_ARRAY, atlas);
                    filter(GL_TEXTURE_2D_ARRAY, GL_LINEAR_MIPMAP_LINEAR, GL_NEAREST);
                    clamp(GL_TEXTURE_2D_ARRAY);
                    glTexImage3D(GL_TEXTURE_2D_ARRAY, 0, GL_RGBA8, 16, 16, reel.textures.length / 1024, 0,
                            GL_RGBA, GL_UNSIGNED_BYTE, bytes(reel.textures));
                    glGenerateMipmap(GL_TEXTURE_2D_ARRAY);
                }
                image = glGenTextures();
                depth = glGenTextures();
                framebuffer = glGenFramebuffers();
                triangle = glGenVertexArrays();
            }
            return triangle != 0;
        } finally {
            glUseProgram(previous);
        }
    }

    private ByteBuffer bytes(byte[] bytes) {
        return transfer.clear().put(bytes).flip();
    }

    private static void filter(int target, int min, int mag) {
        glTexParameteri(target, GL_TEXTURE_MIN_FILTER, min);
        glTexParameteri(target, GL_TEXTURE_MAG_FILTER, mag);
    }

    private static void clamp(int target) {
        glTexParameteri(target, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
        glTexParameteri(target, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
    }

    static final class Hull implements AutoCloseable {
        private int map, rows, submitted;
        @Override public void close() {
            if (map != 0) glDeleteTextures(map);
            map = rows = submitted = 0;
        }
    }

    boolean upload(Hull target, StageShell data) {
        try (var ignored = new StageState.Upload()) {
            if (target.map == 0) {
                target.map = glGenTextures();
                glBindTexture(GL_TEXTURE_2D, target.map);
                filter(GL_TEXTURE_2D, GL_NEAREST, GL_NEAREST);
                glTexImage2D(GL_TEXTURE_2D, 0, GL_RG32UI, StageShell.ROW_WIDTH, data.rows(), 0,
                        GL_RG_INTEGER, GL_UNSIGNED_INT, 0L);
            } else glBindTexture(GL_TEXTURE_2D, target.map);
            int count = Math.min(UPDATE_ROWS, data.rows() - target.rows);
            integers.clear().put(data.words, target.rows * StageShell.ROW_WIDTH * 2,
                    count * StageShell.ROW_WIDTH * 2).flip();
            glTexSubImage2D(GL_TEXTURE_2D, 0, 0, target.rows, StageShell.ROW_WIDTH, count, GL_RG_INTEGER,
                    GL_UNSIGNED_INT, integers);
            target.rows += count;
            if (target.rows < data.rows()) return false;
            target.submitted = data.faces * 6;
            return true;
        }
    }

    private void bind(int w, int h) {
        glBindFramebuffer(GL_FRAMEBUFFER, framebuffer);
        glViewport(0, 0, w, h);
        if (w == width && h == height) return;
        try (var ignored = new StageState.Upload()) {
            glBindTexture(GL_TEXTURE_2D, image);
            filter(GL_TEXTURE_2D, GL_LINEAR_MIPMAP_LINEAR, GL_LINEAR);
            clamp(GL_TEXTURE_2D);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAX_LEVEL, 5);
            glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, w, h, 0, GL_RGBA, GL_UNSIGNED_BYTE, 0L);
            glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, image, 0);
            glBindTexture(GL_TEXTURE_2D, depth);
            filter(GL_TEXTURE_2D, GL_NEAREST, GL_NEAREST);
            glTexImage2D(GL_TEXTURE_2D, 0, GL_DEPTH_COMPONENT24, w, h, 0, GL_DEPTH_COMPONENT, GL_UNSIGNED_INT, 0L);
            glFramebufferTexture2D(GL_FRAMEBUFFER, GL_DEPTH_ATTACHMENT, GL_TEXTURE_2D, depth, 0);
            if (glCheckFramebufferStatus(GL_FRAMEBUFFER) != GL_FRAMEBUFFER_COMPLETE)
                throw new IllegalStateException("Incomplete Afterlight target");
        }
        width = w;
        height = h;
    }

    private void environment(StageReel.Shot shot, Hull hull, int frame) {
        try (var stack = MemoryStack.stackPush()) {
            glClearBufferfv(GL_DEPTH, 0, stack.floats(1f));
        }
        glUseProgram(sky);
        glActiveTexture(GL_TEXTURE0);
        glBindTexture(GL_TEXTURE_2D, noise);
        matrix.set(view).setTranslation(0, 0, 0);
        matrix.mulLocal(projection).invert();
        glUniformMatrix4fv(invCamera, false, matrix.get(uniforms));
        glUniform2f(weather, frame / 30f, shot.dusk);
        glDrawArrays(GL_TRIANGLES, 0, 3);
        if (hull.submitted == 0) return;
        glUseProgram(shell);
        glEnable(GL_DEPTH_TEST);
        glDepthFunc(GL_LEQUAL);
        glBindTexture(GL_TEXTURE_2D, hull.map);
        glActiveTexture(GL_TEXTURE1);
        glBindTexture(GL_TEXTURE_2D_ARRAY, atlas);
        glUniformMatrix4fv(camera, false, projection.mul(view, matrix).get(uniforms));
        glUniform3f(anchor, shot.x, shot.y, shot.z);
        glUniform1f(dusk, shot.dusk);
        glDrawArrays(GL_TRIANGLES, 0, hull.submitted);
    }

    /** The shaded target is reused when the display refreshes faster than the 30 fps reel. */
    boolean draw(StageReel.Shot shot, Hull hull, AfterlightModels model, int frame, int w, int h,
                 float light, float opacity, boolean display) {
        int local = frame - shot.start;
        int scale = Math.clamp(Math.min((w + 39) / 40, (h + 16) / 17), 12, 48);
        try (var state = new StageState()) {
            if (cached != frame || width != scale * 40 || height != scale * 17) {
                state.begin(triangle);
                bind(scale * 40, scale * 17);
                shot.camera(local, view, projection);
                environment(shot, hull, frame);
                state.beforeModel();
                submitted = model != null && model.draw(view, projection, shot.light, shot.animation(local), 2)
                        && hull.submitted != 0;
                if (!submitted) {
                    cached = -1;
                    return false;
                }
                state.target();
                glActiveTexture(GL_TEXTURE0);
                glBindTexture(GL_TEXTURE_2D, image);
                glGenerateMipmap(GL_TEXTURE_2D);
                cached = frame;
            }
            if (display) {
                state.begin(triangle);
                glUseProgram(resolve);
                glActiveTexture(GL_TEXTURE0);
                glBindTexture(GL_TEXTURE_2D, image);
                glActiveTexture(GL_TEXTURE1);
                glBindTexture(GL_TEXTURE_2D, morning);
                float aspect = (w * 17f) / (h * 40f);
                glUniform2f(fit, Math.max(1, aspect), Math.max(1, 1 / aspect));
                glUniform4f(fade, Math.max(0, 1 - (frame - AfterlightStage.FIRST) * .1f),
                        Math.max(0, 1 - (AfterlightStage.END - frame) / 18f), light, opacity);
                if (opacity < 1) {
                    glEnable(GL_BLEND);
                    glBlendEquation(GL_FUNC_ADD);
                    glBlendFuncSeparate(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA, GL_ONE, GL_ONE_MINUS_SRC_ALPHA);
                }
                glDrawArrays(GL_TRIANGLES, 0, 3);
            }
            return submitted;
        }
    }

    @Override public void close() {
        if (triangle != 0) glDeleteVertexArrays(triangle);
        if (framebuffer != 0) glDeleteFramebuffers(framebuffer);
        if (resolve != 0) glDeleteProgram(resolve);
        if (sky != 0) glDeleteProgram(sky);
        if (shell != 0) glDeleteProgram(shell);
        glDeleteTextures(new int[] {image, depth, noise, atlas, morning});
    }
}
