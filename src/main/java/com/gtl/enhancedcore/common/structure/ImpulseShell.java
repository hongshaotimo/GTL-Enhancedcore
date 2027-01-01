// Reconstructed from the project’s 7.8.24 release (e6053e4b); see docs/核心源码恢复.md.
package com.gtl.enhancedcore.common.structure;

import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gregtechceu.gtceu.api.pattern.util.PatternMatchContext;
import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.common.machine.InfinitySingularityCompressorMachine;
import com.gtl.enhancedcore.common.structure.DraconicModel.Placement;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.zip.GZIPInputStream;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.core.BlockPos.MutableBlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.registries.ForgeRegistries;
import org.joml.Matrix4f;
import org.joml.Vector3f;

public final class ImpulseShell {
    private static final String ROOT = "/data/gtl_enhancedcore/collision/infinity_singularity_compressor";
    private static volatile boolean clientReady;
    public final InfinitySingularityCompressorMachine machine;
    private volatile ImpulseShell.Layout layout;

    ImpulseShell(InfinitySingularityCompressorMachine machine) {
        this.machine = machine;
    }

    public static boolean enabled() {
        return true;
    }

    public static void setClientReady(boolean ready) {
        clientReady = ready;
    }

    public static boolean clientReady() {
        return clientReady;
    }

    public ImpulseShell.Layout layout() {
        return this.layout;
    }

    public static Placement placement(MultiblockControllerMachine machine) {
        return Placement.at(machine, machine.getFrontFacing(), machine.getUpwardsFacing(), machine.isFlipped(), 16, -83);
    }

    public static boolean hidesPreview(Placement placement, BlockPos pos, BlockState state) {
        ImpulseShell.Geometry geometry = ImpulseShell.Assets.GEOMETRY;
        return geometry != null && geometry.localMask.get(placement.localCell(pos)) == state.getBlock();
    }

    public static void installPreviewMask(InfinitySingularityCompressorMachine machine) {
        ImpulseShell.Geometry geometry = ImpulseShell.Assets.GEOMETRY;
        if (geometry != null) {
            PatternMatchContext context = machine.getMultiblockState().getMatchContext();
            LongSet existing = context.get("renderMask");
            LongOpenHashSet mask = new LongOpenHashSet(geometry.cells.length + (existing == null ? 0 : existing.size()));
            if (existing != null) {
                mask.addAll(existing);
            }

            Placement place = placement(machine);
            MutableBlockPos pos = new MutableBlockPos();

            for (ImpulseShell.Cell cell : geometry.cells) {
                long key = place.pos(cell.x, cell.y, cell.z);
                pos.set(BlockPos.getX(key), BlockPos.getY(key), BlockPos.getZ(key));
                if (machine.getLevel().getBlockState(pos).is(cell.block)) {
                    mask.add(key);
                }
            }

            context.set("renderMask", mask);
        }
    }

    void update(LongOpenHashSet dirty) {
        ImpulseShell.Layout previous = this.layout;
        Level level = this.machine.getLevel();
        boolean active = this.machine.isFormed() && !this.machine.getHolder().self().isRemoved() && enabled() && (!level.isClientSide || clientReady);
        Placement place = active ? placement(this.machine) : null;
        if (previous == null || !previous.placement.equals(place)) {
            if (previous != null || place != null) {
                ImpulseShell.Layout next = place != null && ImpulseShell.Assets.GEOMETRY != null ? layout(place) : null;
                this.layout = next;
                if (dirty != null) {
                    addSections(previous, dirty);
                    addSections(next, dirty);
                }
            }
        }
    }

    void remove(LongOpenHashSet dirty) {
        ImpulseShell.Layout previous = this.layout;
        this.layout = null;
        addSections(previous, dirty);
    }

    private static void addSections(ImpulseShell.Layout layout, LongOpenHashSet dirty) {
        if (layout != null) {
            dirty.addAll(layout.sections.keySet());
        }
    }

