package com.gtl.enhancedcore.common.mabs;



import com.gregtechceu.gtceu.api.machine.MetaMachine;



import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;



import com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine;



import com.gtl.enhancedcore.common.config.MachineOverrideConfig;



import com.gtl.enhancedcore.common.structure.DraconicModel.Placement;



import com.gtl.enhancedcore.common.structure.HollowStructureResources;



import com.gtl.enhancedcore.common.structure.MachineViewRange;



import com.gtl.enhancedcore.common.structure.Mabs02Contacts;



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



public final class Mabs02Site {



    public static final ResourceLocation ID=new ResourceLocation("gtceu","mega_alloy_blast_smelter");



    private static final Map<Level,Map<BlockPos,Entry>> SERVER=new IdentityHashMap<>();



    private static final Map<Level,Map<BlockPos,Remote>> CLIENT=new IdentityHashMap<>();



    private static final String GRID="/data/gtl_enhancedcore/structures/gtl/mega_alloy_blast_smelter.pattern.gz";



    private static final class Shape {



        static final boolean exact=verify();



        static boolean valid(String name,String expected){try(var in=Mabs02Site.class.getResourceAsStream(name)){if(in==null)return false;var h=MessageDigest.getInstance("SHA-256");byte[] buf=new byte[16384];for(int n;(n=in.read(buf))!=-1;)h.update(buf,0,n);return HexFormat.of().formatHex(h.digest()).equals(expected);}catch(Exception ex){return false;}}
        static boolean verify() {



            try (var raw=Mabs02Site.class.getResourceAsStream(HollowStructureResources.resolve(GRID,true))) {



                if(raw==null)return false;



                try (var in=new GZIPInputStream(raw)) {



                    var sha=MessageDigest.getInstance("SHA-256");byte[] b=new byte[8192];for(int n;(n=in.read(b))!=-1;)sha.update(b,0,n);



                    return HexFormat.of().formatHex(sha.digest()).equals("03b9ad0a8d29bfb85a7d4ef20d96de0f9f9fa0f2e2dc953e9e74336ee23ccb3b") && valid("/assets/gtl_enhancedcore/models/formed/mega_alloy_blast_smelter.bin.gz","0cbb5f9357e55eda61db8374ed1baf17ed4c47ffc90108b61ed43e4fcea68312") && valid("/assets/gtl_enhancedcore/models/formed/mega_alloy_blast_smelter.field.gz","d09cc218e0100d85bb1b876eadcd7826690d83f59aa3df34d121fd95e696a016") && valid("/assets/gtl_enhancedcore/models/formed/mega_alloy_blast_smelter.timeline.json","23b9008c840073e5fbf7c99e545e2bda84d4cf2a37597656f84e5f476caf5341") && valid("/data/gtl_enhancedcore/collision/mabs02.travel.gz","05bb4478cfb060561e336d505318bf9824fcd0b74d95da152aa163194c86da10") && valid("/data/gtl_enhancedcore/collision/mabs02.contact.gz","423520d972ed57da6c06d0c03e209bebdac9998cda9be8773b064d74f28c12cc");



                }



            } catch(Exception e){return false;}



        }



    }



    public static boolean enabled(){return MachineOverrideConfig.current().replaceOriginalStructures() && Shape.exact;}



    public static boolean matches(MultiblockControllerMachine m) {



        if(m==null || !ID.equals(m.getDefinition().getId()) || !enabled())return false;



        var p=m.getPattern();



        if(p==null || p.aisleRepetitions.length!=44)return false;



        var a=(BlockPatternAccessor)(Object)p;



        int[] c=a.enhanced$getCenterOffset(); var cells=a.gtlEnhancedcore$getBlockMatches();



        return c.length>=3 && c[0]==32 && c[1]==2 && c[2]==43 && cells.length==44 && cells[0].length==39 && cells[0][0].length==65;



    }



    public static Placement placement(MultiblockControllerMachine m) {



        return Mabs02Contacts.placement(m,m.hasFrontFacing()?m.getFrontFacing():Direction.SOUTH,m.getUpwardsFacing(),m.isFlipped());



    }



    /** Corners are the real full structure including half-cell skin, not just the controller. */



    public static AABB bounds(Placement p) {



        var a=BlockPos.of(p.pos(-32,0,-23));var b=BlockPos.of(p.pos(32,38,20));



        return new AABB(Math.min(a.getX(),b.getX()),Math.min(a.getY(),b.getY()),Math.min(a.getZ(),b.getZ()),



                        Math.max(a.getX(),b.getX())+1.,Math.max(a.getY(),b.getY())+1.,Math.max(a.getZ(),b.getZ())+1.);



    }



    /** Playhead projected from server game time. State changes only at an edge, never at a recipe boundary. */



    private static final class Entry {



        final WorkableMultiblockMachine machine; Mabs02Clock clock; boolean formed,fx;long paid=Long.MIN_VALUE,lastSend=Long.MIN_VALUE;



        long orderTick=Long.MIN_VALUE;int orderModes;long observedContinuous=Long.MIN_VALUE;int observedProgress=-1;Object pattern;boolean exact;



