package com.gtl.enhancedcore.common.elp;

import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine;
import com.gtl.enhancedcore.common.config.MachineOverrideConfig;
import com.gtl.enhancedcore.common.structure.DraconicModel.Placement;
import com.gtl.enhancedcore.common.structure.HollowStructureResources;
import com.gtl.enhancedcore.common.structure.MachineViewRange;
import com.gtl.enhancedcore.common.structure.Elp1Contacts;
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
public final class Elp1Site {
    public static final ResourceLocation ID=new ResourceLocation("gtceu","engraving_laser_plant");
    private static final Map<Level,Map<BlockPos,Entry>> SERVER=new IdentityHashMap<>();
    private static final Map<Level,Map<BlockPos,Remote>> CLIENT=new IdentityHashMap<>();
    private static final String GRID="/data/gtl_enhancedcore/structures/gtl/engraving_laser_plant.pattern.gz";
    private static final class Shape {
        static final boolean exact=verify();
        static boolean verify() {
            try (var raw=Elp1Site.class.getResourceAsStream(HollowStructureResources.resolve(GRID,true))) {
                if(raw==null)return false;
                try (var in=new GZIPInputStream(raw)) {
                    var sha=MessageDigest.getInstance("SHA-256");byte[] b=new byte[8192];for(int n;(n=in.read(b))!=-1;)sha.update(b,0,n);
                    return HexFormat.of().formatHex(sha.digest()).equals("8b7abd3d005cc0befdd009b91a8ee726d70958eb857f7c8c00af78bad3aaebcd");
                }
            } catch(Exception e){return false;}
        }
    }
    public static boolean enabled(){return MachineOverrideConfig.current().replaceOriginalStructures() && Shape.exact;}
    public static boolean matches(MultiblockControllerMachine m) {
        if(m==null || !ID.equals(m.getDefinition().getId()) || !enabled())return false;
        var p=m.getPattern();
        if(p==null || p.aisleRepetitions.length!=113)return false;
        var a=(BlockPatternAccessor)(Object)p;
        int[] c=a.enhanced$getCenterOffset(); var cells=a.gtlEnhancedcore$getBlockMatches();
        return c.length>=3 && c[0]==65 && c[1]==9 && c[2]==112 && cells.length==113 && cells[0].length==84 && cells[0][0].length==131;
    }
    public static Placement placement(MultiblockControllerMachine m) {
        return Elp1Contacts.placement(m,m.hasFrontFacing()?m.getFrontFacing():Direction.SOUTH,m.getUpwardsFacing(),m.isFlipped());
    }
    /** Corners are the real full structure including half-cell skin, not just the controller. */
    public static AABB bounds(Placement p) {
        var a=BlockPos.of(p.pos(-65,0,-57));var b=BlockPos.of(p.pos(65,83,55));
        return new AABB(Math.min(a.getX(),b.getX()),Math.min(a.getY(),b.getY()),Math.min(a.getZ(),b.getZ()),
                        Math.max(a.getX(),b.getX())+1.,Math.max(a.getY(),b.getY())+1.,Math.max(a.getZ(),b.getZ())+1.);
    }
    /** Playhead projected from server game time. State changes only at an edge, never at a recipe boundary. */
    public record Clock(boolean drive,float startX,long tick,float startZ,float fromFrame){
        static Clock idle(long t){return new Clock(false,-20,t,0,-1);}
        private float age(long t,float sub){return Math.max(0,(float)(t-tick)+sub);}
        public float frame(long t,float sub){float dt=age(t,sub);if(!drive)return fromFrame<0?0:Math.min(280,220+dt);
          if(dt<200)return 20+dt;return 60+(dt-40)%160;}
        private float axis(boolean x,long t,float sub){float f=frame(t,sub),dst=x?Elp1Motion.x(f):Elp1Motion.z(f);
          float old=x?startX:startZ,dock=x?-20:0,scan=x?-18:8;
          if(drive&&f<60){float u=(dst-dock)/(scan-dock);return old+(scan-old)*u;}
          if(!drive&&fromFrame>=0){float u=(dst-scan)/(dock-scan);return old+(dock-old)*u;}
          return dst;}
        public float x(long t,float sub){return axis(true,t,sub);}public float z(long t,float sub){return axis(false,t,sub);}
        public Clock set(boolean wanted,long t){return drive==wanted?this:new Clock(wanted,x(t,0),t,z(t,0),frame(t,0));}
    }
    private static boolean wafer(com.gregtechceu.gtceu.api.recipe.GTRecipe r){
        if(r==null)return false;
        for(var io:java.util.List.of(r.inputs,r.outputs)){
            var list=io.get(com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability.CAP);if(list==null)continue;
            for(var c:list)if(c.content instanceof net.minecraft.world.item.crafting.Ingredient i){
                 for(var st:i.getItems()){String id=net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(st.getItem()).getPath();
                   if(id.endsWith("_wafer")||id.equals("wafer"))return true;}
            }
        }return false;
    }
    private static boolean of(Entry e,com.gregtechceu.gtceu.api.recipe.GTRecipe r){
      if(r==null)return false;Boolean v=e.cache.get(r);if(v!=null)return v;
      if(e.cache.size()>=32)e.cache.clear();boolean w=wafer(r);e.cache.put(r,w);return w;}
    private static boolean actual(Entry e){
      var logic=e.machine.getRecipeLogic();var current=logic.getLastRecipe();return of(e,current)||(logic.getLastOriginRecipe()!=null && (current==null || "dummy/raw".equals(current.id.getPath())) && of(e,logic.getLastOriginRecipe()));}
    private static final class Entry {
        final WorkableMultiblockMachine machine; Clock clock; boolean formed,fx,wafer;final IdentityHashMap<com.gregtechceu.gtceu.api.recipe.GTRecipe,Boolean> cache=new IdentityHashMap<>();long paid=Long.MIN_VALUE,lastSend=Long.MIN_VALUE;
        long observedContinuous=Long.MIN_VALUE;int observedProgress=-1;Object pattern;boolean exact;
        Direction front,up;boolean flip;Placement pose;AABB box; final Set<UUID> watchers=new HashSet<>();
        Entry(WorkableMultiblockMachine m){machine=m;clock=Clock.idle(0);}
    }
    public record Remote(BlockPos controller,Placement placement,AABB bounds,Clock clock,boolean fx,boolean wafer,long seen){}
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
            if(!form){if(e.formed){publish(l,e,false);e.clock=Clock.idle(now);e.paid=Long.MIN_VALUE;e.formed=false;e.wafer=false;e.cache.clear();e.observedProgress=-1;e.observedContinuous=Long.MIN_VALUE;}continue;}
            Direction front=w.hasFrontFacing()?w.getFrontFacing():Direction.SOUTH, up=w.getUpwardsFacing();boolean flip=w.isFlipped();
            boolean changed=!e.formed || e.front!=front || e.up!=up || e.flip!=flip;
            if(changed){e.pose=Elp1Contacts.placement(w,front,up,flip);e.box=bounds(e.pose);e.front=front;e.up=up;e.flip=flip;}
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
            boolean wafer=driving && actual(e);
            changed|=e.wafer!=wafer;e.wafer=wafer;
            changed|=next!=e.clock || fx!=e.fx;
            e.clock=next;e.formed=true;e.fx=fx;
            if(changed || now-e.lastSend>=20 || now<e.lastSend){publish(l,e,true);e.lastSend=now;}
        }
    }
    private static void publish(ServerLevel l,Entry e,boolean show){
        int chunks=l.getServer().getPlayerList().getViewDistance();var b=e.box;if(b==null)return;
        var d=new Elp1Network.Image(l.dimension().location(),e.machine.getPos().immutable(),show,e.pose,e.clock,e.fx,e.wafer);
        var revoke=show?new Elp1Network.Image(d.dim(),d.ctrl(),false,null,null,false,false):d;
        for(var player:l.players()){
            var id=player.getUUID();boolean in=show && MachineViewRange.intersects(chunks,player.getX(),player.getZ(),b.minX,b.minZ,b.maxX,b.maxZ);
            if(in){Elp1Network.send(player,d);e.watchers.add(id);}
            else if(e.watchers.remove(id))Elp1Network.send(player,revoke);
        }
        e.watchers.removeIf(id->{var p=l.getServer().getPlayerList().getPlayer(id);return p==null || p.level()!=l;});
    }
    public static void receive(Level l,Elp1Network.Image d){
        if(l==null || !l.isClientSide || !l.dimension().location().equals(d.dim()))return;
        if(!d.show() || !enabled()){var m=CLIENT.get(l);if(m!=null)m.remove(d.ctrl());return;}
        CLIENT.computeIfAbsent(l,k->new HashMap<>()).put(d.ctrl(),new Remote(d.ctrl(),d.pose(),bounds(d.pose()),d.clock(),d.fx(),d.wafer(),l.getGameTime()));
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
    public static float x(Level l,BlockPos c,float partial){var s=clock(l,c);return s==null?-20:s.x(l.getGameTime(),partial);}
    public static float z(Level l,BlockPos c,float partial){var s=clock(l,c);return s==null?0:s.z(l.getGameTime(),partial);}
    public static boolean wafer(Level l,BlockPos c){if(l==null)return false;if(l.isClientSide){var m=CLIENT.get(l);var v=m==null?null:m.get(c);return v!=null&&v.wafer();}var m=SERVER.get(l);var v=m==null?null:m.get(c);return v!=null&&v.wafer;}
}