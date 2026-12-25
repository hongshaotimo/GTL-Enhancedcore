package com.gtl.enhancedcore.common.structure;

import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gtl.enhancedcore.mixin.gtceu.BlockPatternAccessor;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.List;

import static java.lang.Math.PI;

/** The formed model in schematic coordinates, shared by rendering and physical occupancy. */
public final class DraconicModel {
    public static final ResourceLocation ID = new ResourceLocation("gtladditions", "draconic_collapse_core");
    public static final double RADIUS = 61;
    public static final float RING_WIDTH = .88F, RING_HEIGHT = .64F;
    public static final int RING_STEPS = 384;
    public static final List<Ring> RINGS = List.of(
            new Ring(43, .24F, 0, 0, .18), new Ring(47, 1.03F, .55F, .2F, -.14),
            new Ring(51, -.92F, -.50F, .4F, .11), new Ring(55, 1.36F, 1.12F, .6F, -.08),
            new Ring(59, -.45F, 1.8F, .8F, .07));
    private static final Vector3f[][] JOINTS = {octahedron(30, 0), octahedron(22.5F, (float) (PI/4)),
            octahedron(15.8F, (float) (PI/8))};

    private DraconicModel() {}

    public record Ring(float radius, float x, float y, float z, double speed) {
        public Matrix4f orientation() { return new Matrix4f().rotationXYZ(x, y, z); }
    }

    public record Placement(BlockPos origin, BlockPos x, BlockPos y, BlockPos z) {
        public static Placement of(MultiblockControllerMachine machine, Direction front, Direction up, boolean flipped) {
            return at(machine, front, up, flipped, 0, -33);
        }

        public static Placement ofPatternOrigin(MultiblockControllerMachine machine) {
            return at(machine, machine.getFrontFacing(), machine.getUpwardsFacing(), machine.isFlipped(), 0, 0);
        }

        /** Mesh coordinates relative to the controller in native pattern X/Y/Z order. */
        public static Placement patternAxes(MultiblockControllerMachine machine) {
            var pattern = (BlockPatternAccessor) machine.getPattern();
            var front = machine.getFrontFacing();
            var up = machine.getUpwardsFacing();
            boolean flipped = machine.isFlipped();
            return new Placement(machine.getPos(),
                    pattern.enhanced$chamberOffset(1, 0, 0, front, up, flipped),
                    pattern.enhanced$chamberOffset(0, 1, 0, front, up, flipped),
                    pattern.enhanced$chamberOffset(0, 0, 1, front, up, flipped));
        }
        static Placement at(MultiblockControllerMachine machine, Direction front, Direction up, boolean flipped,
                            int height, int forward) {
            var pattern = (BlockPatternAccessor) machine.getPattern();
            var x = pattern.enhanced$chamberOffset(-1, 0, 0, front, up, flipped);
            var y = pattern.enhanced$chamberOffset(0, 1, 0, front, up, flipped);
            var z = pattern.enhanced$chamberOffset(0, 0, -1, front, up, flipped);
            return new Placement(machine.getPos().offset(pattern.enhanced$chamberOffset(0, height, forward, front, up, flipped)), x, y, z);
        }

        public Vec3 center() { return Vec3.atCenterOf(origin); }
        public Matrix4f basis() {
            return new Matrix4f(x.getX(), x.getY(), x.getZ(), 0, y.getX(), y.getY(), y.getZ(), 0,
                    z.getX(), z.getY(), z.getZ(), 0, 0, 0, 0, 1);
        }

        int[] halfCellRotation() {
            int[] masks = new int[256];
            var basis = basis();
            var v = new Vector3f();
            for (int i = 0; i < 8; ++i) {
                basis.transformDirection((i&1)*2-1, (i&2)-1, (i>>2)*2-1, v);
                masks[1<<i] = 1 << ((v.x>0 ? 1 : 0) | (v.y>0 ? 2 : 0) | (v.z>0 ? 4 : 0));
            }
            for (int i = 3; i < 256; ++i) masks[i] = masks[i&(i-1)] | masks[Integer.lowestOneBit(i)];
            return masks;
        }

        long localCell(BlockPos world) {
            var offset = world.subtract(origin);
            return BlockPos.asLong(project(offset, x), project(offset, y), project(offset, z));
        }

        private static int project(BlockPos offset, BlockPos axis) {
            return offset.getX()*axis.getX() + offset.getY()*axis.getY() + offset.getZ()*axis.getZ();
        }

        public long pos(int a, int b, int c) {
            return BlockPos.asLong(origin.getX() + x.getX()*a + y.getX()*b + z.getX()*c,
                    origin.getY() + x.getY()*a + y.getY()*b + z.getY()*c,
                    origin.getZ() + x.getZ()*a + y.getZ()*b + z.getZ()*c);
        }
    }

    /** Keep original square casing pods and caps; replace only the long spans between them. */
    static boolean nativeJoint(int x, int y, int z) {
        for (int layer = 0; layer < JOINTS.length; layer++) {
            var nodes = JOINTS[layer];
            // The central column of each equatorial fitting, not the adjacent beam or its cladding.
            if (Math.abs(y) <= 1) for (int i = 2; i < nodes.length; i++) {
                if (x == Math.round(nodes[i].x) && z == Math.round(nodes[i].z)) return true;
            }
            // Axial end caps at the actual polar junctions. Leave the diagonal bracing to the model.
            if (Math.abs(x) <= 1 && Math.abs(z) <= 1
                    && Math.abs(Math.abs(y) - nodes[0].y) <= (layer == 0 ? 2.5F : 1.75F)) return true;
        }
        return false;
    }

    /** Inner tip of the recessed conductor, just above its top surface. */
    public static Vector3f aperture(int index) {
        var joint = JOINTS[2][index + 2];
        return new Vector3f(joint.x, .62F, joint.z);
    }

    private static Vector3f[] octahedron(float r, float yaw) {
        return new Vector3f[]{new Vector3f(0, 1.25F*r, 0), new Vector3f(0, -1.25F*r, 0),
                new Vector3f(r, 0, 0).rotateY(yaw), new Vector3f(0, 0, r).rotateY(yaw),
                new Vector3f(-r, 0, 0).rotateY(yaw), new Vector3f(0, 0, -r).rotateY(yaw)};
    }
}
