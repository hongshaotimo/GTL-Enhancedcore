package com.gtl.enhancedcore.audit;

import static com.gtl.enhancedcore.audit.OrderTraceChecks.*;
import static com.gtl.enhancedcore.common.faulthistory.FaultProtocol.*;
import com.gtl.enhancedcore.common.production.ProductionNetwork;
import com.gtl.enhancedcore.common.production.ProductionNetwork.*;
import io.netty.buffer.Unpooled;
import java.lang.reflect.Method;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;

/** The same server and client decoders as the real tester. No forged packets are sent. */
final class FaultHistoryWireChecks {
    private static boolean ran;
    private static final UUID HOST=new UUID(1,3);
    private static void request(FriendlyByteBuf b, Op op, int action, int row) {
        b.clear();
        b.writeUUID(HOST); b.writeInt(1); b.writeLong(4); b.writeEnum(op); b.writeInt(action);
        b.writeLong(7); b.writeLong(10); b.writeLong(21); b.writeInt(row);
    }
    private static Request read(Method input,FriendlyByteBuf b) throws Exception {
        return (Request)input.invoke(null,b);
    }
    static void run() throws Exception {
        if(ran)return;
        ran=true;
        Method input=ProductionNetwork.class.getDeclaredMethod("readRequest", FriendlyByteBuf.class);
        Method output=ProductionNetwork.class.getDeclaredMethod("readReply", FriendlyByteBuf.class);
        input.setAccessible(true);output.setAccessible(true);
        var b=new FriendlyByteBuf(Unpooled.buffer());
        try {
            require(Op.HISTORY.ordinal()==14 && Op.DELETE.ordinal()==13,"append only");
            for (var op:Op.values()) {
                request(b,op,Action.SELECT.ordinal(),4);
                require(b.readableBytes()==61 && read(input,b).op()==op && !b.isReadable(),"wire "+op);
            }
            request(b,Op.HISTORY,Action.SELECT.ordinal(),6);
            require(read(input,b).op()==null,"off page");
            request(b,Op.HISTORY,Action.SELECT.ordinal(),0);b.setByte(28,255);
            require(read(input,b).op()==null,"invalid enum");
            request(b,Op.HISTORY,Integer.MAX_VALUE,0);
            require(read(input,b).op()==null,"invalid action");
            request(b,Op.HISTORY,Action.SELECT.ordinal(),0);b.writeByte(1);
            require(read(input,b).op()==null,"trailing");
            request(b,Op.HISTORY,Action.SELECT.ordinal(),0);b.writerIndex(54);
            require(read(input,b).op()==null,"truncated");
            request(b,Op.HISTORY,Action.OPEN.ordinal(),0);
            require(read(input,b).op()==null,"open with borrowed reference");
            var intent=new Intent(15,88,92,46,Action.STATS,0);
            b.clear();intent.write(b);
            require(b.readableBytes()==30 && intent.equals(Intent.read(b)),"widget");
            b.clear();b.writeUUID(HOST);b.writeUtf("history");
            var data=new CompoundTag();data.putString("tab","LIST");b.writeNbt(data);
            require(((Reply)output.invoke(null,b)).data().equals(data),"valid response");
            b.clear();b.writeUUID(HOST);b.writeUtf("history");b.writeZero(BYTES+1);
            require(((Reply)output.invoke(null,b)).data()==null,"oversize");
            b.clear();b.writeUUID(HOST);b.writeUtf("history");b.writeByte(0);
            require(((Reply)output.invoke(null,b)).data()==null,"empty");
            record("PASS tester wire 15 ops x 61 bytes, widget=30, rejected invalid opcode, action, row, framing, reference and oversized/empty response");
        } finally {b.release();}
    }
}
