// Reconstructed from the project’s 7.8.24 release (e6053e4b); see docs/核心源码恢复.md.
package com.gtl.enhancedcore.common.structure;

import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine;
import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.common.structure.ShellImage.Motion;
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

public final class Culture1Snapshots {
    private static SimpleChannel ch;
    private static final String V = "1";

    static synchronized void register() {
        if (ch == null) {
            ch = NetworkRegistry.newSimpleChannel(
                GTLEnhancedcore.id("huge_incubator_hi1"), () -> "1", NetworkRegistry.acceptMissingOr("1"), NetworkRegistry.acceptMissingOr("1")
            );
            ch.registerMessage(
                0,
                Culture1Snapshots.Image.class,
                Culture1Snapshots.Image::encode,
                Culture1Snapshots.Image::decode,
                Culture1Snapshots.Image::handle,
                Optional.of(NetworkDirection.PLAY_TO_CLIENT)
            );
        }
    }

    static void send(Culture1Site s, boolean formed, long now) {
        if (ch != null && s.machine.getLevel() instanceof ServerLevel level) {
            WorkableMultiblockMachine m = s.machine;
            BlockPos pos = m.getPos();
            Culture1Snapshots.Image d = new Culture1Snapshots.Image(
                level.dimension().location(), pos, now, formed, s.motion(), m.getFrontFacing(), m.getUpwardsFacing(), m.isFlipped()
            );
            double reach = MachineViewRange.controllerDistance(level.getServer().getPlayerList().getViewDistance(), level.getHeight(), 0);

            for (ServerPlayer p : level.players()) {
                if (p.connection != null && !(p.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) > reach * reach)) {
                    Connection con = p.connection.connection;
                    if (con.isMemoryConnection() || ch.isRemotePresent(con)) {
                        ch.send(PacketDistributor.PLAYER.with(() -> p), d);
                    }
                }
            }
        }
    }

    private static class Client {
        static void accept(Culture1Snapshots.Image d) {
            ClientLevel w = Minecraft.getInstance().level;
            if (w != null && w.dimension().location().equals(d.dimension) && w.getChunkSource().getChunkNow(d.pos.getX() >> 4, d.pos.getZ() >> 4) != null) {
                MetaMachine m = MetaMachine.getMachine(w, d.pos);
                if (m != null && Culture1Site.ID.equals(m.getDefinition().getId()) && !m.getHolder().self().isRemoved()) {
                    for (Culture1Site site : DraconicVolumes.of(w).culture1s()) {
                        if (site.machine == m) {
                            site.accept(d);
                            return;
                        }
                    }
                }
            }
        }
    }

    public record Image(ResourceLocation dimension, BlockPos pos, long tick, boolean formed, Motion motion, Direction front, Direction up, boolean flipped) {
        void encode(FriendlyByteBuf b) {
            b.writeResourceLocation(this.dimension);
            b.writeBlockPos(this.pos);
            b.writeVarLong(this.tick);
            b.writeBoolean(this.formed);
            b.writeByte(this.motion.flags());
            b.writeVarLong(this.motion.event());
            b.writeVarInt(this.motion.count());
            b.writeEnum(this.front);
            b.writeEnum(this.up);
            b.writeBoolean(this.flipped);
        }

        static Culture1Snapshots.Image decode(FriendlyByteBuf b) {
            ResourceLocation dim = b.readResourceLocation();
            BlockPos p = b.readBlockPos();
            long tick = b.readVarLong();
            boolean formed = b.readBoolean();
            int flags = b.readUnsignedByte();
            long edge = b.readVarLong();
            int code = b.readVarInt();
            if ((flags & -4) == 0 && edge >= 0L && edge <= tick && Culture1Clock.valid(code)) {
                return new Culture1Snapshots.Image(
                    dim,
                    p,
                    tick,
                    formed,
                    Motion.simple(flags, 724L, edge, code),
                    (Direction)b.readEnum(Direction.class),
                    (Direction)b.readEnum(Direction.class),
                    b.readBoolean()
                );
            } else {
                throw new IllegalArgumentException("Invalid HI-1 motion");
            }
        }

        void handle(Supplier<Context> ctx) {
            Context c = ctx.get();
            c.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> Culture1Snapshots.Client.accept(this)));
            c.setPacketHandled(true);
        }
    }
}
