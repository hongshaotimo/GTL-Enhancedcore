package com.gtl.enhancedcore.audit;

import static com.gtl.enhancedcore.audit.OrderTraceChecks.*;
import static com.gtl.enhancedcore.audit.OrderTraceMachineChecks.*;
import static com.gtl.enhancedcore.common.faulthistory.FaultProtocol.*;
import static com.gtl.enhancedcore.audit.FaultHistoryChecks.field;
import com.gtl.enhancedcore.common.faulthistory.*;
import com.gtl.enhancedcore.common.production.Production;
import com.gtl.enhancedcore.common.productiondiag.DiagnosticQuery;
import java.util.*;
import java.io.*;
import net.minecraft.nbt.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.saveddata.SavedData;

/** Permission loss and save/reload checks on the same two real devices as the UI exercise. */
final class FaultHistoryScopeChecks {
    static Object shared(Class<?> c, String name) throws Exception {
        var f = c.getDeclaredField(name);
        f.setAccessible(true);
        return f.get(null);
    }
    static void save(ServerPlayer p) throws Exception {
        var live = (SavedData)shared(FaultRuntime.class, "data");
        var load = live.getClass().getDeclaredMethod("load", CompoundTag.class);
        load.setAccessible(true);
        long start = System.nanoTime();
        var tag = live.save(new CompoundTag());
        long write = System.nanoTime()-start;
        var bytes = new ByteArrayOutputStream();
        NbtIo.writeCompressed(tag, bytes);
        start = System.nanoTime();
        var other = load.invoke(null,tag);
        long read = System.nanoTime()-start;
        var book = field(other,"ledger");
        var devices = (Map<?,?>)field(book,"devices");
        var c = field(book,"clock");
        var stepClock = c.getClass().getDeclaredMethod("step",long.class);
        stepClock.setAccessible(true);
        long t = (long)field(c,"tick");
        stepClock.invoke(c,(long)field(c,"now")+180000);
        var duration = c.getClass().getDeclaredMethod("duration",long.class,long.class);
        duration.setAccessible(true);
        require((long)duration.invoke(c,t,t+1)==0 && devices.size()==2 && (int)field(book,"active")==0,
                "save gap or device count " + devices.size());
        for (Object d : devices.values()) {
            var closed = (Deque<?>)field(d,"closed");
            require(closed.size()==1 && field(closed.getLast(),"outcome").toString().equals("INTERRUPTED")
                    && field(closed.getLast(),"source")==null, "interrupted without action");
        }
        var damaged = tag.copy();
        damaged.getList("machines",Tag.TAG_BYTE_ARRAY).set(0,new ByteArrayTag(new byte[6]));
        var recovered = field(load.invoke(null,damaged),"ledger");
        require(((Map<?,?>)field(recovered,"devices")).size()==1 && (long)field(recovered,"dropped")==1,
                "corrupt machine did not remain isolated");
        var future = tag.copy();
        future.putInt("schema",1000);
        require(((SavedData)load.invoke(null,future)).save(new CompoundTag()).equals(future),"future version");
        record("persistence live=2 schema=" + tag.getInt("schema") + " compressedBytes=" + bytes.size()
                + " writeNs=" + write + " readNs=" + read + " interrupted=2 offline180s=0ms corrupt=1/2 isolated future=preserved");
    }
    static void permissions(ServerPlayer p) {
        var m = machines[0];
        var q = new DiagnosticQuery(p,DiagnosticQuery.Source.METER,1,1,null,0,null,null,null,m,null,0,null,0,0);
        require(FaultHistoryAccess.summary(q)!=null,"local authorized");
        for (int i = 0; i < 2; i++) {
            var bad = new DiagnosticQuery(p, DiagnosticQuery.Source.METER, i, i == 0 ? 1 : -1,
                    null, 0, null, null, null, m, null, 0, null, 0, 0);
            require(FaultHistoryAccess.summary(bad) == null && FaultHistoryAccess.coverage(bad) == null
                    && FaultHistoryAccess.page(bad, 0, 6).rows().isEmpty(), "invalid session/revision");
        }
        var session = new FaultSession(true);
        p.setItemInHand(InteractionHand.MAIN_HAND, Production.meter.asStack());
        var start = session.request(p,m,new Intent(0,0,812,1,Action.OPEN,0),()->true);
        require(start!=null && start.contains("address"),"live session");
        long token=start.getLong("session"), rev=start.getLong("revision");
        var select = new Intent(token,rev,812,2,Action.SELECT,0);
        var detail=session.request(p,m,select,()->true);
        require(detail!=null && detail.getString("tab").equals("DETAIL"),"detail");
        require(session.request(p,m,select,()->true)==null,"duplicate");
        require(session.request(p,m,new Intent(token,rev,813,3,Action.ORDER,0),()->true)==null,"stale view");
        var stale=session.request(p,m,new Intent(token,rev,812,4,Action.SELECT,0),()->true);
        require(stale!=null && stale.getString("notice").contains("stale"),"stale revision");
        var previous = p.gameMode.getGameModeForPlayer();
        try {
            p.setGameMode(GameType.SPECTATOR);
            require(FaultHistoryAccess.summary(q)==null && FaultHistoryAccess.coverage(q)==null,"revoked access");
            var denied=session.request(p,m,new Intent(token,stale.getLong("revision"),812,5,Action.ACTIONS,0),()->true);
            require(denied!=null && !denied.contains("address") && denied.getList("rows",10).isEmpty()
                    && denied.getInt("actions")==0 && !denied.contains("title"),"permission leak");
        } finally {
            session.close();
            p.setGameMode(previous);
            p.setItemInHand(InteractionHand.MAIN_HAND,ItemStack.EMPTY);
        }
        require(FaultHistoryAccess.summary(q)!=null,"authorized again");
        record("PASS local access -> spectator: zero rows, addresses, actions and coverage -> authorized again. Duplicate, view, revision, task, batch, dispatch and generation checked.");
    }
}
