package com.gtl.enhancedcore.common.machine.ore;

import com.gtl.enhancedcore.common.grid.GridFlow;
import com.gtl.enhancedcore.common.grid.GridGuard;
import java.math.BigInteger;
import java.util.UUID;

/** Preflight the first actual tick of the proposed ore batch before consuming stock or rolling outputs. */
public final class OreGridAccess {
    private OreGridAccess() {}
    public static UUID source(OreCenterMachine machine) {
        return machine.liveStage() >= 3 && machine.book.wireless ? machine.owner : null;
    }
    public static boolean allow(long count, long unit) {
        if (!(GridFlow.current() instanceof OreCenterMachine machine) || !GridGuard.active(machine)) return true;
        UUID owner = source(machine);
        if (owner == null) return true;
        BigInteger total = machine.book.debt.add(BigInteger.valueOf(unit).multiply(BigInteger.valueOf(count)));
        BigInteger ticks = BigInteger.valueOf(machine.limits().time());
        if (GridFlow.preflight(machine, owner, total.add(ticks).subtract(BigInteger.ONE).divide(ticks))) return true;
        machine.book.status = "power";
        return false;
    }
}
