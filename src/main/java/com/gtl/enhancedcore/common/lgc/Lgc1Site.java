package com.gtl.enhancedcore.common.lgc;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine;
import com.gtl.enhancedcore.common.config.MachineOverrideConfig;
import com.gtl.enhancedcore.common.structure.DraconicModel.Placement;
import com.gtl.enhancedcore.common.structure.HollowStructureResources;
import com.gtl.enhancedcore.common.structure.MachineViewRange;
import com.gtl.enhancedcore.common.structure.Lgc1Contacts;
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
public final class Lgc1Site {
    public static final ResourceLocation ID=new ResourceLocation("gtceu","large_gas_collector");
    private static final Map<Level,Map<BlockPos,Entry>> SERVER=new IdentityHashMap<>();
    private static final Map<Level,Map<BlockPos,Remote>> CLIENT=new IdentityHashMap<>();
    private static final String GRID="/data/gtl_enhancedcore/structures/gtl/large_gas_collector.pattern.gz";
    private static final class Shape {
        static final boolean exact=verify();
        static boolean verify() {
            for(String suffix:new String[]{".bin.gz",".field.gz",".timeline.json"})if(Lgc1Site.class.getResource("/assets/gtl_enhancedcore/models/formed/large_gas_collector"+suffix)==null)return false;
            if(Lgc1Site.class.getResource("/data/gtl_enhancedcore/collision/lgc1.contact.gz")==null)return false;
            try (var raw=Lgc1Site.class.getResourceAsStream(HollowStructureResources.resolve(GRID,true))) {
                if(raw==null)return false;
                try (var in=new GZIPInputStream(raw)) {
                    var sha=MessageDigest.getInstance("SHA-256");byte[] b=new byte[8192];for(int n;(n=in.read(b))!=-1;)sha.update(b,0,n);
                    return HexFormat.of().formatHex(sha.digest()).equals("50cf2561429b1f97374aeac099167cae4a02f583d9606c04c06f2c178c44dbd9");
                }
            } catch(Exception e){return false;}
        }
    }
    public static boolean enabled(){return MachineOverrideConfig.current().replaceOriginalStructures() && Shape.exact;}
    public static boolean matches(MultiblockControllerMachine m) {
        if(m==null || !ID.equals(m.getDefinition().getId()) || !enabled())return false;
        var p=m.getPattern();
        if(p==null || p.aisleRepetitions.length!=13)return false;
        var a=(BlockPatternAccessor)(Object)p;
        int[] c=a.enhanced$getCenterOffset(); var cells=a.gtlEnhancedcore$getBlockMatches();
        return c.length>=3 && c[0]==11 && c[1]==2 && c[2]==12 && cells.length==13 && cells[0].length==14 && cells[0][0].length==23;
    }
    public static Placement placement(MultiblockControllerMachine m) {
        return Lgc1Contacts.placement(m,m.hasFrontFacing()?m.getFrontFacing():Direction.SOUTH,m.getUpwardsFacing(),m.isFlipped());
    }
    /** Corners are the real full structure including half-cell skin, not just the controller. */
    public static AABB bounds(Placement p) {
        var a=BlockPos.of(p.pos(-12,-1,-7));var b=BlockPos.of(p.pos(12,14,7));
        return new AABB(Math.min(a.getX(),b.getX()),Math.min(a.getY(),b.getY()),Math.min(a.getZ(),b.getZ()),
                        Math.max(a.getX(),b.getX())+1.,Math.max(a.getY(),b.getY())+1.,Math.max(a.getZ(),b.getZ())+1.);
    }
    /** Playhead projected from server game time. State changes only at an edge, never at a recipe boundary. */
    private static final class Entry {
        final WorkableMultiblockMachine machine; Lgc1Clock clock; boolean formed,fx;long paid=Long.MIN_VALUE,lastSend=Long.MIN_VALUE;
        com.gregtechceu.gtceu.api.recipe.GTRecipe batch;int batchMode=-1;long observedContinuous=Long.MIN_VALUE;int observedProgress=-1;Object pattern;boolean exact;
        Direction front,up;boolean flip;Placement pose;AABB box; final Set<UUID> watchers=new HashSet<>();
        Entry(WorkableMultiblockMachine m){machine=m;clock=Lgc1Clock.idle(0);}
    }
    public record Remote(BlockPos controller,Placement placement,AABB bounds,Lgc1Clock clock,boolean fx,long seen){}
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
    private static final List<String> FLUIDS=List.of("air","nether_air","ender_air","liquid_air","liquid_nether_air","liquid_ender_air");
    static int route(com.gregtechceu.gtceu.api.recipe.GTRecipe r){
      if(r==null)return -1;int found=-1;
      for(var c:r.getOutputContents(com.gregtechceu.gtceu.common.data.GTRecipeCapabilities.FLUID)){
        var ing=(com.gregtechceu.gtceu.api.recipe.ingredient.FluidIngredient)c.content;
        for(var f:ing.getStacks()){var id=net.minecraftforge.registries.ForgeRegistries.FLUIDS.getKey(f.getFluid());int k=id==null||!id.getNamespace().equals("gtceu")?-1:FLUIDS.indexOf(id.getPath())+1;
          if(k<=0||found>0&&found!=k)return -1;found=k;}
      }return found;
    }
    public static void bound(WorkableMultiblockMachine w,com.gregtechceu.gtceu.api.recipe.GTRecipe r,com.gtladd.gtladditions.common.data.ParallelData data){
      if(!ID.equals(w.getDefinition().getId())||r==null||data==null||!(w.getLevel() instanceof ServerLevel l)||!l.getServer().isSameThread())return;
      var rows=data.getOriginRecipeList();var p=data.getParallels();if(rows==null||p==null||rows.size()!=p.length)return;
      track(w);var es=SERVER.get(l);if(es==null)return;var e=es.get(w.getPos());if(e==null)return;
      int mode=-1;for(int i=0;i<p.length;i++)if(p[i]>0){int k=route(rows.get(i));if(k<0||(mode>=0&&mode!=k)){mode=-1;break;}mode=k;}
      e.batch=r;e.batchMode=mode;}
    static int actual(Entry e){var l=e.machine.getRecipeLogic();if(l==null)return -1;
      if(l instanceof com.gtladd.gtladditions.api.machine.logic.concurrent.IConcurrentRecipeLogic a&&a.isConcurrentEnabled()){
        var eng=a.getConcurrentEngine();if(eng!=null&&eng.isActive()){
          int left=eng.getActiveCount(),mode=-1;for(int i=0;left>0&&i<com.gtladd.gtladditions.api.machine.logic.concurrent.ConcurrentRecipeEngine.MAX_PROCESSES;i++){
            var p=eng.getProcess(i);if(p!=null){left--;var r=p.getRecipe();int k=r==e.batch?e.batchMode:route(r);if(k<0||mode>=0&&k!=mode)return -1;mode=k;}}return mode;}}
      var r=l.getLastRecipe();if(r==null)return -1;if(r==e.batch)return e.batchMode;
      return route(r);}
    @SubscribeEvent public static void end(TickEvent.LevelTickEvent ev){
        if(ev.phase!=TickEvent.Phase.END)return;
        if(!(ev.level instanceof ServerLevel l)){
            var s=CLIENT.get(ev.level);if(s!=null){long now=ev.level.getGameTime(); s.values().removeIf(e->now-e.seen()>120);}return;
        }
        var map=SERVER.get(l);if(map==null)return;long now=l.getGameTime();
        for(var it=map.values().iterator();it.hasNext();){var e=it.next();var w=e.machine;
            if(w.getHolder().self().isRemoved()){if(e.formed)publish(l,e,false);it.remove();continue;}
            boolean form=w.isFormed() && enabled();
            if(form){var p=w.getPattern();if(p!=e.pattern){e.pattern=p;e.exact=matches(w);}form=e.exact;}
            if(!form){if(e.formed){publish(l,e,false);e.clock=Lgc1Clock.idle(now);e.paid=Long.MIN_VALUE;e.formed=false;e.observedProgress=-1;e.observedContinuous=Long.MIN_VALUE;}continue;}
            Direction front=w.hasFrontFacing()?w.getFrontFacing():Direction.SOUTH, up=w.getUpwardsFacing();boolean flip=w.isFlipped();
            boolean changed=!e.formed || e.front!=front || e.up!=up || e.flip!=flip;
            if(changed){e.pose=Lgc1Contacts.placement(w,front,up,flip);e.box=bounds(e.pose);e.front=front;e.up=up;e.flip=flip;}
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
                && now>=e.paid && (now-e.paid<=8);
            byte cast=driving?(byte)actual(e):e.clock.mode();
            var next=e.clock.set(driving,cast,now);
            changed|=next!=e.clock || fx!=e.fx;
            e.clock=next;e.formed=true;e.fx=fx;
            if(changed || now-e.lastSend>=20 || now<e.lastSend){publish(l,e,true);e.lastSend=now;}
        }
    }
    private static void publish(ServerLevel l,Entry e,boolean show){
        int chunks=l.getServer().getPlayerList().getViewDistance();var b=e.box;if(b==null)return;
        var d=new Lgc1Network.Image(l.dimension().location(),e.machine.getPos().immutable(),show,e.pose,e.clock,e.fx);
        var revoke=show?new Lgc1Network.Image(d.dim(),d.ctrl(),false,null,null,false):d;
        for(var player:l.players()){
            var id=player.getUUID();boolean in=show && MachineViewRange.intersects(chunks,player.getX(),player.getZ(),b.minX,b.minZ,b.maxX,b.maxZ);
            if(in){Lgc1Network.send(player,d);e.watchers.add(id);}
            else if(e.watchers.remove(id))Lgc1Network.send(player,revoke);
        }
        e.watchers.removeIf(id->{var p=l.getServer().getPlayerList().getPlayer(id);return p==null || p.level()!=l;});
    }
    public static void receive(Level l,Lgc1Network.Image d){
        if(l==null || !l.isClientSide || !l.dimension().location().equals(d.dim()))return;
        if(!d.show() || !enabled()){var m=CLIENT.get(l);if(m!=null)m.remove(d.ctrl());return;}
        CLIENT.computeIfAbsent(l,k->new HashMap<>()).put(d.ctrl(),new Remote(d.ctrl(),d.pose(),bounds(d.pose()),d.clock(),d.fx(),l.getGameTime()));
    }
    public static Collection<Remote> images(Level l){var m=CLIENT.get(l);return m==null?Collections.emptyList():m.values();}
    public static boolean any(Level l){var m=CLIENT.get(l);return m!=null&&!m.isEmpty();}
    @SubscribeEvent public static void unload(LevelEvent.Unload e){if(e.getLevel() instanceof Level l){if(l.isClientSide)CLIENT.remove(l);else SERVER.remove(l);}}
    private static Lgc1Clock clock(Level l,BlockPos c){
        if(l==null)return null;
        if(l.isClientSide){var m=CLIENT.get(l);var s=m==null?null:m.get(c);return s==null?null:s.clock();}
        var m=SERVER.get(l);var s=m==null?null:m.get(c);return s==null?null:s.clock;
    }
    public static float frame(Level l,BlockPos c,float partial){var s=clock(l,c);return s==null?0:s.frame(l.getGameTime(),partial);}
    public static Lgc1Clock localClock(Level l,BlockPos p){var c=clock(l,p);return c==null?Lgc1Clock.idle(0):c;}
    public static float shutter(Level l,BlockPos c,float partial){var s=clock(l,c);return s==null?0:s.frame(l.getGameTime(),partial);}
}