package com.gtl.enhancedcore.client.renderer;

import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gtl.enhancedcore.common.structure.ThroneHooks;
import com.gtl.enhancedcore.common.structure.ThroneNet;
import net.minecraft.client.Minecraft;

public final class ThroneClient {
    private ThroneClient() {}
    public static void receive(ThroneNet.Message message) {
        var level = Minecraft.getInstance().level;
        if (level == null || !ThroneHooks.enabled() || !level.dimension().location().equals(message.level())
                || !level.hasChunkAt(message.pos())) return;
        if (MetaMachine.getMachine(level, message.pos()) instanceof MultiblockControllerMachine m
                && ThroneHooks.kind(m) == message.kind() && m instanceof ThroneHooks.Access access)
            access.enhancedcore$throne().receive(message.data());
    }
}
