package com.gtl.enhancedcore.common.world.plot;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Finite modern garden campus. Geometry, preview and generation share this single plan. */
public final class PlannedCampus {
    public static final String CATALOG = "/data/gtl_enhancedcore/worldgen/planned_campus_machines.json";
    private static final String FROZEN_LAYOUT = "campus_woodland_layout.json.gz";
    static final String FROZEN_LAYOUT_RESOURCE = "/data/gtl_enhancedcore/worldgen/" + FROZEN_LAYOUT;
    private static final String WHITE = "minecraft:white_concrete", PALE = "minecraft:light_gray_concrete";
    private static final String GRAY = "minecraft:gray_concrete", BLACK = "minecraft:black_concrete";
    private static final String GREEN = "minecraft:grass_block", YELLOW = "minecraft:yellow_concrete";
    private static final String CYAN = "minecraft:cyan_concrete", WATER = "minecraft:water";
    private static final String LIGHT = "minecraft:sea_lantern", WOOD = "minecraft:oak_log", LEAF = "minecraft:oak_leaves[persistent=true]";
    private static final String QUARTZ = "minecraft:smooth_quartz", SLAB = "minecraft:smooth_quartz_slab";
    private static final String STONE = "minecraft:polished_andesite", WALL = "minecraft:stone_brick_wall[up=true]";
    private static final String STONE_SLAB = "minecraft:polished_andesite_slab";
    private static final String HEDGE = "minecraft:azalea_leaves[persistent=true]", FLOWER = "minecraft:flowering_azalea_leaves[persistent=true]";
    private static final String WARM = "minecraft:terracotta";
    private static final int TILE = 64;
    private static final Bounds AE_BOUNDS = new Bounds(-80, -80, 79, 79);
    private static final List<Garden> AE_GARDENS = List.of(new Garden(-164, -48), new Garden(164, -48),
            new Garden(-164, 48), new Garden(164, 48));
    private static final Set<String> MATERIALS;
    static {
        Set<String> palette = new LinkedHashSet<>(List.of(WHITE, PALE, GRAY, BLACK, GREEN, YELLOW, CYAN,
                WATER, LIGHT, WOOD, LEAF, QUARTZ, SLAB, WARM, STONE, WALL, STONE_SLAB, HEDGE, FLOWER));
        for (String facing : List.of("north", "south", "east", "west"))
            palette.add("minecraft:quartz_stairs[facing=" + facing + "]");
        palette.add("minecraft:polished_andesite_slab[type=top]");
        palette.addAll(CampusLandscape.materials());
        MATERIALS = Set.copyOf(palette);
    }

    public record Bounds(int minX, int minZ, int maxX, int maxZ) {
        public int width() { return maxX - minX + 1; }
        public int depth() { return maxZ - minZ + 1; }
        public boolean contains(int x, int z) { return x >= minX && x <= maxX && z >= minZ && z <= maxZ; }
    }
    /** North-facing reservation envelope, including upgrade or full-module capacity where selected. */
    public record Plot(String id, String stage, int x, int z, int width, int height, int depth,
                       int controllerX, int controllerY, int controllerZ, String patternResource, int slotIndex, String theme,
                       String displayNameKey) {
        public Plot(String id, String stage, int x, int z, int width, int height, int depth,
                    int controllerX, int controllerY, int controllerZ, String patternResource, int slotIndex, String theme) {
            this(id, stage, x, z, width, height, depth, controllerX, controllerY, controllerZ,
                    patternResource, slotIndex, theme, "");
        }
        public int maxX() { return x + width - 1; }
        public int maxZ() { return z + depth - 1; }
        public int signX() { return x + width / 2; }
        public int signZ() { return z - 3; }
        public int baseY() { return 1; }
        public boolean contains(int px, int pz) { return px >= x && px <= maxX() && pz >= z && pz <= maxZ(); }
        public Bounds bounds() { return new Bounds(x, z, maxX(), maxZ()); }
    }
    public record Workshop(String stage, int x, int z, int width, int depth) {
        public boolean contains(int px, int pz) { return px >= x && px < x + width && pz >= z && pz < z + depth; }
    }
    public record District(String stage, int minZ, int maxZ) {}
    private record Machine(String id, String stage, int tier, int width, int height, int depth,
                           int cx, int cy, int cz, String pattern, int slotIndex, String theme, String displayNameKey) {}
    private record Placement(Machine machine, Bounds court) {}
    private record Candidate(Bounds court, Bounds free, int radius, int taxi, int slack, int waste) {}
    private record Connection(Street street, int length, int orientation, int edge, int target) {}
    private record Packing(List<Placement> placements, List<Street> streets, List<Bounds> residuals, List<Bounds> greenways, int halfWidth, int halfDepth) {}
    private record Street(boolean vertical, int axis, int start, int end, int halfWidth, boolean centered) {
        Street(boolean vertical, int axis, int start, int end, int halfWidth) {
            this(vertical, axis, start, end, halfWidth, false);
        }
        int perpendicular(int x, int z) { return vertical ? x : z; }
        int along(int x, int z) { return vertical ? z : x; }
        int distance(int x, int z) {
            int offset = perpendicular(x, z) - axis;
            return centered ? Math.abs(offset) : fold(offset);
        }
        boolean contains(int x, int z) { int along = along(x, z); return along >= start && along <= end && distance(x, z) < halfWidth; }
    }
    private record Tree(int x, int z) {}
    private record Lamp(int x, int z, boolean vertical, int inward) {}
    /** A whole reserved public garden, never a clipped tree or an isolated patch in a lawn. */
    private record Landscape(Bounds bounds, int variant) {
        boolean vertical() { return bounds.depth() >= bounds.width(); }
        int halfWidth() { return (Math.min(bounds.width(), bounds.depth()) - 1) / 2; }
        int halfLength() { return (Math.max(bounds.width(), bounds.depth()) - 1) / 2; }
        int across(int x, int z) { return (vertical() ? x - bounds.minX : z - bounds.minZ) - halfWidth(); }
        int along(int x, int z) { return (vertical() ? z - bounds.minZ : x - bounds.minX) - halfLength(); }
        boolean contains(int x, int z) { return bounds.contains(x, z); }
        boolean park() { return halfWidth() >= CampusLandscape.parkMinHalfExtent() && halfLength() >= CampusLandscape.parkMinHalfExtent(); }
        boolean court() { return halfWidth() >= 12 && halfLength() >= 12; }
        boolean strip() { return halfWidth() >= 1 && halfWidth() <= 5 && halfLength() >= 6; }
        boolean sampleContains(int x, int z) { return Math.abs(across(x, z)) <= halfWidth() && Math.abs(along(x, z)) <= halfLength(); }
        String surface(int x, int z) { return surface(x, z, false, 0); }
        String surface(int x, int z, boolean detailed, int style) {
            if (!sampleContains(x, z)) return STONE;
            int a = across(x, z), l = along(x, z);
            if (park()) return CampusLandscape.parkSurface(a, l, halfWidth(), halfLength(), variant, style);
            if (court()) return CampusLandscape.courtyardSurface(a, l, halfWidth(), halfLength(), variant, detailed);
            if (strip()) return CampusLandscape.roadsideSurface(l, a, halfLength(), halfWidth(), variant, detailed);
            return Math.abs(l) >= halfLength() - 1 ? STONE : GREEN;
        }
        String foundation(int x, int y, int z) { return foundation(x, y, z, 0); }
        String foundation(int x, int y, int z, int style) {
            if (park() && sampleContains(x, z))
                return CampusLandscape.parkFoundation(across(x, z), y, along(x, z), halfWidth(), halfLength(), variant, style);
            return court() && sampleContains(x, z)
                    ? CampusLandscape.courtyardFoundation(across(x, z), y, along(x, z), halfWidth(), halfLength(), variant) : null;
        }
        String above(int x, int y, int z) { return above(x, y, z, false, null); }
        String above(int x, int y, int z, boolean detailed, SiteTerrain.ParkDetail parkDetail) {
            if (!sampleContains(x, z)) return null;
            int a = across(x, z), l = along(x, z);
            String block = park() ? CampusLandscape.parkAbove(a, y, l, halfWidth(), halfLength(), variant,
                            parkDetail == null ? 0 : parkDetail.style, parkDetail == null ? null : parkDetail.clearance)
                    : court() ? CampusLandscape.courtyardAbove(a, y, l, halfWidth(), halfLength(), variant, detailed)
                    : strip() ? CampusLandscape.roadsideAbove(l, y, a, halfLength(), halfWidth(), variant, detailed)
                    : y != 1 ? null : detailed ? WoodlandDetails.hedge(l, -halfLength() + 2, halfLength() - 2)
                    : Math.abs(l) < halfLength() - 1 ? Math.floorMod(l, 6) == 0 ? FLOWER : HEDGE : null;
            if (detailed && park() && !vertical()) {
                if (parkDetail != null && parkDetail.style >= 100) return WoodlandDetails.transposeFixture(block);
                if ("minecraft:dark_oak_fence[east=true,west=true]".equals(block))
                    return "minecraft:dark_oak_fence[north=true,south=true]";
                if ("minecraft:stone_brick_wall[east=low,west=low,up=false]".equals(block))
                    return "minecraft:stone_brick_wall[north=low,south=low,up=false]";
                // Existing woodland and flowers use world-oriented states; only rotate the new bridge stairs and cables.
                if (block != null && (block.contains("_stairs[facing=") || block.startsWith("minecraft:chain["))) return transpose(block);
            }
            if (court()) return vertical() ? block : transpose(block);
            if (strip()) return vertical() ? transpose(block) : block;
            return block;
        }
        int detailedTop(int x, int z, SiteTerrain.ParkDetail detail) {
            if (!sampleContains(x, z)) return 0;
            if (detail != null) return CampusLandscape.parkTop(across(x, z), along(x, z), halfWidth(), halfLength(),
                    variant, detail.style, detail.clearance);
            for (int y = CampusLandscape.height(); y > 0; y--) if (above(x, y, z, true, null) != null) return y;
            return 0;
        }
        int top(int x, int z) {
            if (!sampleContains(x, z)) return 0;
            if (park()) return CampusLandscape.parkTop(across(x, z), along(x, z), halfWidth(), halfLength(), variant);
            return court() ? CampusLandscape.courtyardTop(across(x, z), along(x, z), halfWidth(), halfLength(), variant)
                    : strip() ? CampusLandscape.roadsideTop(along(x, z), across(x, z), halfLength(), halfWidth(), variant)
                    : Math.abs(along(x, z)) < halfLength() - 1 ? 1 : 0;
        }
    }
    private record Garden(int x, int z) {
        Bounds bounds() { return new Bounds(x - 56, z - 28, x + 55, z + 27); }
        int dx(int px) { return fold(px - x); }
        int dz(int pz) { return fold(pz - z); }
        boolean contains(int px, int pz) { return dx(px) < 56 && dz(pz) < 28; }
        boolean pond(int px, int pz) { return dx(px) <= 31 && dz(pz) <= 10; }
        boolean rim(int px, int pz) { return pond(px, pz) && (dx(px) == 31 || dz(pz) == 10); }
    }
    private record Local(List<Plot> plots, List<Street> streets, List<Tree> trees, List<Lamp> lamps, List<Landscape> landscapes, List<Bounds> islands) {}
    private record Plan(List<Plot> plots, List<Street> streets, List<Workshop> workshops,
                        List<District> districts, Map<Long, Local> index, Bounds bounds, int height, int shared,
                        Map<String, Integer> tiers) {}
    private static final class Holder { private static final Plan PLAN = build(); }

