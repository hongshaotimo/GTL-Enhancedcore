package com.gtl.enhancedcore.common.world.plot;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** New fixtures for the refined woodland only; coordinates are relative to the existing terrain. */
final class WoodlandDetails {
    static final int STREET_LIGHT_HEIGHT = 11;
    static final int REFINED_PATH_HEIGHT = 10;
    static final String WHITE = "minecraft:white_concrete", PAVERS = "minecraft:polished_diorite";
    static final String TREE_RING = "minecraft:polished_deepslate", TREE_SOIL = "minecraft:coarse_dirt";
    private static final String CITY_BASE = "minecraft:polished_blackstone";
    private static final String CITY_POLE = "minecraft:polished_blackstone_brick_wall[up=true]";
    private static final String CITY_TRIM = "minecraft:polished_blackstone_slab[type=bottom]";
    private static final String CITY_ARM = "minecraft:smooth_stone_slab[type=bottom]";
    private static final String POLE = "minecraft:polished_blackstone_brick_wall";
    private static final String STONE = "minecraft:stone_bricks", STONE_SLATE = "minecraft:deepslate_bricks";
    private static final String STONE_TRIM = "minecraft:stone_brick_slab", SLATE_TRIM = "minecraft:deepslate_tile_slab";
    private static final String SPRUCE = "minecraft:spruce_planks", OAK = "minecraft:dark_oak_planks";
    private static final String COPPER = "minecraft:waxed_weathered_cut_copper", BRICK = "minecraft:bricks";
    private static final String SPRUCE_TRIM = "minecraft:spruce_slab", OAK_TRIM = "minecraft:dark_oak_slab";
    private static final String LIGHT = "minecraft:sea_lantern", AMBER = "minecraft:ochre_froglight[axis=y]";
    private static final String PEARL = "minecraft:pearlescent_froglight[axis=y]", SHROOM = "minecraft:shroomlight";
    private static final String TORCH = "minecraft:lantern", HANGING = "minecraft:lantern[hanging=true]";
    private static final String SOUL = "minecraft:soul_lantern[hanging=true]";
    private static final String CHAIN = "minecraft:chain[axis=y]", CHAIN_X = "minecraft:chain[axis=x]";
    private static final String FENCE_X = "minecraft:dark_oak_fence[east=true,west=true]";
    private static final String WALL_X = "minecraft:stone_brick_wall[east=low,west=low,up=false]";
    private static final String SHUTTER = "minecraft:spruce_trapdoor[half=top]";
    private static final String WINDOW = "minecraft:cyan_stained_glass";
    private static final String AZALEA = "minecraft:flowering_azalea_leaves[persistent=true]";
    private static final String SPRUCE_LOG = "minecraft:stripped_spruce_log[axis=y]";
    private static final String SPRUCE_BEAM = "minecraft:stripped_spruce_log[axis=x]";
    private static final String ANDESITE = "minecraft:polished_andesite";
    private static final String MOSSY = "minecraft:mossy_stone_bricks";
    private static final String[] BIRCH = new String[16];
    private static final Set<String> MATERIALS;
    private static final Set<String> REFINED_MATERIALS;
    static {
        var palette = new LinkedHashSet<>(List.of(WHITE, PAVERS, TREE_RING, TREE_SOIL, POLE, STONE, STONE_SLATE,
                STONE_TRIM, SLATE_TRIM, SPRUCE, OAK, COPPER, BRICK, SPRUCE_TRIM, OAK_TRIM, LIGHT, AMBER,
                PEARL, SHROOM, TORCH, HANGING, SOUL, CHAIN, CHAIN_X, "minecraft:chain[axis=z]", FENCE_X, WALL_X,
                SHUTTER, WINDOW, AZALEA, "minecraft:dark_oak_fence[north=true,south=true]",
                "minecraft:stone_brick_wall[north=low,south=low,up=false]"));
        for (int i = 0; i < BIRCH.length; i++) {
            BIRCH[i] = "minecraft:birch_fence[north=" + ((i & 1) != 0) + ",east=" + ((i & 2) != 0)
                    + ",south=" + ((i & 4) != 0) + ",west=" + ((i & 8) != 0) + ']';
            palette.add(BIRCH[i]);
        }
        for (var material : List.of("stone_brick", "spruce", "waxed_weathered_cut_copper", "brick"))
            for (var facing : List.of("north", "east", "south", "west")) palette.add(stairs(material, facing));
        palette.addAll(List.of(SPRUCE_LOG, SPRUCE_BEAM, "minecraft:stripped_spruce_log[axis=z]", ANDESITE, MOSSY));
        for (String material : List.of("spruce", "stone_brick", "polished_andesite")) {
            for (String half : List.of("top", "bottom")) palette.add(slab(material, half));
            for (String facing : List.of("north", "east", "south", "west"))
                for (String half : List.of("top", "bottom")) palette.add(stairs(material, facing, half));
        }
        for (int i = 0; i < 16; i++) palette.add(spruceFence(i));
        for (boolean post : List.of(false, true)) {
            palette.add(stoneRail(true, true, post));
            palette.add(transposeFixture(stoneRail(true, true, post)));
            palette.add(stoneRail(false, true, post));
            palette.add(transposeFixture(stoneRail(false, true, post)));
            palette.add(stoneRail(true, false, post));
            palette.add(transposeFixture(stoneRail(true, false, post)));
            palette.add(stoneRail(false, false, post));
            palette.add(transposeFixture(stoneRail(false, false, post)));
        }
        palette.addAll(List.of(CITY_BASE, CITY_POLE, CITY_TRIM, CITY_ARM));
        // Register every state after both the inward reflection and the road-axis conversion.
        for (int along = -1; along <= 1; along++) for (int inward = -1; inward <= 5; inward++)
            for (int y = 1; y <= 14; y++) {
                String block = cityStreetLight(along, inward, y, 14, 4);
                if (block != null) for (boolean vertical : List.of(false, true))
                    for (int direction : new int[]{-1, 1}) palette.add(orientCityLight(block, vertical, direction));
            }
        for (String material : List.copyOf(palette)) palette.add(transposeFixture(material));
        // Enumerate the same samplers used in production, including every reflected road orientation.
        for (int x = -1; x <= 1; x++) for (int z = -1; z <= 9; z++) {
            for (int y = 1; y <= REFINED_PATH_HEIGHT; y++) {
                String block = refinedPathLight(x, y, z);
                if (block != null) palette.add(block);
            }
            for (int y = 1; y <= 14; y++) {
                String block = refinedCityStreetLight(x, z, y, 14, 8);
                if (block != null) for (boolean vertical : List.of(false, true))
                    for (int direction : new int[]{-1, 1}) palette.add(orientCityLight(block, vertical, direction));
            }
        }
        for (String block : List.copyOf(palette)) palette.add(refinedDecoration(block));
        MATERIALS = Set.copyOf(palette);
        var refined = new LinkedHashSet<String>();
        for (String block : palette) refined.add(refinedDecoration(block));
        REFINED_MATERIALS = Set.copyOf(refined);
    }
    private WoodlandDetails() {}