    private static ImpulseShell.Layout layout(Placement place) {
        Matrix4f basis = place.basis();
        int[] rotated = new int[256];
        Vector3f direction = new Vector3f();

        for (int b = 0; b < 8; b++) {
            basis.transformDirection(direction.set((float)((b & 1) * 2 - 1), (float)((b >> 1 & 1) * 2 - 1), (float)((b >> 2) * 2 - 1)));
            rotated[1 << b] = 1 << ((direction.x > 0.0F ? 1 : 0) | (direction.y > 0.0F ? 2 : 0) | (direction.z > 0.0F ? 4 : 0));
        }

        for (int mask = 3; mask < 256; mask++) {
            rotated[mask] = rotated[mask & mask - 1] | rotated[Integer.lowestOneBit(mask)];
        }

        Vector3f min = new Vector3f();
        Vector3f max = new Vector3f();
        basis.transformAab(new Vector3f(-150.0F, -34.0F, -150.0F), new Vector3f(150.0F, 101.0F, 150.0F), min, max);
        AABB bounds = new AABB(min.x, min.y, min.z, max.x, max.y, max.z).move(place.center());
        Long2ObjectOpenHashMap<Long2ObjectOpenHashMap<Block>> sections = new Long2ObjectOpenHashMap<>();

        for (ImpulseShell.Cell cell : ImpulseShell.Assets.GEOMETRY.cells) {
            long pos = place.pos(cell.x, cell.y, cell.z);
            sections.computeIfAbsent(section(pos), key -> new Long2ObjectOpenHashMap<>()).put(pos, cell.block);
        }

        return new ImpulseShell.Layout(place, basis.scale(-1.0F, 1.0F, -1.0F), bounds, rotated, sections);
    }

    boolean hidden(long pos, BlockState state) {
        ImpulseShell.Layout current = this.layout;
        return current != null && matches(current, pos, state);
    }

    private static boolean matches(ImpulseShell.Layout current, long pos, BlockState state) {
        Long2ObjectOpenHashMap<Block> section = current.sections.get(section(pos));
        return section != null && section.get(pos) == state.getBlock();
    }

    int shape(BlockPos pos, BlockState state, boolean includeAir) {
        ImpulseShell.Layout current = this.layout;
        if (current != null && current.bounds.contains(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5)) {
            boolean replaced = matches(current, pos.asLong(), state);
            if (replaced || includeAir && state.isAir()) {
                long local = current.placement.localCell(pos);
                int x = BlockPos.getX(local);
                int y = BlockPos.getY(local);
                int z = BlockPos.getZ(local);
                byte[] page = ImpulseShell.Assets.GEOMETRY.pages.get(key(x >> 3, y >> 3, z >> 3));
                int mask = page == null ? 0 : current.rotatedMasks[page[(x & 7) << 6 | (y & 7) << 3 | z & 7] & 255];
                return mask == 0 && !replaced ? -1 : mask;
            } else {
                return -1;
            }
        } else {
            return -1;
        }
    }

    boolean intersects(AABB box) {
        ImpulseShell.Layout current = this.layout;
        if (current != null && current.bounds.intersects(box)) {
            if (!(box.getXsize() > 32.0) && !(box.getYsize() > 32.0) && !(box.getZsize() > 32.0)) {
                Placement place = current.placement;
                long a = place.localCell(BlockPos.containing(box.minX, box.minY, box.minZ));
                long b = place.localCell(BlockPos.containing(box.maxX, box.maxY, box.maxZ));
                int x0 = Math.min(BlockPos.getX(a), BlockPos.getX(b));
                int x1 = Math.max(BlockPos.getX(a), BlockPos.getX(b));
                int y0 = Math.min(BlockPos.getY(a), BlockPos.getY(b));
                int y1 = Math.max(BlockPos.getY(a), BlockPos.getY(b));
                int z0 = Math.min(BlockPos.getZ(a), BlockPos.getZ(b));
                int z1 = Math.max(BlockPos.getZ(a), BlockPos.getZ(b));

                for (int x = x0 >> 3; x <= x1 >> 3; x++) {
                    for (int y = y0 >> 3; y <= y1 >> 3; y++) {
                        for (int z = z0 >> 3; z <= z1 >> 3; z++) {
                            if (ImpulseShell.Assets.GEOMETRY.pages.containsKey(key(x, y, z))) {
                                return true;
                            }
                        }
                    }
                }

                for (int x = (int)Math.floor(box.minX) >> 4; x <= (int)Math.floor(box.maxX) >> 4; x++) {
                    for (int y = (int)Math.floor(box.minY) >> 4; y <= (int)Math.floor(box.maxY) >> 4; y++) {
                        for (int zx = (int)Math.floor(box.minZ) >> 4; zx <= (int)Math.floor(box.maxZ) >> 4; zx++) {
                            if (current.sections.containsKey(SectionPos.asLong(x, y, zx))) {
                                return true;
                            }
                        }
                    }
                }

                return false;
            } else {
                return true;
            }
        } else {
            return false;
        }
    }

