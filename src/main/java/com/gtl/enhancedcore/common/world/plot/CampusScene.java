package com.gtl.enhancedcore.common.world.plot;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Immutable, block-sampled authored scenery. Shapes and instances retain their file ordering. */
public final class CampusScene {
    private static final int TILE = 16;
    private static final int COORDINATE_LIMIT = 1_000_000;
    private static final long MAX_TILE_REFERENCES = 1_000_000;
    private static final class Tile {
        final List<PlacedShape> shapes = new ArrayList<>();
        volatile int[] colors;
    }
    private final Map<Long, Tile> tiles;
    private final Set<String> materials;
    private final Map<String, Integer> previewColors;
    private final Integer groundCoverSeed;
    private final int minY, maxHeight;
    private final int shapeCount;

    public CampusScene(JsonObject architecture) {
        if (integer(architecture.get("schemaVersion"), "schemaVersion") != 1)
            throw new IllegalArgumentException("Unsupported scene architecture schema");
        JsonObject scene = object(architecture.get("scene"), "scene");
        JsonObject paletteJson = object(scene.get("palette"), "scene.palette");
        Map<String, String> palette = new HashMap<>();
        for (var entry : paletteJson.entrySet()) {
            JsonElement value = entry.getValue();
            if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString()
                    || !value.getAsString().matches("[a-z0-9_.-]+:[a-z0-9_./-]+(?:\\[[a-z0-9_=,]+\\])?"))
                throw new IllegalArgumentException("Invalid scene material: " + entry.getKey());
            palette.put(entry.getKey(), value.getAsString());
        }
        Set<String> used = new HashSet<>(palette.values());
        used.add("minecraft:air");
        groundCoverSeed = scene.has("groundCoverSeed") ? integer(scene.get("groundCoverSeed"), "scene.groundCoverSeed") : null;
        if (groundCoverSeed != null) used.addAll(CampusGroundCover.materials());
        materials = Set.copyOf(used);
        Map<String, Integer> colors = new HashMap<>();
        if (scene.has("previewColors")) {
            for (var entry : object(scene.get("previewColors"), "scene.previewColors").entrySet()) {
                String material = palette.get(entry.getKey());
                int color = integer(entry.getValue(), "scene preview color");
                if (material == null || color < 0 || color > 0xffffff)
                    throw new IllegalArgumentException("Invalid scene preview color: " + entry.getKey());
                colors.put(material, 0xff000000 | color);
            }
        }
        previewColors = Map.copyOf(colors);
        Map<String, List<Shape>> templates = new HashMap<>();
        if (scene.has("templates")) for (var entry : object(scene.get("templates"), "scene.templates").entrySet())
            templates.put(entry.getKey(), shapes(array(entry.getValue(), "template " + entry.getKey()), palette));
        List<PlacedShape> placed = new ArrayList<>();
        // Instances are the reusable background; direct shapes are authored overrides.
        if (scene.has("instances")) for (var element : array(scene.get("instances"), "scene.instances")) {
            JsonObject instance = object(element, "instance");
            String name = string(instance.get("template"), "instance.template");
            List<Shape> template = templates.get(name);
            if (template == null) throw new IllegalArgumentException("Unknown scene template: " + name);
            int x = coordinate(instance.get("x")), y = coordinate(instance.get("y")), z = coordinate(instance.get("z"));
            int rotation = instance.has("rotation") ? integer(instance.get("rotation"), "rotation") : 0;
            if (rotation != 0 && rotation != 90 && rotation != 180 && rotation != 270)
                throw new IllegalArgumentException("Scene rotation must be 0, 90, 180 or 270");
            for (Shape shape : template) placed.add(new PlacedShape(shape, x, y, z, rotation));
        }
        if (scene.has("shapes")) for (Shape shape : shapes(array(scene.get("shapes"), "scene.shapes"), palette))
            placed.add(new PlacedShape(shape, 0, 0, 0, 0));
        Map<Long, Tile> buckets = new HashMap<>();
        int lowest = Integer.MAX_VALUE, highest = 0;
        long references = 0;
        for (PlacedShape shape : placed) {
            lowest = Math.min(lowest, shape.bounds.minY);
            highest = Math.max(highest, shape.bounds.maxY);
            int minX = Math.floorDiv(shape.bounds.minX, TILE), maxX = Math.floorDiv(shape.bounds.maxX, TILE);
            int minZ = Math.floorDiv(shape.bounds.minZ, TILE), maxZ = Math.floorDiv(shape.bounds.maxZ, TILE);
            references += (long) (maxX - minX + 1) * (maxZ - minZ + 1);
            if (references > MAX_TILE_REFERENCES)
                throw new IllegalArgumentException("Scene exceeds horizontal tile reference limit");
            for (int x = minX; x <= maxX; x++) for (int z = minZ; z <= maxZ; z++)
                buckets.computeIfAbsent(key(x, z), unused -> new Tile()).shapes.add(shape);
        }
        // Private placement lists are complete before publication. Preview tiles are populated on demand.
        tiles = java.util.Collections.unmodifiableMap(buckets);
        minY = lowest;
        maxHeight = highest;
        shapeCount = placed.size();
    }

    public Set<String> materials() { return materials; }
    /** Zero delegates to the ground profile. Both the creation preview and atlas use this projection. */
    public int previewOverlay(int x, int z) {
        if (previewColors.isEmpty()) return 0;
        Tile tile = tiles.get(key(Math.floorDiv(x, TILE), Math.floorDiv(z, TILE)));
        if (tile == null) return 0;
        int[] colors = tile.colors;
        if (colors == null) {
            synchronized (tile) {
                if (tile.colors == null)
                    tile.colors = project(tile.shapes, x - Math.floorMod(x, TILE), z - Math.floorMod(z, TILE));
                colors = tile.colors;
            }
        }
        return colors[Math.floorMod(z, TILE) * TILE + Math.floorMod(x, TILE)];
    }

    private int[] project(List<PlacedShape> shapes, int x0, int z0) {
        int[] colors = new int[TILE * TILE];
        for (int z = z0; z < z0 + TILE; z++) for (int x = x0; x < x0 + TILE; x++) {
            // Use the same ordered geometry as chunk generation, including explicit air cutouts.
            int top = -1;
            for (var shape : shapes) if (shape.bounds.containsColumn(x, z))
                top = Math.max(top, shape.bounds.maxY);
            for (int y = top; y >= 0; y--) {
                String material = blockAt(shapes, x, y, z);
                if (material == null || material.equals("minecraft:air")) continue;
                colors[(z - z0) * TILE + x - x0] = previewColors.getOrDefault(material, 0);
                break;
            }
        }
        return colors;
    }
    public int maxHeight() { return maxHeight; }
    public int shapeCount() { return shapeCount; }

    /** Null means no authored shape; an explicit air shape remains minecraft:air. */
    public String blockAt(int x, int y, int z) {
        if (y < minY || y > maxHeight) return null;
        return blockAt(nearby(x, z), x, y, z);
    }
    private static String blockAt(List<PlacedShape> nearby, int x, int y, int z) {
        for (int i = nearby.size() - 1; i >= 0; i--) {
            PlacedShape shape = nearby.get(i);
            if (shape.contains(x, y, z)) return shape.shape.material;
        }
        return null;
    }

    /** The authored shape wins. Sample both plant cells against the same soil and clearance. */
    String decorationAt(int x, int y, int z, String defaultSurface) {
        String authored = blockAt(x, y, z);
        if (authored != null || groundCoverSeed == null || y > CampusGroundCover.maxHeight()) return authored;
        int habitat = soilHabitat(x, z, defaultSurface);
        if (habitat < 0) return null;
        String cover = CampusGroundCover.above(x, y, z, groundCoverSeed, habitat);
        return cover != null && blockAt(x, 3 - y, z) == null ? cover : null;
    }

    int decorationTop(int x, int z, String defaultSurface) {
        int top = topAt(x, z);
        int plantHeight = CampusGroundCover.maxHeight();
        return groundCoverSeed != null && top < plantHeight && soilHabitat(x, z, defaultSurface) >= 0 ? plantHeight : top;
    }

    private int soilHabitat(int x, int z, String defaultSurface) {
        String surface = blockAt(x, 0, z);
        return switch (surface == null ? defaultSurface : surface) {
            case "minecraft:grass_block" -> 0;
            case "minecraft:podzol", "minecraft:rooted_dirt", "minecraft:coarse_dirt" -> 1;
            default -> -1;
        };
    }

    /** Conservative column ceiling from intersecting AABBs, including authored air cutters. */
    public int topAt(int x, int z) {
        int result = 0;
        for (PlacedShape shape : nearby(x, z)) if (shape.bounds.containsColumn(x, z))
            result = Math.max(result, shape.bounds.maxY);
        return result;
    }

    private List<PlacedShape> nearby(int x, int z) {
        Tile tile = tiles.get(key(Math.floorDiv(x, TILE), Math.floorDiv(z, TILE)));
        return tile == null ? List.of() : tile.shapes;
    }
    // Mix X with an odd multiplier to keep tile keys unique without hashing whole diagonals alike.
    private static long key(int x, int z) { return (long) (x * 0x9e3779b9) << 32 ^ z & 0xffffffffL; }

    private record Bounds(int minX, int minY, int minZ, int maxX, int maxY, int maxZ) {
        Bounds {
            if (minX > maxX || minY > maxY || minZ > maxZ
                    || Math.abs((long) minX) > COORDINATE_LIMIT || Math.abs((long) maxX) > COORDINATE_LIMIT
                    || Math.abs((long) minY) > COORDINATE_LIMIT || Math.abs((long) maxY) > COORDINATE_LIMIT
                    || Math.abs((long) minZ) > COORDINATE_LIMIT || Math.abs((long) maxZ) > COORDINATE_LIMIT)
                throw new IllegalArgumentException("Invalid scene bounds");
        }
        boolean containsColumn(int x, int z) { return x >= minX && x <= maxX && z >= minZ && z <= maxZ; }
        boolean contains(int x, int y, int z) { return containsColumn(x, z) && y >= minY && y <= maxY; }
        int min(int axis) { return axis == 0 ? minX : axis == 1 ? minY : minZ; }
        int max(int axis) { return axis == 0 ? maxX : axis == 1 ? maxY : maxZ; }
    }

    private record Point(double u, double v) {}
    private record Taper(int x, int y, int z, int dx, int dy, int dz, int radius, int deltaRadius, double inverseLengthSquared) {
        boolean contains(int px, int py, int pz) {
            double ox = px - x, oy = py - y, oz = pz - z;
            double t = Math.clamp((ox * dx + oy * dy + oz * dz) * inverseLengthSquared, 0, 1);
            double u = ox - t * dx, v = oy - t * dy, w = oz - t * dz;
            double r = radius + t * deltaRadius;
            return u * u + v * v + w * w <= r * r;
        }
    }
    private record Shape(String type, Bounds bounds, String material, int inner, int axis, List<Point> points, Taper taper) {
        boolean contains(int x, int y, int z) {
            if (!bounds.contains(x, y, z) || !volume(x, y, z, 0)) return false;
            return inner == 0 || !volume(x, y, z, inner);
        }
        private boolean volume(int x, int y, int z, int inset) {
            int minX = bounds.minX + inset, minY = bounds.minY + inset, minZ = bounds.minZ + inset;
            int maxX = bounds.maxX - inset, maxY = bounds.maxY - inset, maxZ = bounds.maxZ - inset;
            if (x < minX || x > maxX || y < minY || y > maxY || z < minZ || z > maxZ) return false;
            if (type.equals("box")) return true;
            if (taper != null) return taper.contains(x, y, z);
            if (type.equals("ellipsoid")) return normalized(x, minX, maxX) + normalized(y, minY, maxY)
                    + normalized(z, minZ, maxZ) <= 1.0 + 1.0e-10;
            int u = axis == 0 ? y : x, v = axis == 2 ? y : z;
            int minU = axis == 0 ? minY : minX, maxU = axis == 0 ? maxY : maxX;
            int minV = axis == 2 ? minY : minZ, maxV = axis == 2 ? maxY : maxZ;
            if (type.equals("polygon")) return inPolygon(u, v, points);
            double radius = 1;
            if (type.equals("cone")) {
                int along = axis == 0 ? x : axis == 1 ? y : z;
                radius = (bounds.max(axis) - along + 0.5) / (bounds.max(axis) - bounds.min(axis) + 1.0);
            }
            return normalized(u, minU, maxU) + normalized(v, minV, maxV) <= radius * radius + 1.0e-10;
        }
    }

    private static double normalized(int value, int min, int max) {
        double distance = (2.0 * value - min - max) / (max - min + 1.0);
        return distance * distance;
    }
    private static boolean inPolygon(double u, double v, List<Point> points) {
        boolean inside = false;
        Point previous = points.getLast();
        for (Point point : points) {
            double cross = (u - previous.u) * (point.v - previous.v) - (v - previous.v) * (point.u - previous.u);
            if (Math.abs(cross) < 1.0e-9 && u >= Math.min(previous.u, point.u) && u <= Math.max(previous.u, point.u)
                    && v >= Math.min(previous.v, point.v) && v <= Math.max(previous.v, point.v)) return true;
            if ((point.v > v) != (previous.v > v)
                    && u < (previous.u - point.u) * (v - point.v) / (previous.v - point.v) + point.u) inside = !inside;
            previous = point;
        }
        return inside;
    }

    private static final class PlacedShape {
        final Shape shape;
        final int x, y, z, rotation;
        final Bounds bounds;
        PlacedShape(Shape shape, int x, int y, int z, int rotation) {
            this.shape = shape; this.x = x; this.y = y; this.z = z; this.rotation = rotation;
            Bounds b = shape.bounds;
            int minX = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, minZ = Integer.MAX_VALUE, maxZ = Integer.MIN_VALUE;
            for (int px : new int[] {b.minX, b.maxX}) for (int pz : new int[] {b.minZ, b.maxZ}) {
                int rx = rotatedX(px, pz, rotation) + x, rz = rotatedZ(px, pz, rotation) + z;
                minX = Math.min(minX, rx); maxX = Math.max(maxX, rx);
                minZ = Math.min(minZ, rz); maxZ = Math.max(maxZ, rz);
            }
            bounds = new Bounds(minX, b.minY + y, minZ, maxX, b.maxY + y, maxZ);
        }
        boolean contains(int px, int py, int pz) {
            if (!bounds.contains(px, py, pz)) return false;
            int localX = px - x, localZ = pz - z, inverse = (360 - rotation) % 360;
            return shape.contains(rotatedX(localX, localZ, inverse), py - y, rotatedZ(localX, localZ, inverse));
        }
    }
    private static int rotatedX(int x, int z, int rotation) {
        return switch (rotation) { case 90 -> -z; case 180 -> -x; case 270 -> z; default -> x; };
    }
    private static int rotatedZ(int x, int z, int rotation) {
        return switch (rotation) { case 90 -> x; case 180 -> -z; case 270 -> -x; default -> z; };
    }

    private static List<Shape> shapes(JsonArray array, Map<String, String> palette) {
        List<Shape> result = new ArrayList<>();
        for (JsonElement element : array) {
            JsonObject json = object(element, "shape");
            String type = string(json.get("type"), "shape.type");
            if (!Set.of("box", "ellipsoid", "cylinder", "cone", "polygon", "taper").contains(type))
                throw new IllegalArgumentException("Unknown scene shape: " + type);
            JsonArray b = array(json.get("bounds"), "shape.bounds");
            if (b.size() != 6) throw new IllegalArgumentException("Scene bounds require six coordinates");
            Bounds bounds = new Bounds(coordinate(b.get(0)), coordinate(b.get(1)), coordinate(b.get(2)),
                    coordinate(b.get(3)), coordinate(b.get(4)), coordinate(b.get(5)));
            String material = palette.get(string(json.get("material"), "shape.material"));
            if (material == null) throw new IllegalArgumentException("Unknown scene palette material");
            int inner = json.has("inner") ? integer(json.get("inner"), "shape.inner") : 0;
            if (inner < 0 || inner > COORDINATE_LIMIT || inner > 0 && !Set.of("box", "ellipsoid", "cylinder").contains(type))
                throw new IllegalArgumentException("Unsupported scene hollow shape or shell thickness");
            String axisName = json.has("axis") ? string(json.get("axis"), "shape.axis") : "y";
            int axis = switch (axisName) { case "x" -> 0; case "y" -> 1; case "z" -> 2;
                default -> throw new IllegalArgumentException("Invalid scene shape axis"); };
            List<Point> points = new ArrayList<>();
            if (type.equals("polygon")) {
                JsonArray p = array(json.get("points"), "shape.points");
                if (p.size() < 3) throw new IllegalArgumentException("Scene polygon requires at least three points");
                int minU = axis == 0 ? bounds.minY : bounds.minX, maxU = axis == 0 ? bounds.maxY : bounds.maxX;
                int minV = axis == 2 ? bounds.minY : bounds.minZ, maxV = axis == 2 ? bounds.maxY : bounds.maxZ;
                double area = 0;
                for (JsonElement point : p) {
                    JsonArray pair = array(point, "polygon point");
                    if (pair.size() != 2) throw new IllegalArgumentException("Scene polygon point requires two coordinates");
                    double u = number(pair.get(0)), v = number(pair.get(1));
                    if (u < minU || u > maxU || v < minV || v > maxV)
                        throw new IllegalArgumentException("Scene polygon points must fit authored bounds");
                    points.add(new Point(u, v));
                }
                Point previous = points.getLast();
                for (Point point : points) { area += previous.u * point.v - point.u * previous.v; previous = point; }
                if (Math.abs(area) < 1.0e-9) throw new IllegalArgumentException("Scene polygon must have nonzero area");
            }
            Taper taper = type.equals("taper") ? taper(bounds, array(json.get("endpoints"), "shape.endpoints")) : null;
            result.add(new Shape(type, bounds, material, inner, axis, List.copyOf(points), taper));
        }
        return List.copyOf(result);
    }
    /** A straight, tapering branch with rounded ends; bounds may clip it at grade. */
    private static Taper taper(Bounds bounds, JsonArray endpoints) {
        if (endpoints.size() != 2) throw new IllegalArgumentException("Scene taper requires two endpoints");
        int[][] values = new int[2][4];
        for (int i = 0; i < 2; i++) {
            JsonArray endpoint = array(endpoints.get(i), "taper endpoint");
            if (endpoint.size() != 4) throw new IllegalArgumentException("Scene taper endpoint requires x, y, z, radius");
            for (int j = 0; j < 4; j++) values[i][j] = coordinate(endpoint.get(j));
            int[] p = values[i];
            if (p[3] < 1 || !bounds.contains(p[0], p[1], p[2]))
                throw new IllegalArgumentException("Invalid scene taper endpoint");
        }
        int[] p = values[0], q = values[1];
        int dx = q[0] - p[0], dy = q[1] - p[1], dz = q[2] - p[2];
        double lengthSquared = (double) dx * dx + (double) dy * dy + (double) dz * dz;
        if (lengthSquared == 0) throw new IllegalArgumentException("Scene taper endpoints must differ");
        return new Taper(p[0], p[1], p[2], dx, dy, dz, p[3], q[3] - p[3], 1 / lengthSquared);
    }

    private static JsonObject object(JsonElement value, String name) {
        if (value == null || !value.isJsonObject()) throw new IllegalArgumentException("Missing or invalid " + name);
        return value.getAsJsonObject();
    }
    private static JsonArray array(JsonElement value, String name) {
        if (value == null || !value.isJsonArray()) throw new IllegalArgumentException("Missing or invalid " + name);
        return value.getAsJsonArray();
    }
    private static String string(JsonElement value, String name) {
        if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString() || value.getAsString().isBlank())
            throw new IllegalArgumentException("Missing or invalid " + name);
        return value.getAsString();
    }
    private static int coordinate(JsonElement value) {
        int result = integer(value, "scene coordinate");
        if (Math.abs((long) result) > COORDINATE_LIMIT) throw new IllegalArgumentException("Scene coordinate exceeds limit");
        return result;
    }
    private static int integer(JsonElement value, String name) {
        double number = number(value);
        if (number < Integer.MIN_VALUE || number > Integer.MAX_VALUE || number != Math.rint(number))
            throw new IllegalArgumentException("Expected integral " + name);
        return (int) number;
    }
    private static double number(JsonElement value) {
        if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber())
            throw new IllegalArgumentException("Expected finite scene number");
        double number = value.getAsDouble();
        if (!Double.isFinite(number)) throw new IllegalArgumentException("Expected finite scene number");
        return number;
    }
}
