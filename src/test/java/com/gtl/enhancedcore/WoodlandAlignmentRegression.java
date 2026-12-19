package com.gtl.enhancedcore;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.gtl.enhancedcore.common.world.campus.CampusPlanAccess;
import com.gtl.enhancedcore.common.world.plot.CampusPresetRegistry;
import com.gtl.enhancedcore.common.world.plot.FileCampus;
import com.gtl.enhancedcore.common.world.plot.PlannedCampus.Plot;
import com.gtl.enhancedcore.common.world.plot.PlotPreviewRaster;
import com.gtl.enhancedcore.common.world.plot.PlotSettings;
import java.awt.image.BufferedImage;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.BitSet;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import javax.imageio.ImageIO;

/** Exercise the terrain, markers and travel plan used by the generator without a client or a game save. */
final class WoodlandAlignmentRegression {
    private static final String ID = "natural_woodland_v10";
    private final FileCampus campus = FileCampus.of(ID);
    private final PlotSettings settings = PlotSettings.fileCampus(ID).withMachineFrames(false);
    private final PlotSettings framed = settings.withMachineFrames(true);
    private final CampusPlanAccess.Plan plan = CampusPlanAccess.of(settings);
    private final int width = plan.bounds().width();
    private int markers, floors, lanes, floating, modules;

    static Map<String, Object> run(Path output) throws Exception {
        return new WoodlandAlignmentRegression().check(output.toAbsolutePath().getParent());
    }

    private Map<String, Object> check(Path output) throws Exception {
        var definition = CampusPresetRegistry.get(ID);
        if (!CampusPresetRegistry.isAvailableForCreation(ID) || !campus.fitsHeight(framed)
                || width != 4352 || plan.bounds().depth() != width || campus.maxHeight() != 332
                || campus.plots().size() != 219 || plan.workshops().size() != 4 || campus.sharedMachineCount() != 41)
            throw new AssertionError("Woodland dimensions, machine count or creation settings changed");
        var layout = read(definition.layoutResource()).getAsJsonArray("plots");
        var catalog = read(definition.catalogResource()).getAsJsonArray("reservations");
        int models = 0;
        var tiers = new LinkedHashMap<String, Integer>();
        for (var entry : catalog) {
            var row = entry.getAsJsonObject();
            if (row.has("model")) models++;
            if (row.has("tiers")) tiers.put(row.get("id").getAsString(), row.getAsJsonObject("tiers").size() - 1);
        }
        if (models < 44 || !tiers.equals(Map.of("gtladditions:heart_of_the_cosmos", 3,
                "gtladditions:exotic_chemical_complex", 3, "gtl_enhancedcore:nano_forge_series", 4,
                "gtl_enhancedcore:fusion_reactor_series", 5, "gtl_enhancedcore:compressed_fusion_reactor_series", 5)))
            throw new AssertionError("Model or upgrade envelopes missing " + tiers);
        var stages = new LinkedHashMap<String, Integer>();
        for (int i = 0; i < layout.size(); i++) {
            var plot = campus.plots().get(i);
            var site = layout.get(i).getAsJsonObject();
            stages.merge(plot.stage(), 1, Integer::sum);
            entrance(plot, site, plan.targets().get(i));
            int lift = site.get("elevation").getAsInt();
            if (lift > 0) floating++;
            marker(plot, lift, site, "");
            if (site.has("controllerMarkers")) for (var record : site.getAsJsonArray("controllerMarkers")) {
                marker(plot, lift, record.getAsJsonObject(), plot.id() + "#" + (plot.slotIndex() + 1));
                modules++;
            }
            reservation(plot, lift);
        }
        if (markers != campus.markers().size() || modules != 136 || floating != 13
                || !stages.equals(Map.of("early", 69, "mid", 60, "late", 90)))
            throw new AssertionError("Incomplete machine plan " + stages + " markers=" + markers);
        var positions = new HashSet<String>();
        for (var marker : campus.markers()) {
            var p = marker.plot();
            if (!positions.add(p.controllerX() + "," + p.controllerY() + "," + p.controllerZ()))
                throw new AssertionError("Overlapping marker " + p.id());
        }
        double gap100 = gap(100), gap200 = gap(200);
        if (gap100 < 160 || gap200 < 310) throw new AssertionError("Large machines are too close");
        var report = new LinkedHashMap<String, Object>();
        report.put("stages", stages);
        report.put("markers", markers);
        report.put("moduleMarkers", modules);
        report.put("reservedColumns", floors);
        report.put("overWater", floating);
        report.put("modelTypes", models);
        report.put("maximumTiers", tiers);
        report.put("clearApproachCells", lanes);
        report.put("minimumGap100", gap100);
        report.put("minimumGap200", gap200);
        report.put("pavedCellsReachableFromHub", connected());
        report.put("reachableTravelTargets", plan.targets().size());
        report.put("pondCells", ponds());
        report.put("identity", CampusPlanAccess.layoutIdentity(settings));
        Files.createDirectories(output);
        overview(output.resolve("woodland-overview.png"), width);
        overview(output.resolve("woodland-heart.png"), 640);
        return report;
    }