    static Set<String> materials() { return MATERIALS; }
    static Set<String> refinedMaterials() { return REFINED_MATERIALS; }
    static String fence(int connections) { return BIRCH[connections]; }

    static String streetLight(int along, int inward, int y, boolean warm) {
        if (along != 0 || inward < 0 || inward > 2 || y <= 0) return null;
        if (inward == 0) return y == 1 ? TREE_RING : y <= 10 ? POLE : y == 11 ? SLATE_TRIM : null;
        if (y == 10 && inward == 1) return CHAIN_X;
        if (y == 10 && inward == 2) return SLATE_TRIM;
        return y == 9 && inward == 2 ? warm ? AMBER : LIGHT : null;
    }

    /** Local X is along the street; local +Z points from the pole into the carriageway. */
    static String cityStreetLight(int along, int inward, int y, int height, int arm) {
        if (y <= 0 || y > height || Math.abs(along) > 1 || inward < -1 || inward > arm + 1) return null;
        if (Math.abs(inward) <= 1 && y == 1)
            return along == 0 && inward == 0 ? TREE_RING : CITY_TRIM;
        if (along == 0 && inward == 0) return y == 2 ? CITY_BASE : y < height ? CITY_POLE : CITY_ARM;
        // A continuous narrow cantilever joins the post and the broad, shallow lamp canopy.
        if (y == height && inward >= 1 && (along == 0 || inward >= arm)) return CITY_ARM;
        if (y == height - 1 && inward >= arm) {
            if (along == 0) return PEARL;
            return "minecraft:iron_trapdoor[half=top,open=true,facing=" + (along < 0 ? "west" : "east") + ']';
        }
        if (along == 0 && inward == 1 && y == height - 1)
            return stairs("polished_blackstone_brick", "north", "top");
        return null;
    }

