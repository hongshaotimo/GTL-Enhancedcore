package com.gtl.enhancedcore.client.processreview;

import static com.gtl.enhancedcore.common.processreview.PatternQuery.*;
import static com.gtl.enhancedcore.common.processreview.ReviewData.tr;

import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.common.processreview.ReviewNetwork;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.MutableComponent;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** No JEI class references here. Draw calls only collect keys for the next client tick. */
@Mod.EventBusSubscriber(modid=GTLEnhancedcore.MOD_ID,value=Dist.CLIENT)
public final class PatternCards {
    private PatternCards() {}
    private static final Set<Key> VISIBLE=new LinkedHashSet<>();
    private static final Map<Key,Result> RESULTS=new HashMap<>();
    private static List<Key> sent=List.of();
    private static int serial,tick,next,timeout;
    private static Network network=Network.NONE;
    private static Screen host;
    private static boolean cycling,waiting;

    static MutableComponent status(Status state) { return tr("query."+state.name().toLowerCase(Locale.ROOT)); }
    static MutableComponent why(Why why) { return tr("query_why."+why.name().toLowerCase(Locale.ROOT)); }
    static Network network() { return network; }
    static Result visible(Key key) {
        if (VISIBLE.size()<LIMIT) VISIBLE.add(key);
        return result(key);
    }
    static Result result(Key key) {
        return RESULTS.getOrDefault(key,new Result(key.kind()==Kind.UNKNOWN ? Status.UNKNOWN : Status.SCANNING,
                key.kind()==Kind.UNKNOWN ? Why.UNSUPPORTED : Why.NETWORK, Why.NETWORK,0,0));
    }

    static void refresh(boolean cycle) {
        cycling|=cycle; waiting=false; next=0;
        RESULTS.clear();
    }
    public static void receive(Response response) {
        if (response.serial()!=serial || response.results().size()!=sent.size() || Minecraft.getInstance().screen!=host) return;
        waiting=false;
        network=response.network();
        RESULTS.clear();
        for (int i=0;i<sent.size();i++) RESULTS.put(sent.get(i),response.results().get(i));
        boolean scanning=response.results().stream().anyMatch(r->r.status()==Status.SCANNING);
        next=tick+(scanning?4:20);
        if (host instanceof PatternSourceScreen detail) detail.receive(response);
    }

    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase!=TickEvent.Phase.END) return;
        tick++;
        var mc=Minecraft.getInstance();
        if (mc.getConnection()==null || mc.player==null || mc.screen==null) {
            if (host!=null) reset();
            VISIBLE.clear();return;
        }
        var detail=mc.screen instanceof PatternSourceScreen s ? s : null;
        List<Key> keys=detail==null ? List.copyOf(VISIBLE) : List.of(detail.key);
        VISIBLE.clear();
        if (keys.isEmpty()) {
            if (host!=null && mc.screen!=host) reset();
            return;
        }
        if (host!=mc.screen || !keys.equals(sent)) {
            host=mc.screen; next=0; waiting=false;
            RESULTS.keySet().retainAll(keys);
        }
        if (tick<next || waiting && tick<timeout) return;
        waiting=true; timeout=tick+60; next=tick+3;
        sent=keys;
        ReviewNetwork.send(new Request(++serial,network.ticket(),cycling,detail==null?-1:0,detail==null?0:detail.page,keys));
        cycling=false;
    }
    private static void reset() {
        VISIBLE.clear(); RESULTS.clear(); network=Network.NONE; host=null; sent=List.of();
        waiting=cycling=false; next=0; ++serial;
    }
    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event) { reset(); }
}