    private static long section(long pos) {
        return SectionPos.asLong(BlockPos.getX(pos) >> 4, BlockPos.getY(pos) >> 4, BlockPos.getZ(pos) >> 4);
    }

    private static int key(int x, int y, int z) {
        return (x & 0xFF) << 16 | (y & 0xFF) << 8 | z & 0xFF;
    }

    private static DataInputStream input(String suffix) throws IOException {
        InputStream stream = ImpulseShell.class.getResourceAsStream("/data/gtl_enhancedcore/collision/infinity_singularity_compressor" + suffix);
        if (stream == null) {
            throw new IOException("Missing Impulse-2 resource " + suffix);
        } else {
            return new DataInputStream(new BufferedInputStream(new GZIPInputStream(stream)));
        }
    }

    private static ImpulseShell.Geometry load() {
        try (
            DataInputStream mask = input(".mask.gz");
            DataInputStream shell = input(".bin.gz");
        ) {
            if (mask.readInt() == 1230064945 && mask.readInt() == 25712) {
                ImpulseShell.Cell[] cells = new ImpulseShell.Cell[25712];
                Long2ObjectOpenHashMap<Block> local = new Long2ObjectOpenHashMap<>(cells.length);
                Block[] palette = new Block[128];

                for (int i = 0; i < cells.length; i++) {
                    int x = mask.readShort();
                    int y = mask.readShort();
                    int z = mask.readShort();
                    int symbol = mask.readUnsignedByte();
                    if (symbol >= palette.length) {
                        throw new IOException("Invalid IQM1 symbol " + symbol);
                    }

                    if (palette[symbol] == null) {
                        palette[symbol] = block(symbol);
                    }

                    local.put(BlockPos.asLong(x, y, z), palette[symbol]);
                    cells[i] = new ImpulseShell.Cell(x, y, z, palette[symbol]);
                }

                if (shell.readInt() == 1129600561 && shell.readUnsignedShort() == 3159) {
                    Int2ObjectOpenHashMap<byte[]> pages = new Int2ObjectOpenHashMap<>(3159);

                    for (int i = 0; i < 3159; i++) {
                        int key = key(shell.readByte(), shell.readByte(), shell.readByte());
                        byte[] data = new byte[512];
                        shell.readFully(data);
                        if (pages.put(key, data) != null) {
                            throw new IOException("Duplicate CTV1 page");
                        }
                    }

                    if (local.size() == cells.length && mask.read() == -1 && shell.read() == -1) {
                        return new ImpulseShell.Geometry(pages, cells, local);
                    } else {
                        throw new IOException("Invalid shell data length");
                    }
                } else {
                    throw new IOException("Invalid CTV1 header");
                }
            } else {
                throw new IOException("Invalid IQM1 header");
            }
        } catch (IOException var14) {
            GTLEnhancedcore.LOGGER.error("Keeping native Qdys blocks: Impulse-2 collision assets could not load", var14);
            return null;
        }
    }

    private static Block block(int symbol) throws IOException {
        String id = switch (symbol) {
            case 65 -> "gtceu:spacetime_block";
            case 66 -> "ae2:mysterious_cube";
            default -> throw new IOException("Unexpected IQM1 symbol " + symbol);
            case 68 -> "kubejs:glowing_iron_pillar";
            case 71 -> "kubejs:eternity_coil_block";
            case 72 -> "gtlcore:enhance_hyper_mechanical_casing";
            case 77 -> "gtlcore:dimension_injection_casing";
            case 79 -> "gtladditions:extreme_density_casing";
        };
        Block block = ForgeRegistries.BLOCKS.getValue(new ResourceLocation(id));
        if (block != null && block != Blocks.AIR) {
            return block;
        } else {
            throw new IOException("Missing IQM1 block " + id);
        }
    }

    private static final class Assets {
        static final ImpulseShell.Geometry GEOMETRY = ImpulseShell.load();
    }

    private record Cell(int x, int y, int z, Block block) {
    }

    private record Geometry(Int2ObjectOpenHashMap<byte[]> pages, ImpulseShell.Cell[] cells, Long2ObjectOpenHashMap<Block> localMask) {
    }

    public record Layout(
        Placement placement, Matrix4f glbBasis, AABB bounds, int[] rotatedMasks, Long2ObjectOpenHashMap<Long2ObjectOpenHashMap<Block>> sections
    ) {
    }
}
