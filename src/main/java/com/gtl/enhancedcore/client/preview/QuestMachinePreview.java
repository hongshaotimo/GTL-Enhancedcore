package com.gtl.enhancedcore.client.preview;

import com.gregtechceu.gtceu.api.block.IMachineBlock;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.MultiblockMachineDefinition;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IMultiPart;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gregtechceu.gtceu.api.registry.GTRegistries;
import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.mixin.gtceu.MultiblockPartControllerPositionsAccessor;
import com.gtl.enhancedcore.mixin.gtceu.client.QuestPreviewControllerAccessor;
import com.lowdragmc.lowdraglib.utils.BlockInfo;
import com.lowdragmc.lowdraglib.utils.TrackedDummyWorld;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterClientReloadListenersEvent;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.client.model.data.ModelData;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.Map;

/** One native GT shape per quest canvas. Only the current atlas mesh survives a bake. */
@Mod.EventBusSubscriber(modid = GTLEnhancedcore.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class QuestMachinePreview {
    private record Display(String link, ResourceLocation machine) {}
    // Only these links may request geometry. Never resolve arbitrary machines supplied by a quest file.
    private static final Map<Long, Display> DISPLAYS = Map.ofEntries(
            Map.entry(0x788FB2D4EABACF18L, new Display("#4A96F99E9B466799", new ResourceLocation("gtceu:ulv_fragment_world_collection_machine"))),
            Map.entry(0x396EC5E3BC3FE314L, new Display("#19A588E594BEF4E9", new ResourceLocation("gtl_enhancedcore:industrial_steam_platform"))),
            Map.entry(0x60BA9706123A0538L, new Display("#07D0D7005DA4F446", new ResourceLocation("gtceu:electric_blast_furnace"))),
            Map.entry(0x5BE61467767CD2D5L, new Display("#24472A24B4F47B93", new ResourceLocation("gtl_enhancedcore:basic_ore_processing_plant"))),
            Map.entry(0x65B7D8575F62632FL, new Display("#027197A71E630966", new ResourceLocation("gtceu:vacuum_freezer"))),
            Map.entry(0x101C3C3848E97273L, new Display("#650980AB3D2A6AF6", new ResourceLocation("gtceu:large_gas_collector"))),
            Map.entry(0x06D08E7D80EB667FL, new Display("#7F8C2ECC7CE2BF20", new ResourceLocation("gtceu:assembly_line"))),
            Map.entry(0x5BC229BEA6EC2A7AL, new Display("#118FDF6D9F868002", new ResourceLocation("gtl_enhancedcore:fusion_reactor_series"))),
            Map.entry(0x2298132DC3A54119L, new Display("#147CF724BD94F283", new ResourceLocation("gtl_enhancedcore:neutron_control_factory"))),
            Map.entry(0x2366BEB7A81C122DL, new Display("#7A7C73D046390488", new ResourceLocation("gtceu:space_elevator"))),
            Map.entry(0x5786819A13D84D25L, new Display("#433793B7470FAA09", new ResourceLocation("gtceu:stellar_forge"))),
            Map.entry(0x219401C56581188FL, new Display("#181A1B6F5AD15F52", new ResourceLocation("gtceu:super_computation"))),
            Map.entry(0x2FBFEED9D83F24B7L, new Display("#2880531AF7540B24", new ResourceLocation("gtceu:dimensionally_transcendent_plasma_forge"))),
            Map.entry(0x23041C2CD2A7311BL, new Display("#423069D993B77269", new ResourceLocation("gtladditions:space_scaling_instrument"))),
            Map.entry(0x40507AA144BC3D21L, new Display("#63D47FFCCD8CE12E", new ResourceLocation("gtceu:space_cosmic_probe_receivers"))),
            Map.entry(0x1051E55CD6BF7E7BL, new Display("#626F62880AFC2843", new ResourceLocation("gtladditions:dimension_focus_infinity_crafting_array"))),
            Map.entry(0x623E80B4D933003FL, new Display("#6E09FE8181B30CD7", new ResourceLocation("gtladditions:heliophase_leyline_crystallizer"))),
            Map.entry(0x576CB57EB6B77F84L, new Display("#25F672CF48091CEC", new ResourceLocation("gtceu:advanced_hyper_reactor"))),
            Map.entry(0x508EE47AA8D412FCL, new Display("#53EB6E99F976AF31", new ResourceLocation("gtceu:circuit_assembly_line"))),
            Map.entry(0x606A554994C6B31DL, new Display("#4850EC4B20555B06", new ResourceLocation("gtladditions:biosphere_iii"))),
            Map.entry(0x5D8BD23AA2113DC2L, new Display("#46C33CC4A1420A10", new ResourceLocation("gtceu:element_copying"))));
    private static final ResourceLocation EBF = new ResourceLocation("gtceu", "electric_blast_furnace");
    private static final ResourceLocation COIL = new ResourceLocation("gtceu", "cupronickel_coil_block");
    private static final Direction[] SIDES = Direction.values();
    private static final int MAX_VERTICES = 262_144;
    private static final int MAX_BLOCKS = 262_144;
    private static final int DENSE_LIMIT = 196_608;
    private static final LinkedHashMap<ResourceLocation, Mesh> CACHE = new LinkedHashMap<>(8, .75f, true);
    private static final float SWING = .16f;
    private static final Mesh UNAVAILABLE = new Mesh(null, 0, 0, 0, 0, 0, 0);
    private static int vertices;
    private static Bake pending;
    // One scratch allocation for all chapters. Only the render thread owns the one in-flight bake.
    private static final BufferBuilder SCRATCH = new BufferBuilder(96 * 1024);

    private QuestMachinePreview() {}

    private static void discardPending() {
        pending = null;
        if (SCRATCH.building()) {
            var data = SCRATCH.endOrDiscardIfEmpty();
            if (data != null) data.release();
        }
    }

    @SubscribeEvent
    public static void registerReload(RegisterClientReloadListenersEvent event) {
        event.registerReloadListener((ResourceManagerReloadListener) resources -> {
            discardPending();
            CACHE.values().forEach(Mesh::close);
            CACHE.clear();
            vertices = 0;
        });
    }

    @Mod.EventBusSubscriber(modid = GTLEnhancedcore.MOD_ID, value = Dist.CLIENT)
    public static final class Cleanup {
        @SubscribeEvent
        public static void onClose(ScreenEvent.Closing event) {
            discardPending();
        }
    }

    private record Mesh(VertexBuffer buffer, int count, float yaw, float pitch, float scale, float cx, float cy) {
        void close() {
            if (buffer != null) buffer.close();
        }

        void draw(GuiGraphics gui, int x, int y, int width, int height) {
            gui.flush();
            float angle = yaw + SWING * (float) Math.sin(Util.getMillis() * .00055);
            Matrix4f matrix = new Matrix4f(RenderSystem.getModelViewMatrix()).mul(gui.pose().last().pose())
                    .translate(x + width * .5f, y + height * .5f, .55f)
                    .scale(width * scale, -height * scale, .76f * scale)
                    .translate(-cx, -cy, 0).rotateX(pitch).rotateY(angle);
            var type = RenderType.entityCutoutNoCull(TextureAtlas.LOCATION_BLOCKS);
            type.setupRenderState();
            try {
                buffer.bind();
                buffer.drawWithShader(matrix, RenderSystem.getProjectionMatrix(), RenderSystem.getShader());
            } finally {
                VertexBuffer.unbind();
                type.clearRenderState();
            }
        }
    }

    public static boolean draw(long chapter, String click, GuiGraphics gui, int x, int y, int width, int height) {
        var display = DISPLAYS.get(chapter);
        if (display == null || !display.link.equals(click)) return false;
        var mc = Minecraft.getInstance();
        if (mc.level == null) return false;
        var id = display.machine;
        if (pending != null && !pending.id.equals(id)) discardPending();
        var pose = gui.pose().last().pose();
        float cx = x + width * .5f, cy = y + height * .5f;
        float px = pose.m00() * cx + pose.m10() * cy + pose.m30();
        float py = pose.m01() * cx + pose.m11() * cy + pose.m31();
        float rx = (Math.abs(pose.m00() * width) + Math.abs(pose.m10() * height)) * .5f;
        float ry = (Math.abs(pose.m01() * width) + Math.abs(pose.m11() * height)) * .5f;
        if (px + rx < 0 || py + ry < 0 || px - rx > gui.guiWidth() || py - ry > gui.guiHeight()) return true;
        Mesh mesh = CACHE.get(id);
        if (mesh == null) {
            try {
                long deadline = System.nanoTime() + 1_500_000L;
                if (pending == null) pending = new Bake(id);
                if (!pending.advance(mc, deadline)) return true;
                mesh = pending.upload();
                GTLEnhancedcore.LOGGER.debug("Quest preview {} cached {} vertices in {} frames, {} occluded blocks of {}, indexed={}, compact={}",
                        id, mesh.count, pending.frames, pending.occluded, pending.positions.size(),
                        pending.page.source() == null, pending.compact);
            } catch (RuntimeException ex) {
                GTLEnhancedcore.LOGGER.warn("Quest preview {} unavailable until resource reload", id, ex);
                mesh = UNAVAILABLE;
            } finally {
                if (mesh != null) discardPending();
            }
            CACHE.put(id, mesh);
            vertices += mesh.count;
            var entries = CACHE.values().iterator();
            while (vertices > MAX_VERTICES || CACHE.size() > 6) {
                Mesh oldest = entries.next();
                vertices -= oldest.count;
                entries.remove();
                oldest.close();
            }
        }
        if (mesh == UNAVAILABLE) return false;
        mesh.draw(gui, x, y, width, height);
        return true;
    }

    private static PreviewGeometry.Page preview(MultiblockMachineDefinition machine, ResourceLocation id) {
        // Take a read-only page from the same generation as JEI. Most of a megastructure is
        // air and a single run can span whole empty layers. LV still needs its specific coil.
        if (!id.equals(EBF)) {
            var pages = PreviewGeometry.lookup(machine);
            if (pages != null && !pages.isEmpty()) return pages.getFirst();
        }
        var shapes = machine.getMatchingShapes();
        if (shapes.isEmpty()) throw new IllegalStateException("No GT preview shape");
        if (id.equals(EBF)) {
            Block coil = ForgeRegistries.BLOCKS.getValue(COIL);
            for (var shape : shapes) {
                for (var column : shape.getBlocks()) for (var row : column) for (var cell : row) {
                    if (cell != null && cell.getBlockState().is(coil)) return PreviewGeometry.Page.nativePage(shape);
                }
            }
        }
        return PreviewGeometry.Page.nativePage(shapes.getFirst());
    }

    // LDLib and Forge model callbacks are render-thread only. Slice both filling and meshing by time.
    private static final class Bake {
        private final ResourceLocation id;
        private final PreviewGeometry.Page page;
        private final Block controller;
        // A proxy level would read the player's world instead of the preview's own block entities.
        private final TrackedDummyWorld world = new TrackedDummyWorld();
        private final IdentityHashMap<BlockState, BlockInfo> plain = new IdentityHashMap<>();
        private final ArrayList<BlockPos> positions = new ArrayList<>();
        private final RandomSource random = RandomSource.create(42);
        private final boolean[] visible = new boolean[SIDES.length];
        private final WaterSurface water = new WaterSurface();
        private final int w, h, d;
        private final boolean multiblock;
        private BlockPos controllerPos;
        private final ArrayList<BlockPos> machines = new ArrayList<>();
        private final ArrayList<BlockPos> parts = new ArrayList<>();
        private final float pitch;
        private final float sinPitch, cosPitch;
        private float sinYaw, cosYaw;
        private byte[] cover;
        private int marked, scanned, occluded;
        private float minX = Float.POSITIVE_INFINITY, minY = Float.POSITIVE_INFINITY;
        private float maxX = Float.NEGATIVE_INFINITY, maxY = Float.NEGATIVE_INFINITY;
        private int nextMachine;
        private SightLines sight;
        private boolean linked, compact;
        private int cursor, run, nextBlock, count, frames;
        private float yaw = (float) Math.PI;

        Bake(ResourceLocation id) {
            this.id = id;
            var definition = GTRegistries.MACHINES.get(id);
            if (definition == null) throw new IllegalArgumentException("Missing machine " + id);
            controller = definition.getBlock();
            if (definition instanceof MultiblockMachineDefinition multi) {
                multiblock = true;
                page = preview(multi, id);
            } else {
                // Let place() create the private block entity, just like a real controller cell.
                multiblock = false;
                var block = new BlockInfo(controller.defaultBlockState(), false);
                page = new PreviewGeometry.Page(new BlockInfo[][][] {{{block}}}, 1, 1, null, null, 1);
            }
            var cells = page.source();
            h = cells == null ? page.height() : cells[0].length;
            d = cells == null ? page.depth() : cells[0][0].length;
            w = cells == null ? (int) ((page.runs().get(page.runs().size() - 1) >>> 32) / h / d) : cells.length;
            // Bound the projection footprint and cursor arithmetic separately from real block count.
            if (w <= 0 || h <= 0 || d <= 0 || Math.max(w, Math.max(h, d)) > 1024 || page.visible() > MAX_BLOCKS)
                throw new IllegalStateException("Invalid preview dimensions or block count");
            float ratio = (float) h / Math.max(w, d);
            // Look down into the ore plant's open tanks, keep tall towers near eye level.
            pitch = id.getPath().equals("basic_ore_processing_plant") ? .70f
                    : .36f + Math.clamp(.66f - ratio, 0f, .5f) * .48f;
            sinPitch = (float) Math.sin(pitch);
            cosPitch = (float) Math.cos(pitch);
            SCRATCH.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.NEW_ENTITY);
        }

        private void place(int index, BlockState state) {
            if (positions.size() >= MAX_BLOCKS) throw new IllegalStateException("Too many preview blocks");
            var pos = new BlockPos(index / (h * d), index / d % h, index % d);
            if (state.is(controller)) {
                controllerPos = pos;
                var facing = state.getOptionalValue(BlockStateProperties.HORIZONTAL_FACING)
                        .or(() -> state.getOptionalValue(BlockStateProperties.FACING)).orElse(Direction.NORTH);
                yaw = (float) Math.atan2(-facing.getStepX(), facing.getStepZ());
            } else if (state.getBlock() instanceof IMachineBlock) {
                machines.add(pos);
            }
            // Only share immutable, entity-free states within this dummy level. GT's preview
            // instances and the player's controller must never receive the preview links.
            world.addBlock(pos, state.hasBlockEntity() ? new BlockInfo(state, true)
                    : plain.computeIfAbsent(state, s -> new BlockInfo(s, false)));
            positions.add(pos);
        }

        private boolean populate(long deadline) {
            var cells = page.source();
            if (cells != null) {
                while (cursor < w * h * d) {
                    var info = cells[cursor / (h * d)][cursor / d % h][cursor % d];
                    if (info != null && !info.getBlockState().isAir()) place(cursor, info.getBlockState());
                    if (++cursor % 128 == 0 && System.nanoTime() >= deadline) return false;
                }
            } else while (run < page.runs().size()) {
                long entry = page.runs().get(run);
                int end = (int) (entry >>> 32);
                var info = page.palette()[(int) entry];
                if (info != null && !info.getBlockState().isAir()) {
                    while (cursor < end) {
                        place(cursor++, info.getBlockState());
                        if (cursor % 64 == 0 && System.nanoTime() >= deadline) return false;
                    }
                }
                cursor = end;
                if (++run % 64 == 0 && System.nanoTime() >= deadline) return false;
            }
            return true;
        }

        boolean advance(Minecraft mc, long deadline) {
            frames++;
            if (!linked) {
                if (!populate(deadline)) return false;
                if (multiblock && !linkParts(deadline)) return false;
                float angle = d > w * 1.5f ? 1.05f : w > d * 1.5f ? .43f : .59f;
                yaw -= angle;
                sinYaw = (float) Math.sin(yaw);
                cosYaw = (float) Math.cos(yaw);
                // A small yaw oscillation never leaves this quadrant. Keep all non-cullable quads.
                for (var side : SIDES) {
                    visible[side.ordinal()] = side == Direction.UP
                            || side.getStepZ() * cosYaw - side.getStepX() * sinYaw > 0;
                }
                if (positions.size() >= 20_480 || w * h * d > DENSE_LIMIT) sight = new SightLines();
                else if (positions.size() >= 2048) cover = new byte[w * h * d];
                linked = true;
            }
            if (cover != null && !markHidden(deadline)) return false;
            if (sight != null && !sight.trace(deadline)) return false;
            while (nextBlock < positions.size()) {
                BlockPos pos = positions.get(nextBlock);
                int mask = sight == null ? -1 : sight.mask(nextBlock);
                if (mask == 0 || (cover != null && cover[(pos.getX() * h + pos.getY()) * d + pos.getZ()] == 2))
                    occluded++;
                else addBlock(mc, pos, mask);
                if (++nextBlock % 8 == 0 && System.nanoTime() >= deadline) return false;
            }
            return true;
        }

        // The whole swing stays in one octant. A ray to the viewer must exit through one
        // of three faces. Only skip a cell if ALL three paths already end in opaque blocks.
        // 0 = open, 1 = solid, 2 = hidden. The map lives for a single bake, never in the LRU.
        private boolean markHidden(long deadline) {
            while (marked < positions.size()) {
                var pos = positions.get(marked++);
                var state = world.renderedBlocks.get(pos).getBlockState();
                if (state.canOcclude() && state.isSolidRender(world, pos))
                    cover[(pos.getX() * h + pos.getY()) * d + pos.getZ()] = 1;
                if (marked % 128 == 0 && System.nanoTime() >= deadline) return false;
            }
            int sx = sinYaw > 0 ? 1 : -1;
            int sz = cosYaw < 0 ? 1 : -1;
            int plane = h * d;
            while (scanned < cover.length) {
                int i = scanned / plane, y = h - 1 - scanned / d % h, k = scanned % d;
                int x = sx > 0 ? i : w - 1 - i, z = sz > 0 ? k : d - 1 - k;
                int index = (x * h + y) * d + z;
                if (i > 0 && y < h - 1 && k > 0 && cover[index - sx * plane] != 0
                        && cover[index + d] != 0 && cover[index - sz] != 0) {
                    cover[index] = 2;
                }
                if (++scanned % 256 == 0 && System.nanoTime() >= deadline) return false;
            }
            return true;
        }

        // Large open frames have many lines of sight through them. Project parallel rays
        // through the actual occupied cells, from near to far, at both ends of the swing
        // and in between. The union selects whole native faces, never pixels or textures.
        private final class SightLines {
            private static final int SOLID = 64;
            private static final int VIEWS = 7;
            private final int[] heads = new int[w + h + d], next = new int[positions.size()];
            private final byte[] faces = new byte[positions.size()];
            private final boolean flipX = sinYaw < 0, flipZ = cosYaw > 0;
            private final int faceX = 1 << (flipX ? Direction.EAST : Direction.WEST).ordinal();
            private final int faceZ = 1 << (flipZ ? Direction.SOUTH : Direction.NORTH).ordinal();
            // Use the dominant horizontal axis as depth so neither projection slope explodes.
            private final boolean swap = Math.abs(sinYaw) > Math.abs(cosYaw);
            private final int depth = swap ? w : d;
            private final int samples = Math.max(1, Math.min(3, 1024 / Math.max(w + d, h + depth)));
            private final int stride = (w + d + 4) * samples;
            private final byte[] covered = new byte[stride * (h + 2 * depth + 4) * samples];
            private final int[][][] offsets = new int[depth][3][];
            private int indexed, view, bucket, current, faceCount;

            private int x(BlockPos p) { return flipX ? w - 1 - p.getX() : p.getX(); }
            private int z(BlockPos p) { return flipZ ? d - 1 - p.getZ() : p.getZ(); }

            int mask(int i) {
                int visibleFaces = faces[i] & (SOLID - 1);
                // Glass, water and non-cubes do not block rays and keep their original geometry.
                return visibleFaces != 0 && (faces[i] & SOLID) == 0 ? -1 : visibleFaces;
            }

            boolean trace(long deadline) {
                // In the camera octant every step along a ray increases x + y + z.
                // Bucketing by that sum gives front-to-back order without sorting or an air grid.
                while (indexed < positions.size()) {
                    var p = positions.get(indexed);
                    int key = x(p) + h - 1 - p.getY() + z(p);
                    next[indexed] = heads[key];
                    var state = world.renderedBlocks.get(p).getBlockState();
                    if (state.canOcclude() && state.isSolidRender(world, p)) faces[indexed] = SOLID;
                    heads[key] = ++indexed;
                    if (indexed % 128 == 0 && System.nanoTime() >= deadline) return false;
                }
                int work = 0;
                while (view < VIEWS) {
                    if (bucket == 0) prepare(yaw + SWING * (2f * view / (VIEWS - 1) - 1f));
                    while (current != 0 || bucket < heads.length) {
                        if (current == 0) {
                            current = heads[bucket++];
                            continue;
                        }
                        int i = current - 1;
                        current = next[i];
                        var p = positions.get(i);
                        int x = x(p), z = z(p);
                        int base = ((swap ? z : x) + (h - 1 - p.getY()) * stride) * samples;
                        int[][] rays = offsets[swap ? x : z];
                        boolean solid = (faces[i] & SOLID) != 0;
                        if (exposed(base, rays[0], solid)) faces[i] |= swap ? faceZ : faceX;
                        if (exposed(base, rays[1], solid)) faces[i] |= 1 << Direction.UP.ordinal();
                        if (exposed(base, rays[2], solid)) faces[i] |= swap ? faceX : faceZ;
                        if (view == VIEWS - 1) {
                            int mask = mask(i);
                            faceCount += mask == -1 ? 3 : Integer.bitCount(mask);
                        }
                        if (++work % 128 == 0 && System.nanoTime() >= deadline) return false;
                    }
                    view++;
                    bucket = 0;
                }
                // LDLib connected textures subdivide a single face into four quads.
                compact = faceCount > MAX_VERTICES / (4 * 4);
                return true;
            }

            private boolean exposed(int base, int[] rays, boolean solid) {
                boolean hit = false;
                for (int offset : rays) {
                    int index = base + offset;
                    if (covered[index] == view + 1) continue;
                    hit = true;
                    if (solid) covered[index] = (byte) (view + 1);
                    else break;
                }
                return hit;
            }

            // Shear onto the front plane. At a given depth all unit cubes have the same
            // three projected faces translated by whole sample rows/columns.
            private void prepare(float angle) {
                double sx = Math.abs(Math.sin(angle)), sz = Math.abs(Math.cos(angle));
                double a = swap ? sz / sx : sx / sz;
                double b = Math.tan(pitch) / (swap ? sx : sz);
                for (int k = 0; k < depth; k++) {
                    double u = (depth - k) * samples * a + .37;
                    double v = (depth - k) * samples * b + .59;
                    int left = (int) u, top = (int) v;
                    int[] side = offsets[k][0] = new int[(left - (int) (u - samples * a)) * samples];
                    int[] roof = offsets[k][1] = new int[(top - (int) (v - samples * b)) * samples];
                    int[] front = offsets[k][2] = new int[samples * samples];
                    for (int i = 0; i < side.length; i++) {
                        int col = left - i / samples;
                        side[i] = col + ((int) (v - (u - col) * b / a) + 1 + i % samples) * stride;
                    }
                    for (int i = 0; i < roof.length; i++) {
                        int row = top - i / samples;
                        roof[i] = (int) (u - (v - row) * a / b) + 1 + i % samples + row * stride;
                    }
                    for (int i = 0; i < front.length; i++)
                        front[i] = left + 1 + i % samples + (top + 1 + i / samples) * stride;
                }
            }
        }

        // Some models supply cube faces as unculled quads. Never drop inset ports or
        // cross-shaped details just because the nominal normal points away.
        private static boolean boundaryFace(BakedQuad quad) {
            var side = quad.getDirection();
            int axis = side.getAxis().choose(0, 1, 2);
            float edge = side.getAxisDirection() == Direction.AxisDirection.POSITIVE ? 1 : 0;
            int[] data = quad.getVertices();
            for (int i = 0; i < 4; i++)
                if (Float.intBitsToFloat(data[i * (data.length / 4) + axis]) != edge) return false;
            return true;
        }

        // Reproduce GT's client view before the first model query, including neighbor appearance
        // lookups. Calling onStructureFormed/addedToController here would also run machine logic.
        private boolean linkParts(long deadline) {
            if (controllerPos == null || !(MetaMachine.getMachine(world, controllerPos)
                    instanceof MultiblockControllerMachine host) || host.getLevel() != world) {
                throw new IllegalStateException("Missing local preview controller");
            }
            while (nextMachine < machines.size()) {
                var pos = machines.get(nextMachine++);
                if (MetaMachine.getMachine(world, pos) instanceof IMultiPart part
                        && part instanceof MultiblockPartControllerPositionsAccessor link
                        && part.self().getLevel() == world && host.shouldAddPartToController(part)) {
                    link.enhancedcore$getControllerPositions().add(controllerPos);
                    parts.add(pos);
                }
                if (System.nanoTime() >= deadline) return false;
            }
            var replica = (QuestPreviewControllerAccessor) host;
            replica.enhancedcore$setPreviewParts(parts.toArray(BlockPos[]::new));
            replica.enhancedcore$setPreviewFormed(true);
            GTLEnhancedcore.LOGGER.debug("Quest preview {} formed={} linked={} candidates={}",
                    id, host.isFormed(), parts.size(), machines.size());
            return true;
        }

        private void addBlock(Minecraft mc, BlockPos pos, int mask) {
            var state = world.renderedBlocks.get(pos).getBlockState();
            if (state.is(Blocks.WATER)) {
                // The ore washer has exposed tanks. Do not tessellate thousands of enclosed
                // source blocks in the biosphere, or ask the baked-model path for a liquid.
                for (Direction side : SIDES) {
                    if (visible[side.ordinal()] && world.getBlockState(pos.relative(side)).isAir()) {
                        water.at(pos);
                        mc.getBlockRenderer().renderLiquid(pos, world, water, state, state.getFluidState());
                        break;
                    }
                }
                return;
            }
            var model = mc.getBlockRenderer().getBlockModel(state);
            long seed = state.getSeed(pos);
            // A pack or ADD can wrap the connected model. The position-independent
            // query goes through those wrappers to the current atlas' unsplit quads.
            if (compact && !state.hasBlockEntity() && !(state.getBlock() instanceof IMachineBlock)) {
                emit(mc, pos, state, model, null, null, seed, mask);
                return;
            }
            var data = model.getModelData(world, pos, state, ModelData.EMPTY);
            random.setSeed(seed);
            for (var layer : model.getRenderTypes(state, random, data))
                emit(mc, pos, state, model, data, layer, seed, mask);
        }

        private void emit(Minecraft mc, BlockPos pos, BlockState state, BakedModel model,
                          ModelData data, RenderType layer, long seed, int mask) {
            for (int i = 0; i <= SIDES.length; i++) {
                Direction side = i == SIDES.length ? null : SIDES[i];
                if (side != null && (!visible[i] || (mask & 1 << i) == 0 ||
                        !Block.shouldRenderFace(state, world, pos, side, pos.relative(side)))) continue;
                random.setSeed(seed);
                var quads = data == null ? model.getQuads(state, side, random)
                        : model.getQuads(state, side, random, data, layer);
                for (var quad : quads) {
                    if (side == null && mask != -1 && (mask & 1 << quad.getDirection().ordinal()) == 0
                            && boundaryFace(quad)) continue;
                    int tint = quad.isTinted() ? mc.getBlockColors().getColor(state, world, pos, quad.getTintIndex()) : -1;
                    float light = mc.level.getShade(quad.getDirection(), quad.isShade());
                    append(quad, tint, light, pos.getX() - w*.5f, pos.getY() - h*.5f, pos.getZ() - d*.5f);
                }
            }
        }

        // Vanilla liquid vertices use section-local coordinates and the BLOCK vertex format.
        // Keep its water level, biome tint and pack UVs, then emit into the same static buffer.
        private final class WaterSurface implements VertexConsumer {
            private float ox, oy, oz, px, py, pz, u, v;
            private int r, g, b;

            void at(BlockPos pos) {
                ox = (pos.getX() & ~15) - w * .5f;
                oy = (pos.getY() & ~15) - h * .5f;
                oz = (pos.getZ() & ~15) - d * .5f;
            }

            @Override public VertexConsumer vertex(double x, double y, double z) {
                px = ox + (float) x;
                py = oy + (float) y;
                pz = oz + (float) z;
                return this;
            }
            @Override public VertexConsumer color(int red, int green, int blue, int alpha) {
                r = red;
                g = green;
                b = blue;
                return this;
            }
            @Override public VertexConsumer uv(float x, float y) { u = x; v = y; return this; }
            @Override public VertexConsumer uv2(int x, int y) { return this; }
            @Override public VertexConsumer overlayCoords(int x, int y) { return this; }
            @Override public VertexConsumer normal(float x, float y, float z) { return this; }
            @Override public void defaultColor(int r, int g, int b, int a) { color(r, g, b, a); }
            @Override public void unsetDefaultColor() { r = g = b = 255; }
            @Override public void endVertex() {
                if (++count > MAX_VERTICES) throw new IllegalStateException("Too many preview vertices");
                measure(px, py, pz);
                SCRATCH.vertex(px, py, pz).color(r, g, b, 255).uv(u, v)
                        .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(LightTexture.FULL_BRIGHT)
                        .normal(0, 1, 0).endVertex();
            }
        }

        private void append(BakedQuad quad, int tint, float light, float x, float y, float z) {
            if ((count += 4) > MAX_VERTICES) throw new IllegalStateException("Too many preview vertices");
            int[] data = quad.getVertices();
            float factor = light / 255f;
            for (int i = 0; i < 4; i++) {
                int v = i * (data.length / 4);
                int color = data[v + 3];
                float px = x + Float.intBitsToFloat(data[v]);
                float py = y + Float.intBitsToFloat(data[v+1]);
                float pz = z + Float.intBitsToFloat(data[v+2]);
                measure(px, py, pz);
                SCRATCH.vertex(px, py, pz)
                        .color(Math.round((color & 255) * (tint >> 16 & 255) * factor),
                                Math.round((color >> 8 & 255) * (tint >> 8 & 255) * factor),
                                Math.round((color >> 16 & 255) * (tint & 255) * factor), 255)
                        .uv(Float.intBitsToFloat(data[v+4]), Float.intBitsToFloat(data[v+5]))
                        .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(LightTexture.FULL_BRIGHT)
                        .normal(0, 1, 0).endVertex();
            }
        }

        // Fit the actual emitted geometry, not the empty corners of a pattern. Use the center
        // and both ends of the swing once, so cached models never pulse or recenter per frame.
        private static final float SIN = (float) Math.sin(SWING), COS = (float) Math.cos(SWING);

        private void measure(float x, float y, float z) {
            float u = cosYaw * x + sinYaw * z, v = cosYaw * z - sinYaw * x;
            float du = Math.abs(SIN * v), dv = Math.abs(SIN * u) * sinPitch;
            minX = Math.min(minX, Math.min(u, COS * u - du));
            maxX = Math.max(maxX, Math.max(u, COS * u + du));
            float vertical = cosPitch * y, tilt = sinPitch * v;
            minY = Math.min(minY, vertical - Math.max(tilt, COS * tilt + dv));
            maxY = Math.max(maxY, vertical - Math.min(tilt, COS * tilt - dv));
        }

        Mesh upload() {
            if (count == 0) throw new IllegalStateException("Empty preview");
            float scale = .94f / Math.max(maxX - minX, maxY - minY);
            var buffer = new VertexBuffer(VertexBuffer.Usage.STATIC);
            try {
                buffer.bind();
                buffer.upload(SCRATCH.end());
                return new Mesh(buffer, count, yaw, pitch, scale, (minX + maxX) * .5f, (minY + maxY) * .5f);
            } catch (RuntimeException failure) {
                buffer.close();
                throw failure;
            } finally {
                VertexBuffer.unbind();
            }
        }
    }
}
