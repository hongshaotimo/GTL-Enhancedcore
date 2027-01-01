// Reconstructed from the project’s 7.8.24 release (e6053e4b); see docs/核心源码恢复.md.
package com.gtl.enhancedcore.common.structure;

import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine;
import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.common.structure.DraconicModel.Placement;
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

public final class Te1Snapshots {
    private static SimpleChannel channel;

    static synchronized void register() {
        if (channel == null) {
            channel = NetworkRegistry.newSimpleChannel(
                GTLEnhancedcore.id("earthbore_te1"), () -> "1", NetworkRegistry.acceptMissingOr("1"), NetworkRegistry.acceptMissingOr("1")
            );
            channel.registerMessage(
                0,
                Te1Snapshots.Image.class,
                Te1Snapshots.Image::write,
                Te1Snapshots.Image::read,
                Te1Snapshots.Image::handle,
                Optional.of(NetworkDirection.PLAY_TO_CLIENT)
            );
        }
    }

    static void send(WorkableMultiblockMachine machine, Te1Frame frame) {
        if (channel != null && machine.getLevel() instanceof ServerLevel w) {
            BlockPos var8 = machine.getPos();
            Te1Snapshots.Image m = new Te1Snapshots.Image(w.dimension().location(), var8, w.getGameTime(), frame);

            for (ServerPlayer player : w.players()) {
                if (player.connection != null && !(player.distanceToSqr(var8.getX() + 0.5, var8.getY() + 0.5, var8.getZ() + 0.5) > 147456.0)) {
                    Connection connection = player.connection.connection;
                    if (connection.isMemoryConnection() || channel.isRemotePresent(connection)) {
                        channel.send(PacketDistributor.PLAYER.with(() -> player), m);
                    }
                }
            }
        }
    }

    static final class Client {
        static void accept(Te1Snapshots.Image m) {
            ClientLevel w = Minecraft.getInstance().level;
            if (w != null && w.dimension().location().equals(m.dimension)) {
                if (m.frame != null && w.hasChunkAt(m.pos)) {
                    MetaMachine local = MetaMachine.getMachine(w, m.pos);
                    if (local == null || !Te1Site.ID.equals(local.getDefinition().getId())) {
                        return;
                    }
                }

                DraconicVolumes.of(w).te1Views.accept(m.pos, m.tick, m.frame);
            }
        }
    }

    record Image(ResourceLocation dimension, BlockPos pos, long tick, Te1Frame frame) {
        private static void axis(FriendlyByteBuf b, BlockPos v) {
            b.writeEnum(Direction.fromDelta(v.getX(), v.getY(), v.getZ()));
        }

        private static BlockPos axis(FriendlyByteBuf b) {
            return new BlockPos(((Direction)b.readEnum(Direction.class)).getNormal());
        }

        void write(FriendlyByteBuf b) {
            b.writeResourceLocation(this.dimension);
            b.writeBlockPos(this.pos);
            b.writeVarLong(this.tick);
            b.writeBoolean(this.frame != null);
            if (this.frame != null) {
                Placement p = this.frame.placement;
                b.writeBlockPos(p.origin());
                axis(b, p.x());
                axis(b, p.y());
                axis(b, p.z());
                b.writeBoolean(this.frame.rolling);
                b.writeBoolean(this.frame.effects);
                b.writeDouble(this.frame.clock.extension());
                b.writeDouble(this.frame.clock.phase());
                b.writeDouble(this.frame.clock.cut());
            }
        }

        static Te1Snapshots.Image read(FriendlyByteBuf b) {
            ResourceLocation dim = b.readResourceLocation();
            BlockPos pos = b.readBlockPos();
            long t = b.readVarLong();
            if (!b.readBoolean()) {
                return new Te1Snapshots.Image(dim, pos, t, null);
            } else {
                BlockPos origin = b.readBlockPos();
                BlockPos x = axis(b);
                BlockPos y = axis(b);
                BlockPos z = axis(b);
                boolean run = b.readBoolean();
                boolean fx = b.readBoolean();
                double ext = b.readDouble();
                double phase = b.readDouble();
                double cut = b.readDouble();
                if (ext >= 0.0
                    && ext <= 30.0
                    && phase >= 0.0
                    && phase < 180.0
                    && cut >= 0.0
                    && cut < 180.0
                    && (x.cross(y).equals(z) || x.cross(y).equals(z.multiply(-1)))
                    && origin.equals(pos.offset(x.multiply(-40)).offset(y.multiply(-2)).offset(z.multiply(-51)))) {
                    return new Te1Snapshots.Image(dim, pos, t, new Te1Frame(new Placement(origin, x, y, z), t, run, fx, new Te1Clock.State(ext, phase, cut)));
                } else {
                    throw new IllegalArgumentException("Invalid TE-1 snapshot");
                }
            }
        }

        void handle(Supplier<Context> context) {
            Context ctx = context.get();
            ctx.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> Te1Snapshots.Client.accept(this)));
            ctx.setPacketHandled(true);
        }
    }
}
