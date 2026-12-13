package com.gtl.enhancedcore.client.builder;

import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.client.renderer.celestial.CelestialVfxState;
import com.gtl.enhancedcore.common.builder.BuilderWire;
import com.gtladd.gtladditions.api.client.scene.PartDrawContext;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.world.level.block.Block;
import net.minecraftforge.client.event.RegisterShadersEvent;
import org.joml.Matrix4f;
import org.lwjgl.BufferUtils;

import java.io.IOException;
import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.Arrays;

import static org.lwjgl.opengl.GL32.*;

/** OpenGL 3.2: one block mesh per state, 16 bytes per visible instance, no per-block draw or matrix. */
final class BuilderInstances {
    static final int STRIDE = 9;
    private static final int PAGE = 1024, BYTES = PAGE * 16;
    private static ShaderInstance shader;
    private static int firstLoc;
    private int vao, indices, indexQuads, ubo, bufferBytes;
    private FloatBuffer upload = BufferUtils.createFloatBuffer(4 * PAGE);
    private final Matrix4f matrix = new Matrix4f();
    private final Int2ObjectOpenHashMap<Material> palette = new Int2ObjectOpenHashMap<>();
    private final ArrayList<Material> used = new ArrayList<>();
    private Material lastMaterial;
    int count, drawn;
    float minX, minY, minZ, maxX, maxY, maxZ;

    static void register(RegisterShadersEvent event) throws IOException {
        event.registerShader(new ShaderInstance(event.getResourceProvider(), GTLEnhancedcore.id("builder_blocks"),
                DefaultVertexFormat.POSITION_COLOR_TEX), loaded -> {
            shader = loaded;
            firstLoc = glGetUniformLocation(shader.getId(), "First");
            int blockIndex = glGetUniformBlockIndex(shader.getId(), "Slots");
            glUniformBlockBinding(shader.getId(), blockIndex, 0);
        });
    }

    private static final class Material {
        final int state;
        final Bucket near = new Bucket(), far = new Bucket();
        BuilderBlockMesh mesh;
        Material(int state) { this.state = state; }
    }
    private static final class Bucket {
        float[] slots = new float[32];
        int floats, start, submitted;
        void add(float x, float y, float z, int packed) {
            if (floats == slots.length) slots = Arrays.copyOf(slots, Math.min(4 * BuilderWire.MAX_WINDOW, floats * 2));
            slots[floats++] = x; slots[floats++] = y; slots[floats++] = z; slots[floats++] = packed;
        }
        void write(FloatBuffer buf) {
            start = buf.position() / 4; submitted = 0; buf.put(slots, 0, floats);
        }
    }

    void begin() {
        for (var m : used) { m.near.floats = m.far.floats = 0; }
        used.clear(); lastMaterial = null; count = drawn = 0;
        minX = minY = minZ = Float.POSITIVE_INFINITY; maxX = maxY = maxZ = Float.NEGATIVE_INFINITY;
    }

    void add(int state, boolean far, float x, float y, float z, float scale, int light) {
        Material m = lastMaterial;
        if (m == null || m.state != state) {
            m = palette.get(state);
            if (m == null) { m = new Material(state); palette.put(state, m); }
            if (m.near.floats + m.far.floats == 0) used.add(m);
            lastMaterial = m;
        }
        (far ? m.far : m.near).add(x, y, z, (Math.round(scale * 4096) << 8) | light);
        minX = Math.min(x, minX); minY = Math.min(y, minY); minZ = Math.min(z, minZ);
        maxX = Math.max(x, maxX); maxY = Math.max(y, maxY); maxZ = Math.max(z, maxZ);
        count++;
    }

    void clear() {
        begin();
        for (Material m : palette.values()) if (m.mesh != null) m.mesh.close();
        palette.clear();
        if (vao != 0) { glDeleteVertexArrays(vao); glDeleteBuffers(indices); glDeleteBuffers(ubo); }
        vao = indices = ubo = indexQuads = bufferBytes = 0;
        upload = BufferUtils.createFloatBuffer(4 * PAGE);
    }

