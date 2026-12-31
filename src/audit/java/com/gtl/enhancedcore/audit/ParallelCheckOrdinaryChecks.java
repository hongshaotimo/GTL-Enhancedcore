package com.gtl.enhancedcore.audit;

import static com.gtl.enhancedcore.audit.OrderTraceChecks.*;
import static com.gtl.enhancedcore.audit.OrderTraceMachineChecks.*;
import static com.gtl.enhancedcore.audit.ParallelCheckClientChecks.*;
import com.gregtechceu.gtceu.api.gui.fancy.FancyMachineUIWidget;
import com.gregtechceu.gtceu.api.machine.*;
import com.gregtechceu.gtceu.api.machine.feature.*;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableElectricMultiblockMachine;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;
import com.gregtechceu.gtceu.api.recipe.RecipeHelper;
import com.gtl.enhancedcore.common.recipe.iv.IvBuffers;
import com.gregtechceu.gtceu.common.item.IntCircuitBehaviour;
import com.gregtechceu.gtceu.common.machine.multiblock.part.ItemBusPartMachine;
import com.gtl.enhancedcore.common.parallelcheck.*;
import com.lowdragmc.lowdraglib.gui.modular.ModularUIContainer;
import java.lang.reflect.Method;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraftforge.registries.ForgeRegistries;