    private PlannedCampus() {}
    private static int fold(int coordinate) { return coordinate >= 0 ? coordinate : -1 - coordinate; }
    public static Set<String> materials() { return MATERIALS; }
    public static List<Plot> plots() { return Holder.PLAN.plots; }
    public static List<Workshop> workshops() { return Holder.PLAN.workshops; }
    public static List<District> districts() { return Holder.PLAN.districts; }
    public static int sharedMachineCount() { return Holder.PLAN.shared; }
    public static int planningTier(String id) { return Holder.PLAN.tiers.get(id); }
    public static Bounds bounds() { return Holder.PLAN.bounds; }
    public static Bounds previewBounds(boolean overview) { return overview ? bounds() : new Bounds(-320, -256, 319, 255); }
    public static Bounds aeCoreBounds() { return AE_BOUNDS; }
    public static List<Bounds> aeGardenBounds() { return AE_GARDENS.stream().map(Garden::bounds).toList(); }
    public static int maxHeight() { return Holder.PLAN.height; }
    public static int machineBaseY() { return 1; }
    public static boolean fitsHeight(PlotSettings settings) { return settings.surfaceY() + maxHeight() <= 319; }
    public static boolean hasTerrain(int x, int z) {
        return hasTerrain(local(x, z), x, z);
    }
    private static boolean hasTerrain(Local local, int x, int z) {
        if (local == null) return false;
        if (onIsland(local, x, z)) return true;
        for (Street street : local.streets) if (street.contains(x, z)) return true;
        return false;
    }
    private static boolean onIsland(Local local, int x, int z) {
        for (Bounds island : local.islands) if (island.contains(x, z)) return true;
        return false;
    }
    public static Plot plotAt(int x, int z) {
        Local local = local(x, z);
        if (local != null) for (Plot plot : local.plots) if (plot.contains(x, z)) return plot;
        return null;
    }
    public static String surfaceBlock(PlotSettings settings, int x, int z) {
        return surfaceBlock(local(x, z), Map.of(), x, z);
    }
    private static String surfaceBlock(Local local, Map<Plot, Bounds> courts, int x, int z) {
        if (!hasTerrain(local, x, z)) return "minecraft:air";
        if (AE_BOUNDS.contains(x, z)) return aeSurface(x, z);
        Street access = streetAt(local, x, z);
        if (access != null && access.halfWidth <= 4) return streetSurface(access, x, z, local.streets);
        for (Plot plot : local.plots) {
            if (frameEdge(plot, x, z)) return QUARTZ;
            if (plot.contains(x, z)) return PALE;
            if (courtBounds(plot, courts).contains(x, z)) {
                if (z < plot.z && Math.abs(x - plot.signX()) <= 2) return PALE;
                if (x == plot.x - 2 || x == plot.maxX() + 2 || z == plot.maxZ() + 2) return accent(plot.theme);
                return GREEN;
            }
        }
        for (Workshop pad : Holder.PLAN.workshops) if (pad.contains(x, z)) {
            int dx = x - pad.x, dz = z - pad.z;
            if (dx == 0 || dz == 0 || dx == pad.width - 1 || dz == pad.depth - 1) return QUARTZ;
            // Flush paving bands, with no above-ground subdivision of the player's production floor.
            if (dx % 32 == 0 || dz % 32 == 0) return STONE;
            return PALE;
        }
        Street street = streetAt(local, x, z);
        if (street != null) return streetSurface(street, x, z, local.streets);
        for (Landscape landscape : local.landscapes) if (landscape.contains(x, z)) {
            String surface = landscape.surface(x, z);
            if (surface != null) return surface;
        }
        String garden = gardenSurface(x, z);
        if (garden != null) return garden;
        if (edgeColumn(x, z)) return QUARTZ;
        return GREEN;
    }
    private static Street streetAt(Local local, int x, int z) {
        Street chosen = null;
        for (Street street : local.streets) if (street.contains(x, z)
                && (chosen == null || street.distance(x, z) - (street.halfWidth - 7)
                        < chosen.distance(x, z) - (chosen.halfWidth - 7))) chosen = street;
        return chosen;
    }
    private static String gardenSurface(int x, int z) {
        for (Garden garden : AE_GARDENS) if (garden.contains(x, z)) {
            int dx = garden.dx(x), dz = garden.dz(z);
            if (garden.pond(x, z)) return garden.rim(x, z) ? QUARTZ : WATER;
            if (dx >= 35 && dx <= 39 || dz >= 15 && dz <= 18) return STONE;
            if (dx >= 53 || dz >= 25) return PALE;
            return GREEN;
        }
        int ax = fold(x), az = fold(z);
        if (ax >= 80 && ax <= 143 && Math.abs(az - 64) <= 1) return STONE;
        return null;
    }
    public static String foundationBlockAt(int x, int y, int z) {
        if (y >= 0 || !hasTerrain(x, z)) return null;
        if (y >= -4) for (Garden garden : AE_GARDENS) if (garden.pond(x, z)) {
            if (garden.rim(x, z)) return QUARTZ;
            int dx = garden.dx(x), dz = garden.dz(z);
            if (y == -4) return dx % 16 == 8 && dz <= 1 ? LIGHT : "minecraft:clay";
            if (y == -3 && dz >= 6 && Math.floorMod(x * 31 + z * 17, 13) < 3) return "minecraft:seagrass";
            return WATER;
        }
        for (Landscape landscape : local(x, z).landscapes) if (landscape.contains(x, z)) {
            String block = landscape.foundation(x, y, z);
            if (block != null) return block;
        }
        if (!edgeColumn(x, z)) return null;
        return y == -1 || y == -7 ? QUARTZ : GRAY;
    }
    private static boolean edgeColumn(int x, int z) {
        return hasTerrain(x, z) && (!hasTerrain(x - 1, z) || !hasTerrain(x + 1, z)
                || !hasTerrain(x, z - 1) || !hasTerrain(x, z + 1));
    }
    private static String accent(String theme) {
        return switch (theme) {
            case "chemistry", "computation" -> CYAN;
            case "metallurgy" -> WARM;
            default -> STONE;
        };
    }
    private static String aeSurface(int x, int z) {
        int ax = fold(x), az = fold(z), r = Math.max(ax, az);
        if (Math.abs(ax - 24) <= 1 && az <= 1 || Math.abs(az - 24) <= 1 && ax <= 1)
            return ax == 24 && az == 0 || az == 24 && ax == 0 ? LIGHT : GRAY;
        if (r == 78 || r == 79) return QUARTZ;
        if (ax <= 7 || az <= 7) return ax == 7 || az == 7 ? STONE : PALE;
        if (r <= 15) return r == 15 ? QUARTZ : PALE;
        if (r >= 67) return GREEN;
        if (ax >= 20 && ax <= 61 && az >= 20 && az <= 61)
            return ax == 20 || ax == 61 || az == 20 || az == 61 ? QUARTZ : PALE;
        if ((ax == 16 || az == 16) && r < 64) return CYAN;
        if (ax >= 64 && ax <= 65 || az >= 64 && az <= 65) return STONE;
        return PALE;
    }
    private static Bounds courtBounds(Plot plot) {
        return new Bounds(plot.x - 8, plot.z - 12, plot.maxX() + 8, plot.maxZ() + 8);
    }
    private static Bounds courtBounds(Plot plot, Map<Plot, Bounds> courts) {
        Bounds bounds = courts.get(plot);
        return bounds == null ? courtBounds(plot) : bounds;
    }
    /** Reflect local garden axes when a whole rectangular reservation runs east-west. */
    private static String transpose(String state) {
        if (state == null) return null;
        state = CampusLandscape.swapHorizontalAxis(state);
        int start = state.indexOf("facing=");
        if (start < 0) return state;
        start += 7; int end = state.indexOf(',', start);
        if (end < 0) end = state.indexOf(']', start);
        String facing = switch (state.substring(start, end)) {
            case "north" -> "west"; case "south" -> "east";
            case "east" -> "south"; case "west" -> "north";
            default -> state.substring(start, end);
        };
        return state.substring(0, start) + facing + state.substring(end);
    }
    private static boolean frameEdge(Plot plot, int x, int z) {
        return x >= plot.x - 1 && x <= plot.maxX() + 1 && z >= plot.z - 1 && z <= plot.maxZ() + 1
                && (x == plot.x - 1 || x == plot.maxX() + 1 || z == plot.z - 1 || z == plot.maxZ() + 1);
    }
    private static String streetSurface(Street street, int x, int z, List<Street> nearby) {
        return streetSurface(street, x, z, nearby, false);
    }
    private static String streetSurface(Street street, int x, int z, List<Street> nearby, boolean detailed) {
        int d = street.distance(x, z), half = street.halfWidth, carriage = half - 7;
        if (half <= 4) return d == half - 1 ? STONE : PALE;
        if (d >= half - 3) return GREEN;
        if (d >= half - 6) return Math.floorMod(fold(street.along(x, z)), 8) == 0 ? STONE : PALE;
        if (d == half - 7) return STONE;
        boolean junction = false, crosswalk = false, stop = false, approach = false;
        for (Street other : nearby) if (other.halfWidth > 4 && other.vertical != street.vertical && other.contains(x, z)) {
            int distance = other.distance(x, z), otherCarriage = other.halfWidth - 7;
            if (distance < otherCarriage) junction = true;
            if (distance <= otherCarriage + 5) approach = true;
            if (distance >= otherCarriage + 1 && distance <= otherCarriage + 3) crosswalk = true;
            if (distance == otherCarriage + 5) stop = true;
        }
        if (junction) return BLACK;
        if (crosswalk && d < carriage - 1) return (d & 1) == 0 ? WHITE : BLACK;
        if (stop && d >= 2 && d < carriage - 1) return WHITE;
        if (detailed && approach && d < carriage - 1) return BLACK;
        if (d == carriage - 1) return WHITE;
        if (d == 1 && half >= 16) return YELLOW;
        if (d == 0 && half < 16 && fold(street.along(x, z)) % 12 < 6) return WHITE;
        return BLACK;
    }
    public static String blockAboveAt(PlotSettings settings, int x, int y, int z) {
        return blockAboveAt(local(x, z), Map.of(), settings, x, y, z);
    }
    private static String blockAboveAt(Local local, Map<Plot, Bounds> courts, PlotSettings settings, int x, int y, int z) {
        if (y <= 0 || !hasTerrain(local, x, z)) return null;
        for (Plot plot : local.plots) if (plot.contains(x, z) || frameEdge(plot, x, z))
            return plotAbove(plot, settings, x, y, z, 0);
        for (Plot plot : local.plots) if (courtBounds(plot, courts).contains(x, z)) return courtyardDecoration(plot, x, y, z);
        if (AE_BOUNDS.contains(x, z)) return null;
        for (Workshop pad : Holder.PLAN.workshops) if (pad.contains(x, z)) return null;
        for (Landscape landscape : local.landscapes) if (landscape.contains(x, z))
            return landscape.above(x, y, z);
        for (Lamp lamp : local.lamps) {
            int dx = x - lamp.x, dz = z - lamp.z;
            int along = lamp.vertical ? dz : dx, across = (lamp.vertical ? dx : dz) * lamp.inward;
            if (dx == 0 && dz == 0) {
                if (y == 1) return STONE;
                if (y == 2) return QUARTZ;
                if (y <= 7) return "minecraft:polished_blackstone_brick_wall";
                if (y == 8) return SLAB;
            }
            if (y == 1 && Math.abs(dx) + Math.abs(dz) == 1) return STONE_SLAB;
            if (along == 0 && across >= 1 && across <= 3) {
                if (y == 8) return SLAB;
                if (across == 1 && y == 7) return stairs(lamp.vertical ? (lamp.inward > 0 ? "east" : "west") : (lamp.inward > 0 ? "south" : "north"));
            }
            // Slim three-panel luminaire with a stepped canopy and lower shade.
            if (across == 3 && Math.abs(along) <= 1) {
                if (y == 8) return STONE_SLAB;
                if (y == 7) return LIGHT;
                if (y == 6) return "minecraft:polished_andesite_slab[type=top]";
            }
        }
        for (Tree tree : local.trees) {
            String block = treeBlock(x - tree.x, y, z - tree.z, CampusLandscape.treeSeed(tree.x, tree.z, 31));
            if (block != null) return block;
        }
        if (y == 1) {
            for (Garden garden : AE_GARDENS) {
                if (garden.rim(x, z)) return SLAB;
                int dx = garden.dx(x), dz = garden.dz(z);
                if (dx >= 10 && dx <= 17 && dz == 21) return SLAB;
                if (dx == 9 && dz == 21) return stairs(x < garden.x ? "east" : "west");
                if (dx == 18 && dz == 21) return stairs(x < garden.x ? "west" : "east");
            }
            // A low flowering hedge gives empty lawns an intentional edge, never a rockery.
            Street street = streetAt(local, x, z);
            if (street != null && street.halfWidth > 4 && street.distance(x, z) == street.halfWidth - 2
                    && fold(street.along(x, z)) % 32 >= 7 && fold(street.along(x, z)) % 32 <= 23
                    && awayFromJunction(local, x, z, street, 5))
                return fold(street.along(x, z)) % 8 == 0 ? FLOWER : HEDGE;
        }
        if (edgeColumn(x, z) && y <= 2) return y == 1 ? QUARTZ : SLAB;
        if (y <= CampusGroundCover.maxHeight()) for (Garden garden : AE_GARDENS) {
            if (!garden.contains(x, z)) continue;
            if (garden.pond(x, z)) {
                return !garden.rim(x, z) && y == 1 && garden.dz(z) >= 7
                        && Math.floorMod(x * 19 + z * 29, 41) == 0 ? "minecraft:lily_pad" : null;
            }
            int dx = garden.dx(x), dz = garden.dz(z);
            if (dz >= 20 && dz <= 22 && dx >= 8 && dx <= 19) return null;
            if (!GREEN.equals(gardenSurface(x, z))) return null;
            for (Tree tree : local.trees) if (treeBlock(x - tree.x, 1, z - tree.z,
                    CampusLandscape.treeSeed(tree.x, tree.z, 31)) != null
                    || treeBlock(x - tree.x, 2, z - tree.z, CampusLandscape.treeSeed(tree.x, tree.z, 31)) != null) return null;
            return CampusGroundCover.above(x, y, z, garden.x ^ garden.z, 2);
        }
        return null;
    }
    private static String treeBlock(int dx, int y, int dz, int seed) {
        return CampusTreeShapes.above(dx, y, dz, seed, false);
    }
    private static boolean frontTree(Plot plot, int x, int z) {
        return plot.width >= 96 && Math.abs(z - (plot.z - 6)) <= 2
                && (Math.abs(x - (plot.x + 6)) <= 2 || Math.abs(x - (plot.maxX() - 6)) <= 2);
    }
    /** Low planting frames a generous entrance without consuming the player's machine envelope. */
    private static String courtyardDecoration(Plot plot, int x, int y, int z) {
        if (frontTree(plot, x, z)) {
            int treeX = x < plot.signX() ? plot.x + 6 : plot.maxX() - 6;
            return treeBlock(x - treeX, y, z - (plot.z - 6), CampusLandscape.treeSeed(treeX, plot.z - 6, 17));
        }
        if (y != 1) return null;
        if ((x == plot.x - 3 || x == plot.maxX() + 3) && z >= plot.z + 3 && z <= plot.maxZ() - 3
                && Math.floorMod(z - plot.z, 16) < 10) return Math.floorMod(z - plot.z, 4) == 0 ? FLOWER : HEDGE;
        if (z == plot.maxZ() + 3 && x >= plot.x + 3 && x <= plot.maxX() - 3
                && Math.floorMod(x - plot.x, 16) < 10) return Math.floorMod(x - plot.x, 4) == 0 ? FLOWER : HEDGE;
        if (Math.abs(x - plot.signX()) <= 4) return null;
        if (z == plot.z - 6 && x >= plot.x + 2 && x <= plot.maxX() - 2
                && Math.floorMod(x - plot.x, 16) < 10) return Math.floorMod(x - plot.x, 4) == 0 ? FLOWER : HEDGE;
        return null;
    }
    static String plotAbove(Plot plot, PlotSettings settings, int x, int y, int z, int elevation) {
        if (x == plot.controllerX && z == plot.controllerZ && y == plot.controllerY) return LIGHT;
        return frameAt(plot,settings,x,y,z,elevation);
    }
    /** File campuses place virtual markers separately in PlotChunkGenerator. */
    static String frameAt(Plot plot, PlotSettings settings, int x, int y, int z, int elevation) {
        int dy = y - elevation, top = plot.height + 1;
        if (settings != null && settings.showMachineFrames() && dy > 0 && dy <= top && frameEdge(plot, x, z)) {
            boolean xe = x == plot.x - 1 || x == plot.maxX() + 1, ze = z == plot.z - 1 || z == plot.maxZ() + 1;
            if (xe && ze || dy == top && (xe || ze)) return dy == 1 || dy == top ? QUARTZ : PALE;
        }
        return null;
    }
    static int plotTop(Plot plot, PlotSettings settings, int x, int z, int elevation) {
        if (x == plot.controllerX && z == plot.controllerZ) return plot.controllerY;
        return frameTop(plot,settings,x,z,elevation);
    }
    static int frameTop(Plot plot, PlotSettings settings, int x, int z, int elevation) {
        return settings != null && settings.showMachineFrames() && frameEdge(plot,x,z) ? elevation + plot.height + 1 : 0;
    }
    private static String stairs(String facing) { return "minecraft:quartz_stairs[facing=" + facing + "]"; }
    public static int maxDecorationYAt(int x, int z) { return maxDecorationYAt(null, x, z); }
    public static int maxDecorationYAt(PlotSettings settings, int x, int z) {
        return maxDecorationYAt(local(x, z), Map.of(), settings, x, z);
    }
    private static int maxDecorationYAt(Local local, Map<Plot, Bounds> courts, PlotSettings settings, int x, int z) {
        if (!hasTerrain(local, x, z)) return 0;
        for (Plot plot : local.plots) if (plot.contains(x, z) || frameEdge(plot, x, z))
            return plotTop(plot, settings, x, z, 0);
        if (AE_BOUNDS.contains(x, z)) return 0;
        for (Workshop pad : Holder.PLAN.workshops) if (pad.contains(x, z)) return 0;
        int top = 0;
        for (Plot plot : local.plots) if (courtBounds(plot, courts).contains(x, z)) {
            if (frontTree(plot, x, z)) top = Math.max(top, CampusTreeShapes.maxHeight());
            else if (courtyardDecoration(plot, x, 1, z) != null) top = Math.max(top, 1);
        }
        for (Landscape landscape : local.landscapes) if (landscape.contains(x, z)) top = Math.max(top, landscape.top(x, z));
        for (Tree tree : local.trees) if (Math.abs(x - tree.x) <= 2 && Math.abs(z - tree.z) <= 2)
            top = Math.max(top, CampusTreeShapes.top(x - tree.x, z - tree.z, CampusLandscape.treeSeed(tree.x, tree.z, 31), false));
        for (Lamp lamp : local.lamps) if (Math.abs(x - lamp.x) <= 3 && Math.abs(z - lamp.z) <= 3) top = Math.max(top, 8);
        if (blockAboveAt(local, courts, settings, x, 2, z) != null) top = Math.max(top, 2);
        if (blockAboveAt(local, courts, settings, x, 1, z) != null) top = Math.max(top, 1);
        return top;
    }
    public static int previewColorAt(int x, int z) {
        return previewColor(surfaceBlock(null, x, z));
    }
    static int previewColor(String surface) {
        return switch (surface) {
            case WHITE -> 0xffd8dad5;
            case PALE -> 0xffa5aaa8;
            case GRAY -> 0xff606668;
            case BLACK -> 0xff252a2d;
            case GREEN -> 0xff728354;
            case YELLOW -> 0xffc7ae57;
            case CYAN -> 0xff4d8d93;
            case WATER -> 0xff477d9b;
            case LIGHT -> 0xffcee5df;
            case QUARTZ -> 0xffe1dfd7;
            case STONE, WoodlandDetails.TREE_RING -> 0xff7f8585;
            case WoodlandDetails.PAVERS -> 0xffc2c2b9;
            case WoodlandDetails.TREE_SOIL -> 0xff6b5341;
            case WARM -> 0xffa77862;
            case "minecraft:air" -> 0xff162431;
            default -> 0xff66784e;
        };
    }
    /** A site plan carried by the original roads, parks and terrain mask. */
    static final class SiteTerrain implements FileCampus.Terrain {
        private static final Local EMPTY = new Local(List.of(), List.of(), List.of(), List.of(), List.of(), List.of());
        private final Map<Long, Local> tiles;
        private final Bounds campusBounds;
        private final boolean extended;
        private final Map<Plot, Bounds> courts;
        private final Map<Plot, Integer> elevations;
        private final Map<Long, List<Bounds>> quietLawns;
        private final Map<Long, List<Bounds>> sceneryClearances;
        private final List<Street> newWalks;
        private final boolean detailed;
        private final boolean polished;
        private final boolean authoredCourts;
        private final boolean alignedGrounds;
        private final boolean refinedLighting;
        private final StreetLighting streetLighting;
        private final Map<Long, List<Lamp>> cityLamps;

