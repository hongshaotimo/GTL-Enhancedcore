package com.gtl.enhancedcore.audit;

import static com.gtl.enhancedcore.audit.OrderTraceChecks.*;
import static com.gtl.enhancedcore.audit.OrderTraceMachineChecks.*;
import static com.gtl.enhancedcore.audit.FaultHistoryChecks.*;
import static com.gtl.enhancedcore.audit.FaultHistoryUiChecks.clickOp;
import static com.gtl.enhancedcore.common.faulthistory.FaultProtocol.Action.*;
import appeng.api.networking.crafting.ICraftingService;
import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.AEKey;
import appeng.api.stacks.AEItemKey;
import appeng.me.cluster.implementations.CraftingCPUCluster;
import com.gregtechceu.gtceu.common.cover.MachineControllerCover;
import com.gregtechceu.gtceu.common.cover.data.ControllerMode;
import com.gregtechceu.gtceu.common.data.GTCovers;
import com.gregtechceu.gtceu.common.data.GTItems;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability;
import com.gtl.enhancedcore.client.materialtrace.MaterialClient;
import com.gtl.enhancedcore.client.production.ProductionScreen;
import com.gtl.enhancedcore.common.faulthistory.FaultHistoryAccess;
import com.gtl.enhancedcore.common.materialtrace.MaterialTraceAccess;
import com.gtl.enhancedcore.common.materialtrace.MaterialView;
import com.gtl.enhancedcore.common.ordertrace.MaterialOrders;
import com.gtl.enhancedcore.common.productiondiag.DiagnosticQuery;
import com.gtl.enhancedcore.common.recipe.iv.*;
import com.lowdragmc.lowdraglib.gui.modular.ModularUIContainer;
import java.util.*;
import java.util.concurrent.Future;
import net.minecraft.client.Minecraft;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import org.lwjgl.glfw.GLFW;

/** A real paid by-product rejected by the mounted test storage, or a real missing fixed tool.
 * Nothing here writes to the mod's ledger. The only forced refusal is the scratch ME destination. */
