package com.gtl.enhancedcore.common.bsl;
import com.gtl.enhancedcore.common.structure.DraconicModel.Placement;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.*;
import net.minecraftforge.network.simple.SimpleChannel;
import java.util.Optional;
import java.util.function.Supplier;
public final class Bsl1Network {
    private static SimpleChannel channel;
    public static synchronized void register(){
        if(channel!=null)return;
        channel=NetworkRegistry.newSimpleChannel(new ResourceLocation("gtl_enhancedcore","bsl1_view"),()->"1",NetworkRegistry.acceptMissingOr("1"),NetworkRegistry.acceptMissingOr("1"));
        channel.registerMessage(0,Image.class,Image::write,Image::read,Image::handle,Optional.of(NetworkDirection.PLAY_TO_CLIENT));
    }
    static void send(ServerPlayer p,Image d){
        if(channel!=null && p.connection!=null && (p.connection.connection.isMemoryConnection() || channel.isRemotePresent(p.connection.connection)))
            channel.send(PacketDistributor.PLAYER.with(()->p),d);
    }
    public record Image(ResourceLocation dim,BlockPos ctrl,boolean show,Placement pose,Bsl1Clock clock,boolean fx){
        void write(FriendlyByteBuf b){
            b.writeResourceLocation(dim);b.writeBlockPos(ctrl);b.writeBoolean(show);if(!show)return;
            b.writeBlockPos(pose.origin());b.writeBlockPos(pose.x());b.writeBlockPos(pose.y());b.writeBlockPos(pose.z());
            b.writeByte(clock.state());b.writeByte(clock.mode());b.writeVarLong(clock.tick());b.writeFloat(clock.source());b.writeFloat(clock.offset());b.writeVarLong(clock.switched());b.writeFloat(clock.p0());b.writeFloat(clock.p1());b.writeFloat(clock.p2());b.writeFloat(clock.p3());b.writeBoolean(fx);
        }
        static Image read(FriendlyByteBuf b){
            var d=b.readResourceLocation();var c=b.readBlockPos();if(!b.readBoolean())return new Image(d,c,false,null,null,false);
            var p=new Placement(b.readBlockPos(),b.readBlockPos(),b.readBlockPos(),b.readBlockPos());
            return new Image(d,c,true,p,new Bsl1Clock(b.readByte(),b.readByte(),b.readVarLong(),b.readFloat(),b.readFloat(),b.readVarLong(),b.readFloat(),b.readFloat(),b.readFloat(),b.readFloat()),b.readBoolean());
        }
        static void handle(Image d,Supplier<NetworkEvent.Context> s){var ctx=s.get();
            ctx.enqueueWork(()->DistExecutor.unsafeRunWhenOn(Dist.CLIENT,()->()->com.gtl.enhancedcore.client.renderer.Bsl1Dispatch.receive(d)));ctx.setPacketHandled(true);}
    }
}