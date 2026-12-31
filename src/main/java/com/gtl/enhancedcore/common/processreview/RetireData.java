package com.gtl.enhancedcore.common.processreview;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.network.FriendlyByteBuf;

/** Only scan indices and one-use preview tokens cross the wire. */
public final class RetireData {
    private RetireData() {}
    public static final int BATCH = 16, MAX_GROUP = 128, MAX_SELECT = 64;
    public enum Op { OPEN, HISTORY, PREVIEW, CONFIRM, BACK, CLOSE }
    public enum Step { LOADING, LIST, PREVIEW, DONE, STOPPED }
    public enum Status {
        READY, ACTIVE, FALLBACK, RESTORED, BLOCKED, CONFLICT, CHANGED, LIMIT, EMPTY, FAILED;
        public String key() { return name().toLowerCase(Locale.ROOT); }
        public boolean selectable() { return this==READY || this==ACTIVE || this==FALLBACK; }
    }
    public record Command(long session, long token, Op op, List<Integer> ids) {
        static Command read(FriendlyByteBuf b) {
            long session=b.readLong(), token=b.readLong();
            Op op=b.readEnum(Op.class);
            int count=ReviewNetwork.count(b,op==Op.PREVIEW ? MAX_SELECT : 0);
            var ids=new ArrayList<Integer>(count);
            for (int i=0;i<count;i++) ids.add(b.readVarInt());
            return new Command(session,token,op,List.copyOf(ids));
        }
        void write(FriendlyByteBuf b) {
            b.writeLong(session); b.writeLong(token); b.writeEnum(op); b.writeVarInt(ids.size());
            for (int id:ids) b.writeVarInt(id);
        }
    }
    public record Route(int id, List<Integer> origins, int target, int circuit, int fixed,
                        Status status, FillData.Reason issue, long created) {
        void write(FriendlyByteBuf b) {
            b.writeVarInt(id); b.writeVarInt(origins.size());
            for (int origin:origins) b.writeVarInt(origin);
            b.writeVarInt(target+1); b.writeVarInt(circuit+1); b.writeVarInt(fixed);
            b.writeEnum(status); b.writeEnum(issue); b.writeVarLong(created);
        }
        static Route read(FriendlyByteBuf b) {
            int id=b.readVarInt(), size=ReviewNetwork.count(b,MAX_GROUP);
            if (size==0) throw new IllegalArgumentException("Missing route origin");
            var origins=new ArrayList<Integer>(size);
            for (int i=0;i<size;i++) origins.add(b.readVarInt());
            return new Route(id,List.copyOf(origins),b.readVarInt()-1,b.readVarInt()-1,b.readVarInt(),
                    b.readEnum(Status.class),b.readEnum(FillData.Reason.class),b.readVarLong());
        }
        public int first() { return origins.getFirst(); }
    }
    public record Update(long session, long token, boolean history, Step step, Status status,
                         int offset, int total, List<Route> routes) {
        void write(FriendlyByteBuf b) {
            b.writeLong(session); b.writeLong(token); b.writeBoolean(history); b.writeEnum(step); b.writeEnum(status);
            b.writeVarInt(offset); b.writeVarInt(total); b.writeVarInt(routes.size());
            for (var route:routes) route.write(b);
        }
        static Update read(FriendlyByteBuf b) {
            long session=b.readLong(), token=b.readLong();
            boolean history=b.readBoolean();
            Step step=b.readEnum(Step.class);
            Status status=b.readEnum(Status.class);
            int offset=b.readVarInt(), total=b.readVarInt(), count=ReviewNetwork.count(b,BATCH);
            var routes=new ArrayList<Route>(count);
            for (int i=0;i<count;i++) routes.add(Route.read(b));
            return new Update(session,token,history,step,status,offset,total,List.copyOf(routes));
        }
    }
}
