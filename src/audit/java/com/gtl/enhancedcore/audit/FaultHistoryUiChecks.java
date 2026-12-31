package com.gtl.enhancedcore.audit;

import static com.gtl.enhancedcore.audit.OrderTraceChecks.*;
import static com.gtl.enhancedcore.audit.OrderTraceMachineChecks.*;
import static com.gtl.enhancedcore.audit.FaultHistoryChecks.*;
import static com.gtl.enhancedcore.audit.FaultHistoryChecks.field;
import static com.gtl.enhancedcore.common.faulthistory.FaultProtocol.Action.*;

import appeng.api.config.Actionable;
import appeng.api.orientation.RelativeSide;
import appeng.blockentity.networking.WirelessAccessPointBlockEntity;
import appeng.core.definitions.*;
import appeng.items.tools.powered.WirelessTerminalItem;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.client.materialtrace.MaterialClient;
import com.gtl.enhancedcore.client.production.ProductionScreen;
import com.gtl.enhancedcore.common.faulthistory.*;
import com.gtl.enhancedcore.common.faulthistory.FaultProtocol.Action;
import com.gtl.enhancedcore.common.grid.GridInsights;
import com.gtl.enhancedcore.common.production.ProductionMeter;
import com.lowdragmc.lowdraglib.gui.modular.ModularUIContainer;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.core.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.registries.ForgeRegistries;
import org.lwjgl.glfw.GLFW;