final class FaultHistoryOutputChecks {
    static volatile int ui;
    static IvJob task;
    static AEKey selected, refused;
    static long incident, affected;
    static int framesInMenu;
    static int startedAt, regular;
    static MachineControllerCover control;
    static long redstoneId;
    static String expected() {
        if (!FIXED) return "ME_STORAGE";
        return IvBuffers.isCircuit(selected) ? "CIRCUIT" : "CATALYST";
    }
    static int consumed(GTRecipe r) {
        return r.inputs.get(ItemRecipeCapability.CAP).getFirst().chance==0 ? 1 : 0;
    }
    static int fixedType(GTRecipe r) {
        var fixed = ItemRecipeCapability.CAP.of(r.inputs.get(ItemRecipeCapability.CAP).get(1-consumed(r)).content).getItems();
        if (fixed.length != 1 || fixed[0].isEmpty()) return 3;
        if (IvBuffers.isCircuit(AEItemKey.of(fixed[0]))) return 2;
        return r.id.getPath().equals("forming_press/copy_shape_normal_pipe_extruder_mold") ? 0 : 1;
    }
    static void preferMold(List<GTRecipe> candidates) {
        if (FIXED) {
            candidates.sort(Comparator.comparingInt(FaultHistoryOutputChecks::fixedType));
            record("actual fixed recipes " + candidates.stream().collect(java.util.stream.Collectors.groupingBy(
                    FaultHistoryOutputChecks::fixedType,java.util.stream.Collectors.counting())));
            boolean circuit=RUN.contains("fixedcircuit");
            candidates.removeIf(r -> circuit ? fixedType(r)!=2 : fixedType(r)>=2);
        }
    }
    static boolean hold(AEKey key) { return refused != null && refused.equals(key); }
    static DiagnosticQuery query(ServerPlayer p, boolean local) {
        var b = buffers[0];
        if(local) return new DiagnosticQuery(p,DiagnosticQuery.Source.MACHINE,5,1,null,0,
                null,null,null,machines[0],null,0,null,0,0);
        var link = MaterialOrders.receipt(task);
        var grid=b.getGrid();
        return new DiagnosticQuery(p,DiagnosticQuery.Source.ORDER,5,1,grid,MaterialTraceAccess.generation(grid),
                link.order(),link.plan(),link.dispatch(),machines[0],task.id,0,selected,0,0);
    }
    static void inspect(ServerPlayer p, boolean active) {
        var q = query(p,false);
        var list=FaultHistoryAccess.page(q,0,16);
        var current=FaultHistoryAccess.summary(q);
        record("proof active=" + active + " recipient=" + q.order() + " task=" + task.id + " selected=" + selected
                + " fault=" + (current==null ? null : current.reason())+" error=" + task.error + " pending=" + task.pending
                + " local=" + FaultHistoryAccess.page(query(p,true),0,16).rows().stream().map(v -> v.text().getString()).toList());
        if (current!=null) record("output evidence "
                + FaultHistoryAccess.detail(q,current.id()).stream().map(c->c.getString()).toList());
        require(current!=null && current.active()==active && current.reason().equals(expected())
                && list.rows().size()==1 && (active || current.id()==incident), "scoped event "+expected());
        if (active) incident=current.id();
    }
    static void server(ServerPlayer p, ICraftingService service, IActionSource source) throws Exception {
        FaultHistoryUiChecks.before(p);
        if (step<2)return;
        if (ticks>1450)throw new AssertionError("output timeout step="+step+" ui="+ui);
        if (step>=3) charge(0,step!=9);
        if(step==2&&ticks>111) {
            if (REJECT && ui != -3) {
                if (ui==0) { approach(p); startedAt=ticks; ui=-1; }
                if (ui==-1 && ticks-startedAt>30) { use(p,false); ui=-2; }
                return;
            }
            if (p.containerMenu!=p.inventoryMenu) return;
            require(machines[0].isFormed()&&buffers[0].getMainNode().isActive(),"formed");
            classic=service.getCpus().stream().filter(cpu->cpu instanceof CraftingCPUCluster).findFirst().orElseThrow();
            machines[0].setWorkingEnabled(REJECT);
            charge(0,true);
            choose(p);
            selected=FIXED?AEItemKey.of(catalyst):byproduct;
            require(selected!=null,"goal");
            since=ticks;step++;
        }else if(step==3&&ticks-since>=40){
            submit(p,service,source,0,FIXED&&!IvBuffers.isCircuit(selected)?16000:2000);
            step++;
        }else if(step==4&&plans.stream().allMatch(Future::isDone)){
            post(service,source,0,classic);
            since=ticks;step++;
        }else if(step==5&&ticks-since>=30) {
            task=IvBuffers.jobs(buffers[0]).getFirst();
            require(task.trace!=null,"actual receipt");
            if(FIXED) {
                require(!task.active() && task.completedOperations==0,"paused before withdrawal");
                buffers[0].getSharedCatalystInventory().setStackInSlot(0,ItemStack.EMPTY);
                machines[0].setWorkingEnabled(true);
            }
            step++;since=ticks;
        }else if(step==6&&ticks-since>=80) {
            if(FIXED)require(task.error.endsWith("iv_catalyst") && !task.active(),"missing tool");
            else {
                require(task.error.endsWith(".output") && task.pending.containsKey(byproduct),"pending byproduct");
                affected=task.pending.get(byproduct);
                require(task.pending.size()==1 && task.completedOperations>0,"only secondary remains");
            }
            inspect(p,true);
            approach(p);
            FaultHistoryUiChecks.equip(p);
            step++;since=ticks;ui=1;
        }else if(step==7) {
            if(ui==1&&ticks-since>=34){ui=2;use(p,true);}
            if(ui==3) {
                if(FIXED)buffers[0].getSharedCatalystInventory().setStackInSlot(0,catalyst.copy());
                else stage=2;
                step++;since=ticks;
            }
        }else if(step==8) {
            if (ticks-since==22) {
                require(FIXED ? task.active()||task.completedOperations>0 : stock.getOrDefault(byproduct,0L)>=affected,
                        "real recovery");
                inspect(p,false);
            }
            if(ui==4 && p.containerMenu instanceof ModularUIContainer menu) {
                require(menu.getModularUI().holder==machines[0],"real controller");
                ui=5;
                record("PASS opened selected local controller");
            }
            if(ui==6&&p.containerMenu==p.inventoryMenu&&task.active()&&!task.inventory.isEmpty()){
                if(REJECT) {
                    var at=task.slot;
                    var prior=task.pattern.copy();
                    set(0,at,ItemStack.EMPTY);
                    var after=FaultHistoryAccess.summary(query(p,true));
                    record("pattern changed while working "+(after==null?"none":after.text().getString())
                            +" job="+task.id+" active="+task.active());
                    require(after!=null && after.reason().equals("PATTERN") && !after.active()
                            && FaultHistoryAccess.latest(query(p,true),true)==null && task.active() && prior.equals(task.pattern),
                            "edit kept snapshot and did not create an outage");
                    set(0,at,patterns.getFirst().copy());
                }
                charge(0,false);
                since=ticks;step++;
            }
        }else if(step==9&&ticks-since>=16) {
            var q=query(p,true);
            var last=FaultHistoryAccess.latest(q,true);
            require(last!=null&&last.reason().equals("ENERGY"),"power before cancellation");
            refused=task.inventory.keySet().iterator().next();
            long held=task.inventory.get(refused);
            IvCancellation.cancel(buffers[0],task.slot);
            require(task.cancelled && task.refunds.getOrDefault(refused,0L)==held && held>0,"blocked refund");
            var refund=FaultHistoryAccess.latest(q,true);
            var cancelled=FaultHistoryAccess.latest(q,false);
            record("return blocked " + task.refunds + " prior="+(cancelled==null?"":cancelled.text().getString()));
            require(refund!=null && refund.reason().equals("REFUND") && cancelled!=null && cancelled.id()==last.id(),
                    "separate cancellation and refund");
            IvCancellation.cancel(buffers[0],task.slot);
            var retried=FaultHistoryAccess.latest(q,true);
            require(retried!=null && retried.id()==refund.id() && task.refunds.getOrDefault(refused,0L)==held,
                    "repeated cancellation must not duplicate a refund or event");
            step++;since=ticks;
        }else if(step==10 && ticks-since==25){
            refused=null;
            IvCancellation.returnStock(buffers[0]);
            step++;since=ticks;
        }else if(step==11 && ticks-since==30) {
            var q=query(p,true);
            record("after refund "+FaultHistoryAccess.page(q,0,16).rows().stream().map(v->v.text().getString()).toList());
            require(task.done() && task.refunds.isEmpty() && FaultHistoryAccess.latest(q,true)==null,"acceptance");
            record("PASS " + expected() + " real refusal, material action, recovery, cancellation and actual refund");
            if(!REJECT) {done=true;return;}
            var caps=machines[0].getCoverContainer();
            require(machines[0].isWorkingEnabled(),"initial machine state");
            for(var side:Direction.values()) {
                if(caps.getCoverAtSide(side)!=null || !caps.canPlaceCoverOnSide(GTCovers.MACHINE_CONTROLLER,side))continue;
                if(!caps.placeCoverOnSide(side,GTItems.COVER_MACHINE_CONTROLLER.asStack(),GTCovers.MACHINE_CONTROLLER,p))continue;
                control=(MachineControllerCover)caps.getCoverAtSide(side);
                break;
            }
            require(control!=null, "cover");
            control.setControllerMode(ControllerMode.MACHINE);
            control.setMinRedstoneStrength(1);
            control.setInverted(true);
            step++;since=ticks;
        }else if(step==12 && ticks-since==30) {
            var q=query(p,true);
            var top=FaultHistoryAccess.summary(q);
            record("control off "+(top==null?"none":top.text().getString())+" working="+machines[0].isWorkingEnabled());
            require(!machines[0].isWorkingEnabled() && top!=null && top.active() && top.reason().equals("REDSTONE")
                    && FaultHistoryAccess.latest(q,true)==null,"control is not an outage");
            redstoneId=top.id();
            control.setInverted(false);
            step++;since=ticks;
        }else if(step==13 && ticks-since==30) {
            var top=FaultHistoryAccess.summary(query(p,true));
            require(machines[0].isWorkingEnabled() && top!=null && top.id()==redstoneId && !top.active(),"cover release");
            record("PASS redstone switch controlled the machine and released it "+top.text().getString());
            done=true;
        }
    }

