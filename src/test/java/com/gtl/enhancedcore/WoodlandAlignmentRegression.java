package com.gtl.enhancedcore;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.gtl.enhancedcore.common.world.campus.CampusPlanAccess;
import com.gtl.enhancedcore.common.world.plot.CampusPresetRegistry;
import com.gtl.enhancedcore.common.world.plot.CampusScene;
import com.gtl.enhancedcore.common.world.plot.FileCampus;
import com.gtl.enhancedcore.common.world.plot.PlotSettings;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import javax.imageio.ImageIO;

/** Production terrain sampling only: no client, chunks or world is created. */
final class WoodlandAlignmentRegression {
    private WoodlandAlignmentRegression() {}

    static Map<String, Object> run(Path output) throws Exception {
        var campus = FileCampus.of("natural_woodland_v9");
        var old = FileCampus.of("natural_woodland_v8");
        if (campus.plots().size() != old.plots().size()+1
                || !campus.plots().subList(0, old.plots().size()).equals(old.plots())
                || campus.markers().size() != old.markers().size()+1
                || !campus.markers().subList(0, old.markers().size()).equals(old.markers()))
            throw new AssertionError("Garden repair moved an existing machine or module");
        if (CampusPresetRegistry.isAvailableForCreation("natural_woodland_v8")
                || !CampusPresetRegistry.isAvailableForCreation("natural_woodland_v9"))
            throw new AssertionError("Creation must select the new identity without replacing existing worlds");
        var settings = PlotSettings.fileCampus("natural_woodland_v9").withMachineFrames(false);
        var definition = CampusPresetRegistry.get("natural_woodland_v9");
        JsonObject layout = read(definition.layoutResource()), architecture = read(definition.architectureResource());
        var oldPlots = read(old.definition().layoutResource()).getAsJsonArray("plots");
        for (int i = 0; i < oldPlots.size(); i++) {
            var before = oldPlots.get(i).getAsJsonObject().deepCopy();
            var after = layout.getAsJsonArray("plots").get(i).getAsJsonObject().deepCopy();
            before.remove("forecourt"); after.remove("forecourt");
            if (!before.equals(after)) throw new AssertionError("Changed an existing machine's authored geometry");
        }
        var forge = campus.plots().getLast();
        if (!forge.id().equals("gtceu:dimensionally_transcendent_dirt_forge")
                || forge.width() != 33 || forge.height() != 24 || forge.depth() != 33
                || forge.controllerX() != 332 || forge.controllerY() != 3 || forge.controllerZ() != 64)
            throw new AssertionError("Dirt forge lost its dedicated complete machine envelope");
        var plan = CampusPlanAccess.of(settings);
        var framedSettings = settings.withMachineFrames(true);
        int entrances = 0, lanes = 0;
        for (var element : layout.getAsJsonArray("plots")) {
            var plot = element.getAsJsonObject();
            var size = plot.getAsJsonArray("size");
            var court = plot.getAsJsonArray("courtBounds");
            String face = plot.get("frontFacing").getAsString();
            if (face.equals("down")) face = plot.get("upwardsFacing").getAsString();
            boolean vertical = face.equals("north") || face.equals("south");
            int px = plot.get("x").getAsInt(), pz = plot.get("z").getAsInt();
            int width = size.get(0).getAsInt(), depth = size.get(2).getAsInt();
            int dimension = vertical ? width : depth;
            int centre2 = 2*(vertical ? px : pz)+dimension-1;
            int span = dimension % 2 == 0 ? Math.max(width, depth) >= 70 ? 6 : 4
                    : Math.max(width, depth) >= 70 ? 7 : 5;
            int crossLow = (centre2-span+1)/2, crossHigh = crossLow+span-1;
            int from = switch (face) {
                case "north" -> court.get(1).getAsInt();
                case "south" -> pz+depth;
                case "west" -> court.get(0).getAsInt();
                default -> px+width;
            };
            int to = switch (face) {
                case "north" -> pz-1;
                case "south" -> court.get(3).getAsInt();
                case "west" -> px-1;
                default -> court.get(2).getAsInt();
            };
            for (int along = from; along <= to; along++) for (int cross = crossLow; cross <= crossHigh; cross++)
                clearLane(campus, settings, vertical ? cross : along, vertical ? along : cross, plot.get("id").getAsString());
            boolean joined = false;
            int fx = plot.getAsJsonArray("forecourt").get(0).getAsInt();
            int fz = plot.getAsJsonArray("forecourt").get(1).getAsInt();
            var target = plan.targets().get(entrances);
            var controller = plot.getAsJsonArray("controller");
            String site = plot.get("id").getAsString() + " #" + (plot.get("slotIndex").getAsInt() + 1);
            if (target.kind() != CampusPlanAccess.Kind.MACHINE || target.plot() != campus.plots().get(entrances)
                    || !target.plot().id().equals(plot.get("id").getAsString())
                    || target.ordinal() != plot.get("slotIndex").getAsInt() + 1
                    || target.plot().controllerX() != controller.get(0).getAsInt()
                    || target.plot().controllerY() != controller.get(1).getAsInt()
                    || target.plot().controllerZ() != controller.get(2).getAsInt()
                    || target.arrivalX() != fx || target.arrivalZ() != fz)
                throw new AssertionError(site + " does not use its authored controller and forecourt");
            if (!plan.bounds().contains(fx, fz) || plan.plots().stream().anyMatch(p -> p.contains(fx, fz)))
                throw new AssertionError(site + " has a forecourt outside the campus or inside a machine reservation");
            clearLane(campus, framedSettings, fx, fz, site + " forecourt");
            for (var roadElement : architecture.getAsJsonArray("addWalks")) {
                var road = roadElement.getAsJsonObject();
                if (road.get("halfWidth").getAsInt() > 4 || road.get("vertical").getAsBoolean() != vertical) continue;
                int axis = road.get("axis").getAsInt();
                boolean centred = road.has("centered") && road.get("centered").getAsBoolean();
                int along = vertical ? fz : fx;
                if (2*axis-(centred ? 0 : 1) == centre2
                        && road.get("start").getAsInt() <= along && along <= road.get("end").getAsInt()) joined = true;
            }
            if (!joined) throw new AssertionError("Off-centre or disconnected approach: " + plot.get("id"));
            entrances++;
        }
        if (entrances != plan.plots().size())
            throw new AssertionError("Authored entrances do not cover the teleport plan's machine plots");
        JsonObject fixtures = architecture.deepCopy();
        fixtures.getAsJsonObject("scene").remove("shapes");
        var uncut = new CampusScene(fixtures);
        Set<Long> publicCells = new HashSet<>();
        for (var element : architecture.getAsJsonArray("addWalks")) {
            var road = element.getAsJsonObject();
            int half = road.get("halfWidth").getAsInt();
            if (half > 4) continue;
            int axis = road.get("axis").getAsInt();
            boolean vertical = road.get("vertical").getAsBoolean();
            int low = axis-half+(road.get("centered").getAsBoolean() ? 1 : 0);
            for (int along = road.get("start").getAsInt(); along <= road.get("end").getAsInt(); along++)
                for (int cross = low; cross < axis+half; cross++) {
                    int x = vertical ? cross : along, z = vertical ? along : cross;
                    if (!publicCells.add((long)x << 32 ^ z & 0xffffffffL)) continue;
                    clearLane(campus, settings, x, z, "public approach");
                    if (campus.plotAt(x, z) != null) throw new AssertionError("Public path crosses a machine at "+x+","+z);
                    for (int y = 1; y <= 4; y++) {
                        String block = uncut.blockAt(x, y, z);
                        if (block != null && !block.equals("minecraft:air"))
                            throw new AssertionError("Path cuts an authored fixture at "+x+","+y+","+z+": "+block);
                    }
                }
            lanes++;
        }
        checkGardens(campus, settings);
        Path images = output.resolveSibling("woodland-alignment");
        Files.createDirectories(images);
        render(campus, settings, layout, images.resolve("collider-centred.png"), 386, 12, 230);
        render(campus, settings, layout, images.resolve("compact-entrances.png"), 80, -325, 130);
        render(campus, settings, layout, images.resolve("assembly-entrance.png"), -310, 170, 145);
        render(campus, settings, layout, images.resolve("shared-gardens-east.png"), 84, -88, 160);
        render(campus, settings, layout, images.resolve("shared-gardens-west.png"), -244, -88, 160);
        render(campus, settings, layout, images.resolve("dirt-forge-court.png"), 280, 20, 110);
        var report = new LinkedHashMap<String, Object>();
        report.put("status", "PASS");
        report.put("entrances", entrances);
        report.put("approachSegments", lanes);
        report.put("machinePositionsRetained", true);
        report.put("dirtForgeController", new int[]{332, -50, 64});
        report.put("continuousSharedPonds", true);
        report.put("worldCreated", false);
        report.put("views", images.toString());
        return report;
    }