        /** Opt-in for authored woodland presets; omitted configuration preserves the frozen fixtures. */
        private record StreetLighting(int spacing, int height, int arm) {
            StreetLighting {
                if (spacing < 16 || height < 6 || height > 32 || arm < 2 || arm > 8)
                    throw new IllegalArgumentException("streetLighting requires spacing >= 16, height 6..32 and arm 2..8");
            }
        }
        private final Map<Plot, FileCampus.Forecourt> westEntrances;
        private final Map<Landscape, ParkDetail> parks;
        private final Map<Long, List<Tree>> groves;
        private final Map<Long, List<LawnBed>> lawnBeds;

        private record ParkDetail(int style, CampusLandscape.TreeClearance clearance) {}
        private record LawnBed(int x, int z, boolean vertical, int seed) {
            int along(int px, int pz) { return vertical ? pz - z : px - x; }
            int across(int px, int pz) { return vertical ? px - x : pz - z; }
            boolean contains(int px, int pz) {
                int a = Math.abs(along(px, pz)), b = Math.abs(across(px, pz));
                return a <= 5 && b <= 3 && a + b <= 7;
            }
            boolean rim(int px, int pz) {
                return !contains(px - 1, pz) || !contains(px + 1, pz)
                        || !contains(px, pz - 1) || !contains(px, pz + 1);
            }
            Bounds bounds() { return new Bounds(x - (vertical ? 3 : 5), z - (vertical ? 5 : 3),
                    x + (vertical ? 3 : 5), z + (vertical ? 5 : 3)); }
            String above(int px, int y, int pz) {
                if (y != 1) return null;
                if (rim(px, pz)) return STONE_SLAB;
                int a = along(px, pz), b = across(px, pz);
                // Two grounded, connected shrubs rather than scattered leaf cubes.
                if (Math.abs(Math.abs(a) - 2) <= 1 && Math.abs(b) <= 1)
                    return a == -2 && b == 0 ? FLOWER : HEDGE;
                return Math.floorMod(seed, 2) == 0 ? "minecraft:oxeye_daisy" : "minecraft:allium";
            }
        }

