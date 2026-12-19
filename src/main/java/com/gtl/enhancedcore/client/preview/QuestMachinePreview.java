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
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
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
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;

/** One native GT shape per quest canvas. Only the current atlas mesh survives a bake. */
@Mod.EventBusSubscriber(modid = GTLEnhancedcore.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class QuestMachinePreview {
    private record Display(String link, ResourceLocation machine) {}
    // Only these links may request geometry. Never resolve arbitrary machines supplied by a quest file.
    private static final Map<Long, Display> DISPLAYS = Map.ofEntries(
            Map.entry(0x788FB2D4EABACF18L, new Display("#5CE50DDC960340D8", new ResourceLocation("gtceu:primitive_blast_furnace"))),
            Map.entry(0x396EC5E3BC3FE314L, new Display("#19A588E594BEF4E9", new ResourceLocation("gtl_enhancedcore:industrial_steam_platform"))),
            Map.entry(0x60BA9706123A0538L, new Display("#07D0D7005DA4F446", new ResourceLocation("gtceu:electric_blast_furnace"))),
            Map.entry(0x5BE61467767CD2D5L, new Display("#24472A24B4F47B93", new ResourceLocation("gtl_enhancedcore:basic_ore_processing_plant"))),
            Map.entry(0x65B7D8575F62632FL, new Display("#0752A7F2C67CDF76", new ResourceLocation("gtceu:desulfurizer"))),
            Map.entry(0x101C3C3848E97273L, new Display("#57079E571BBB7F1D", new ResourceLocation("gtl_enhancedcore:platinum_refining_matrix"))),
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
                GTLEnhancedcore.LOGGER.debug("Quest preview {} cached {} vertices in {} frames, {} occluded blocks",
                        id, mesh.count, pending.frames, pending.occluded);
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

    private static BlockInfo[][][] preview(MultiblockMachineDefinition machine, ResourceLocation id) {
        var shapes = machine.getMatchingShapes();
        if (shapes.isEmpty()) throw new IllegalStateException("No GT preview shape");
        if (id.equals(EBF)) {
            Block coil = ForgeRegistries.BLOCKS.getValue(COIL);
            for (var shape : shapes) {
                for (var column : shape.getBlocks()) for (var row : column) for (var cell : row) {
                    if (cell != null && cell.getBlockState().is(coil)) return shape.getBlocks();
                }
            }
        }
        return shapes.get(0).getBlocks();
    }

    // LDLib and Forge model callbacks are render-thread only. Slice both filling and meshing by time.
    private static final class Bake {
        private final ResourceLocation id;
        private final BlockInfo[][][] cells;
        private final Block controller;
        // A proxy level would read the player's world instead of the preview's own block entities.
        private final TrackedDummyWorld world = new TrackedDummyWorld();
        private final RandomSource random = RandomSource.create(42);
        private final boolean[] visible = new boolean[SIDES.length];
        private final WaterSurface water = new WaterSurface();
        private final int w, h, d;
        private BlockPos controllerPos;
        private final ArrayList<BlockPos> machines = new ArrayList<>();
        private final ArrayList<BlockPos> parts = new ArrayList<>();
        private final float pitch;
        private final float sinPitch, cosPitch;
        private float sinYaw, cosYaw;
        private byte[] cover;
        private int scanned, occluded;
        private final BlockPos.MutableBlockPos probe = new BlockPos.MutableBlockPos();
        private float minX = Float.POSITIVE_INFINITY, minY = Float.POSITIVE_INFINITY;
        private float maxX = Float.NEGATIVE_INFINITY, maxY = Float.NEGATIVE_INFINITY;
        private int nextMachine;
        private Iterator<BlockPos> positions;
        private int cursor, count, frames;
        private float yaw = (float) Math.PI;

        Bake(ResourceLocation id) {
            this.id = id;
            if (!(GTRegistries.MACHINES.get(id) instanceof MultiblockMachineDefinition definition))
                throw new IllegalArgumentException("Missing multiblock " + id);
            controller = definition.getBlock();
            cells = preview(definition, id);
            w = cells.length;
            h = cells[0].length;
            d = cells[0][0].length;
            // Sparse blueprints can have wide footprints. Bound the scanned volume independently
            // of the GPU vertex ceiling and keep both passes incremental.
            if ((long) w * h * d > 196_608) throw new IllegalStateException("Oversized preview");
            float ratio = (float) h / Math.max(w, d);
            // Look down into the ore plant's open tanks, keep tall towers near eye level.
            pitch = id.getPath().equals("basic_ore_processing_plant") ? .70f
                    : .36f + Math.clamp(.66f - ratio, 0f, .5f) * .48f;
            sinPitch = (float) Math.sin(pitch);
            cosPitch = (float) Math.cos(pitch);
            SCRATCH.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.NEW_ENTITY);
        }

        boolean advance(Minecraft mc, long deadline) {
            frames++;
            while (cursor < w * h * d) {
                int x = cursor / (h*d), y = cursor/d % h, z = cursor % d;
                var info = cells[x][y][z];
                if (info != null && !info.getBlockState().isAir()) {
                    var state = info.getBlockState();
                    var pos = new BlockPos(x, y, z);
                    if (state.is(controller)) {
                        controllerPos = pos;
                        var facing = state.getOptionalValue(BlockStateProperties.HORIZONTAL_FACING)
                                .or(() -> state.getOptionalValue(BlockStateProperties.FACING)).orElse(Direction.NORTH);
                        yaw = (float) Math.atan2(-facing.getStepX(), facing.getStepZ());
                    } else if (state.getBlock() instanceof IMachineBlock) {
                        machines.add(pos);
                    }
                    // Never mutate the BlockInfo or entities shared by JEI's GT preview.
                    world.addBlock(pos, new BlockInfo(state, state.hasBlockEntity()));
                }
                if (++cursor % 128 == 0 && System.nanoTime() >= deadline) return false;
            }
            if (positions == null) {
                if (!linkParts(deadline)) return false;
                float angle = d > w * 1.5f ? 1.05f : w > d * 1.5f ? .43f : .59f;
                yaw -= angle;
                sinYaw = (float) Math.sin(yaw);
                cosYaw = (float) Math.cos(yaw);
                // A small yaw oscillation never leaves this quadrant. Keep all non-cullable quads.
                for (var side : SIDES) {
                    visible[side.ordinal()] = side == Direction.UP
                            || side.getStepZ() * cosYaw - side.getStepX() * sinYaw > 0;
                }
                if (world.renderedBlocks.size() >= 2048) cover = new byte[w * h * d];
                positions = world.renderedBlocks.keySet().iterator();
            }
            if (cover != null && !markHidden(deadline)) return false;
            int budget = 0;
            while (positions.hasNext()) {
                BlockPos pos = positions.next();
                if (cover == null || cover[(pos.getX() * h + pos.getY()) * d + pos.getZ()] != 2)
                    addBlock(mc, pos);
                if (++budget % 8 == 0 && System.nanoTime() >= deadline) return false;
            }
            return true;
        }

        // The whole swing stays in one octant. A ray to the viewer must exit through one
        // of three faces. Only skip a cell if ALL three paths already end in opaque blocks.
        // 0 = open, 1 = solid, 2 = hidden. The map lives for a single bake, never in the LRU.
        private boolean markHidden(long deadline) {
            int sx = sinYaw > 0 ? 1 : -1;
            int sz = cosYaw < 0 ? 1 : -1;
            int plane = h * d;
            while (scanned < cover.length) {
                int i = scanned / plane, y = h - 1 - scanned / d % h, k = scanned % d;
                int x = sx > 0 ? i : w - 1 - i, z = sz > 0 ? k : d - 1 - k;
                int index = (x * h + y) * d + z;
                var info = cells[x][y][z];
                if (i > 0 && y < h - 1 && k > 0 && cover[index - sx * plane] != 0
                        && cover[index + d] != 0 && cover[index - sz] != 0) {
                    cover[index] = 2;
                    if (info != null && !info.getBlockState().isAir()) occluded++;
                } else if (info != null && info.getBlockState().canOcclude()
                        && info.getBlockState().isSolidRender(world, probe.set(x, y, z))) {
                    cover[index] = 1;
                }
                if (++scanned % 256 == 0 && System.nanoTime() >= deadline) return false;
            }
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

        private void addBlock(Minecraft mc, BlockPos pos) {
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
            var data = model.getModelData(world, pos, state, ModelData.EMPTY);
            long seed = state.getSeed(pos);
            random.setSeed(seed);
            for (var layer : model.getRenderTypes(state, random, data)) {
                for (int i = 0; i <= SIDES.length; i++) {
                    Direction side = i == SIDES.length ? null : SIDES[i];
                    if (side != null && (!visible[i] ||
                            !Block.shouldRenderFace(state, world, pos, side, pos.relative(side)))) continue;
                    random.setSeed(seed);
                    for (var quad : model.getQuads(state, side, random, data, layer)) {
                        int tint = quad.isTinted() ? mc.getBlockColors().getColor(state, world, pos, quad.getTintIndex()) : -1;
                        float light = mc.level.getShade(quad.getDirection(), quad.isShade());
                        append(quad, tint, light, pos.getX() - w*.5f, pos.getY() - h*.5f, pos.getZ() - d*.5f);
                    }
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
