package com.gtl.enhancedcore.audit;

import static com.gtl.enhancedcore.audit.OrderTraceChecks.*;
import static com.gtl.enhancedcore.audit.MaterialUiChecks.*;
import static com.gtl.enhancedcore.common.materialtrace.MaterialView.*;
import appeng.api.config.Actionable;
import appeng.api.orientation.RelativeSide;
import appeng.api.networking.security.IActionSource;
import appeng.api.parts.*;
import appeng.api.stacks.*;
import appeng.blockentity.networking.WirelessAccessPointBlockEntity;
import appeng.client.gui.AEBaseScreen;
import appeng.client.gui.me.common.*;
import appeng.core.definitions.*;
import appeng.items.tools.powered.WirelessTerminalItem;
import appeng.menu.MenuOpener;
import appeng.menu.locator.MenuLocators;
import appeng.menu.me.common.MEStorageMenu;
import com.gtl.enhancedcore.client.materialtrace.MaterialClient;
import com.gtl.enhancedcore.common.materialtrace.*;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.core.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.*;
import net.minecraftforge.registries.ForgeRegistries;
import org.gtlcore.gtlcore.integration.ae2.throughput.*;
import org.lwjgl.glfw.GLFW;

final class MaterialTerminalChecks {
    private static final BlockPos AP=POS.east(4).south(2);
    private static ThroughputMonitorTerminalPart part;
    private static final BlockPos OTHER = POS.west(4).south(3);
    private static final AEKey BUCKET=AEItemKey.of(Items.WATER_BUCKET);
    private static long selected;
    private static void link(ServerPlayer p, int slot, BlockPos pos) {
        var stack=new ItemStack(item(terminals[0]));
        WirelessTerminalItem.LINKABLE_HANDLER.link(stack,GlobalPos.of(p.serverLevel().dimension(),pos));
        ((WirelessTerminalItem)stack.getItem()).injectAEPower(stack,10000,Actionable.MODULATE);
        p.getInventory().setItem(slot,stack);
    }
    private static volatile int stage;
    private static int age, since, tries;
    private static boolean expanded;
    private static AEKey frozen, specific;
    private static int example;
    private static final Item[] examples={Items.CRAFTING_TABLE,Items.STICK,Items.CHEST,Items.SHIELD,Items.TORCH,Items.CAMPFIRE};
    private static int mx,my;
    private static final String[] terminals={"ae2:wireless_terminal","ae2:wireless_crafting_terminal",
            "ae2wtlib:wireless_universal_terminal","gtlcore:wireless_throughput_monitor_terminal"};
    private static Item item(String id) { return Objects.requireNonNull(ForgeRegistries.ITEMS.getValue(new ResourceLocation(id))); }
    private static void setup(ServerPlayer p) {
        var level=p.serverLevel();
        level.setBlockAndUpdate(AP,AEBlocks.WIRELESS_ACCESS_POINT.block().defaultBlockState());
        var access=(WirelessAccessPointBlockEntity)level.getBlockEntity(AP);
        var back=AP.relative(access.getOrientation().getSide(RelativeSide.BACK));
        for (int z=9;z<=back.getZ();z++) {
            var pos=new BlockPos(back.getX(),back.getY(),z);
            if (!pos.equals(AP)) OrderTraceMachineChecks.cable(level,pos);
            OrderTraceMachineChecks.cable(level,pos.east());
        }
        if(back.getY()!=64) OrderTraceMachineChecks.cable(level,new BlockPos(back.getX()+1,back.getY(),8));
        var base=POS.south();
        part=(ThroughputMonitorTerminalPart)PartHelper.setPart(level,base,Direction.EAST,p,
                (IPartItem<?>)item("gtlcore:throughput_monitor_terminal"));
        require(part!=null,"throughput monitor");
        for (int i=0; i<terminals.length;i++) {
            var stack=new ItemStack(item(terminals[i]));
            if(i==2) {
                var names=de.mari_023.ae2wtlib.wut.WUTHandler.wirelessTerminals.keySet();
                String key=names.stream().filter(a->a.toLowerCase(Locale.ROOT).contains("crafting")).findFirst().orElseThrow();
                stack.getOrCreateTag().putBoolean(key,true);
                stack.getOrCreateTag().putString("currentTerminal",key);
            }
            WirelessTerminalItem.LINKABLE_HANDLER.link(stack,GlobalPos.of(level.dimension(),AP));
            ((WirelessTerminalItem)stack.getItem()).injectAEPower(stack,10000,Actionable.MODULATE);
            p.getInventory().setItem(12+i,stack);
        }
        level.setBlockAndUpdate(OTHER,AEBlocks.WIRELESS_ACCESS_POINT.block().defaultBlockState());
        var access2=(WirelessAccessPointBlockEntity)level.getBlockEntity(OTHER);
        var back2=OTHER.relative(access2.getOrientation().getSide(RelativeSide.BACK));
        level.setBlockAndUpdate(back2,AEBlocks.CREATIVE_ENERGY_CELL.block().defaultBlockState());
        stock.put(WATER,84000000L);stock.put(INPUT,16000000L);
        record("test point "+AP+" back="+back+" part="+part.getGridNode());
    }
    private static void open(ServerPlayer p,int index) {
        var stack=p.getInventory().getItem(12+index);
        var t=(WirelessTerminalItem)stack.getItem();
        require(t.getLinkedGrid(stack,p.serverLevel(),p)==storage.getGrid(),"linked "+index);
        if (index==3) require(ThroughputMonitorTerminalMenu.openWireless(p,MenuLocators.forInventorySlot(12+index),false),"wireless monitor");
        else if (t instanceof de.mari_023.ae2wtlib.wut.ItemWUT wut)
            require(wut.open(p,stack,MenuLocators.forInventorySlot(12+index),false),"universal");
        else require(t.openFromInventory(p,12+index),"wireless "+index);
        record("opened "+terminals[index]+" -> "+p.containerMenu.getClass());
    }
    static void server(ServerPlayer p,IActionSource src) throws Exception {
        if(step==2 && ticks>75) {setup(p);step++;since=ticks;return;}
        if (step<3) return;
        if (step==3 && ticks>since+35) {
            var ap=(WirelessAccessPointBlockEntity)p.serverLevel().getBlockEntity(AP);
            require(ap.isActive() && ap.getGrid()==storage.getGrid()&&part.getGridNode().isActive(),"online");
            open(p,0);step++;stage=1;
        }
        if (step>=4 && stage>=10) {
            var root=storage.getGrid().getStorageService().getInventory();
            long extracted=root.extract(WATER,1000,Actionable.MODULATE,src);
            if(extracted>0)root.insert(WATER,extracted,Actionable.MODULATE,src);
        }
        if (stage==3||stage==6||stage==9) {
            int index=stage/3;
            open(p,index);
            stage++;
        } else if (stage==14) {
            ThroughputMonitorTerminalMenu.open(p,part);stage=15;
        } else if (stage==19) {
            p.closeContainer();
            p.serverLevel().setBlockAndUpdate(p.blockPosition().below(),net.minecraft.world.level.block.Blocks.STONE.defaultBlockState());
            p.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
            for (int i=0;i<terminals.length;i++)p.getInventory().setItem(12+i, ItemStack.EMPTY);
            var second=(WirelessAccessPointBlockEntity)p.serverLevel().getBlockEntity(OTHER);
            require(second.isActive() && second.getGrid()!=storage.getGrid(),"second grid");
            stage=20;
        } else if (stage==23) {
            link(p,12,AP);
            link(p,13,OTHER);
            link(p,14,AP);
            stage=24;
        } else if (stage==30) {
            var ap=(WirelessAccessPointBlockEntity)p.serverLevel().getBlockEntity(OTHER);
            MaterialBridgeChecks.check(ap.getGrid());
            record("PASS terminal variants");done=true;
        }
    }
    private static void advance() {stage++;age=0;}
    private static void recipes(boolean fluid) {
        var runtime=mezz.jei.common.Internal.getJeiRuntime();
        var factory=runtime.getJeiHelpers().getFocusFactory();
        if (fluid) runtime.getRecipesGui().show(factory.createFocus(mezz.jei.api.recipe.RecipeIngredientRole.INPUT,
                mezz.jei.api.forge.ForgeTypes.FLUID_STACK,
                new net.minecraftforge.fluids.FluidStack(net.minecraft.world.level.material.Fluids.WATER,1000)));
        else {
            require(example<examples.length,"visible recipe with alternatives");
            var stack=new ItemStack(examples[example++]);
            record("query registered JEI recipe "+stack);
            runtime.getRecipesGui().show(factory.createFocus(mezz.jei.api.recipe.RecipeIngredientRole.OUTPUT,
                    mezz.jei.api.constants.VanillaTypes.ITEM_STACK,stack));
        }
    }
    private static boolean focusSlot(Minecraft mc, boolean fluid) {
        if (!(mc.screen instanceof mezz.jei.gui.recipes.RecipesGui gui))return false;
        for(int y=18;y<mc.screen.height-8;y+=7)for(int x=10;x<mc.screen.width-8;x+=7) {
            var layout=gui.getRecipeLayoutUnderMouse(x,y);
            if (layout.isEmpty()) continue;
            var slot=layout.get().getRecipeLayout().getSlotUnderMouse(x,y);
            if (slot.isEmpty())continue;
            var view=slot.get().slot();
            if (fluid) {
                var shown=view.getDisplayedIngredient(mezz.jei.api.forge.ForgeTypes.FLUID_STACK);
                if(shown.isEmpty() || !WATER.equals(AEFluidKey.of(shown.get().getFluid(),shown.get().getTag()))
                        || view.getAllIngredients().limit(2).count()>1)continue;
            } else {
                var choices=view.getIngredients(mezz.jei.api.constants.VanillaTypes.ITEM_STACK)
                        .filter(i->!i.isEmpty() && i.getDamageValue()!=32767).map(AEItemKey::of).distinct().limit(2).toList();
                if(choices.size()<2)continue;
            }
            mouse(mc,x,y);record("JEI recipe slot "+x+","+y+" fluid="+fluid);
            return true;
        }
        return false;
    }
    static void client(Minecraft mc) {
        if (stage==0) return;
        if (++age>200) {shot(mc,"timeout-"+stage);throw new AssertionError(stage+" "+mc.screen+" "+summary());}
        if (age==10 && (stage==12 || stage==17)) mouse(mc,1,1);
        if (age<15) return;
        if ((stage==1||stage==4||stage==7)&&mc.screen instanceof MEStorageScreen<?> screen && !MaterialClient.active()) {
            if(stage==1)logKeys(mc);
            shot(mc,"host-"+stage);
            for(var slot:screen.getMenu().slots)if(slot instanceof RepoSlot s && s.getEntry()!=null && WATER.equals(s.getEntry().getWhat())) {
                mouse(mc,screen.getGuiLeft()+slot.x+7,screen.getGuiTop()+slot.y+7);advance();return;
            }
            return;
        }
        if ((stage==2||stage==5||stage==8)) {
            if(!MaterialClient.active()) {
                if(++tries>2) {shot(mc,"denied-"+stage);throw new AssertionError("query refused "+stage);}
                trigger(mc);age=0;return;
            }
            tries=0;
            if(!at(Tab.HOLDINGS))return;
            require(page().data().key().equals(WATER),"fluid key");
            take(mc,"wireless-"+stage);escape(mc);advance();
        } else if((stage==10||stage==15) && mc.screen instanceof MaterialClient.Monitor monitor && !MaterialClient.active()) {
            var ae=(AEBaseScreen<?>)mc.screen;
            var key=monitor.material$row(54);
            if(key==null)return;
            mx=ae.getGuiLeft()+36; my=ae.getGuiTop()+54;
            if (!expanded) {
                var screen=(org.gtlcore.gtlcore.client.ae2.wireless.ThroughputMonitorTerminalScreen)ae;
                screen.gtlcore$setJeiSearchText(key.getDisplayName().getString());
                click(mc,ae.getGuiLeft()+18,my);
                require(((Set<?>)field(ae,"expandedKeys")).contains(key) && !MaterialClient.active(),"original expand");
                expanded=true;age=0;return;
            }
            mouse(mc,mx,my);
            mc.screen.keyPressed(GLFW.GLFW_KEY_LEFT_SHIFT,1,0);
            require(monitor.material$frozen(),"freeze");
            frozen=key;advance();
        } else if(stage==11||stage==16) {
            shot(mc,"frozen-"+stage);click(mc,mx,my);advance();
        } else if((stage==12||stage==17) && at(Tab.HOLDINGS)) {
            require(page().data().key().equals(frozen),"real frozen row");
            mouse(mc,1,1); take(mc,"live-"+stage);escape(mc);advance();
        } else if((stage==13||stage==18) && !MaterialClient.active()) {
            var monitor=(MaterialClient.Monitor)mc.screen;
            require(monitor.material$frozen() && frozen.equals(monitor.material$row(54)),"unchanged frozen selection");
            mc.screen.keyReleased(GLFW.GLFW_KEY_LEFT_SHIFT,1,0);
            require(!monitor.material$frozen(),"release");
            var screen=(org.gtlcore.gtlcore.client.ae2.wireless.ThroughputMonitorTerminalScreen)mc.screen;
            var search=(net.minecraft.client.gui.components.EditBox)field(screen,"searchField");
            require(search.getValue().equals(frozen.getDisplayName().getString())
                    && ((Set<?>)field(screen,"expandedKeys")).contains(frozen),"filter and expansion retained");
            click(mc,screen.getGuiLeft()+18,my);
            require(!((Set<?>)field(screen,"expandedKeys")).contains(frozen),"original collapse");
            screen.gtlcore$setJeiSearchText("");
            expanded=false;
            record("PASS throughput "+stage+" original expand, JEI query, frozen icon, return, collapse");advance();
        } else if (stage==20 && mc.screen==null) {
            mc.setScreen(new net.minecraft.client.gui.screens.inventory.InventoryScreen(mc.player));
            filter(BUCKET); advance();
        } else if(stage==21 && age>=25) {
            require(hover(mc,BUCKET),"JEI bucket");trigger(mc);advance();
        } else if(stage==22 && (long)read(MaterialClient.class,"expecting")==0) {
            require(page()==null && BUCKET.equals(read(MaterialClient.class,"pending")),"preserve selected item, no access");
            shot(mc,"no-access");record("unauthorized JEI selection held; no network");advance();
        } else if(stage==24 && age>=24) {
            require(hover(mc,BUCKET),"JEI inventory bucket");trigger(mc);advance();
        } else if(stage==25 && at(Tab.CHOOSE)) {
            require(page().data().rows().size()==2 && BUCKET.equals(page().data().key()),"two distinct grids");
            take(mc,"choose");press(mc,tr("wireless",13).getString());advance();
        } else if(stage==26 && at(Tab.HOLDINGS)) {
            require(BUCKET.equals(page().data().key()) && page().data().stock()==0,"water bucket is not water");
            selected=page().data().generation();
            take(mc,"bucket");escape(mc);advance();
        } else if(stage==27 && !MaterialClient.active()) {
            mezz.jei.common.Internal.getJeiRuntime().getIngredientFilter().setFilterText("@minecraft "+WATER.getDisplayName().getString());advance();
        } else if(stage==28 && age>=26) {
            if (hover(mc,WATER)) { trigger(mc);advance(); }
            else { recipes(true); stage=41;age=0; }
        } else if(stage==41 && age>=25) {
            require(focusSlot(mc,true),"registered JEI water fluid");
            trigger(mc);stage=29;age=0;
        } else if(stage==29 && at(Tab.CHOOSE)) {
            require(WATER.equals(page().data().key()) && page().data().rows().size()==2,"JEI selected real water");
            press(mc,tr("wireless",13).getString());stage=31;age=0;
        } else if(stage==31 && at(Tab.HOLDINGS)) {
            var data=page().data();
            require(data.generation()==selected && WATER.equals(data.key()) && data.stock()==84000000L,"same selected grid and fluid");
            take(mc,"jei-fluid");escape(mc);advance();
        } else if (stage==32 && !MaterialClient.active()) {
            recipes(false);advance();
        } else if (stage==33 && age>=25) {
            if(!focusSlot(mc,false)) {recipes(false);age=0;return;}
            trigger(mc);advance();
        } else if(stage==34 && MaterialClient.active() && page()==null) {
            var choices=(java.util.List<?>)field(content(),"choices");
            require(choices.size()>=2,"JEI alternatives");
            specific=(AEKey)choices.get(1);
            record("JEI variants "+choices.size()+" second="+specific);
            shot(mc,"variants");
            press(mc,specific.getDisplayName().getString());
            advance();
        } else if(stage==35 && at(Tab.CHOOSE)) {
            require(specific.equals(page().data().key()),"chosen variant key");
            press(mc,tr("wireless",14).getString());advance();
        } else if(stage==36 && at(Tab.HOLDINGS)) {
            require(page().data().generation()!=selected && specific.equals(page().data().key()),"explicit second grid");
            take(mc,"alternative");
            record("PASS registered recipe variants, selected second of two wireless networks");
            stage=30;
        }
    }
}