    static int cityStreetLightTop(int along, int inward, int height, int arm) {
        if (Math.abs(along) > 1 || inward < -1 || inward > arm + 1) return 0;
        if (along == 0 && inward >= 0 || Math.abs(along) <= 1 && inward >= arm) return height;
        return Math.abs(inward) <= 1 ? 1 : 0;
    }

    static String orientCityLight(String block, boolean vertical, int inward) {
        if (block == null) return null;
        if (inward < 0) block = block.replace("north", "@north@").replace("south", "north").replace("@north@", "south");
        return vertical ? transposeFixture(block) : block;
    }

    static String pathLight(int y) {
        if (y == 1) return TREE_RING;
        if (y >= 2 && y <= 8) return POLE;
        if (y == 9) return TORCH;
        return null;
    }

    /** V7 decoration only. Never apply this conversion to machine structure samples. */
    static String refinedDecoration(String block) {
        if (block == null) return null;
        if (block.equals("minecraft:smooth_stone")) return "minecraft:stone_bricks";
        if (block.equals("minecraft:smooth_stone_slab") || block.startsWith("minecraft:smooth_stone_slab["))
            return block.replace("minecraft:smooth_stone_slab", "minecraft:stone_brick_slab");
        return block;
    }

    /** Cross-shaped 3x3 head: a solid shoulder carries the light and its connected iron cage. */
    static String refinedPathLight(int dx, int y, int dz) {
        int r = Math.abs(dx) + Math.abs(dz);
        if (r > 1 || y <= 0 || y > REFINED_PATH_HEIGHT) return null;
        if (y == 1) return r == 0 ? TREE_RING : CITY_TRIM;
        if (r == 0) {
            if (y == 2 || y == 8) return CITY_BASE;
            if (y <= 7) return CITY_POLE;
            if (y == 9) return AMBER;
            return CITY_TRIM;
        }
        if (y == 8) return slab("polished_blackstone", "top");
        if (y == 9) return "minecraft:iron_bars[north=" + (dz > 0) + ",east=" + (dx < 0)
                + ",south=" + (dz < 0) + ",west=" + (dx > 0) + ']';
        return y == 10 ? CITY_TRIM : null;
    }

    /** Dark continuous arm, full-block shoulder, inset twin lights and a supported slab shade. */
    static String refinedCityStreetLight(int along, int inward, int y, int height, int arm) {
        if (y <= 0 || y > height || Math.abs(along) > 1 || inward < -1 || inward > arm + 1) return null;
        if (y == 1 && Math.abs(inward) <= 1)
            return along == 0 && inward == 0 ? TREE_RING : CITY_TRIM;
        if (along == 0 && inward == 0)
            return y == 2 || y == height - 1 ? CITY_BASE : y < height ? CITY_POLE : CITY_TRIM;
        if (y == height && inward >= 1 && (along == 0 || inward >= arm)) return CITY_TRIM;
        if (along == 0 && inward == 1 && y == height - 1)
            return stairs("polished_blackstone_brick", "north", "top");
        if (inward >= arm && y == height - 1) return along == 0 ? PEARL
                : "minecraft:iron_bars[north=true,south=true," + (along < 0 ? "east" : "west") + "=true]";
        if (along == 0 && inward >= arm && y == height - 2) return slab("polished_blackstone", "top");
        return null;
    }

    static String treeBed(int dx, int dz) {
        int r = Math.max(Math.abs(dx), Math.abs(dz));
        return r == 0 ? TREE_SOIL : r == 1 ? TREE_RING : null;
    }

