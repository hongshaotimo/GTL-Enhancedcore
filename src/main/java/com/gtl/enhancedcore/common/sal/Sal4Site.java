package com.gtl.enhancedcore.common.sal;

import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine;
import com.gtl.enhancedcore.common.config.MachineOverrideConfig;
import com.gtl.enhancedcore.common.structure.DraconicModel.Placement;
import com.gtl.enhancedcore.common.structure.HollowStructureResources;
import com.gtl.enhancedcore.common.structure.MachineViewRange;
import com.gtl.enhancedcore.common.structure.Sal4Contacts;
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
public final class Sal4Site {
    public static final ResourceLocation ID=new ResourceLocation("gtceu","suprachronal_assembly_line");
    private static final Map<Level,Map<BlockPos,Entry>> SERVER=new IdentityHashMap<>();
    private static final Map<Level,Map<BlockPos,Remote>> CLIENT=new IdentityHashMap<>();
    private static final String GRID="/data/gtl_enhancedcore/structures/gtl/suprachronal_assembly_line.pattern.gz";
    private static final class Shape {
        static final boolean exact=verify();
        static boolean verify() {
            try (var raw=Sal4Site.class.getResourceAsStream(HollowStructureResources.resolve(GRID,true))) {
                if(raw==null)return false;
                try (var in=new GZIPInputStream(raw)) {
                    var sha=MessageDigest.getInstance("SHA-256");byte[] b=new byte[8192];for(int n;(n=in.read(b))!=-1;)sha.update(b,0,n);
                    return HexFormat.of().formatHex(sha.digest()).equals("5895fa2c451973e92338382fb1cfd0fb491b8e51f08997cf9543a8ae8e70bc50");
                }
            } catch(Exception e){return false;}
        }
    }
    public static boolean enabled(){return MachineOverrideConfig.current().replaceOriginalStructures() && Shape.exact;}
    public static boolean matches(MultiblockControllerMachine m) {
        if(m==null || !ID.equals(m.getDefinition().getId()) || !enabled())return false;
        var p=m.getPattern();
        if(p==null || p.aisleRepetitions.length!=157)return false;
        var a=(BlockPatternAccessor)(Object)p;
        int[] c=a.enhanced$getCenterOffset(); var cells=a.gtlEnhancedcore$getBlockMatches();
        return c.length>=3 && c[0]==35 && c[1]==35 && c[2]==156 && cells.length==157 && cells[0].length==71 && cells[0][0].length==71;
    }
    public static Placement placement(MultiblockControllerMachine m) {
        return Sal4Contacts.placement(m,m.hasFrontFacing()?m.getFrontFacing():Direction.SOUTH,m.getUpwardsFacing(),m.isFlipped());
    }
    /** Corners are the real full structure including half-cell skin, not just the controller. */
    public static AABB bounds(Placement p) {
        var a=BlockPos.of(p.pos(-36,-36,-157));var b=BlockPos.of(p.pos(36,36,8));
        return new AABB(Math.min(a.getX(),b.getX()),Math.min(a.getY(),b.getY()),Math.min(a.getZ(),b.getZ()),
                        Math.max(a.getX(),b.getX())+1.,Math.max(a.getY(),b.getY())+1.,Math.max(a.getZ(),b.getZ())+1.);
    }

    public record Slot(int type,Sal4Clock clock){public static final Slot EMPTY=new Slot(0,Sal4Clock.idle());}
    public record State(Sal4Clock host,Slot left,Slot right){public static State idle(){return new State(Sal4Clock.idle(),Slot.EMPTY,Slot.EMPTY);}}
    private static final class Gauge{
        long paid=Long.MIN_VALUE,continuous=-1;int progress=-1;Sal4Clock clock=Sal4Clock.idle();
        boolean step(WorkableMultiblockMachine w,long now){
            var logic=w.getRecipeLogic();if(logic==null)return false;
            long n=logic.getTotalContinuousRunningTime();int p=logic.getProgress();boolean on=logic.isWorkingEnabled()&&!logic.isWaiting();
            if(on&&logic.isWorking()&&logic.getLastRecipe()!=null&&progress>=0&&(p!=progress||n>continuous))paid=now;
            continuous=n;progress=p;var signal=PAID.get(w);if(signal!=null&&signal>paid)paid=signal;
            var next=clock.set(on&&paid!=Long.MIN_VALUE&&now>=paid&&now-paid<=2,now,ID.equals(w.getDefinition().getId()));boolean changed=next!=clock;clock=next;return changed;
        }
    }
    private static final Map<MetaMachine,Long> PAID=new WeakHashMap<>();
    public static int type(MetaMachine m){String id=m==null?"":m.getDefinition().getId().toString();return switch(id){
       case "gtceu:suprachronal_assembly_line_module"->1;case "gtladditions:suprachronal_assembly_resonatic_circuit_assembly_module"->2;default->0;};}
    private static final class Entry{
       final WorkableMultiblockMachine machine;Gauge host=new Gauge();Gauge[] mods={new Gauge(),new Gauge()};WorkableMultiblockMachine[] slots=new WorkableMultiblockMachine[2];
       long lastSend=Long.MIN_VALUE;boolean formed,exact,fx,flip;Object pattern;Direction front,up;Placement pose;AABB box;final Set<UUID> watchers=new HashSet<>();
       Entry(WorkableMultiblockMachine m){machine=m;}
       State state(){return new State(host.clock,new Slot(type(slots[0]),mods[0].clock),new Slot(type(slots[1]),mods[1].clock));}
    }
    public record Remote(BlockPos controller,Placement placement,AABB bounds,State state,boolean fx,long seen){}
    /** Do not scan or load a module from arbitrary nearby chunks. Iterate the native list and insist on reciprocal binding. */
    private static WorkableMultiblockMachine connected(WorkableMultiblockMachine controller,Placement p,int side){
        if(!(controller instanceof org.gtlcore.gtlcore.common.machine.multiblock.electric.SuprachronalAssemblyLineMachine h))return null;
        long at=p.pos(side*3,0,0);
        for(var mod:h.getModuleSet())if(mod instanceof WorkableMultiblockMachine w&&w.isFormed()&&mod.getHost()==h&&w.getLevel()==h.getLevel()&&w.getPos().asLong()==at&&type(w)!=0&&!w.getHolder().self().isRemoved())return w;
        return null;
    }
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
        if(!(m instanceof WorkableMultiblockMachine w)||!(w.getLevel() instanceof ServerLevel l)||!w.isFormed()||(!ID.equals(w.getDefinition().getId())&&type(w)==0))return;
        PAID.put(m,l.getGameTime());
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