        SiteTerrain(Bounds campusBounds, List<Plot> plots, Map<Plot, Bounds> courts,
                    Map<Plot, FileCampus.Forecourt> westEntrances, Map<Plot, Integer> elevations, JsonObject architecture) {
            this.campusBounds = campusBounds;
            extended = !campusBounds.equals(bounds());
            this.courts = Map.copyOf(courts);
            this.elevations = Map.copyOf(elevations);
            this.westEntrances = Map.copyOf(westEntrances);
            refinedLighting = architecture.has("refinedLighting") && architecture.get("refinedLighting").getAsBoolean();
            authoredCourts = architecture.has("authoredCourts") && architecture.get("authoredCourts").getAsBoolean();
            alignedGrounds = architecture.has("alignedGrounds") && architecture.get("alignedGrounds").getAsBoolean();
            streetLighting = architecture.has("streetLighting")
                    ? new Gson().fromJson(architecture.getAsJsonObject("streetLighting"), StreetLighting.class) : null;
            polished = architecture.has("polishedLandscape") && architecture.get("polishedLandscape").getAsBoolean();
            detailed = alignedGrounds || refinedLighting || authoredCourts || streetLighting != null || polished || architecture.has("detailedLandscape") && architecture.get("detailedLandscape").getAsBoolean();
            var gson = new Gson();
            var retiredWalks = Set.of(gson.fromJson(architecture.get("removeWalks"), Street[].class));
            newWalks = List.of(gson.fromJson(architecture.get("addWalks"), Street[].class));
            var clearances = alignedGrounds && architecture.has("sceneryClearances")
                    ? List.of(gson.fromJson(architecture.get("sceneryClearances"), Bounds[].class)) : List.<Bounds>of();
            Map<Long, List<Bounds>> clearancesByTile = new HashMap<>();
            for (Bounds clearance : clearances) index(clearancesByTile, clearance, clearance);
            sceneryClearances = Map.copyOf(clearancesByTile);
            var replacedScenery = new ArrayList<>(clearances);
            if (alignedGrounds) newWalks.stream().filter(walk -> walk.halfWidth <= 4)
                    .forEach(walk -> replacedScenery.add(streetBounds(walk)));
            var treeExclusions = new ArrayList<>(replacedScenery);
            if (alignedGrounds) {
                plots.forEach(plot -> treeExclusions.add(courtBounds(plot, courts)));
                // Keep complete street trees in the grass verge, not inside the replacement carriageway.
                newWalks.stream().filter(walk -> walk.halfWidth > 4).forEach(walk -> treeExclusions.add(
                        streetBounds(new Street(walk.vertical, walk.axis, walk.start, walk.end,
                                Math.max(1, walk.halfWidth - 6), walk.centered))));
            }
            Map<Long, List<Plot>> byTile = new HashMap<>();
            for (Plot plot : plots) {
                Bounds court = courtBounds(plot, courts);
                Bounds area = polished || authoredCourts ? new Bounds(Math.min(court.minX, plot.x - 2), Math.min(court.minZ, plot.z - 2),
                        Math.max(court.maxX, plot.maxX() + 2), Math.max(court.maxZ, plot.maxZ() + 2)) : court;
                index(byTile, area, plot);
            }
            Map<Long, List<Street>> walksByTile = new HashMap<>();
            for (Street walk : newWalks) index(walksByTile, streetBounds(walk), walk);
            var addedParks = architecture.has("addParks") ? List.of(gson.fromJson(architecture.get("addParks"), Landscape[].class)) : List.<Landscape>of();
            Map<Long, List<Landscape>> parksByTile = new HashMap<>();
            for (Landscape park : addedParks) index(parksByTile, refinedLighting ? expand(park.bounds, 1) : park.bounds, park);
            if (refinedLighting) Holder.PLAN.index.values().stream().flatMap(local -> local.landscapes.stream()).distinct()
                    .forEach(landscape -> index(parksByTile, expand(landscape.bounds, 1), landscape));
            Map<Long, List<Bounds>> quietByTile = new HashMap<>();
            if (architecture.has("quietLawns")) for (Bounds lawn : gson.fromJson(architecture.get("quietLawns"), Bounds[].class))
                index(quietByTile, lawn, lawn);
            quietLawns = Map.copyOf(quietByTile);

            var retiredRoads = retiredWalks.stream().filter(walk -> walk.halfWidth > 4).toList();
            Map<Long, List<Lamp>> lampsByTile = new HashMap<>();
            if (detailed) Holder.PLAN.index.values().stream().flatMap(local -> local.lamps.stream()).distinct()
                    .filter(lamp -> retiredRoads.stream().noneMatch(road -> road.vertical == lamp.vertical && road.contains(lamp.x, lamp.z)))
                    .forEach(lamp -> index(lampsByTile, new Bounds(lamp.x - 9, lamp.z - 9, lamp.x + 9, lamp.z + 9), lamp));
            Map<Long, List<Tree>> roadsideTrees = new HashMap<>();
            if (extended) furnishNewRoads(plots, roadsideTrees, lampsByTile);
            Map<Long, List<Bounds>> islandTiles = new HashMap<>();
            if (extended) index(islandTiles, campusBounds, campusBounds);
            var keys = new HashSet<>(Holder.PLAN.index.keySet());
            keys.addAll(islandTiles.keySet());
            if (refinedLighting) keys.addAll(parksByTile.keySet());
            Map<Long, Local> revised = new HashMap<>();
            for (long tile : keys) {
                Local original = Holder.PLAN.index.getOrDefault(tile, EMPTY);
                var streets = original.streets;
                var extra = walksByTile.get(tile);
                if (extra != null || streets.stream().anyMatch(retiredWalks::contains)) {
                    var edited = new ArrayList<>(streets);
                    edited.removeIf(retiredWalks::contains);
                    if (extra != null) edited.addAll(extra);
                    streets = List.copyOf(edited);
                }
                var trees = original.trees;
                if (extended) {
                    var retained = new ArrayList<>(trees);
                    retained.removeIf(tree -> retiredRoads.stream().anyMatch(road -> road.contains(tree.x, tree.z)));
                    retained.addAll(roadsideTrees.getOrDefault(tile, List.of()));
                    trees = List.copyOf(retained);
                }
                if (alignedGrounds) trees = trees.stream().filter(tree -> fittedTreeAllowed(tree, treeExclusions)).toList();
                var landscapes = original.landscapes;
                if (parksByTile.containsKey(tile)) {
                    var combined = new ArrayList<>(parksByTile.get(tile));
                    combined.addAll(landscapes);
                    landscapes = refinedLighting ? combined.stream().distinct().toList() : List.copyOf(combined);
                }
                if (alignedGrounds) landscapes = landscapes.stream().filter(landscape -> landscape.park()
                        || replacedScenery.stream().noneMatch(box -> intersects(landscape.bounds, box))).toList();
                revised.put(tile, new Local(List.copyOf(byTile.getOrDefault(tile, List.of())), streets,
                        trees, detailed ? List.copyOf(lampsByTile.getOrDefault(tile, List.of())) : original.lamps,
                        landscapes, extended ? islandTiles.getOrDefault(tile, List.of()) : original.islands));
            }
            tiles = Map.copyOf(revised);
            parks = detailed ? parkDetails(plots, addedParks, clearances) : Map.of();
            groves = detailed ? plantGroves() : Map.of();
            lawnBeds = polished ? plantLawnBeds() : Map.of();
            cityLamps = streetLighting == null ? Map.of() : placeCityLights(plots, retiredWalks);
        }

        private Map<Long, List<Lamp>> placeCityLights(List<Plot> plots, Set<Street> retiredWalks) {
            var roads = new ArrayList<Street>();
            for (Street road : Holder.PLAN.streets)
                if (!retiredWalks.contains(road) && road.halfWidth > 4) addStreet(roads, road);
            for (Street road : newWalks) if (road.halfWidth > 4) addStreet(roads, road);
            // Joining contiguous segments keeps the lamp cadence across the old campus boundary.
            roads.sort(Comparator.comparing(Street::vertical).thenComparingInt(Street::axis)
                    .thenComparingInt(Street::halfWidth).thenComparing(Street::centered).thenComparingInt(Street::start));
            var unified = new ArrayList<Street>();
            for (Street road : roads) {
                if (!unified.isEmpty()) {
                    Street previous = unified.get(unified.size() - 1);
                    if (previous.vertical == road.vertical && previous.axis == road.axis
                            && previous.halfWidth == road.halfWidth && previous.centered == road.centered
                            && road.start <= previous.end + 1) {
                        unified.set(unified.size() - 1, new Street(road.vertical, road.axis,
                                previous.start, Math.max(previous.end, road.end), road.halfWidth, road.centered));
                        continue;
                    }
                }
                unified.add(road);
            }
            Map<Long, List<Lamp>> result = new HashMap<>();
            var accepted = new ArrayList<Bounds>();
            for (Street road : unified) {
                int ordinal = 0;
                for (int along = road.start + 16; along <= road.end - 16; along += streetLighting.spacing) {
                    int side = (ordinal++ & 1) == 0 ? -1 : 1;
                    int cross = road.axis + side * (road.halfWidth - 5);
                    // Small shifts avoid a repeated clash with the unchanged 32-block tree cadence.
                    for (int offset : new int[]{0, -8, 8, -16, 16}) {
                        int position = along + offset;
                        if (position < road.start + 16 || position > road.end - 16) continue;
                        var lamp = new Lamp(road.vertical ? cross : position, road.vertical ? position : cross, road.vertical, -side);
                        Bounds footprint = cityLightBounds(lamp);
                        if (accepted.stream().anyMatch(box -> intersects(expand(box, 8), footprint))) continue;
                        boolean clear = true;
                        for (int x = footprint.minX; x <= footprint.maxX && clear; x++)
                            for (int z = footprint.minZ; z <= footprint.maxZ; z++) {
                                if (!cityLightClear(plots, unified, road, x, z)) { clear = false; break; }
                            }
                        if (!clear) continue;
                        accepted.add(footprint);
                        index(result, footprint, lamp);
                        break;
                    }
                }
            }
            result.replaceAll((tile, lamps) -> List.copyOf(lamps));
            return Map.copyOf(result);
        }

        private Bounds cityLightBounds(Lamp lamp) {
            int low = lamp.inward > 0 ? -1 : -streetLighting.arm - 1;
            int high = lamp.inward > 0 ? streetLighting.arm + 1 : 1;
            return lamp.vertical ? new Bounds(lamp.x + low, lamp.z - 1, lamp.x + high, lamp.z + 1)
                    : new Bounds(lamp.x - 1, lamp.z + low, lamp.x + 1, lamp.z + high);
        }

        private boolean cityLightClear(List<Plot> plots, List<Street> roads, Street owner, int x, int z) {
            Local local = tile(x, z);
            if (local == null || !hasTerrain(x, z) || edgeDistance(x, z) <= 2 || AE_BOUNDS.contains(x, z)) return false;
            for (Street other : roads) if (other.vertical != owner.vertical
                    && other.distance(x, z) < other.halfWidth + 12
                    && other.along(x, z) >= other.start - 12 && other.along(x, z) <= other.end + 12) return false;
            for (Street walk : local.streets) if (walk.halfWidth <= 4 && walk.contains(x, z)) return false;
            for (Plot plot : plots) if (near(plot.bounds(), x, z, 2) || courtBounds(plot, courts).contains(x, z)) return false;
            for (Garden garden : AE_GARDENS) if (near(garden.bounds(), x, z, 2)) return false;
            for (Workshop pad : Holder.PLAN.workshops) if (pad.contains(x, z)) return false;
            for (Landscape landscape : local.landscapes) if (landscape.contains(x, z)) return false;
            for (Tree tree : local.trees) if (nearTree(tree, x, z, false)) return false;
            for (Tree tree : groves.getOrDefault(tileKey(x, z), List.of())) if (nearTree(tree, x, z, true)) return false;
            return lawnBedAt(x, z) == null;
        }

        private static boolean nearTree(Tree tree, int x, int z, boolean grove) {
            return Math.abs(x - tree.x) <= CampusTreeShapes.radius(grove) + 1
                    && Math.abs(z - tree.z) <= CampusTreeShapes.radius(grove) + 1;
        }

        private String cityLightBlock(Lamp lamp, int x, int y, int z) {
            int along = lamp.vertical ? z - lamp.z : x - lamp.x;
            int inward = (lamp.vertical ? x - lamp.x : z - lamp.z) * lamp.inward;
            String block = refinedLighting
                    ? WoodlandDetails.refinedCityStreetLight(along, inward, y, streetLighting.height, streetLighting.arm)
                    : WoodlandDetails.cityStreetLight(along, inward, y, streetLighting.height, streetLighting.arm);
            return WoodlandDetails.orientCityLight(block, lamp.vertical, lamp.inward);
        }

        private int cityLightTop(Lamp lamp, int x, int z) {
            int along = lamp.vertical ? z - lamp.z : x - lamp.x;
            int inward = (lamp.vertical ? x - lamp.x : z - lamp.z) * lamp.inward;
            return WoodlandDetails.cityStreetLightTop(along, inward, streetLighting.height, streetLighting.arm);
        }

        private boolean authoredCourtAt(Local local, int x, int z) {
            if (alignedGrounds) for (Bounds clearance : sceneryClearances.getOrDefault(tileKey(x, z), List.of()))
                if (clearance.contains(x, z)) return true;
            if (!authoredCourts || local == null) return false;
            for (Plot plot : local.plots)
                if (plot.contains(x, z) || frameEdge(plot, x, z) || courtBounds(plot, courts).contains(x, z)) return true;
            return false;
        }

        private static boolean fittedTreeAllowed(Tree tree, List<Bounds> exclusions) {
            for (Bounds box : exclusions) if (near(box, tree.x, tree.z, CampusTreeShapes.radius(false))) return false;
            return true;
        }

