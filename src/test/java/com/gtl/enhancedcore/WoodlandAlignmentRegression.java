package com.gtl.enhancedcore;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.gtl.enhancedcore.client.plot.CampusPlotSearch;
import com.gtl.enhancedcore.common.world.campus.CampusPlanAccess;
import com.gtl.enhancedcore.common.world.plot.CampusMapImage;
import com.gtl.enhancedcore.common.world.plot.CampusPresetRegistry;
import com.gtl.enhancedcore.common.world.plot.FileCampus;
import com.gtl.enhancedcore.common.world.plot.PlannedCampus.Plot;
import com.gtl.enhancedcore.common.world.plot.PlotLayout;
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
import java.util.List;
import java.util.Map;
import javax.imageio.ImageIO;

/** Exercise the terrain, markers and travel plan used by the generator without a client or a game save. */
final class WoodlandAlignmentRegression {
    private static final String ID = "natural_woodland_v13";
    // Controller Y above the paving. These are measured from the bearing
    // surface, including rigid feet that extend below the multiblock pattern.
    private static final Map<String, Integer> FOUNDATION_HEIGHTS = Map.of(
            "gtladditions:forge_of_the_antichrist", 2,
            "gtladditions:arcanic_astrograph", 11,
            "gtladditions:subspace_corridor_nexus_industrial_array", 23,
            "gtl_enhancedcore:infinity_singularity_compressor", 15,
            "gtladditions:space_scaling_instrument", 9,
            "gtceu:crystalline_infinity", 31,
            "gtceu:qft", 19);
    private final FileCampus campus = FileCampus.of(ID);
    private final PlotSettings settings = PlotSettings.fileCampus(ID).withMachineFrames(false);
    private final PlotSettings framed = settings.withMachineFrames(true);
    private final CampusPlanAccess.Plan plan = CampusPlanAccess.of(settings);
    private final int width = plan.bounds().width();
    private int markers, floors, lanes, floating, modules, frameBlocks;
    private static final List<String> COMPASS = List.of("north", "east", "south", "west");

    /** JDK 21 + Gson only. No Forge, mod loading, game process or saved world is involved. */
    public static void main(String[] args) throws Exception {
        Path output = Path.of(args.length == 0 ? "build/reports/woodland-v13.json" : args[0]);
        var report = run(output);
        report.put("pureJavaAssertions", CampusSceneRegression.run() + CampusPresetRegistryRegression.run()
                + CampusPresetTranslationsRegression.run() + CampusMapImageRegression.run() + CampusMapTilesRegression.run()
                + PlotWorldRegression.run() + PlotPreviewRegression.run() + PlotPresetShareRegression.run()
                + PlotRoadAlignmentRegression.run());
        report.put("scope", "Offline terrain, geometry, travel targets and map data only. No Minecraft runtime.");
        String json = new com.google.gson.GsonBuilder().setPrettyPrinting().create().toJson(report);
        Files.writeString(output,json);
        System.out.println(json);
    }

    static Map<String, Object> run(Path output) throws Exception {
        long start = System.nanoTime();
        var checks = new WoodlandAlignmentRegression();
        long loaded = System.nanoTime();
        var report = checks.check(output.toAbsolutePath().getParent());
        report.put("loadMillis", (loaded - start) / 1_000_000);
        return report;
    }