    /** Plants a centered run of equally sized hedges, with matching gaps and flowering tips. */
    static String hedge(int position, int first, int last) {
        int length = last - first + 1, cells = length < 12 ? 1 : (length + 3) / 9;
        int size = length < 12 ? Math.min(7, length) : 6;
        int planted = cells * (size + 3) - 3;
        int p = position - first - (length - planted) / 2;
        if (size < 3 || p < 0 || p >= planted) return null;
        int section = p % (size + 3);
        if (section >= size) return null;
        return section == 0 || section == size - 1 ? AZALEA : "minecraft:azalea_leaves[persistent=true]";
    }

    static boolean bridgeZone(int x, int z, int span, int style) {
        if (style >= 100) return Math.abs(x) <= span + 7 && Math.abs(z) <= bridgeWidth(style)
                || Math.abs(x) >= span + 2 && Math.abs(x) <= span + 8 && Math.abs(z) <= bridgeWidth(style) + 3;
        return Math.abs(x) <= span + 10 && Math.abs(z) <= 4 + (style & 1);
    }

    static boolean bridgePier(int x, int z, int span, int style) {
        if (style >= 100) return Math.abs(x) <= span && Math.abs(z) >= bridgeWidth(style) - 1
                && Math.abs(z) <= bridgeWidth(style) && pierDistance(x, span, style) <= (bridgeKind(style) == 1 ? 0 : 1);
        if (Math.abs(x) > span || Math.abs(z) < 2 || Math.abs(z) > 3 + (style & 1)) return false;
        int bay = 11 + style % 7;
        return Math.abs(x) % bay <= 1;
    }

    /** Raised approaches, supported deck and three distinct bridge silhouettes. Local travel is along X. */
    static String bridge(int dx, int y, int dz, int span, int style) {
        if (style >= 100) return openBridge(dx, y, dz, span, style);
        int x = Math.abs(dx), z = Math.abs(dz), half = 3 + (style & 1), kind = style % 3;
        if (y <= 0 || z > half || x > span + 10) return null;
        int deck = (span >= 30 ? 5 : 3) + style % 2, ramp = span + 8;
        int grade = Math.min(deck, ramp - x);
        if (grade < 1) return null;
        String base = kind == 2 ? STONE_SLATE : STONE;
        var front = dx < 0 ? "east" : "west";
        if (y <= grade) {
            if (x >= ramp - deck && y == grade && z < half)
                return stairs(kind == 2 ? "spruce" : "stone_brick", front);
            if (y == grade) return z == half ? base : kind == 2 ? SPRUCE : kind == 1 ? OAK : PAVERS;
            if (bridgePier(dx, dz, span, style) || x > span || z == half && y == grade - 1) return base;
            if (kind == 0 && z >= half - 1) {
                int bay = 11 + style % 7, offset = x % bay, radius = bay / 2;
                int shoulder = radius - Math.min(offset, bay - offset);
                int arch = 1 + (grade - 2) * (radius * radius - shoulder * shoulder) / (radius * radius);
                if (y == arch) return STONE_SLATE;
                if (y > arch) return base;
            }
            return null;
        }
        int tower = kind == 1 ? 7 + style % 8 : span + 1;
        int relative = y - grade;
        boolean support = z >= half - 1 && Math.abs(x - tower) <= 1;
        if (kind == 2 && x <= span + 2) {
            if (z == half && relative == 6) return OAK;
            if (z == half && Math.abs(x - tower) <= 1 && relative <= 6) return OAK;
            if (z == half && x % (8 + style % 5) == 0 && relative <= 6) return OAK;
            int roof = 7 + (half - z) / 2;
            if (relative == roof) return z == 0 && x % 5 == 0 ? WINDOW : z == half ? SPRUCE_TRIM : SPRUCE;
            if (z == 0 && relative == roof - 1 && x % 8 == 0) return HANGING;
            if ((z == half && relative == 2 && x % 4 == 0)) return SHUTTER;
        }
        if (kind != 2 && support) {
            if (relative <= 8) return base;
            if (relative == 9) return kind == 0 ? z == half && x == tower ? STONE_SLATE : STONE_TRIM : COPPER;
            if (relative == 10 && z == half && x == tower) return TORCH;
        }
        if (kind != 2 && Math.abs(x - tower) <= 1 && relative == 7) return kind == 0 ? STONE : COPPER;
        if (kind != 2 && z == 0 && x == tower && relative == 6) return kind == 0 ? HANGING : SOUL;
        if (z != half || x > ramp - 2) return null;
        if (kind == 1 && x <= span && relative >= 2) {
            int cable = 2 + Math.min(6, (Math.abs(x - tower) < tower ? x * x : Math.max(0, span-x) * Math.max(0, span-x)) / 45);
            if (relative == cable + 1) return CHAIN_X;
            if (relative <= cable && x % 4 == 0) return CHAIN;
        }
        if (relative == 1) return x % (9 + style % 5) == 0 ? base : kind == 0 ? WALL_X : FENCE_X;
        return relative == 2 && x % (9 + style % 5) == 0 ? TORCH : null;
    }