        private void furnishNewRoads(List<Plot> plots, Map<Long, List<Tree>> trees, Map<Long, List<Lamp>> lamps) {
            var radius = CampusTreeShapes.radius(false);
            var wideRoads = newWalks.stream().filter(walk -> walk.halfWidth > 4).toList();
            for (Street road : wideRoads) for (int along = road.start + 20; along <= road.end - 12; along += 32) {
                for (int side : new int[]{-1, 1}) {
                    int cross = road.axis + side * (road.halfWidth - 2);
                    int x = road.vertical ? cross : along, z = road.vertical ? along : cross;
                    if (edgeDistance(x, z) <= radius || !safeGarden(x, z, radius, plots, Holder.PLAN.workshops, wideRoads, road)) continue;
                    var tree = new Tree(x, z);
                    index(trees, new Bounds(x - radius, z - radius, x + radius, z + radius), tree);
                    int lx = road.vertical ? x - side * 3 : x + 10, lz = road.vertical ? z + 10 : z - side * 3;
                    if (edgeDistance(lx, lz) > 3 && safeGarden(lx, lz, 3, plots, Holder.PLAN.workshops, wideRoads, road))
                        index(lamps, new Bounds(lx - 9, lz - 9, lx + 9, lz + 9), new Lamp(lx, lz, road.vertical, -side));
                }
            }
        }

        public Set<String> materials() {
            return refinedLighting ? WoodlandDetails.refinedMaterials() : detailed ? WoodlandDetails.materials() : Set.of();
        }
        public boolean hasTerrain(int x, int z) { return extended ? campusBounds.contains(x, z) : PlannedCampus.hasTerrain(x, z); }
        private boolean quietLawn(int x, int z) {
            for (Bounds lawn : quietLawns.getOrDefault(tileKey(x, z), List.of())) if (lawn.contains(x, z)) return true;
            return false;
        }
        private Local tile(int x, int z) { return tiles.get(tileKey(x, z)); }
        private boolean onNewWalk(int x, int z) {
            for (Street walk : newWalks) if (walk.contains(x, z)) return true;
            return false;
        }

        private Street fittedAccessAt(Local local, int x, int z) {
            // A connected entrance must cross the highway's planted verge instead of ending in grass.
            if (alignedGrounds) for (Street walk : local.streets)
                if (walk.halfWidth <= 4 && walk.contains(x, z)) return walk;
            return streetAt(local, x, z);
        }

        private Map<Landscape, ParkDetail> parkDetails(List<Plot> plots, List<Landscape> addedParks, List<Bounds> clearances) {
            List<Bounds> occupied = new ArrayList<>();
            plots.forEach(plot -> occupied.add(courtBounds(plot, courts)));
            newWalks.forEach(walk -> occupied.add(streetBounds(walk)));
            occupied.addAll(clearances);
            var original = Holder.PLAN.index.values().stream().flatMap(local -> local.landscapes.stream()).filter(Landscape::park)
                    .distinct().sorted(Comparator.comparingInt((Landscape l) -> l.bounds.minX)
                            .thenComparingInt(l -> l.bounds.minZ)).toList();
            var sorted = new ArrayList<>(original);
            sorted.addAll(addedParks.stream().filter(Landscape::park).toList());
            Map<Landscape, ParkDetail> styles = new HashMap<>();
            for (int i = 0; i < sorted.size(); i++) {
                Landscape park = sorted.get(i);
                List<Bounds> exclusions = occupied.stream().filter(box -> intersects(park.bounds, box)).toList();
                CampusLandscape.TreeClearance clearance = exclusions.isEmpty() ? null : (a, l) -> {
                    int x = park.bounds.minX + (park.vertical() ? a + park.halfWidth() : l + park.halfLength());
                    int z = park.bounds.minZ + (park.vertical() ? l + park.halfLength() : a + park.halfWidth());
                    for (Bounds box : exclusions) if (near(box, x, z, CampusTreeShapes.radius(true))) return false;
                    return true;
                };
                styles.put(park, new ParkDetail(i + (polished ? 101 : 1), clearance));
            }
            return Map.copyOf(styles);
        }

        private Map<Long, List<Tree>> plantGroves() {
            int r = CampusTreeShapes.radius(true);
            Map<Long, List<Tree>> byTile = new HashMap<>();
            int spacing = polished ? 11 : 14;
            for (int gz = gardenStart(campusBounds.minZ, bounds().minZ, 14, spacing); gz < campusBounds.maxZ - 12; gz += spacing) {
                for (int gx = gardenStart(campusBounds.minX, bounds().minX, 14, spacing); gx < campusBounds.maxX - 12; gx += spacing) {
                    int seed = CampusLandscape.treeSeed(gx, gz, 61);
                    int density = Math.floorMod(CampusLandscape.treeSeed(Math.floorDiv(gx, 56), Math.floorDiv(gz, 56), 41), 10);
                    int threshold = polished ? (density >= 4 ? 7 : 3) : (density >= 4 ? 4 : 1);
                    if (Math.floorMod(seed, 12) >= threshold) continue;
                    // Keep polished crowns disjoint even at the nearest two jittered centers.
                    int jitter = polished ? 1 : 3, spread = jitter * 2 + 1;
                    int x = gx + Math.floorMod(seed >>> 5, spread) - jitter;
                    int z = gz + Math.floorMod(seed >>> 14, spread) - jitter;
                    boolean fits = true;
                    for (int dz = -r; dz <= r && fits; dz++) for (int dx = -r; dx <= r; dx++) {
                        if (!openLawn(tile(x + dx, z + dz), x + dx, z + dz)) { fits = false; break; }
                    }
                    if (fits) index(byTile, new Bounds(x - r, z - r, x + r, z + r), new Tree(x, z));
                }
            }
            byTile.replaceAll((key, trees) -> List.copyOf(trees));
            return Map.copyOf(byTile);
        }

        private static boolean near(Bounds box, int x, int z, int margin) {
            return x >= box.minX - margin && x <= box.maxX + margin && z >= box.minZ - margin && z <= box.maxZ + margin;
        }
        private boolean openLawn(Local local, int x, int z) {
            if (authoredCourtAt(local, x, z)) return false;
            if (polished) return !quietLawn(x, z) && remainingLawn(local, x, z);
            if (local == null || !onIsland(local, x, z) || edgeDistance(x, z) < 4 || AE_BOUNDS.contains(x, z)
                    || streetAt(local, x, z) != null || gardenSurface(x, z) != null) return false;
            for (Plot plot : local.plots) if (courtBounds(plot, courts).contains(x, z)) return false;
            for (Workshop pad : Holder.PLAN.workshops) if (pad.contains(x, z)) return false;
            for (Landscape park : local.landscapes) if (park.contains(x, z)) return false;
            for (Tree tree : local.trees) if (Math.abs(x - tree.x) <= 2 && Math.abs(z - tree.z) <= 2) return false;
            for (Lamp lamp : local.lamps) if (Math.abs(x - lamp.x) <= 2 && Math.abs(z - lamp.z) <= 2) return false;
            return true;
        }

        /** Only unoccupied grass columns; Plot.bounds is the catalog's full machine/module envelope. */
        private boolean remainingLawn(Local local, int x, int z) {
            if (authoredCourtAt(local, x, z)) return false;
            if (local == null || !onIsland(local, x, z) || edgeDistance(x, z) < 4 || AE_BOUNDS.contains(x, z)
                    || streetAt(local, x, z) != null || gardenSurface(x, z) != null) return false;
            boolean courtLawn = false;
            for (Plot plot : local.plots) {
                if (near(plot.bounds(), x, z, 2)) return false;
                if (courtBounds(plot, courts).contains(x, z)) {
                    if (!GREEN.equals(courtSurface(plot, x, z)) || frontTree(plot, x, z)
                            || courtDecoration(plot, x, 1, z) != null) return false;
                    courtLawn = true;
                }
            }
            for (Workshop pad : Holder.PLAN.workshops) if (pad.contains(x, z)) return false;
            // Courts replace the old park at these columns, including its now-hidden trees and lights.
            // Follow the same precedence as baseSurfaceBlock instead of excluding the buried reservation.
            if (courtLawn) return GREEN.equals(baseSurfaceBlock(x, z));
            for (Landscape landscape : local.landscapes) if (landscape.contains(x, z)) {
                if (landscape.park() || landscape.court() || landscape.strip()
                        || !GREEN.equals(landscape.surface(x, z, true, 0))
                        || landscape.above(x, 1, z, true, null) != null) return false;
            }
            for (Tree tree : local.trees) if (Math.abs(x - tree.x) <= CampusTreeShapes.radius(false)
                    && Math.abs(z - tree.z) <= CampusTreeShapes.radius(false)) return false;
            for (Lamp lamp : local.lamps) if (Math.abs(x - lamp.x) <= 3 && Math.abs(z - lamp.z) <= 3) return false;
            return GREEN.equals(baseSurfaceBlock(x, z));
        }

        private static int gardenStart(int border, int origin, int margin, int spacing) {
            return border + margin + Math.floorMod(origin - border, spacing);
        }
        private Map<Long, List<LawnBed>> plantLawnBeds() {
            Map<Long, List<LawnBed>> byTile = new HashMap<>();
            for (int gz = gardenStart(campusBounds.minZ, bounds().minZ, 12, 19); gz < campusBounds.maxZ - 10; gz += 19)
                for (int gx = gardenStart(campusBounds.minX, bounds().minX, 12, 19); gx < campusBounds.maxX - 10; gx += 19) {
                    int seed = CampusLandscape.treeSeed(gx, gz, 89);
                    if (Math.floorMod(seed, 4) != 0) continue;
                    int x = gx + Math.floorMod(seed >>> 5, 7) - 3;
                    int z = gz + Math.floorMod(seed >>> 14, 7) - 3;
                    // Try both orientations so narrow court grass bands can receive a complete bed.
                    for (boolean vertical : new boolean[]{(seed & 1) == 0, (seed & 1) != 0}) {
                        LawnBed bed = new LawnBed(x, z, vertical, seed);
                        Bounds area = bed.bounds();
                        boolean fits = true;
                        for (int pz = area.minZ - 1; pz <= area.maxZ + 1 && fits; pz++)
                            for (int px = area.minX - 1; px <= area.maxX + 1; px++) {
                                if (quietLawn(px, pz) || !remainingLawn(tile(px, pz), px, pz)) { fits = false; break; }
                                for (Tree tree : groves.getOrDefault(tileKey(px, pz), List.of()))
                                    if (Math.abs(px - tree.x) <= CampusTreeShapes.radius(true) + 1
                                            && Math.abs(pz - tree.z) <= CampusTreeShapes.radius(true) + 1) {
                                        fits = false; break;
                                    }
                                if (!fits) break;
                            }
                        if (fits) { index(byTile, area, bed); break; }
                    }
                }
            byTile.replaceAll((key, beds) -> List.copyOf(beds));
            return Map.copyOf(byTile);
        }

        private LawnBed lawnBedAt(int x, int z) {
            for (LawnBed bed : lawnBeds.getOrDefault(tileKey(x, z), List.of()))
                if (bed.contains(x, z)) return bed;
            return null;
        }

        private String polishedLawnAbove(int x, int y, int z) {
            LawnBed bed = lawnBedAt(x, z);
            if (bed != null) return bed.above(x, y, z);
            boolean woodland = false;
            for (Tree tree : groves.getOrDefault(tileKey(x, z), List.of())) {
                int dx = x - tree.x, dz = z - tree.z, seed = CampusLandscape.treeSeed(tree.x, tree.z, 61);
                String block = CampusTreeShapes.above(dx, y, dz, seed, true);
                if (block != null) return block;
                if (CampusTreeShapes.above(dx, 1, dz, seed, true) != null
                        || CampusTreeShapes.above(dx, 2, dz, seed, true) != null) return null;
                woodland |= Math.abs(dx) <= 4 && Math.abs(dz) <= 4;
            }
            int habitat = woodland ? 1 : 0;
            if (woodland || CampusGroundCover.above(x, 1, z, 167, habitat) != null)
                return CampusGroundCover.above(x, y, z, 167, habitat);
            // A second coherent meadow layer fills sparse pockets, reserving both halves together.
            return CampusGroundCover.above(x, y, z, 293, 0);
        }

