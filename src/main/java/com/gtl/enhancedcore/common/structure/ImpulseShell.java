package com.gtl.enhancedcore.common.structure;

import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.common.config.MachineOverrideConfig;
import com.gtl.enhancedcore.common.machine.InfinitySingularityCompressorMachine;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.registries.ForgeRegistries;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.util.zip.GZIPInputStream;

/** IQM1 replacement cells and CTV1 static shell for the effective Qdys layout. */
public final class ImpulseShell {
    private final MovingShell moving = new MovingShell(MovingShell.Model.PRESS);
    private static final String ROOT = "/data/gtl_enhancedcore/collision/infinity_singularity_compressor";
    private static volatile boolean clientReady;
    private record Cell(int x, int y, int z, Block block) {}
    private record Geometry(Int2ObjectOpenHashMap<byte[]> pages, Cell[] cells, Long2ObjectOpenHashMap<Block> localMask) {}
    private static final class Assets { static final Geometry GEOMETRY = load(); }

    public record Layout(DraconicModel.Placement placement, Matrix4f glbBasis, AABB bounds,
                         int[] rotatedMasks, Long2ObjectOpenHashMap<Long2ObjectOpenHashMap<Block>> sections) {}

    public final InfinitySingularityCompressorMachine machine;
    private volatile Layout layout;

    ImpulseShell(InfinitySingularityCompressorMachine machine) { this.machine = machine; }
    public static boolean enabled() { return true; }
    public static void setClientReady(boolean ready) { clientReady = ready; }
    public static boolean clientReady() { return clientReady; }
    public Layout layout() { return layout; }

    public static DraconicModel.Placement placement(MultiblockControllerMachine machine) {
        return DraconicModel.Placement.at(machine, machine.getFrontFacing(), machine.getUpwardsFacing(), machine.isFlipped(), 16, -83);
    }

    public static boolean hidesPreview(DraconicModel.Placement placement, BlockPos pos, BlockState state) {
        var geometry = Assets.GEOMETRY;
        return geometry != null && geometry.localMask.get(placement.localCell(pos)) == state.getBlock();
    }

    /** GTLCore applies the match-context mask only to the formed preview's displayed geometry. */
    public static void installPreviewMask(InfinitySingularityCompressorMachine machine) {
        var geometry = Assets.GEOMETRY;
        if (geometry == null) return;
        var context = machine.getMultiblockState().getMatchContext();
        LongSet existing = context.get("renderMask");
        var mask = new LongOpenHashSet(geometry.cells.length + (existing == null ? 0 : existing.size()));
        if (existing != null) mask.addAll(existing);
        var place = placement(machine);
        var pos = new BlockPos.MutableBlockPos();
        for (var cell : geometry.cells) {
            long key = place.pos(cell.x, cell.y, cell.z);
            pos.set(BlockPos.getX(key), BlockPos.getY(key), BlockPos.getZ(key));
            if (machine.getLevel().getBlockState(pos).is(cell.block)) mask.add(key);
        }
        context.set("renderMask", mask);
    }

    void update(LongOpenHashSet dirty) {
        var previous = layout;
        var level = machine.getLevel();
        boolean active = machine.isFormed() && !machine.getHolder().self().isRemoved() && enabled()
                && (!level.isClientSide || clientReady);
        if (active) {
            long tick = level.getGameTime();
            long start = machine.pressStart();
            float press = start == InfinitySingularityCompressorMachine.IDLE ? 0 : (Math.max(0, tick - start) % 400) * 1.2f;
            moving.update(press, Math.floorMod(tick, 400) * 1.2f);
        }
        var place = active ? placement(machine) : null;
        if (previous != null && previous.placement.equals(place)) return;
        if (previous == null && place == null) return;
        var next = place == null || Assets.GEOMETRY == null ? null : layout(place);
        layout = next;
        if (dirty != null) {
            addSections(previous, dirty);
            addSections(next, dirty);
        }
    }

