package com.gtl.enhancedcore.common.faulthistory;

import static com.gtl.enhancedcore.common.faulthistory.FaultLedger.*;
import com.gtl.enhancedcore.common.faulthistory.FaultLedger.Device;
import static com.gtl.enhancedcore.common.faulthistory.FaultRuntime.*;

import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gtl.enhancedcore.common.grid.FaultGrid;
import com.gtl.enhancedcore.common.grid.GridInsights;
import java.math.BigInteger;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.registries.ForgeRegistries;

/** Only translated at the destination. Never reconstruct evidence from a current inspection. */
final class FaultText {
    private FaultText() {}
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm:ss", Locale.ROOT);
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss XXX", Locale.ROOT);
    static Component tr(String key, Object... args) {
        return Component.translatable("gtl_enhancedcore.fault_history." + key, args);
    }
    static Component name(MetaMachine m) {
        String current = FaultFacts.text(GridInsights.customName(m));
        return current.isBlank() ? Component.translatable(m.getDefinition().getDescriptionId()) : Component.literal(current);
    }
    static Component reason(Reason cause) { return tr("reason." + cause.key()); }
    static Component state(End end) { return tr("end." + end.name().toLowerCase(Locale.ROOT)); }
    static Component mode(Mode mode) { return tr("mode." + mode.name().toLowerCase(Locale.ROOT)); }
    static Component duration(long ms) {
        if (ms > 0 && ms < 1000) return tr("ms", ms);
        long tenths = ms / 100 + (ms % 100 >= 50 ? 1 : 0);
        long seconds = tenths / 10;
        String tail = Long.toString(seconds % 60);
        if (tenths % 10 != 0) tail += "." + tenths % 10;
        return seconds < 60 ? tr("sec", tail) : tenths % 600 == 0 ? tr("min", seconds / 60)
                : tr("span", seconds / 60, tail);
    }
    static String time(long at, int zone) { return TIME.format(Instant.ofEpochMilli(at).atOffset(ZoneOffset.ofTotalSeconds(zone))); }
    static String when(Event e) { return time(e.at, e.scene.zoneSeconds()); }
    static Component summary(Event e) {
        if (point(e)) return tr("pair", reason(e.reason), state(e.outcome));
        return tr(e.open() ? "current" : "previous", reason(e.reason), duration(e.elapsed(book.clock)), state(e.outcome));
    }
    static boolean point(Event e) { return e.outcome == End.SNAPSHOT || e.outcome == End.SWITCHED; }
    static Component progress(Scene s) {
        return s.total() > 0 && s.progress() >= 0 ? tr("progress", s.progress(), s.total(), s.progressUnit()) : tr("unchecked");
    }
    static Component rate(Totals totals) {
        int n = totals.rate();
        return n < 0 ? tr("unsampled") : tr("rate", (n / 10) + "." + (n % 10) + "%");
    }
    private static boolean balance(Event e) {
        return switch (e.reason) {
            case GRID_LOW, GRID_SHARED, GRID_RESERVE, GRID_RESUME, GRID_PAYMENT -> true;
            default -> false;
        };
    }
    private static Component amount(Reading r, long value) {
        return "item".equals(r.unit()) ? tr("items", value) : tr("amount", value, r.unit());
    }
    static Component proof(Event e) {
        if (e.outcome == End.SNAPSHOT) return tr("kept");
        if (e.outcome == End.SWITCHED) return tr("mode_record");
        if (e.outcome != End.RECOVERED && e.outcome != End.ACCEPTING) return state(e.outcome);
        if (e.result.inserted() > 0) return tr("accepted", amount(e.result, e.result.inserted()), amount(e.result, e.result.remaining()));
        return tr("proof." + e.phase.name().toLowerCase(Locale.ROOT));
    }
    private static Component measurement(Reading r, boolean privateValue) {
        if (r.unit().equals("mode")) return tr("switched", r.required(), r.available());
        if (r.remaining() >= 0) return tr("return", amount(r, r.remaining()), amount(r, r.inserted()));
        if (r.required().isEmpty()) return tr("unchecked");
        Object unit = switch (r.unit()) {
            case "tier" -> tr("tier");
            case "item" -> tr("item");
            default -> r.unit();
        };
        return privateValue || r.available().isEmpty() ? tr("needed", r.required(), unit)
                : tr("sample", r.required(), r.available(), unit);
    }
    static Component evidence(ServerPlayer p, Event e) {
        if (e.outcome == End.SNAPSHOT) return tr("slot", (long)e.scene.slot() + 1);
        return measurement(e.first, restricted(p, e));
    }
    static boolean restricted(ServerPlayer p, Event e) {
        return balance(e) && !FaultGrid.canReadBalance(p, e.balanceOwner);
    }
    static Component interval(Event e) {
        if (point(e)) return tr("instant", when(e));
        return tr("interval", when(e), e.open() ? tr("now") : time(e.endedAt, e.scene.zoneSeconds()),
                duration(e.elapsed(book.clock)));
    }
    static Component recipe(Scene scene) {
        return scene.recipe().isEmpty() ? tr("unconfirmed") : Component.literal(scene.recipe());
    }
    /** Translate the captured type without looking up today's recipe. Detailed evidence keeps both full IDs. */
    static Component briefRecipe(Scene scene) {
        String type = scene.recipeType();
        if (type.isBlank() || ResourceLocation.tryParse(type) == null) return recipe(scene);
        var category = Component.translatableWithFallback(type.replace(':', '.'), type);
        String id = scene.recipe();
        if (id.isBlank()) return tr("pair", category, tr("unconfirmed"));
        if (id.startsWith(type + "/") && id.length() > type.length() + 1) id = id.substring(type.length() + 1);
        return tr("pair", category, Component.literal(id));
    }
    static Component parallel(Scene scene) {
        if (scene.actual() < 0 && scene.reserved() < 0) return tr("parallel_unknown");
        return tr("parallel_counts", scene.actual() < 0 ? "?" : scene.actual(), scene.reserved() < 0 ? "?" : scene.reserved());
    }
    static Component material(Event e) {
        var key = FaultHistoryAccess.key(e);
        if (key != null) return key.getDisplayName().plainCopy();
        // A reload leaves only the recorded registry ID and unit. Do not invent a stack, variant or action.
        String recorded = e.scene.material();
        if (recorded.isBlank()) return tr("unconfirmed");
        var id = ResourceLocation.tryParse(recorded);
        if (id != null) {
            if ("item".equals(e.first.unit()) && ForgeRegistries.ITEMS.containsKey(id)) {
                var item = ForgeRegistries.ITEMS.getValue(id);
                if (item != null) return Component.translatableWithFallback(item.getDescriptionId(), recorded);
            }
            if ("mB".equals(e.first.unit()) && ForgeRegistries.FLUIDS.containsKey(id)) {
                var fluid = ForgeRegistries.FLUIDS.getValue(id);
                if (fluid != null) return Component.translatableWithFallback(fluid.getFluidType().getDescriptionId(), recorded);
            }
        }
        return Component.literal(recorded);
    }
    static Component materialLine(Event e) {
        return tr(e.role == Role.UNSPECIFIED ? "material" : "role." + e.role.name().toLowerCase(Locale.ROOT), material(e));
    }
    private static String advice(Reason cause) {
        return switch (cause) {
            case ME_POWER -> "ae";
            case ME_OFFLINE, ME_NODE, ME_DENIED, ME_BINDING -> "node";
            case ME_STORAGE, ME_LIMIT, ME_REJECTED, OUTPUT, BYPRODUCT, LEFTOVER, REFUND -> "output";
            case GRID_LOW, GRID_OWNER, GRID_PAYMENT, GRID_RESERVE, GRID_RESUME, GRID_SHARED, GRID_OFFLINE -> "grid";
            case ENERGY, SUPPLY, VOLTAGE, INPUT_RATE, PAYMENT, LOCAL_SHARED -> "power";
            case GENERATION -> "generator";
            case INGREDIENT, CATALYST, FLUID, CONTINUOUS, TOOL, CIRCUIT -> "supply";
            case STRUCTURE, PARTS -> "structure";
            case DISABLED, REDSTONE, MODE -> "switch";
            case PATTERN, FINGERPRINT, LOCK, RECIPE -> "pattern";
            default -> "condition";
        };
    }
    static List<Component> detail(ServerPlayer p, Device d, Event e) {
        var branch = e.scene.link() == null ? null : FaultHistoryAccess.branch(p, FaultScope.attached(d), e);
        return detail(d, e, restricted(p, e), branch != null, branch != null && branch.ended());
    }
    static List<Component> detail(Device d, Event e, boolean restricted, boolean linked, boolean ended) {
        var s = e.scene;
        var first = e.first;
        var rows = new ArrayList<Component>();
        rows.add(summary(e));
        rows.add(interval(e));
        rows.add(tr("recipe", recipe(s)));
        rows.add(tr("pair", progress(s), parallel(s)));
        if (!s.material().isEmpty()) rows.add(materialLine(e));
        if (e.outcome != End.SNAPSHOT) rows.add(tr("first", measurement(first, restricted)));
        if (Double.isFinite(first.ae())) rows.add(tr("ae", first.ae()));
        if (first.storable() >= 0) rows.add(tr(e.reason == Reason.ME_LIMIT ? "small_offer" : "storable",
                amount(first, first.storable())));
        if (!e.received.isEmpty()) rows.add(tr("received", e.received, first.unit().equals("item") ? tr("item") : first.unit()));
        if (restricted) rows.add(tr("restricted"));
        if (e.paymentKnown || e.reason == Reason.GRID_RESERVE) {
            rows.add(tr(!e.paymentKnown ? "unchecked" : e.settlement ? "settlement" : "preflight"));
            if (!restricted && !first.reserve().isEmpty() && !first.available().isEmpty()) {
                var free = new BigInteger(first.available()).subtract(new BigInteger(first.reserve())).max(BigInteger.ZERO);
                rows.add(tr("reserve", first.reserve(), free.toString()));
                if (!first.threshold().isEmpty()) rows.add(tr("resume", first.threshold()));
            }
        }
        if (!first.equals(e.latest)) {
            rows.add(tr("last", measurement(e.latest, restricted)));
            if (Double.isFinite(e.latest.ae())) rows.add(tr("ae", e.latest.ae()));
        }
        if (!restricted && (!e.maximum.equals(first.required()) || !e.minimum.equals(first.available()))
                && !e.maximum.isEmpty() && !e.minimum.isEmpty())
            rows.add(tr("extrema", e.maximum, e.minimum, first.unit().equals("item") ? tr("item") : first.unit()));
        if (e.fault()) rows.add(tr("confirmed", time(e.lastAt, s.zoneSeconds()), e.attempts));
        if (!point(e)) rows.add(tr("elapsed", e.ticks(book.clock), e.elapsed(book.clock)));
        if (!e.open()) rows.add(tr("proof", proof(e)));
        rows.add(tr("advice." + advice(e.reason)));
        rows.add(tr("where", tr("origin." + s.source()), tr("phase." + e.phase.name().toLowerCase(Locale.ROOT))));
        rows.add(tr(s.paid() ? "paid" : "paid_unknown"));
        if (!s.recipeType().isEmpty()) rows.add(tr("type", s.recipeType()));
        if (s.slot() >= 0) rows.add(tr("slot", (long)s.slot() + 1));
        if (!e.task.equals(MACHINE)) rows.add(tr("task", e.task.toString()));
        if (s.batch() > 0) rows.add(tr("batch", s.batch()));
        if (s.link() != null) {
            if (linked) {
                if (ended) rows.add(tr("finished"));
                rows.add(tr("order_id", s.link().order().toString()));
                rows.add(tr("dispatch", s.link().dispatch().toString()));
                rows.add(tr("buffer", s.link().buffer().toString()));
            } else rows.add(tr("historical"));
        }
        rows.add(tr("original", s.name().isBlank() ? d.site.type() : s.name()));
        var pos = BlockPos.of(d.site.pos());
        rows.add(tr("location", d.site.dimension(), pos.getX(), pos.getY(), pos.getZ()));
        rows.add(tr("server_time", DATE.format(Instant.ofEpochMilli(e.at).atOffset(ZoneOffset.ofTotalSeconds(s.zoneSeconds())))));
        rows.add(tr("tick", e.start));
        return List.copyOf(rows);
    }
}