    static boolean pavilionFloor(int dx, int dz, int style) {
        if (style >= 100) {
            int id = style - 100, width = pavilionWidth(style), depth = pavilionDepth(style);
            return Math.abs(dx) <= width && Math.abs(dz) <= depth
                    && Math.abs(dx) + Math.abs(dz) <= width + depth - (id % 4 == 1 ? 0 : 2);
        }
        int width = 6 + (style / 4) % 4, depth = 4 + style % 3;
        int kind = style % 4, x = Math.abs(dx), z = Math.abs(dz);
        int bevel = kind == 0 ? 3 : kind == 2 ? 2 : 0;
        return x <= width && z <= depth && x + z <= width + depth - bevel;
    }

    /** Each woodland clearing has its own footprint and roof, not a repeating square pergola. */
    static String pavilion(int dx, int y, int dz, int style) {
        if (style >= 100) return timberPavilion(dx, y, dz, style);
        int kind = style % 4;
        int width = 6 + (style / 4) % 4, depth = 4 + style % 3;
        int x = Math.abs(dx), z = Math.abs(dz);
        if (y <= 0 || !pavilionFloor(dx, dz, style)) return null;
        String post = switch (kind) { case 0 -> STONE; case 1 -> SPRUCE; case 2 -> BRICK; default -> COPPER; };
        String beam = switch (kind) { case 0 -> STONE_SLATE; case 1 -> OAK; case 2 -> BRICK; default -> STONE; };
        boolean column = x == width - 1 && z == depth - 2
                || kind == 1 && z == depth - 1 && x == 2 || kind == 3 && z == depth - 1 && x == width - 2;
        if (column && y <= 6) return y == 1 ? PAVERS : post;
        if (y == 6 && (x == width - 1 || z == depth - 1)) return beam;
        int roof = switch (kind) {
            case 0 -> 7 + Math.min(width - x, depth - z);
            case 1 -> 7 + (depth - z);
            case 2 -> 7 + Math.min(2, Math.min(width - x, depth - z));
            default -> 7 + (width - x) / 2 + (dz > 0 ? 1 : 0);
        };
        if (y == roof) {
            if (kind == 0) return x == 0 && z == 0 ? PEARL : SLATE_TRIM;
            if (kind == 1) return z == 0 ? OAK_TRIM : stairs("spruce", dz > 0 ? "north" : "south");
            if (kind == 2) return x <= 2 && z <= 2 ? WINDOW : stairs("brick", z >= x ? (dz > 0 ? "north" : "south") : (dx > 0 ? "west" : "east"));
            return x == 0 ? WINDOW : COPPER;
        }
        if (y == roof - 1 && (x == width - 1 || z == depth - 1)) return beam;
        if (x == 0 && z == 0 && y >= 7 && y < roof) return CHAIN;
        if (x == 0 && z == 0 && y == 6) return kind == 3 ? SOUL : HANGING;
        if (kind == 3 && z == depth - 1 && x >= 2 && x <= width - 3) {
            if (y == 2) return beam;
            if (y == 3 && x % 2 == 0) return SHUTTER;
        }
        if (kind == 2 && x == width - 1 && z >= 1 && z <= 2) {
            if (y == 1) return STONE;
            if (y == 2) return AZALEA;
        }
        if (y == 1 && x >= 2 && z == depth - 1 && x <= width - 2) return kind == 0 ? STONE_TRIM : SPRUCE_TRIM;
        if (y == 1 && x == width - 2 && z == 2) return kind == 2 ? SHROOM : kind == 3 ? AMBER : null;
        return null;
    }

