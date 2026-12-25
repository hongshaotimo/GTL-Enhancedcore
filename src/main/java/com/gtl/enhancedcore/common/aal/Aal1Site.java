package com.gtl.enhancedcore.common.aal;

import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine;
import com.gtl.enhancedcore.common.config.MachineOverrideConfig;
import com.gtl.enhancedcore.common.structure.DraconicModel.Placement;
import com.gtl.enhancedcore.common.structure.HollowStructureResources;
import com.gtl.enhancedcore.common.structure.MachineViewRange;
import com.gtl.enhancedcore.common.structure.Aal1Contacts;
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
public final class Aal1Site {
    public static final ResourceLocation ID=new ResourceLocation("gtceu","advanced_assembly_line");
    private static final Map<Level,Map<BlockPos,Entry>> SERVER=new IdentityHashMap<>();
    private static final Map<Level,Map<BlockPos,Remote>> CLIENT=new IdentityHashMap<>();
    public static boolean enabled(){return MachineOverrideConfig.current().replaceOriginalStructures();}
    public static boolean matches(MultiblockControllerMachine m){
     if(m==null||!ID.equals(m.getDefinition().getId())||!enabled())return false;
     var p=m.getPattern();if(p==null||p.aisleRepetitions.length!=105)return false;
     var a=(BlockPatternAccessor)(Object)p;int[] c=a.enhanced$getCenterOffset();
     return c.length>=3&&c[0]==40&&c[1]==3&&c[2]==35&&Arrays.equals(p.aisleRepetitions[52],new int[]{7,63});}
    public static int inputs(MultiblockControllerMachine w){
     if(!w.isFormed())return 0;var ctx=w.getMultiblockState().getMatchContext();int[] runs=ctx.get("gtlcore:matched_repetitions");
     if(runs!=null&&runs.length==105&&runs[52]>=7&&runs[52]<=63)return runs[52]+1;
     Object v=ctx.get("UnitValue");if(v instanceof org.gtlcore.gtlcore.api.pattern.util.IValueContainer cv && cv.getValue() instanceof Integer i && i>=9&&i<=65)return i-1;
     var axes=placement(w);var l=w.getLevel();if(l==null)return 0;
     for(var b:w.getPartPositions()){var rel=b.subtract(axes.origin());long k=BlockPos.asLong((rel.getX()*axes.x().getX()+rel.getY()*axes.x().getY()+rel.getZ()*axes.x().getZ()),(rel.getX()*axes.y().getX()+rel.getY()*axes.y().getY()+rel.getZ()*axes.y().getZ()),(rel.getX()*axes.z().getX()+rel.getY()*axes.z().getY()+rel.getZ()*axes.z().getZ()));int x=BlockPos.getX(k);if(x>=59&&x<=115&&BlockPos.getY(k)==3&&BlockPos.getZ(k)==15){var bp=b;if(l.hasChunkAt(bp)&&com.gregtechceu.gtceu.api.machine.multiblock.PartAbility.EXPORT_ITEMS.isApplicable(l.getBlockState(bp).getBlock()))return x-51;}}return 0;
    }
    public static Placement placement(MultiblockControllerMachine m) {
        return Aal1Contacts.placement(m,m.hasFrontFacing()?m.getFrontFacing():Direction.SOUTH,m.getUpwardsFacing(),m.isFlipped());
    }
    /** Corners are the real full structure including half-cell skin, not just the controller. */
    public static AABB bounds(Placement p) {
        var a=BlockPos.of(p.pos(-1,-1,-23));var b=BlockPos.of(p.pos(167,46,19));
        return new AABB(Math.min(a.getX(),b.getX()),Math.min(a.getY(),b.getY()),Math.min(a.getZ(),b.getZ()),
                        Math.max(a.getX(),b.getX())+1.,Math.max(a.getY(),b.getY())+1.,Math.max(a.getZ(),b.getZ())+1.);
    }
    /** Playhead projected from server game time. State changes only at an edge, never at a recipe boundary. */
    private static final class Entry {
        final WorkableMultiblockMachine machine; Aal1Clock clock; boolean formed,fx;long paid=Long.MIN_VALUE,lastSend=Long.MIN_VALUE;
        long orderTick=Long.MIN_VALUE;int orderModes;long observedContinuous=Long.MIN_VALUE;int observedProgress=-1;Object pattern;boolean exact;
        Direction front,up;boolean flip;Placement pose;AABB box; final Set<UUID> watchers=new HashSet<>();
        Entry(WorkableMultiblockMachine m){machine=m;clock=Aal1Clock.idle(0);}
    }
    public record Remote(BlockPos controller,Placement placement,AABB bounds,Aal1Clock clock,boolean fx,long seen){}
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
            if(!form){if(e.formed){publish(l,e,false);e.clock=Aal1Clock.idle(now);e.paid=Long.MIN_VALUE;e.formed=false;e.observedProgress=-1;e.observedContinuous=Long.MIN_VALUE;}continue;}
            Direction front=w.hasFrontFacing()?w.getFrontFacing():Direction.SOUTH, up=w.getUpwardsFacing();boolean flip=w.isFlipped();
            boolean changed=!e.formed || e.front!=front || e.up!=up || e.flip!=flip;
            if(changed){e.pose=Aal1Contacts.placement(w,front,up,flip);e.box=bounds(e.pose);e.front=front;e.up=up;e.flip=flip;}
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
            byte cast=(byte)inputs(w);if(cast<8)continue;
            var next=e.clock.set(driving,cast,now);
            changed|=next!=e.clock || fx!=e.fx;
            e.clock=next;e.formed=true;e.fx=fx;
            if(changed || now-e.lastSend>=20 || now<e.lastSend){publish(l,e,true);e.lastSend=now;}
        }
    }
    private static void publish(ServerLevel l,Entry e,boolean show){
        int chunks=l.getServer().getPlayerList().getViewDistance();var b=e.box;if(b==null)return;
        var d=new Aal1Network.Image(l.dimension().location(),e.machine.getPos().immutable(),show,e.pose,e.clock,e.fx);
        var revoke=show?new Aal1Network.Image(d.dim(),d.ctrl(),false,null,null,false):d;
        for(var player:l.players()){
            var id=player.getUUID();boolean in=show && MachineViewRange.intersects(chunks,player.getX(),player.getZ(),b.minX,b.minZ,b.maxX,b.maxZ);
            if(in){Aal1Network.send(player,d);e.watchers.add(id);}
            else if(e.watchers.remove(id))Aal1Network.send(player,revoke);
        }
        e.watchers.removeIf(id->{var p=l.getServer().getPlayerList().getPlayer(id);return p==null || p.level()!=l;});
    }
    public static void receive(Level l,Aal1Network.Image d){
        if(l==null || !l.isClientSide || !l.dimension().location().equals(d.dim()))return;
        if(!d.show() || !enabled()){var m=CLIENT.get(l);if(m!=null)m.remove(d.ctrl());return;}
        CLIENT.computeIfAbsent(l,k->new HashMap<>()).put(d.ctrl(),new Remote(d.ctrl(),d.pose(),bounds(d.pose()),d.clock(),d.fx(),l.getGameTime()));
    }
    public static Collection<Remote> images(Level l){var m=CLIENT.get(l);return m==null?Collections.emptyList():m.values();}
    public static boolean any(Level l){var m=CLIENT.get(l);return m!=null&&!m.isEmpty();}
    @SubscribeEvent public static void unload(LevelEvent.Unload e){if(e.getLevel() instanceof Level l){if(l.isClientSide)CLIENT.remove(l);else SERVER.remove(l);}}
    private static Aal1Clock clock(Level l,BlockPos c){
        if(l==null)return null;
        if(l.isClientSide){var m=CLIENT.get(l);var s=m==null?null:m.get(c);return s==null?null:s.clock();}
        var m=SERVER.get(l);var s=m==null?null:m.get(c);return s==null?null:s.clock;
    }
    public static float frame(Level l,BlockPos c,float partial){var s=clock(l,c);return s==null?0:s.frame(l.getGameTime(),partial);}
    public static Aal1Clock playhead(Level l,BlockPos c){var h=clock(l,c);return h!=null?h:Aal1Clock.idle(0);}
}
