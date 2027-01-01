// Reconstructed from the project’s 7.8.24 release (e6053e4b); see docs/核心源码恢复.md.
package com.gtl.enhancedcore.common.structure;

import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine;
import com.gtl.enhancedcore.GTLEnhancedcore;
import java.util.Optional;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.Connection;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.NetworkEvent.Context;
import net.minecraftforge.network.simple.SimpleChannel;

public final class Quantum2Snapshots {
    private static SimpleChannel ch;
    private static final String V = "1";

    static synchronized void register() {
        if (ch == null) {
            ch = NetworkRegistry.newSimpleChannel(
                GTLEnhancedcore.id("qft_qf2"), () -> "1", NetworkRegistry.acceptMissingOr("1"), NetworkRegistry.acceptMissingOr("1")
            );
            ch.registerMessage(
                0,
                Quantum2Snapshots.Image.class,
                Quantum2Snapshots.Image::encode,
                Quantum2Snapshots.Image::decode,
                Quantum2Snapshots.Image::handle,
                Optional.of(NetworkDirection.PLAY_TO_CLIENT)
            );
        }
    }

    static void send(Quantum2Site s, boolean formed, boolean work, long now, long started, long stopped, boolean played) {
        if (ch != null && s.machine.getLevel() instanceof ServerLevel level) {
            WorkableMultiblockMachine m = s.machine;
            BlockPos pos = m.getPos();
            Quantum2Snapshots.Image d = new Quantum2Snapshots.Image(
                level.dimension().location(), pos, now, formed, work, started, stopped, played, m.getFrontFacing(), m.getUpwardsFacing(), m.isFlipped()
            );

            for (ServerPlayer p : level.players()) {
                if (p.connection != null && !(p.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) > 238144.0)) {
                    Connection con = p.connection.connection;
                    if (con.isMemoryConnection() || ch.isRemotePresent(con)) {
                        ch.send(PacketDistributor.PLAYER.with(() -> p), d);
                    }
                }
            }
        }
    }

    private static class Client {
        static void accept(Quantum2Snapshots.Image d) {
            ClientLevel w = Minecraft.getInstance().level;
            if (w != null && w.dimension().location().equals(d.dimension) && w.hasChunkAt(d.pos)) {
                MetaMachine m = MetaMachine.getMachine(w, d.pos);
                if (m != null && Quantum2Site.ID.equals(m.getDefinition().getId()) && !m.getHolder().self().isRemoved()) {
                    for (Quantum2Site site : DraconicVolumes.of(w).quantum2s()) {
                        if (site.machine == m) {
                            site.accept(d);
                            return;
                        }
                    }
                }
            }
        }
    }

    public record Image(
        ResourceLocation dimension,
        BlockPos pos,
        long tick,
        boolean formed,
        boolean work,
        long started,
        long stopped,
        boolean played,
        Direction front,
        Direction up,
        boolean flipped
    ) {
        void encode(FriendlyByteBuf b) {
            b.writeResourceLocation(this.dimension);
            b.writeBlockPos(this.pos);
            b.writeVarLong(this.tick);
            b.writeBoolean(this.formed);
            b.writeBoolean(this.work);
            b.writeVarLong(this.started);
            b.writeVarLong(this.stopped);
            b.writeBoolean(this.played);
            b.writeEnum(this.front);
            b.writeEnum(this.up);
            b.writeBoolean(this.flipped);
        }

        static Quantum2Snapshots.Image decode(FriendlyByteBuf b) {
            Quantum2Snapshots.Image d = new Quantum2Snapshots.Image(
                b.readResourceLocation(),
                b.readBlockPos(),
                b.readVarLong(),
                b.readBoolean(),
                b.readBoolean(),
                b.readVarLong(),
                b.readVarLong(),
                b.readBoolean(),
                (Direction)b.readEnum(Direction.class),
                (Direction)b.readEnum(Direction.class),
                b.readBoolean()
            );
            if (d.started >= 0L && d.stopped >= 0L && d.started <= d.tick && d.stopped <= d.tick) {
                return d;
            } else {
                throw new IllegalArgumentException("Invalid QF-2 transition weight");
            }
        }

        void handle(Supplier<Context> ctx) {
            Context c = ctx.get();
            c.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> Quantum2Snapshots.Client.accept(this)));
            c.setPacketHandled(true);
        }
    }
}