    private static int bridgeKind(int style) { return Math.floorMod(style - 100, 3); }
    private static int bridgeWidth(int style) { return 3 + ((style - 100) / 6 & 1) + (bridgeKind(style) == 2 ? 1 : 0); }
    private static int bridgeBays(int span, int style) {
        return Math.max(2, (span * 2 + 8) / (bridgeKind(style) == 1 ? 15 : 19 + (style & 1) * 2));
    }
    private static int pierX(int index, int span, int style) {
        return -span + Math.round(2f * span * index / bridgeBays(span, style));
    }
    private static int pierDistance(int x, int span, int style) {
        int nearest = Math.round((x + span) * bridgeBays(span, style) / (2f * span));
        return Math.abs(x - pierX(nearest, span, style));
    }
    /** Half-block increments give a walkable shallow camber, rather than a tall approach staircase. */
    private static int deckUnits(int x, int span, int style) {
        int end = span + 7, peak = switch (bridgeKind(style)) { case 0 -> 6; case 1 -> 4; default -> 8; };
        return 1 + (peak - 1) * (end * end - x * x) / (end * end);
    }
    private static boolean bridgePlanter(int x, int z, int span, int style) {
        int width = bridgeWidth(style);
        return Math.abs(x) >= span + 3 && Math.abs(x) <= span + 6
                && Math.abs(z) >= width + 1 && Math.abs(z) <= width + 2;
    }
    static String bridgeSurface(int x, int z, int span, int style) {
        return bridgePlanter(x, z, span, style) ? TREE_SOIL : ANDESITE;
    }
    static String pierMaterial(int x, int z) {
        return Math.floorMod(x * 3 + z * 7, 13) == 0 ? MOSSY : STONE;
    }
    /** Open stone arches, low timber trestles and broad viewing bridges share a restrained stone/wood palette. */
    private static String openBridge(int dx, int y, int dz, int span, int style) {
        if (y <= 0 || !bridgeZone(dx, dz, span, style)) return null;
        int x = Math.abs(dx), z = Math.abs(dz), half = bridgeWidth(style), kind = bridgeKind(style);
        if (bridgePlanter(dx, dz, span, style)) {
            if (y == 1) return STONE;
            return y == 2 ? (x == span + 4 ? AZALEA : "minecraft:azalea_leaves[persistent=true]") : null;
        }
        if (z > half || x > span + 7) return null;
        int units = deckUnits(x, span, style), deck = (units + 1) / 2;
        String floor = kind == 0 ? "polished_andesite" : "spruce";
        if (y == deck) return z == half ? kind == 1 ? SPRUCE_LOG : STONE
                : kind == 2 && z == half - 1 && x <= 2 ? SPRUCE : slab(floor, (units & 1) == 0 ? "top" : "bottom");
        if (y < deck) {
            if (x > span) return z >= half - 1 ? STONE : null;
            if (bridgePier(dx, dz, span, style)) return kind == 1 ? SPRUCE_LOG : pierMaterial(dx, dz);
            if (kind == 1) {
                if (z == half && y == deck - 1) return SPRUCE_BEAM;
                if (pierDistance(dx, span, style) == 1 && y == deck - 1) return SPRUCE_BEAM;
                return null;
            }
            if (z < half - 1) return null;
            int bay = Math.min(bridgeBays(span, style) - 1, Math.max(0,
                    (dx + span) * bridgeBays(span, style) / (span * 2)));
            int left = pierX(bay, span, style), right = pierX(bay + 1, span, style);
            double t = (dx - left) / (double) (right - left);
            int underside = 1 + (int)Math.floor((deck - 1) * Math.sin(Math.PI * t) + 0.15);
            if (y < underside) return null;
            return y == underside ? slab("stone_brick", "top") : STONE;
        }
        int relative = y - deck;
        if (z == half) {
            boolean west = Math.abs(dx - 1) <= span + 7 && (deckUnits(Math.abs(dx - 1), span, style) + 1) / 2 >= deck;
            boolean east = Math.abs(dx + 1) <= span + 7 && (deckUnits(Math.abs(dx + 1), span, style) + 1) / 2 >= deck;
            boolean lamp = x <= span && pierDistance(dx, span, style) == 0;
            if (relative == 1) return kind == 0 ? stoneRail(west, east, lamp || !west || !east) : spruceFence((west ? 8 : 0) | (east ? 2 : 0));
            if (relative == 2 && lamp) return TORCH;
        }
        // Paired side seats leave a generous clear route along the middle of the viewing bridge.
        if (kind == 2 && z == half - 1 && x <= 2 && relative == 1)
            return stairs("spruce", dz > 0 ? "south" : "north", "bottom");
        return null;
    }

