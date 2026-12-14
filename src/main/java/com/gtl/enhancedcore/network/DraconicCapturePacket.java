package com.gtl.enhancedcore.network;

import com.gtl.enhancedcore.client.renderer.DraconicCaptureClient;
import com.gtl.enhancedcore.common.structure.DraconicCapturePath;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

public record DraconicCapturePacket(DraconicCapturePath path, int elapsedTicks) {
    public static final DraconicCapturePacket STOP = new DraconicCapturePacket(null, 0);

    public void encode(FriendlyByteBuf buffer) {
        buffer.writeBoolean(path != null);
        if (path == null) return;
        writePoint(buffer, path.center());
        writePoint(buffer, path.entryEye());
        buffer.writeVarInt(elapsedTicks);
    }

    public static DraconicCapturePacket decode(FriendlyByteBuf buffer) {
        if (!buffer.readBoolean()) return STOP;
        return new DraconicCapturePacket(new DraconicCapturePath(readPoint(buffer), readPoint(buffer)), buffer.readVarInt());
    }

    private static void writePoint(FriendlyByteBuf buffer, Vec3 point) {
        buffer.writeDouble(point.x).writeDouble(point.y).writeDouble(point.z);
    }

    private static Vec3 readPoint(FriendlyByteBuf buffer) {
        return new Vec3(buffer.readDouble(), buffer.readDouble(), buffer.readDouble());
    }

    public static void handle(DraconicCapturePacket packet, Supplier<NetworkEvent.Context> supplier) {
        var context = supplier.get();
        context.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                () -> () -> DraconicCaptureClient.receive(packet)));
        context.setPacketHandled(true);
    }
}