/** Actual clicks on native tabs and rows. The audit has no method for injecting a history packet. */
final class FaultHistoryUiChecks {
    private static final BlockPos AP = new BlockPos(167,82,14);
    private static boolean installed;
    private static String selectedRecipe, selectedSlot;
    private static boolean selectionChecked;
    static void rename(int machine, String name) throws Exception {
        var profile = Class.forName("com.gtl.enhancedcore.common.grid.GridProfile").getDeclaredMethod("of", MetaMachine.class);
        profile.setAccessible(true);
        Object state = profile.invoke(null, machines[machine]);
        var save = Class.forName("com.gtl.enhancedcore.common.grid.GridStatus").getDeclaredMethod(
                "save", MetaMachine.class, long.class, String.class, boolean.class, String.class, String.class);
        save.setAccessible(true);
        require("saved".equals(save.invoke(null, machines[machine], (long)field(state,"revision"), name,false,"","")), "name");
        record("name " + GridInsights.customName(machines[machine]));
    }
    static void before(ServerPlayer p) throws Exception {
        if (step != 2 || installed) return;
        var level=p.serverLevel();
        require(level.isEmptyBlock(AP),"empty test wireless point");
        level.setBlockAndUpdate(AP, AEBlocks.WIRELESS_ACCESS_POINT.block().defaultBlockState());
        var access=(WirelessAccessPointBlockEntity)level.getBlockEntity(AP);
        var back=AP.relative(access.getOrientation().getSide(RelativeSide.BACK));
        cable(level,back);
        for (int x=back.getX();x<=169;x++)if(!AP.equals(new BlockPos(x,back.getY(),back.getZ())))
            cable(level,new BlockPos(x,back.getY(),back.getZ()));
        for(int y=Math.min(back.getY(),82);y<=Math.max(back.getY(),82);y++)cable(level,new BlockPos(169,y,back.getZ()));
        for(int z=back.getZ();z<=16;z++)cable(level,new BlockPos(169,82,z));
        cable(level,new BlockPos(168,82,16));
        if(back.getX()<167) {
            cable(level,back.above());
            for(int x=back.getX();x<=169;x++)cable(level,new BlockPos(x,back.getY()+1,back.getZ()));
        }
        installed=true;
        rename(0,"精密加工线 · 01");
        rename(1,"精密加工线 · 02 · 东区高纯合金零部件与低温备料专用车床");
        record("point back " + back);
    }
    static void equip(ServerPlayer p) {
        var access=(WirelessAccessPointBlockEntity)p.serverLevel().getBlockEntity(AP);
        require(access.isActive() && access.getGrid()==storage.getGrid(),"wireless access point");
        var wireless=AEItems.WIRELESS_TERMINAL.stack();
        WirelessTerminalItem.LINKABLE_HANDLER.link(wireless,GlobalPos.of(p.level().dimension(),AP));
        var terminal=(WirelessTerminalItem)wireless.getItem();
        terminal.injectAEPower(wireless,10000,Actionable.MODULATE);
        p.getInventory().setItem(16,wireless);
        require(terminal.getLinkedGrid(wireless,p.serverLevel(),p)==storage.getGrid(),"wireless peer");
        record("real AE terminal ready");
    }
    static void arm(ServerPlayer p) throws Exception {
        rename(0,"精密加工线 · 01（已改名）");
        require(!ProductionMeter.watching(machines[0]),"unattended");
    }
    static void after(ServerPlayer p) {
        if(action==3) {equip(p);action=4;}
        if(action==5) {
            p.setItemInHand(InteractionHand.OFF_HAND,new ItemStack(ForgeRegistries.ITEMS.getValue(GTLEnhancedcore.id("assembly_manager"))));
            record("holding manager");
            action=6;
        }
        if(action==7) {
            if(p.distanceToSqr(machines[1].getPos().getCenter())<64){
                record("PASS manager traveled to ranked target " + p.position()+" sampleKept="+ProductionMeter.watching(machines[0]));
                action=8;
            }
        }
    }
    private static void size(Minecraft mc, int w, int h, int scale) {
        mc.options.guiScale().set(scale);
        GLFW.glfwSetWindowSize(mc.getWindow().getWindow(),w,h);
        GLFW.glfwPollEvents();mc.resizeDisplay();
    }
    static Object view(Minecraft mc) {
        return mc.screen instanceof ProductionScreen ? field(mc.screen,"faults") : field(part(mc,FaultPanel.class),"view");
    }
    static void select(Minecraft mc, Action act, int index) {
        for(Object cell:(List<?>)field(view(mc),"cells")) {
            if(field(cell,"action")!=act || (int)field(cell,"arg")!=index) continue;
            int x=(int)field(cell,"x")+(int)field(cell,"w")/2, y=(int)field(cell,"y")+(int)field(cell,"h")/2;
            record("click "+act+" "+index+" at "+x+","+y);
            if(mc.screen instanceof ProductionScreen)press(mc,x+9,y+31);
            else press(mc,x,y);
            return;
        }
        record("Missing " + act + " index " + index+" tab=" + field(view(mc),"tab"));
        if(!RUN.contains("probe"))throw new AssertionError("missing "+act);
    }
    static void clickOp(Minecraft mc, Action op) {select(mc,op,0);}
    static void client(Minecraft mc) {
        if(action==8){record("PASS actual UI, stored evidence and real actions");done=true;return;}
        if (action==7 && mc.screen!=null && wait>640) {
            capture(mc,"travel-result");
            throw new AssertionError("travel failed");
        }
        if(mc.screen==null)return;
        int n=++wait;
        if(action==0 || action==3 || action==4){
            if(!(mc.player.containerMenu instanceof ModularUIContainer))return;
            if(n==4)size(mc,960,600,2);
            if(n==12)mouse(mc,35,21);
            if(n==28)shot(mc,"controller");
            if(n==32)openHistory(mc);
            if(n==51)capture(mc,"list");
            if(n==56)clickOp(mc,SELECT);
            if(n==68)capture(mc,"detail");
            if(n==72)clickOp(mc,ORDER);
            if(n==86){capture(mc,"no-terminal");require(!MaterialClient.active(),"terminal denied");action=3;}
            if(n==99)clickOp(mc,ACTIONS);
            if(n==112)capture(mc,"local-actions");
            if(n==115)clickOp(mc,PARALLEL);
            if(n==130)capture(mc,"batch");
            if(n==135)clickOp(mc,BACK);
            if(n==149)clickOp(mc,ORDER);
            if(n==172){
                record("returned to order active="+MaterialClient.active());
                shot(mc,"order");
                if(MaterialClient.active())escape(mc);
                else if(!RUN.contains("probe"))throw new AssertionError("return to order");
            }
            if(n==192){
                if(MaterialClient.active()) escape(mc);
                else capture(mc,"return");
            }
            if(n==206)clickOp(mc,PATTERN);
            if(n==226){shot(mc,"pattern");record("pattern holder " + ((ModularUIContainer)mc.player.containerMenu).getModularUI().holder.getClass());}
            if(n==230){mc.screen.onClose();action=1;wait=0;}
        }else if(action>=2 && mc.screen instanceof ProductionScreen){
            if(n==18)shot(mc,"meter");
            if(!selectionChecked && n>18){
                if(n==22)press(mc,184,55);
                if(n==43){
                    require((int)field(mc.screen,"page")==2 && !((List<?>)field(mc.screen,"filtered")).isEmpty(),"pattern catalog");
                    press(mc,77,63);
                }
                if(n==65 || n==124){
                    var check=((CompoundTag)field(mc.screen,"data")).getCompound("check");
                    var id=check.getString("recipe");
                    var slot=check.getString("slot");
                    require((int)field(mc.screen,"page")==0 && !(boolean)field(mc.screen,"history")
                            && check.getString("source").equals("pattern") && !id.isEmpty() && !slot.isEmpty(),
                            "selected recipe at "+n+" "+id+" "+slot+" "+check.getString("source"));
                    if(n==65){
                        selectedRecipe=id;selectedSlot=slot;
                        press(mc,180,16);
                    }else{
                        require(id.equals(selectedRecipe) && slot.equals(selectedSlot),"pattern retained");
                        record("PASS selected pattern retained before sampling "+id+" "+slot);
                        selectionChecked=true;
                        wait=18;
                    }
                }
                if(n==92){
                    require((boolean)field(mc.screen,"history"),"history above selected pattern");
                    escape(mc);
                }
                return;
            }
            if(n==23)press(mc,110,16);
            if(n==33)press(mc,42,39);
            if(n==59){shot(mc,"sample-start");press(mc,180,16);}
            if(n==77)capture(mc,"meter-list");
            if(n==79)clickOp(mc,PARALLEL);
            if(n==95)capture(mc,"minute");
            if(n==99)escape(mc);
            if(n==109)clickOp(mc,FILTER);
            if(n==119)clickOp(mc,RANK);
            if(n==151)capture(mc,"rank");
            if(n==156) {
                mouse(mc,(mc.screen.width-310)/2+36,(mc.screen.height-228)/2+83);
            }
            if(n==164)capture(mc,"hover");
            if(n==168){mouse(mc,12,12);clickOp(mc,FILTER);}
            if(n==202)capture(mc,"unresolved");
            if(n==207)clickOp(mc,FILTER);
            if(n==242)select(mc,SORT,1);
            if(n==277)capture(mc,"count");
            if(n==280)select(mc,SORT,0);
            if(n==315)size(mc,640,480,2);
            if(n==330) {
                var page = capture(mc,"narrow-rank");
                require(page != null && page.getList("rows",10).size()==2, "two network incidents");
                for (var row : page.getList("rows",10)) {
                    var c = net.minecraft.network.chat.Component.Serializer.fromJson(((CompoundTag)row).getString("c2"));
                    require(c.getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents t
                            && t.getArgs()[0].toString().equals("1"), "one outage per device " + c);
                }
            }
            if(n==332)clickOp(mc,SELECT);
            if(n==346){
                var page = capture(mc,"selected");
                require(page!=null && page.getBoolean("remote") && !page.getBoolean("filter")
                        && page.getList("rows",10).size()==1,"rank filter independent of home");
            }
            if(n==350)clickOp(mc,SELECT);
            if(n==368)capture(mc,"narrow-detail");
            if(n==372)clickOp(mc,BACK);
            if(n==384)clickOp(mc,BACK);
            if(n==396){capture(mc,"rank-return");size(mc,1280,720,3);}
            if(n==410){capture(mc,"wide-rank");clickOp(mc,BACK);}
            if(n==421){
                var page = capture(mc,"filter-return");
                require(page!=null && !page.getBoolean("remote") && page.getBoolean("filter")
                        && page.getList("rows",10).isEmpty(),"home filter restored");
                record("PASS independent filters restored after rank and other device");
                press(mc,110,16);
            }
            if(n==434){
                shot(mc,"sample-return");
                var data=(CompoundTag)field(mc.screen,"data");
                record("sample ticks after history="+data.getCompound("sample").getInt("ticks"));
                require(data.getCompound("sample").getInt("ticks")>250,"meter remained active");
                action=5;
            }
            if(n==454)press(mc,181,15);
            if(n==467)clickOp(mc,RANK);
            if(n==490)capture(mc,"rank-resume");
            if(n==501)clickOp(mc,SELECT);
            if(n==516)clickOp(mc,SELECT);
            if(n==538)clickOp(mc,ACTIONS);
            if(n==555)capture(mc,"travel");
            if(n==563){action=7;clickOp(mc,TRAVEL);}
        }
    }
}