    private static int pavilionWidth(int style) { return 5 + Math.floorMod(style - 100, 6); }
    private static int pavilionDepth(int style) { return 4 + Math.floorMod((style - 100) / 6, 5); }
    static String pavilionSurface(int dx, int dz, int style) {
        boolean edge = !pavilionFloor(dx - 1, dz, style) || !pavilionFloor(dx + 1, dz, style)
                || !pavilionFloor(dx, dz - 1, style) || !pavilionFloor(dx, dz + 1, style);
        return edge ? ANDESITE : Math.abs(dx) <= 1 || Math.abs(dz) <= 1 ? STONE : SPRUCE;
    }
    private static int pavilionRoof(int dx, int dz, int style) {
        int width = pavilionWidth(style), depth = pavilionDepth(style), kind = (style - 100) % 4;
        return switch (kind) {
            case 0 -> 7 + Math.min(3, Math.min(width - Math.abs(dx), depth - Math.abs(dz)));
            case 1 -> 7;
            case 2 -> 7 + Math.min(3, (depth - Math.abs(dz) + 1) / 2);
            default -> 7 + Math.min(3, Math.min(width - Math.abs(dx), depth - Math.abs(dz)) / 2);
        };
    }
    private static String timberPavilion(int dx, int y, int dz, int style) {
        if (y < 1 || !pavilionFloor(dx, dz, style)) return null;
        int x = Math.abs(dx), z = Math.abs(dz), width = pavilionWidth(style), depth = pavilionDepth(style);
        int kind = (style - 100) % 4;
        boolean column = x == width - 1 && z == depth - 2;
        if (column && y <= 6) return y == 1 ? STONE : SPRUCE_LOG;
        if (y == 6 && (x == width - 1 && z <= depth - 2 || z == depth - 2 && x <= width - 1))
            return x == width - 1 ? "minecraft:stripped_spruce_log[axis=z]" : SPRUCE_BEAM;
        if (y == 5 && z == depth - 2 && x == width - 2)
            return stairs("spruce", dx > 0 ? "east" : "west", "top");
        int roof = pavilionRoof(dx, dz, style);
        if (kind == 1) {
            // Slats rest on both side beams; the middle slat also anchors the lantern.
            if (y == 7 && (x == width || z == depth || dx % 3 == 0)) return slab("spruce", "bottom");
        } else if (y == roof) {
            boolean trim = x == width || z == depth || x + z == width + depth - 2;
            if (trim) return slab("stone_brick", "bottom");
            if (kind == 2) return z == 0 ? slab("spruce", "top")
                    : stairs("spruce", dz > 0 ? "north" : "south", "bottom");
            if (roof == 10) return slab(kind == 0 ? "stone_brick" : "spruce", "bottom");
            String face = width - x < depth - z ? (dx > 0 ? "west" : "east") : (dz > 0 ? "north" : "south");
            return stairs(kind == 0 ? "stone_brick" : "spruce", face, "bottom");
        }
        // A continuous soffit joins the stepped roof and its eaves; no detached slab rings.
        if (kind != 1 && y >= 7 && y < roof) return kind == 0 ? STONE : SPRUCE;
        if (x == 0 && z == 0) {
            if (y == 5) return HANGING;
            if (y >= 6 && y < roof) return CHAIN;
        }
        if (y == 1 && z == depth - 2 && x >= 2 && x <= width - 3)
            return stairs("spruce", dz > 0 ? "south" : "north", "bottom");
        if (y == 1 && x == width - 1 && z >= 1 && z <= depth - 3) return spruceFence(5);
        return null;
    }