    private static void checkGardens(FileCampus campus, PlotSettings settings) {
        for (int cx : new int[]{-164, 164}) for (int cz : new int[]{-48, 48}) {
            Set<Long> water = new HashSet<>();
            for (int x = cx-56; x <= cx+55; x++) for (int z = cz-28; z <= cz+27; z++) {
                String floor = campus.surfaceBlock(settings, x, z);
                if (!floor.startsWith("minecraft:water")) {
                    if ("minecraft:grass_block".equals(floor)) for (int y = -3; y < 0; y++) {
                        String below = campus.foundationBlockAt(x, y, z);
                        if (below != null && below.startsWith("minecraft:water"))
                            throw new AssertionError("Retired pond survives below the garden lawn");
                    }
                    continue;
                }
                water.add((long)x << 32 ^ z & 0xffffffffL);
                String bottom = campus.foundationBlockAt(x, -3, z);
                if (!campus.foundationBlockAt(x, -1, z).startsWith("minecraft:water")
                        || !campus.foundationBlockAt(x, -2, z).startsWith("minecraft:water")
                        || !("minecraft:clay".equals(bottom) || "minecraft:sea_lantern".equals(bottom)
                             || bottom != null && bottom.startsWith("minecraft:ochre_froglight")))
                    throw new AssertionError("Pond has an incomplete bottom at "+x+","+z);
                for (int[] delta : new int[][]{{-1,0},{1,0},{0,-1},{0,1}}) {
                    String neighbour = campus.surfaceBlock(settings, x+delta[0], z+delta[1]);
                    if (!neighbour.startsWith("minecraft:water") && !neighbour.equals("minecraft:white_concrete"))
                        throw new AssertionError("Pond has a broken shore at "+x+","+z+": "+neighbour);
                }
            }
            if (water.isEmpty()) throw new AssertionError("Shared garden lost its pond");
            Set<Long> visited = new HashSet<>();
            var queue = new java.util.ArrayDeque<Long>();
            queue.add(water.iterator().next());
            while (!queue.isEmpty()) {
                long cell = queue.remove();
                if (!water.contains(cell) || !visited.add(cell)) continue;
                int x = (int)(cell >> 32), z = (int)cell;
                queue.add((long)(x-1) << 32 ^ z & 0xffffffffL);
                queue.add((long)(x+1) << 32 ^ z & 0xffffffffL);
                queue.add((long)x << 32 ^ (z-1) & 0xffffffffL);
                queue.add((long)x << 32 ^ (z+1) & 0xffffffffL);
            }
            if (visited.size() != water.size()) throw new AssertionError("Shared pond is split into disconnected fragments");
        }
    }

