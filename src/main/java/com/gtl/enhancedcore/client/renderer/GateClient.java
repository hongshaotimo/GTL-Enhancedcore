package com.gtl.enhancedcore.client.renderer;

import com.gtl.enhancedcore.common.structure.DraconicVolumes;
import com.gtl.enhancedcore.common.structure.GateNet;
import net.minecraft.client.Minecraft;

public final class GateClient {
    private GateClient() {}
    public static void receive(GateNet.Message msg) {
        var level=Minecraft.getInstance().level;
        if (level==null || !level.dimension().location().equals(msg.level()) || !level.hasChunkAt(msg.pos())) return;
        for (var gate:DraconicVolumes.of(level).gates()) {
            if (gate.machine.getPos().equals(msg.pos()) && !gate.machine.getHolder().self().isRemoved()) gate.receive(msg.data());
        }
    }
}
