package com.gtl.enhancedcore.common.machine.ore;

import appeng.api.stacks.AEFluidKey;
import appeng.api.stacks.AEKey;
import it.unimi.dsi.fastutil.objects.Object2LongLinkedOpenHashMap;
import java.util.ArrayDeque;
import java.util.Locale;
import java.util.function.ObjLongConsumer;

/** Observations only. Neither prices nor recipe choices depend on them. */
final class OreMetrics {
    private static final int WINDOW=60*20;
    private static final byte IDLE=0, WAITING=1, ADVANCED=2;
    private final byte[] activity=new byte[WINDOW];
    // One receipt per successful ME insertion, never one per item or recipe run.
    private record Receipt(int slot,AEKey key,long amount) {}
    private final ArrayDeque<Receipt> receipts=new ArrayDeque<>();
    final Object2LongLinkedOpenHashMap<AEKey> delivered=new Object2LongLinkedOpenHashMap<>();
    private int slot=-1,occupied,progressed,elapsed;
    int lastDuration,batchYield;

    void beginTick(){
        slot=(slot+1)%WINDOW;
        if(activity[slot]!=IDLE)occupied--;
        if(activity[slot]==ADVANCED)progressed--;
        activity[slot]=IDLE;
        while(!receipts.isEmpty()&&receipts.getFirst().slot()==slot){
            var old=receipts.removeFirst();
            var key=old.key();
            long total=delivered.getLong(key);
            if(total==Long.MAX_VALUE){
                // Subtraction from a saturated counter would understate the remaining receipts.
                total=0;
                for(var r:receipts)if(key.equals(r.key()))total=OreBook.plus(total,r.amount());
            }else total-=old.amount();
            if(total==0)delivered.removeLong(key);
            else delivered.put(key,total);
        }
    }
    void received(AEKey key,long n){
        if(n<=0)return;
        receipts.addLast(new Receipt(slot,key,n));
        delivered.put(key,OreBook.plus(delivered.getLong(key),n));
    }
    void start(int yieldPercent){batchYield=yieldPercent;elapsed=0;}
    void forEachJustSent(ObjLongConsumer<AEKey> view){
        for(var it=receipts.descendingIterator();it.hasNext();){
            var r=it.next();
            if(r.slot()!=slot)break;
            view.accept(r.key(),r.amount());
        }
    }
    void endTick(boolean paid,boolean running){
        if(!paid&&!running)return;
        occupied++;
        activity[slot]=paid?ADVANCED:WAITING;
        // An in-flight batch restored from a save has no measured start time.
        if(batchYield>0&&elapsed<Integer.MAX_VALUE)elapsed++;
        if(paid){
            progressed++;
            if(!running)lastDuration=elapsed;
        }
    }
    int efficiency(){return occupied==0?-1:(progressed*1000+occupied/2)/occupied;}
    static String percent(int tenths){
        return tenths<0?"—":String.format(Locale.ROOT,"%.1f%%",tenths/10d);
    }
    long total(boolean fluids){
        long n=0;
        for(var entry:delivered.object2LongEntrySet())
            if((entry.getKey() instanceof AEFluidKey)==fluids)n=OreBook.plus(n,entry.getLongValue());
        return n;
    }
}