    void remove(LongOpenHashSet dirty) {
        var previous = layout;
        layout = null;
        addSections(previous, dirty);
    }

    private static void addSections(Layout layout, LongOpenHashSet dirty) {
        if (layout != null) dirty.addAll(layout.sections.keySet());
    }

    private static Layout layout(DraconicModel.Placement place) {
        var basis = place.basis();
        int[] rotated = new int[256];
        var direction = new Vector3f();
        for (int b = 0; b < 8; b++) {
            basis.transformDirection(direction.set((b & 1) * 2 - 1, (b >> 1 & 1) * 2 - 1, (b >> 2) * 2 - 1));
            rotated[1 << b] = 1 << ((direction.x > 0 ? 1 : 0) | (direction.y > 0 ? 2 : 0) | (direction.z > 0 ? 4 : 0));
        }
        for (int mask = 3; mask < 256; mask++) {
            rotated[mask] = rotated[mask & (mask - 1)] | rotated[Integer.lowestOneBit(mask)];
        }
        var min = new Vector3f();
        var max = new Vector3f();
        basis.transformAab(new Vector3f(-150, -34, -150), new Vector3f(150, 101, 150), min, max);
        var bounds = new AABB(min.x, min.y, min.z, max.x, max.y, max.z).move(place.center());
        var sections = new Long2ObjectOpenHashMap<Long2ObjectOpenHashMap<Block>>();
        for (var cell : Assets.GEOMETRY.cells) {
            long pos = place.pos(cell.x, cell.y, cell.z);
            sections.computeIfAbsent(section(pos), key -> new Long2ObjectOpenHashMap<>()).put(pos, cell.block);
        }
        return new Layout(place, basis.scale(-1, 1, -1), bounds, rotated, sections);
    }

    boolean hidden(long pos, BlockState state) {
        var current = layout;
        return current != null && matches(current, pos, state);
    }

    private static boolean matches(Layout current, long pos, BlockState state) {
        var section = current.sections.get(section(pos));
        return section != null && section.get(pos) == state.getBlock();
    }

    int shape(BlockPos pos, BlockState state, boolean includeAir) {
        var current = layout;
        if (current == null || !current.bounds.contains(pos.getX() + .5, pos.getY() + .5, pos.getZ() + .5)) return -1;
        boolean replaced = matches(current, pos.asLong(), state);
        if (!replaced && (!includeAir || !state.isAir())) return -1;
        long local = current.placement.localCell(pos);
        int x = BlockPos.getX(local), y = BlockPos.getY(local), z = BlockPos.getZ(local);
        byte[] page = Assets.GEOMETRY.pages.get(key(x >> 3, y >> 3, z >> 3));
        int fixed = page == null ? 0 : page[((x & 7) << 6) | ((y & 7) << 3) | (z & 7)] & 255;
        int mask = current.rotatedMasks[moving.merge(fixed, x, y, z)];
        return mask == 0 && !replaced ? -1 : mask;
    }

    boolean intersects(AABB box) {
        var current = layout;
        if (current == null || !current.bounds.intersects(box)) return false;
        if (box.getXsize() > 32 || box.getYsize() > 32 || box.getZsize() > 32) return true;
        var place = current.placement;
        long a = place.localCell(BlockPos.containing(box.minX, box.minY, box.minZ));
        long b = place.localCell(BlockPos.containing(box.maxX, box.maxY, box.maxZ));
        if (moving.overlaps(a, b)) return true;
        int x0 = Math.min(BlockPos.getX(a), BlockPos.getX(b)), x1 = Math.max(BlockPos.getX(a), BlockPos.getX(b));
        int y0 = Math.min(BlockPos.getY(a), BlockPos.getY(b)), y1 = Math.max(BlockPos.getY(a), BlockPos.getY(b));
        int z0 = Math.min(BlockPos.getZ(a), BlockPos.getZ(b)), z1 = Math.max(BlockPos.getZ(a), BlockPos.getZ(b));
        for (int x = x0 >> 3; x <= x1 >> 3; x++) for (int y = y0 >> 3; y <= y1 >> 3; y++) for (int z = z0 >> 3; z <= z1 >> 3; z++) {
            if (Assets.GEOMETRY.pages.containsKey(key(x, y, z))) return true;
        }
        for (int x = (int) Math.floor(box.minX) >> 4; x <= (int) Math.floor(box.maxX) >> 4; x++)
            for (int y = (int) Math.floor(box.minY) >> 4; y <= (int) Math.floor(box.maxY) >> 4; y++)
                for (int z = (int) Math.floor(box.minZ) >> 4; z <= (int) Math.floor(box.maxZ) >> 4; z++)
                    if (current.sections.containsKey(SectionPos.asLong(x, y, z))) return true;
        return false;
    }

