package com.gtl.enhancedcore.common.assembly;

import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gtl.enhancedcore.common.grid.GridAccess;
import com.gtl.enhancedcore.common.grid.GridInsights;
import java.util.*;
import java.util.stream.Collectors;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

/** Presentation metadata only. Stored source names, selection keys and teleport targets are unchanged. */
public record AssemblyOwner(BlockPos pos, String type, String name) {
    public static List<AssemblyOwner> of(ServerPlayer player, MetaMachine part) {
        return GridAccess.controllers(part).stream().filter(c -> GridAccess.visible(player, player.serverLevel(), c.getPos()))
                .map(c -> new AssemblyOwner(c.getPos().immutable(), c.getDefinition().getDescriptionId(), GridInsights.customName(c)))
                .toList();
    }
    static String display(String raw, List<AssemblyOwner> owners) {
        String names = owners.stream().map(AssemblyOwner::name).filter(n -> !n.isBlank()).collect(Collectors.joining(" / "));
        if (names.isEmpty()) return raw;
        return raw == null || raw.isBlank() ? names : names + " · " + raw;
    }
    public static String details(List<AssemblyOwner> owners) {
        return owners.stream().map(c -> (c.name.isBlank() ? "" : c.name + " · ")
                + Component.translatable(c.type).getString() + "  " + c.pos.toShortString()).collect(Collectors.joining("\n"));
    }
    static void write(FriendlyByteBuf out, List<AssemblyOwner> list) {
        out.writeVarInt(list.size());
        for (var owner : list) {
            out.writeBlockPos(owner.pos);
            out.writeUtf(owner.type);
            out.writeUtf(owner.name, 64);
        }
    }
    static List<AssemblyOwner> read(FriendlyByteBuf in) {
        int size = in.readVarInt();
        if (size < 0 || size > in.readableBytes() / 10) throw new IllegalArgumentException("Invalid owner count");
        var list = new ArrayList<AssemblyOwner>();
        for (int i = 0; i < size; i++) list.add(new AssemblyOwner(in.readBlockPos(), in.readUtf(), in.readUtf(64)));
        return List.copyOf(list);
    }
}