    private void entrance(Plot plot, JsonObject site, CampusPlanAccess.Target target) {
        JsonArray arrival = site.getAsJsonArray("forecourt"), court = site.getAsJsonArray("courtBounds");
        int x = target.arrivalX(), z = target.arrivalZ();
        if (target.kind() != CampusPlanAccess.Kind.MACHINE || target.plot() != plot
                || target.ordinal() != site.get("slotIndex").getAsInt() + 1
                || !plot.id().equals(site.get("id").getAsString()) || x != at(arrival, 0) || z != at(arrival, 1)
                || !plan.bounds().contains(x, z) || campus.plotAt(x, z) != null)
            throw new AssertionError(plot.id() + " lost its assigned entrance or controller");
        String face = site.get("frontFacing").getAsString();
        if ("down".equals(face)) face = site.get("upwardsFacing").getAsString();
        boolean alongZ = face.equals("north") || face.equals("south");
        int center2 = alongZ ? plot.x() + plot.maxX() : plot.z() + plot.maxZ();
        if (Math.abs(2 * (alongZ ? x : z) - center2) > 1) throw new AssertionError("Off-centre entrance " + plot.id());
        int start = switch (face) {
            case "north" -> at(court, 1);
            case "south" -> plot.maxZ() + 2;
            case "west" -> at(court, 0);
            case "east" -> plot.maxX() + 2;
            default -> throw new AssertionError("Invalid entrance direction " + face);
        };
        int end = switch (face) {
            case "north" -> plot.z() - 2;
            case "south" -> at(court, 3);
            case "west" -> plot.x() - 2;
            default -> at(court, 2);
        };
        if (start > (alongZ ? z : x) || end < (alongZ ? z : x))
            throw new AssertionError(plot.id() + " arrival is outside its entrance");
        int low = Math.floorDiv(center2, 2) - 1, high = Math.floorDiv(center2 + 1, 2) + 1;
        for (int along = start; along <= end; along++) for (int cross = low; cross <= high; cross++)
            lane(alongZ ? cross : along, alongZ ? along : cross, plot.id());
    }

