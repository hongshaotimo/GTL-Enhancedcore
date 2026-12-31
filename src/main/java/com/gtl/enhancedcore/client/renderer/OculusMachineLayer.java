package com.gtl.enhancedcore.client.renderer;

import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.client.renderer.celestial.CelestialVfxState;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import kroppeb.stareval.function.FunctionReturn;
import net.irisshaders.iris.Iris;
import net.irisshaders.iris.pipeline.IrisRenderingPipeline;
import net.irisshaders.iris.pipeline.programs.ShaderKey;
import net.irisshaders.iris.targets.RenderTargets;
import net.minecraft.client.Minecraft;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector2fc;
import org.lwjgl.system.MemoryStack;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

import static org.lwjgl.opengl.GL32C.*;

/**
 * One linear-light resolve per visible fleet, owned by the current Iris pipeline.
 * The mesh pass shares the real opaque depth texture. Its private color image is NOT a
 * screenshot: alpha distinguishes solids, optical surfaces and premultiplied light.
 * Only the matching pack can interpret its material attachments. Never guess at a layout.
 */
public final class OculusMachineLayer implements AutoCloseable {
    private enum Layout {
        DERIVATIVE(4, 6, 7, 3),
        PHOTON(0, 1),
        BSL(0, 0, 1);

        final int scene;
        final int[] surfaces;
        Layout(int scene, int... surfaces) {
            this.scene = scene;
            this.surfaces = surfaces;
        }

        static Layout of(int program) {
            if (glGetFragDataLocation(program, "albedoData") == 0
                    && glGetFragDataLocation(program, "colortex7Out") == 1
                    && glGetFragDataLocation(program, "colortex3Out") == 2) return DERIVATIVE;
            if (glGetFragDataLocation(program, "gbuffer_data_0") == 0
                    && glGetFragDataLocation(program, "gbuffer_data_1") == -1) return PHOTON;
            // Forward shaders may all use the same legacy gl_FragData[] names.
            if (Iris.getCurrentPackName().toLowerCase(Locale.ROOT).contains("bsl")
                    && glGetFragDataLocation(program, "iris_FragData0") == 0
                    && glGetFragDataLocation(program, "iris_FragData1") == 1) return BSL;
            return null;
        }
    }

    private final IrisRenderingPipeline pipeline;
    private final RenderTargets targets;
    private final FunctionReturn value = new FunctionReturn();
    private final Matrix4f projection = new Matrix4f(), inverse = new Matrix4f();
    private final Matrix3f viewToWorld = new Matrix3f();
    private final Layout layout;
    private final String offset;
    private static final int[] BSL_X = {1, -1, 5, 3, -5, -7, 3, 7};
    private static final int[] BSL_Y = {-3, 3, 1, -5, 5, -1, -7, 7};
    private int width, height, depth, color, mesh, surface, light, vao, program;
    private int uStage, uInverse, uBasis, uSky;
    private boolean failed, pending;
    private State state;

    public OculusMachineLayer(IrisRenderingPipeline pipeline, RenderTargets targets) {
        this.pipeline = pipeline;
        this.targets = targets;
        var shader = pipeline.getShaderMap().getShader(ShaderKey.ENTITIES_SOLID);
        int entity = shader == null ? 0 : shader.getId();
        layout = entity == 0 ? null : Layout.of(entity);
        String name = layout == Layout.PHOTON ? "taa_offset" : layout == Layout.BSL ? "framemod8" : "taaOffset";
        offset = layout != null && glGetUniformLocation(entity, name) >= 0
                && pipeline.getCustomUniforms().hasVariable(name) ? name : null;
        if (layout == null) GTLEnhancedcore.LOGGER.warn("No native formed-machine material layout for {}", Iris.getCurrentPackName());
    }

