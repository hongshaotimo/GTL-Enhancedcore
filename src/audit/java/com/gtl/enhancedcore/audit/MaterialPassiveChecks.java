package com.gtl.enhancedcore.audit;

import static com.gtl.enhancedcore.audit.OrderTraceChecks.*;
import static com.gtl.enhancedcore.audit.OrderTraceMachineChecks.*;
import static com.gtl.enhancedcore.audit.MaterialUiChecks.*;
import static com.gtl.enhancedcore.common.materialtrace.MaterialView.*;
import appeng.api.config.Actionable;
import appeng.api.crafting.PatternDetailsHelper;
import appeng.api.networking.crafting.ICraftingService;
import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.AEKey;
import appeng.me.cluster.implementations.CraftingCPUCluster;
import appeng.menu.MenuOpener;
import appeng.menu.locator.MenuLocators;
import appeng.menu.me.common.MEStorageMenu;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gtl.enhancedcore.common.materialtrace.*;
import com.gtl.enhancedcore.common.production.PassiveHatch;
import com.gtl.enhancedcore.common.recipe.iv.IvBuffers;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.client.Minecraft;
import net.minecraft.server.level.ServerPlayer;

/** A placed production hatch and normal powered extraction. No synthetic source labels. */
final class MaterialPassiveChecks {
    static GTRecipe recipe;
    static PassiveHatch hatch;
    static AEKey key;
    static final UUID id=UUID.randomUUID();
    static volatile int signal;
    static int marker, action, age;
    static long prior;
    static void enable() {
        var root=new CompoundTag();
        hatch.saveCustomPersistedData(root,false);
        var rules=new ListTag();
        var r=new CompoundTag();
        r.putUUID("id",id);
        r.putString("type",recipe.recipeType.registryName.toString());
        r.putString("recipe",recipe.id.toString());
        r.put("target",outputs.getFirst().toTagGeneric());
        r.putLong("low",99999);r.putLong("high",100000);r.putLong("limit",904);
        r.putInt("priority",2);r.putInt("slot",-1);r.putBoolean("enabled",true);rules.add(r);
        root.getCompound("stockControl").put("rules",rules);
        hatch.loadCustomPersistedData(root);
        record("hatch="+hatch.getPos()+" rule="+id+" recipe="+recipe.id);
    }
    static void server(ServerPlayer player, ICraftingService service, IActionSource src) throws Exception {
        if(step>2)for(var m:machines) {
            var e=m.getEnergyContainer();if(e.getEnergyStored()<e.getEnergyCapacity()/2)e.changeEnergy(e.getEnergyCapacity());
        }
        if(step==2 && ticks>108) {
            hatch=(PassiveHatch)MetaMachine.getMachine(player.serverLevel(),machines[1].getPos().east());
            require(hatch!=null && hatch.getMainNode().isActive() && machines[1].isFormed()
                    && hatch.getMainNode().getNode().getGrid()==storage.getGrid(),"passive hatch");
            classic=service.getCpus().stream().filter(c->c instanceof CraftingCPUCluster).findFirst().orElseThrow();
            choose(player);
            machines[0].setWorkingEnabled(false);
            key=PatternDetailsHelper.decodePattern(patterns.getFirst(),player.serverLevel()).getInputs()[0].getPossibleInputs()[0].what();
            stock.put(key,10000L);
            marker=ticks;step++;
        } else if(step==3 && ticks-marker>32) {
            require(MenuOpener.open(MEStorageMenu.TYPE,player,MenuLocators.forPart(terminal)),"ME");
            step++;marker=ticks;
        } else if(step==4 && ticks-marker>12) {
            require(MaterialTraceAccess.open(player,storage.getGrid(),key),"key");step++;
        } else if(step==5 && signal==1 && player.containerMenu==player.inventoryMenu) {
            var inv=storage.getGrid().getStorageService().getInventory();
            require(inv.extract(key,4096,Actionable.MODULATE,src)==4096,"player");
            record("player 4096 left="+stock.get(key));step++;marker=ticks;
        } else if(step==6 && ticks-marker>=20) {
            submit(player,service,src,0,2048);step++;
        } else if(step==7 && plans.getFirst().isDone()) {
            post(service,src,0,classic);
            step++;marker=ticks;
        } else if(step==8 && ticks-marker>=25) {
            prior=stock.get(key);
            require(prior==1808 && !IvBuffers.jobs(buffers[0]).isEmpty(),"CPU");
            record("CPU 4096 left="+prior);
            enable();
            marker=ticks;step++;
        } else if(step==9) {
            var left=stock.get(key);
            if(left!=prior) {
                record("passive extracted="+(prior-left)+" left="+left);
                prior=left;
            }
            if(left==0) {
                require(MenuOpener.open(MEStorageMenu.TYPE,player,MenuLocators.forPart(terminal)),"reopen");
                marker=ticks;step++;
            } else if(ticks-marker>1300)throw new AssertionError("no progress "+field(hatch,"state")+" "+left);
        } else if(step==10 && ticks-marker>12) {
            require(MaterialTraceAccess.open(player,storage.getGrid(),key),"reopen results");
            signal=2;step++;
        } else if(step==11 && signal==3) {
            player.closeContainer();
            record("PASS player / CPU / passive 10000");done=true;
        }
    }
    static void move() {action++;age=0;}
    static void client(Minecraft mc) {
        if(step<5 || ++age<10 || (action==4 && signal!=2))return;
        if(age>200 && action!=4)throw new AssertionError("stage "+action+" "+summary());
        if(action==0 && at(Tab.HOLDINGS)) {act(mc,"start");move();}
        else if(action==1 && at(Tab.TRAIL)) {act(mc,"start");move();}
        else if(action==2 && at(Tab.TRAIL) && page().data().active()) {escape(mc);move();}
        else if(action==3 && page()==null) {escape(mc);signal=1;move();}
        else if(action==4 && at(Tab.HOLDINGS)) {act(mc,"start");move();}
        else if(action==5 && at(Tab.TRAIL)) {
            take(mc,"evidence");
            var rows=page().data().rows();
            require(rows.size()>=3 && rows.get(0).amount().equals("4096") && rows.get(0).text().getString().contains(tr("player").getString())
                    && rows.get(1).amount().equals("4096") && rows.get(1).text().getString().contains(tr("cpu").getString())
                    && rows.get(1).link(),"distinct source roots");
            require(rows.get(2).link() && rows.get(2).detail().getString().contains(id.toString()),"passive UUID");
            require((int)field(content(),"visible")>=3,"three sources above fold");
            press(mc,rows.get(2).text().getString());move();
        } else if(action==6 && at(Tab.TARGET)) {
            take(mc,"route");escape(mc);move();
        } else if(action==7 && at(Tab.TRAIL)) {
            require(page().data().next() && page().data().offset()==0,"first page");
            act(mc,"next");move();
        } else if(action==8 && at(Tab.TRAIL) && page().data().offset()==12) {
            var rows=page().data().rows();
            require(!page().data().next() && rows.size()==5 && rows.getLast().amount().equals("16")
                    && rows.stream().allMatch(r->r.detail().getString().contains(id.toString())),"last five hits");
            take(mc,"second-page");
            act(mc,"flow");move();
        } else if(action==9 && at(Tab.FLOW)) {
            press(mc,tr("window",10).getString());move();
        } else if(action==10 && at(Tab.FLOW) && page().data().window()==10) {
            take(mc,"split");
            for(var kind:new String[]{"player","cpu","passive"}) {
                var row=page().data().rows().stream().filter(r->r.text().getString().equals(tr("withdrawn",tr(kind)).getString())).findFirst().orElseThrow();
                require(row.amount().equals(kind.equals("passive")?"1808":"4096"),"withdrawals "+kind);
            }
            require(page().data().rows().stream().anyMatch(r->r.amount().equals("10000")),"network sum");
            signal=3;move();
        }
    }
}