    private void marker(Plot owner, int lift, JsonObject entry, String host) {
        var marker = campus.markers().get(markers++);
        var plot = marker.plot();
        var xyz = entry.getAsJsonArray("controller");
        if (!marker.host().equals(host) || !marker.frontFacing().equals(entry.get("frontFacing").getAsString())
                || !marker.upwardsFacing().equals(entry.get("upwardsFacing").getAsString())
                || !plot.id().equals(entry.get("id").getAsString()) || plot.controllerX() != at(xyz, 0)
                || plot.controllerY() != at(xyz, 1) || plot.controllerZ() != at(xyz, 2)
                || !owner.contains(plot.controllerX(), plot.controllerZ())
                || plot.controllerY() <= lift || plot.controllerY() > lift + owner.height())
            throw new AssertionError("Controller does not fit its host " + plot);
        if (!host.isEmpty()) {
            var box = entry.getAsJsonArray("bounds");
            if (!owner.contains(at(box, 0), at(box, 2)) || !owner.contains(at(box, 3), at(box, 5))
                    || at(box, 1) <= lift || at(box, 4) > lift + owner.height())
                throw new AssertionError("Module outside its host " + plot);
        }
    }

    private void reservation(Plot plot, int lift) {
        for (int x = plot.x(); x <= plot.maxX(); x++) for (int z = plot.z(); z <= plot.maxZ(); z++) {
            String floor = campus.surfaceBlock(settings, x, z);
            if (lift > 0 ? !floor.startsWith("minecraft:water") : !paved(floor))
                throw new AssertionError(plot.id() + " inconsistent floor " + x + "," + z + " " + floor);
            int top = campus.maxDecorationYAt(framed, x, z);
            for (int y = 1; y <= top; y++) {
                var block = campus.blockAboveAt(framed, x, y, z);
                if (air(block)) continue;
                if (x == plot.controllerX() && y == plot.controllerY() && z == plot.controllerZ()
                        && block.equals("minecraft:sea_lantern")) continue;
                throw new AssertionError(plot.id() + " intrusion " + x + "," + y + "," + z + " " + block);
            }
            floors++;
        }
        for (int x : new int[]{plot.x() - 1, plot.maxX() + 1}) for (int z : new int[]{plot.z() - 1, plot.maxZ() + 1}) {
            int top = lift + plot.height() + 1;
            if (campus.maxDecorationYAt(framed, x, z) != top || settings.surfaceY() + top > 319
                    || air(campus.blockAboveAt(framed, x, top, z)) || air(campus.blockAboveAt(framed, x, lift + 1, z))
                    || !air(campus.blockAboveAt(settings, x, top, z)))
                throw new AssertionError("Frame does not follow " + plot.id() + " at " + x + "," + z);
        }
    }

    private double gap(int threshold) {
        double min = Double.POSITIVE_INFINITY;
        var large = campus.plots().stream()
                .filter(p -> Math.max(p.width(), Math.max(p.height(), p.depth())) >= threshold).toList();
        for (int i = 0; i < large.size(); i++) for (int j = 0; j < i; j++) {
            var a = large.get(i);
            var b = large.get(j);
            int dx = Math.max(0, Math.max(a.x() - b.maxX(), b.x() - a.maxX()) - 1);
            int dz = Math.max(0, Math.max(a.z() - b.maxZ(), b.z() - a.maxZ()) - 1);
            min = Math.min(min, Math.hypot(dx, dz));
        }
        return min;
    }

    private int cell(int x, int z) {
        return (z - plan.bounds().minZ()) * width + x - plan.bounds().minX();
    }

    /** Four-way walking from the central promenade, with built machines, lamp posts and water excluded. */
    private int connected() {
        var visited = new BitSet(width * width);
        var connected = new BitSet(width * width);
        var queue = new ArrayDeque<Integer>();
        for (var p : campus.plots()) for (int z = p.z(); z <= p.maxZ(); z++)
            visited.set(cell(p.x(), z), cell(p.maxX(), z) + 1);
        visited.set(cell(0, 0)); // central device
        queue.add(cell(0, 3));
        while (!queue.isEmpty()) {
            int i = queue.removeFirst();
            if (visited.get(i)) continue;
            visited.set(i);
            int x = i % width + plan.bounds().minX(), z = i / width + plan.bounds().minZ();
            if (!paved(campus.surfaceBlock(settings, x, z)) || !air(campus.blockAboveAt(framed, x, 1, z))
                    || !air(campus.blockAboveAt(framed, x, 2, z))) continue;
            connected.set(i);
            if (x > plan.bounds().minX()) queue.add(i - 1);
            if (x < plan.bounds().maxX()) queue.add(i + 1);
            if (z > plan.bounds().minZ()) queue.add(i - width);
            if (z < plan.bounds().maxZ()) queue.add(i + width);
        }
        for (var target : plan.targets()) {
            int x = target.arrivalX(), z = target.arrivalZ();
            for (int u = x - 1; u <= x + 1; u++) for (int v = z - 1; v <= z + 1; v++) {
                if (u == 0 && v == 0) continue;
                if (!connected.get(cell(u, v))) throw new AssertionError("Unreachable arrival " + u + "," + v + " " + target);
                lane(u, v, target.stage());
            }
        }
        return connected.cardinality();
    }

