package com.gtl.enhancedcore.common.grid;

import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.feature.IRecipeLogicMachine;
import com.gtl.enhancedcore.common.machine.WirelessChargerMachine;
import java.math.*;
import java.util.*;
import net.minecraft.nbt.*;
import net.minecraft.server.level.ServerPlayer;

final class GridStatus {
    private GridStatus() {}
    static CompoundTag top(ServerPlayer player) {
        var account = GridFlow.account(player.getUUID());
        // Charges with private locations still contribute to the grid total and the remainder.
        var view = GridFlow.window.snapshot(GridFlow.tick(), account, site ->
                GridAccess.visible(player, player.server.getLevel(net.minecraft.resources.ResourceKey.create(
                        net.minecraft.core.registries.Registries.DIMENSION, site.dimension())), site.pos()));
        var data = new CompoundTag();
        data.putString("grid", account.toString());
        data.putInt("ticks", view.ticks());
        data.putString("total", view.total().toString());
        data.putString("unknown", view.unknown().toString());
        data.putString("other", view.other().toString());
        var list = new ListTag();
        for (var entry : view.top()) {
            var site = entry.source();
            var row = new CompoundTag();
            row.putString("name", entry.name());
            row.putString("type", site.type());
            row.putString("dim", site.dimension().toString());
            row.putLong("pos", site.pos().asLong());
            row.putString("eu", entry.eu().toString());
            row.putString("average", new BigDecimal(entry.eu()).divide(BigDecimal.valueOf(view.ticks()), 2,
                    RoundingMode.HALF_UP).stripTrailingZeros().toPlainString());
            row.putString("share", new BigDecimal(entry.eu()).movePointRight(2)
                    .divide(new BigDecimal(view.total()), 2, RoundingMode.HALF_UP).toPlainString() + "%");
            list.add(row);
        }
        data.put("rows", list);
        return data;
    }

    static CompoundTag settings(MetaMachine machine, ServerPlayer player) {
        var data = new CompoundTag();
        var profile = GridProfile.of(machine);
        data.putString("name", profile.name);
        data.putLong("revision", profile.revision);
        data.putString("type", machine.getDefinition().getDescriptionId());
        data.putBoolean("on", profile.enabled);
        data.putString("min", profile.floor.toString());
        data.putString("resume", profile.resume.toString());
        UUID configured = GridFlow.account(GridGuard.configuredOwner(machine));
        var grid = profile.blocked() || configured == null ? profile.account : configured;
        boolean manual = machine instanceof IRecipeLogicMachine work && !work.getRecipeLogic().isWorkingEnabled()
                || machine instanceof WirelessChargerMachine charger && !charger.isWorkingEnabled();
        boolean shared = GridGuard.sharedInput(machine);
        data.putBoolean("shared", shared);
        data.putString("state", manual ? "manual" : profile.blocked() ? "protected" :
                !profile.enabled ? "disabled" : shared ? "partial" : grid == null ? "unconfirmed" : "armed");
        if (grid != null && grid.equals(GridFlow.account(player.getUUID()))) {
            data.putString("balance", GridFlow.balance(grid).toString());
        }
        if (profile.next.signum() > 0 && Objects.equals(profile.account, grid))
            data.putString("next", profile.next.toString());
        if (profile.blocked() && !manual) data.putString("required",
                profile.floor.add(profile.held.get(profile.account)).max(profile.resume).toString());
        data.putBoolean("supported", GridFlow.installed);
        return data;
    }

    static String save(MetaMachine machine, long revision, String name, boolean on, String min, String resume) {
        var profile = GridProfile.of(machine);
        if (profile.revision != revision) return "stale";
        if (name != null) {
            if (!GridProfile.validName(name)) return "invalidName";
            profile.name = name.strip();
            GridFlow.window.rename(profile.identity, profile.name);
            if (machine instanceof com.gregtechceu.gtceu.api.machine.feature.multiblock.IMultiController controller)
                for (var part : controller.getParts())
                    if (part instanceof MetaMachine m) GridFlow.partChanged(m);
        } else {
            if (!GridFlow.installed) return "unsupported";
            if (!min.matches("[0-9]{1,256}") || !resume.matches("[0-9]{1,256}")) return "invalid";
            var floor = GridProfile.number(min);
            var recovery = GridProfile.number(resume);
            if (recovery.compareTo(floor) < 0) return "threshold";
            profile.enabled = on;
            profile.floor = floor;
            profile.resume = recovery;
            if (!on) profile.held.clear();
            profile.wake(machine);
        }
        profile.revision++;
        machine.markDirty();
        return "saved";
    }
}
