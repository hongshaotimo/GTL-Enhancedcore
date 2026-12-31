package com.gtl.enhancedcore.audit;

import static com.gtl.enhancedcore.audit.OrderTraceChecks.*;
import appeng.api.stacks.*;
import com.gtl.enhancedcore.common.materialtrace.MaterialView;
import static com.gtl.enhancedcore.common.materialtrace.MaterialView.*;
import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gtl.enhancedcore.common.recipe.iv.*;
import java.util.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import org.gtlcore.gtlcore.common.data.GTLRecipeTypes;

final class MaterialFixtureChecks {
    private static long quantity(Map<AEKey, Long> map, String id) {
        return map.entrySet().stream().filter(e -> id.equals(e.getKey().getId().toString()))
                .mapToLong(Map.Entry::getValue).sum();
    }
    static void check(ServerPlayer player) throws Exception {
        int found = 0;
        GTRecipe mix = null, refine = null;
        for (var type : List.of(GTRecipeTypes.MIXER_RECIPES, GTLRecipeTypes.FUEL_REFINING_RECIPES)) {
            for (var recipe : IvBuffers.recipes(player.serverLevel(), type)) {
                if (!recipe.id.getPath().contains("cryo_fuel")) continue;
                var in = IvRecipeInputs.outputs(recipe.inputs);
                var out = IvRecipeInputs.outputs(recipe.outputs);
                if (quantity(out, "kubejs:cryo_fuel") == 0) continue;
                record("registered recipe " + recipe.id + " input " + in + " output " + out);
                boolean mixer = type == GTRecipeTypes.MIXER_RECIPES;
                require(quantity(in, "kubejs:ice_shard") == (mixer ? 16 : 8), "ice count");
                require(quantity(out, "kubejs:cryo_fuel") == (mixer ? 1000 : 8000), "fuel count");
                if (mixer) {
                    require(quantity(in, "gtceu:cetane_boosted_diesel") == 1000 &&
                            quantity(in,"gtceu:explosivehydrazine") == 1000, "mixer ingredients");
                    testJob(recipe);
                    mix = recipe;
                } else refine = recipe;
                found++;
            }
        }
        require(found == 2, "registered recipes " + found);
        MaterialCryoChecks.check(Objects.requireNonNull(mix),Objects.requireNonNull(refine));
        var tag = new CompoundTag();
        tag.putInt("materialCheck", 1);
        var tagged = AEFluidKey.of(((AEFluidKey)WATER).getFluid(), tag);
        require(!WATER.equals(tagged) && tagged.equals(AEKey.fromTagGeneric(tagged.toTagGeneric())), "fluid NBT");
        var item = ((AEItemKey)INPUT).toStack();
        item.setTag(tag);
        var key = AEItemKey.of(item);
        require(!key.equals(INPUT) && key.equals(AEKey.fromTagGeneric(key.toTagGeneric())), "item NBT");
        record("same registry / different item and fluid NBT isolated");
        protocol(tagged, key);
    }
    private static void protocol(AEKey fluid, AEKey item) throws Exception {
        var write=MaterialView.class.getDeclaredMethod("write",MaterialView.class,FriendlyByteBuf.class);
        var read=MaterialView.class.getDeclaredMethod("read",FriendlyByteBuf.class);
        write.setAccessible(true);read.setAccessible(true);
        int maximum=0, rejected=0;
        for (var tab: Tab.values()) {
            var title=tr("key");
            var note=Component.literal("中文 • AE2 • 9223372036854775807");
            var key=tab.ordinal()%2==1?item:fluid;
            for(int mode=0;mode<6;mode++) {
                var rows=Collections.nCopies(mode==1?PAGE+1:PAGE,new Row(title,mode==5?"1O":"9223372036854775808",note,true));
                var data=new Data(key,55,tab,mode==2?7:60,true,true,Long.MAX_VALUE,false,title,note,-1,10,
                        mode==3?-1:4092,true,false,rows);
                var message=new MaterialView(5,13,27,29,100,data);
                var buf=new FriendlyByteBuf(Unpooled.buffer(256,LIMIT));
                try {
                    write.invoke(null,message,buf);
                    maximum=Math.max(maximum,buf.readableBytes());
                    if(mode==4)buf.writerIndex(buf.writerIndex()-1);
                    try {
                        var received=(MaterialView)read.invoke(null,buf);
                        require(mode==0 && !buf.isReadable() && message.equals(received),"material packet "+tab+" "+mode);
                    } catch(java.lang.reflect.InvocationTargetException ex) {
                        if (mode==0 || !(ex.getCause() instanceof RuntimeException)) throw ex;
                        rejected++;
                    }
                } finally {buf.release();}
            }
        }
        require(rejected==5*Tab.values().length,"reject invalid pages");
        record("protocol "+Tab.values().length+" tabs, full key and item/fluid NBT roundtrip, peak="+maximum+" rejected="+rejected+" bad count/window/offset/truncation/digits");
    }
    /** Feed invalid page requests to the normal server decoder with a real, still usable menu.
     * None may close the live selection, change its revision or consume a subsequent valid sequence. */
    static void intents(ServerPlayer p) {
        try {
            var network=com.gtl.enhancedcore.common.materialtrace.MaterialNetwork.class;
            var receive=network.getDeclaredMethod("receive",ServerPlayer.class,byte[].class);
            var bounded=network.getDeclaredMethod("bounded",FriendlyByteBuf.class,int.class);
            receive.setAccessible(true);bounded.setAccessible(true);
            var sessions=(Map<?,?>)MaterialNetChecks.state("MaterialSessions","open");
            var rates=(Map<?,?>)MaterialNetChecks.state("MaterialNetwork","rates");
            var live=sessions.get(p);
            require(live!=null && rates.get(p)!=null,"live material selection");
            long id=(long)field(live,"id"), rev=(long)field(live,"revision");
            long last=(long)field(rates.get(p),"last");
            for(int k=0;k<8;k++) {
                var b=new FriendlyByteBuf(Unpooled.buffer());
                try {
                    b.writeVarInt(p.containerMenu.containerId+(k==0?1:0));
                    b.writeLong(id).writeLong(k==1?-1:rev).writeLong(k==2?last:k==3?Long.MAX_VALUE:last+1);
                    b.writeVarInt(k==4?Op.values().length+4:Op.CLOSE.ordinal());
                    if(k!=5)b.writeLong(0).writeInt(0);
                    if(k==6)b.writeByte(1);
                    if(k==7)b.writeZero(4097);
                    byte[] bytes=(byte[])bounded.invoke(null,b,4096);
                    require(!b.isReadable(),"frame consumed");
                    if(k==7)require(bytes.length==0,"oversize intent rejected");
                    else receive.invoke(null,p,bytes);
                    require(sessions.get(p)==live && (long)field(live,"revision")==rev &&
                            (long)field(rates.get(p),"last")==last,"bad request changed selection "+k);
                } finally {b.release();}
            }
            record("PASS 8 invalid intents, current menu/session/revision/sequence preserved");
            var submit=com.gtl.enhancedcore.common.materialtrace.MaterialSessions.class
                    .getDeclaredMethod("request",ServerPlayer.class,Request.class);
            submit.setAccessible(true);
            boolean before=(boolean)field(live,"scoped");
            for(int i=1;i<=2;i++) {
                submit.invoke(null,p,new Request(p.containerMenu.containerId,id,rev,last+i,Op.SCOPE,0,0,0,0,0,null));
                require((boolean)field(live,"scoped")!=before,"two intentions consumed the same revision "+i);
            }
            require("changed".equals(field(live,"feedback")),"second click wasn't discarded");
            record("PASS double-click with distinct sequences consumed a single revision only");
        } catch(ReflectiveOperationException e) {throw new AssertionError(e);}
        catch(Exception e) {throw new IllegalStateException(e);}
    }
    private static void testJob(GTRecipe recipe) throws Exception {
        var j = new IvJob(2, recipe.copy(), new CompoundTag(), Map.of(INPUT,30L),Map.of(),1);
        j.remaining=0; j.parallel=1; j.completion.put(INPUT,70L);
        require(j.pendingProduct(INPUT)==0, "pre-roll");
        j.completeBatch();
        require(j.pendingProduct(INPUT)==70 && j.pending.get(INPUT)==100L,"actual result");
        var method=IvJob.class.getDeclaredMethod("deliveredProduct",AEKey.class,long.class);
        method.setAccessible(true);
        long product=(long)method.invoke(j,INPUT,80L);
        j.pending.put(INPUT,20L);
        require(product==70 && j.pendingProduct(INPUT)==0,"one allocation only");
        j=IvJob.load(j.save());
        require(j.pending.get(INPUT)==20 && j.pendingProduct(INPUT)==0,"saved unpaid remainder");
        j.cancel();
        require(j.refunds.isEmpty() && j.pending.get(INPUT)==20,"cancel after partial output");
        var second = new IvJob(3,recipe.copy(),new CompoundTag(),Map.of(INPUT,1024L),Map.of(),128);
        second.remaining=64;second.parallel=64;second.completion.put(WATER,64000L);
        second.halted=true;
        second.cancel();
        var restored=IvJob.load(second.save());
        require(restored.refunds.get(INPUT)==1024 && restored.completion.isEmpty()
                && restored.pending.isEmpty() && restored.cancelledOperations==128, "cancel unfinished");
        record("IvJob fixture same-key 70+30 returned 80=70+10, reload 20 unused, halt/cancel reload refunds 1024");
    }
}