    public RenderLevelStageEvent begin(RenderLevelStageEvent event) {
        pending = false;
        if (failed || layout == null || !pipeline.isBeforeTranslucent || !pipeline.shouldOverrideShaders() || state != null) return null;
        var scene = targets.get(layout.scene);
        if (scene == null || targets.getDepthTexture() != Minecraft.getInstance().getMainRenderTarget().getDepthTextureId()) return null;
        int w = scene.getWidth(), h = scene.getHeight();
        try (var stack = MemoryStack.stackPush()) {
            var viewport = stack.mallocInt(4);
            glGetIntegerv(GL_VIEWPORT, viewport);
            if (w <= 0 || h <= 0 || viewport.get(0) != 0 || viewport.get(1) != 0
                    || viewport.get(2) != w || viewport.get(3) != h) return null;
        }
        state = new State();
        try {
            if (program == 0) init();
            if (width != w || height != h || depth != targets.getDepthTexture()) allocate(w, h);
            projection.set(event.getProjectionMatrix());
            viewToWorld.set(event.getPoseStack().last().pose()).invert();
            jitter();
            GlStateManager._glBindFramebuffer(GL_DRAW_FRAMEBUFFER, mesh);
            // This is a private draw target, not the main world framebuffer. Use the same
            // Iris notification as RenderTarget.bindWrite; otherwise it masks out all
            // color and depth writes when a custom vanilla ShaderInstance is applied.
            pipeline.setIsMainBound(false);
            RenderSystem.colorMask(true, true, true, true);
            glClearBufferfv(GL_COLOR, 0, ZERO);
            return new RenderLevelStageEvent(event.getStage(), event.getLevelRenderer(), event.getPoseStack(),
                    projection, event.getRenderTick(), event.getPartialTick(), event.getCamera(), event.getFrustum());
        } catch (IOException | RuntimeException e) {
            pipeline.setIsMainBound(true);
            state.close();
            state = null;
            failed = true;
            GTLEnhancedcore.LOGGER.warn("Cannot bind {} machine targets, keeping the isolated renderer", layout, e);
            close();
            return null;
        }
    }

    private static final float[] ZERO = new float[4];

    // Use the pack's current offset, not a second animation clock. Never modify Forge's shared projection.
    private void jitter() {
        if (offset == null) return;
        var inputs = pipeline.getCustomUniforms();
        inputs.getVariable(offset).evaluateTo(inputs, value);
        if (layout == Layout.BSL) {
            int frame = ((int) value.floatReturn) & 7;
            projection.translateLocal(BSL_X[frame] / (8f * width), BSL_Y[frame] / (8f * height), 0);
        } else if (value.objectReturn instanceof Vector2fc v) {
            float scale = layout == Layout.PHOTON ? .66f : 1f;
            projection.translateLocal(v.x() * scale, v.y() * scale, 0);
        }
    }