    private Map<String, Object> check(Path output) throws Exception {
        var definition = CampusPresetRegistry.get(ID);
        if (!CampusPresetRegistry.isAvailableForCreation(ID) || !campus.fitsHeight(framed)
                || plan.bounds().depth() != width || width != 5120 || !campus.authoritativeTerrain()
                || campus.physicalSigns() || plan.workshops().size() != 4 || campus.sharedMachineCount() < 99)
            throw new AssertionError("Woodland dimensions, machine count or creation settings changed");
        var layoutRoot = read(definition.layoutResource());
        int widest = 0, outermost = 0;
        for (var entry : layoutRoot.getAsJsonArray("streets")) {
            var street = entry.getAsJsonArray();
            widest = Math.max(widest, at(street, 4));
            for (int j = 0; j < 4; j++) outermost = Math.max(outermost, Math.abs(at(street, j)));
        }
        if (definition.dimensions().get("mainRoadHalfWidth") != widest
                || definition.dimensions().get("outerRoadInset") != width / 2 - outermost)
            throw new AssertionError("Road dimensions disagree with the authored streets");
        var layout = layoutRoot.getAsJsonArray("plots");
        if (campus.maxHeight() != layoutRoot.get("maxStructureHeight").getAsInt()
                || plan.targets().size() != layout.size() + plan.workshops().size() + 1)
            throw new AssertionError("Height or travel targets disagree with the layout");
        var catalog = read(definition.catalogResource()).getAsJsonArray("reservations");
        int models = 0;
        var tiers = new LinkedHashMap<String, Integer>();
        var machines = new LinkedHashMap<String, JsonObject>();
        var seats = new HashSet<String>();
        for (var entry : catalog) {
            var row = entry.getAsJsonObject();
            var id = row.get("id").getAsString();
            machines.put(id, row);
            for (int i = 0; i < row.get("copies").getAsInt(); i++) seats.add(id + "#" + i);
            if (row.has("model")) models++;
            if (row.has("tiers")) {
                var stages = row.getAsJsonObject("tiers");
                for (int tier = 0; tier < stages.size(); tier++) {
                    if (!stages.has(Integer.toString(tier))) throw new AssertionError("Missing tier " + id + " " + tier);
                }
                tiers.put(id, stages.size() - 1);
            }
        }
        var nexus = machines.get("gtladditions:subspace_corridor_nexus_industrial_array");
        if (nexus == null || nexus.get("copies").getAsInt() != 1 || nexus.getAsJsonArray("modules").size() != 144
                || machines.containsKey("gtladditions:light_hunter_space_station"))
            throw new AssertionError("Expected a single SubSpace Nexus with all 144 satellite seats");
        if (machines.size() < 159 || seats.size() < 220 || models < 99
                || !tiers.entrySet().containsAll(Map.of("gtladditions:heart_of_the_cosmos", 3,
                "gtladditions:exotic_chemical_complex", 3, "gtl_enhancedcore:nano_forge_series", 4,
                "gtl_enhancedcore:me_ore_processing_center", 5,
                "gtl_enhancedcore:fusion_reactor_series", 5, "gtl_enhancedcore:compressed_fusion_reactor_series", 5).entrySet()))
            throw new AssertionError("Model or upgrade envelopes missing " + tiers);
        var stages = new LinkedHashMap<String, Integer>();
        var foundations = new LinkedHashMap<String, Integer>();
        for (int i = 0; i < layout.size(); i++) {
            var plot = campus.plots().get(i);
            var site = layout.get(i).getAsJsonObject();
            if (!seats.remove(plot.id() + "#" + plot.slotIndex())) throw new AssertionError("Duplicate or undeclared seat " + plot);
            stages.merge(plot.stage(), 1, Integer::sum);
            entrance(plot, site, plan.targets().get(i));
            int lift = site.get("elevation").getAsInt();
            transform(plot, lift, site, machines.get(plot.id()));
            if (FOUNDATION_HEIGHTS.containsKey(plot.id())) {
                if (lift != 0 || plot.controllerY() != FOUNDATION_HEIGHTS.get(plot.id()))
                    throw new AssertionError("Detached or buried foundation " + plot);
                foundations.put(plot.id(), plot.controllerY());
            }
            if (lift > 0) floating++;
            if (plot.id().equals("gtceu:mage_assembler") && (lift != 0 || plot.width() < 69 || plot.depth() < 42)
                    || plot.id().equals("gtladditions:lucid_etchdreamer")
                    && (lift < 28 || plot.width() < 136 || plot.height() < 203 || plot.depth() < 213)
                    || plot.id().equals("gtladditions:taixu_turbid_array")
                    && !site.get("frontFacing").getAsString().equals("north"))
                throw new AssertionError("Check updated controller, model and base alignment " + plot);
            marker(plot, lift, site, "");
            if (site.has("controllerMarkers")) for (var record : site.getAsJsonArray("controllerMarkers")) {
                marker(plot, lift, record.getAsJsonObject(), plot.id() + "#" + (plot.slotIndex() + 1));
                modules++;
            }
            reservation(plot, lift);
        }
        if (!foundations.equals(FOUNDATION_HEIGHTS)) throw new AssertionError("Missing foundations " + foundations);
        if (!seats.isEmpty() || markers != campus.markers().size() || modules < 240 || floating == 0
                || !stages.keySet().equals(java.util.Set.of("early","mid","late")))
            throw new AssertionError("Incomplete machine plan " + stages + " markers=" + markers);
        var positions = new HashSet<String>();
        positions.add("0,1,0"); // central teleporter
        for (var marker : campus.markers()) {
            var p = marker.plot();
            if (!positions.add(p.controllerX() + "," + p.controllerY() + "," + p.controllerZ()))
                throw new AssertionError("Overlapping marker " + p.id());
        }
        double gap100 = gap(100), gap200 = gap(200), gap300 = gap(300);
        if (gap100 < 200 || gap200 < 320 || gap300 < 500)
            throw new AssertionError("Insufficient space between installations " + gap100 + ", " + gap200 + ", " + gap300);
        checkTargets();
        var report = new LinkedHashMap<String, Object>();
        report.put("preset", ID);
        report.put("side", width);
        report.put("heightWithFrames", campus.maxHeight());
        report.put("machineTypes", machines.size());
        report.put("sites", campus.plots().size());
        report.put("sharedMachines", campus.sharedMachineCount());
        report.put("optionalFrameBlocks", frameBlocks);
        report.put("stages", stages);
        report.put("markers", markers);
        report.put("moduleMarkers", modules);
        report.put("reservedColumns", floors);
        report.put("elevatedSites", floating);
        report.put("foundationControllerHeights", foundations);
        report.put("modelTypes", models);
        report.put("maximumTiers", tiers);
        report.put("clearApproachCells", lanes);
        report.put("minimumGap100", gap100);
        report.put("minimumGap200", gap200);
        report.put("minimumGap300", gap300);
        report.put("pavedCellsReachableFromHub", connected());
        report.put("reachableTravelTargets", plan.targets().size());
        report.put("pondCells", ponds());
        report.put("undergroundAirCells", galleries());
        Files.createDirectories(output);
        preview(report, output);
        report.put("identity", CampusPlanAccess.layoutIdentity(settings));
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
        if ("down".equals(face) || "up".equals(face)) face = site.get("upwardsFacing").getAsString();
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

    private void checkTargets() {
        for (var target : plan.targets()) {
            var b = target.bounds();
            int margin = target.plot() == null ? 0 : 1;
            if (plan.targetAt(b.minX(), b.minZ()) != target || plan.targetAt(b.maxX(), b.maxZ()) != target)
                throw new AssertionError("Wrong click target " + target);
            for (var other : plan.targets().subList(0, target.index())) {
                var a = other.bounds();
                int gap = margin + (other.plot() == null ? 0 : 1);
                if (b.minX() <= a.maxX() + gap && a.minX() <= b.maxX() + gap
                        && b.minZ() <= a.maxZ() + gap && a.minZ() <= b.maxZ() + gap)
                    throw new AssertionError("Overlapping sites including frames " + target + ", " + other);
            }
            if (target.kind() == CampusPlanAccess.Kind.WORKSHOP) {
                var ids = campus.workshopIds(target.ordinal()-1);
                if (ids.isEmpty() || !CampusPlotSearch.matches(ids.getFirst(),ids))
                    throw new AssertionError("Empty or unsearchable shared yard " + target);
            }
        }
    }

    private static int rx(int x, int z, int turns) {
        return switch (turns) { case 0 -> x; case 1 -> -z; case 2 -> -x; case 3 -> z;
            default -> throw new AssertionError("Invalid heading"); };
    }

    private static String turn(String face, int turns) {
        int index = COMPASS.indexOf(face);
        return index < 0 ? face : COMPASS.get((index + turns) % 4);
    }

    /** Independently project catalog geometry, including both horizontal corners of asymmetric boxes. */
    private static int[] project(JsonArray box, int turns, int cx, int cy, int cz) {
        int x0 = at(box,0), z0 = at(box,2), x1 = at(box,3), z1 = at(box,5);
        int a = rx(x0,z0,turns), b = rx(x1,z1,turns);
        int c = rx(z0,-x0,turns), d = rx(z1,-x1,turns);
        return new int[]{cx+Math.min(a,b), cy+at(box,1), cz+Math.min(c,d),
                cx+Math.max(a,b), cy+at(box,4), cz+Math.max(c,d)};
    }

    private void transform(Plot plot, int lift, JsonObject site, JsonObject machine) {
        String front = site.get("frontFacing").getAsString(), up = site.get("upwardsFacing").getAsString();
        int turns = COMPASS.indexOf(COMPASS.contains(front) ? front : up);
        var ids = campus.searchIds(plot);
        var anchor = machine.getAsJsonArray("groundOffset");
        var size = machine.getAsJsonArray("size");
        int cx = plot.controllerX(), cy = plot.controllerY(), cz = plot.controllerZ();
        int x0 = -at(anchor,0), z0 = -at(anchor,2), x1 = x0 + at(size,0) - 1, z1 = z0 + at(size,2) - 1;
        if (plot.x() != cx + Math.min(rx(x0,z0,turns),rx(x1,z1,turns))
                || plot.z() != cz + Math.min(rx(z0,-x0,turns),rx(z1,-x1,turns))
                || cy != lift + at(anchor,1) + 1 || plot.height() != at(size,1)
                || plot.width() != at(size, turns%2 == 0 ? 0 : 2) || plot.depth() != at(size, turns%2 == 0 ? 2 : 0)
                || !CampusPlotSearch.matches(plot.id(), ids))
            throw new AssertionError("Incorrectly oriented reservation " + plot);
        if (machine.has("memberIds")) for (var alias : machine.getAsJsonArray("memberIds"))
            if (!ids.contains(alias.getAsString())) throw new AssertionError("Unsearchable alias " + alias);
        var boxes = new java.util.ArrayList<JsonArray>();
        boxes.add(machine.getAsJsonArray("structure"));
        if (machine.has("model")) boxes.add(machine.getAsJsonArray("model"));
        if (machine.has("tiers")) for (var tier : machine.getAsJsonObject("tiers").entrySet())
            boxes.add(tier.getValue().getAsJsonArray());
        for (var box : boxes) {
            int[] b = project(box, turns, cx, cy, cz);
            if (!plot.contains(b[0],b[2]) || !plot.contains(b[3],b[5]) || b[1] <= lift || b[4] > lift + plot.height())
                throw new AssertionError("Structure, model or tier escapes " + plot.id() + " " + box);
        }
        var sockets = machine.has("modules") ? machine.getAsJsonArray("modules") : new JsonArray();
        var placed = site.has("controllerMarkers") ? site.getAsJsonArray("controllerMarkers") : new JsonArray();
        if (sockets.size() != placed.size()) throw new AssertionError("Missing module markers for " + plot);
        for (int i = 0; i < sockets.size(); i++) {
            var socket = sockets.get(i).getAsJsonObject();
            var marker = placed.get(i).getAsJsonObject();
            var offset = socket.getAsJsonArray("controller");
            int mx = cx + rx(at(offset,0),at(offset,2),turns), my = cy + at(offset,1);
            int mz = cz + rx(at(offset,2),-at(offset,0),turns);
            var pos = marker.getAsJsonArray("controller");
            if (mx != at(pos,0) || my != at(pos,1) || mz != at(pos,2) || !marker.get("id").equals(socket.get("id"))
                    || !turn(socket.get("front").getAsString(),turns).equals(marker.get("frontFacing").getAsString())
                    || !turn(socket.get("up").getAsString(),turns).equals(marker.get("upwardsFacing").getAsString())
                    || !ids.contains(socket.get("id").getAsString()))
                throw new AssertionError("Incorrect module transform for " + plot.id() + " #" + i);
            int[] b = project(socket.getAsJsonArray("bounds"), turns, mx, my, mz);
            for (int j = 0; j < 6; j++) if (b[j] != at(marker.getAsJsonArray("bounds"),j))
                throw new AssertionError("Incorrect module bounds for " + plot.id() + " #" + i);
        }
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
                    || plot.x() != at(box, 0) || plot.z() != at(box, 2)
                    || plot.maxX() != at(box, 3) || plot.maxZ() != at(box, 5)
                    || !plot.contains(plot.controllerX(), plot.controllerZ())
                    || plot.controllerY() < at(box, 1) || plot.controllerY() > at(box, 4)
                    || plot.slotIndex() != entry.get("slot").getAsInt()
                    || plan.targetAt(plot.controllerX(), plot.controllerZ()).plot() != owner
                    || !CampusPlotSearch.matches(plot.id(), campus.searchIds(owner))
                    || at(box, 1) <= lift || at(box, 4) > lift + owner.height()
                    || plot.width() != at(box,3)-at(box,0)+1 || plot.depth() != at(box,5)-at(box,2)+1
                    || plot.height() != at(box,4)-at(box,1)+1)
                throw new AssertionError("Module outside its host " + plot);
        }
    }

    private void reservation(Plot plot, int lift) {
        for (int x = plot.x(); x <= plot.maxX(); x++) for (int z = plot.z(); z <= plot.maxZ(); z++) {
            String floor = campus.surfaceBlock(settings, x, z);
            if (lift == 0 && !paved(floor))
                throw new AssertionError(plot.id() + " inconsistent floor " + x + "," + z + " " + floor);
            int top = campus.maxDecorationYAt(framed, x, z);
            for (int y = lift + 1; y <= top; y++) {
                var block = campus.blockAboveAt(framed, x, y, z);
                if (air(block)) continue;
                throw new AssertionError(plot.id() + " intrusion " + x + "," + y + "," + z + " " + block);
            }
            floors++;
        }
        int top = lift + plot.height() + 1;
        for (int x = plot.x()-1; x <= plot.maxX()+1; x++) for (int z = plot.z()-1; z <= plot.maxZ()+1; z++) {
            if (plot.contains(x,z)) continue;
            boolean corner = (x == plot.x()-1 || x == plot.maxX()+1) && (z == plot.z()-1 || z == plot.maxZ()+1);
            if (campus.maxDecorationYAt(framed, x, z) != top || settings.surfaceY() + top > 319)
                throw new AssertionError("Invalid frame height " + plot.id());
            for (int y = corner ? lift+1 : top; y <= top; y++) {
                if (air(campus.blockAboveAt(framed, x, y, z)) || !air(campus.blockAboveAt(settings, x, y, z)))
                    throw new AssertionError("Obstructed or missing frame " + plot.id() + " at " + x + "," + y + "," + z);
                frameBlocks++;
            }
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
        queue.add(cell(campus.aeEntrance().x(), campus.aeEntrance().z()));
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
                if (!plan.bounds().contains(u,v) || !connected.get(cell(u, v)))
                    throw new AssertionError("Unreachable arrival " + u + "," + v + " " + target);
                lane(u, v, target.stage());
            }
        }
        return connected.cardinality();
    }

    private int ponds() {
        int water = 0;
        var bounds = campus.bounds();
        for (int z = bounds.minZ(); z <= bounds.maxZ(); z++) for (int x = bounds.minX(); x <= bounds.maxX(); x++) {
            if (!campus.surfaceBlock(settings,x,z).startsWith("minecraft:water")) continue;
            water++;
            for (int y = settings.surfaceY()-1; y >= settings.bedrockY(); y--) {
                String below = PlotLayout.blockIdAt(settings,x,y,z);
                if (air(below) || y == settings.bedrockY()) throw new AssertionError("Missing lake bed " + x + "," + z);
                if (!below.startsWith("minecraft:water")) break;
            }
        }
        if (water == 0) throw new AssertionError("Missing water features");
        return water;
    }

    private int galleries() {
        int cells = 0;
        var ae = campus.aeCoreBounds();
        if (ae.width() != 160 || ae.depth() != 160 || !ae.contains(0,0)) throw new AssertionError("AE footprint changed");
        var least = settings.withLevels(-64,-55);
        for (int x = ae.minX(); x <= ae.maxX(); x++) for (int z = ae.minZ(); z <= ae.maxZ(); z++) {
            if (!paved(campus.surfaceBlock(settings,x,z))) throw new AssertionError("AE paving interrupted at " + x + "," + z);
            for (int y = 1; y <= campus.maxDecorationYAt(framed,x,z); y++)
                if (!air(campus.blockAboveAt(framed,x,y,z))) throw new AssertionError("AE footprint obstructed at " + x + "," + z);
            for (int y = -8; y < 0; y++) {
                String block = PlotLayout.blockIdAt(settings,x,settings.surfaceY()+y,z);
                if (!block.equals(PlotLayout.blockIdAt(least,x,least.surfaceY()+y,z)))
                    throw new AssertionError("AE gallery moved relative to grade");
                if (air(block)) cells++;
            }
        }
        if (cells == 0) throw new AssertionError("Missing AE underground gallery");
        return cells;
    }

    private void preview(Map<String,Object> report, Path output) throws Exception {
        long start = System.nanoTime();
        var atlas = CampusMapImage.capture(settings, plan.bounds());
        long elapsed = System.nanoTime() - start;
        report.put("atlasWithMipsMillis", elapsed / 1_000_000);
        start = System.nanoTime();
        var refreshed = CampusMapImage.capture(settings, plan.bounds());
        report.put("atlasRefreshMillis", (System.nanoTime()-start) / 1_000_000);
        var source = atlas.levels().getFirst();
        var second = refreshed.levels().getFirst();
        var scene = read(campus.definition().architectureResource()).getAsJsonObject("scene");
        var colors = new LinkedHashMap<String, Integer>();
        var palette = scene.getAsJsonObject("palette");
        for (var entry : scene.getAsJsonObject("previewColors").entrySet()) {
            String state = palette.get(entry.getKey()).getAsString();
            colors.put(state,0xff000000 | entry.getValue().getAsInt());
        }
        int matches = 0, asphalt = 0;
        int roadColor = 0xff000000 | campus.definition().previewColors().get("road");
        String road = campus.definition().materials().get("road");
        var nativeImage = new BufferedImage(width, width, BufferedImage.TYPE_INT_ARGB);
        for (int v = 0; v < width; v++) for (int u = 0; u < width; u++) {
            int x = plan.bounds().minX()+u, z = plan.bounds().minZ()+v;
            int pixel = source.pixel(u,v);
            nativeImage.setRGB(u,v,pixel);
            if (pixel == roadColor && road.equals(campus.surfaceBlock(settings,x,z))) {
                if (PlotLayout.surfaceAt(settings,x,z) != PlotLayout.Cell.ROAD)
                    throw new AssertionError("Asphalt classified as a non-road cell at " + x + "," + z);
                asphalt++;
            }
            if (pixel != second.pixel(u,v)) throw new AssertionError("Unstable atlas " + x + "," + z);
            for (int y = campus.maxDecorationYAt(settings,x,z); y > 0; y--) {
                String state = campus.blockAboveAt(settings,x,y,z);
                if (air(state)) continue;
                if (!colors.containsKey(state) || pixel != colors.get(state))
                    throw new AssertionError("Atlas disagrees with top block " + x + "," + z + " " + state);
                matches++;
                break;
            }
        }
        if (matches == 0) throw new AssertionError("No architecture projected");
        if (asphalt == 0) throw new AssertionError("Road material and preview color absent from the atlas");
        report.put("roadPaletteColumns", asphalt);
        report.put("projectedColumns", matches);
        ImageIO.write(nativeImage, "png", output.resolve("woodland-native.png").toFile());
        for (var target : plan.targets()) {
            int x = target.arrivalX(), z = target.arrivalZ();
            int color = PlotPreviewRaster.renderCampus(settings,1,1,new PlotPreviewRaster.CampusViewport(x,z,1,1),1)[0];
            if (color != source.pixel(x-plan.bounds().minX(), z-plan.bounds().minZ()))
                throw new AssertionError("Creation preview and atlas disagree at " + target);
        }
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
