package com.gtl.enhancedcore.common.grid;

import com.gregtechceu.gtceu.api.machine.MetaMachine;
import java.util.UUID;

/** Only the already persisted controller profile is a stable identity. No probes or new tags. */
public final class FaultGrid {
    private FaultGrid() {}
    public static UUID identity(MetaMachine machine) {
        var p = GridProfile.of(machine);
        return p == null ? null : p.identity;
    }
    public static UUID account(MetaMachine machine) {
        var p = GridProfile.of(machine);
        return p == null ? null : p.account;
    }
    public static boolean canReadBalance(net.minecraft.server.level.ServerPlayer player, UUID account) {
        return account != null && GridAccess.member(player, account);
    }
}