    private void allocate(int w, int h) {
        width = w;
        height = h;
        depth = targets.getDepthTexture();
        GlStateManager._activeTexture(GL_TEXTURE0);
        GlStateManager._bindTexture(color);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_NEAREST);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_NEAREST);
        glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA16F, w, h, 0, GL_RGBA, GL_HALF_FLOAT, 0L);
        GlStateManager._glBindFramebuffer(GL_DRAW_FRAMEBUFFER, mesh);
        attach(GL_COLOR_ATTACHMENT0, color);
        attach(GL_DEPTH_ATTACHMENT, depth);
        complete();

        // The pack can ping-pong any texture between the two passes. Neither of these FBOs
        // has a depth attachment, so sampling the shared scene depth does not form a feedback loop.
        GlStateManager._glBindFramebuffer(GL_DRAW_FRAMEBUFFER, surface);
        int[] outputs = new int[layout.surfaces.length];
        for (int i = 0; i < outputs.length; i++) {
            outputs[i] = GL_COLOR_ATTACHMENT0 + i;
            attach(outputs[i], texture(layout.surfaces[i], false));
        }
        glDrawBuffers(outputs);
        complete();
        if (layout != Layout.BSL) {
            GlStateManager._glBindFramebuffer(GL_DRAW_FRAMEBUFFER, light);
            attach(GL_COLOR_ATTACHMENT0, texture(layout.scene, true));
            complete();
        }
    }

    private int texture(int channel, boolean lit) {
        var target = targets.get(channel);
        if (target == null || target.getWidth() != width || target.getHeight() != height)
            throw new IllegalStateException("Incompatible colortex" + channel);
        var flipped = lit ? pipeline.getFlippedAfterTranslucent() : pipeline.getFlippedAfterPrepare();
        return flipped.contains(channel) ? target.getAltTexture() : target.getMainTexture();
    }

    private static void attach(int slot, int texture) {
        glFramebufferTexture2D(GL_DRAW_FRAMEBUFFER, slot, GL_TEXTURE_2D, texture, 0);
    }

    private static void complete() {
        int status = glCheckFramebufferStatus(GL_DRAW_FRAMEBUFFER);
        if (status != GL_FRAMEBUFFER_COMPLETE) throw new IllegalStateException("Incomplete machine framebuffer " + status);
    }

    public void submitMaterials(boolean hasGeometry) {
        try {
            if (!hasGeometry) return;
            draw(false);
            pending = true;
        } finally {
            pipeline.setIsMainBound(true);
            state.close();
            state = null;
        }
    }

    public void submitLight() {
        if (!pending) return;
        pending = false;
        // BSL composites fog during deferred. Its forward output already includes the light.
        if (layout == Layout.BSL) return;
        try (var ignored = new State()) {
            draw(true);
        }
    }

    private void draw(boolean lit) {
        GlStateManager._glBindFramebuffer(GL_DRAW_FRAMEBUFFER, lit ? light : surface);
        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.disableCull();
        RenderSystem.colorMask(true, true, true, true);
        if (lit || layout == Layout.BSL) {
            RenderSystem.enableBlend();
            glBlendEquation(GL_FUNC_ADD);
            RenderSystem.blendFuncSeparate(GL_ONE, GL_ONE_MINUS_SRC_ALPHA,
                    lit ? GL_ZERO : GL_ONE, lit ? GL_ONE : GL_ONE_MINUS_SRC_ALPHA);
        } else {
            RenderSystem.disableBlend();
        }
        GlStateManager._activeTexture(GL_TEXTURE1);
        GlStateManager._bindTexture(depth);
        GlStateManager._activeTexture(GL_TEXTURE0);
        GlStateManager._bindTexture(color);
        GlStateManager._glBindVertexArray(vao);
        GlStateManager._glUseProgram(program);
        glUniform1i(uStage, lit ? 1 : 0);
        if (!lit) {
            var mc = Minecraft.getInstance();
            glUniform1f(uSky, mc.level.dimensionType().hasSkyLight() ? mc.level.getSkyDarken(mc.getFrameTime()) : 0f);
            try (var stack = MemoryStack.stackPush()) {
                glUniformMatrix4fv(uInverse, false, projection.invert(inverse).get(stack.mallocFloat(16)));
                glUniformMatrix3fv(uBasis, false, viewToWorld.get(stack.mallocFloat(9)));
            }
        }
        glDrawArrays(GL_TRIANGLES, 0, 3);
    }

    private void init() throws IOException {
        int vert = 0, frag = 0;
        try (var stream = OculusMachineLayer.class.getResourceAsStream(
                "/assets/gtl_enhancedcore/shaders/formed/resolve.fsh")) {
            if (stream == null) throw new IOException("Missing formed material resolve");
            vert = compile(GL_VERTEX_SHADER, """
                    #version 150
                    void main() {
                        vec2 p = vec2(gl_VertexID & 1, gl_VertexID >> 1);
                        gl_Position = vec4(4.0 * p - 1.0, 0.0, 1.0);
                    }
                    """);
            frag = compile(GL_FRAGMENT_SHADER, "#version 150\n#define " + layout.name() + "\n"
                    + new String(stream.readAllBytes(), StandardCharsets.UTF_8));
            program = glCreateProgram();
            glAttachShader(program, vert);
            glAttachShader(program, frag);
            for (int i = 0; i < layout.surfaces.length; ++i) glBindFragDataLocation(program, i, "result" + i);
            glLinkProgram(program);
            if (glGetProgrami(program, GL_LINK_STATUS) == GL_FALSE) throw new IOException(glGetProgramInfoLog(program));
            GlStateManager._glUseProgram(program);
            glUniform1i(glGetUniformLocation(program, "Mesh"), 0);
            glUniform1i(glGetUniformLocation(program, "Depth"), 1);
            uStage = glGetUniformLocation(program, "LightPass");
            uInverse = glGetUniformLocation(program, "InverseProjection");
            uBasis = glGetUniformLocation(program, "ViewToWorld");
            uSky = glGetUniformLocation(program, "Day");
            vao = glGenVertexArrays();
            mesh = glGenFramebuffers();
            surface = glGenFramebuffers();
            if (layout != Layout.BSL) light = glGenFramebuffers();
            color = GlStateManager._genTexture();
            GTLEnhancedcore.LOGGER.info("Formed machine materials: {} ({}, temporal offset {})", layout, Iris.getCurrentPackName(), offset);
        } finally {
            if (vert != 0) glDeleteShader(vert);
            if (frag != 0) glDeleteShader(frag);
        }
    }

    private static int compile(int type, String source) throws IOException {
        int shader = glCreateShader(type);
        glShaderSource(shader, source);
        glCompileShader(shader);
        if (glGetShaderi(shader, GL_COMPILE_STATUS) == GL_TRUE) return shader;
        String error = glGetShaderInfoLog(shader);
        glDeleteShader(shader);
        throw new IOException(error);
    }

    @Override public void close() {
        if (mesh != 0) GlStateManager._glDeleteFramebuffers(mesh);
        if (surface != 0) GlStateManager._glDeleteFramebuffers(surface);
        if (light != 0) GlStateManager._glDeleteFramebuffers(light);
        if (color != 0) GlStateManager._deleteTexture(color);
        if (vao != 0) glDeleteVertexArrays(vao);
        if (program != 0) glDeleteProgram(program);
        mesh = surface = light = color = vao = program = width = height = depth = 0;
        pending = false;
    }

    private static final class State implements AutoCloseable {
        private final int array = glGetInteger(GL_VERTEX_ARRAY_BINDING);
        private final int active = GlStateManager._getActiveTexture();
        private final int zero = texture(GL_TEXTURE0), one = texture(GL_TEXTURE1);
        private final int rgb = glGetInteger(GL_BLEND_EQUATION_RGB), alpha = glGetInteger(GL_BLEND_EQUATION_ALPHA);
        private final CelestialVfxState saved = new CelestialVfxState();

        State() {
            try {
                GlStateManager._activeTexture(active);
                // A live ExtendedShader.clear() can rebind Iris's main target. If an inner
                // mesh guard clears it a second time, Iris silently masks RGBA and depth
                // writes (notably in rain). Detach once for this pass; saved owns restoration.
                GlStateManager._glUseProgram(0);
            } catch (RuntimeException | Error failure) {
                saved.close();
                throw failure;
            }
        }

        private static int texture(int unit) {
            GlStateManager._activeTexture(unit);
            return glGetInteger(GL_TEXTURE_BINDING_2D);
        }

        @Override public void close() {
            try {
                GlStateManager._glBindVertexArray(array);
                GlStateManager._activeTexture(GL_TEXTURE1);
                GlStateManager._bindTexture(one);
                GlStateManager._activeTexture(GL_TEXTURE0);
                GlStateManager._bindTexture(zero);
                GlStateManager._activeTexture(active);
                glBlendEquationSeparate(rgb, alpha);
            } finally {
                // Even an aborted mesh/resolve must give the pack back its program,
                // framebuffer and the original per-channel colour/depth write state.
                saved.close();
            }
        }
    }
}
