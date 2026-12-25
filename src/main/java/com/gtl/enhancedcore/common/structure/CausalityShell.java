package com.gtl.enhancedcore.common.structure;

import com.gtl.enhancedcore.common.machine.CausalityTerminalMachine;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.AABB;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.zip.GZIPInputStream;

/** CTV1 is authored in north-facing Minecraft axes. No geometry is copied per machine. */
public final class CausalityShell {
    private final MovingShell moving = new MovingShell(MovingShell.Model.TERMINAL);
    private static final class Geometry {
        static final Int2ObjectOpenHashMap<byte[]> PAGES = load();

        private static Int2ObjectOpenHashMap<byte[]> load() {
            try (var resource = CausalityShell.class.getResourceAsStream("/data/gtl_enhancedcore/collision/causality_terminal.bin.gz");
                 var in = new DataInputStream(new BufferedInputStream(new GZIPInputStream(resource)))) {
                if (in.readInt() != 0x43545631) throw new IOException("Invalid CT-1 shell");
                int count = in.readUnsignedShort();
                var pages = new Int2ObjectOpenHashMap<byte[]>(count);
                for (int i = 0; i < count; i++) {
                    int key = key(in.readByte(), in.readByte(), in.readByte());
                    byte[] mask = new byte[512];
                    in.readFully(mask);
                    pages.put(key, mask);
                }
                return pages;
            } catch (IOException e) { throw new UncheckedIOException(e); }
        }
    }

    private static int key(int x, int y, int z) { return ((x & 255) << 16) | ((y & 255) << 8) | (z & 255); }

    public final CausalityTerminalMachine machine;
    private Direction front, up;
    private boolean flipped;
    private DraconicModel.Placement placement;
    private final int[] rotatedMasks = new int[256];
    public Matrix4f glbBasis;
    public AABB bounds;

    CausalityShell(CausalityTerminalMachine machine) { this.machine = machine; }

    public static DraconicModel.Placement placement(CausalityTerminalMachine machine) {
        return DraconicModel.Placement.at(machine, machine.getFrontFacing(), machine.getUpwardsFacing(),
                machine.isFlipped(), 94, -101);
    }

    public DraconicModel.Placement placement() { return placement; }

    void update() {
        if (!machine.isFormed() || machine.getHolder().self().isRemoved()) {
            bounds = null;
            return;
        }
        long tick = machine.getLevel().getGameTime();
        long start = machine.getActiveStart();
        moving.update(Math.floorMod(start >= 0 ? Math.max(0, tick - start) : tick, 500) * 1.2f);
        if (bounds != null && front == machine.getFrontFacing() && up == machine.getUpwardsFacing() && flipped == machine.isFlipped()) return;
        front = machine.getFrontFacing(); up = machine.getUpwardsFacing(); flipped = machine.isFlipped();
        placement = placement(machine);
        var basis = placement.basis();
        glbBasis = new Matrix4f(basis).scale(-1, 1, -1);
        var p = new Vector3f();
        for (int bit = 0; bit < 8; bit++) {
            basis.transformDirection((bit&1)*2-1, (bit&2)-1, (bit>>2)*2-1, p);
            rotatedMasks[1 << bit] = 1 << ((p.x > 0 ? 1 : 0) | (p.y > 0 ? 2 : 0) | (p.z > 0 ? 4 : 0));
        }
        for (int mask = 3; mask < 256; mask++)
            rotatedMasks[mask] = rotatedMasks[mask & (mask-1)] | rotatedMasks[Integer.lowestOneBit(mask)];
        var lo = new Vector3f(); var hi = new Vector3f();
        basis.transformAab(new Vector3f(-240,-138,-112), new Vector3f(240,168,128), lo, hi);
        var center = placement.center();
        bounds = new AABB(lo.x,lo.y,lo.z,hi.x,hi.y,hi.z).move(center);
    }

    int mask(BlockPos world) {
        if (bounds == null || !machine.isFormed() || !bounds.contains(world.getX()+.5,world.getY()+.5,world.getZ()+.5)) return 0;
        long local = placement.localCell(world);
        int x = BlockPos.getX(local), y = BlockPos.getY(local), z = BlockPos.getZ(local);
        byte[] page = Geometry.PAGES.get(key(x >> 3, y >> 3, z >> 3));
        int fixed = page == null ? 0 : page[((x&7)<<6)|((y&7)<<3)|(z&7)] & 255;
        return rotatedMasks[moving.merge(fixed, x, y, z)];
    }

    /** Sparse-page broad phase. No full-volume scanning on ordinary movement through empty air. */
    boolean intersects(AABB box) {
        if (bounds == null || !machine.isFormed() || !bounds.intersects(box)) return false;
        if (box.getXsize() > 32 || box.getYsize() > 32 || box.getZsize() > 32) return true;
        long a = placement.localCell(BlockPos.containing(box.minX,box.minY,box.minZ));
        long b = placement.localCell(BlockPos.containing(box.maxX,box.maxY,box.maxZ));
        if (moving.overlaps(a, b)) return true;
        int x0 = Math.min(BlockPos.getX(a),BlockPos.getX(b)), x1 = Math.max(BlockPos.getX(a),BlockPos.getX(b));
        int y0 = Math.min(BlockPos.getY(a),BlockPos.getY(b)), y1 = Math.max(BlockPos.getY(a),BlockPos.getY(b));
        int z0 = Math.min(BlockPos.getZ(a),BlockPos.getZ(b)), z1 = Math.max(BlockPos.getZ(a),BlockPos.getZ(b));
        for (int x=x0>>3; x<=x1>>3; x++) for (int y=y0>>3; y<=y1>>3; y++) for (int z=z0>>3; z<=z1>>3; z++) {
            if (Geometry.PAGES.containsKey(key(x,y,z))) return true;
        }
        return false;
    }
}
