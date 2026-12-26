package com.gtl.enhancedcore.common.world.campus;

import com.gtl.enhancedcore.common.world.plot.FileCampus;
import com.gtl.enhancedcore.common.world.plot.PlannedCampus;
import com.gtl.enhancedcore.common.world.plot.PlotSettings;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.List;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/** Explicit campus identities, adapted without changing the authored order or geometry of published layouts. */
public final class CampusPlanAccess {
    public static final List<String> PLANNING_TIERS = List.of(
            "ULV", "LV", "MV", "HV", "EV", "IV", "LuV", "ZPM", "UV", "UHV", "UEV", "UIV", "UXV", "OpV", "MAX");
    public enum Kind { MACHINE, AE_CORE, WORKSHOP }
    /** The index is the only client-supplied destination selector accepted by the server. */
    public record Target(int index, Kind kind, PlannedCampus.Bounds bounds, PlannedCampus.Plot plot,
                         String stage, int ordinal, int arrivalX, int arrivalZ) {}
    /** tiers is aligned with plots; the original campus has no tier metadata and uses -1. */
    public record Plan(List<PlannedCampus.Plot> plots, List<PlannedCampus.Workshop> workshops,
                       PlannedCampus.Bounds bounds, PlannedCampus.Bounds aeBounds,
                       List<Integer> tiers, List<Target> targets) {
        public int planningTier(PlannedCampus.Plot plot) { return tiers.get(plots.indexOf(plot)); }
        public Target targetAt(int x, int z) {
            for (Target target : targets) if (target.bounds.contains(x, z)) return target;
            return null;
        }
    }
    private static final Map<String, Plan> PLANS = new HashMap<>();
    private static final Map<String, String> IDENTITIES = new HashMap<>();
    private CampusPlanAccess() {}

    public static synchronized Plan of(PlotSettings settings) {
        if (!settings.isCampus()) throw new IllegalArgumentException("Not a campus preset");
        return PLANS.computeIfAbsent(settings.campusKey(), key -> filePlan(FileCampus.of(settings.campusPresetId())));
    }
    /** One cached identity per explicit preset; never translated or rebuilt for travel requests. */
    public static synchronized String layoutIdentity(PlotSettings settings) {
        Plan plan = of(settings);
        return IDENTITIES.computeIfAbsent(settings.campusKey(), key -> "campus-file-v1:" + settings.campusPresetId() + ":" + FileCampus.of(settings.campusPresetId()).resourceIdentity()
                    + ":" + fingerprint(settings.roadStyle(), plan));
    }
    /** Stable binary geometry contract, also used by the frozen-preset regression fixtures. */
    public static String fingerprint(PlotSettings.RoadStyle style, Plan plan) {
        try {
            var bytes = new ByteArrayOutputStream();
            try (var out = new DataOutputStream(bytes)) {
                out.writeUTF("campus-plan-v1"); out.writeUTF(style.name());
                writeBounds(out, plan.bounds); writeBounds(out, plan.aeBounds);
                out.writeInt(plan.plots.size()); for (var plot : plan.plots) writePlot(out, plot);
                out.writeInt(plan.workshops.size());
                for (var workshop : plan.workshops) {
                    out.writeUTF(workshop.stage()); out.writeInt(workshop.x()); out.writeInt(workshop.z());
                    out.writeInt(workshop.width()); out.writeInt(workshop.depth());
                }
                out.writeInt(plan.tiers.size()); for (int tier : plan.tiers) out.writeInt(tier);
                out.writeInt(plan.targets.size());
                for (var target : plan.targets) {
                    out.writeInt(target.index); out.writeUTF(target.kind.name()); writeBounds(out, target.bounds);
                    out.writeBoolean(target.plot != null); if (target.plot != null) writePlot(out, target.plot);
                    out.writeUTF(target.stage); out.writeInt(target.ordinal); out.writeInt(target.arrivalX); out.writeInt(target.arrivalZ);
                }
            }
            return "campus-plan-v1:" + style.name() + ":" + HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes.toByteArray()));
        } catch (IOException | NoSuchAlgorithmException impossible) { throw new IllegalStateException("Cannot fingerprint campus layout", impossible); }
    }
    private static void writeBounds(DataOutputStream out, PlannedCampus.Bounds bounds) throws IOException {
        out.writeInt(bounds.minX()); out.writeInt(bounds.minZ()); out.writeInt(bounds.maxX()); out.writeInt(bounds.maxZ());
    }
    private static void writePlot(DataOutputStream out, PlannedCampus.Plot plot) throws IOException {
        out.writeUTF(plot.id()); out.writeUTF(plot.stage()); out.writeInt(plot.x()); out.writeInt(plot.z());
        out.writeInt(plot.width()); out.writeInt(plot.height()); out.writeInt(plot.depth());
        out.writeInt(plot.controllerX()); out.writeInt(plot.controllerY()); out.writeInt(plot.controllerZ());
        out.writeUTF(plot.patternResource()); out.writeInt(plot.slotIndex()); out.writeUTF(plot.theme()); out.writeUTF(plot.displayNameKey());
    }
    private static Plan filePlan(FileCampus campus) {
        List<Target> targets = new ArrayList<>();
        for (var plot : campus.plots()) {
            var entrance = campus.forecourt(plot);
            targets.add(new Target(targets.size(), Kind.MACHINE, plot.bounds(), plot, plot.stage(),
                    plot.slotIndex() + 1, entrance.x(), entrance.z()));
        }
        var ae = campus.aeEntrance();
        targets.add(new Target(targets.size(), Kind.AE_CORE, campus.aeCoreBounds(), null, "ae", 0, ae.x(), ae.z()));
        var workshops = campus.workshops();
        for (int i = 0; i < workshops.size(); i++) {
            var w = workshops.get(i);
            var entrance = campus.workshopEntrance(i);
            targets.add(new Target(targets.size(), Kind.WORKSHOP,
                    new PlannedCampus.Bounds(w.x(), w.z(), w.x() + w.width() - 1, w.z() + w.depth() - 1),
                    null, w.stage(), i + 1, entrance.x(), entrance.z()));
        }
        return new Plan(campus.plots(), workshops, campus.bounds(), campus.aeCoreBounds(),
                campus.plots().stream().map(p -> campus.planningTier(p.id())).toList(), List.copyOf(targets));
    }
}
