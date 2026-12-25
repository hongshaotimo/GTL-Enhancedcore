package com.gtl.enhancedcore.common.structure;

import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.common.config.MachineOverrideConfig;
import com.gtl.enhancedcore.common.machine.MeridianClock;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.AABB;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.util.zip.GZIPInputStream;

/** Shared immutable sparse CTV1; each formed machine stores only its orientation and bounds. */
public final class MeridianShell {
    public static final String NAME = "space_infinity_integrated_ore_processor";
    public static final ResourceLocation ID = new ResourceLocation("gtladditions", NAME);
    private static final String PATH = "/data/gtl_enhancedcore/collision/" + NAME + ".bin.gz";
    private static volatile boolean clientReady;
    private static final class Geometry {
        static final Int2ObjectOpenHashMap<byte[]> PAGES = load();
    }
    public record Layout(DraconicModel.Placement placement, Matrix4f glbBasis, AABB bounds, int[] masks) {}
    public final MultiblockControllerMachine machine;
    public final MeridianClock clock;
    private volatile Layout layout;

    MeridianShell(MultiblockControllerMachine machine) {
        this.machine = machine;
        clock = ((MeridianClock.Access) machine).enhanced$meridianClock();
    }

    public static boolean enabled() { return MachineOverrideConfig.current().replaceOriginalStructures(); }
    public static void setClientReady(boolean ready) { clientReady = ready; }
    public Layout layout() { return layout; }

    public static DraconicModel.Placement placement(MultiblockControllerMachine machine) {
        return DraconicModel.Placement.at(machine, machine.getFrontFacing(), machine.getUpwardsFacing(), machine.isFlipped(), 77, -92);
    }

    void update() {
        if (!enabled() || !machine.isFormed() || machine.getHolder().self().isRemoved()
                || (machine.getLevel().isClientSide && !clientReady) || Geometry.PAGES.isEmpty()) {
            layout = null;
            return;
        }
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

    public static AABB bounds(DraconicModel.Placement place) {
        var lo = new Vector3f(); var hi = new Vector3f();
        place.basis().transformAab(new Vector3f(-196,-136,-98), new Vector3f(196,150,88), lo, hi);
        return new AABB(lo.x,lo.y,lo.z,hi.x,hi.y,hi.z).move(place.center());
    }

    boolean intersects(AABB box) {
        var l = layout;
        if (l == null || !machine.isFormed() || !l.bounds.intersects(box)) return false;
        if (box.getXsize()>32 || box.getYsize()>32 || box.getZsize()>32) return true;
        long a=l.placement.localCell(BlockPos.containing(box.minX,box.minY,box.minZ));
        long b=l.placement.localCell(BlockPos.containing(box.maxX,box.maxY,box.maxZ));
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
        return page==null ? 0 : l.masks[page[((x&7)<<6)|((y&7)<<3)|(z&7)]&255];
    }

    private static int key(int x,int y,int z) { return (x&255)<<16 | (y&255)<<8 | z&255; }

    private static Int2ObjectOpenHashMap<byte[]> load() {
        try (var src = MeridianShell.class.getResourceAsStream(PATH)) {
            if (src == null) throw new IOException("Missing " + PATH);
            try (var in=new DataInputStream(new BufferedInputStream(new GZIPInputStream(src)))) {
                if (in.readInt()!=0x43545631 || in.readUnsignedShort()!=3676) throw new IOException("Invalid CTV1 header");
                var pages=new Int2ObjectOpenHashMap<byte[]>(3676);
                int cells=0;
                for (int i=0;i<3676;i++) {
                    int key=key(in.readByte(),in.readByte(),in.readByte());
                    var page=new byte[512]; in.readFully(page);
                    if (pages.put(key,page)!=null) throw new IOException("Duplicate CTV1 page");
                    for (byte cell:page) if (cell!=0) cells++;
                }
                if (cells!=329849 || in.read()!=-1) throw new IOException("Invalid CTV1 cell inventory");
                return pages;
            }
        } catch (IOException e) {
            GTLEnhancedcore.LOGGER.error("Could not load Meridian-2 collision {}", PATH, e);
            return new Int2ObjectOpenHashMap<>();
        }
    }
}