    private static void clearLane(FileCampus campus, PlotSettings settings, int x, int z, String site) {
        String floor = campus.surfaceBlock(settings, x, z);
        if (floor == null || floor.equals("minecraft:grass_block") || floor.startsWith("minecraft:water")
                || floor.equals("minecraft:air"))
            throw new AssertionError(site+" has unpaved approach at "+x+","+z+": "+floor);
        for (int y = 1; y <= 4; y++) {
            String block = campus.blockAboveAt(settings, x, y, z);
            if (block != null && !block.equals("minecraft:air"))
                throw new AssertionError(site+" has blocked approach at "+x+","+y+","+z+": "+block);
        }
    }

    private static JsonObject read(String path) throws Exception {
        try (var reader = new InputStreamReader(FileCampus.class.getResourceAsStream(path), StandardCharsets.UTF_8)) {
            return JsonParser.parseReader(reader).getAsJsonObject();
        }
    }

    private static void render(FileCampus campus, PlotSettings settings, JsonObject layout,
                               Path output, int minX, int minZ, int side) throws Exception {
        int scale = 4;
        BufferedImage image = new BufferedImage(side*scale, side*scale, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        for (int z = 0; z < side; z++) for (int x = 0; x < side; x++) {
            String surface = campus.surfaceBlock(settings, minX+x, minZ+z);
            int color = surface.contains("grass") || surface.contains("moss") ? 0x709a4b
                    : surface.contains("water") ? 0x3278a4 : surface.contains("black_concrete") ? 0x222c35
                    : surface.contains("deepslate") || surface.contains("blackstone") ? 0x3e424b
                    : surface.contains("copper") ? 0x9a816a : surface.contains("spruce") ? 0x86633f : 0xacb4ba;
            for (int y = 1; y <= 6; y++) {
                String block = campus.blockAboveAt(settings, minX+x, y, minZ+z);
                if (block == null || block.equals("minecraft:air")) continue;
                color = block.contains("leaves") ? 0x436844 : block.contains("log") ? 0x745037
                        : block.contains("lantern") || block.contains("froglight") ? 0xf2d48d : 0x686465;
            }
            g.setColor(new Color(color));
            g.fillRect(x*scale, z*scale, scale, scale);
        }
        g.setStroke(new BasicStroke(2));
        for (var element : layout.getAsJsonArray("plots")) {
            var p = element.getAsJsonObject();
            JsonArray size = p.getAsJsonArray("size");
            int x = p.get("x").getAsInt()-minX, z = p.get("z").getAsInt()-minZ;
            g.setColor(new Color(0xffb65f));
            g.drawRect(x*scale, z*scale, size.get(0).getAsInt()*scale-1, size.get(2).getAsInt()*scale-1);
        }
        g.setColor(Color.WHITE);
        g.drawString("Production terrain plan (orange: machine envelope)", 8, 16);
        g.dispose();
        ImageIO.write(image, "png", output.toFile());
    }
}
