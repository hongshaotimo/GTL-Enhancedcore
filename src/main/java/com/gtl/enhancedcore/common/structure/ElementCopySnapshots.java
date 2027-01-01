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

public final class ElementCopySnapshots {
    private static SimpleChannel ch;
    private static final String V = "1";

    static synchronized void register() {
        if (ch == null) {
            ch = NetworkRegistry.newSimpleChannel(
                GTLEnhancedcore.id("element_copy"), () -> "1", NetworkRegistry.acceptMissingOr("1"), NetworkRegistry.acceptMissingOr("1")
            );
            ch.registerMessage(
                0,
                ElementCopySnapshots.Image.class,
                ElementCopySnapshots.Image::encode,
                ElementCopySnapshots.Image::decode,
                ElementCopySnapshots.Image::handle,
                Optional.of(NetworkDirection.PLAY_TO_CLIENT)
            );
        }
    }

    static void send(ElementCopySite s, boolean formed, boolean work, long now, float opening) {
        if (ch != null && s.machine.getLevel() instanceof ServerLevel level) {
            WorkableMultiblockMachine m = s.machine;
            BlockPos pos = m.getPos();
            ElementCopySnapshots.Image d = new ElementCopySnapshots.Image(
                level.dimension().location(), pos, now, formed, work, opening, m.getFrontFacing(), m.getUpwardsFacing(), m.isFlipped()
            );

            for (ServerPlayer p : level.players()) {
                if (p.connection != null && !(p.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) > 65536.0)) {
                    Connection con = p.connection.connection;
                    if (con.isMemoryConnection() || ch.isRemotePresent(con)) {
                        ch.send(PacketDistributor.PLAYER.with(() -> p), d);
                    }
                }
            }
        }
    }

    private static class Client {
        static void accept(ElementCopySnapshots.Image d) {
            ClientLevel w = Minecraft.getInstance().level;
            if (w != null && w.dimension().location().equals(d.dimension) && w.hasChunkAt(d.pos)) {
                MetaMachine m = MetaMachine.getMachine(w, d.pos);
                if (m != null && ElementCopySite.ID.equals(m.getDefinition().getId()) && !m.getHolder().self().isRemoved()) {
                    for (ElementCopySite site : DraconicVolumes.of(w).copies()) {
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
        ResourceLocation dimension, BlockPos pos, long tick, boolean formed, boolean work, float open, Direction front, Direction up, boolean flipped
    ) {
        void encode(FriendlyByteBuf b) {
            b.writeResourceLocation(this.dimension);
            b.writeBlockPos(this.pos);
            b.writeVarLong(this.tick);
            b.writeBoolean(this.formed);
            b.writeBoolean(this.work);
            b.writeFloat(this.open);
            b.writeEnum(this.front);
            b.writeEnum(this.up);
            b.writeBoolean(this.flipped);
        }

        static ElementCopySnapshots.Image decode(FriendlyByteBuf b) {
            ElementCopySnapshots.Image d = new ElementCopySnapshots.Image(
                b.readResourceLocation(),
                b.readBlockPos(),
                b.readVarLong(),
                b.readBoolean(),
                b.readBoolean(),
                b.readFloat(),
                (Direction)b.readEnum(Direction.class),
                (Direction)b.readEnum(Direction.class),
                b.readBoolean()
            );
            if (Float.isFinite(d.open) && !(d.open < 0.0F) && !(d.open > 1.0F)) {
                return d;
            } else {
                throw new IllegalArgumentException("SR opening");
            }
        }

        void handle(Supplier<Context> ctx) {
            Context c = ctx.get();
            c.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> ElementCopySnapshots.Client.accept(this)));
            c.setPacketHandled(true);
        }
    }
}
