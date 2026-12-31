package com.gtl.enhancedcore.audit;

import static com.gtl.enhancedcore.audit.OrderTraceChecks.*;
import static com.gtl.enhancedcore.audit.OrderTraceMachineChecks.*;

import appeng.menu.MenuOpener;
import appeng.menu.locator.MenuLocators;
import appeng.menu.me.crafting.CraftingStatusMenu;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gtl.enhancedcore.common.ordertrace.*;
import com.lowdragmc.lowdraglib.gui.modular.ModularUIContainer;
import dev.ftb.mods.ftbchunks.api.FTBChunksAPI;
import dev.ftb.mods.ftbchunks.api.FTBChunksProperties;
import dev.ftb.mods.ftbteams.api.property.PrivacyMode;
import dev.ftb.mods.ftblibrary.math.ChunkDimPos;
import java.nio.file.*;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/** Coordinates only two test roles, on a private loopback world. All GUI actions use game packets. */
final class OrderTraceLinkChecks {
    private static boolean guest, sent;
    private static int page, delay, claimed, connectedAt;
    private static boolean observedPower, pointerPrepared;
    private static TraceView before;
    private static Path message(String id) {
        require(RUN.matches("fieldnet[0-9]+") && dir.getParent().getParent().endsWith("_work"),"test name");
        return dir.getParent().resolve(RUN+"."+id);
    }
    private static boolean exists(String id) {return Files.isRegularFile(message(id));}
    private static void mark(String key,String value) throws Exception {
        Files.writeString(message(key),value,StandardOpenOption.CREATE_NEW);
    }
    static boolean ready(ServerPlayer host) {
        var other=host.server.getPlayerList().getPlayerByName("TraceGuest");
        if(other==null || !exists("host") || !exists("guest"))return false;
        if(ticks==0) {
            require(!host.hasPermissions(2) && !other.hasPermissions(2),"no OP");
            other.getAbilities().flying=true;other.onUpdateAbilities();
            other.teleportTo(host.serverLevel(),7.5,64,12.5,180,18);
            record("two non-OP players in isolated server");
        }
        return true;
    }
    static void second(ServerPlayer player) throws Exception {
        var other=player.server.getPlayerList().getPlayerByName("TraceGuest");
        require(MenuOpener.open(CraftingStatusMenu.TYPE,other,MenuLocators.forPart(terminal)),"guest status");
        mark("order",blockedOrder.toString());
        connectedAt = ticks;
        record("both status menus open");
    }
    // Revoke the guest's existing remote session through FTB's ordinary claim rules.
    static void server(ServerPlayer host) throws Exception {
        for(var m:machines) {
            var energy=m.getEnergyContainer();
            if(energy.getEnergyStored()<energy.getEnergyCapacity()/2)energy.changeEnergy(energy.getEnergyCapacity());
        }
        var running = machines[0].getRecipeLogic().isWorkingEnabled();
        if (running != observedPower || (ticks - connectedAt) % 80 == 0) {
            observedPower = running;
            record("A working=" + running + " hostMenu=" + host.containerMenu.getClass().getSimpleName()
                    + " after=" + (ticks - connectedAt));
            if (running && !exists("power")) mark("power","on");
        }
        if (!exists("opened") || exists("restricted")) return;
        var other=host.server.getPlayerList().getPlayerByName("TraceGuest");
        require(other!=null,"guest present");
        if(claimed==0) {
            require(other.containerMenu instanceof ModularUIContainer ui && ui.getModularUI().holder==machines[0],
                    "claim after guest opened actual controller");
            var manager=FTBChunksAPI.api().getManager();
            var data=manager.getOrCreateData(host);
            data.getTeam().setProperty(FTBChunksProperties.BLOCK_INTERACT_MODE,PrivacyMode.PRIVATE);
            var result=data.claim(host.createCommandSourceStack(),new ChunkDimPos(host.serverLevel(),first),false);
            record("FTB claim "+result.getResultId()+" host sees="+com.gtl.enhancedcore.common.grid.GridAccess.visible(host,host.serverLevel(),first)+
                    " guest sees="+com.gtl.enhancedcore.common.grid.GridAccess.visible(other,host.serverLevel(),first));
            require(result.isSuccess() && !com.gtl.enhancedcore.common.grid.GridAccess.visible(other,host.serverLevel(),first),
                    "private test claim");
            claimed=ticks;
        } else if(ticks>claimed+14) {
            require(other.containerMenu==other.inventoryMenu,"lease invalidated");
            require(MenuOpener.open(CraftingStatusMenu.TYPE,other,MenuLocators.forPart(terminal)),"guest reopens terminal");
            mark("restricted","yes");
            record("remote menu closed by FTB protection; reopened only local AE terminal");
        }
    }
    @OnlyIn(Dist.CLIENT)
    static void connect(Minecraft mc) throws Exception {
        guest=dir.endsWith("observer");
        int port=Integer.parseInt(Files.readString(message("port")).trim());
        require(port>=1024 && port<=65535 && mc.getConnection()==null,"loopback fixture");
        var address="127.0.0.1:"+port;
        record("test connection "+(guest?"guest":"host"));
        phase=1;
        ConnectScreen.startConnecting(mc.screen,mc,ServerAddress.parseString(address),new ServerData("Trace",address,false),false);
    }
    @OnlyIn(Dist.CLIENT)
    static void client(Minecraft mc) throws Exception {
        if(++frames==20) {
            first=new BlockPos(160,82,17);
            mark(guest?"guest":"host","ready");
            record("world ready");
        }
        require(frames<2800 && delay<600,"network timeout "+mc.screen+" stage="+page);
        if(frames<20 || !exists("order") || ++delay<10)return;
        if(blockedOrder==null)blockedOrder=UUID.fromString(Files.readString(message("order")).trim());
        switch(page) {
            case 0 -> {
                if(!(mc.player.containerMenu instanceof CraftingStatusMenu m) || !(mc.screen instanceof com.gtl.enhancedcore.client.ordertrace.TracePanel.Host)
                        || view(mc)==null || view(mc).cpus().size()!=3) return;
                var v=view(mc);
                if(!blockedOrder.equals(v.order())) {
                    if(!sent) {
                        m.selectCpu(v.cpus().entrySet().stream().filter(e->e.getValue().order().equals(blockedOrder)).findFirst().orElseThrow().getKey());
                        sent=true;
                    }
                    return;
                }
                inspect(mc);
                require(!loaded(mc) && v.severity()==TraceView.BLOCKED && v.issues().getFirst().actions()==7,"authorized order");
                mouse(mc,115,25);entry(mc);page++;delay=0;
            }
            case 1 -> {
                var v=view(mc);require(panel(mc).open(),"detail");
                shot(mc,"detail");
                if(!guest) mark("cap",v.session()+" "+v.issues().getFirst().ref());
                else {
                    if(!exists("cap")) {delay=0;return;}
                    var a=Files.readString(message("cap")).split(" ");
                    require(v.session()!=Long.parseLong(a[0]) && v.issues().getFirst().ref()!=Long.parseLong(a[1]),"per player refs");
                    TraceNetwork.request(v.menu(),v.session(),Long.parseLong(a[1]),TraceView.CONTROL);
                }
                page++;delay=0;
            }
            case 2 -> {
                if(guest) {
                    require(mc.player.containerMenu instanceof CraftingStatusMenu && view(mc).order().equals(blockedOrder),"guest remains");
                    var alert=(net.minecraft.network.chat.Component)field(panel(mc),"alert");
                    if(alert==null)return;
                    require(alert.getString().equals(TraceView.text("expired").getString()),"foreign ref rejected");
                    mark("ref","rejected");record("cross-player ref rejected");
                } else {
                    if(!exists("ref"))return;
                    local(mc,42,144);
                }
                page++;delay=0;
            }
            case 3 -> {
                if(guest) {
                    if(view(mc).severity()!=0) {
                        if(delay%100==0)inspect(mc);
                        return;
                    }
                    require(blockedOrder.equals(view(mc).order()) && panel(mc).open(),"guest recovered");
                    inspect(mc);mark("healthy","verified");
                } else {
                    if(!(mc.player.containerMenu instanceof ModularUIContainer m))return;
                    require(((MetaMachine)m.getModularUI().holder).getPos().equals(first) && !loaded(mc),"true controller");
                    if (!pointerPrepared) {
                        pointerPrepared = true;
                        mouse(mc,126,187);
                        delay=0;
                        return;
                    }
                    shot(mc,"remote");
                    click(mc,126,187);
                    record("remote power switch pressed with server-only target chunk");
                }
                page++;delay=0;
            }
            case 4 -> {
                if(guest) {
                    if(!exists("returned"))return;
                    shot(mc,"sync");
                    record("PASS observer sees recovery without reopening");
                    before=view(mc);
                    require(before.issues().getFirst().actions()==7,"guest actions");
                    record("live guest buttons before permission change "+field(panel(mc),"hits"));
                    local(mc,42,144);page=6;delay=0;
                } else {
                    if(!exists("healthy")) {
                        if (delay == 72) {
                            record("after power click server enabled=" + exists("power"));
                            shot(mc,"after-click");
                        }
                        return;
                    }
                    escape(mc);page++;delay=0;
                }
            }
            case 5 -> {
                if(!(mc.player.containerMenu instanceof CraftingStatusMenu) || view(mc)==null || view(mc).severity()!=0)return;
                require(panel(mc).open() && blockedOrder.equals(view(mc).order()),"native server return");
                inspect(mc);shot(mc,"sync");mark("returned","verified");
                record("PASS owner resumed correct order on dedicated");page=9;delay=0;
            }
            case 6 -> {
                if(!(mc.player.containerMenu instanceof ModularUIContainer m)) {
                    if(delay==60)record("after guest click "+mc.screen+" "+field(panel(mc),"alert"));
                    return;
                }
                require(((MetaMachine)m.getModularUI().holder).getPos().equals(first),"guest remote before claim");
                mark("opened","yes");page++;delay=0;sent=false;
            }
            case 7 -> {
                if(!exists("restricted") || !(mc.player.containerMenu instanceof CraftingStatusMenu m)
                        || !(mc.screen instanceof com.gtl.enhancedcore.client.ordertrace.TracePanel.Host)
                        || view(mc)==null || view(mc).cpus().values().stream().noneMatch(e->blockedOrder.equals(e.order())))return;
                var v=view(mc);
                if(!blockedOrder.equals(v.order())) {
                    if(!sent) {
                        m.selectCpu(v.cpus().entrySet().stream().filter(e->e.getValue().order().equals(blockedOrder)).findFirst().orElseThrow().getKey());
                        sent=true;
                    }
                    return;
                }
                inspect(mc);
                var issue=v.issues().getFirst();
                require(issue.actions()==0 && issue.ref()==0 && issue.lines().isEmpty()
                        && issue.reason().getString().equals(TraceView.text("denied").getString()),"no private data");
                entry(mc);
                TraceNetwork.request(v.menu(),v.session(),before.issues().getFirst().ref(),TraceView.CONTROL);
                page++;delay=0;
            }
            case 8 -> {
                require(mc.player.containerMenu instanceof CraftingStatusMenu && panel(mc).open(),"old action denied");
                if(field(panel(mc),"alert")==null)return;
                shot(mc,"denied");
                mark("secure","yes");record("PASS actual claim revocation, old ref rejected, details removed");done=true;
            }
            case 9 -> {
                if(!exists("secure"))return;
                require(blockedOrder.equals(view(mc).order()) && view(mc).issues().getFirst().actions()==7,"owner retains controller");
                record("PASS claim owner still authorized");done=true;
            }
        }
    }
}
