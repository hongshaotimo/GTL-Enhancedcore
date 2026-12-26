package com.gtl.enhancedcore.common.aio;

import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine;
import com.gtl.enhancedcore.common.config.MachineOverrideConfig;
import com.gtl.enhancedcore.common.structure.DraconicModel.Placement;
import com.gtl.enhancedcore.common.structure.HollowStructureResources;
import com.gtl.enhancedcore.common.structure.MachineViewRange;
import com.gtl.enhancedcore.common.structure.Aio1Contacts;
import com.gtl.enhancedcore.mixin.gtceu.BlockPatternAccessor;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.gtlcore.gtlcore.api.machine.IGTLRenderDisabled;
import java.util.*;
import java.io.*;
import java.security.MessageDigest;
import java.util.zip.GZIPInputStream;

/** Server-owned visual state only. No persistent player/machine data, recipe mutation or chunk loading. */
@Mod.EventBusSubscriber(modid="gtl_enhancedcore")
public final class Aio1Site {
    public static final ResourceLocation ID=new ResourceLocation("gtceu","advanced_integrated_ore_processor");
    private static final Map<Level,Map<BlockPos,Entry>> SERVER=new IdentityHashMap<>();
    private static final Map<Level,Map<BlockPos,Remote>> CLIENT=new IdentityHashMap<>();
    private static final String GRID="/data/gtl_enhancedcore/structures/gtl/advanced_integrated_ore_processor.pattern.gz";
    private static final class Shape {
        static final boolean exact=verify();
        static boolean verify() {
            try (var raw=Aio1Site.class.getResourceAsStream(HollowStructureResources.resolve(GRID,true))) {
                if(raw==null)return false;
                try (var in=new GZIPInputStream(raw)) {
                    var sha=MessageDigest.getInstance("SHA-256");byte[] b=new byte[8192];for(int n;(n=in.read(b))!=-1;)sha.update(b,0,n);
                    return HexFormat.of().formatHex(sha.digest()).equals("b605a5d53b9bd8b5a6fc190534403ddcf0c87a0f31adf347574272d38bff87dd");
                }
            } catch(Exception e){return false;}
        }
    }
    public static boolean enabled(){return MachineOverrideConfig.current().replaceOriginalStructures() && Shape.exact;}
    public static boolean matches(MultiblockControllerMachine m) {
        if(m==null || !ID.equals(m.getDefinition().getId()) || !enabled())return false;
        var p=m.getPattern();
        if(p==null || p.aisleRepetitions.length!=86)return false;
        var a=(BlockPatternAccessor)(Object)p;
        int[] c=a.enhanced$getCenterOffset(); var cells=a.gtlEnhancedcore$getBlockMatches();
        return c.length>=3 && c[0]==75 && c[1]==5 && c[2]==81 && cells.length==86 && cells[0].length==86 && cells[0][0].length==149;
    }
    public static Placement placement(MultiblockControllerMachine m) {
        return Aio1Contacts.placement(m,m.hasFrontFacing()?m.getFrontFacing():Direction.SOUTH,m.getUpwardsFacing(),m.isFlipped());
    }
    /** Corners are the real full structure including half-cell skin, not just the controller. */
    public static AABB bounds(Placement p) {
        var a=BlockPos.of(p.pos(-75,0,-47));var b=BlockPos.of(p.pos(73,85,38));
        return new AABB(Math.min(a.getX(),b.getX()),Math.min(a.getY(),b.getY()),Math.min(a.getZ(),b.getZ()),
                        Math.max(a.getX(),b.getX())+1.,Math.max(a.getY(),b.getY())+1.,Math.max(a.getZ(),b.getZ())+1.);
    }
    /** Playhead projected from server game time. State changes only at an edge, never at a recipe boundary. */
    public record Clock(boolean drive,float start,long tick,float shift,float fromFrame){
        static Clock idle(long t){return new Clock(false,10,t,0,-1);}
        static float clamp(float v,float a,float b){return Math.min(b,Math.max(a,v));}
        static float distance(float f){float u=clamp(f-20,0,20),w=clamp(f-368,0,20);return 1.2f*(u*u/40+clamp(f-40,0,328)+w-w*w/40);}
        static float wrap(float n,float period){return (n%period+period)%period;}
        public float frame(long t,float sub){if(!drive&&fromFrame<0)return start;float dt=(float)Math.max(0,t-tick+sub);
            if(!drive)return Math.min(400,start+dt);if(start+dt<280)return start+dt;return 120+wrap(start+dt-120,160);}
        public float physical(long t,float sub){float f=frame(t,sub);return Math.abs(shift)<.00001f?f:120+wrap(distance(f)+shift-distance(120),192)/1.2f;}
        public float sampleFeed(long t,float sub,long feedStart){if(feedStart==Long.MIN_VALUE||(!drive&&fromFrame<0))return 10;
            float f=20+Math.max(0,(float)(t-feedStart)+sub);return f<280?f:120+wrap(f-120,160);}
        public Clock set(boolean run,long t){if(drive==run)return this;float f=frame(t,0),start=run?20:280;
            float delta=wrap(distance(f)+shift-distance(start)+96,192)-96;
            return new Clock(run,start,t,delta,run?-1:f);}
    }
    private record Route(boolean wet,boolean jasper,int key){}
    private static boolean jasper(com.gregtechceu.gtceu.api.recipe.GTRecipe r){if(r.id.getPath().endsWith("/jasper_ore_processed")||r.id.getPath().equals("jasper_ore_processed"))return true;
        if(!"dummy/raw".equals(r.id.getPath()))return false;var items=r.outputs.get(com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability.CAP);
        if(items!=null)for(var c:items)if(c.content instanceof net.minecraft.world.item.crafting.Ingredient ii)for(var st:ii.getItems())if("jasper_dust".equals(net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(st.getItem()).getPath()))return true;return false;}