    private static long section(long pos) {
        return SectionPos.asLong(BlockPos.getX(pos) >> 4, BlockPos.getY(pos) >> 4, BlockPos.getZ(pos) >> 4);
    }

    private static int key(int x, int y, int z) { return ((x & 255) << 16) | ((y & 255) << 8) | (z & 255); }

    private static DataInputStream input(String suffix) throws IOException {
        var stream = ImpulseShell.class.getResourceAsStream(ROOT + suffix);
        if (stream == null) throw new IOException("Missing Impulse-2 resource " + suffix);
        return new DataInputStream(new BufferedInputStream(new GZIPInputStream(stream)));
    }

    private static Geometry load() {
        try (var mask = input(".mask.gz"); var shell = input(".bin.gz")) {
            if (mask.readInt() != 0x49514d31 || mask.readInt() != 25712) throw new IOException("Invalid IQM1 header");
            var cells = new Cell[25712];
            var local = new Long2ObjectOpenHashMap<Block>(cells.length);
            var palette = new Block[128];
            for (int i = 0; i < cells.length; i++) {
                int x = mask.readShort(), y = mask.readShort(), z = mask.readShort(), symbol = mask.readUnsignedByte();
                if (symbol >= palette.length) throw new IOException("Invalid IQM1 symbol " + symbol);
                if (palette[symbol] == null) palette[symbol] = block(symbol);
                local.put(BlockPos.asLong(x, y, z), palette[symbol]);
                cells[i] = new Cell(x, y, z, palette[symbol]);
            }
            if (shell.readInt() != 0x43545631 || shell.readUnsignedShort() != 3159) throw new IOException("Invalid CTV1 header");
            var pages = new Int2ObjectOpenHashMap<byte[]>(3159);
            for (int i = 0; i < 3159; i++) {
                int key = key(shell.readByte(), shell.readByte(), shell.readByte());
                byte[] data = new byte[512];
                shell.readFully(data);
                if (pages.put(key, data) != null) throw new IOException("Duplicate CTV1 page");
            }
            if (local.size() != cells.length || mask.read() != -1 || shell.read() != -1) throw new IOException("Invalid shell data length");
            return new Geometry(pages, cells, local);
        } catch (IOException e) {
            GTLEnhancedcore.LOGGER.error("Keeping native Qdys blocks: Impulse-2 collision assets could not load", e);
            return null;
        }
    }

    private static Block block(int symbol) throws IOException {
        String id = switch (symbol) {
            case 'A' -> "gtceu:spacetime_block";
            case 'B' -> "ae2:mysterious_cube";
            case 'D' -> "kubejs:glowing_iron_pillar";
            case 'G' -> "kubejs:eternity_coil_block";
            case 'H' -> "gtlcore:enhance_hyper_mechanical_casing";
            case 'M' -> "gtlcore:dimension_injection_casing";
            case 'O' -> "gtladditions:extreme_density_casing";
            default -> throw new IOException("Unexpected IQM1 symbol " + symbol);
        };
        Block block = ForgeRegistries.BLOCKS.getValue(new ResourceLocation(id));
        if (block == null || block == Blocks.AIR) throw new IOException("Missing IQM1 block " + id);
        return block;
    }
}
