package com.gtl.enhancedcore.common.avd;

import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine;
import com.gtl.enhancedcore.common.config.MachineOverrideConfig;
import com.gtl.enhancedcore.common.structure.DraconicModel.Placement;
import com.gtl.enhancedcore.common.structure.HollowStructureResources;
import com.gtl.enhancedcore.common.structure.MachineViewRange;
import com.gtl.enhancedcore.common.structure.Avd1Contacts;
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
public final class Avd1Site {
    public static final ResourceLocation ID=new ResourceLocation("gtceu","advanced_vacuum_drying_furnace");
    private static final Map<Level,Map<BlockPos,Entry>> SERVER=new IdentityHashMap<>();
    private static final Map<Level,Map<BlockPos,Remote>> CLIENT=new IdentityHashMap<>();
    private static final String GRID="/data/gtl_enhancedcore/structures/gtl/advanced_vacuum_drying_furnace.pattern.gz";
    private static final class Shape {
        static final boolean exact=verify();
        static boolean verify() {
            try (var raw=Avd1Site.class.getResourceAsStream(HollowStructureResources.resolve(GRID,true))) {
                if(raw==null)return false;
                try (var in=new GZIPInputStream(raw)) {
                    var sha=MessageDigest.getInstance("SHA-256");byte[] b=new byte[8192];for(int n;(n=in.read(b))!=-1;)sha.update(b,0,n);
                    return HexFormat.of().formatHex(sha.digest()).equals("52eeda3f36d30cc8752d49cb3354f1736606a3a400fc4e843f64bf0ad5aa7cbc");
                }
            } catch(Exception e){return false;}
        }
    }
    public static boolean enabled(){return MachineOverrideConfig.current().replaceOriginalStructures() && Shape.exact;}
    public static boolean matches(MultiblockControllerMachine m) {
        if(m==null || !ID.equals(m.getDefinition().getId()) || !enabled())return false;
        var p=m.getPattern();
        if(p==null || p.aisleRepetitions.length!=40)return false;
        var a=(BlockPatternAccessor)(Object)p;
        int[] c=a.enhanced$getCenterOffset(); var cells=a.gtlEnhancedcore$getBlockMatches();
        return c.length>=3 && c[0]==59 && c[1]==2 && c[2]==39 && cells.length==40 && cells[0].length==65 && cells[0][0].length==103;
    }
    public static Placement placement(MultiblockControllerMachine m) {
        return Avd1Contacts.placement(m,m.hasFrontFacing()?m.getFrontFacing():Direction.SOUTH,m.getUpwardsFacing(),m.isFlipped());
    }
    /** Corners are the real full structure including half-cell skin, not just the controller. */
    public static AABB bounds(Placement p) {
        var a=BlockPos.of(p.pos(-59,-23,-19));var b=BlockPos.of(p.pos(48,41,20));
        return new AABB(Math.min(a.getX(),b.getX()),Math.min(a.getY(),b.getY()),Math.min(a.getZ(),b.getZ()),
                        Math.max(a.getX(),b.getX())+1.,Math.max(a.getY(),b.getY())+1.,Math.max(a.getZ(),b.getZ())+1.);
    }
    /** Playhead projected from server game time. State changes only at an edge, never at a recipe boundary. */
    private static final class Entry {
        final WorkableMultiblockMachine machine; Avd1Clock clock; boolean formed,fx;long paid=Long.MIN_VALUE,lastSend=Long.MIN_VALUE;
        long observedContinuous=Long.MIN_VALUE;int observedProgress=-1;Object pattern,visualRecipe,visualTable;byte phaseHint=2;boolean exact;
        long handoffTick=Long.MIN_VALUE;
        Direction front,up;boolean flip;Placement pose;AABB box; final Set<UUID> watchers=new HashSet<>();
        Entry(WorkableMultiblockMachine m){machine=m;clock=Avd1Clock.idle(0);}
    }
    public record Remote(BlockPos controller,Placement placement,AABB bounds,Avd1Clock clock,boolean fx,long seen){}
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
        settleLights(e, l.getGameTime(), true);
        if(e.formed)publish(l,e,false);es.remove(m.getPos());if(es.isEmpty())SERVER.remove(l);
    }
    /**
     * AVD-1 has 1,469 vents and 224 coils. A paid batch followed by a single
     * idle tick is still driving the shutters. Keep its casing in step until
     * the next level tick. Disable, waiting and structural teardown are not
     * handoffs. No recipe or power transition is delayed.
     */
    public static boolean holdBatchLights(WorkableMultiblockMachine machine) {
        if (!ID.equals(machine.getDefinition().getId()) || !(machine.getLevel() instanceof ServerLevel level)
                || !level.getServer().isSameThread() || !machine.isFormed() || !enabled()) return false;
        var sites = SERVER.get(level);
        var site = sites == null ? null : sites.get(machine.getPos());
        if (site == null || site.machine != machine || !site.formed || !site.exact
                || site.pattern != machine.getPattern() || site.paid == Long.MIN_VALUE) return false;
        long now = level.getGameTime();
        if (now < site.paid || now - site.paid > 1 || !machine.getRecipeLogic().isWorkingEnabled()) return false;
        site.handoffTick = now;
        return true;
    }

    private static void settleLights(Entry site, long now, boolean leaving) {
        if (site.handoffTick == Long.MIN_VALUE) return;
        var machine = site.machine;
        var logic = machine.getRecipeLogic();
        boolean occupied = machine.isFormed() && !machine.getHolder().self().isRemoved();
        boolean resumed = logic != null && logic.isWorking();
        if (!leaving && occupied && !resumed && logic != null && logic.isWorkingEnabled()
                && !logic.isWaiting() && site.handoffTick == now) return;
        site.handoffTick = Long.MIN_VALUE;
        // On invalidation GTCEu already releases its own snapshot before clearing it.
        if (occupied && !resumed) machine.updateActiveBlocks(false);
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
            settleLights(e, now, false);
            if(w.getHolder().self().isRemoved()){if(e.formed)publish(l,e,false);it.remove();continue;}
            boolean form=w.isFormed() && MachineOverrideConfig.current().replaceOriginalStructures();
            if(form){var p=w.getPattern();if(p!=e.pattern){e.pattern=p;e.exact=matches(w);}form=e.exact;}
            if(!form){if(e.formed){publish(l,e,false);e.clock=Avd1Clock.idle(now);e.paid=Long.MIN_VALUE;e.formed=false;e.visualRecipe=null;e.visualTable=null;e.observedProgress=-1;e.observedContinuous=Long.MIN_VALUE;}continue;}
            Direction front=w.hasFrontFacing()?w.getFrontFacing():Direction.SOUTH, up=w.getUpwardsFacing();boolean flip=w.isFlipped();
            boolean changed=!e.formed || e.front!=front || e.up!=up || e.flip!=flip;
            if(changed){e.pose=Avd1Contacts.placement(w,front,up,flip);e.box=bounds(e.pose);e.front=front;e.up=up;e.flip=flip;}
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
            var type=w.getRecipeType();boolean dry=type.registryName.getPath().equals("dehydrator");
            if(type!=e.visualTable){e.visualTable=type;e.visualRecipe=null;e.phaseHint=(byte)(dry?3:2);}
            var rec=logic==null?null:logic.getLastRecipe();
            if(logic!=null && (rec==null || rec.recipeType!=type)){var origin=logic.getLastOriginRecipe();if(origin!=null&&origin.recipeType==type)rec=origin;else if(rec!=null&&rec.recipeType!=com.gregtechceu.gtceu.common.data.GTRecipeTypes.DUMMY_RECIPES)rec=null;}
            if(rec!=null&&e.visualRecipe!=rec){e.visualRecipe=rec;boolean representative=dry?rec.id.getPath().endsWith("zeolite_sieving_pellets_dust"):rec.id.getPath().endsWith("pyrope_front_pro");
                if(!representative){var cap=dry?(com.gregtechceu.gtceu.api.capability.recipe.RecipeCapability<?>)com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability.CAP:com.gregtechceu.gtceu.api.capability.recipe.FluidRecipeCapability.CAP;var consumed=rec.inputs.get(cap);if(consumed!=null)for(var v:consumed)if(v.chance>0){representative=true;break;}}
                e.phaseHint=(byte)((dry?1:0)|(representative?0:2));}
            // A null recipe during same-table handoff is not a mode switch and must not reset the playhead.
            byte cast=e.phaseHint;
            var next=e.clock.set(driving,cast,now);
            changed|=next!=e.clock || fx!=e.fx;
            e.clock=next;e.formed=true;e.fx=fx;
            if(changed || now-e.lastSend>=20 || now<e.lastSend){publish(l,e,true);e.lastSend=now;}
        }
    }
    private static void publish(ServerLevel l,Entry e,boolean show){
        int chunks=l.getServer().getPlayerList().getViewDistance();var b=e.box;if(b==null)return;
        var d=new Avd1Network.Image(l.dimension().location(),e.machine.getPos().immutable(),show,e.pose,e.clock,e.fx);
        var revoke=show?new Avd1Network.Image(d.dim(),d.ctrl(),false,null,null,false):d;
        for(var player:l.players()){
            var id=player.getUUID();boolean in=show && MachineViewRange.intersects(chunks,player.getX(),player.getZ(),b.minX,b.minZ,b.maxX,b.maxZ);
            if(in){Avd1Network.send(player,d);e.watchers.add(id);}
            else if(e.watchers.remove(id))Avd1Network.send(player,revoke);
        }
        e.watchers.removeIf(id->{var p=l.getServer().getPlayerList().getPlayer(id);return p==null || p.level()!=l;});
    }
    public static void receive(Level l,Avd1Network.Image d){
        if(l==null || !l.isClientSide || !l.dimension().location().equals(d.dim()))return;
        if(!d.show() || !enabled()){var m=CLIENT.get(l);if(m!=null)m.remove(d.ctrl());return;}
        CLIENT.computeIfAbsent(l,k->new HashMap<>()).put(d.ctrl(),new Remote(d.ctrl(),d.pose(),bounds(d.pose()),d.clock(),d.fx(),l.getGameTime()));
    }
    public static Collection<Remote> images(Level l){var m=CLIENT.get(l);return m==null?Collections.emptyList():m.values();}
    public static boolean any(Level l){var m=CLIENT.get(l);return m!=null&&!m.isEmpty();}
    @SubscribeEvent public static void unload(LevelEvent.Unload e){if(e.getLevel() instanceof Level l){if(l.isClientSide)CLIENT.remove(l);else SERVER.remove(l);}}
    private static Avd1Clock clock(Level l,BlockPos c){
        if(l==null)return null;
        if(l.isClientSide){var m=CLIENT.get(l);var s=m==null?null:m.get(c);return s==null?null:s.clock();}
        var m=SERVER.get(l);var s=m==null?null:m.get(c);return s==null?null:s.clock;
    }
    public static float frame(Level l,BlockPos c,float partial){var s=clock(l,c);return s==null?0:s.frame(l.getGameTime(),partial);}
    public static float shutter(Level l,BlockPos c,float partial){var s=clock(l,c);return s==null?0:s.angle(l.getGameTime(),partial);}
}
