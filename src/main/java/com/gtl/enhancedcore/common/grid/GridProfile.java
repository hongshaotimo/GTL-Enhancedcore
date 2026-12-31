package com.gtl.enhancedcore.common.grid;

import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.feature.IRecipeLogicMachine;
import java.math.BigInteger;
import java.util.*;
import net.minecraft.nbt.CompoundTag;

/** Lives on one block entity, never on an item or in a coordinate-only map. */
public final class GridProfile {
    public interface Host {
        GridProfile enhanced$grid();
    }
    public static GridProfile of(MetaMachine machine) {
        return machine instanceof Host host ? host.enhanced$grid() : null;
    }

    static final String KEY = "GTLEGrid";
    String name = "";
    boolean enabled;
    BigInteger floor = BigInteger.ZERO, resume = BigInteger.ZERO, next = BigInteger.ZERO;
    UUID account;
    UUID identity = UUID.randomUUID();
    final Map<UUID, BigInteger> held = new HashMap<>();
    long revision;

    public void write(CompoundTag tag, boolean drop) {
        if (drop) return;
        var data = new CompoundTag();
        data.putUUID("identity", identity);
        data.putString("name", name);
        data.putBoolean("on", enabled);
        data.putString("floor", floor.toString());
        data.putString("resume", resume.toString());
        var waits = new CompoundTag();
        held.forEach((id, eu) -> waits.putString(id.toString(), eu.toString()));
        data.put("waiting", waits);
        tag.put(KEY, data);
    }

    public void read(CompoundTag tag) {
        var data = tag.getCompound(KEY);
        if (data.hasUUID("identity")) identity = data.getUUID("identity");
        name = validName(data.getString("name")) ? data.getString("name") : "";
        enabled = data.getBoolean("on");
        floor = number(data.getString("floor"));
        resume = number(data.getString("resume")).max(floor);
        held.clear();
        var waits = data.getCompound("waiting");
        if (enabled) for (var key : waits.getAllKeys()) {
            try {
                account = UUID.fromString(key);
                next = number(waits.getString(key));
                held.put(account, next);
            } catch (IllegalArgumentException ignored) { /* ignore malformed account id */ }
        }
        revision++;
    }

    static boolean validName(String text) {
        return text.codePointCount(0, text.length()) <= 32 && text.codePoints().noneMatch(ch ->
                Character.isISOControl(ch) || ch == 0xa7 || Character.getType(ch) == Character.FORMAT
                || Character.getType(ch) == Character.SURROGATE || Character.getType(ch) == Character.LINE_SEPARATOR
                || Character.getType(ch) == Character.PARAGRAPH_SEPARATOR);
    }
    static BigInteger number(String text) {
        return text.matches("[0-9]{1,256}") ? new BigInteger(text) : BigInteger.ZERO;
    }
    boolean blocked() { return enabled && account != null && held.containsKey(account); }

    boolean permits(UUID grid, BigInteger balance, BigInteger charge) {
        return !enabled || (!held.containsKey(grid) || balance.compareTo(resume) >= 0)
                && balance.subtract(charge).compareTo(floor) >= 0;
    }

    boolean check(MetaMachine machine, UUID grid, BigInteger balance, BigInteger charge) {
        if (charge.signum() <= 0 || grid == null) return true;
        account = grid;
        next = charge;
        if (!enabled) return true;
        boolean allowed = permits(grid, balance, charge);
        com.gtl.enhancedcore.common.parallelcheck.ParallelSignals.checked(machine, grid, balance, floor, resume,
                !allowed && held.containsKey(grid) && balance.compareTo(resume) < 0);
        if (allowed) {
            if (held.remove(grid) != null) machine.markDirty();
        } else {
            if (!charge.equals(held.put(grid, charge))) machine.markDirty();
            GridFlow.watch(machine);
        }
        return allowed;
    }

    void wake(MetaMachine machine) {
        if (machine instanceof IRecipeLogicMachine m && m.getRecipeLogic().isWorkingEnabled()) {
            m.getRecipeLogic().markLastRecipeDirty();
            m.getRecipeLogic().updateTickSubscription();
        }
    }
}