    private int ponds() {
        int total = 0;
        for (var workshop : plan.workshops()) {
            var water = new HashSet<Integer>();
            for (int x = workshop.x(); x < workshop.x() + workshop.width(); x++)
                for (int z = workshop.z(); z < workshop.z() + workshop.depth(); z++) {
                    if (!campus.surfaceBlock(settings, x, z).startsWith("minecraft:water")) continue;
                    water.add(cell(x, z));
                    boolean base = false;
                    for (int y = -1; y >= -3; y--) {
                        String below = campus.foundationBlockAt(x, y, z);
                        if (below == null || air(below)) break;
                        if (!below.startsWith("minecraft:water")) { base = true; break; }
                    }
                    if (!base) throw new AssertionError("Missing pond bed " + x + "," + z);
                }
            if (water.size() < 800) throw new AssertionError("Workshop lost its pond " + workshop);
            total += water.size();
            var queue = new ArrayDeque<Integer>();
            queue.add(water.iterator().next());
            while (!queue.isEmpty()) {
                int i = queue.removeFirst();
                if (!water.remove(i)) continue;
                queue.add(i - 1);
                queue.add(i + 1);
                queue.add(i - width);
                queue.add(i + width);
            }
            if (!water.isEmpty()) throw new AssertionError("Fragmented pond at " + workshop + " (" + water.size() + ")");
        }
        return total;
    }

    private static boolean paved(String block) {
        return switch (block) {
            case "minecraft:grass_block", "minecraft:moss_block", "minecraft:rooted_dirt", "minecraft:water",
                    "minecraft:podzol", "minecraft:coarse_dirt", "minecraft:tuff", "minecraft:mossy_cobblestone",
                    "minecraft:sandstone", "minecraft:air" -> false;
            default -> true;
        };
    }

    private static boolean air(String block) { return block == null || block.equals("minecraft:air"); }

    private void lane(int x, int z, String id) {
        if (!paved(campus.surfaceBlock(settings, x, z))) throw new AssertionError(id + " unpaved entrance " + x + "," + z);
        for (int y = 1; y <= 4; y++) {
            var block = campus.blockAboveAt(framed, x, y, z);
            if (!air(block)) throw new AssertionError(id + " blocked entrance " + x + "," + y + "," + z + " " + block);
        }
        lanes++;
    }

    private static int at(JsonArray json, int i) { return json.get(i).getAsInt(); }

    private static JsonObject read(String path) throws Exception {
        try (var reader = new InputStreamReader(FileCampus.class.getResourceAsStream(path), StandardCharsets.UTF_8)) {
            return JsonParser.parseReader(reader).getAsJsonObject();
        }
    }

    private void overview(Path path, int span) throws Exception {
        int size = 1024;
        var view = new PlotPreviewRaster.CampusViewport(-span / 2., -span / 2., span, span);
        var image = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        image.setRGB(0, 0, size, size, PlotPreviewRaster.renderCampus(settings, size, size, view, 4), 0, size);
        ImageIO.write(image, "png", path.toFile());
    }
}
