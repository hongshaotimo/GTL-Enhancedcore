package com.gtl.enhancedcore.common.structure;

import com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.zip.GZIPInputStream;

/** Only position and dial phase are per machine. The three hollow half-cell grids are shared. */
public final class AggregationShell {
    private static final class Grid {
        private final byte[][] pages = new byte[32 * 32 * 32][];

        Grid(DataInputStream in) throws IOException {
            for (int n = in.readUnsignedShort(); n > 0; n--) {
                int page = index(in.readByte(), in.readByte(), in.readByte());
                in.readFully(pages[page] = new byte[512]);
            }
        }

        private static int index(int x, int y, int z) { return ((x+16)<<10) | ((y+16)<<5) | (z+16); }

        int mask(int x, int y, int z) {
            var page = pages[index(x>>3, y>>3, z>>3)];
            return page == null ? 0 : page[((x&7)<<6) | ((y&7)<<3) | (z&7)] & 255;
        }
    }

    private static final Grid FRAME, NORTH, SOUTH;
    static {
        String path = "/data/gtl_enhancedcore/collision/create_aggregation.acv.gz";
        try (var stream = AggregationShell.class.getResourceAsStream(path);
             var in = new DataInputStream(new BufferedInputStream(new GZIPInputStream(stream)))) {
            if (in.readInt() != 0x41435631) throw new IOException("Invalid aggregation shell");
            FRAME = new Grid(in);
            NORTH = new Grid(in);
            SOUTH = new Grid(in);
        } catch (IOException e) { throw new UncheckedIOException(e); }
    }

    public final WorkableMultiblockMachine machine;
    public Vec3 origin;
    public AABB renderBounds;
    public Matrix4f basis;
    BlockPos center;
    AABB bounds;
    private Direction front;
    private DraconicModel.Placement placement;
    private int[] rotation;
    private int phase;
    private double cos = 1, sin;
    boolean formed;

    AggregationShell(WorkableMultiblockMachine machine) {
        this.machine = machine;
        orient(FormedFacing.of(machine));
    }

    private void orient(Direction direction) {
        front = direction;
        placement = CreateAggregation.placement(machine, direction);
        center = placement.origin();
        basis = placement.basis();
        rotation = placement.halfCellRotation();
        bounds = new AABB(center).inflate(106);
        // Lights and moving tips extend past the physical shell.
        origin = Vec3.atCenterOf(center);
        renderBounds = AABB.ofSize(origin, 228, 232, 228);
    }

    void update() {
        formed = machine.isFormed() && !machine.getHolder().self().isRemoved();
        if (formed) {
            Direction direction = FormedFacing.of(machine);
            if (direction != front) orient(direction);
        }
        if (formed && !machine.getRecipeLogic().isWorking()) return;
        // Use the level clock on both sides, including clients joining mid-cycle.
        int next = formed ? (int)(machine.getLevel().getGameTime() % 480) : 0;
        if (next == phase) return;
        phase = next;
        double angle = Math.PI * 2 * phase / 480;
        cos = Math.cos(angle);
        sin = Math.sin(angle);
    }

    public int phase() { return phase; }

    int mask(BlockPos pos) {
        if (!formed) return 0;
        long localCell = placement.localCell(pos);
        int x = BlockPos.getX(localCell), y = BlockPos.getY(localCell), z = BlockPos.getZ(localCell);
        if (Math.abs(x)>106 || Math.abs(y)>106 || Math.abs(z)>106) return 0;
        int mask = FRAME.mask(x,y,z);
        // Only the two four-block-high dial bands move. Inverse-map the queried half cells,
        // not the entire model, using the same mirrored Y rotation as the glTF track.
        if (!(y>=41 && y<=44 || y>=-59 && y<=-56) || x*x+z*z>40*40) return rotation[mask];
        Grid dial = y>0 ? NORTH : SOUTH;
        double s = y>0 ? sin : -sin;
        for (int bit = 0; bit < 8; bit++) {
            double u = x + ((bit&1)==0 ? -.25 : .25), v = z + ((bit&4)==0 ? -.25 : .25);
            int a = (int)Math.floor(2*(cos*u+s*v)+1), b = (int)Math.floor(2*(cos*v-s*u)+1);
            int local = (a&1) | (bit&2) | ((b&1)<<2);
            if ((dial.mask(a>>1,y,b>>1) & (1<<local)) != 0) mask |= 1<<bit;
        }
        return rotation[mask];
    }
}