    static void client(Minecraft mc) {
        if (ui==-2 && mc.player.containerMenu instanceof ModularUIContainer && mc.screen!=null) {
            int n=++regular;
            if (n==3) {
                mc.options.guiScale().set(2);
                GLFW.glfwSetWindowSize(mc.getWindow().getWindow(),960,600);
                GLFW.glfwPollEvents();mc.resizeDisplay();
            }
            if(n==11)mouse(mc,20,10);
            if(n==26)shot(mc,"normal");
            if(n==30)openHistory(mc);
            if(n==51) {
                var data=capture(mc,"empty");
                require(data!=null && data.getList("rows",10).isEmpty(),"no-demand history");
            }
            if(n==57) {mc.screen.onClose();ui=-3;}
            return;
        }
        if(ui==5 && mc.player.containerMenu instanceof ModularUIContainer && mc.screen!=null) {
            if(++framesInMenu==16) {
                shot(mc,"real-controller");
                mc.screen.onClose();
                ui=6;
            }
            return;
        }
        if (!(mc.screen instanceof ProductionScreen) || ui<2)return;
        int n=++wait;
        if(n==3){
            mc.options.guiScale().set(2);
            GLFW.glfwSetWindowSize(mc.getWindow().getWindow(),960,600);
            GLFW.glfwPollEvents();mc.resizeDisplay();
        }
        if(n==16){mouse(mc,20,10);press(mc,180,16);}
        if(n==39)capture(mc,"active");
        if(n==42)clickOp(mc,SELECT);
        if(n==61)capture(mc,"active-detail");
        if(n==65)clickOp(mc,ACTIONS);
        if(n==82){capture(mc,"material-actions");clickOp(mc,MATERIAL);}
        if(n==110) {
            shot(mc,"material");
            require(MaterialClient.active(),"material access");
            try {
                var page=(MaterialView)FaultHistoryScopeChecks.shared(MaterialClient.class,"page");
                record("material scoped=" +page.data().scoped()+" actual="+page.data().key());
                require(page.data().scoped() && selected.equals(page.data().key()),"selected key and order");
            } catch(Exception ex){throw new IllegalStateException(ex);}
            escape(mc);
        }
        if(n==124 && MaterialClient.active()) escape(mc);
        if(n==142){clickOp(mc,BACK);ui=3;}
        if(n==181) {
            var data=capture(mc,"recovered");
            require(data!=null && !data.getBoolean("active"),"recovered without reopening");
        }
        if(n==186) clickOp(mc,ACTIONS);
        if(n==207){capture(mc,"current-actions");clickOp(mc,CONTROL);ui=4;}
    }
}