    static boolean shoreDeck(int dx, int dz, int lakeDepth, int style) {
        int x = Math.abs(dx), d = Math.abs(dz) - lakeDepth, width = 5 + ((style + (dz > 0 ? 1 : 0)) & 1);
        return d >= 2 && d <= 9 && x <= width && x + Math.abs(d - 5) <= width + 3
                || x <= 1 && d >= 9 && d <= 12;
    }
    static String shoreSurface(int dx, int dz, int lakeDepth, int style) {
        int d = Math.abs(dz) - lakeDepth;
        if (d > 9) return ANDESITE;
        boolean edge = !shoreDeck(dx - 1, dz, lakeDepth, style) || !shoreDeck(dx + 1, dz, lakeDepth, style)
                || !shoreDeck(dx, dz - 1, lakeDepth, style) || !shoreDeck(dx, dz + 1, lakeDepth, style);
        return edge ? ANDESITE : SPRUCE;
    }
    static String shoreAbove(int dx, int y, int dz, int lakeDepth, int style) {
        if (!shoreDeck(dx, dz, lakeDepth, style)) return null;
        int x = Math.abs(dx), d = Math.abs(dz) - lakeDepth, width = 5 + ((style + (dz > 0 ? 1 : 0)) & 1);
        if (x == width - 1 && (d == 3 || d == 7)) return y == 1 ? STONE : y == 2 ? spruceFence(0) : y == 3 ? TORCH : null;
        if (x >= width - 2 && d >= 5 && d <= 6) return y == 1 ? STONE : y == 2 ? AZALEA : null;
        if (y == 1 && d == 8 && x >= 2 && x <= width - 2)
            return stairs("spruce", dz > 0 ? "south" : "north", "bottom");
        if (y == 1 && d == 2 && x <= width - 2) return spruceFence((dx > -width + 2 ? 8 : 0) | (dx < width - 2 ? 2 : 0));
        return null;
    }

    /** X/Z reflection must include connection properties, not just stair facing or log axes. */
    static String transposeFixture(String block) {
        if (block == null || !block.contains("[")) return block;
        int start = block.indexOf('[');
        String[] properties = block.substring(start + 1, block.length() - 1).split(",");
        for (int i = 0; i < properties.length; i++) {
            String[] pair = properties[i].split("=");
            String key = reflectedDirection(pair[0]), value = pair[1];
            if (pair[0].equals("facing")) value = reflectedDirection(value);
            if (pair[0].equals("axis")) value = value.equals("x") ? "z" : value.equals("z") ? "x" : value;
            properties[i] = key + '=' + value;
        }
        return block.substring(0, start + 1) + String.join(",", properties) + ']';
    }
    private static String reflectedDirection(String direction) {
        return switch (direction) { case "north" -> "west"; case "west" -> "north"; case "south" -> "east"; case "east" -> "south"; default -> direction; };
    }
    private static String spruceFence(int mask) {
        return "minecraft:spruce_fence[north=" + ((mask & 1) != 0) + ",east=" + ((mask & 2) != 0)
                + ",south=" + ((mask & 4) != 0) + ",west=" + ((mask & 8) != 0) + ']';
    }
    private static String stoneRail(boolean west, boolean east, boolean post) {
        return "minecraft:stone_brick_wall[east=" + (east ? "low" : "none") + ",west=" + (west ? "low" : "none") + ",up=" + post + ']';
    }
    private static String slab(String material, String type) { return "minecraft:" + material + "_slab[type=" + type + ']'; }
    private static String stairs(String material, String facing, String half) {
        return "minecraft:" + material + "_stairs[facing=" + facing + ",half=" + half + ",shape=straight]";
    }
    private static String stairs(String material, String facing) {
        return "minecraft:" + material + "_stairs[facing=" + facing + ']';
    }
}
