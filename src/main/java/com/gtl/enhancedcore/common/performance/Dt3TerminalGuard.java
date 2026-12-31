package com.gtl.enhancedcore.common.performance;

import com.gregtechceu.gtceu.api.machine.feature.multiblock.IMultiController;
import net.minecraft.server.level.ServerPlayer;

public final class Dt3TerminalGuard {
    private Dt3TerminalGuard() {}

    public static boolean busy(ServerPlayer player, IMultiController controller) {
        return TerminalBuildTasks.busy(player, controller) || TerminalDismantleTasks.busy(player, controller);
    }
}