/** Actual ordinary buses and a native GT single-block lathe, after the same-controller comparison. */
final class ParallelCheckOrdinaryChecks {
    static final boolean RUNNING=RUN.startsWith("fieldparallelui");
    static WorkableTieredMachine single;
    static ItemBusPartMachine input,output;
    static SimpleTieredMachine bender;
    static volatile boolean switchMachine;
    private static volatile int elapsed;
    static int clientAge=-1, began;
    private static final boolean[] seen=new boolean[3];
    static MetaMachine place(ServerPlayer p,BlockPos pos,String id) {
        var level=p.serverLevel();
        level.setBlock(pos,block(id).defaultBlockState(),2|16);
        var machine=MetaMachine.getMachine(level,pos);
        if(machine instanceof IMachineLife life)life.onMachinePlaced(p,ItemStack.EMPTY);
        return machine;
    }
    static void build(ServerPlayer p) {
        if(!RUNNING)return;
        var pos=machines[1].getPos();
        input=(ItemBusPartMachine)place(p,pos.east(2),"gtceu:iv_input_bus");
        output=(ItemBusPartMachine)place(p,pos.east(),"gtceu:iv_output_bus");
        var free=pos.north(5).west(5);
        require(p.serverLevel().isEmptyBlock(free),"free single-block position");
        single=(WorkableTieredMachine)place(p,free,"gtceu:hv_lathe");
        require(p.serverLevel().isEmptyBlock(free.west(2)),"free bender position");
        bender=(SimpleTieredMachine)place(p,free.west(2),"gtceu:lv_bender");
        record("ordinary buses="+input.getPos()+" single="+single.getPos()+" bender="+bender.getPos());
    }
    private static ItemStack stack(String key,int n) {
        var item=ForgeRegistries.ITEMS.getValue(new ResourceLocation(key));
        require(item!=null,"registered "+key);
        return new ItemStack(item,n);
    }
    static void check(MetaMachine m, int index) throws Exception {
        if(seen[index])return;
        var logic=((IRecipeLogicMachine)m).getRecipeLogic();
        if(!logic.isWorking() || logic.getLastRecipe()==null)return;
        Method f=ParallelSignals.class.getDeclaredMethod("find",Object.class);
        f.setAccessible(true);
        var s=f.invoke(null,m);
        var current=s==null?null:field(s,"ordinary");
        record("ordinary machine="+m.getDefinition().getId()+" logic="+logic.getClass().getSimpleName()+
                " recipe="+logic.getLastRecipe().id+" evidence="+(current==null?"unavailable":
                " batch="+field(current,"batch")+" actual="+field(field(current,"bounds"),"actual")+
                " lanes="+field(current,"threads")+" lines="+field(current,"lines")));
        seen[index]=current!=null && (long)field(current,"batch")>0 && (long)field(field(current,"bounds"),"actual")>0;
    }
    static void diagnose(MetaMachine m, ItemStack item) {
        var machine=(IRecipeLogicMachine)m;
        var logic=machine.getRecipeLogic();
        var energy=m instanceof WorkableElectricMultiblockMachine add ? add.getEnergyContainer()
                : ((WorkableTieredMachine)m).energyContainer;
        record("ordinary state="+m.getDefinition().getId()+" "+logic.getStatus()+" working enabled="+logic.isWorkingEnabled()+
                " active type="+machine.getRecipeType().registryName+" input="+item+" EU="+energy.getEnergyStored()+
                " voltage="+energy.getInputVoltage()+" result="+
                ((Object)logic instanceof org.gtlcore.gtlcore.api.machine.trait.IRecipeStatus status ?
                        status.getRecipeStatus() : logic.getStatus()));
    }
    static void feed(MetaMachine m) {
        var logic=((IRecipeLogicMachine)m).getRecipeLogic();
        logic.setWorkingEnabled(true);
        if(logic.isIdle())logic.findAndHandleRecipe();
    }
    static void server(ServerPlayer p) throws Exception {
        if(!RUNNING || !switchMachine)return;
        if(began==0)began=ticks;
        int n=elapsed=ticks-began;
        var add=machines[1];
        if(add.isFormed()) {
            var store=add.getEnergyContainer();
            store.changeEnergy(store.getEnergyCapacity()-store.getEnergyStored());
        }
        var energy=single.energyContainer;
        energy.changeEnergy(energy.getEnergyCapacity()-energy.getEnergyStored());
        bender.energyContainer.addEnergy(bender.energyContainer.getEnergyCapacity()-bender.energyContainer.getEnergyStored());
        var target=n<135?(MetaMachine)add:single;
        var pos=target.getPos();var dir=target.getFrontFacing();
        if (n==5 || n==135) {
            var at=pos.relative(dir,3);
            p.getAbilities().flying=true;p.onUpdateAbilities();
            p.teleportTo(p.serverLevel(),at.getX()+.5,at.getY()-.5,at.getZ()+.5,Set.of(),dir.getOpposite().toYRot(),0);
        }
        if(n==12) {
            require(add.isFormed(),"formed ordinary ADD");
            int mode=java.util.Arrays.asList(add.getRecipeTypes()).indexOf(GTRecipeTypes.FORGE_HAMMER_RECIPES);
            require(mode>=0,"available forge hammer mode");
            add.setActiveRecipeType(mode);
            add.setWorkingEnabled(true);
            record("ADD formed parts="+add.getParts().size()+" logic="+add.getRecipeLogic().getClass().getName());
        }
        if(n>=27 && n<=109 && input.getInventory().getStackInSlot(0).isEmpty())
            input.getInventory().setStackInSlot(0,stack("gtladditions:creon_rod",24));
        if(n==27 || n==55 || n==83 || n==104) {
            if(n==27)feed(add);
            diagnose(add,input.getInventory().getStackInSlot(0));
        }
        if(n==151) {
            String bolt="gtceu:iron_bolt";
            for(var recipe:IvBuffers.recipes(p.serverLevel(),single.getRecipeType())) {
                if(!recipe.id.toString().equals("gtceu:lathe/lathe_draconium_bolt_to_screw"))continue;
                long load=RecipeHelper.getInputEUt(recipe);
                record("ordinary lathe candidate="+recipe.id+" EU/t="+load+" duration="+recipe.duration);
                if(load>0 && load<=single.energyContainer.getInputVoltage())bolt="gtceu:draconium_bolt";
                break;
            }
            single.importItems.setStackInSlot(0,stack(bolt,48));
            bender.getCircuitInventory().setStackInSlot(0,IntCircuitBehaviour.stack(10));
            bender.importItems.setStackInSlot(0,stack("gtceu:steel_ingot",16));
            bender.setWorkingEnabled(true);
            feed(single);feed(bender);
        }
        if(n==152||n==195) {
            diagnose(single,single.importItems.getStackInSlot(0));
            diagnose(bender,bender.importItems.getStackInSlot(0));
        }
        if(n==35 || n==170) {
            p.setItemInHand(InteractionHand.MAIN_HAND,ItemStack.EMPTY);
            var result=p.gameMode.useItemOn(p,p.serverLevel(),p.getMainHandItem(),InteractionHand.MAIN_HAND,
                    new BlockHitResult(pos.getCenter(),dir,pos,false));
            record("ordinary open "+target.getDefinition().getId()+" "+result+" "+p.containerMenu);
        }
        check(add,0);check(single,1);check(bender,2);
        if(n==265) {
            record("ordinary count seen="+seen[0]+","+seen[1]+","+seen[2]+" outputs="+output.getInventory().getStackInSlot(0)
                    +" / "+single.exportItems.getStackInSlot(0)+" / "+bender.exportItems.getStackInSlot(0));
            done=true;
        }
    }
    private static void chooseTab(Minecraft mc) {
        if(!(mc.player.containerMenu instanceof ModularUIContainer ui)) {record("ordinary menu unavailable");return;}
        var root=find(ui.getModularUI().mainGroup,FancyMachineUIWidget.class);
        if(root==null || root.getSideTabsWidget().getSubTabs().stream().noneMatch(t->t instanceof ParallelTab)) {
            record("ordinary non-Fancy or no tab");return;
        }
        side(mc);
    }
    static void client(Minecraft mc) {
        int last=clientAge,n=clientAge=elapsed;
        if(last==n)return;
        if(last<51&&n>=51)chooseTab(mc);
        if(last<76&&n>=76)capture(mc,"add");
        if(last<82&&n>=82&&panel02(mc)!=null)press(mc,116,11);
        if(last<96&&n>=96) {
            capture(mc,"add-lines");
            var view=panel02(mc).frame();
            require(view.mode()==ParallelPanel.THREADS && view.rows().stream().anyMatch(row ->
                    row.role()==ParallelPanel.ADMISSION && row.icon()!=null && row.icon().toString().equals("gtceu:forge_hammer")
                    && row.action()==ParallelPanel.PICK),"admitted recipe category");
        }
        if(last<99&&n>=99)press(mc,106,60);
        if(last<114&&n>=114) {
            capture(mc,"add-detail");
            var view=panel02(mc).frame();
            require(view.mode()==ParallelPanel.DETAIL && view.rows().stream().anyMatch(row ->
                    row.text().getString().contains("hammer_creon_rod_to_long_rod")),"committed line");
        }
        if(last<118&&n>=118&&mc.screen!=null)mc.screen.onClose();
        if(last<188&&n>=188)chooseTab(mc);
        if(last<214&&n>=214)capture(mc,"single");
        if(last<221&&n>=221&&panel02(mc)!=null)press(mc,114,40);
        if(last<242&&n>=242)capture(mc,"single-detail");
        if(last<252&&n>=252&&mc.screen!=null)mc.screen.onClose();
    }
}