        private int polishedLawnTop(int x, int z) {
            int top = 0;
            for (Tree tree : groves.getOrDefault(tileKey(x, z), List.of()))
                top = Math.max(top, CampusTreeShapes.top(x - tree.x, z - tree.z,
                        CampusLandscape.treeSeed(tree.x, tree.z, 61), true));
            for (int y = 2; y > top; y--) if (polishedLawnAbove(x, y, z) != null) return y;
            return top;
        }
        private int edgeDistance(int x, int z) {
            return Math.min(edgeX(x), edgeZ(z));
        }
        private int edgeX(int x) { return Math.min(x - campusBounds.minX, campusBounds.maxX - x); }
        private int edgeZ(int z) { return Math.min(z - campusBounds.minZ, campusBounds.maxZ - z); }
        private String fence(int x, int z) {
            int mask = (edgeDistance(x, z - 1) == 0 ? 1 : 0) | (edgeDistance(x + 1, z) == 0 ? 2 : 0)
                    | (edgeDistance(x, z + 1) == 0 ? 4 : 0) | (edgeDistance(x - 1, z) == 0 ? 8 : 0);
            return WoodlandDetails.fence(mask);
        }

        public String surfaceBlock(int x, int z) {
            String block = terrainSurfaceBlock(x, z);
            return refinedLighting ? WoodlandDetails.refinedDecoration(block) : block;
        }

        private String terrainSurfaceBlock(int x, int z) {
            if (authoredCourtAt(tile(x, z), x, z)) return GREEN;
            if (polished) {
                LawnBed bed = lawnBedAt(x, z);
                if (bed != null) return bed.rim(x, z) ? STONE : WoodlandDetails.TREE_SOIL;
            }
            return baseSurfaceBlock(x, z);
        }

        private String baseSurfaceBlock(int x, int z) {
            Local local = tile(x, z);
            if (!detailed) return PlannedCampus.surfaceBlock(local, courts, x, z);
            if (!PlannedCampus.hasTerrain(local, x, z)) return "minecraft:air";
            if (edgeDistance(x, z) == 0) return WHITE;
            if (AE_BOUNDS.contains(x, z)) return aeSurface(x, z);
            Street access = fittedAccessAt(local, x, z);
            if (access != null && access.halfWidth <= 4 && edgeDistance(x, z) >= 12)
                return streetSurface(access, x, z, local.streets);
            for (Plot plot : local.plots) {
                if (frameEdge(plot, x, z)) return QUARTZ;
                if (plot.contains(x, z)) return PALE;
                if (courtBounds(plot, courts).contains(x, z)) return courtSurface(plot, x, z);
            }
            for (Workshop pad : Holder.PLAN.workshops) if (pad.contains(x, z))
                return PlannedCampus.surfaceBlock(local, courts, x, z);
            if (access != null) {
                String road = refinedStreetSurface(local, access, x, z);
                if (GREEN.equals(road)) for (Tree tree : local.trees) {
                    String bed = WoodlandDetails.treeBed(x - tree.x, z - tree.z);
                    if (bed != null) return bed;
                }
                return road;
            }
            for (Landscape landscape : local.landscapes) if (landscape.contains(x, z)) {
                ParkDetail detail = parks.get(landscape);
                return landscape.surface(x, z, true, detail == null ? 0 : detail.style);
            }
            String garden = gardenSurface(x, z);
            return garden == null ? GREEN : garden;
        }

        private String courtSurface(Plot plot, int x, int z) {
            var west = westEntrances.get(plot);
            if (west != null ? x >= west.x() - 1 && x < plot.x && Math.abs(z - west.z()) <= 2
                    : z < plot.z && Math.abs(x - plot.signX()) <= 2) return PALE;
            if ((x == plot.x - 2 || x == plot.maxX() + 2) && z >= plot.z && z <= plot.maxZ()
                    || z == plot.maxZ() + 2 && x >= plot.x && x <= plot.maxX())
                return accent(plot.theme);
            return GREEN;
        }

        private String refinedStreetSurface(Local local, Street street, int x, int z) {
            int ex = edgeX(x), ez = edgeZ(z), edge = Math.min(ex, ez);
            if (edge <= 2) return WoodlandDetails.PAVERS;
            // Wrap the perimeter road into a curve rather than leaving four clipped crossings.
            if (ex < 22 && ez < 22) {
                double lane = Math.abs(Math.hypot(22 - ex, 22 - ez) - 11.5);
                if (lane < .55) return WHITE;
                if (lane < 4) return BLACK;
                return lane < 5.4 ? WHITE : lane < 8 ? STONE : GREEN;
            }
            if (edge < 12) {
                boolean vertical = ex < ez;
                int d = Math.abs(edge - 11);
                if (d >= 8) return GREEN;
                if (d >= 6) return PALE;
                if (d == 5) return STONE;
                if (d == 4) return WHITE;
                if (d == 0 && fold(vertical ? z : x) % 12 < 6) {
                    for (Street other : local.streets) if (other.vertical != vertical && other.halfWidth > 4
                            && other.contains(x, z) && other.distance(x, z) < other.halfWidth - 2) return BLACK;
                    return WHITE;
                }
                return BLACK;
            }
            return streetSurface(street, x, z, local.streets, true);
        }

        public String foundationBlockAt(int x, int y, int z) {
            String block = terrainFoundationBlockAt(x, y, z);
            return refinedLighting ? WoodlandDetails.refinedDecoration(block) : block;
        }

        private String terrainFoundationBlockAt(int x, int y, int z) {
            if (authoredCourtAt(tile(x, z), x, z)) return null;
            if (!detailed || y >= 0 || !hasTerrain(x, z)) return PlannedCampus.foundationBlockAt(x, y, z);
            if (edgeDistance(x, z) == 0) return WHITE;
            Local local = tile(x, z);
            for (Landscape park : local.landscapes) if (park.contains(x, z)) {
                ParkDetail detail = parks.get(park);
                if (detail != null) return park.foundation(x, y, z, detail.style);
            }
            return extended && edgeColumn(x, z) ? null : PlannedCampus.foundationBlockAt(x, y, z);
        }

        private String courtDecoration(Plot plot, int x, int y, int z) {
            return refinedLighting ? CampusLandscape.refinedPathLights(x, y, z,
                    (px, py, pz) -> originalCourtDecoration(plot, px, py, pz))
                    : originalCourtDecoration(plot, x, y, z);
        }

        private String refinedLandscapeLight(Local local, int x, int y, int z) {
            if (!refinedLighting) return null;
            if (alignedGrounds) {
                Street access = fittedAccessAt(local, x, z);
                if (access != null && access.halfWidth <= 4) return null;
            }
            for (Landscape landscape : local.landscapes) if (fixtureLandscapeContains(landscape, x, z)) {
                String block = CampusLandscape.refinedPathLightAt(x, y, z,
                        (px, py, pz) -> landscape.above(px, py, pz, true, parks.get(landscape)),
                        landscape.across(x, z) > 0 ? 1 : 0);
                if (block != null) return block;
            }
            return null;
        }

        private boolean fixtureLandscapeContains(Landscape landscape, int x, int z) {
            return refinedLighting ? near(landscape.bounds, x, z, 1) : landscape.contains(x, z);
        }

        private String originalCourtDecoration(Plot plot, int x, int y, int z) {
            if (authoredCourts) return null;
            if (westEntrances.containsKey(plot)) {
                int dz = Math.abs(z - plot.controllerZ());
                if (x == plot.x - 7 && dz == 6) return WoodlandDetails.pathLight(y);
                if (y == 1 && x == plot.x - 6 && dz >= 8 && dz <= 14)
                    return WoodlandDetails.hedge(dz, 8, 14);
                return null;
            }
            if (frontTree(plot, x, z)) return courtyardDecoration(plot, x, y, z);
            if (y != 1) return null;
            Bounds court = courtBounds(plot, courts);
            if (plot.x - 3 >= court.minX && plot.maxX() + 3 <= court.maxX()) {
                if (x == plot.x - 3 || x == plot.maxX() + 3)
                    return WoodlandDetails.hedge(z, plot.z + 3, plot.maxZ() - 3);
            }
            if (z == plot.maxZ() + 3) return WoodlandDetails.hedge(x, plot.x + 3, plot.maxX() - 3);
            if (z == plot.z - 6 && !frontTree(plot, x, z)) {
                int half = Math.min(plot.signX() - plot.x(), plot.maxX() - plot.signX());
                if (plot.width() >= 96) {
                    if (x <= plot.x + 8 || x >= plot.maxX() - 8) return null;
                    half -= 7;
                }
                return WoodlandDetails.hedge(Math.abs(x - plot.signX()), 5, half - 2);
            }
            return null;
        }

        public String blockAboveAt(PlotSettings settings, int x, int y, int z) {
            String block = terrainBlockAboveAt(settings, x, y, z);
            return refinedLighting ? WoodlandDetails.refinedDecoration(block) : block;
        }

        private String terrainBlockAboveAt(PlotSettings settings, int x, int y, int z) {
            Local local = tile(x, z);
            if (!detailed) return onNewWalk(x, z) ? null : PlannedCampus.blockAboveAt(local, courts, settings, x, y, z);
            if (y <= 0 || !PlannedCampus.hasTerrain(local, x, z)) return null;
            if (edgeDistance(x, z) == 0) return y == 1 ? fence(x, z) : null;
            for (Plot plot : local.plots) if (plot.contains(x, z) || frameEdge(plot, x, z))
                return plotAbove(plot, settings, x, y, z, elevations.getOrDefault(plot, 0));
            if (authoredCourtAt(local, x, z)) return null;
            if (streetLighting != null) for (Lamp lamp : cityLamps.getOrDefault(tileKey(x, z), List.of())) {
                if (cityLightTop(lamp, x, z) > 0) return cityLightBlock(lamp, x, y, z);
            }
            String pathLight = refinedLandscapeLight(local, x, y, z);
            if (pathLight != null) return pathLight;
            Street access = fittedAccessAt(local, x, z);
            if (access != null && access.halfWidth <= 4) return null;
            if (quietLawn(x, z)) return y <= 2 ? CampusGroundCover.above(x, y, z, 167, 0) : null;
            if (polished && remainingLawn(local, x, z)) return polishedLawnAbove(x, y, z);
            for (Plot plot : local.plots) if (courtBounds(plot, courts).contains(x, z))
                return courtDecoration(plot, x, y, z);
            if (AE_BOUNDS.contains(x, z)) return null;
            for (Workshop pad : Holder.PLAN.workshops) if (pad.contains(x, z)) return null;
            for (Landscape landscape : local.landscapes) if (landscape.contains(x, z))
                return landscape.above(x, y, z, true, parks.get(landscape));
            if (streetLighting == null) for (Lamp lamp : local.lamps) {
                int dx = x - lamp.x, dz = z - lamp.z;
                if (refinedLighting) {
                    String lit = WoodlandDetails.refinedCityStreetLight(lamp.vertical ? dz : dx,
                            (lamp.vertical ? dx : dz) * lamp.inward, y, 14, 3);
                    if (lit != null) return WoodlandDetails.orientCityLight(lit, lamp.vertical, lamp.inward);
                    continue;
                }
                String lit = WoodlandDetails.streetLight(lamp.vertical ? dz : dx,
                        (lamp.vertical ? dx : dz) * lamp.inward, y, Math.floorMod(lamp.x + lamp.z, 48) < 24);
                if (lit != null) return lamp.vertical ? lit : CampusLandscape.swapHorizontalAxis(lit);
            }
            for (Tree tree : local.trees) {
                String block = treeBlock(x - tree.x, y, z - tree.z, CampusLandscape.treeSeed(tree.x, tree.z, 31));
                if (block != null) return block;
            }
            if (access != null) {
                if (streetLighting != null) return null;
                if (y != 1 || access.distance(x, z) != access.halfWidth - 2 || edgeDistance(x, z) < 3) return null;
                for (Lamp lamp : local.lamps) if (lamp.vertical == access.vertical) {
                    int a = access.vertical ? z - lamp.z : x - lamp.x;
                    int b = access.vertical ? x - lamp.x : z - lamp.z;
                    int side = a < 0 ? -1 : 1;
                    if (Math.abs(b) <= 3 && access.distance(lamp.x, lamp.z) >= access.halfWidth - 6
                            && awayFromJunction(local, lamp.x + (access.vertical ? 0 : side * 8),
                                    lamp.z + (access.vertical ? side * 8 : 0), access, 7)) {
                        String shrub = WoodlandDetails.hedge(Math.abs(a), 4, 8);
                        if (shrub != null) return shrub;
                    }
                }
                return null;
            }
            if (gardenSurface(x, z) != null) {
                Local gardenLocal = streetLighting == null ? local : new Local(local.plots, local.streets,
                        local.trees, List.of(), local.landscapes, local.islands);
                return PlannedCampus.blockAboveAt(gardenLocal, courts, settings, x, y, z);
            }
            for (Tree tree : groves.getOrDefault(tileKey(x, z), List.of())) {
                int dx = x - tree.x, dz = z - tree.z, seed = CampusLandscape.treeSeed(tree.x, tree.z, 61);
                String block = CampusTreeShapes.above(dx, y, dz, seed, true);
                if (block != null) return block;
                if (y <= 2 && (CampusTreeShapes.above(dx, 1, dz, seed, true) != null
                        || CampusTreeShapes.above(dx, 2, dz, seed, true) != null)) return null;
            }
            return y <= 2 ? CampusGroundCover.above(x, y, z, 167, 0) : null;
        }

