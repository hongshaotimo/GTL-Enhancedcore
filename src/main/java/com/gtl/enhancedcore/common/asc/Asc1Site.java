package com.gtl.enhancedcore.common.asc;

import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine;
import com.gtl.enhancedcore.common.config.MachineOverrideConfig;
import com.gtl.enhancedcore.common.structure.DraconicModel.Placement;
import com.gtl.enhancedcore.common.structure.HollowStructureResources;
import com.gtl.enhancedcore.common.structure.MachineViewRange;
import com.gtl.enhancedcore.common.structure.Asc1Contacts;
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
public final class Asc1Site {
    public static final ResourceLocation ID=new ResourceLocation("gtceu","advanced_sps_crafting");
    private static final Map<Level,Map<BlockPos,Entry>> SERVER=new IdentityHashMap<>();
    private static final Map<Level,Map<BlockPos,Remote>> CLIENT=new IdentityHashMap<>();
    private static final String GRID="/data/gtl_enhancedcore/structures/gtl/advanced_sps_crafting.pattern.gz";
    private static final class Shape {
        static final boolean exact=verify();
        static boolean verify() {
            try (var raw=Asc1Site.class.getResourceAsStream(HollowStructureResources.resolve(GRID,true))) {
                if(raw==null)return false;
                try (var in=new GZIPInputStream(raw)) {
                    var sha=MessageDigest.getInstance("SHA-256");byte[] b=new byte[8192];for(int n;(n=in.read(b))!=-1;)sha.update(b,0,n);
                    return HexFormat.of().formatHex(sha.digest()).equals("ddd815afc78bb9cf36d2919405546ff7ab06cb339a2b19f35dda410092a2baff");
                }
            } catch(Exception e){return false;}
        }
    }
    private static final ResourceLocation RECIPE=new ResourceLocation("kubejs","sps_crafting/photocoated_hassium_boule"), ALT=new ResourceLocation("kubejs","photocoated_hassium_boule");
    private static final ResourceLocation RAW=new ResourceLocation("gtceu","dummy/raw"), WORKPIECE=new ResourceLocation("kubejs","photocoated_hassium_boule");
    private record Proof(Object origin,boolean unique){}
    private static final Map<Level,Proof> PROOFS=new WeakHashMap<>();
    // Native ADD/classic aggregators discard the source ID. Resolve by a *registered unique actual product*,
    // never by inputs, generic "raw" names, machine status, display text or a stale previous workpiece.
    private static boolean emits(com.gregtechceu.gtceu.api.recipe.GTRecipe r){
        if(r==null)return false;
        var list=r.outputs.get(com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability.CAP);
        if(list==null)return false;
        for(var c:list){if(c.chance<=0 || !(c.content instanceof net.minecraft.world.item.crafting.Ingredient i))continue;
            var stacks=i.getItems();if(stacks.length==0)continue; boolean exact=true;
            for(var st:stacks)if(st.isEmpty()||!WORKPIECE.equals(net.minecraftforge.registries.ForgeRegistries.ITEMS.getKey(st.getItem()))){exact=false;break;}
            if(exact)return true;
        }return false;
    }
    static boolean representative(ServerLevel l,com.gregtechceu.gtceu.api.recipe.GTRecipe r){
        if(r==null)return false;if(RECIPE.equals(r.id)||ALT.equals(r.id))return true;
        if(!RAW.equals(r.id)||!emits(r))return false;
        var rm=l.getRecipeManager();var reference=rm.byKey(RECIPE).orElse(null);
        if(!(reference instanceof com.gregtechceu.gtceu.api.recipe.GTRecipe ref))return false;
        var old=PROOFS.get(l);if(old==null||old.origin()!=ref){
            boolean unique=emits(ref);
            if(unique)for(var other:rm.getAllRecipesFor(ref.recipeType))if(other!=ref && emits(other)){unique=false;break;}
            old=new Proof(ref,unique);PROOFS.put(l,old);
        }return old.unique;
    }
    public static boolean enabled(){return MachineOverrideConfig.current().replaceOriginalStructures() && Shape.exact;}
    public static boolean matches(MultiblockControllerMachine m) {
        if(m==null || !ID.equals(m.getDefinition().getId()) || !enabled())return false;
        var p=m.getPattern();
        if(p==null || p.aisleRepetitions.length!=99)return false;
        var a=(BlockPatternAccessor)(Object)p;
        int[] c=a.enhanced$getCenterOffset(); var cells=a.gtlEnhancedcore$getBlockMatches();
        return c.length>=3 && c[0]==43 && c[1]==6 && c[2]==96 && cells.length==99 && cells[0].length==87 && cells[0][0].length==87;
    }
    public static Placement placement(MultiblockControllerMachine m) {
        return Asc1Contacts.placement(m,m.hasFrontFacing()?m.getFrontFacing():Direction.SOUTH,m.getUpwardsFacing(),m.isFlipped());
    }
    /** Corners are the real full structure including half-cell skin, not just the controller. */
    public static AABB bounds(Placement p) {
        var a=BlockPos.of(p.pos(-43,0,-54));var b=BlockPos.of(p.pos(43,86,44));
        return new AABB(Math.min(a.getX(),b.getX()),Math.min(a.getY(),b.getY()),Math.min(a.getZ(),b.getZ()),
                        Math.max(a.getX(),b.getX())+1.,Math.max(a.getY(),b.getY())+1.,Math.max(a.getZ(),b.getZ())+1.);
    }
    /** Playhead projected from server game time. State changes only at an edge, never at a recipe boundary. */
    public record Clock(boolean drive,float start,long tick,float shift,float fromFrame){
        static Clock idle(long t){return new Clock(false,280,t,0,-1);}
        public float frame(long t,float partial){
            float f=start+(float)Math.max(0,(double)t-tick+partial);
            if(!drive)return Math.min(280,f);
            return f<220?f:60+(f-60)%160;
        }
        public float blend(long t,float partial){float u=clamp((float)((double)t-tick+partial)/6);return u*u*(3-2*u);}
        public float bias(long t,float partial){float f=frame(t,partial);if(drive||f<=260)return shift;float u=clamp((f-260)/20);return shift*(1-u*u*(3-2*u));}
        public float lift(long t,float partial){float b=blend(t,partial),dst=Asc1Motion.lift(frame(t,partial));return fromFrame>=0&&b<1?Asc1Motion.lift(fromFrame)*(1-b)+dst*b:dst;}
        public static float angle(float f){
            return Asc1Motion.degrees(f);
        }
        public Clock set(boolean run,long t) {
            if(drive==run)return this;
            float old=frame(t,0), fraction=old<60?clamp((old-20)/40):old<220?1:clamp((260-old)/40);
            float next=run?20+40*fraction:260-40*fraction;
            float s=((bias(t,0)+angle(old)-angle(next))%360+540)%360-180;
            return new Clock(run,next,t,s,old);
        }
        private static float clamp(float v){return Math.max(0,Math.min(1,v));}
    }
    private static final class Entry {
        final WorkableMultiblockMachine machine; Clock clock; boolean formed,fx,crystal;long paid=Long.MIN_VALUE,lastSend=Long.MIN_VALUE;
        long observedContinuous=Long.MIN_VALUE;int observedProgress=-1;Object pattern;boolean exact;
        Direction front,up;boolean flip;Placement pose;AABB box; final Set<UUID> watchers=new HashSet<>();
        Entry(WorkableMultiblockMachine m){machine=m;clock=Clock.idle(0);}
    }
    public record Remote(BlockPos controller,Placement placement,AABB bounds,Clock clock,boolean fx,boolean crystal,long seen){}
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
            if(!form){if(e.formed){publish(l,e,false);e.clock=Clock.idle(now);e.paid=Long.MIN_VALUE;e.formed=false;e.crystal=false;e.observedProgress=-1;e.observedContinuous=Long.MIN_VALUE;}continue;}
            Direction front=w.hasFrontFacing()?w.getFrontFacing():Direction.SOUTH, up=w.getUpwardsFacing();boolean flip=w.isFlipped();
            boolean changed=!e.formed || e.front!=front || e.up!=up || e.flip!=flip;
            if(changed){e.pose=Asc1Contacts.placement(w,front,up,flip);e.box=bounds(e.pose);e.front=front;e.up=up;e.flip=flip;}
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
            boolean crystal=e.crystal;
            if(driving){var logic2=w.getRecipeLogic(); var prev=logic2.getLastOriginRecipe();if(prev==null)prev=logic2.getLastRecipe();
                crystal=logic2.isWorking()&&!logic2.isWaiting()&&representative(l,prev);
                if(logic2 instanceof com.gtladd.gtladditions.api.machine.logic.MutableRecipesLogic<?> add && add.isMultipleRecipeMode()){
                    var eng=add.getConcurrentEngine(); if(eng!=null&&eng.isActive())crystal|=eng.isRecipeActive(RECIPE)||eng.isRecipeActive(ALT);
                }
            }else if(!next.drive()&&next.frame(now,0)>=260)crystal=false;
            changed|=next!=e.clock || fx!=e.fx || crystal!=e.crystal;
            e.crystal=crystal;
            e.clock=next;e.formed=true;e.fx=fx;
            if(changed || now-e.lastSend>=20 || now<e.lastSend){publish(l,e,true);e.lastSend=now;}
        }
    }
    private static void publish(ServerLevel l,Entry e,boolean show){
        int chunks=l.getServer().getPlayerList().getViewDistance();var b=e.box;if(b==null)return;
        var d=new Asc1Network.Image(l.dimension().location(),e.machine.getPos().immutable(),show,e.pose,e.clock,e.fx,e.crystal);
        var revoke=show?new Asc1Network.Image(d.dim(),d.ctrl(),false,null,null,false,false):d;
        for(var player:l.players()){
            var id=player.getUUID();boolean in=show && MachineViewRange.intersects(chunks,player.getX(),player.getZ(),b.minX,b.minZ,b.maxX,b.maxZ);
            if(in){Asc1Network.send(player,d);e.watchers.add(id);}
            else if(e.watchers.remove(id))Asc1Network.send(player,revoke);
        }
        e.watchers.removeIf(id->{var p=l.getServer().getPlayerList().getPlayer(id);return p==null || p.level()!=l;});
    }
    public static void receive(Level l,Asc1Network.Image d){
        if(l==null || !l.isClientSide || !l.dimension().location().equals(d.dim()))return;
        if(!d.show() || !enabled()){var m=CLIENT.get(l);if(m!=null)m.remove(d.ctrl());return;}
        CLIENT.computeIfAbsent(l,k->new HashMap<>()).put(d.ctrl(),new Remote(d.ctrl(),d.pose(),bounds(d.pose()),d.clock(),d.fx(),d.crystal(),l.getGameTime()));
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
    public static float lift(Level l,BlockPos c,float partial){var s=clock(l,c);if(s==null)return 54.5f;long t=l.getGameTime();return s.lift(t,partial);}
    public static float rotorOffset(Level l,BlockPos c,float partial){var s=clock(l,c);return s==null?0:s.bias(l.getGameTime(),partial);}
}