            if(!form){if(e.formed){publish(l,e,false);e.formed=false;e.host=new Gauge();Arrays.fill(e.slots,null);e.mods=new Gauge[]{new Gauge(),new Gauge()};}continue;}
            Direction front=w.hasFrontFacing()?w.getFrontFacing():Direction.SOUTH,up=w.getUpwardsFacing(); boolean flip=w.isFlipped();
            boolean changed=!e.formed||front!=e.front||up!=e.up||flip!=e.flip;
            if(changed){e.pose=Sal4Contacts.placement(w,front,up,flip);e.box=bounds(e.pose);e.front=front;e.up=up;e.flip=flip;}
            boolean fx=!IGTLRenderDisabled.isRenderDisabled(w); changed|=fx!=e.fx||!e.formed;e.fx=fx;e.formed=true;changed|=e.host.step(w,now);
            for(int i=0;i<2;i++){var mod=connected(w,e.pose,i==0?-1:1);if(mod!=e.slots[i]){e.slots[i]=mod;e.mods[i]=new Gauge();changed=true;}
                if(mod!=null)changed|=e.mods[i].step(mod,now);}
            if(changed||now-e.lastSend>=20||now<e.lastSend){publish(l,e,true);e.lastSend=now;}
        }
    }
    private static void publish(ServerLevel l,Entry e,boolean show){
        int chunks=l.getServer().getPlayerList().getViewDistance();var b=e.box;if(b==null)return;
        var d=new Sal4Network.Image(l.dimension().location(),e.machine.getPos().immutable(),show,e.pose,e.state(),e.fx);
        var revoke=show?new Sal4Network.Image(d.dim(),d.ctrl(),false,null,null,false):d;
        for(var player:l.players()){
            var id=player.getUUID();boolean in=show && MachineViewRange.intersects(chunks,player.getX(),player.getZ(),b.minX,b.minZ,b.maxX,b.maxZ);
            if(in){Sal4Network.send(player,d);e.watchers.add(id);}
            else if(e.watchers.remove(id))Sal4Network.send(player,revoke);
        }
        e.watchers.removeIf(id->{var p=l.getServer().getPlayerList().getPlayer(id);return p==null || p.level()!=l;});
    }
    public static void receive(Level l,Sal4Network.Image d){
        if(l==null || !l.isClientSide || !l.dimension().location().equals(d.dim()))return;
        if(!d.show() || !enabled()){var m=CLIENT.get(l);if(m!=null)m.remove(d.ctrl());return;}
        CLIENT.computeIfAbsent(l,k->new HashMap<>()).put(d.ctrl(),new Remote(d.ctrl(),d.pose(),bounds(d.pose()),d.state(),d.fx(),l.getGameTime()));
    }
    public static Collection<Remote> images(Level l){var m=CLIENT.get(l);return m==null?Collections.emptyList():m.values();}
    public static boolean any(Level l){var m=CLIENT.get(l);return m!=null&&!m.isEmpty();}
    @SubscribeEvent public static void unload(LevelEvent.Unload e){if(e.getLevel() instanceof Level l){if(l.isClientSide)CLIENT.remove(l);else SERVER.remove(l);}}

    public static State state(Level l,BlockPos c){if(l==null)return State.idle();
        if(l.isClientSide){var map=CLIENT.get(l);var r=map==null?null:map.get(c);return r==null?State.idle():r.state();}
        var map=SERVER.get(l);var r=map==null?null:map.get(c);return r==null?State.idle():r.state();}
    public static State preview(MultiblockControllerMachine m,Placement p){if(!(m instanceof WorkableMultiblockMachine w))return State.idle();
        var slots=new Slot[2];for(int i=0;i<2;i++){
            int side=i==0?-1:1;var v=connected(w,p,side);if(v==null&&w.getLevel() instanceof com.lowdragmc.lowdraglib.utils.TrackedDummyWorld){
                var at=BlockPos.of(p.pos(side*3,0,0));var raw=MetaMachine.getMachine(w.getLevel(),at);
                if(raw instanceof WorkableMultiblockMachine r&&type(r)>0&&r.getFrontFacing()==w.getFrontFacing()){
                  var ms=new com.gregtechceu.gtceu.api.pattern.MultiblockState(r.getLevel(),at);var pat=r.getPattern();
                  if(r.isFormed()||pat!=null&&pat.checkPatternAt(ms,at,r.getFrontFacing(),r.getUpwardsFacing(),false,false))v=r;}}
            slots[i]=new Slot(type(v),Sal4Clock.idle());}
        return new State(Sal4Clock.idle(),slots[0],slots[1]);}
}
