package com.gtl.enhancedcore.common.structure;

import com.gtl.enhancedcore.GTLEnhancedcore;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.*;
import net.minecraftforge.network.simple.SimpleChannel;
import java.util.Optional;
import java.util.function.Supplier;

/** Optional one-way display state for this controller. Never loads chunks or accepts client state. */
public final class Spc21Snapshots {
    private static SimpleChannel ch;
    private static final String V="1";
    static synchronized void register(){
        if(ch!=null)return;
        ch=NetworkRegistry.newSimpleChannel(GTLEnhancedcore.id("super_particle_spc21"),()->V,NetworkRegistry.acceptMissingOr(V),NetworkRegistry.acceptMissingOr(V));
        ch.registerMessage(0,Image.class,Image::encode,Image::decode,Image::handle,Optional.of(NetworkDirection.PLAY_TO_CLIENT));
    }
    public record Image(ResourceLocation dimension,BlockPos pos,long tick,boolean formed,ShellImage.Motion motion,Direction front,Direction up,boolean flipped){
        void encode(FriendlyByteBuf b){
            b.writeResourceLocation(dimension);b.writeBlockPos(pos);b.writeVarLong(tick);b.writeBoolean(formed);
            b.writeByte(motion.flags());b.writeVarLong(motion.event());b.writeVarInt(motion.count());b.writeEnum(front);b.writeEnum(up);b.writeBoolean(flipped);
        }
        static Image decode(FriendlyByteBuf b){
            var dim=b.readResourceLocation();var p=b.readBlockPos();long tick=b.readVarLong();boolean formed=b.readBoolean();
            int flags=b.readUnsignedByte();long edge=b.readVarLong();int code=b.readVarInt();
            if((flags&~(ShellImage.RUN|ShellImage.OFF))!=0||edge<0||edge>tick||!Spc21Clock.valid(code))
                throw new IllegalArgumentException("Invalid SPC-2.1 motion");
            return new Image(dim,p,tick,formed,ShellImage.Motion.simple(flags,Spc21Clock.SPC21,edge,code),b.readEnum(Direction.class),b.readEnum(Direction.class),b.readBoolean());
        }
        void handle(Supplier<NetworkEvent.Context> ctx){var c=ctx.get();c.enqueueWork(()->DistExecutor.unsafeRunWhenOn(Dist.CLIENT,()->()->Client.accept(this)));c.setPacketHandled(true);}
    }
    private static class Client {
        static void accept(Image d){
            var w=net.minecraft.client.Minecraft.getInstance().level;
            if(w==null||!w.dimension().location().equals(d.dimension)||w.getChunkSource().getChunkNow(d.pos.getX()>>4,d.pos.getZ()>>4)==null)return;
            var m=com.gregtechceu.gtceu.api.machine.MetaMachine.getMachine(w,d.pos);
            if(m==null||!Spc21Site.ID.equals(m.getDefinition().getId())||m.getHolder().self().isRemoved())return;
            for(var site:DraconicVolumes.of(w).spc21s())if(site.machine==m){site.accept(d);return;}
        }
    }
    static void send(Spc21Site s,boolean formed,long now){
        if(ch==null||!(s.machine.getLevel() instanceof ServerLevel level))return;
        var m=s.machine;var pos=m.getPos();var d=new Image(level.dimension().location(),pos,now,formed,s.motion(),s.facing(),s.upwards(),s.mirrored());
        double reach=MachineViewRange.controllerDistance(level.getServer().getPlayerList().getViewDistance(),level.getHeight(),0);
        for(var p:level.players()){
            if(p.connection==null||p.distanceToSqr(pos.getX()+.5,pos.getY()+.5,pos.getZ()+.5)>reach*reach)continue;
            var con=p.connection.connection;if(!con.isMemoryConnection()&&!ch.isRemotePresent(con))continue;
            ch.send(PacketDistributor.PLAYER.with(()->p),d);
        }
    }
}
