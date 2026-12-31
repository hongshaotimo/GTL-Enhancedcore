package com.gtl.enhancedcore.audit;

import static com.gtl.enhancedcore.audit.OrderTraceChecks.*;
import static com.gtl.enhancedcore.audit.OrderTraceMachineChecks.*;
import static com.gtl.enhancedcore.common.ordertrace.TraceView.*;
import appeng.api.networking.crafting.*;
import appeng.api.networking.security.IActionSource;
import appeng.menu.MenuOpener;
import appeng.menu.locator.MenuLocators;
import appeng.menu.me.crafting.CraftingStatusMenu;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.common.assembly.AssemblyManagerTeleport;
import com.gtl.enhancedcore.common.ordertrace.*;
import com.gtl.enhancedcore.common.recipe.iv.*;
import com.lowdragmc.lowdraglib.gui.modular.ModularUIContainer;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.*;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.EntityTeleportEvent;
import net.minecraftforge.registries.ForgeRegistries;
import org.gtlcore.gtlcore.mixin.ae2.gui.WidgetContainerAccessor;

/** Negative scenarios in the generated world. Each request uses the actual order packet and menu. */
final class OrderTraceGuardChecks {
    static TraceView saved;
    static int selected;
    static double size;
    static volatile int guard;
    static volatile boolean vetoed;
    static final List<BlockPos> wall = new ArrayList<>();
    static void send(TraceView v, int action) {
        TraceNetwork.request(v.menu(), v.session(), v.issues().getFirst().ref(), action);
    }
    static EditBox search(Minecraft mc) {
        return (EditBox) ((WidgetContainerAccessor)field(panel(mc),"widgets")).gtlcore$getWidgets().get("cpuSearch");
    }
    static void same(Minecraft mc) {
        require(mc.player.containerMenu instanceof CraftingStatusMenu && view(mc).order().equals(blockedOrder)
                && mc.player.distanceToSqr(first.getCenter())>1000,"original menu/order at " + frames);
    }
    static void check(Minecraft mc, String msg) {
        var alert=(Component)field(panel(mc),"alert");
        record("response "+alert);
        require(alert!=null && alert.getString().equals(text(msg).getString()),msg);
    }
    static void onTeleport(EntityTeleportEvent.TeleportCommand e) {
        if(guard==9 && e.getEntity() instanceof ServerPlayer) {vetoed=true;e.setCanceled(true);}
    }
    static void server(ServerPlayer p, ICraftingService service, IActionSource src) throws Exception {
        var level=p.serverLevel();
        switch(guard) {
            case 2 -> {
                var target=Class.forName("com.gtl.enhancedcore.common.ordertrace.TraceTarget");
                var allowed=target.getDeclaredMethod("allowed",ServerPlayer.class,ServerLevel.class,BlockPos.class);
                allowed.setAccessible(true);
                require((boolean)allowed.invoke(null,p,level,first),"accessible");
                var other=p.server.getLevel(net.minecraft.world.level.Level.NETHER);
                require(other!=null && !(boolean)allowed.invoke(null,p,other,first),"cross dimension");
                var never=new BlockPos(20001,82,20001);
                require(!(boolean)allowed.invoke(null,p,level,never) && level.getChunkSource().getChunkNow(1250,1250)==null,"unloaded");
                record("cross-dimension + nonresident target denied; no chunk creation");
                size=level.getWorldBorder().getSize();level.getWorldBorder().setSize(200);
                guard++;
            }
            case 4 -> {
                level.getWorldBorder().setSize(size);
                guard++;
            }
            case 6 -> {
                require(MenuOpener.open(CraftingStatusMenu.TYPE,p,MenuLocators.forPart(terminal)),"replace menu");
                var status=(CraftingStatusMenu)p.containerMenu;
                status.broadcastChanges();
                var serial=((com.gtl.enhancedcore.mixin.ordertrace.StatusAccess)status).trace$serials().get(classic);
                require(serial!=null,"native replacement");
                status.selectCpu(serial);
                p.setItemInHand(InteractionHand.OFF_HAND,new ItemStack(ForgeRegistries.ITEMS.getValue(GTLEnhancedcore.id("assembly_manager"))));
                MinecraftForge.EVENT_BUS.addListener(OrderTraceGuardChecks::onTeleport);
                guard++;
            }
            case 8 -> {
                var foot=first.north(3);
                require(AssemblyManagerTeleport.safeForOrder(level,p,foot,first),"floor");
                level.setBlock(foot.above(),Blocks.STONE.defaultBlockState(),2);
                require(!AssemblyManagerTeleport.safeForOrder(level,p,foot,first),"blocked head");
                level.setBlock(foot.above(),Blocks.AIR.defaultBlockState(),2);
                level.setBlock(foot.below(),Blocks.MAGMA_BLOCK.defaultBlockState(),2);
                require(!AssemblyManagerTeleport.safeForOrder(level,p,foot,first),"hot ground");
                level.setBlock(foot.below(),Blocks.POLISHED_ANDESITE.defaultBlockState(),2);
                require(AssemblyManagerTeleport.forOrder(level,p,first,machines[0].getFrontFacing(),x->false)==null,"restricted landing");
                record("stone overhead + magma below + denied landing rejected");
                guard++;
            }
            case 10 -> {
                for (var at : BlockPos.betweenClosed(first.offset(-4,-3,-4),first.offset(4,4,4))) {
                    if(level.isEmptyBlock(at)) {
                        wall.add(at.immutable());level.setBlock(at,Blocks.STONE.defaultBlockState(),2);
                    }
                }
                require(AssemblyManagerTeleport.forOrder(level,p,first,machines[0].getFrontFacing(),x->true)==null,"solid cube");
                guard++;
            }
            case 12 -> {
                for (var at : wall) level.setBlock(at,Blocks.AIR.defaultBlockState(),2);
                set(0,SLOT,ItemStack.EMPTY);
                guard++;
            }
            case 121 -> {
                set(0,415,patterns.getFirst().copy());
                guard=13;
            }
            case 14 -> {
                var state=level.getBlockState(first);
                level.setBlockAndUpdate(first,Blocks.AIR.defaultBlockState());
                level.setBlockAndUpdate(first,state);
                require(MetaMachine.getMachine(level,first)!=machines[0],"different holder");
                record("replaced same definition, same position");
                guard++;
            }
            case 16 -> {
                require(!classic.isBusy(),"native cancel");
                set(0,415,ItemStack.EMPTY);
                machines[1].setWorkingEnabled(false);
                record("old order cancelled; only source B remains");
                guard++;since=ticks;
            }
            case 17 -> {
                if(ticks-since>25) {
                    submit(p,service,src,0,16000);
                    guard++;
                }
            }
            case 18 -> {
                if(plans.get(3).isDone()) {
                    post(service,src,3,classic);guard++;since=ticks;
                }
            }
            case 19 -> {
                if(ticks-since>26) {
                    var status=(CraftingStatusMenu)p.containerMenu;
                    var serial=((com.gtl.enhancedcore.mixin.ordertrace.StatusAccess)status).trace$serials().get(classic);
                    require(serial!=null,"same CPU");
                    status.selectCpu(serial);
                    record("new receipts "+IvBuffers.jobs(buffers[1]).stream().map(j->j.save().getCompound("orderTrace").getUUID("order")).toList());
                    guard++;
                }
            }
            case 21 -> {
                require(MenuOpener.open(appeng.menu.me.crafting.CraftingCPUMenu.TYPE,p,MenuLocators.forBlockEntity(
                        level.getBlockEntity(POS.above()))),"direct native CPU");
                guard++;
            }
        }
    }
    static void client(Minecraft mc, int n) {
        switch(n) {
            case 40 -> {
                same(mc);
                selected=view(mc).selected();saved=view(mc);
                TraceNetwork.request(saved.menu(),saved.session(),-1,CONTROL);
            }
            case 52 -> {
                same(mc);check(mc,"expired");
                int other=saved.cpus().entrySet().stream().filter(e->e.getValue().severity()==NORMAL).findFirst().orElseThrow().getKey();
                ((CraftingStatusMenu)mc.player.containerMenu).selectCpu(other);
            }
            case 65 -> {
                require(!blockedOrder.equals(view(mc).order())&&view(mc).severity()==NORMAL&&view(mc).session()!=saved.session(),"other CPU");
                send(saved,CONTROL);
            }
            case 77 -> {
                require(mc.player.containerMenu instanceof CraftingStatusMenu && !panel(mc).open(),"old generation");
                search(mc).setValue("创律");
            }
            case 87 -> {
                shot(mc,"search");
                var hits=(List<?>)field(panel(mc),"hits");
                record("filtered markers "+hits);
                require(!hits.isEmpty(),"search results");
                var area=(net.minecraft.client.renderer.Rect2i)field(hits.getFirst(),"area");
                local(mc,area.getX()+5,area.getY()+4);
            }
            case 101 -> {
                same(mc);require(panel(mc).open(),"marker switches CPU");
                shot(mc,"marker");
                local(mc,190,169);
                local(mc,143,169);
            }
            case 114 -> {
                same(mc);
                require(panel(mc).open()&&view(mc).severity()==BLOCKED,"disabled controls");
                escape(mc);
                require(search(mc).getValue().equals("创律"),"search retained");
                search(mc).setValue("");
                record("marker selected correct order; disabled pause/cancel ignored; search retained");
            }
            case 122 -> local(mc,143,169);
            case 137 -> {
                inspect(mc);shot(mc,"paused");same(mc);
                require(view(mc).severity()==NORMAL && view(mc).issues().getFirst().reason().getString().equals(text("paused").getString()),"native pause");
                local(mc,143,169);
            }
            case 153 -> {
                same(mc);require(view(mc).severity()==BLOCKED,"unpause");
                saved=view(mc);guard=2;
            }
            case 173 -> {
                same(mc);inspect(mc);entry(mc);
                var i=view(mc).issues().getFirst();
                require(i.reason().getString().equals(text("denied").getString())&&i.actions()==0&&i.lines().isEmpty(),"private");
                send(saved,CONTROL);
            }
            case 186 -> {
                shot(mc,"denied");same(mc);guard=4;
            }
            case 205 -> {
                same(mc);require(view(mc).severity()==BLOCKED,"permission restored");
                saved=view(mc);guard=6;
            }
            case 225 -> {
                same(mc);require(view(mc).menu()!=saved.menu(),"fresh menu id");
                send(saved,TRAVEL);send(saved,PATTERN);
            }
            case 239 -> {
                same(mc);record("stale menu travel and pattern ignored");
                guard=8;
            }
            case 249 -> {
                require(guard==9,"veto ready");
                send(view(mc),TRAVEL);
            }
            case 262 -> {
                require(vetoed,"Forge event");same(mc);check(mc,"veto");
                guard=10;
            }
            case 277 -> {
                require(guard==11,"solid");send(view(mc),TRAVEL);
            }
            case 288 -> {
                same(mc);check(mc,"unsafe");saved=view(mc);
                guard=12;
            }
            case 307 -> {
                inspect(mc);same(mc);send(saved,PATTERN);
                var actual = view(mc).issues().getFirst();
                require(actual.lines().stream().anyMatch(l->l.text().getString().equals(text("slot_empty",187).getString()))
                        && (actual.actions() & CONTROL)!=0 && (actual.actions() & PATTERN)==0, "exact slot removed");
                record("original slot empty, controller retained and stale source disabled");
                guard=121;
            }
            case 323 -> {
                same(mc);
                require(view(mc).issues().getFirst().lines().stream().anyMatch(l->l.text().getString().contains("416")),"moved slot");
                entry(mc);send(view(mc),PATTERN);
            }
            case 343 -> {
                shot(mc,"moved");
                require(mc.player.containerMenu instanceof ModularUIContainer ui && ((MetaMachine)ui.getModularUI().holder).getPos().equals(source),"verified new slot");
                escape(mc);
            }
            case 367 -> {
                same(mc);saved=view(mc);
                guard=14;
            }
            case 391 -> {
                same(mc);inspect(mc);shot(mc,"replaced");
                require(view(mc).issues().stream().noneMatch(i->(i.actions()&CONTROL)!=0),"old control gone");
                send(saved,CONTROL);
            }
            case 403 -> { same(mc);send(saved,TRAVEL); }
            case 416 -> {
                same(mc);record("PASS target negatives + menu, CPU, pause + relocation");
                if(panel(mc).open()) escape(mc);
            }
            case 426 -> {same(mc);local(mc,190,169);}
            case 449 -> {
                require(!view(mc).cpus().values().stream().anyMatch(s->s.order().equals(blockedOrder)),"retired summary");
                guard=16;
            }
            case 544 -> {
                require(guard==20,"resubmitted");
                inspect(mc);var v=view(mc);
                require(!v.order().equals(blockedOrder) && v.product().equals(saved.product()) && v.severity()==BLOCKED &&
                        v.issues().stream().anyMatch(i->i.lines().stream().anyMatch(l->l.text().getString().contains(" 7 "))),"only new order");
                send(saved,CONTROL);
            }
            case 559 -> {
                require(mc.player.containerMenu instanceof CraftingStatusMenu && !panel(mc).open(),"old request denied");
                saved=view(mc);
                guard=21;
            }
            case 584 -> {
                inspect(mc);
                require(view(mc).order().equals(saved.order()) && view(mc).cpus().size()==1,"direct identity");
                shot(mc,"direct");entry(mc);
            }
            case 595 -> {
                shot(mc,"direct-check");
                require(panel(mc).open(),"direct detail");
                local(mc,42,144);
            }
            case 622 -> {
                require(mc.player.containerMenu instanceof ModularUIContainer ui &&
                        ((MetaMachine)ui.getModularUI().holder).getPos().equals(first.east(32)),"new machine only");
                escape(mc);
            }
            case 650 -> {
                require(mc.player.containerMenu instanceof appeng.menu.me.crafting.CraftingCPUMenu && panel(mc).open() &&
                        view(mc).order().equals(saved.order()),"direct return");
                record("PASS cancel, resubmit same on same CPU, new machine, direct panel and return");
                done=true;
            }
        }
    }
}