        public int maxDecorationYAt(PlotSettings settings, int x, int z) {
            Local local = tile(x, z);
            if (!detailed) return onNewWalk(x, z) ? 0 : PlannedCampus.maxDecorationYAt(local, courts, settings, x, z);
            if (!PlannedCampus.hasTerrain(local, x, z)) return 0;
            if (edgeDistance(x, z) == 0) return 1;
            for (Plot plot : local.plots) if (plot.contains(x, z) || frameEdge(plot, x, z))
                return plotTop(plot, settings, x, z, elevations.getOrDefault(plot, 0));
            if (authoredCourtAt(local, x, z)) return 0;
            if (streetLighting != null) {
                int lampTop = 0;
                for (Lamp lamp : cityLamps.getOrDefault(tileKey(x, z), List.of()))
                    lampTop = Math.max(lampTop, cityLightTop(lamp, x, z));
                if (lampTop > 0) return lampTop;
            }
            if (refinedLandscapeLight(local, x, WoodlandDetails.REFINED_PATH_HEIGHT, z) != null) {
                // Use the same ordered production sampler, including intentional AIR for removed stems.
                for (int y = CampusLandscape.height(); y > 0; y--) {
                    String block = terrainBlockAboveAt(settings, x, y, z);
                    if (block != null && !block.equals("minecraft:air")) return y;
                }
                return 0;
            }
            Street access = fittedAccessAt(local, x, z);
            if (access != null && access.halfWidth <= 4) return 0;
            if (quietLawn(x, z)) return CampusGroundCover.maxHeight();
            if (polished && remainingLawn(local, x, z)) return polishedLawnTop(x, z);
            for (Plot plot : local.plots) if (courtBounds(plot, courts).contains(x, z)) {
                if (refinedLighting) {
                    for (int y = Math.max(CampusTreeShapes.maxHeight(), WoodlandDetails.REFINED_PATH_HEIGHT); y > 0; y--)
                        if (courtDecoration(plot, x, y, z) != null) return y;
                    return 0;
                }
                if (westEntrances.containsKey(plot) && x == plot.x - 7 && Math.abs(z - plot.controllerZ()) == 6) return 9;
                if (!westEntrances.containsKey(plot) && frontTree(plot, x, z)) return CampusTreeShapes.maxHeight();
                return courtDecoration(plot, x, 1, z) == null ? 0 : 1;
            }
            if (AE_BOUNDS.contains(x, z)) return 0;
            for (Workshop pad : Holder.PLAN.workshops) if (pad.contains(x, z)) return 0;
            for (Landscape landscape : local.landscapes) if (landscape.contains(x, z))
                return landscape.detailedTop(x, z, parks.get(landscape));
            int top = 2;
            for (Tree tree : local.trees) top = Math.max(top, CampusTreeShapes.top(x - tree.x, z - tree.z,
                    CampusLandscape.treeSeed(tree.x, tree.z, 31), false));
            if (streetLighting == null) for (Lamp lamp : local.lamps) {
                int along = lamp.vertical ? z - lamp.z : x - lamp.x;
                int across = (lamp.vertical ? x - lamp.x : z - lamp.z) * lamp.inward;
                if (refinedLighting) {
                    for (int y = 14; y > top; y--) if (WoodlandDetails.refinedCityStreetLight(along, across, y, 14, 3) != null) {
                        top = y;
                        break;
                    }
                } else if (along == 0 && across >= 0 && across <= 2) top = Math.max(top, WoodlandDetails.STREET_LIGHT_HEIGHT);
            }
            for (Tree tree : groves.getOrDefault(tileKey(x, z), List.of()))
                top = Math.max(top, CampusTreeShapes.top(x - tree.x, z - tree.z, CampusLandscape.treeSeed(tree.x, tree.z, 61), true));
            return top;
        }
    }
    private static Local local(int x, int z) { return Holder.PLAN.index.get(tileKey(x, z)); }
    private static long tileKey(int x, int z) { return key(Math.floorDiv(x, TILE), Math.floorDiv(z, TILE)); }
    private static long key(int x, int z) {
        long value = (long) x << 32 ^ (z & 0xffffffffL);
        value = (value ^ (value >>> 33)) * 0xff51afd7ed558ccdL;
        value = (value ^ (value >>> 33)) * 0xc4ceb9fe1a85ec53L;
        return value ^ (value >>> 33);
    }
    private static JsonObject catalog() {
        var stream = PlannedCampus.class.getResourceAsStream(CATALOG);
        if (stream == null) throw new IllegalStateException("Missing planned campus machine catalog");
        try (var reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
            return JsonParser.parseReader(reader).getAsJsonObject();
        } catch (java.io.IOException error) { throw new IllegalStateException("Cannot load campus catalog", error); }
    }
    private static List<Machine> machines(JsonObject catalog) {
        List<Machine> result = new ArrayList<>();
        Set<String> ids = new LinkedHashSet<>();
        for (var element : catalog.getAsJsonArray("reservations")) {
            JsonObject json = element.getAsJsonObject();
            var size = json.getAsJsonArray("size"); var anchor = json.getAsJsonArray("groundOffset");
            String id = json.get("id").getAsString(), stage = json.get("stage").getAsString();
            int w = size.get(0).getAsInt(), h = size.get(1).getAsInt(), d = size.get(2).getAsInt();
            int cx = anchor.get(0).getAsInt(), cy = anchor.get(1).getAsInt(), cz = anchor.get(2).getAsInt();
            if (!ids.add(id) || w < 1 || h < 1 || d < 1 || cx < 0 || cx >= w || cy < 0 || cy >= h || cz < 0 || cz >= d
                    || !json.get("frontFacing").getAsString().equals("north")) throw new IllegalArgumentException("Invalid planned machine " + id);
            int tier = json.get("placementTier").getAsInt();
            int copies = json.get("copies").getAsInt();
            if (copies < 1 || copies > 16 || tier < 0 || tier > 14) throw new IllegalArgumentException("Invalid campus allocation " + id);
            for (int slot = 0; slot < copies; slot++) result.add(new Machine(id, stage, tier, w, h, d, cx, cy, cz,
                    json.get("patternResource").getAsString(), slot, json.get("theme").getAsString(),
                    json.has("displayNameKey") ? json.get("displayNameKey").getAsString() : ""));
        }
        return List.copyOf(result);
    }
    private static Bounds expand(Bounds bounds, int margin) {
        return new Bounds(bounds.minX - margin, bounds.minZ - margin, bounds.maxX + margin, bounds.maxZ + margin);
    }
    private static Bounds streetBounds(Street street) {
        int lower = street.axis - street.halfWidth + (street.centered ? 1 : 0), upper = street.axis + street.halfWidth - 1;
        return street.vertical ? new Bounds(lower, street.start, upper, street.end)
                : new Bounds(street.start, lower, street.end, upper);
    }
    private static boolean intersects(Bounds a, Bounds b) {
        return a.minX <= b.maxX && a.maxX >= b.minX && a.minZ <= b.maxZ && a.maxZ >= b.minZ;
    }
    private static boolean encloses(Bounds outer, Bounds inner) {
        return outer.minX <= inner.minX && outer.minZ <= inner.minZ && outer.maxX >= inner.maxX && outer.maxZ >= inner.maxZ;
    }
    /** Maximal empty rectangles retain both dimensions; no machine borrows another machine's depth. */
    private static List<Bounds> subtract(List<Bounds> free, Bounds used) {
        Set<Bounds> fragments = new LinkedHashSet<>();
        for (Bounds bounds : free) {
            if (!intersects(bounds, used)) { fragments.add(bounds); continue; }
            if (used.minX > bounds.minX) fragments.add(new Bounds(bounds.minX, bounds.minZ, used.minX - 1, bounds.maxZ));
            if (used.maxX < bounds.maxX) fragments.add(new Bounds(used.maxX + 1, bounds.minZ, bounds.maxX, bounds.maxZ));
            if (used.minZ > bounds.minZ) fragments.add(new Bounds(bounds.minX, bounds.minZ, bounds.maxX, used.minZ - 1));
            if (used.maxZ < bounds.maxZ) fragments.add(new Bounds(bounds.minX, used.maxZ + 1, bounds.maxX, bounds.maxZ));
        }
        List<Bounds> result = new ArrayList<>(fragments);
        result.removeIf(inner -> fragments.stream().anyMatch(outer -> !outer.equals(inner) && encloses(outer, inner)));
        return result;
    }
    private static void serviceRing(List<Street> streets, Bounds court, int north, int side, int south) {
        addStreet(streets, new Street(false, court.minZ + north / 2, court.minX, court.maxX, north / 2));
        addStreet(streets, new Street(true, court.minX + side / 2, court.minZ, court.maxZ, side / 2));
        addStreet(streets, new Street(true, court.maxX + 1 - side / 2, court.minZ, court.maxZ, side / 2));
        addStreet(streets, new Street(false, court.maxZ + 1 - south / 2, court.minX, court.maxX, south / 2));
    }
    /** Largest coherent gardens first; unlike maximal packing spaces, these rectangles never overlap. */
    private static List<Bounds> gardenRectangles(List<Bounds> free) {
        List<Bounds> pending = new ArrayList<>(free), gardens = new ArrayList<>();
        Comparator<Bounds> order = Comparator.comparingInt((Bounds bounds) -> bounds.width() * bounds.depth()).reversed()
                .thenComparing(Comparator.comparingInt((Bounds bounds) -> Math.min(bounds.width(), bounds.depth())).reversed())
                .thenComparingInt(Bounds::minX).thenComparingInt(Bounds::minZ);
        while (!pending.isEmpty()) {
            Bounds garden = pending.stream().min(order).orElseThrow();
            gardens.add(garden); pending = subtract(pending, garden);
        }
        return List.copyOf(gardens);
    }
    private static List<Street> backbone(int half, List<Workshop> pads) {
        List<Street> streets = new ArrayList<>();
        // Every boulevard is a 64-block public reservation: road, planted belts and four-block outer walks.
        for (int axis : new int[] {0, -400, 400}) {
            int roadHalf = axis == 0 ? 16 : 12;
            addStreet(streets, new Street(true, axis, -half, half - 1, roadHalf));
            addStreet(streets, new Street(false, axis, -half, half - 1, roadHalf));
            for (int edge : new int[] {axis - 30, axis + 30}) {
                addStreet(streets, new Street(true, edge, -half, half - 1, 2));
                addStreet(streets, new Street(false, edge, -half, half - 1, 2));
            }
        }
        for (int axis : new int[] {-half + 12, half - 12}) {
            addStreet(streets, new Street(true, axis, -half, half - 1, 12));
            addStreet(streets, new Street(false, axis, -half, half - 1, 12));
        }
        for (Workshop pad : pads) {
            int axis = pad.z < 0 ? pad.z + pad.depth + 2 : pad.z - 2;
            addStreet(streets, new Street(false, axis, Math.min(0, pad.x - 4), Math.max(0, pad.x + pad.width + 3), 2));
        }
        serviceRing(streets, expand(AE_BOUNDS, 4), 4, 4, 4);
        for (Workshop pad : pads) serviceRing(streets, expand(new Bounds(pad.x, pad.z, pad.x + pad.width - 1, pad.z + pad.depth - 1), 4), 4, 4, 4);
        for (Garden garden : AE_GARDENS) serviceRing(streets, expand(garden.bounds(), 4), 4, 4, 4);
        return streets;
    }
    private static List<Bounds> greenBuffers(int half) {
        List<Bounds> buffers = new ArrayList<>();
        for (int axis : new int[] {0, -400, 400}) {
            buffers.add(new Bounds(axis - 32, -half + 24, axis + 31, half - 25));
            buffers.add(new Bounds(-half + 24, axis - 32, half - 25, axis + 31));
        }
        return buffers;
    }
    private static List<Bounds> coreReservations(List<Workshop> pads) {
        List<Bounds> core = new ArrayList<>(); core.add(expand(AE_BOUNDS, 4));
        for (Workshop pad : pads) core.add(expand(new Bounds(pad.x, pad.z, pad.x + pad.width - 1, pad.z + pad.depth - 1), 4));
        for (Garden garden : AE_GARDENS) core.add(expand(garden.bounds(), 4));
        return core;
    }
    /** Progression changes the actual allowed radius, rather than leaving all machines next to AE. */
    private static int minimumRadius(int tier) {
        return switch (tier) {
            case 4 -> 160; case 5 -> 180; case 6 -> 200; case 7 -> 220; case 8 -> 240;
            case 9 -> 400; case 10 -> 450; case 11 -> 500; case 12 -> 570; case 13 -> 640; case 14 -> 700;
            default -> 0;
        };
    }
    private static boolean better(Candidate a, Candidate b) {
        if (b == null) return true;
        if (a.radius != b.radius) return a.radius < b.radius;
        if (a.taxi != b.taxi) return a.taxi < b.taxi;
        if (a.slack != b.slack) return a.slack < b.slack;
        if (a.waste != b.waste) return a.waste < b.waste;
        return a.court.minX != b.court.minX ? a.court.minX < b.court.minX : a.court.minZ < b.court.minZ;
    }
    private static boolean better(Connection a, Connection b) {
        if (b == null) return true;
        if (a.length != b.length) return a.length < b.length;
        if (a.orientation != b.orientation) return a.orientation < b.orientation;
        if (a.edge != b.edge) return a.edge < b.edge;
        return a.target < b.target;
    }
    /** A free rectangle edge meets a previously connected court or road; join only the nearest such contact. */
    private static Connection connect(Bounds court, Bounds free, List<Street> streets) {
        Connection best = null;
        for (int side = 0; side < 4; side++) {
            boolean vertical = side < 2, low = side == 0 || side == 2;
            int edge = vertical ? (low ? court.minX : court.maxX) : low ? court.minZ : court.maxZ;
            int freeEdge = vertical ? (low ? free.minX : free.maxX) : low ? free.minZ : free.maxZ;
            if (edge != freeEdge) continue;
            int courtStart = vertical ? court.minZ : court.minX, courtEnd = vertical ? court.maxZ : court.maxX;
            int freeStart = vertical ? free.minZ : free.minX, freeEnd = vertical ? free.maxZ : free.maxX;
            for (Street street : streets) {
                Bounds road = streetBounds(street);
                int contact = vertical ? (low ? road.maxX : road.minX) : low ? road.maxZ : road.minZ;
                if (contact != edge + (low ? -1 : 1)) continue;
                int start = Math.max(freeStart, vertical ? road.minZ : road.minX);
                int end = Math.min(freeEnd, vertical ? road.maxZ : road.maxX);
                if (start > end) continue;
                int target = Math.max(start, Math.min(end, courtStart));
                int origin = Math.max(courtStart, Math.min(courtEnd, target)), length = Math.abs(target - origin);
                Street branch = length == 0 ? null : new Street(vertical, edge + (low ? 2 : -1), Math.min(target, origin), Math.max(target, origin), 2);
                Connection candidate = new Connection(branch, length, vertical ? 0 : 1, edge, target);
                if (better(candidate, best)) best = candidate;
            }
        }
        if (best == null) throw new IllegalStateException("Campus court has no connected packing edge");
        return best;
    }
    private static Packing pack(List<Machine> machines, List<Workshop> pads, int half) {
        List<Street> streets = backbone(half, pads);
        List<Bounds> buffers = greenBuffers(half), core = coreReservations(pads);
        List<Bounds> free = new ArrayList<>(List.of(new Bounds(-half + 24, -half + 24, half - 25, half - 25)));
        for (Bounds buffer : buffers) free = subtract(free, buffer);
        for (Street street : streets) free = subtract(free, streetBounds(street));
        for (Bounds reservation : core) free = subtract(free, reservation);
        List<Bounds> publicGreen = new ArrayList<>(buffers);
        for (Street street : streets) publicGreen = subtract(publicGreen, streetBounds(street));
        for (Bounds reservation : core) publicGreen = subtract(publicGreen, reservation);
        List<Placement> placements = new ArrayList<>();
        for (Machine machine : machines) {
            int width = machine.width + 16, depth = machine.depth + 20; Candidate best = null;
            for (Bounds space : free) {
                if (width > space.width() || depth > space.depth()) continue;
                for (int x : new int[] {space.minX, space.maxX - width + 1}) for (int z : new int[] {space.minZ, space.maxZ - depth + 1}) {
                    int cx = Math.abs(2 * x + width - 1), cz = Math.abs(2 * z + depth - 1);
                    if (Math.max(cx, cz) < 2 * minimumRadius(machine.tier)) continue;
                    Candidate candidate = new Candidate(new Bounds(x, z, x + width - 1, z + depth - 1), space, Math.max(cx, cz), cx + cz,
                            Math.min(space.width() - width, space.depth() - depth), space.width() * space.depth() - width * depth);
                    if (better(candidate, best)) best = candidate;
                }
            }
            if (best == null) return null;
            Connection connection = connect(best.court, best.free, streets);
            free = subtract(free, best.court);
            if (connection.street != null) { addStreet(streets, connection.street); free = subtract(free, streetBounds(connection.street)); }
            serviceRing(streets, best.court, 4, 4, 4);
            placements.add(new Placement(machine, best.court));
        }
        List<Bounds> greenways = gardenRectangles(publicGreen), residuals = new ArrayList<>(greenways);
        residuals.addAll(gardenRectangles(free));
        return new Packing(List.copyOf(placements), List.copyOf(streets), List.copyOf(residuals), greenways, half, half);
    }
    private static Packing packing(List<Machine> machines, List<Workshop> pads) {
        List<Machine> ordered = machines.stream().sorted(Comparator.comparingInt(Machine::tier)
                .thenComparing(Comparator.comparingInt((Machine machine) -> (machine.width + 16) * (machine.depth + 20)).reversed())
                .thenComparing(Comparator.comparingInt((Machine machine) -> Math.max(machine.width, machine.depth)).reversed())
                .thenComparing(Machine::id).thenComparingInt(Machine::slotIndex)).toList();
        Packing packing = pack(ordered, pads, 1000);
        if (packing != null) return packing;
        throw new IllegalStateException("Campus catalog cannot fit the 2000-block park island");
    }
    private static void placeCourtyard(Placement placement, List<Plot> plots) {
        Machine machine = placement.machine; int x = placement.court.minX + 8, z = placement.court.minZ + 12;
        plots.add(new Plot(machine.id, machine.stage, x, z, machine.width, machine.height, machine.depth,
                x + machine.cx, machine.cy + 1, z + machine.cz, machine.pattern, machine.slotIndex, machine.theme,
                machine.displayNameKey));
    }
    private static void addStreet(List<Street> streets, Street street) { if (!streets.contains(street)) streets.add(street); }
    private static Plan build() {
        Plan frozen = FrozenCampusLayouts.load(FROZEN_LAYOUT, CATALOG, Plan.class);
        Map<Long, Local> index = new HashMap<>();
        frozen.index.forEach((tile, local) -> index.put(tile, new Local(List.copyOf(local.plots), List.copyOf(local.streets), List.copyOf(local.trees),
                List.copyOf(local.lamps), List.copyOf(local.landscapes), List.copyOf(local.islands))));
        return new Plan(List.copyOf(frozen.plots), List.copyOf(frozen.streets), List.copyOf(frozen.workshops),
                List.copyOf(frozen.districts), Map.copyOf(index), frozen.bounds, frozen.height, frozen.shared, Map.copyOf(frozen.tiers));
    }
    private static int gardenTheme(Bounds garden, List<Plot> plots) {
        int x = (garden.minX + garden.maxX) / 2, z = (garden.minZ + garden.maxZ) / 2;
        Plot nearest = null; long best = Long.MAX_VALUE;
        for (Plot plot : plots) {
            long dx = Math.max(0, Math.max(plot.x - x, x - plot.maxX()));
            long dz = Math.max(0, Math.max(plot.z - z, z - plot.maxZ()));
            long distance = dx * dx + dz * dz;
            if (distance < best) { best = distance; nearest = plot; }
        }
        return switch (nearest.theme) {
            case "chemistry" -> 0;
            case "computation" -> 2;
            case "metallurgy" -> 3;
            default -> 1;
        };
    }
    private static void reserveLandscape(List<Landscape> gardens, Bounds bounds, int variant) {
        int shortSide = Math.min(bounds.width(), bounds.depth());
        // 12..24-wide gaps become adjacent complete narrow galleries, never a single clipped canopy.
        if (shortSide > 11 && shortSide < 25) {
            if (bounds.width() <= bounds.depth()) {
                int split = bounds.minX + bounds.width() / 2;
                reserveLandscape(gardens, new Bounds(bounds.minX, bounds.minZ, split - 1, bounds.maxZ), variant);
                reserveLandscape(gardens, new Bounds(split, bounds.minZ, bounds.maxX, bounds.maxZ), variant);
            } else {
                int split = bounds.minZ + bounds.depth() / 2;
                reserveLandscape(gardens, new Bounds(bounds.minX, bounds.minZ, bounds.maxX, split - 1), variant);
                reserveLandscape(gardens, new Bounds(bounds.minX, split, bounds.maxX, bounds.maxZ), variant);
            }
            return;
        }
        gardens.add(new Landscape(bounds, variant));
    }
    private static boolean supported(List<Bounds> islands, int x, int z, int radius) {
        for (Bounds island : islands) if (island.contains(x - radius, z - radius) && island.contains(x + radius, z + radius)) return true;
        return false;
    }
    private static boolean awayFromJunction(Local local, int x, int z, Street owner, int margin) {
        for (Street street : local.streets) if (street.vertical != owner.vertical
                && street.distance(x, z) < street.halfWidth + margin && street.along(x, z) >= street.start - margin
                && street.along(x, z) <= street.end + margin) return false;
        return true;
    }
    private static boolean safeGarden(int x, int z, int radius, List<Plot> plots, List<Workshop> pads, List<Street> streets, Street owner) {
        if (x + radius >= AE_BOUNDS.minX && x - radius <= AE_BOUNDS.maxX
                && z + radius >= AE_BOUNDS.minZ && z - radius <= AE_BOUNDS.maxZ) return false;
        for (Plot plot : plots) {
            Bounds court = courtBounds(plot);
            if (x >= court.minX - radius && x <= court.maxX + radius
                    && z >= court.minZ - radius && z <= court.maxZ + radius) return false;
        }
        for (Workshop pad : pads) if (x >= pad.x - radius && x <= pad.x + pad.width - 1 + radius && z >= pad.z - radius && z <= pad.z + pad.depth - 1 + radius) return false;
        for (Street street : streets) if (street != owner && street.distance(x, z) < street.halfWidth + radius
                && street.along(x, z) >= street.start - radius && street.along(x, z) <= street.end + radius) return false;
        return true;
    }
    private static <T> void index(Map<Long, List<T>> map, Bounds bounds, T item) {
        for (int x = Math.floorDiv(bounds.minX, TILE); x <= Math.floorDiv(bounds.maxX, TILE); x++)
            for (int z = Math.floorDiv(bounds.minZ, TILE); z <= Math.floorDiv(bounds.maxZ, TILE); z++)
                map.computeIfAbsent(key(x, z), ignored -> new ArrayList<>()).add(item);
    }
}
