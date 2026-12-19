package com.gtl.enhancedcore.client.renderer.machine;

import com.gregtechceu.gtceu.GTCEu;
import com.gregtechceu.gtceu.api.machine.IMachineBlockEntity;
import com.gregtechceu.gtceu.client.renderer.machine.WorkableCasingMachineRenderer;
import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.common.machine.LargeFurnaceMachine;
import com.gtl.enhancedcore.mixin.gtceu.BlockPatternAccessor;
import com.lowdragmc.lowdraglib.utils.TrackedDummyWorld;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;

import java.io.DataInputStream;
import java.io.IOException;
import java.util.zip.GZIPInputStream;

/** Eight fixed pieces on the recessed grate. No work clock, particles, hiding, or custom collision. */
public final class LargeFurnaceDoorRenderer extends WorkableCasingMachineRenderer {
    private static final String MESH = "/assets/gtl_enhancedcore/models/formed/large_furnace_lock.bin.gz";
    private static final RenderType SOLID = RenderType.entitySolid(GTLEnhancedcore.id("textures/block/large_furnace_lock_white.png"));

    public LargeFurnaceDoorRenderer() {
        super(GTCEu.id("block/casings/solid/machine_casing_solid_steel"),
                GTCEu.id("block/multiblock/electric_blast_furnace"));
    }

    private record Face(int r, int g, int b, float nx, float ny, float nz, float[] vertices) {}
    private record Axes(BlockPos x, BlockPos y, BlockPos z, boolean reverseWinding) {
        static Axes of(LargeFurnaceMachine machine) {
            var pattern = (BlockPatternAccessor) machine.getPattern();
            var front = machine.getFrontFacing();
            var up = machine.getUpwardsFacing();
            boolean flip = machine.isFlipped();
            var x = pattern.enhanced$chamberOffset(1, 0, 0, front, up, flip);
            var y = pattern.enhanced$chamberOffset(0, 1, 0, front, up, flip);
            var z = pattern.enhanced$chamberOffset(0, 0, -1, front, up, flip);
            int direction = (x.getY() * y.getZ() - x.getZ() * y.getY()) * z.getX()
                    + (x.getZ() * y.getX() - x.getX() * y.getZ()) * z.getY()
                    + (x.getX() * y.getY() - x.getY() * y.getX()) * z.getZ();
            return new Axes(x, y, z, direction < 0);
        }
    }

    private static final class Mesh {
        static final Face[] FACES = load();
        private static Face[] load() {
            try (var stream = LargeFurnaceDoorRenderer.class.getResourceAsStream(MESH)) {
                if (stream == null) throw new IOException("Missing " + MESH);
                try (var in = new DataInputStream(new GZIPInputStream(stream))) {
                    if (in.readInt() != 0x4c463031) throw new IOException("Invalid LF-1 mesh header");
                    int count = in.readUnsignedShort();
                    if (count == 0 || count > 512) throw new IOException("Invalid LF-1 triangle count " + count);
                    Face[] faces = new Face[count];
                    for (int i = 0; i < count; i++) {
                        int r = in.readUnsignedByte(), g = in.readUnsignedByte(), b = in.readUnsignedByte();
                        float nx = in.readFloat(), ny = in.readFloat(), nz = in.readFloat();
                        float[] xyz = new float[9];
                        for (int k = 0; k < xyz.length; k++) xyz[k] = in.readFloat();
                        faces[i] = new Face(r, g, b, nx, ny, nz, xyz);
                    }
                    if (in.read() != -1) throw new IOException("Unexpected trailing LF-1 mesh data");
                    return faces;
                }
            } catch (IOException e) {
                GTLEnhancedcore.LOGGER.error("Cannot load the large furnace's static lock", e);
                return new Face[0];
            }
        }
    }

    @Override
    public void render(BlockEntity entity, float partialTick, PoseStack pose, MultiBufferSource buffers,
                       int light, int overlay) {
        if (!(entity instanceof IMachineBlockEntity holder)
                || !(holder.getMetaMachine() instanceof LargeFurnaceMachine machine)
                || !machine.isFormed() || entity.getLevel() instanceof TrackedDummyWorld) return;
        var axes = Axes.of(machine);
        int lockLight = LevelRenderer.getLightColor(entity.getLevel(), entity.getBlockPos()
                .offset(3 * axes.y.getX(), 3 * axes.y.getY(), 3 * axes.y.getZ()));
        draw(pose, buffers, axes, lockLight, overlay);
    }

    private static final class PreviewBuffer {
        static final MultiBufferSource.BufferSource INSTANCE = MultiBufferSource.immediate(new BufferBuilder(65536));
    }

    // GTLCore's full formed scene calls this on its normal camera and depth buffer. Layer views stay block-only.
    public static void preview(LargeFurnaceMachine machine) {
        var pose = new PoseStack();
        BlockPos p = machine.getPos();
        pose.translate(p.getX(), p.getY(), p.getZ());
        var buffers = PreviewBuffer.INSTANCE;
        draw(pose, buffers, Axes.of(machine), LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
        buffers.endBatch();
    }

    private static void draw(PoseStack stack, MultiBufferSource buffers, Axes axes, int light, int overlay) {
        Face[] faces = Mesh.FACES;
        if (faces.length == 0) return;
        var pose = stack.last();
        var out = buffers.getBuffer(SOLID);
        for (Face f : faces) {
            // EntitySolid takes quads. Duplicate the last triangle vertex without introducing a second visible face.
            vertex(out, pose, axes, f, 0, light, overlay);
            vertex(out, pose, axes, f, axes.reverseWinding ? 6 : 3, light, overlay);
            int end = axes.reverseWinding ? 3 : 6;
            vertex(out, pose, axes, f, end, light, overlay);
            vertex(out, pose, axes, f, end, light, overlay);
        }
    }

    private static float from(float a, float b, float c, int x, int y, int z) {
        return a * x + b * y + c * z;
    }

    private static void vertex(VertexConsumer out, PoseStack.Pose pose, Axes a, Face f, int i, int light, int overlay) {
        float x = f.vertices[i], y = f.vertices[i + 1], z = f.vertices[i + 2];
        int xx = a.x.getX(), yx = a.y.getX(), zx = a.z.getX();
        int xy = a.x.getY(), yy = a.y.getY(), zy = a.z.getY();
        int xz = a.x.getZ(), yz = a.y.getZ(), zz = a.z.getZ();
        out.vertex(pose.pose(), .5f + from(x, y, z, xx, yx, zx), .5f + from(x, y, z, xy, yy, zy),
                        .5f + from(x, y, z, xz, yz, zz))
                .color(f.r, f.g, f.b, 255).uv(.5f, .5f).overlayCoords(overlay).uv2(light)
                .normal(pose.normal(), from(f.nx, f.ny, f.nz, xx, yx, zx), from(f.nx, f.ny, f.nz, xy, yy, zy),
                        from(f.nx, f.ny, f.nz, xz, yz, zz)).endVertex();
    }

    @Override public boolean hasTESR(BlockEntity entity) { return true; }
    @Override public boolean isGlobalRenderer(BlockEntity entity) { return true; }

    @Override public boolean shouldRender(BlockEntity entity, Vec3 eye) {
        return entity instanceof IMachineBlockEntity holder
                && holder.getMetaMachine() instanceof LargeFurnaceMachine machine && machine.isFormed()
                && Vec3.atCenterOf(entity.getBlockPos()).closerThan(eye, getViewDistance());
    }
}
