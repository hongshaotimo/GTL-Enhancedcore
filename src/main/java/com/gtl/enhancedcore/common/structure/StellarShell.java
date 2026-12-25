package com.gtl.enhancedcore.common.structure;

import com.gtl.enhancedcore.common.machine.galaxy.StellarVortexSpaceStationMachine;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.zip.GZIPInputStream;

/** One placement per loaded station. Only occupied pages of the canonical model are stored. */
public final class StellarShell {
    private static final class Grid {
        private final Int2ObjectOpenHashMap<byte[]> pages;

        Grid(DataInputStream in) throws IOException {
            int count = in.readUnsignedShort();
            pages = new Int2ObjectOpenHashMap<>(count);
            for (int i = 0; i < count; i++) {
                int key = key(in.readByte(), in.readByte(), in.readByte());
                byte[] page = new byte[512];
                in.readFully(page);
                pages.put(key, page);
            }
        }

        private static int key(int x, int y, int z) { return ((x & 255) << 16) | ((y & 255) << 8) | (z & 255); }

        int mask(int x, int y, int z) {
            var page = pages.get(key(x >> 3, y >> 3, z >> 3));
            return page == null ? 0 : page[((x & 7) << 6) | ((y & 7) << 3) | (z & 7)] & 255;
        }
    }

    private static final class Geometry {
        static final Grid HULL, DIAL;
        static {
            try (var stream = StellarShell.class.getResourceAsStream("/data/gtl_enhancedcore/collision/stellar_shores.bin.gz");
                 var in = new DataInputStream(new BufferedInputStream(new GZIPInputStream(stream)))) {
                if (in.readInt() != 0x53485631) throw new IOException("Invalid stellar shell");
                HULL = new Grid(in);
                DIAL = new Grid(in);
            } catch (IOException e) { throw new UncheckedIOException(e); }
        }
    }

    public final StellarVortexSpaceStationMachine machine;
    private Direction front, up;
    private boolean flipped;
    private DraconicModel.Placement placement;
    private final int[] rotated = new int[256];
    private int phase;
    private double cos = 1, sin;
    public Vec3 center;
    public Matrix4f basis;
    public AABB bounds;

    StellarShell(StellarVortexSpaceStationMachine machine) { this.machine = machine; }

    public static DraconicModel.Placement placement(StellarVortexSpaceStationMachine station) {
        return DraconicModel.Placement.at(station, station.getFrontFacing(), station.getUpwardsFacing(), station.isFlipped(), 40, -42);
    }

    void update() {
        if (!machine.isFormed() || machine.getHolder().self().isRemoved()) {
            bounds = null;
            return;
        }
        if (bounds == null || front != machine.getFrontFacing() || up != machine.getUpwardsFacing() || flipped != machine.isFlipped()) {
            front = machine.getFrontFacing();
            up = machine.getUpwardsFacing();
            flipped = machine.isFlipped();
            placement = placement(machine);
            center = placement.center();
            basis = placement.basis();
            var p = new org.joml.Vector3f();
            for (int bit = 0; bit < 8; bit++) {
                basis.transformDirection((bit & 1)*2-1, (bit & 2)-1, (bit >> 2)*2-1, p);
                int b = (p.x > 0 ? 1 : 0) | (p.y > 0 ? 2 : 0) | (p.z > 0 ? 4 : 0);
                rotated[1 << bit] = 1 << b;
            }
            for (int mask = 3; mask < 256; mask++) {
                rotated[mask] = rotated[mask & (mask-1)] | rotated[Integer.lowestOneBit(mask)];
            }
            // Authored SHM sweep: x +/-249.16, y -120.12..128.12, z -142.80..120.79.
            // A 560-cell cube still enclosed the camera when looking away from the short axis.
            var lo = new Vector3f();
            var hi = new Vector3f();
            basis.transformAab(new Vector3f(-260, -138, -156), new Vector3f(260, 138, 156), lo, hi);
            bounds = new AABB(lo.x, lo.y, lo.z, hi.x, hi.y, hi.z).move(center);
        }
        int next = machine.isFieldActive() ? Math.floorMod(machine.getLevel().getGameTime() - machine.getFieldStart(), 480) : 0;
        if (next != phase) {
            phase = next;
            double angle = 2*Math.PI*phase/480;
            cos = Math.cos(angle);
            sin = Math.sin(angle);
        }
    }

    private static int dot(int x, int y, int z, BlockPos axis) {
        return axis.getX()*x + axis.getY()*y + axis.getZ()*z;
    }

    /** Only opt out of Radium's empty-section shortcut around occupied pages or the moving dial. */
    boolean intersects(AABB box) {
        if (bounds == null || !bounds.intersects(box)) return false;
        // Keep rare oversized sweeps conservative rather than scanning an unbounded page range.
        if (box.getXsize() > 32 || box.getYsize() > 32 || box.getZsize() > 32) return true;
        var origin = placement.origin();
        int x0 = (int)Math.floor(box.minX) - origin.getX() - 1;
        int y0 = (int)Math.floor(box.minY) - origin.getY() - 1;
        int z0 = (int)Math.floor(box.minZ) - origin.getZ() - 1;
        int x1 = (int)Math.floor(box.maxX) - origin.getX() + 1;
        int y1 = (int)Math.floor(box.maxY) - origin.getY() + 1;
        int z1 = (int)Math.floor(box.maxZ) - origin.getZ() + 1;
        if (x0 < 28 && x1 > -28 && y0 < 28 && y1 > -28 && z0 < 28 && z1 > -28) return true;
        // GT axes are a signed permutation, so opposite corners give all six extrema.
        int a = dot(x0,y0,z0,placement.x()) >> 3, b = dot(x1,y1,z1,placement.x()) >> 3;
        int c = dot(x0,y0,z0,placement.y()) >> 3, d = dot(x1,y1,z1,placement.y()) >> 3;
        int e = dot(x0,y0,z0,placement.z()) >> 3, f = dot(x1,y1,z1,placement.z()) >> 3;
        for (int x = Math.min(a,b); x <= Math.max(a,b); x++)
            for (int y = Math.min(c,d); y <= Math.max(c,d); y++)
                for (int z = Math.min(e,f); z <= Math.max(e,f); z++)
                    if (Geometry.HULL.pages.containsKey(Grid.key(x,y,z))) return true;
        return false;
    }

    int mask(BlockPos pos) {
        if (bounds == null || !bounds.contains(pos.getX(), pos.getY(), pos.getZ())) return 0;
        var origin = placement.origin();
        int a = pos.getX()-origin.getX(), b = pos.getY()-origin.getY(), c = pos.getZ()-origin.getZ();
        int x = dot(a,b,c,placement.x()), y = dot(a,b,c,placement.y()), z = dot(a,b,c,placement.z());
        int mask = Geometry.HULL.mask(x,y,z);
        // The meridian was baked at key zero. Inverse rotate only queries near its swept radius.
        if (x*x + y*y + z*z < 28*28) {
            if (phase == 0) mask |= Geometry.DIAL.mask(x,y,z);
            else for (int bit = 0; bit < 8; bit++) {
                double u = x + ((bit&1)==0 ? -.25 : .25), v = z + ((bit&4)==0 ? -.25 : .25);
                int i = (int)Math.floor(2*(cos*u+sin*v)+1), k = (int)Math.floor(2*(cos*v-sin*u)+1);
                int local = (i&1) | (bit&2) | ((k&1)<<2);
                if ((Geometry.DIAL.mask(i>>1,y,k>>1) & (1<<local)) != 0) mask |= 1<<bit;
            }
        }
        return rotated[mask];
    }
}