    void draw(PartDrawContext ctx) {
        if (count == 0 || shader == null) return;
        var mc = Minecraft.getInstance();
        var atlas = mc.getTextureManager().getTexture(TextureAtlas.LOCATION_BLOCKS);
        int oldVao = glGetInteger(GL_VERTEX_ARRAY_BINDING), oldArray = glGetInteger(GL_ARRAY_BUFFER_BINDING);
        int oldUniform = glGetInteger(GL_UNIFORM_BUFFER_BINDING), base = glGetIntegeri(GL_UNIFORM_BUFFER_BINDING, 0);
        long offset = base == 0 ? 0 : glGetInteger64i(GL_UNIFORM_BUFFER_START, 0);
        long length = base == 0 ? 0 : glGetInteger64i(GL_UNIFORM_BUFFER_SIZE, 0);
        int tex = GlStateManager._getActiveTexture(), light = RenderSystem.getShaderTexture(2);
        RenderSystem.activeTexture(GL_TEXTURE0); int tex0 = glGetInteger(GL_TEXTURE_BINDING_2D);
        RenderSystem.activeTexture(GL_TEXTURE1); int tex1 = glGetInteger(GL_TEXTURE_BINDING_2D);
        RenderSystem.activeTexture(GL_TEXTURE0);
        try (var ignored = new CelestialVfxState()) {
            ctx.bindTarget();
            if (vao == 0) {
                vao = glGenVertexArrays(); indices = glGenBuffers(); ubo = glGenBuffers();
                glBindVertexArray(vao);
                glEnableVertexAttribArray(0); glEnableVertexAttribArray(1); glEnableVertexAttribArray(2);
                glBindBuffer(GL_ELEMENT_ARRAY_BUFFER, indices);
            } else glBindVertexArray(vao);
            // 16 KiB uniform pages fit GL 3.2's minimum without requiring glVertexAttribDivisor/GL 3.3.
            int bytes = Math.ceilDiv(count, PAGE) * BYTES;
            if (upload.capacity() < count * 4) {
                int capacity = Math.max(count * 4, Math.min(upload.capacity() * 2, BuilderWire.MAX_WINDOW * 4));
                upload = BufferUtils.createFloatBuffer(capacity);
            }
            upload.clear();
            int quads = 0;
            for (var m : used) {
                if (m.mesh == null) m.mesh = new BuilderBlockMesh(Block.stateById(m.state));
                quads = Math.max(quads, (m.mesh.solid + m.mesh.glass + (m.mesh.first(true) != 0 ? m.mesh.farSolid : 0)) / 4);
                m.near.write(upload); m.far.write(upload);
            }
            upload.flip();
            if (quads > indexQuads) {
                indexQuads = quads;
                int[] triangles = new int[quads * 6];
                for (int q = 0, j = 0; q < quads; q++) {
                    int v = q * 4; triangles[j++] = v; triangles[j++] = v+1; triangles[j++] = v+2;
                    triangles[j++] = v+2; triangles[j++] = v+3; triangles[j++] = v;
                }
                glBufferData(GL_ELEMENT_ARRAY_BUFFER, triangles, GL_STATIC_DRAW);
            }
            glBindBuffer(GL_UNIFORM_BUFFER, ubo);
            bufferBytes = Math.max(bufferBytes, bytes);
            glBufferData(GL_UNIFORM_BUFFER, bufferBytes, GL_STREAM_DRAW); // orphan; don't wait on the preceding frame
            glBufferSubData(GL_UNIFORM_BUFFER, 0, upload);
            mc.gameRenderer.lightTexture().turnOnLightLayer();
            atlas.setBlurMipmap(false, mc.options.mipmapLevels().get() > 0);
            try {
                ctx.getFrame().getProjection().mul(ctx.getFrame().getModelView(), matrix);
                shader.setSampler("Atlas", atlas); shader.setSampler("LightMap", RenderSystem.getShaderTexture(2));
                shader.safeGetUniform("ViewProjection").set(matrix);
                RenderSystem.setShader(() -> shader);
                RenderSystem.enableDepthTest(); RenderSystem.depthFunc(GL_LEQUAL); RenderSystem.enableCull();
                drawPass(false);
                drawPass(true);
            } finally {
                shader.clear();
                RenderSystem.activeTexture(GL_TEXTURE0); atlas.restoreLastBlurMipmap();
                RenderSystem.setShaderTexture(2, light);
            }
        } finally {
            if (base != 0 && length > 0) glBindBufferRange(GL_UNIFORM_BUFFER, 0, base, offset, length);
            else glBindBufferBase(GL_UNIFORM_BUFFER, 0, base);
            glBindBuffer(GL_UNIFORM_BUFFER, oldUniform); glBindVertexArray(oldVao); glBindBuffer(GL_ARRAY_BUFFER, oldArray);
            RenderSystem.activeTexture(GL_TEXTURE1); RenderSystem.bindTexture(tex1);
            RenderSystem.activeTexture(GL_TEXTURE0); RenderSystem.bindTexture(tex0); RenderSystem.activeTexture(tex);
        }
    }

    private void drawPass(boolean glass) {
        shader.safeGetUniform("AlphaCut").set(glass ? .005f : .1f);
        shader.apply();
        RenderSystem.depthMask(!glass);
        if (glass) { RenderSystem.enableBlend(); RenderSystem.defaultBlendFunc(); }
        else RenderSystem.disableBlend();
        int boundPage = -1; // The first draw in each pass always establishes its own binding.
        for (var m : used) {
            var mesh = m.mesh;
            if (glass && mesh.glass == 0 && mesh.farGlass == 0) continue;
            glBindBuffer(GL_ARRAY_BUFFER, mesh.buffer);
            glVertexAttribPointer(0, 3, GL_FLOAT, false, STRIDE*4, 0L);
            glVertexAttribPointer(1, 4, GL_FLOAT, false, STRIDE*4, 12L);
            glVertexAttribPointer(2, 2, GL_FLOAT, false, STRIDE*4, 28L);
            for (int lod = 0; lod < 2; lod++) {
                boolean far = lod == 1; var b = far ? m.far : m.near;
                int solid = far ? mesh.farSolid : mesh.solid;
                int vertices = glass ? (far ? mesh.farGlass : mesh.glass) : solid;
                if (vertices == 0 || b.floats == 0) continue;
                int start = mesh.first(far) + (glass ? solid : 0);
                int end = b.start + b.floats / 4;
                for (int i = b.start; i < end;) {
                    int pageStart = (i / PAGE) * PAGE, within = i - pageStart, n = Math.min(end-i, PAGE-within);
                    if (pageStart != boundPage) {
                        glBindBufferRange(GL_UNIFORM_BUFFER, 0, ubo, (long) pageStart*16, BYTES);
                        boundPage = pageStart;
                    }
                    glUniform1i(firstLoc, within);
                    glDrawElementsInstanced(GL_TRIANGLES, vertices / 4 * 6, GL_UNSIGNED_INT, (long) (start / 4) * 24, n);
                    i += n;
                }
                if (b.submitted == 0) { b.submitted = b.floats / 4; drawn += b.submitted; }
            }
        }
    }
}
