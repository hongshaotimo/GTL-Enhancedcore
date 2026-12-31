package com.gtl.enhancedcore.common.processreview;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;

/** No keys, amounts, destinations or grid identifiers are accepted from a client. */
public final class CatalystData {
    private CatalystData() {}
    public enum Op { PLAN, INSTALLED, COMMIT, BUFFER, RETURN }
    public enum State { PREVIEW, COMPLETE, SHORT, FULL, BUSY, REVIEW, CHANGED, BILLED, BUFFER, EMPTY, REFUSED, APPLIED, PROGRAM, COVERED }
    public record Command(long session,long token,Op op,int row) {
        static Command read(FriendlyByteBuf b) { return new Command(b.readLong(),b.readLong(),b.readEnum(Op.class),b.readVarInt()); }
        void write(FriendlyByteBuf b) { b.writeLong(session); b.writeLong(token); b.writeEnum(op); b.writeVarInt(row); }
    }
    public record Line(ReviewData.IconKey key,int slot,boolean shared,int destination,long required,long local,long pool,
                       long virtual,long missing,long take,long accepted,long returned,long held,State result) {
        void write(FriendlyByteBuf b) {
            ReviewNetwork.icon(b,key); b.writeVarInt(slot); b.writeBoolean(shared); b.writeVarInt(destination);
            b.writeVarLong(required); b.writeVarLong(local); b.writeVarLong(pool); b.writeVarLong(virtual); b.writeVarLong(missing);
            b.writeVarLong(take); b.writeVarLong(accepted); b.writeVarLong(returned); b.writeVarLong(held); b.writeEnum(result);
        }
        static Line read(FriendlyByteBuf b) {
            return new Line(ReviewNetwork.icon(b),b.readVarInt(),b.readBoolean(),b.readVarInt(),b.readVarLong(),
                    b.readVarLong(),b.readVarLong(),b.readVarLong(),b.readVarLong(),b.readVarLong(),b.readVarLong(),
                    b.readVarLong(),b.readVarLong(),b.readEnum(State.class));
        }
    }
    public record Update(long session,long token,State state,String name,BlockPos pos,boolean canCommit,
                         boolean fromPlan,int offset,int total,List<Line> lines) {
        static Update read(FriendlyByteBuf b) {
            long session=b.readLong(),token=b.readLong(); var state=b.readEnum(State.class);
            String name=b.readUtf(160); var pos=b.readBlockPos(); boolean can=b.readBoolean(),plan=b.readBoolean();
            int offset=b.readVarInt(),total=b.readVarInt(),size=ReviewNetwork.count(b,ReviewNetwork.BATCH);
            var lines=new ArrayList<Line>(size);
            for (int i=0;i<size;i++) lines.add(Line.read(b));
            return new Update(session,token,state,name,pos,can,plan,offset,total,List.copyOf(lines));
        }
        void write(FriendlyByteBuf b) {
            b.writeLong(session); b.writeLong(token); b.writeEnum(state); b.writeUtf(name,160); b.writeBlockPos(pos);
            b.writeBoolean(canCommit); b.writeBoolean(fromPlan); b.writeVarInt(offset); b.writeVarInt(total);
            b.writeVarInt(lines.size()); lines.forEach(row->row.write(b));
        }
    }
}
