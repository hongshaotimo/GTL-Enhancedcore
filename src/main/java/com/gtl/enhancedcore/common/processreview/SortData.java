package com.gtl.enhancedcore.common.processreview;

import java.util.*;
import net.minecraft.network.FriendlyByteBuf;

/** The LDLib menu owns the authoritative draft. The client may toggle just one visible physical slot. */
public final class SortData {
    private SortData() {}
    public static final int PAGE=6;
    public enum Mode { PRODUCT, TYPE, MACHINE }
    public enum Action { OPEN, MODE, ORDER, COMPACT, AUTO, LOCK, PAGE, SAVE, APPLY, RECOVER, REFRESH }
    public enum Lock { NONE, MANUAL, ROUTE, PRESET, STOCK, FAULT }
    public enum Result { PREVIEW, SAVED, COMPLETE, DENIED, CHANGED, OFFLINE, BUSY, CPU, JOB, STOCK, WRITING, FAULT, RECOVER, FAILED, INDEXING }
    public record Row(int from,int to,Lock lock,boolean manual,ReviewData.IconKey icon,String group,int circuit,int fixed) {
        static Row read(FriendlyByteBuf b) {
            return new Row(b.readVarInt(),b.readVarInt(),b.readEnum(Lock.class),b.readBoolean(),
                    b.readBoolean()?ReviewNetwork.icon(b):null,b.readUtf(512),b.readVarInt(),b.readVarInt());
        }
        void write(FriendlyByteBuf b) {
            b.writeVarInt(from);b.writeVarInt(to);b.writeEnum(lock);b.writeBoolean(manual);
            b.writeBoolean(icon!=null);if (icon!=null) ReviewNetwork.icon(b,icon);
            b.writeUtf(group,512);b.writeVarInt(circuit);b.writeVarInt(fixed);
        }
    }
    public record Page(long token,Mode mode,boolean descending,boolean compact,boolean auto,boolean pending,
                       Result result,int page,int slots,int moving,int locked,List<Row> rows) {
        public static Page read(FriendlyByteBuf b) {
            long t=b.readLong();var m=b.readEnum(Mode.class);
            boolean d=b.readBoolean(),c=b.readBoolean(),a=b.readBoolean(),p=b.readBoolean();
            var r=b.readEnum(Result.class);
            int n=b.readVarInt(),s=b.readVarInt(),moved=b.readVarInt(),locked=b.readVarInt();
            int count=ReviewNetwork.count(b,PAGE);
            var rows=new ArrayList<Row>(count);
            for (int i=0;i<count;i++) rows.add(Row.read(b));
            return new Page(t,m,d,c,a,p,r,n,s,moved,locked,List.copyOf(rows));
        }
        void write(FriendlyByteBuf b) {
            b.writeLong(token);b.writeEnum(mode);
            b.writeBoolean(descending);b.writeBoolean(compact);b.writeBoolean(auto);b.writeBoolean(pending);
            b.writeEnum(result);b.writeVarInt(page);b.writeVarInt(slots);b.writeVarInt(moving);b.writeVarInt(locked);
            b.writeVarInt(rows.size());rows.forEach(row->row.write(b));
        }
        public int pages() { return Math.max(1,(slots+PAGE-1)/PAGE); }
    }
}
