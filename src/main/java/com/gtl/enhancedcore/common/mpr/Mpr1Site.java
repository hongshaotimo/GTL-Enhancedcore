package com.gtl.enhancedcore.common.mpr;

import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine;
import com.gtl.enhancedcore.common.config.MachineOverrideConfig;
import com.gtl.enhancedcore.common.structure.DraconicModel.Placement;
import com.gtl.enhancedcore.common.structure.HollowStructureResources;
import com.gtl.enhancedcore.common.structure.MachineViewRange;
import com.gtl.enhancedcore.common.structure.Mpr1Contacts;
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
public final class Mpr1Site {
    public static final ResourceLocation ID=new ResourceLocation("gtceu","mega_presser");
    private static final Map<Level,Map<BlockPos,Entry>> SERVER=new IdentityHashMap<>();
    private static final Map<Level,Map<BlockPos,Remote>> CLIENT=new IdentityHashMap<>();
    private static final String GRID="/data/gtl_enhancedcore/structures/gtl/mega_presser.pattern.gz";
    private static final class Shape {
        static final boolean exact=verify();
        static boolean verify() {
            try (var raw=Mpr1Site.class.getResourceAsStream(HollowStructureResources.resolve(GRID,true))) {
                if(raw==null)return false;
                try (var in=new GZIPInputStream(raw)) {
                    var sha=MessageDigest.getInstance("SHA-256");byte[] b=new byte[8192];for(int n;(n=in.read(b))!=-1;)sha.update(b,0,n);
                    return HexFormat.of().formatHex(sha.digest()).equals("ceef71a1db7a6101dc796d4b3d933b0536db6b0080aa5b2e3db702bd6ce44e0f");
                }
            } catch(Exception e){return false;}
        }
    }
    public static boolean enabled(){return MachineOverrideConfig.current().replaceOriginalStructures() && Shape.exact;}
    public static boolean matches(MultiblockControllerMachine m) {
        if(m==null || !ID.equals(m.getDefinition().getId()) || !enabled())return false;
        var p=m.getPattern();
        if(p==null || p.aisleRepetitions.length!=75)return false;
        var a=(BlockPatternAccessor)(Object)p;
        int[] c=a.enhanced$getCenterOffset(); var cells=a.gtlEnhancedcore$getBlockMatches();
        return c.length>=3 && c[0]==74 && c[1]==5 && c[2]==74 && cells.length==75 && cells[0].length==93 && cells[0][0].length==149;
    }
    public static Placement placement(MultiblockControllerMachine m) {
        return Mpr1Contacts.placement(m,m.hasFrontFacing()?m.getFrontFacing():Direction.SOUTH,m.getUpwardsFacing(),m.isFlipped());
    }
    /** Corners are the real full structure including half-cell skin, not just the controller. */
    public static AABB bounds(Placement p) {
        var a=BlockPos.of(p.pos(-74,0,-40));var b=BlockPos.of(p.pos(74,92,34));
        return new AABB(Math.min(a.getX(),b.getX()),Math.min(a.getY(),b.getY()),Math.min(a.getZ(),b.getZ()),
                        Math.max(a.getX(),b.getX())+1.,Math.max(a.getY(),b.getY())+1.,Math.max(a.getZ(),b.getZ())+1.);
    }
    /** Playhead projected from server game time. State changes only at an edge, never at a recipe boundary. */
    private static final class Entry {
        final WorkableMultiblockMachine machine; Mpr1Clock clock; boolean formed,fx;long paid=Long.MIN_VALUE,lastSend=Long.MIN_VALUE;
        long observedContinuous=Long.MIN_VALUE;int observedProgress=-1;com.gregtechceu.gtceu.api.recipe.GTRecipe batch;boolean batchCopper; final IdentityHashMap<com.gregtechceu.gtceu.api.recipe.GTRecipe,Boolean> kinds=new IdentityHashMap<>();Object pattern;boolean exact;
        Direction front,up;boolean flip;Placement pose;AABB box; final Set<UUID> watchers=new HashSet<>();
        Entry(WorkableMultiblockMachine m){machine=m;clock=Mpr1Clock.idle(0);}
    }
    public record Remote(BlockPos controller,Placement placement,AABB bounds,Mpr1Clock clock,boolean fx,long seen){}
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
    private static boolean copper(com.gregtechceu.gtceu.api.recipe.GTRecipe r){
        if(r==null||r.recipeType!=com.gregtechceu.gtceu.common.data.GTRecipeTypes.BENDER_RECIPES)return false;
        var cap=com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability.CAP;
        boolean ingot=false,plate=false;
        for(var c:r.inputs.getOrDefault(cap,List.of()))if(c.content instanceof net.minecraft.world.item.crafting.Ingredient i)for(var st:i.getItems())if(st.is(net.minecraft.world.item.Items.COPPER_INGOT)){ingot=true;break;}
        for(var c:r.outputs.getOrDefault(cap,List.of())) if(c.content instanceof net.minecraft.world.item.crafting.Ingredient i)for(var st:i.getItems())if("gtceu:copper_plate".equals(net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(st.getItem()).toString())){plate=true;break;}
        return plate&&ingot;
    }
    private static boolean cached(Entry e,com.gregtechceu.gtceu.api.recipe.GTRecipe r){
        if(r==null)return false;if(r==e.batch)return e.batchCopper;Boolean v=e.kinds.get(r);if(v!=null)return v;
        boolean ok=copper(r)||nativeBatch(r);if(e.kinds.size()>=64)e.kinds.clear();e.kinds.put(r,ok);return ok;
    }
    public static void bound(WorkableMultiblockMachine w,com.gregtechceu.gtceu.api.recipe.GTRecipe batch,com.gtladd.gtladditions.common.data.ParallelData d){
        if(batch==null||d==null||!ID.equals(w.getDefinition().getId())||!(w.getLevel() instanceof ServerLevel l)||!l.getServer().isSameThread())return;
        var rows=d.getOriginRecipeList();var p=d.getParallels();if(rows==null||p==null||p.length!=rows.size())return;var map=SERVER.get(l);var e=map==null?null:map.get(w.getPos());
        if(e==null){track(w);map=SERVER.get(l);e=map==null?null:map.get(w.getPos());}if(e==null)return;
        boolean found=false,ok=true;for(int i=0;i<p.length;i++)if(p[i]>0){found=true;ok&=cached(e,rows.get(i));}e.batch=batch;e.batchCopper=found&&ok;
    }
    private static boolean actualCopper(Entry e){var l=e.machine.getRecipeLogic();if(l==null)return false;
        if(l instanceof com.gtladd.gtladditions.api.machine.logic.concurrent.IConcurrentRecipeLogic a&&a.isConcurrentEnabled()){
            var eng=a.getConcurrentEngine();if(eng!=null&&eng.isActive()){int left=eng.getActiveCount();boolean any=false;
                for(int j=0;left>0&&j<com.gtladd.gtladditions.api.machine.logic.concurrent.ConcurrentRecipeEngine.MAX_PROCESSES;j++){var p=eng.getProcess(j);if(p!=null){left--;any=true;if(!cached(e,p.getRecipe()))return false;}}if(any)return true;}}
        var r=l.getLastRecipe();if(r!=null&&r==e.batch)return e.batchCopper;if(r!=null&&r.recipeType==com.gregtechceu.gtceu.common.data.GTRecipeTypes.DUMMY_RECIPES)return e.machine.getRecipeType()==com.gregtechceu.gtceu.common.data.GTRecipeTypes.BENDER_RECIPES&&cached(e,r);var base=l.getLastOriginRecipe();return cached(e,base==null?r:base);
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
            if(!form){if(e.formed){publish(l,e,false);e.clock=Mpr1Clock.idle(now);e.paid=Long.MIN_VALUE;e.formed=false;e.observedProgress=-1;e.observedContinuous=Long.MIN_VALUE;e.batch=null;e.kinds.clear();}continue;}
            Direction front=w.hasFrontFacing()?w.getFrontFacing():Direction.SOUTH, up=w.getUpwardsFacing();boolean flip=w.isFlipped();
            boolean changed=!e.formed || e.front!=front || e.up!=up || e.flip!=flip;
            if(changed){e.pose=Mpr1Contacts.placement(w,front,up,flip);e.box=bounds(e.pose);e.front=front;e.up=up;e.flip=flip;}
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
            boolean copper=driving&&actualCopper(e);boolean cancel=logic==null||!logic.isWorkingEnabled()||logic.isWaiting();var next=e.clock.set(driving,copper,cancel,now);
            changed|=next!=e.clock || fx!=e.fx;
            e.clock=next;e.formed=true;e.fx=fx;
            if(changed || now-e.lastSend>=20 || now<e.lastSend){publish(l,e,true);e.lastSend=now;}
        }
    }
    private static void publish(ServerLevel l,Entry e,boolean show){
        int chunks=l.getServer().getPlayerList().getViewDistance();var b=e.box;if(b==null)return;
        var d=new Mpr1Network.Image(l.dimension().location(),e.machine.getPos().immutable(),show,e.pose,e.clock,e.fx);
        var revoke=show?new Mpr1Network.Image(d.dim(),d.ctrl(),false,null,null,false):d;
        for(var player:l.players()){
            var id=player.getUUID();boolean in=show && MachineViewRange.intersects(chunks,player.getX(),player.getZ(),b.minX,b.minZ,b.maxX,b.maxZ);
            if(in){Mpr1Network.send(player,d);e.watchers.add(id);}
            else if(e.watchers.remove(id))Mpr1Network.send(player,revoke);
        }
        e.watchers.removeIf(id->{var p=l.getServer().getPlayerList().getPlayer(id);return p==null || p.level()!=l;});
    }
    public static void receive(Level l,Mpr1Network.Image d){
        if(l==null || !l.isClientSide || !l.dimension().location().equals(d.dim()))return;
        if(!d.show() || !enabled()){var m=CLIENT.get(l);if(m!=null)m.remove(d.ctrl());return;}
        CLIENT.computeIfAbsent(l,k->new HashMap<>()).put(d.ctrl(),new Remote(d.ctrl(),d.pose(),bounds(d.pose()),d.clock(),d.fx(),l.getGameTime()));
    }
    public static Collection<Remote> images(Level l){var m=CLIENT.get(l);return m==null?Collections.emptyList():m.values();}
    public static boolean any(Level l){var m=CLIENT.get(l);return m!=null&&!m.isEmpty();}
    @SubscribeEvent public static void unload(LevelEvent.Unload e){if(e.getLevel() instanceof Level l){if(l.isClientSide)CLIENT.remove(l);else SERVER.remove(l);}}
    private static Mpr1Clock clock(Level l,BlockPos c){
        if(l==null)return null;
        if(l.isClientSide){var m=CLIENT.get(l);var s=m==null?null:m.get(c);return s==null?null:s.clock();}
        var m=SERVER.get(l);var s=m==null?null:m.get(c);return s==null?null:s.clock;
    }
    public static float frame(Level l,BlockPos c,float partial){var s=clock(l,c);return s==null?0:s.frame(l.getGameTime(),partial);}
    public static float ram(Level l,BlockPos c,float partial){var s=clock(l,c);return s==null?0:s.ram(l.getGameTime(),partial);}
    // Core fix1's native MultipleRecipesLogic has already consumed the accepted input rows
    // when it builds dummy/raw. Its audit data stays attached to this exact paid batch.
    private static boolean nativeBatch(com.gregtechceu.gtceu.api.recipe.GTRecipe r){
        if(r.recipeType!=com.gregtechceu.gtceu.common.data.GTRecipeTypes.DUMMY_RECIPES || r.data==null || r.data.getLong("gtlcore:actual_parallels")<=0)return false;
        var rows=r.data.getList("gtlcore_monitor_inputs",10);boolean copper=false;
        for(int j=0;j<rows.size();j++){var row=rows.getCompound(j);if(row.getBoolean("NonConsumed"))continue;
          if(row.getBoolean("Tick")||row.getLong("Amount")<=0)return false;
          var is=row.getList("Items",10);if(is.isEmpty())return false;
          for(int k=0;k<is.size();k++){if(!"minecraft:copper_ingot".equals(is.getCompound(k).getString("id")))return false;}copper=true;
        }
        if(!copper||!r.outputs.getOrDefault(com.gregtechceu.gtceu.api.capability.recipe.FluidRecipeCapability.CAP,List.of()).isEmpty())return false;
        var items=r.outputs.getOrDefault(com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability.CAP,List.of());if(items.isEmpty())return false;
        for(var c:items){if(!(c.content instanceof net.minecraft.world.item.crafting.Ingredient ing)||ing.getItems().length==0)return false;
          for(var st:ing.getItems())if(!"gtceu:copper_plate".equals(net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(st.getItem()).toString()))return false;}
        return true;
    }
}
