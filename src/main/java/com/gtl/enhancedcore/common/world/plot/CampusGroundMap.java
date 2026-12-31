package com.gtl.enhancedcore.common.world.plot;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.zip.GZIPInputStream;

/**
 * File-authored woodland relief. One byte selects a vertical profile, independent of surface Y.
 * Only the intersecting tree crowns and frame edges are considered when generating a chunk.
 */
final class CampusGroundMap implements FileCampus.Terrain {
    private record Column(String surface, String[] below, String[] above, int habitat, int color) {}
    private record Tree(int x, int y, int z, int seed) {}
    private record Frame(PlannedCampus.Plot plot, int lift) {}
    private final PlannedCampus.Bounds bounds;
    private final int width, tileWidth, seed, height, depth;
    private final Column[] palette;
    private final String[] canopy;
    private final byte[] ground;
    private final byte[] identity;
    private final Set<String> materials;
    private final List<Tree>[] crowns;
    private final List<Frame>[] frames;

    @SuppressWarnings("unchecked")
    CampusGroundMap(PlannedCampus.Bounds bounds, List<PlannedCampus.Plot> plots,
                    Map<PlannedCampus.Plot,Integer> elevations, JsonObject map) {
        this.bounds = bounds;
        width = bounds.width();
        if (width < 1 || bounds.depth() < 1 || width > 65535 || bounds.depth() > 65535
                || (long)width * bounds.depth() > 32L * 1024 * 1024)
            throw new IllegalArgumentException("Campus ground map dimensions");
        tileWidth = (width + 15) / 16;
        int tiles = tileWidth * ((bounds.depth() + 15) / 16);
        crowns = new List[tiles];
        frames = new List[tiles];
        seed = map.get("seed").getAsInt();
        var profiles = map.getAsJsonArray("profiles");
        if (profiles.isEmpty() || profiles.size() > 256) throw new IllegalArgumentException("Ground map palette size");
        palette = new Column[profiles.size()];
        var used = new HashSet<>(CampusGroundCover.materials());
        used.addAll(CampusTreeShapes.materials());
        canopy = map.has("treeLeaves") ? states(map.getAsJsonArray("treeLeaves")) : null;
        if (canopy != null) {
            if (canopy.length != 6) throw new IllegalArgumentException("Expected one leaf material per tree species");
            used.addAll(List.of(canopy));
        }
        int tallest = 0, deepest = 0;
        for (int i=0; i<palette.length; i++) {
            JsonObject column = profiles.get(i).getAsJsonObject();
            String surface = column.get("surface").getAsString();
            String[] below = states(column.getAsJsonArray("below"));
            String[] above = states(column.getAsJsonArray("above"));
            int habitat = column.get("habitat").getAsInt();
            int color = column.get("color").getAsInt();
            if (above.length > 64 || below.length > 64 || habitat < -1 || habitat > 2 || (color & 0xff000000) != 0)
                throw new IllegalArgumentException("Invalid ground profile " + i);
            used.add(surface);
            used.addAll(List.of(below));
            used.addAll(List.of(above));
            palette[i] = new Column(surface, below, above, habitat, 0xff000000 | color);
            tallest = Math.max(tallest, above.length);
            deepest = Math.max(deepest, below.length);
        }
        materials = Set.copyOf(used);
        height = tallest + CampusTreeShapes.maxHeight();
        // The last authored block must fit above the unbreakable bedrock layer.
        depth = Math.max(9, deepest + 1);
        String resource = map.get("resource").getAsString();
        if (!resource.matches("/data/[a-z0-9_]+/worldgen/[a-z0-9_]+\\.ground\\.gz"))
            throw new IllegalArgumentException("Invalid campus ground map path");
        ground = new byte[width * bounds.depth()];
        try {
            var digest = MessageDigest.getInstance("SHA-256");
            var raw = CampusGroundMap.class.getResourceAsStream(resource);
            if (raw == null) throw new IOException("Missing map");
            try (raw; var in = new DataInputStream(new BufferedInputStream(
                    new DigestInputStream(new GZIPInputStream(raw, 65536), digest)))) {
                if (in.readInt() != 0x574c4731 || in.readInt() != width || in.readInt() != bounds.depth()
                        || in.readInt() != palette.length) throw new IOException("Bad WLG1 header");
                in.readFully(ground);
                for (byte b : ground) if ((b & 255) >= palette.length) throw new IOException("Undefined terrain profile");
                int count = in.readInt();
                if (count < 0 || count > ground.length / 16) throw new IOException("Invalid planting count");
                for (int i=0; i<count; i++) {
                    int x = bounds.minX() + in.readUnsignedShort(), z = bounds.minZ() + in.readUnsignedShort();
                    int species = in.readUnsignedByte();
                    int r = CampusTreeShapes.radius(true);
                    if (species > 5 || !bounds.contains(x-r,z-r) || !bounds.contains(x+r,z+r)
                            || column(x,z).habitat < 0) throw new IOException("Invalid tree at " + x + "," + z);
                    int variation = (x * 73428767 ^ z * 912931 ^ seed) & 0x0fffffff;
                    index(crowns, x-r, z-r, x+r, z+r, new Tree(x, column(x,z).above.length, z, variation * 6 + species));
                }
                if (in.read() != -1) throw new IOException("Unused ground map data");
            }
            identity = digest.digest();
        } catch (IOException | NoSuchAlgorithmException e) {
            throw new IllegalStateException("Cannot read campus ground map " + resource, e);
        }
        for (var plot : plots) {
            if (!bounds.contains(plot.x()-1,plot.z()-1) || !bounds.contains(plot.maxX()+1,plot.maxZ()+1))
                throw new IllegalArgumentException("Machine outside campus " + plot.id());
            index(frames, plot.x()-1, plot.z()-1, plot.maxX()+1, plot.maxZ()+1,
                    new Frame(plot, elevations.getOrDefault(plot,0)));
        }
    }

