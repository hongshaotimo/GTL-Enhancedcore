package com.gtl.enhancedcore.common.structure;

import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.common.machine.WeatherAnchorMachine;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.util.zip.GZIPInputStream;

/** Shared immutable sparse CTV1; each formed machine stores only its orientation and bounds. */
public final class WeatherAnchorShell {
    private final MovingShell moving = new MovingShell(MovingShell.Model.WEATHER);
    public static final String NAME = "weather_anchor";
    public static final net.minecraft.resources.ResourceLocation ID = GTLEnhancedcore.id(NAME);
    private static final String PATH = "/data/gtl_enhancedcore/collision/" + NAME + ".bin.gz";
    private static volatile boolean clientReady;
    private static final class Geometry {
        static final Int2ObjectOpenHashMap<byte[]> PAGES = load();
    }
    public record Layout(DraconicModel.Placement placement, Matrix4f glbBasis, AABB bounds, int[] masks) {}
    public final WeatherAnchorMachine machine;
    private volatile Layout layout;

    WeatherAnchorShell(WeatherAnchorMachine machine) {
        this.machine = machine;
    }

    public static void setClientReady(boolean ready) { clientReady = ready; }
    public Layout layout() { return layout; }

    public static DraconicModel.Placement placement(MultiblockControllerMachine machine) {
        return DraconicModel.Placement.at(machine, machine.getFrontFacing(), machine.getUpwardsFacing(), machine.isFlipped(), -2, -11);
    }

    void update() {
        if (!machine.isFormed() || machine.getHolder().self().isRemoved()
                || (machine.getLevel().isClientSide && !clientReady) || Geometry.PAGES.isEmpty()) {
            layout = null;
            return;
        }
        moving.update(mechanicalFrame(machine, 0));
        var place = placement(machine);
        if (layout != null && layout.placement.equals(place)) return;
        var basis = place.basis();
        int[] masks = new int[256];
        var dir = new Vector3f();
        for (int i = 0; i < 8; i++) {
            basis.transformDirection((i&1)*2-1,(i&2)-1,(i>>2)*2-1,dir);
            masks[1<<i] = 1 << ((dir.x>0?1:0) | (dir.y>0?2:0) | (dir.z>0?4:0));
        }
        for (int i=3; i<256; i++) masks[i] = masks[i&(i-1)] | masks[Integer.lowestOneBit(i)];
        layout = new Layout(place,basis.scale(-1,1,-1),bounds(place),masks);
    }

    public static float mechanicalFrame(WeatherAnchorMachine machine, float partial) {
        return machine.isAnchoring() ? ((machine.getLevel().getGameTime() % 160) + partial) * 1.2f % 192f : 0;
    }

    public static AABB bounds(DraconicModel.Placement place) {
        var lo = new Vector3f(); var hi = new Vector3f();
        place.basis().transformAab(new Vector3f(-11.5f,-.5f,-11.5f), new Vector3f(11.5f,28.5f,11.5f), lo, hi);
        return new AABB(lo.x,lo.y,lo.z,hi.x,hi.y,hi.z).move(place.center());
    }

    boolean intersects(AABB box) {
        var l = layout;
        if (l == null || !machine.isFormed() || !l.bounds.intersects(box)) return false;
        if (box.getXsize()>32 || box.getYsize()>32 || box.getZsize()>32) return true;
        long a=l.placement.localCell(BlockPos.containing(box.minX,box.minY,box.minZ));
        long b=l.placement.localCell(BlockPos.containing(box.maxX,box.maxY,box.maxZ));
        if (moving.overlaps(a, b)) return true;
        for (int x=Math.min(BlockPos.getX(a),BlockPos.getX(b))>>3; x<=Math.max(BlockPos.getX(a),BlockPos.getX(b))>>3; x++)
            for (int y=Math.min(BlockPos.getY(a),BlockPos.getY(b))>>3; y<=Math.max(BlockPos.getY(a),BlockPos.getY(b))>>3; y++)
                for (int z=Math.min(BlockPos.getZ(a),BlockPos.getZ(b))>>3; z<=Math.max(BlockPos.getZ(a),BlockPos.getZ(b))>>3; z++)
                    if (Geometry.PAGES.containsKey(key(x,y,z))) return true;
        return false;
    }

    int mask(BlockPos pos) {
        var l = layout;
        if (l == null || !machine.isFormed() || !l.bounds.contains(pos.getX()+.5,pos.getY()+.5,pos.getZ()+.5)) return 0;
        long cell = l.placement.localCell(pos);
        int x=BlockPos.getX(cell),y=BlockPos.getY(cell),z=BlockPos.getZ(cell);
        byte[] page=Geometry.PAGES.get(key(x>>3,y>>3,z>>3));
        int fixed = page == null ? 0 : page[((x&7)<<6)|((y&7)<<3)|(z&7)] & 255;
        return l.masks[moving.merge(fixed, x, y, z)];
    }

    private static int key(int x,int y,int z) { return (x&255)<<16 | (y&255)<<8 | z&255; }

    private static Int2ObjectOpenHashMap<byte[]> load() {
        try (var src = WeatherAnchorShell.class.getResourceAsStream(PATH)) {
            if (src == null) throw new IOException("Missing " + PATH);
            try (var in=new DataInputStream(new BufferedInputStream(new GZIPInputStream(src)))) {
                if (in.readInt()!=0x43545631 || in.readUnsignedShort()!=34) throw new IOException("Invalid CTV1 header");
                var pages=new Int2ObjectOpenHashMap<byte[]>(34);
                int cells=0;
                for (int i=0;i<34;i++) {
                    int key=key(in.readByte(),in.readByte(),in.readByte());
                    var page=new byte[512]; in.readFully(page);
                    if (pages.put(key,page)!=null) throw new IOException("Duplicate CTV1 page");
                    for (byte cell:page) if (cell!=0) cells++;
                }
                if (cells!=2348 || in.read()!=-1) throw new IOException("Invalid CTV1 cell inventory");
                return pages;
            }
        } catch (IOException e) {
            GTLEnhancedcore.LOGGER.error("Could not load WA-1 collision {}", PATH, e);
            return new Int2ObjectOpenHashMap<>();
        }
    }
}
