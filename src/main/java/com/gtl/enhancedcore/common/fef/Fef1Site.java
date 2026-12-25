package com.gtl.enhancedcore.common.fef;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine;
import com.gtl.enhancedcore.common.config.MachineOverrideConfig;
import com.gtl.enhancedcore.common.structure.DraconicModel.Placement;
import com.gtl.enhancedcore.common.structure.HollowStructureResources;
import com.gtl.enhancedcore.common.structure.MachineViewRange;
import com.gtl.enhancedcore.common.structure.Fef1Contacts;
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
public final class Fef1Site {
    public static final ResourceLocation ID=new ResourceLocation("gtceu","field_extruder_factory");
    private static final Map<Level,Map<BlockPos,Entry>> SERVER=new IdentityHashMap<>();
    private static final Map<Level,Map<BlockPos,Remote>> CLIENT=new IdentityHashMap<>();
    private static final String GRID="/data/gtl_enhancedcore/structures/gtl/field_extruder_factory.pattern.gz";
    private static final class Shape {
        static final boolean exact=verify();
        static boolean verify() {
            try (var raw=Fef1Site.class.getResourceAsStream(HollowStructureResources.resolve(GRID,true))) {
                if(raw==null)return false;
                try (var in=new GZIPInputStream(raw)) {
                    var sha=MessageDigest.getInstance("SHA-256");byte[] b=new byte[8192];for(int n;(n=in.read(b))!=-1;)sha.update(b,0,n);
                    return HexFormat.of().formatHex(sha.digest()).equals("ecdb7e7ecaa252d6e61cf02ec6a2b42ea73da17e4af80e6fb198d1552b62b3fc");
                }
            } catch(Exception e){return false;}
        }
    }
    public static boolean enabled(){return MachineOverrideConfig.current().replaceOriginalStructures() && Shape.exact;}
    public static boolean matches(MultiblockControllerMachine m) {
        if(m==null || !ID.equals(m.getDefinition().getId()) || !enabled())return false;
        var p=m.getPattern();
        if(p==null || p.aisleRepetitions.length!=77)return false;
        var a=(BlockPatternAccessor)(Object)p;
        int[] c=a.enhanced$getCenterOffset(); var cells=a.gtlEnhancedcore$getBlockMatches();
        return c.length>=3 && c[0]==39 && c[1]==3 && c[2]==74 && cells.length==77 && cells[0].length==85 && cells[0][0].length==109;
    }
    public static Placement placement(MultiblockControllerMachine m) {
        return Fef1Contacts.placement(m,m.hasFrontFacing()?m.getFrontFacing():Direction.SOUTH,m.getUpwardsFacing(),m.isFlipped());
    }
    /** Corners are the real full structure including half-cell skin, not just the controller. */
    public static AABB bounds(Placement p) {
        var a=BlockPos.of(p.pos(-54,0,-50));var b=BlockPos.of(p.pos(54,84,26));
        return new AABB(Math.min(a.getX(),b.getX()),Math.min(a.getY(),b.getY()),Math.min(a.getZ(),b.getZ()),
                        Math.max(a.getX(),b.getX())+1.,Math.max(a.getY(),b.getY())+1.,Math.max(a.getZ(),b.getZ())+1.);
    }
    /** Playhead projected from server game time. State changes only at an edge, never at a recipe boundary. */
    private static final class Entry {
        final WorkableMultiblockMachine machine; Fef1Clock clock; boolean formed,fx;long paid=Long.MIN_VALUE,lastSend=Long.MIN_VALUE;
        long orderTick=Long.MIN_VALUE;int orderModes;long observedContinuous=Long.MIN_VALUE;int observedProgress=-1;Object pattern;boolean exact;
        Direction front,up;boolean flip;Placement pose;AABB box; final Set<UUID> watchers=new HashSet<>();
        Entry(WorkableMultiblockMachine m){machine=m;clock=Fef1Clock.idle(0);}
    }
    public record Remote(BlockPos controller,Placement placement,AABB bounds,Fef1Clock clock,boolean fx,long seen){}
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
    /** Receive only paid native isolation work. Concurrent focus/laser orders share one crystal: choose three-axis if either requests it. */
    public static void orderProgress(WorkableMultiblockMachine w,int mask){if(mask==0||!ID.equals(w.getDefinition().getId())||!(w.getLevel() instanceof ServerLevel l)||!w.isFormed())return;
        paid(w);var e=SERVER.get(l).get(w.getPos());long n=l.getGameTime();if(e.orderTick!=n){e.orderTick=n;e.orderModes=0;} e.orderModes|=mask;}
    // GTRecipe equality is ID-only; a reload or another datapack may produce new contents under that ID.
    // Weak identity entries avoid cross-reload contamination, unbounded storage or work when the machine is idle.
    private record Memo(java.lang.ref.WeakReference<com.gregtechceu.gtceu.api.recipe.GTRecipe> ref,int route){}
    private static final ThreadLocal<Memo[]> ROUTES=ThreadLocal.withInitial(()->new Memo[64]);
    public static int route(com.gregtechceu.gtceu.api.recipe.GTRecipe r){if(r==null||r.recipeType==null||r.recipeType.registryName==null)return -1;
     String t=r.recipeType.registryName.getPath();if(t.equals("dummy")||r.id.getPath().equals("raw"))return classify(r);
     var mem=ROUTES.get();int i=System.identityHashCode(r)&63;var rec=mem[i];if(rec!=null&&rec.ref.get()==r)return rec.route;
     int result=classify(r);mem[i]=new Memo(new java.lang.ref.WeakReference<>(r),result);return result;}
    private static int classify(com.gregtechceu.gtceu.api.recipe.GTRecipe rr){String tp=rr.recipeType.registryName.getPath();int typed=tp.equals("extruder")?2:tp.equals("compressor")?3:-1;
       if(typed<0 && !tp.equals("dummy")&&!rr.id.getPath().equals("raw"))return -1;
       var cap=com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability.CAP;
       var outs=rr.getOutputContents(cap);if(outs.size()!=1)return typed;
       var products=cap.of(outs.get(0).getContent()).getItems();if(products.length!=1)return typed;
       var output=net.minecraftforge.registries.ForgeRegistries.ITEMS.getKey(products[0].getItem());if(output==null)return typed;
       boolean clay=output.toString().equals("kubejs:special_ceramics")&&typed!=3;
       boolean block=output.toString().equals("gtceu:spacetime_block")&&typed!=2;if(!clay&&!block)return typed;
       boolean powder=false,mould=false,ingot=false,other=false;
       for(var c:rr.getInputContents(cap)){
         // GTLCore's existing runtime conversion maps a plate mould to a nonconsumed circuit 1.
         // Match the actual registered switch, not an arbitrary circuit or an unconsumed physical item.
         if(c.chance==0){var content=cap.serializer.toJsonContent(c).getAsJsonObject().getAsJsonObject("content");
           var in=content==null?null:content.getAsJsonObject("ingredient");
           if(in!=null&&in.has("type")&&in.get("type").getAsString().equals("gtceu:circuit")&&in.has("configuration")&&in.get("configuration").getAsInt()==1){mould=true;continue;}}
         var alternatives=cap.of(c.getContent()).getItems();if(alternatives.length!=1){other=true;continue;}
         var id=net.minecraftforge.registries.ForgeRegistries.ITEMS.getKey(alternatives[0].getItem());if(id==null){other=true;continue;}
         switch(id.toString()){case "gtceu:special_ceramics_dust"->powder=true;case "gtceu:plate_extruder_mold"->mould|=c.chance==0;
              case "gtceu:spacetime_ingot"->ingot=true;default->other=true;}}
       // Exact canonical recipe IDs may carry a virtualized catalyst. Native aggregate recipes can omit
       // all input descriptors after payment. No other input mix may show a specific workpiece.
       if(!other&&clay&&!ingot&&(powder&&mould || rr.id.getNamespace().equals("kubejs")&&rr.id.getPath().matches("(extruder/)?special_ceramics")))return 0;
       if(!other&&block&&!powder&&!mould&&(ingot || rr.id.getNamespace().equals("gtceu")&&rr.id.getPath().matches("(compressor/)?spacetime_block")))return 1;
       if(typed<0&&rr.inputs.values().stream().allMatch(java.util.List::isEmpty)&&tp.equals("dummy")&&
             rr.id.getNamespace().equals("gtceu")&&rr.id.getPath().equals("dummy/raw")&&rr.outputs.entrySet().stream().noneMatch(e->e.getKey()!=cap&&!e.getValue().isEmpty()))return clay?0:1;
       return typed;}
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
            if(!form){if(e.formed){publish(l,e,false);e.clock=Fef1Clock.idle(now);e.paid=Long.MIN_VALUE;e.formed=false;e.observedProgress=-1;e.observedContinuous=Long.MIN_VALUE;}continue;}
            Direction front=w.hasFrontFacing()?w.getFrontFacing():Direction.SOUTH, up=w.getUpwardsFacing();boolean flip=w.isFlipped();
            boolean changed=!e.formed || e.front!=front || e.up!=up || e.flip!=flip;
            if(changed){e.pose=Fef1Contacts.placement(w,front,up,flip);e.box=bounds(e.pose);e.front=front;e.up=up;e.flip=flip;}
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
            byte cast=(byte)(w.getRecipeType().registryName.getPath().equals("compressor")?3:2);
            int actual=!driving||logic==null?-1:route(logic.getLastRecipe());
            if(driving&&actual<0&&logic!=null&&logic.getLastRecipe()!=null&&logic.getLastRecipe().recipeType==com.gregtechceu.gtceu.common.data.GTRecipeTypes.DUMMY_RECIPES){
              var base=logic.getLastOriginRecipe();if(base!=null&&base!=logic.getLastRecipe()&&base.recipeType==w.getRecipeType())actual=route(base);}
            if(actual>=0&&driving)cast=(byte)actual;
            if(e.orderTick!=Long.MIN_VALUE&&now>=e.orderTick&&now-e.orderTick<=2&&driving){int mask=e.orderModes;
                int current=e.clock.mode();if(e.clock.drive()&&(mask&(1<<current))!=0){cast=(byte)current;
                 if(Integer.bitCount(mask)>1 && e.clock.age(now,0)>=320 && ((now-e.clock.tick())%320)==0){for(int k=1;k<=3;k++){int next=(current+k)%4;if((mask&(1<<next))!=0){cast=(byte)next;break;}}}}
                else cast=(byte)Integer.numberOfTrailingZeros(mask);}
            var next=e.clock.set(driving,cast,now);
            changed|=next!=e.clock || fx!=e.fx;
            e.clock=next;e.formed=true;e.fx=fx;
            if(changed || now-e.lastSend>=20 || now<e.lastSend){publish(l,e,true);e.lastSend=now;}
        }
    }
    private static void publish(ServerLevel l,Entry e,boolean show){
        int chunks=l.getServer().getPlayerList().getViewDistance();var b=e.box;if(b==null)return;
        var d=new Fef1Network.Image(l.dimension().location(),e.machine.getPos().immutable(),show,e.pose,e.clock,e.fx);
        var revoke=show?new Fef1Network.Image(d.dim(),d.ctrl(),false,null,null,false):d;
        for(var player:l.players()){
            var id=player.getUUID();boolean in=show && MachineViewRange.intersects(chunks,player.getX(),player.getZ(),b.minX,b.minZ,b.maxX,b.maxZ);
            if(in){Fef1Network.send(player,d);e.watchers.add(id);}
            else if(e.watchers.remove(id))Fef1Network.send(player,revoke);
        }
        e.watchers.removeIf(id->{var p=l.getServer().getPlayerList().getPlayer(id);return p==null || p.level()!=l;});
    }
    public static void receive(Level l,Fef1Network.Image d){
        if(l==null || !l.isClientSide || !l.dimension().location().equals(d.dim()))return;
        if(!d.show() || !enabled()){var m=CLIENT.get(l);if(m!=null)m.remove(d.ctrl());return;}
        CLIENT.computeIfAbsent(l,k->new HashMap<>()).put(d.ctrl(),new Remote(d.ctrl(),d.pose(),bounds(d.pose()),d.clock(),d.fx(),l.getGameTime()));
    }
    public static Collection<Remote> images(Level l){var m=CLIENT.get(l);return m==null?Collections.emptyList():m.values();}
    public static boolean any(Level l){var m=CLIENT.get(l);return m!=null&&!m.isEmpty();}
    @SubscribeEvent public static void unload(LevelEvent.Unload e){if(e.getLevel() instanceof Level l){if(l.isClientSide)CLIENT.remove(l);else SERVER.remove(l);}}
    public static Fef1Clock clock(Level l,BlockPos c){
        if(l==null)return null;
        if(l.isClientSide){var m=CLIENT.get(l);var s=m==null?null:m.get(c);return s==null?null:s.clock();}
        var m=SERVER.get(l);var s=m==null?null:m.get(c);return s==null?null:s.clock;
    }
    public static float frame(Level l,BlockPos c,float partial){var s=clock(l,c);return s==null?0:s.frame(l.getGameTime(),partial);}
}