    private static String[] states(JsonArray array) {
        var result = new String[array.size()];
        for (int i=0; i<result.length; i++) result[i] = array.get(i).getAsString();
        return result;
    }

    private <T> void index(List<T>[] tiles, int x0, int z0, int x1, int z1, T value) {
        for (int z=(z0-bounds.minZ())>>4; z<=(z1-bounds.minZ())>>4; z++) {
            for (int x=(x0-bounds.minX())>>4; x<=(x1-bounds.minX())>>4; x++) {
                int k = z*tileWidth+x;
                if (tiles[k] == null) tiles[k] = new ArrayList<>(3);
                tiles[k].add(value);
            }
        }
    }

    private int tile(int x, int z) { return ((z-bounds.minZ())>>4)*tileWidth + ((x-bounds.minX())>>4); }
    private Column column(int x, int z) { return palette[ground[(z-bounds.minZ())*width+(x-bounds.minX())] & 255]; }
    public void fingerprint(MessageDigest digest) { digest.update(identity); }
    public Set<String> materials() { return materials; }
    public int landscapeHeight() { return height; }
    public int minimumDepth() { return depth; }
    public boolean hasTerrain(int x, int z) { return bounds.contains(x,z); }
    public String surfaceBlock(int x, int z) { return hasTerrain(x,z) ? column(x,z).surface : "minecraft:air"; }
    int previewColor(int x, int z) { return hasTerrain(x,z) ? column(x,z).color : 0xff162431; }

    public String foundationBlockAt(int x, int y, int z) {
        if (y >= 0 || !hasTerrain(x,z)) return null;
        String[] below = column(x,z).below;
        return y >= -below.length ? below[-1-y] : null;
    }

    public String blockAboveAt(PlotSettings settings, int x, int y, int z) {
        if (y < 1 || !hasTerrain(x,z)) return null;
        int k = tile(x,z);
        if (frames[k] != null) for (Frame f : frames[k]) {
            String frame = PlannedCampus.frameAt(f.plot, settings, x, y, z, f.lift);
            if (frame != null) return frame;
        }
        var profile = column(x,z);
        if (y <= profile.above.length) return profile.above[y-1];
        if (crowns[k] != null) for (Tree tree : crowns[k]) {
            String block = CampusTreeShapes.above(x-tree.x, y-tree.y, z-tree.z, tree.seed, true, canopy);
            if (block != null) return block;
        }
        int dy = y - profile.above.length;
        if (profile.habitat < 0 || dy > CampusGroundCover.maxHeight()) return null;
        return CampusGroundCover.above(x, dy, z, seed, profile.habitat);
    }

    public int maxDecorationYAt(PlotSettings settings, int x, int z) {
        if (!hasTerrain(x,z)) return 0;
        int k = tile(x,z);
        var profile = column(x,z);
        int top = profile.above.length + (profile.habitat < 0 ? 0 : CampusGroundCover.maxHeight());
        if (frames[k] != null) for (Frame f : frames[k])
            top = Math.max(top, PlannedCampus.frameTop(f.plot, settings, x, z, f.lift));
        if (crowns[k] != null) for (Tree tree : crowns[k])
            if (Math.abs(x-tree.x) <= 4 && Math.abs(z-tree.z) <= 4)
                top = Math.max(top, tree.y + CampusTreeShapes.maxHeight());
        return top;
    }
}
