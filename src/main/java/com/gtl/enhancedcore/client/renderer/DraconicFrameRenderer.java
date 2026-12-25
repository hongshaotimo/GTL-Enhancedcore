package com.gtl.enhancedcore.client.renderer;

import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.common.structure.DraconicModel;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterShadersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.zip.GZIPInputStream;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL30;

/** Opaque metal housings and machined, recessed light guides. */
@Mod.EventBusSubscriber(modid = GTLEnhancedcore.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class DraconicFrameRenderer {
    private static final double TAU = 2 * Math.PI;
    private static final ResourceLocation BLACK = new ResourceLocation("gtlcore", "textures/block/casings/hyper_mechanical_casing.png");
    private static final VertexFormat FORMAT = DefaultVertexFormat.POSITION_TEX_COLOR_NORMAL;
    private static ShaderInstance shader;

    private DraconicFrameRenderer() {}

    @SubscribeEvent
    public static void registerShader(RegisterShadersEvent event) throws java.io.IOException {
        event.registerShader(new ShaderInstance(event.getResourceProvider(), GTLEnhancedcore.id("draconic_alloy"), FORMAT),
                ready -> shader = ready);
    }

    static void render(PoseStack pose, Matrix4f projection, Matrix4f basis, ClientLevel level, BlockPos origin,
                       DraconicFrameLighting lighting, float partialTick, boolean pack,
                       double ticks, DraconicPhase phase, boolean effects) {
        if (shader == null) return;
        Matrix4f root = pose.last().pose();
        int cull = GL11.glGetInteger(GL11.GL_CULL_FACE_MODE);
        int vao = GL11.glGetInteger(GL30.GL_VERTEX_ARRAY_BINDING);
        int arrayBuffer = GL11.glGetInteger(GL15.GL_ARRAY_BUFFER_BINDING);
        int activeTexture = GlStateManager._getActiveTexture();
        int[] bound = new int[3], shaderTextures = new int[3];
        for (int i = 0; i < bound.length; i++) {
            GlStateManager._activeTexture(GL13.GL_TEXTURE0 + i);
            bound[i] = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
            shaderTextures[i] = RenderSystem.getShaderTexture(i);
        }
        try {
            RenderSystem.enableDepthTest();
            RenderSystem.depthFunc(GL11.GL_LEQUAL);
            RenderSystem.depthMask(true);
            RenderSystem.colorMask(true, true, true, true);
            RenderSystem.disableBlend();
            RenderSystem.enableCull();
            GL11.glCullFace(root.determinant3x3() < 0 ? GL11.GL_FRONT : GL11.GL_BACK);
            RenderSystem.setShader(() -> shader);
            RenderSystem.setShaderTexture(0, BLACK);
            RenderSystem.setShaderTexture(1, lighting.texture(level, origin));
            Minecraft.getInstance().gameRenderer.lightTexture().turnOnLightLayer();
            shader.safeGetUniform("OpticalSurface").set(GiantMachinePass.writingMaterials() ? 2f : 1f);
            shader.safeGetUniform("SkyExposure").set(DraconicFrameLighting.skyExposure(level, partialTick, pack));
            shader.safeGetUniform("FaceShade").set(level.getShade(Direction.EAST, true), level.getShade(Direction.SOUTH, true),
                    level.getShade(Direction.UP, true), level.getShade(Direction.DOWN, true));
            shader.safeGetUniform("ProbeScale").set(1.0F / DraconicFrameLighting.STEP);
            shader.safeGetUniform("FrameToWorld").set(new Matrix3f(basis));
            shader.safeGetUniform("Conduit").set(effects ? phase.lampPower() : 0, phase.signal());
            var modelToFrame = shader.safeGetUniform("ModelToFrame");
            Matrix3f rotation = new Matrix3f();
            modelToFrame.set(rotation);
            Meshes.PARTS[0].bind();
            Meshes.PARTS[0].drawWithShader(root, projection, shader);
            Matrix4f spin = new Matrix4f(), view = new Matrix4f();
            for (int i = 0; i < DraconicModel.RINGS.size(); i++) {
                var ring = DraconicModel.RINGS.get(i);
                float angle = (float) ((ticks * ring.speed() / 20) % TAU);
                spin.rotationXYZ(ring.x(), ring.y(), ring.z()).rotateY(angle);
                rotation.set(spin);
                modelToFrame.set(rotation);
                Meshes.PARTS[i + 1].bind();
                Meshes.PARTS[i + 1].drawWithShader(view.set(root).mul(spin), projection, shader);
            }
        } finally {
            VertexBuffer.unbind();
            GlStateManager._glBindVertexArray(vao);
            GlStateManager._glBindBuffer(GL15.GL_ARRAY_BUFFER, arrayBuffer);
            for (int i = 0; i < bound.length; i++) {
                RenderSystem.setShaderTexture(i, shaderTextures[i]);
                GlStateManager._activeTexture(GL13.GL_TEXTURE0 + i);
                GlStateManager._bindTexture(bound[i]);
            }
            GlStateManager._activeTexture(activeTexture);
            GL11.glCullFace(cull);
        }
    }

    // Authored in Blender. Batch 0 is fixed; each of the five following batches spins in ring-local space.
    private static final class Meshes {
        private static final int[] STEEL = {30, 82, 155, 218, 255, 55, 48};
        private static final int[] EMISSION = {0, 0, 0, 0, 0, 255, 195};

        static final VertexBuffer[] PARTS = load();

        private static VertexBuffer[] load() {
            var parts = new VertexBuffer[1 + DraconicModel.RINGS.size()];
            String path = "/assets/gtl_enhancedcore/models/formed/draconic.dcm.gz";
            try (var stream = DraconicFrameRenderer.class.getResourceAsStream(path)) {
                if (stream == null) throw new IOException("Missing " + path);
                try (var in = new DataInputStream(new BufferedInputStream(new GZIPInputStream(stream)))) {
                    if (in.readInt() != 0x44434d31) throw new IOException("Invalid draconic mesh");
                    var buffer = MachineEffectGeometry.vertices();
                    for (int g = 0; g < parts.length; g++) {
                        buffer.begin(VertexFormat.Mode.TRIANGLES, FORMAT);
                        int count = in.readInt();
                        for (int i = 0; i < count; i++) {
                            float x = in.readShort()/256F, y = in.readShort()/256F, z = in.readShort()/256F;
                            float u = in.readShort()/64F, v = in.readShort()/64F;
                            float nx = in.readByte()/127F, ny = in.readByte()/127F, nz = in.readByte()/127F;
                            int finish = in.readUnsignedByte(), across = in.readUnsignedByte();
                            buffer.vertex(x, y, z).uv(u, v).color(STEEL[finish], EMISSION[finish], across, finish >= 5 ? 255 : 0)
                                    .normal(nx, ny, nz).endVertex();
                        }
                        parts[g] = new VertexBuffer(VertexBuffer.Usage.STATIC);
                        parts[g].bind();
                        parts[g].upload(buffer.end());
                    }
                    VertexBuffer.unbind();
                }
            } catch (IOException e) { throw new UncheckedIOException(e); }
            return parts;
        }
    }
}