    private static Route route(com.gregtechceu.gtceu.api.recipe.GTRecipe r){
        if(r==null)return null;var cap=com.gregtechceu.gtceu.api.capability.recipe.FluidRecipeCapability.CAP;
        boolean wet=!r.inputs.getOrDefault(cap,Collections.emptyList()).isEmpty()||!r.tickInputs.getOrDefault(cap,Collections.emptyList()).isEmpty();
        int key=r.id.hashCode();
        // ADD can batch into gtceu:dummy/raw. Fingerprint actual output items without hashing quantities.
        if("dummy/raw".equals(r.id.getPath())){var outs=r.outputs.get(com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability.CAP);
            if(outs!=null)for(var c:outs)if(c.content instanceof net.minecraft.world.item.crafting.Ingredient i){var items=i.getItems();if(items.length>0)key=31*key+net.minecraft.core.registries.BuiltInRegistries.ITEM.getId(items[0].getItem());}}
        return new Route(wet,jasper(r),key);
    }
    private static Route of(Entry e,com.gregtechceu.gtceu.api.recipe.GTRecipe r){if(r==null)return null;Route p=e.cache.get(r);if(p!=null)return p;if(e.cache.size()>=128)e.cache.clear();p=route(r);e.cache.put(r,p);return p;}
    // Called after ADD binds its already-built real aggregate recipe to the source rows
    // whose parallels were accepted. Identity ties this metadata only to that temporary
    // GTRecipe; no scan of machines, candidate inputs, or probabilities at display time.
    public static void bound(WorkableMultiblockMachine w,com.gregtechceu.gtceu.api.recipe.GTRecipe batch,com.gtladd.gtladditions.common.data.ParallelData data){
        if(w==null||batch==null||data==null||!ID.equals(w.getDefinition().getId())||!(w.getLevel() instanceof ServerLevel l)||!l.getServer().isSameThread())return;
        var map=SERVER.get(l);var e=map==null?null:map.get(w.getPos());if(e==null){track(w);map=SERVER.get(l);e=map==null?null:map.get(w.getPos());}if(e==null)return;
        var rows=data.getOriginRecipeList();var parallels=data.getParallels();if(rows==null||parallels==null||rows.size()!=parallels.length)return;
        var keys=new java.util.HashSet<Integer>();boolean wet=false,amber=true;
        for(int n=0;n<rows.size();n++){var r=rows.get(n);if(parallels[n]<=0||r==null)continue;
            var v=route(r);keys.add(v.key);wet|=v.wet;amber&=v.jasper;}
        if(keys.isEmpty())return;int key=0;for(int hash:keys)key+=Integer.rotateLeft(hash*0x9e3779b9,13);
        e.boundRecipe=batch;e.boundRoute=new Route(wet,amber,key);
    }
    private static Route actual(Entry e){
        var l=e.machine.getRecipeLogic();if(l==null)return null;
        if(l instanceof com.gtladd.gtladditions.api.machine.logic.concurrent.IConcurrentRecipeLogic add && add.isConcurrentEnabled()){
           var eng=add.getConcurrentEngine();if(eng!=null&&eng.isActive()){
               boolean wet=false,j=true;int n=0,left=eng.getActiveCount();int[] uniq=e.activeKeys;
               for(int i=0;i<com.gtladd.gtladditions.api.machine.logic.concurrent.ConcurrentRecipeEngine.MAX_PROCESSES&&left>0;i++){
                   var p=eng.getProcess(i);if(p==null)continue;left--;var v=of(e,p.getRecipe());if(v==null)continue;wet|=v.wet;j&=v.jasper;
                   boolean seen=false;for(int k=0;k<n;k++)if(uniq[k]==v.key){seen=true;break;}if(!seen)uniq[n++]=v.key;}
               if(n>0){int key=0;for(int k=0;k<n;k++)key+=Integer.rotateLeft(uniq[k]*0x9e3779b9,13);if(e.last!=null&&e.last.key==key&&e.last.wet==wet&&e.last.jasper==j)return e.last;return new Route(wet,j,key);}
           }}
        var current=l.getLastRecipe();if(current!=null&&e.boundRecipe==current&&e.boundRoute!=null)return e.boundRoute;var r=l.getLastOriginRecipe();if(r==null)r=current;return of(e,r);
    }
    private static final class Entry {
        final WorkableMultiblockMachine machine; Clock clock; boolean formed,fx,wet;final IdentityHashMap<com.gregtechceu.gtceu.api.recipe.GTRecipe,Route> cache=new IdentityHashMap<>(); final int[] activeKeys=new int[64]; com.gregtechceu.gtceu.api.recipe.GTRecipe boundRecipe;Route boundRoute,last;long feedStart=Long.MIN_VALUE;long paid=Long.MIN_VALUE,lastSend=Long.MIN_VALUE;
        long observedContinuous=Long.MIN_VALUE;int observedProgress=-1;Object pattern;boolean exact;
        Direction front,up;boolean flip;Placement pose;AABB box; final Set<UUID> watchers=new HashSet<>();
        Entry(WorkableMultiblockMachine m){machine=m;clock=Clock.idle(0);}
    }
    public record Remote(BlockPos controller,Placement placement,AABB bounds,Clock clock,boolean fx,boolean wet,boolean jasper,long feedStart,long seen){}
    public static void track(MultiblockControllerMachine m) {
        if(!(m instanceof WorkableMultiblockMachine w) || !ID.equals(w.getDefinition().getId()) || !(m.getLevel() instanceof ServerLevel l))return;
        // onLoad can be invoked by the native controller before the first pattern check.
        if(!l.getServer().isSameThread()){l.getServer().execute(()->{if(!w.getHolder().self().isRemoved())track(w);});return;}
        SERVER.computeIfAbsent(l,k->new HashMap<>()).compute(w.getPos().immutable(),(k,e)->e!=null&&e.machine==w?e:new Entry(w));
    }
    public static void untrack(MultiblockControllerMachine m){
        if(!(m.getLevel() instanceof ServerLevel l) || !ID.equals(m.getDefinition().getId()))return;
        if(!l.getServer().isSameThread()){l.getServer().execute(()->untrack(m));return;}
        var es=SERVER.get(l);if(es==null)return;var e=es.get(m.getPos());if(e==null || e.machine!=m)return;
        if(e.formed)publish(l,e,false);es.remove(m.getPos());if(es.isEmpty())SERVER.remove(l);
    }
    public static void paid(MetaMachine m){
        if(!(m instanceof WorkableMultiblockMachine w) || !ID.equals(w.getDefinition().getId()) || !(m.getLevel() instanceof ServerLevel l) || !w.isFormed())return;
        var map=SERVER.get(l); var e=map==null?null:map.get(w.getPos());if(e==null){track(w);e=SERVER.get(l).get(w.getPos());}
        e.paid=l.getGameTime(); // native progress advancement after payment, repeated parallel callbacks coalesce here
    }
    @SubscribeEvent public static void end(TickEvent.LevelTickEvent ev){
        if(ev.phase!=TickEvent.Phase.END)return;
        if(!(ev.level instanceof ServerLevel l)){
            var s=CLIENT.get(ev.level);if(s!=null){long now=ev.level.getGameTime(); s.values().removeIf(e->now-e.seen()>120);}return;
        }
        var map=SERVER.get(l);if(map==null)return;long now=l.getGameTime();
        for(var it=map.values().iterator();it.hasNext();){var e=it.next();var w=e.machine;
            if(w.getHolder().self().isRemoved()){if(e.formed)publish(l,e,false);it.remove();continue;}
            boolean form=w.isFormed() && MachineOverrideConfig.current().replaceOriginalStructures();
            if(form){var p=w.getPattern();if(p!=e.pattern){e.pattern=p;e.exact=matches(w);}form=e.exact;}
            if(!form){if(e.formed){publish(l,e,false);e.clock=Clock.idle(now);e.paid=Long.MIN_VALUE;e.formed=false;e.wet=false;e.boundRecipe=null;e.boundRoute=null;e.last=null;e.feedStart=Long.MIN_VALUE;e.observedProgress=-1;e.observedContinuous=Long.MIN_VALUE;}continue;}
            Direction front=w.hasFrontFacing()?w.getFrontFacing():Direction.SOUTH, up=w.getUpwardsFacing();boolean flip=w.isFlipped();
            boolean changed=!e.formed || e.front!=front || e.up!=up || e.flip!=flip;
            if(changed){e.pose=Aio1Contacts.placement(w,front,up,flip);e.box=bounds(e.pose);e.front=front;e.up=up;e.flip=flip;}
            boolean fx=!IGTLRenderDisabled.isRenderDisabled(w);
            // Bound normal 1-tick recipe handoff gaps without animating waiting or explicitly disabled machines.
            var logic=w.getRecipeLogic();
            if(logic!=null){
                long n=logic.getTotalContinuousRunningTime();int pr=logic.getProgress();
                // A classic native job can be paid with zero ADD processes. Track completed work, not enabled status.
                // No counter advance when stopped/waiting. Standard constant-duration-one batches renew through the
                // native continuous counter even if the exposed progress wraps back to zero each tick.
                if(logic.isWorkingEnabled() && logic.isWorking() && !logic.isWaiting() && logic.getLastRecipe()!=null
                    && e.observedProgress>=0 && (pr!=e.observedProgress || n>e.observedContinuous))e.paid=now;
                e.observedContinuous=n;e.observedProgress=pr;}
            boolean driving=logic!=null && logic.isWorkingEnabled() && e.paid!=Long.MIN_VALUE
                && now>=e.paid && (e.paid==now || (!logic.isWaiting() && now-e.paid<=2));
            var next=e.clock.set(driving,now);
            if(driving){
                var route=actual(e);boolean newItem=!e.clock.drive() || !Objects.equals(route,e.last);
                if(newItem){e.feedStart=now;e.last=route;changed=true;}
                boolean water=route!=null&&route.wet;e.wet=water;
            }else if(logic!=null && logic.isWaiting() && !logic.isWorking()){if(e.clock.drive()||e.clock.fromFrame()>=0)next=Clock.idle(now);if(e.feedStart!=Long.MIN_VALUE){e.feedStart=Long.MIN_VALUE;e.last=null;e.wet=false;changed=true;}}
            changed|=next!=e.clock || fx!=e.fx;
            e.clock=next;e.formed=true;e.fx=fx;
            if(changed || now-e.lastSend>=20 || now<e.lastSend){publish(l,e,true);e.lastSend=now;}
        }
    }
    private static void publish(ServerLevel l,Entry e,boolean show){
        int chunks=l.getServer().getPlayerList().getViewDistance();var b=e.box;if(b==null)return;
        var d=new Aio1Network.Image(l.dimension().location(),e.machine.getPos().immutable(),show,e.pose,e.clock,e.fx,e.wet,e.last!=null&&e.last.jasper,e.feedStart);
        var revoke=show?new Aio1Network.Image(d.dim(),d.ctrl(),false,null,null,false,false,false,Long.MIN_VALUE):d;
        for(var player:l.players()){
            var id=player.getUUID();boolean in=show && MachineViewRange.intersects(chunks,player.getX(),player.getZ(),b.minX,b.minZ,b.maxX,b.maxZ);
            if(in){Aio1Network.send(player,d);e.watchers.add(id);}
            else if(e.watchers.remove(id))Aio1Network.send(player,revoke);
        }
        e.watchers.removeIf(id->{var p=l.getServer().getPlayerList().getPlayer(id);return p==null || p.level()!=l;});
    }
    public static void receive(Level l,Aio1Network.Image d){
        if(l==null || !l.isClientSide || !l.dimension().location().equals(d.dim()))return;
        if(!d.show() || !enabled()){var m=CLIENT.get(l);if(m!=null)m.remove(d.ctrl());return;}
        CLIENT.computeIfAbsent(l,k->new HashMap<>()).put(d.ctrl(),new Remote(d.ctrl(),d.pose(),bounds(d.pose()),d.clock(),d.fx(),d.wet(),d.jasper(),d.feedStart(),l.getGameTime()));
    }
    public static Collection<Remote> images(Level l){var m=CLIENT.get(l);return m==null?Collections.emptyList():m.values();}
    public static boolean any(Level l){var m=CLIENT.get(l);return m!=null&&!m.isEmpty();}
    @SubscribeEvent public static void unload(LevelEvent.Unload e){if(e.getLevel() instanceof Level l){if(l.isClientSide)CLIENT.remove(l);else SERVER.remove(l);}}
    private static Clock clock(Level l,BlockPos c){
        if(l==null)return null;
        if(l.isClientSide){var m=CLIENT.get(l);var s=m==null?null:m.get(c);return s==null?null:s.clock();}
        var m=SERVER.get(l);var s=m==null?null:m.get(c);return s==null?null:s.clock;
    }
    public static float frame(Level l,BlockPos c,float partial){var s=clock(l,c);return s==null?0:s.frame(l.getGameTime(),partial);}
    public static float physical(Level l,BlockPos c,float partial){var s=clock(l,c);return s==null?10:s.physical(l.getGameTime(),partial);}
}