        Direction front,up;boolean flip;Placement pose;AABB box; final Set<UUID> watchers=new HashSet<>();



        Entry(WorkableMultiblockMachine m){machine=m;clock=Mabs02Clock.idle(0);}



    }



    public record Remote(BlockPos controller,Placement placement,AABB bounds,Mabs02Clock clock,boolean fx,long seen){}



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



    static int table(String t){return switch(t){case "alloy_smelter"->1;case "alloy_blast_smelter"->0;default->-1;};}
    private static int classify(com.gregtechceu.gtceu.api.recipe.GTRecipe rr){int typed=table(rr.recipeType.registryName.getPath());
       boolean aggregate=rr.recipeType==com.gregtechceu.gtceu.common.data.GTRecipeTypes.DUMMY_RECIPES && rr.id.toString().equals("gtceu:dummy/raw");if(typed<0&&!aggregate)return -1;
       int safe=typed<0?-1:typed+2;
       var items=com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability.CAP;var fluids=com.gregtechceu.gtceu.api.capability.recipe.FluidRecipeCapability.CAP;
       var io=rr.getOutputContents(items);var fo=rr.getOutputContents(fluids);
       if(io.size()==1&&fo.isEmpty()){var stack=items.of(io.get(0).getContent()).getItems();if(stack.length==1){var id=net.minecraftforge.registries.ForgeRegistries.ITEMS.getKey(stack[0].getItem());
        
        if(id!=null && id.toString().equals("gtceu:bronze_ingot")&&(typed==1||aggregate))return 1;}}
       if(fo.size()==1&&io.isEmpty()&&(typed==0||aggregate)){var stack=fluids.of(fo.get(0).getContent()).getStacks();if(stack.length==1){var id=net.minecraftforge.registries.ForgeRegistries.FLUIDS.getKey(stack[0].getFluid());if(id!=null&&id.toString().equals("gtceu:bronze"))return 0;}}
       return safe;}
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



            if(!form){if(e.formed){publish(l,e,false);e.clock=Mabs02Clock.idle(now);e.paid=Long.MIN_VALUE;e.formed=false;e.observedProgress=-1;e.observedContinuous=Long.MIN_VALUE;}continue;}



            Direction front=w.hasFrontFacing()?w.getFrontFacing():Direction.SOUTH, up=w.getUpwardsFacing();boolean flip=w.isFlipped();



            boolean changed=!e.formed || e.front!=front || e.up!=up || e.flip!=flip;



            if(changed){e.pose=Mabs02Contacts.placement(w,front,up,flip);e.box=bounds(e.pose);e.front=front;e.up=up;e.flip=flip;}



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



            byte cast=(byte)(2+Math.max(0,table(w.getRecipeType().registryName.getPath())));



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



        var d=new Mabs02Network.Image(l.dimension().location(),e.machine.getPos().immutable(),show,e.pose,e.clock,e.fx);



        var revoke=show?new Mabs02Network.Image(d.dim(),d.ctrl(),false,null,null,false):d;



        for(var player:l.players()){



            var id=player.getUUID();boolean in=show && MachineViewRange.intersects(chunks,player.getX(),player.getZ(),b.minX,b.minZ,b.maxX,b.maxZ);



            if(in){Mabs02Network.send(player,d);e.watchers.add(id);}



            else if(e.watchers.remove(id))Mabs02Network.send(player,revoke);



        }



        e.watchers.removeIf(id->{var p=l.getServer().getPlayerList().getPlayer(id);return p==null || p.level()!=l;});



    }



    public static void receive(Level l,Mabs02Network.Image d){



        if(l==null || !l.isClientSide || !l.dimension().location().equals(d.dim()))return;



        if(!d.show() || !enabled()){var m=CLIENT.get(l);if(m!=null)m.remove(d.ctrl());return;}



        CLIENT.computeIfAbsent(l,k->new HashMap<>()).put(d.ctrl(),new Remote(d.ctrl(),d.pose(),bounds(d.pose()),d.clock(),d.fx(),l.getGameTime()));



    }



    public static Collection<Remote> images(Level l){var m=CLIENT.get(l);return m==null?Collections.emptyList():m.values();}



    public static boolean any(Level l){var m=CLIENT.get(l);return m!=null&&!m.isEmpty();}



    @SubscribeEvent public static void unload(LevelEvent.Unload e){if(e.getLevel() instanceof Level l){if(l.isClientSide)CLIENT.remove(l);else SERVER.remove(l);}}



    public static Mabs02Clock clock(Level l,BlockPos c){



        if(l==null)return null;



        if(l.isClientSide){var m=CLIENT.get(l);var s=m==null?null:m.get(c);return s==null?null:s.clock();}



        var m=SERVER.get(l);var s=m==null?null:m.get(c);return s==null?null:s.clock;



    }



    public static float frame(Level l,BlockPos c,float partial){var s=clock(l,c);return s==null?0:s.frame(l.getGameTime(),partial);}



}



