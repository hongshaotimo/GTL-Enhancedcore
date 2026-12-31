package com.gtl.enhancedcore.common.processreview;

import appeng.api.config.Actionable;
import appeng.api.networking.IGridNode;
import appeng.api.networking.crafting.*;
import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.AEItemKey;
import appeng.api.storage.StorageHelper;
import appeng.items.tools.powered.WirelessTerminalItem;
import com.gtladd.gtladditions.common.machine.trait.StructureTierTrait;
import java.util.*;
import java.util.concurrent.Future;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import org.gtlcore.gtlcore.integration.ae2.wireless.WirelessNetworkBindingToolItem;

/** A widget-local quote. No client-supplied item, count, tier payment or network address. */
public final class UpgradeSupply {
    public static final int PACKET=0x4155;
    public static Component tr(String key,Object... args){return Component.translatable("gui.gtl_enhancedcore.upgrade_supply."+key,args);}
    public record View(long ticket,boolean confirm,Component status){}
    private record Line(AEItemKey key,long n){}
    private Future<ICraftingPlan> future;
    private final ArrayDeque<Line> queue=new ArrayDeque<>();
    private List<Line> estimate=List.of();
    private long ticket,expires;
    private int tier,accepted,skipped;
    private boolean pending;
    private Component status=tr("choose");
    private long lastTick=-99;
    private String firstFail="";
    private void forget(){if(future!=null)future.cancel(false);future=null;queue.clear();estimate=List.of();pending=false;expires=0;}
    private View view(){return new View(ticket,!estimate.isEmpty()&&!pending,status);}
    private View say(String key,Object...args){status=tr(key,args);return view();}
    private static boolean valid(ServerPlayer p,StructureTierTrait t,int s) {
        var m=t.getMachine();
        return p.isAlive()&&!p.isRemoved()&&!p.isSpectator() && m.getLevel()==p.serverLevel()
            && p.distanceToSqr(m.getPos().getCenter())<=64
            && com.gregtechceu.gtceu.api.machine.MetaMachine.getMachine(p.level(),m.getPos())==m
            && ReviewAccess.mayRead(p,InteractionHand.MAIN_HAND,p.serverLevel(),m.getPos())
            && s==t.getUnlockedTier()+1 && s<=t.getLayout().getMaxTier() && !t.getHasPendingTier();
    }
    private static boolean writable(ServerPlayer p,PatternNetworks.Link n){
        if(!n.valid()||n.info().slot()<0||n.info().slot()>=p.getInventory().getContainerSize())return false;
        var it=p.getInventory().getItem(n.info().slot()).getItem();
        if(it instanceof WirelessNetworkBindingToolItem)return true;
        if(!(it instanceof WirelessTerminalItem))return false;
        var host=new appeng.helpers.WirelessTerminalMenuHost(p,n.info().slot(),p.getInventory().getItem(n.info().slot()),(pl,m)->{});
        return host.rangeCheck() && host.getActionableNode()==n.node();
    }
    private static boolean plain(ItemStack s){
        if(s.isEmpty()||s.hasTag()||s.getItem().hasCraftingRemainingItem(s))return false;
        var cap=s.getCapability(net.minecraftforge.common.capabilities.ForgeCapabilities.ITEM_HANDLER);
        return !cap.isPresent() && s.save(new net.minecraft.nbt.CompoundTag()).getCompound("ForgeCaps").isEmpty();
    }
    private static long capacity(ServerPlayer p,AEItemKey k){
        long sum=0;for(var stack:p.getInventory().items)if(stack.isEmpty())sum+=k.getItem().getMaxStackSize();
        else if(k.matches(stack))sum+=Math.max(0,stack.getMaxStackSize()-stack.getCount());return sum;
    }
    private static void deposit(ServerPlayer p,AEItemKey key,long amt){
        for(var stack:p.getInventory().items){if(amt==0)return;if(!stack.isEmpty()&&key.matches(stack)){int n=(int)Math.min(amt,stack.getMaxStackSize()-stack.getCount());if(n>0){stack.grow(n);amt-=n;}}}
        var list=p.getInventory().items;for(int i=0;i<list.size()&&amt>0;i++)if(list.get(i).isEmpty()){int n=(int)Math.min(amt,key.getItem().getMaxStackSize());list.set(i,key.toStack(n));amt-=n;}
        if(amt!=0)throw new IllegalStateException("upgrade supply slot reservation changed");
    }
    private static boolean busy(PatternNetworks.Link n,AEItemKey k){
        for(var cpu:n.grid().getCraftingService().getCpus())if(cpu.isBusy()){var job=cpu.getJobStatus();if(job==null||job.crafting()==null||job.crafting().what().equals(k))return true;}
        return false;
    }
    private record Need(Map<AEItemKey,Long> pull,Map<AEItemKey,Long> craft,long unavailable){}
    private Need needs(ServerPlayer p,StructureTierTrait t,int s,PatternNetworks.Link n){
        var bag=p.getInventory().items.stream().map(ItemStack::copy).toList();var avail=new HashMap<AEItemKey,Long>();
        // Read only needed keys, in the player context. Do not use last-tick cached quantities for payment.
        var stored=n.grid().getStorageService().getInventory();var actor=IActionSource.ofPlayer(p);
        var pull=new LinkedHashMap<AEItemKey,Long>();var craft=new LinkedHashMap<AEItemKey,Long>();long blocked=0;
        var costs=t.requirement(s).getCosts();for(int i=0;i<costs.size();i++){
            var c=costs.get(i);var ing=c.getIngredient();long due=Math.max(0,c.getAmount()-t.paid(s,i));
            for(var stack:bag){if(due==0)break;if(plain(stack)&&ing.test(stack)){int use=(int)Math.min(stack.getCount(),due);stack.shrink(use);due-=use;}}
            if(due==0)continue;
            var keys=new LinkedHashSet<AEItemKey>();for(var item:ing.getItems())if(plain(item)&&ing.test(item))keys.add(AEItemKey.of(item));
            for(var k:keys){long a=avail.computeIfAbsent(k,key->Math.max(0,stored.extract(key,Long.MAX_VALUE,Actionable.SIMULATE,actor)));long used=Math.min(a,due);if(used>0){pull.merge(k,used,Long::sum);avail.put(k,a-used);due-=used;}if(due==0)break;}
            if(due>0){var key=keys.stream().filter(k->n.grid().getCraftingService().isCraftable(k)).findFirst().orElse(null);
                if(key==null||busy(n,key))blocked+=due;else craft.merge(key,due,Long::sum);}
        }
        return new Need(pull,craft,blocked);
    }
    private static List<Line> lines(Need n){return n.craft.entrySet().stream().map(e->new Line(e.getKey(),e.getValue())).toList();}
    public View action(ServerPlayer p,StructureTierTrait t,int selected,int op,int asked,long seen) {
        long now=p.serverLevel().getGameTime();
        if(selected!=asked||!valid(p,t,selected)){forget();return say("tier");}
        if(lastTick==now)return view();lastTick=now;
        var net=PatternNetworks.get(p).resolve(op==0);
        if(!net.valid()||!writable(p,net)){ticket=0;forget();return say(net.valid()?"readonly":switch(net.failure()){case DENIED->"denied";case OFFLINE->"offline";default->"choose";});}
        long current=net.info().ticket();
        if(op==0 || seen!=current || selected!=tier || ticket!=current){
            forget();ticket=current;tier=selected;
            if(op==0||seen!=0 || net.info().choices()>1)return say("network",net.info().label());
        }
        if(pending)return say("planning",accepted,queue.size());
        if(op==1){
            forget();var q=needs(p,t,selected,net);long moved=0;
            for(var e:q.pull.entrySet()){long cap=Math.min(e.getValue(),capacity(p,e.getKey()));if(cap<=0)continue;
                long got=StorageHelper.poweredExtraction(net.grid().getEnergyService(),net.grid().getStorageService().getInventory(),e.getKey(),cap,IActionSource.ofPlayer(p),Actionable.MODULATE);
                if(got>0){deposit(p,e.getKey(),got);moved+=got;}}
            if(moved>0){p.getInventory().setChanged();p.containerMenu.broadcastChanges();}
            return say("moved",moved);
        }
        if(op!=2&&op!=3)return view();
        var q=needs(p,t,selected,net);var ls=lines(q);
        if(ls.isEmpty()){forget();return say(q.unavailable>0?"unavailable":"nothing");}
        if(op==2||estimate.isEmpty()||now>expires||!ls.equals(estimate)){
            estimate=ls;expires=now+400;long total=0;for(var l:ls)total+=l.n;
            return say("quote",ls.size(),total,q.unavailable,net.info().label());
        }
        pending=true;accepted=0;skipped=0;firstFail="";queue.addAll(ls);estimate=List.of();expires=now+1200;
        return say("planning",accepted,queue.size());
    }
    public View poll(ServerPlayer p,StructureTierTrait t,int selected){
        if(!pending)return null;
        if(selected!=tier||!valid(p,t,tier)||p.serverLevel().getGameTime()>expires){forget();return say("changed",accepted);}
        var net=PatternNetworks.get(p).resolve(false);
        if(!writable(p,net)||net.info().ticket()!=ticket){forget();return say("changed",accepted);}
        var e=queue.peek();if(e==null){pending=false;return say("done",accepted,skipped,firstFail.isEmpty()?Component.empty():tr(firstFail));}
        try {
            if(future==null){
                if(!Objects.equals(needs(p,t,tier,net).craft.get(e.key),e.n)){fail("stock_changed");return null;}
                var actor=IActionSource.ofPlayer(p);
                future=net.grid().getCraftingService().beginCraftingCalculation(p.serverLevel(),new ICraftingSimulationRequester(){
                    @Override public IActionSource getActionSource(){return actor;}
                    @Override public IGridNode getGridNode(){return net.node();}
                },e.key,e.n,CalculationStrategy.REPORT_MISSING_ITEMS);return null;
            }
            if(!future.isDone())return null;
            var plan=future.get();if(plan==null||plan.simulation()||!plan.missingItems().isEmpty()){fail("ingredients");return null;}
            if(!plan.finalOutput().what().equals(e.key)||plan.finalOutput().amount()!=e.n||!Objects.equals(needs(p,t,tier,net).craft.get(e.key),e.n)){fail("stock_changed");return null;}
            var result=net.grid().getCraftingService().submitJob(plan,null,null,true,IActionSource.ofPlayer(p));
            if(!result.successful()){fail(switch(result.errorCode()){case MISSING_INGREDIENT,INCOMPLETE_PLAN->"ingredients";case CPU_TOO_SMALL->"cpu_size";default->"cpu_busy";});return null;}
            accepted++;queue.remove();future=null;
        }catch(InterruptedException ex){Thread.currentThread().interrupt();fail("interrupted");}
        catch(java.util.concurrent.ExecutionException|RuntimeException ex){fail("planning_failed");}
        return null;
    }
    private void fail(String why){if(firstFail.isEmpty())firstFail=why;skipped++;future=null;queue.remove();}
}
