package com.gtl.enhancedcore.audit;

import static com.gtl.enhancedcore.audit.OrderTraceChecks.*;
import static com.gtl.enhancedcore.audit.MaterialUiChecks.*;
import static com.gtl.enhancedcore.common.materialtrace.MaterialView.*;
import com.gtl.enhancedcore.client.materialtrace.MaterialClient;
import com.gtl.enhancedcore.common.materialtrace.MaterialTraceAccess;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;

final class MaterialAlertChecks {
    private static volatile int stage;
    private static int delay, start;
    private static volatile long nonce;
    private static long packets;
    private static int saved(ServerPlayer p) {
        return p.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG).getList("EnhancedMaterialAlerts", Tag.TAG_COMPOUND).size();
    }
    static void server(ServerPlayer p) throws Exception {
        if (stage==0) {
            require(MaterialTraceAccess.open(p,storage.getGrid(),WATER),"water details");
            stage=1;
        } else if(stage==4) {
            require(saved(p)==1,"one persisted preference");
            p.closeContainer();
            p.serverLevel().setBlockAndUpdate(p.blockPosition().below(),net.minecraft.world.level.block.Blocks.STONE.defaultBlockState());
            p.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
            stage=5;start=ticks;
        } else if(stage==5) {
            long sent=(long)MaterialNetChecks.state("MaterialNetwork","packets");
            if(ticks-start <= 5){packets=sent;return;}
            require(sent==packets,"against unsolicited detail packets");
            var u=((Map<?,?>)MaterialNetChecks.state("MaterialWatches","users")).get(p.getUUID());
            long ref=(long)field(u,"notification");
            if (ref==0) {require(ticks-start<380,"no alert");return;}
            require(ticks-start>150,"2 samples, delayed notice");
            record("zero threshold after "+(ticks-start)+" ticks, no detail packets during closed interval");
            nonce=ref;
            stage=6;
        } else if(stage==11) {
            require(saved(p)==0 && ((Collection<?>)MaterialNetChecks.state("MaterialWatches","work")).isEmpty(),"removed saved item");
            var follow=Class.forName("com.gtl.enhancedcore.common.materialtrace.MaterialWatches").getDeclaredMethod("follow",ServerPlayer.class,long.class);
            follow.setAccessible(true);
            require((int)follow.invoke(null,p,nonce)==0,"removed alert nonce inactive");
            record("PASS real zero-stock alert, persisted preference, authorized command, removal and stale link rejected");
            step=15;MaterialGameChecks.firstTick=ticks;
        }
    }
    static void client(Minecraft mc) {
        if(stage==0 || stage==11 || ++delay<12)return;
        if(delay>470)throw new AssertionError("alert step="+stage+" "+summary());
        if(stage==1 && at(Tab.HOLDINGS)) {
            require(page().data().stock()==0 && WATER.equals(page().data().key()),"zero water");
            act(mc,"alerts");stage=2;
        } else if(stage==2 && at(Tab.ALERTS)) {
            var box=(EditBox)field(content(),"low");
            click(mc,box.getX()+1,box.getY()+2);
            require(box.isFocused() && box.charTyped('0',0),"low field input");
            stage=12;
        } else if(stage==12 && at(Tab.ALERTS)) {
            require(((EditBox)field(content(),"low")).getValue().equals("0"),"empty threshold retained");
            act(mc,"alert_hint");stage=3;
        } else if(stage==3 && at(Tab.ALERTS) && page().data().low()==0) {
            require(page().data().eta()==10,"both conditions");
            take(mc,"low-zero");
            stage=4;
        } else if(stage==6 && mc.screen==null) {
            shot(mc,"alert-notice");
            mc.player.connection.sendCommand("gtl_material "+nonce);stage=7;
        } else if(stage==7 && at(Tab.HOLDINGS)) {
            require(WATER.equals(page().data().key()) && page().data().low()==0,"notification linked");
            take(mc,"alert-return");act(mc,"alerts");stage=8;
        } else if(stage==8 && at(Tab.ALERTS)) {
            press(mc,tr("saved_list",1).getString());stage=9;
        } else if(stage==9 && at(Tab.SAVED)) {
            take(mc,"saved");press(mc,tr("remove",WATER.getDisplayName()).getString());stage=10;
        } else if(stage==10 && at(Tab.SAVED) && page().data().rows().isEmpty()) {
            require(page().data().low()==-1 && page().data().eta()==-1,"removed on client");
            stage=11;
        } else return;
        delay=0;
    }
}
