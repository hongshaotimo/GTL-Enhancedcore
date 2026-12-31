package com.gtl.enhancedcore.common.processreview;

import static com.gtl.enhancedcore.common.processreview.PatternQuery.*;

import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gtl.enhancedcore.GTLEnhancedcore;
import java.util.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.context.UseOnContext;

/** Both JEI and the generator use exactly this authority. A missing answer is never an absent pattern. */
public final class PatternLookup {
    private PatternLookup() {}
    private static final Map<UUID,PatternScan> SCANS=new LinkedHashMap<>();
    private static final Map<UUID,Integer> LAST_REQUEST=new HashMap<>();
    private static long next;
    private static int turn;

    public static void bind(ServerPlayer player,UseOnContext context) {
        if (player.getItemInHand(context.getHand())==context.getItemInHand())
            ReviewAccess.bind(player,context.getHand(),context.getClickedPos(),context.getClickedFace());
    }

    /** Recheck even a queued ID against the server's current GT type and conversion generation. */
    public static GTRecipe resolve(ServerPlayer player,String type,String id) {
        var name=net.minecraft.resources.ResourceLocation.tryParse(id);
        if (name==null) return null;
        if (player.server.getRecipeManager().byKey(name).orElse(null) instanceof GTRecipe recipe
                && recipe.recipeType.registryName!=null && type.equals(recipe.recipeType.registryName.toString())) return recipe;
        var index=ReviewScanner.index(player.server);
        return index.ready()?index.resolve(new Key(Kind.GT,type,id)):null;
    }

    public static final class View {
        private final Network network;
        private final PatternScan scan;
        private final Status failure;
        private View(Network network,PatternScan scan,Status failure) {
            this.network=network; this.scan=scan; this.failure=failure;
        }
        public Network network() { return network; }
        public long version() { return scan==null ? -1 : scan.version; }
        public Status state() { return failure!=null ? failure : scan.ready() ? scan.partial()?Status.INCOMPLETE:null : Status.SCANNING; }
        public boolean writable(long ticket) {
            return ticket!=0 && ticket==network.ticket() && state()==null && scan.commitReady();
        }
        public boolean includes(Object owner) { return scan!=null && scan.includes(owner); }
        public Result check(GTRecipe gt) { return page(Key.gt(gt),-1).result(); }
        private PatternScan.Page page(Key key,int page) {
            if (key.kind()==Kind.UNKNOWN) return new PatternScan.Page(Status.UNKNOWN,Why.UNSUPPORTED);
            if (failure!=null) return new PatternScan.Page(failure,Why.NETWORK);
            try { return scan.query(key,page); }
            catch (RuntimeException unsupported) {
                GTLEnhancedcore.LOGGER.debug("Cannot identify recipe {}",key,unsupported);
                return new PatternScan.Page(Status.UNKNOWN,Why.SPECIAL);
            }
        }
    }

    public static View open(ServerPlayer player, boolean cycle) {
        var id=player.getUUID();
        try {
            var link=PatternNetworks.get(player).resolve(cycle);
            if (!link.valid()) {
                SCANS.remove(id);
                return new View(link.info(),null,link.failure());
            }
            var scan=SCANS.get(id);
            if (scan==null || !scan.current(link)) {
                scan=new PatternScan(player,link,++next);
                SCANS.put(id,scan);
            }
            scan.lastUse=player.server.getTickCount();
            return new View(link.info(),scan,null);
        } catch (RuntimeException changed) {
            SCANS.remove(id);
            GTLEnhancedcore.LOGGER.debug("AE network changed during access",changed);
            return new View(Network.NONE,null,Status.CHANGED);
        }
    }

    static void request(ServerPlayer player, Request req) {
        int tick=player.server.getTickCount();
        if (req.keys().isEmpty() || LAST_REQUEST.getOrDefault(player.getUUID(),-1)==tick) return;
        LAST_REQUEST.put(player.getUUID(),tick);
        var view=open(player,req.cycle());
        boolean changed=!req.cycle() && req.ticket()!=0 && req.ticket()!=view.network.ticket() && view.failure==null;
        var rows=new ArrayList<Result>();
        List<Location> details=List.of();
        int page=0;
        for (int i=0;i<req.keys().size();i++) {
            var read=changed ? new PatternScan.Page(Status.CHANGED,Why.NETWORK)
                    : view.page(req.keys().get(i),i==req.focus()?req.page():-1);
            rows.add(read.result());
            if (i==req.focus()) { details=read.locations(); page=read.page(); }
        }
        ReviewNetwork.send(player,new Response(req.serial(),view.network(),List.copyOf(rows),page,details));
    }

    static void tick(MinecraftServer server) {
        if (SCANS.isEmpty()) return;
        long until=System.nanoTime()+1_800_000L;
        var scans=List.copyOf(SCANS.entrySet());
        for (int n=0;n<scans.size() && System.nanoTime()<until;n++) {
            var entry=scans.get(Math.floorMod(turn++,scans.size()));
            var scan=entry.getValue();
            if (server.getTickCount()-scan.lastUse>100) { SCANS.remove(entry.getKey());continue; }
            try { scan.advance(until); }
            catch (RuntimeException changed) {
                scan.invalidate();
                GTLEnhancedcore.LOGGER.debug("Discarding changed AE pattern snapshot",changed);
            }
        }
    }
    static void forget(UUID player) { SCANS.remove(player); LAST_REQUEST.remove(player); PatternNetworks.forget(player); }
    static void clear() { SCANS.clear(); LAST_REQUEST.clear(); PatternNetworks.clear(); }
}
