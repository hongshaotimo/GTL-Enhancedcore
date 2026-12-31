package com.gtl.enhancedcore.common.world.plot;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.HexFormat;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.concurrent.ConcurrentHashMap;

/** Shared file-backed terrain engine; every preset owns separate immutable geometry and material state. */
public final class FileCampus {
    private static final Map<String, FileCampus> CACHE = new ConcurrentHashMap<>();
    private static final Map<String,Integer> DIRECTION_AXES = Map.of("east",0,"west",0,"up",1,"down",1,"north",2,"south",2);
    private final CampusPresetRegistry.Definition definition;
    private final CampusScene scene;
    interface Terrain {
        Set<String> materials();
        boolean hasTerrain(int x, int z);
        String surfaceBlock(int x, int z);
        String foundationBlockAt(int x, int y, int z);
        String blockAboveAt(PlotSettings settings, int x, int y, int z);
        int maxDecorationYAt(PlotSettings settings, int x, int z);
        default int landscapeHeight() { return 0; }
        default int minimumDepth() { return 9; }
        default void fingerprint(MessageDigest digest) {}
    }
    private final Terrain woodland;
    private final boolean physicalSigns;
    private final boolean authoritativeSurface;
    private final String GREEN;
    private final PlannedCampus.Bounds BOUNDS,AE;
    private final Set<String> MATERIALS;
    private final Plan plan;
    public static FileCampus of(String id) {
        return CACHE.computeIfAbsent(id, key -> new FileCampus(CampusPresetRegistry.get(key)));
    }
    public FileCampus(CampusPresetRegistry.Definition definition) {
        this.definition=definition;
        if (!definition.engine().equals("woodland_sites"))
            throw new IllegalArgumentException("Unknown campus engine: "+definition.engine());
        JsonObject layout=read(definition.layoutResource());
        JsonObject architecture=read(definition.architectureResource());
        physicalSigns=!architecture.has("physicalSigns") || architecture.get("physicalSigns").getAsBoolean();
        authoritativeSurface=architecture.has("authoritativeSurface") && architecture.get("authoritativeSurface").getAsBoolean();
        scene=architecture.has("scene") ? new CampusScene(architecture) : null;
        var m=definition.materials();
        GREEN=m.get("green");
        Set<String> palette=new LinkedHashSet<>();
        if(scene!=null) palette.addAll(scene.materials());
        BOUNDS=readBounds(layout,"bounds");AE=readBounds(layout,"aeBounds");
        plan=build(read(definition.catalogResource()),layout);
        woodland=woodlandTerrain(layout, architecture);
        palette.addAll(PlannedCampus.materials());
        palette.addAll(woodland.materials());
        palette.addAll(m.values());MATERIALS=Set.copyOf(palette);
    }
    private Terrain woodlandTerrain(JsonObject layout, JsonObject architecture) {
        Map<PlannedCampus.Plot, PlannedCampus.Bounds> courts = new HashMap<>();
        Map<PlannedCampus.Plot, Forecourt> westEntrances = new HashMap<>();
        Map<PlannedCampus.Plot, Integer> elevations = new HashMap<>();
        var sites = layout.getAsJsonArray("plots");
        for (int i=0; i<sites.size(); i++) {
            var site = sites.get(i).getAsJsonObject();
            var plot = plan.plots.get(i);
            if (site.has("courtBounds")) courts.put(plot, readBounds(site,"courtBounds"));
            if (site.has("elevation")) elevations.put(plot, site.get("elevation").getAsInt());
            if (site.has("forecourt") && site.has("frontFacing") && site.get("frontFacing").getAsString().equals("west"))
                westEntrances.put(plot, plan.forecourts.get(plot));
        }
        if (architecture.has("groundMap"))
            return new CampusGroundMap(BOUNDS, plan.plots, elevations, architecture.getAsJsonObject("groundMap"));
        return new PlannedCampus.SiteTerrain(BOUNDS, plan.plots, courts, westEntrances, elevations, architecture);
    }
    private static PlannedCampus.Bounds readBounds(JsonObject layout,String key) {
        return readBounds(layout.getAsJsonArray(key));
    }
    private static PlannedCampus.Bounds readBounds(com.google.gson.JsonArray b) {
        return new PlannedCampus.Bounds(b.get(0).getAsInt(),b.get(1).getAsInt(),b.get(2).getAsInt(),b.get(3).getAsInt());
    }
    public String id() { return definition.id(); }
    public String catalogResource() { return definition.catalogResource(); }
    public CampusPresetRegistry.Definition definition() { return definition; }
    public boolean physicalSigns() { return physicalSigns; }
    /** Explicitly authored scenes also own their foundation instead of the legacy AE gallery. */
    public boolean authoritativeTerrain() { return scene != null && authoritativeSurface; }
    public String resourceIdentity() {
        try {
            var digest=MessageDigest.getInstance("SHA-256");
            for(String value:List.of(definition.id(),definition.engine(),new TreeMap<>(definition.materials()).toString(),
                    new TreeMap<>(definition.dimensions()).toString(),new TreeMap<>(definition.previewColors()).toString()))
                digest.update(value.getBytes(StandardCharsets.UTF_8));
            var resources = new ArrayList<>(List.of(definition.catalogResource(), definition.layoutResource(), definition.architectureResource()));
            if (!(woodland instanceof CampusGroundMap))
                resources.addAll(List.of(PlannedCampus.CATALOG, PlannedCampus.FROZEN_LAYOUT_RESOURCE));
            for(String resource:resources)
                try(var stream=FileCampus.class.getResourceAsStream(resource)) { digest.update(stream.readAllBytes()); }
            woodland.fingerprint(digest);
            return HexFormat.of().formatHex(digest.digest());
        } catch(IOException | NoSuchAlgorithmException error) { throw new IllegalStateException("Cannot fingerprint preset resources",error); }
    }
    /** Marker-only metadata never becomes an independent reservation or travel destination. */
    public record ControllerMarker(PlannedCampus.Plot plot, String host, String frontFacing, String upwardsFacing) {
        public ControllerMarker {
            if (!DIRECTION_AXES.containsKey(frontFacing) || !DIRECTION_AXES.containsKey(upwardsFacing)
                    || DIRECTION_AXES.get(frontFacing).equals(DIRECTION_AXES.get(upwardsFacing)))
                throw new IllegalArgumentException("Invalid controller orientation for " + plot.id());
        }
    }
    public record Forecourt(int x, int z) {}
    private record SharedYard(PlannedCampus.Workshop pad, Forecourt entrance, List<String> machineIds) {}
    private record Plan(List<PlannedCampus.Plot> plots, List<ControllerMarker> markers,
                        Map<PlannedCampus.Plot, ControllerMarker> primary,
                        List<SharedYard> yards, Forecourt aeEntrance,
                        Map<PlannedCampus.Plot,List<String>> searchIds,
                        Map<PlannedCampus.Plot, Forecourt> forecourts, Map<String,Integer> tiers, int shared, int height) {}
    public Set<String> materials() { return MATERIALS; }
    public List<PlannedCampus.Plot> plots() { return plan.plots; }
    public Forecourt forecourt(PlannedCampus.Plot plot) { return plan.forecourts.get(plot); }
    public Forecourt aeEntrance() { return plan.aeEntrance; }
    public Forecourt workshopEntrance(int index) { return plan.yards.get(index).entrance; }
    public List<String> workshopIds(int index) { return plan.yards.get(index).machineIds; }
    public List<String> searchIds(PlannedCampus.Plot plot) { return plan.searchIds.get(plot); }
    public List<ControllerMarker> markers() { return plan.markers; }
    /** Includes plots with preplaceMarker=false, even when no ghost block is generated. */
    public ControllerMarker primary(PlannedCampus.Plot plot) { return plan.primary.get(plot); }
    public List<PlannedCampus.Workshop> workshops() { return plan.yards.stream().map(SharedYard::pad).toList(); }
    public PlannedCampus.Bounds bounds() { return BOUNDS; }
    public PlannedCampus.Bounds aeCoreBounds() { return AE; }
    public PlannedCampus.Bounds previewBounds(boolean overview) {
        return overview ? BOUNDS : PlannedCampus.previewBounds(false);
    }
    public int sharedMachineCount() { return plan.shared; }
    public int planningTier(String id) { return plan.tiers.get(id); }
    public int minimumDepth() { return woodland.minimumDepth(); }
    public int maxHeight() { return Math.max(woodland.landscapeHeight(), scene==null?plan.height:Math.max(plan.height,scene.maxHeight())); }
    public boolean fitsHeight(PlotSettings settings) { return settings.surfaceY()+maxHeight()<=319; }
    public boolean hasTerrain(int x, int z) {
        return woodland.hasTerrain(x,z);
    }
    public PlannedCampus.Plot plotAt(int x,int z) {
        for (var plot : plots()) if (plot.contains(x,z)) return plot;
        return null;
    }
    public String surfaceBlock(PlotSettings settings,int x,int z) {
        if (scene != null && woodland.hasTerrain(x,z)) {
            String authored=scene.blockAt(x,0,z);
            if (authored!=null) return authored;
        }
        return woodland.surfaceBlock(x,z);
    }
    public String foundationBlockAt(int x,int y,int z) {
        String authored=scene==null?null:scene.blockAt(x,y,z);
        return authored==null?woodland.foundationBlockAt(x,y,z):authored;
    }
    public String blockAboveAt(PlotSettings settings,int x,int y,int z) {
        if (scene != null && y>0 && woodland.hasTerrain(x,z)) {
            String authored=scene.decorationAt(x,y,z,"minecraft:air");
            if (authored!=null) return authored;
            if (y<=2) {
                String floor=scene.blockAt(x,0,z);
                if (floor!=null && !floor.equals(GREEN)) return null;
            }
        }
        return woodland.blockAboveAt(settings,x,y,z);
    }
    public int maxDecorationYAt(PlotSettings settings,int x,int z) {
        int top=woodland.maxDecorationYAt(settings,x,z);
        return scene==null ? top : Math.max(top,scene.decorationTop(x,z,"minecraft:air"));
    }
    public int previewColorAt(int x,int z) {
        if (scene != null && woodland.hasTerrain(x,z)) {
            int overlay = scene.previewOverlay(x,z);
            if (overlay != 0) return overlay;
        }
        if (woodland instanceof CampusGroundMap map) return map.previewColor(x, z);
        return PlannedCampus.previewColor(surfaceBlock(null,x,z));
    }
    private JsonObject read(String resource) {
        var stream=FileCampus.class.getResourceAsStream(resource);
        if (stream==null) throw new IllegalStateException("Missing campus resource "+resource);
        try(var reader=new InputStreamReader(stream,StandardCharsets.UTF_8)) {
            return JsonParser.parseReader(reader).getAsJsonObject();
        } catch(IOException error) { throw new IllegalStateException("Cannot read campus resource",error); }
    }
    private Forecourt entrance(JsonObject entry, String key) {
        var arrival = entry.getAsJsonArray(key);
        if (arrival == null || arrival.size() != 2)
            throw new IllegalArgumentException("Missing or invalid campus entrance: " + key);
        var point = new Forecourt(arrival.get(0).getAsInt(), arrival.get(1).getAsInt());
        if (!BOUNDS.contains(point.x(), point.z()) || point.x() == 0 && point.z() == 0)
            throw new IllegalArgumentException("Invalid campus arrival " + point);
        return point;
    }
    private Plan build(JsonObject catalog,JsonObject layout) {
        Map<String,JsonObject> machines=new HashMap<>(); Map<String,Integer> tiers=new HashMap<>();
        for(var element:catalog.getAsJsonArray("reservations")) {
            var machine=element.getAsJsonObject(); String id=machine.get("id").getAsString();
            if (machines.put(id,machine) != null) throw new IllegalArgumentException("Duplicate machine: " + id);
            tiers.put(id,machine.get("planningTier").getAsInt());
        }
        int structureHeight = layout.has("maxStructureHeight") ? layout.get("maxStructureHeight").getAsInt() : 0;
        int height=0;
        List<PlannedCampus.Plot> plots=new ArrayList<>();
        List<ControllerMarker> markers=new ArrayList<>();
        Map<PlannedCampus.Plot, ControllerMarker> primary = new HashMap<>();
        Map<PlannedCampus.Plot,List<String>> searchIds = new HashMap<>();
        Map<PlannedCampus.Plot, Forecourt> forecourts = new HashMap<>();
        for(var element:layout.getAsJsonArray("plots")) {
            var p=element.getAsJsonObject();String id=p.get("id").getAsString();var m=machines.get(id);
            if (m == null) throw new IllegalArgumentException("No catalog entry for " + id);
            var aliases = new LinkedHashSet<String>();
            aliases.add(id);
            if (m.has("memberIds")) for (var member : m.getAsJsonArray("memberIds")) aliases.add(member.getAsString());
            var size=p.has("size")?p.getAsJsonArray("size"):m.getAsJsonArray("size");
            var anchor=p.has("groundOffset")?p.getAsJsonArray("groundOffset"):m.getAsJsonArray("groundOffset");
            if(size.size()!=3 || anchor.size()!=3 || size.asList().stream().anyMatch(n->n.getAsInt()<1))
                throw new IllegalArgumentException("Invalid oriented reservation for "+id);
            int x=p.get("x").getAsInt(),z=p.get("z").getAsInt();
            var controller=p.has("controller")?p.getAsJsonArray("controller"):null;
            if(controller!=null && controller.size()!=3
                    || p.has("preplaceMarker") && (!p.get("preplaceMarker").isJsonPrimitive()
                    || !p.get("preplaceMarker").getAsJsonPrimitive().isBoolean()))
                throw new IllegalArgumentException("Invalid primary controller marker for "+id);
            var plot=new PlannedCampus.Plot(id,p.get("stage").getAsString(),x,z,
                    size.get(0).getAsInt(),size.get(1).getAsInt(),size.get(2).getAsInt(),
                    controller==null?x+anchor.get(0).getAsInt():controller.get(0).getAsInt(),
                    controller==null?1+anchor.get(1).getAsInt():controller.get(1).getAsInt(),
                    controller==null?z+anchor.get(2).getAsInt():controller.get(2).getAsInt(),
                    m.get("patternResource").getAsString(),p.get("slotIndex").getAsInt(),m.get("theme").getAsString(),
                    m.has("displayNameKey")?m.get("displayNameKey").getAsString():"");
            plots.add(plot);
            forecourts.put(plot, entrance(p, "forecourt"));
            var controllerMarker = new ControllerMarker(plot, "",
                    p.has("frontFacing") ? p.get("frontFacing").getAsString() : "north",
                    p.has("upwardsFacing") ? p.get("upwardsFacing").getAsString() : "up");
            primary.put(plot, controllerMarker);
            if (!p.has("preplaceMarker") || p.get("preplaceMarker").getAsBoolean()) markers.add(controllerMarker);
            int lift = p.has("elevation") ? p.get("elevation").getAsInt() : 0;
            if (lift < 0 || (long)lift + plot.height() + 1 > 383 || !plot.contains(plot.controllerX(), plot.controllerZ())
                    || plot.controllerY() <= lift || plot.controllerY() > lift + plot.height())
                throw new IllegalArgumentException("Invalid machine envelope or controller for " + id);
            height = Math.max(height, lift + plot.height() + 1); // Include the optional top frame.
            if(p.has("controllerMarkers")) for(var markerElement:p.getAsJsonArray("controllerMarkers")) {
                var marker=markerElement.getAsJsonObject();
                var markerSize=marker.getAsJsonArray("size");
                var position=marker.getAsJsonArray("controller");
                var box=marker.getAsJsonArray("bounds");
                String front=marker.get("frontFacing").getAsString(),up=marker.get("upwardsFacing").getAsString();
                if(markerSize.size()!=3 || position.size()!=3 || box==null || box.size()!=6)
                    throw new IllegalArgumentException("Invalid attached controller marker for "+id);
                int width=markerSize.get(0).getAsInt(),markerHeight=markerSize.get(1).getAsInt(),depth=markerSize.get(2).getAsInt();
                // The rotated module's controller can be anywhere inside its authored world-space bounds.
                int minX=box.get(0).getAsInt(),minY=box.get(1).getAsInt(),minZ=box.get(2).getAsInt();
                int maxX=box.get(3).getAsInt(),maxY=box.get(4).getAsInt(),maxZ=box.get(5).getAsInt();
                if(width<1 || markerHeight<1 || depth<1 || (long)maxX-minX+1!=width
                        || (long)maxY-minY+1!=markerHeight || (long)maxZ-minZ+1!=depth
                        || !plot.contains(minX,minZ) || !plot.contains(maxX,maxZ)
                        || minY<=lift || maxY>lift+plot.height())
                    throw new IllegalArgumentException("Invalid attached controller dimensions for "+id);
                int mx=position.get(0).getAsInt(),my=position.get(1).getAsInt(),mz=position.get(2).getAsInt();
                var markerPlot=new PlannedCampus.Plot(marker.get("id").getAsString(),plot.stage(),minX,minZ,
                        width,markerHeight,depth,mx,my,mz,"",marker.get("slot").getAsInt(),plot.theme(),
                        marker.has("displayNameKey")?marker.get("displayNameKey").getAsString():"");
                String host = marker.get("host").getAsString();
                if (!host.equals(id + "#" + (plot.slotIndex()+1)) || markerPlot.slotIndex()<0
                        || !markerPlot.contains(mx,mz) || my<minY || my>maxY)
                    throw new IllegalArgumentException("Invalid attached controller for " + id);
                markers.add(new ControllerMarker(markerPlot,host,front,up));
                aliases.add(markerPlot.id());
            }
            searchIds.put(plot, List.copyOf(aliases));
        }
        List<SharedYard> yards = new ArrayList<>();
        var shared = new LinkedHashSet<String>();
        for (var member : catalog.getAsJsonArray("effectiveSharedIds")) shared.add(member.getAsString());
        int sharedCount = shared.size();
        for (var element : layout.getAsJsonArray("workshops")) {
            var row = element.getAsJsonObject();
            var pad = new PlannedCampus.Workshop(row.get("stage").getAsString(), row.get("x").getAsInt(),
                    row.get("z").getAsInt(), row.get("width").getAsInt(), row.get("depth").getAsInt());
            if (pad.width() < 1 || pad.depth() < 1 || !BOUNDS.contains(pad.x(), pad.z())
                    || (long)pad.x() + pad.width() - 1 > BOUNDS.maxX() || (long)pad.z() + pad.depth() - 1 > BOUNDS.maxZ())
                throw new IllegalArgumentException("Invalid workshop " + pad);
            var ids = new ArrayList<String>();
            for (var member : row.getAsJsonArray("machineIds")) {
                String id = member.getAsString();
                if (!shared.remove(id)) throw new IllegalArgumentException("Unknown or repeated workshop member " + id);
                ids.add(id);
            }
            yards.add(new SharedYard(pad, entrance(row,"forecourt"), List.copyOf(ids)));
        }
        if (!shared.isEmpty()) throw new IllegalArgumentException("Missing shared machines " + shared);
        return new Plan(List.copyOf(plots),List.copyOf(markers),Map.copyOf(primary),List.copyOf(yards),entrance(layout,"aeForecourt"),
                Map.copyOf(searchIds),Map.copyOf(forecourts),Map.copyOf(tiers),sharedCount,Math.max(height, structureHeight));
    }
}
