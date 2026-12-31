package com.gtl.enhancedcore.audit;

import com.google.gson.GsonBuilder;
import com.hepdd.gtmthings.api.misc.WirelessEnergyManager;
import java.math.BigInteger;
import appeng.api.crafting.PatternDetailsHelper;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;
import com.gregtechceu.gtceu.integration.jei.recipe.GTRecipeTypeCategory;
import mezz.jei.api.recipe.RecipeIngredientRole;
import mezz.jei.api.constants.VanillaTypes;
import mezz.jei.common.Internal;
import com.gregtechceu.gtceu.api.capability.recipe.FluidRecipeCapability;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.MultiblockMachineDefinition;
import com.gregtechceu.gtceu.api.machine.feature.IMachineLife;
import com.gregtechceu.gtceu.api.pattern.TraceabilityPredicate;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.recipe.RecipeHelper;
import com.gregtechceu.gtceu.api.registry.GTRegistries;
import com.gregtechceu.gtceu.common.data.GTMachines;
import com.gregtechceu.gtceu.common.item.IntCircuitBehaviour;
import com.gregtechceu.gtceu.common.machine.multiblock.part.EnergyHatchPartMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.FluidHatchPartMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.ItemBusPartMachine;
import com.gregtechceu.gtceu.data.recipe.builder.GTRecipeBuilder;
import com.gregtechceu.gtceu.integration.jade.provider.ParallelProvider;
import com.gtl.enhancedcore.common.machine.LargeGasCollectorMachine;
import com.gtl.enhancedcore.common.recipe.iv.IvBuffers;
import com.gtl.enhancedcore.common.recipe.iv.IvMachineScope;
import com.gtl.enhancedcore.mixin.gtceu.BlockPatternAccessor;
import com.lowdragmc.lowdraglib.side.fluid.FluidStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;
import org.lwjgl.glfw.GLFW;
import snownee.jade.api.BlockAccessor;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.stream.Stream;
import com.gtl.enhancedcore.common.machine.hatch.*;
import com.gregtechceu.gtceu.api.machine.multiblock.PartAbility;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableElectricMultiblockMachine;
import com.gregtechceu.gtceu.api.GTValues;
import appeng.api.stacks.*;
import net.minecraft.world.item.context.UseOnContext;
import org.gtlcore.gtlcore.integration.ae2.wireless.WirelessNetworkCoreBlockEntity;
import appeng.api.config.Actionable;
import appeng.api.networking.security.IActionSource;
import appeng.blockentity.storage.DriveBlockEntity;
import com.gtl.enhancedcore.common.machine.GTLEnhancedcoreMachines;
import com.gtl.enhancedcore.common.machine.ore.*;
import com.gtl.enhancedcore.client.gui.ChangelogScreen;
import net.minecraft.core.*;
import net.minecraft.nbt.*;
import net.minecraft.world.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.*;
import net.minecraft.world.phys.*;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import org.gtlcore.gtlcore.common.item.UltimateTerminalBehavior.AutoBuildSetting;
import java.util.concurrent.*;
import java.nio.file.*;

import com.gtl.enhancedcore.common.production.*;
import com.gtl.enhancedcore.common.recipe.iv.*;
import com.gtl.enhancedcore.client.search.MaterialSearch;
import com.gtl.enhancedcore.client.production.ProductionScreen;
import com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability;
import org.gtlcore.gtlcore.common.machine.multiblock.part.ae.MEPatternBufferPartMachine;
import com.lowdragmc.lowdraglib.gui.modular.ModularUIGuiContainer;

/** Fresh world only. Operates the actual machines, server menu handlers and client mouse/key callbacks. */
@Mod("enhancedcore_audit")
public final class ProductionControlChecks {
    private static BlockPos POS=new BlockPos(0,90,0);
    private static final Map<String,Object> results=Collections.synchronizedMap(new LinkedHashMap<>());
    private static int baseChecks;
    private static boolean baseReady, networkReady;
    private static CompletableFuture<Void> job;
    private static OreCenterMachine m;
    private static BlockPos drive;
    private final List<String> errors=Collections.synchronizedList(new ArrayList<>());
    private Path dir;
    private String run;
    private volatile boolean start, done, stopped;
    private int client, frames, ticks, phase, age, delay;
    public ProductionControlChecks() {
        if (!Boolean.getBoolean("gtl.productionChecks")) return;
        MinecraftForge.EVENT_BUS.addListener(this::client);
        MinecraftForge.EVENT_BUS.addListener(this::server);
        MinecraftForge.EVENT_BUS.addListener(this::stopped);
    }

    private void stopped(ServerStoppedEvent event) { stopped = true; }
    private void note(String name, Object value) {
        results.put(name, value);
        System.out.println("[production-check] " + name + " " + value);
    }
    private static void require(boolean valid, String message) {
        if (!valid) throw new AssertionError(message);
    }
    private void failure(Throwable ex) {
        var trace = new StringWriter();
        ex.printStackTrace(new PrintWriter(trace));
        errors.add(trace.toString());
        ex.printStackTrace();
        done = true;
    }

    private void client(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        var mc = Minecraft.getInstance();
        try {
            if (mc.getOverlay() != null) return;
            if (client == 0) {
                dir = mc.gameDirectory.toPath().toAbsolutePath().normalize();
                require(dir.getParent().getParent().endsWith("_work") && Files.isRegularFile(dir.resolve("production.marker")), "Isolation");
                run = Files.readString(dir.resolve("production.mode")).trim();
                require(run.matches("v[0-9]+"), "Run name");
                if (mc.screen instanceof com.gtl.enhancedcore.client.gui.ChangelogScreen) {
                    mc.screen.onClose();
                    return;
                }
                if (!(mc.screen instanceof TitleScreen)) return;
                String save = "production-" + run;
                require(!Files.exists(dir.resolve("saves/" + save)) && mc.getConnection() == null, "New world only");
                var rules = new GameRules();
                rules.getRule(GameRules.RULE_DAYLIGHT).set(false, null);
                rules.getRule(GameRules.RULE_WEATHER_CYCLE).set(false, null);
                rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
                client++;
                mc.createWorldOpenFlows().createFreshLevel(save,
                        new LevelSettings("Production controls", GameType.CREATIVE, false, Difficulty.PEACEFUL, true, rules, WorldDataConfiguration.DEFAULT),
                        new WorldOptions(20261229L, false, false),
                        r -> r.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions());
            } else if (client == 1 && mc.level != null && mc.player != null && mc.getSingleplayerServer() != null) {
                mc.setScreen(null);
                mc.options.pauseOnLostFocus = false;
                client++;
                start = true;

            } else if (client==2&&!done) {
                try {
                    if (++ticks>6400) throw new IllegalStateException("timeout "+phase);
                    if (job!=null) { if(!job.isDone())return;job.join();job=null;}
                    if(mc.screen!=null&&delay==5){
                        var move=mc.mouseHandler.getClass().getDeclaredMethod("m_91561_",long.class,double.class,double.class);
                        move.setAccessible(true);
                        double ratio=mc.getWindow().getGuiScale();
                        var x=phase==110?((mc.screen.width-310)/2+35)*ratio:9d;
                        var y=phase==110?((mc.screen.height-228)/2+51)*ratio:9d;
                        move.invoke(mc.mouseHandler,mc.getWindow().getWindow(),x,y);
                    }
                    if(delay-->0)return;
                    step(mc);
                }catch(Throwable ex){
                    failure(ex);shot(mc,"failed-"+phase);
                    if(phase>=3&&phase<=16||phase==60){
                        if(mc.screen!=null)mc.screen.onClose();
                        phase=17;done=false;job=null;delay=8;
                    }
                }
            } else if(client==2&&done){
                if(mc.screen!=null)mc.screen.onClose();
                client++;
                frames=0;
            } else if (client == 3 && ++frames > 16) {

                client++;
                mc.setScreen(null);
                mc.level.disconnect();
                mc.clearLevel();
                mc.setScreen(new TitleScreen());
            } else if (client == 4 && stopped) {
                Files.writeString(dir.resolve("production-" + run + ".json"), new GsonBuilder().setPrettyPrinting().create().toJson(
                        Map.of("status", errors.isEmpty() ? "PASS" : "FAIL", "results", results, "errors", errors)));
                client++;
                mc.stop();
            }
        } catch (Throwable ex) {
            failure(ex);
            mc.stop();
        }
    }

    private void shot(Minecraft mc, String name) throws Exception {
        try (var img = Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
            img.writeToFile(dir.resolve(name + "-" + run + ".png"));
        }
        note(name, List.of(mc.screen == null ? String.valueOf(mc.hitResult) : mc.screen.getClass().getName(),
                mc.getWindow().getGuiScaledWidth(), mc.getWindow().getGuiScaledHeight()));
    }


    private static void run(Minecraft mc,java.util.function.Consumer<ServerPlayer> action){
        var server=mc.getSingleplayerServer();job=server.submit(()->action.accept(server.getPlayerList().getPlayers().getFirst()));
    }
    private static void click(Minecraft mc,int x,int y){
        require(mc.screen!=null,"No actual root menu");
        double a=(mc.screen.width-310)/2+x,b=(mc.screen.height-228)/2+y;
        mc.screen.mouseClicked(a,b,0);mc.screen.mouseReleased(a,b,0);
    }
    private static DriveBlockEntity drive(ServerPlayer p){return (DriveBlockEntity)p.serverLevel().getBlockEntity(drive);}
    private static void camera(ServerPlayer p,double x,double y,double z,double a,double b,double c){
        var front=m.getFrontFacing();
        var side=front.getClockWise();
        double dx=(a-x)*side.getStepX()-(c-z)*front.getStepX(),dz=(a-x)*side.getStepZ()-(c-z)*front.getStepZ();
        p.getAbilities().flying=true;p.onUpdateAbilities();
        p.teleportTo(p.serverLevel(),POS.getX()+.5+x*side.getStepX()-z*front.getStepX(),POS.getY()+y-1,
                POS.getZ()+.5+x*side.getStepZ()-z*front.getStepZ(),(float)Math.toDegrees(Math.atan2(-dx,dz)),
                (float)-Math.toDegrees(Math.atan2(b-y,Math.hypot(dx,dz))));
    }
    private static void vacate(ServerPlayer p,int tier){
        // Grazing mobs can stop the real construction tool even during the first build.
        var mobs=p.serverLevel().getEntitiesOfClass(net.minecraft.world.entity.Mob.class,new AABB(POS).inflate(140,8,140));
        results.put("occupants"+tier,mobs.stream().map(v->v.getName().getString()+" "+v.blockPosition()).toList());
        for(var mob:mobs)mob.teleportTo(12.5,POS.getY()-1,12.5);
    }
    private static void build(ServerPlayer p){
        var l=p.serverLevel();p.setGameMode(GameType.CREATIVE);p.getInventory().clearContent();
        l.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false,p.server);
        l.setDayTime(5000);l.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false,p.server);
        l.getChunkAt(POS);
        POS=new BlockPos(0,l.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.WORLD_SURFACE,0,0)+1,0);
        var initial=GTLEnhancedcoreMachines.getOreCenter().defaultBlockState();
        for(var property:initial.getProperties()){
            if(property instanceof net.minecraft.world.level.block.state.properties.DirectionProperty dir &&
                    dir.getName().equals("facing"))initial=initial.setValue(dir,Direction.EAST);
        }
        l.setBlockAndUpdate(POS,initial);
        m=(OreCenterMachine)MetaMachine.getMachine(l,POS);
        require(m.getFrontFacing()==Direction.EAST,"Controller rotation "+initial);
        m.onMachinePlaced(p,ItemStack.EMPTY);
        camera(p,0,1,-3,0,1,0);
        var trait=m.getStructureTierTrait();
        for(int cell:trait.getLayout().cells(0))l.getChunkAt(trait.getLayout().position(cell,m,false));
        var settings=new AutoBuildSetting();settings.setNoHatchMode(false);
        vacate(p,1);
        trait.autoBuild(p,settings);
        results.put("front",m.getFrontFacing().name());
        results.put("baseCells",trait.getLayout().cells(0).length);
    }
    private static void awaitBase(ServerPlayer p){
        // Native construction queues structure detection. A same-tick check can race that update.
        var l=p.serverLevel();
        var trait=m.getStructureTierTrait();
        results.put("baseChecks",++baseChecks);
        if(!m.isFormed()||m.liveStage()!=1){
            if(baseChecks<24)return;
            results.put("baseUnlocked",trait.getUnlockedTier());
            results.put("baseStage",trait.getStructureTier());
            results.put("baseOrigin",POS.toShortString());
            results.put("baseAir",java.util.Arrays.stream(trait.getLayout().cells(0))
                    .mapToObj(c->trait.getLayout().position(c,m,false)).filter(l::isEmptyBlock)
                    .map(BlockPos::toShortString).toList());
            var err=m.getMultiblockState().error;
            throw new AssertionError("MV pattern "+(err==null?"unknown":err.getErrorInfo().getString()+" "+err.getPos()));
        }
        require(m.isFormed()&&m.liveStage()==1,"Base not formed");
        baseReady=true;
        core=POS.relative(m.getFrontFacing(),3).relative(m.getFrontFacing().getClockWise(),-4);
        l.setBlockAndUpdate(core,block("gtlcore:wireless_network_core").defaultBlockState());
        var wireless=(WirelessNetworkCoreBlockEntity)l.getBlockEntity(core);
        wireless.setOwner(p);
        var cable=core.relative(wireless.getConnectionSide());
        var side=cable.east().equals(core)?Direction.WEST:Direction.EAST;
        drive=cable.relative(side);
        l.setBlockAndUpdate(drive,ForgeRegistries.BLOCKS.getValue(new ResourceLocation("ae2:drive")).defaultBlockState());
        l.setBlockAndUpdate(drive.relative(side),block("ae2:creative_energy_cell").defaultBlockState());
        appeng.api.parts.PartHelper.setPart(l,cable,null,p,(appeng.api.parts.IPartItem<?>)ForgeRegistries.ITEMS
                .getValue(new ResourceLocation("ae2:fluix_glass_cable")));
        drive(p).getMainNode().setOwningPlayer(p);
        for(int slot=0;slot<5;slot++)drive(p).getInternalInventory().setItemDirect(slot,new ItemStack(ForgeRegistries.ITEMS.getValue(new ResourceLocation("ae2:item_storage_cell_256k"))));
        results.put("hatches",m.getParts().stream().map(q->q.getClass().getSimpleName()).toList());
        results.put("maxVoltage",m.getMaxVoltage());
        results.put("limits",m.limits().toString());
    }
    private static appeng.api.storage.MEStorage inventory(ServerPlayer p) {
        var n=drive(p).getMainNode().getNode();require(n!=null&&n.isActive(),"Drive not active");
        return n.getGrid().getStorageService().getInventory();
    }
    private static void menu(ServerPlayer p){
        p.setItemInHand(InteractionHand.MAIN_HAND,ItemStack.EMPTY);p.setShiftKeyDown(false);
        var ui=m.tryToOpenUI(p,InteractionHand.MAIN_HAND,new BlockHitResult(POS.getCenter(),m.getFrontFacing(),POS,false));
        require(ui.consumesAction(),"Menu not opened "+ui);
    }
    private static ItemStack bindingTool() {
        return new ItemStack(ForgeRegistries.ITEMS.getValue(new ResourceLocation("gtlcore:wireless_network_binding_tool")));
    }

    private static void useTool(ServerPlayer player, ItemStack tool, BlockPos pos) {
        tool.getItem().onItemUseFirst(tool, new UseOnContext(player, InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false)));
    }

    private static BlockPos core;
    private static void bind(ServerPlayer p){
        var tool=bindingTool();
        p.setItemInHand(InteractionHand.MAIN_HAND,tool);
        p.setShiftKeyDown(true);useTool(p,tool,core);
        p.setShiftKeyDown(false);useTool(p,tool,POS);
        p.setItemInHand(InteractionHand.MAIN_HAND,ItemStack.EMPTY);
        var node=((appeng.api.networking.security.IActionHost)(Object)m).getActionableNode();
        require(node.getGrid()==drive(p).getMainNode().getNode().getGrid(),"Wireless connection");
    }

    private static final WorkableElectricMultiblockMachine[] machines=new WorkableElectricMultiblockMachine[2];
    private static final PassiveHatch[] parts=new PassiveHatch[2];
    private static final MEPatternBufferPartMachine[] buffers=new MEPatternBufferPartMachine[2];
    private static BlockPos rack;
    private static AEItemKey raw,product;
    private static long amount,quantity,beforeEU;
    private static String route;
    private static volatile boolean armed,held,restored;
    private static volatile int blockedTicks;
    private static int pulse;
    private static ItemStack cell;
    private static boolean cut;
    private static long partial,loss;
    private static Block block(String id) {
        var block=ForgeRegistries.BLOCKS.getValue(new ResourceLocation(id));
        require(block!=null&&block!=net.minecraft.world.level.block.Blocks.AIR,id);
        return block;
    }
    private static Object get(Object o,String key){
        try {
            var f=o.getClass().getDeclaredField(key);f.setAccessible(true);return f.get(o);
        }catch(ReflectiveOperationException ex){throw new AssertionError(key+" in "+o,ex);}
    }
    private static Object panel(Minecraft mc){
        var ui=((ModularUIGuiContainer)mc.screen).modularUI;
        return ui.mainGroup.getWidgetsByType(com.lowdragmc.lowdraglib.gui.widget.Widget.class).stream()
                .filter(q->q.getClass().getSimpleName().equals("OrePanel")).findFirst().orElseThrow();
    }
    private static CompoundTag data(Minecraft mc){
        require(mc.screen instanceof ProductionScreen,"Missing production screen "+mc.screen);
        return (CompoundTag)get(mc.screen,"data");
    }
    private static void type(Minecraft mc,String s){
        for(char ch:s.toCharArray())mc.screen.charTyped(ch,0);
    }
    private void clear(Minecraft mc,int y) {
        var p=panel(mc);
        String slot=y==14?"query":"filterQuery";
        double x=(mc.screen.width-310)/2.0+133, py=(mc.screen.height-228)/2.0+y;
        String old=get(p,slot).toString();
        boolean clicked=mc.screen.mouseClicked(x,py,1);mc.screen.mouseReleased(x,py,1);
        require(get(p,slot).equals(""),"Clear search with right click");
        note("clear"+phase,List.of(old,clicked,get(p,slot),((com.lowdragmc.lowdraglib.gui.widget.TextFieldWidget)get(p,"search")).getCurrentString()));
    }
    private void query(Minecraft mc,String v,int y){
        int x=140;
        double a=(mc.screen.width-310)/2+x,b=(mc.screen.height-228)/2+y;
        click(mc,x,y);type(mc,v);
    }
    private void ore(Minecraft mc,String v)throws Exception{
        var p=panel(mc);var q=get(p,"lookup");
        var list=(List<?>)get(q,"page");
        note("ore."+v,get(p,"query")+"/"+get(q,"total")+"/"+list);
        shot(mc,"ore-"+(v.equals("镍粉")?"nickel":v));
        require(v.equals(get(p,"query")),"Ore search box");
        var row=list.stream().filter(e->AEItemKey.of(Items.RAW_IRON).equals(get(e,"key"))).findFirst().orElseThrow();
        require(((AEKey)get(row,"product")).getId().getPath().equals("nickel_dust")
                &&(int)get(row,"circuit")==1&&(double)get(row,"chance")>0&&(double)get(row,"chance")<1,
                "Circuit 1 / nickel byproduct");
    }
    private void assemble(ServerPlayer p,int i){
        var world=p.serverLevel();
        var id=new ResourceLocation("gtl_enhancedcore:plasma_machine_tool");
        var def=(MultiblockMachineDefinition)GTRegistries.MACHINES.get(id);
        var shape=def.getMatchingShapes().getFirst().getBlocks();
        BlockPos origin=new BlockPos(48+i*20,80,8),ctrl=null;
        for(int x=0;x<shape.length;x++)for(int y=0;y<shape[x].length;y++)for(int z=0;z<shape[x][y].length;z++){
            var info=shape[x][y][z];
            if(info!=null&&info.getBlockState().is(def.getBlock()))ctrl=origin.offset(x,y,z);
        }
        require(ctrl!=null,"controller in preview");
        int count=0;
        for(int x=0;x<shape.length;x++)for(int y=0;y<shape[x].length;y++)for(int z=0;z<shape[x][y].length;z++){
            var info=shape[x][y][z];
            var pos=origin.offset(x,y,z);
            if(info==null||info.getBlockState().isAir())continue;
            var state=info.getBlockState();
            if(pos.getZ()==ctrl.getZ()&&!pos.equals(ctrl)&&Math.abs(pos.getX()-ctrl.getX())<=3&&
                    pos.getY()>=ctrl.getY()-2&&pos.getY()<=ctrl.getY()+2) {
                String part=pos.equals(ctrl.east())?"gtl_enhancedcore:me_passive_production_hatch":
                        pos.equals(ctrl.east(2))?"gtladditions:me_super_pattern_buffer":
                        pos.equals(ctrl.west())?"gtceu:iv_energy_input_hatch":
                        pos.equals(ctrl.west(2))?"gtceu:auto_maintenance_hatch":
                        pos.equals(ctrl.below())?"gtceu:iv_parallel_hatch":"gtceu:robust_machine_casing";
                state=block(part).defaultBlockState();
            }
            world.setBlock(pos,state,2|16);count++;
            var machine=MetaMachine.getMachine(world,pos);
            if(machine instanceof IMachineLife life)life.onMachinePlaced(p,ItemStack.EMPTY);
            if(machine instanceof WorkableElectricMultiblockMachine host)machines[i]=host;
            if(machine instanceof PassiveHatch h)parts[i]=h;
            if(machine instanceof MEPatternBufferPartMachine b){buffers[i]=b;b.getMainNode().setOwningPlayer(p);}
        }
        note("full"+i,List.of(ctrl.toShortString(),count,machines[i].getFrontFacing().toString(),
                String.valueOf(parts[i]),String.valueOf(buffers[i]),machines[i].getRecipeLogic().getClass().getName()));
        require(parts[i]!=null&&buffers[i]!=null,"parts");
        var facing=machines[i].getFrontFacing();
        buffers[i].setFrontFacing(facing);
        var middle=ctrl.relative(facing);
        if(i==0)rack=middle.east(10);
        for(int x=1;x<=(i==0?9:12);x++){
            var pos=i==0?middle.east(x):middle.east(3).west(x);
            if(pos.equals(rack))continue;
            world.setBlockAndUpdate(pos,block("ae2:creative_energy_cell").defaultBlockState());
        }
        if(i==1){
            world.setBlockAndUpdate(rack,block("ae2:drive").defaultBlockState());
            var drive=store(p);
            drive.getMainNode().setOwningPlayer(p);
            drive.getInternalInventory().setItemDirect(0,new ItemStack(ForgeRegistries.ITEMS.getValue(
                    new ResourceLocation("ae2:item_storage_cell_256k"))));
        }
    }
    private static DriveBlockEntity store(ServerPlayer p){
        return (DriveBlockEntity)p.serverLevel().getBlockEntity(rack);
    }
    private static appeng.api.storage.MEStorage storage(ServerPlayer p) {
        return store(p).getMainNode().getNode().getGrid().getStorageService().getInventory();
    }
    private static long count(ServerPlayer p,AEKey k){
        return storage(p).extract(k,Long.MAX_VALUE,Actionable.SIMULATE,IActionSource.ofPlayer(p));
    }
    private static void insert(ServerPlayer p,AEKey k,long n){
        require(storage(p).insert(k,n,Actionable.MODULATE,IActionSource.ofPlayer(p))==n,"ME insert "+k+" "+n);
    }
    private void verifyEquipment(Minecraft mc) throws Exception {
        var runtime=Internal.getJeiRuntime();
        var type=GTRecipeTypeCategory.TYPES.apply(GTRecipeTypes.ASSEMBLER_RECIPES);
        var focusFactory=runtime.getJeiHelpers().getFocusFactory();
        var manager=runtime.getRecipeManager();
        CreativeModeTabs.tryRebuildTabContents(mc.level.enabledFeatures(),true,mc.level.registryAccess());
        for(var stack:List.of(Production.meter.asStack(),Production.hatch.asStack())){
            var focus=focusFactory.createFocus(RecipeIngredientRole.OUTPUT,VanillaTypes.ITEM_STACK,stack);
            var id=AEItemKey.of(stack).getId().getPath();
            var recipes=manager.createRecipeLookup(type).limitFocus(List.of(focus)).get()
                    .filter(q->q.recipe.id.getPath().endsWith("/"+id)).toList();
            var tip=stack.getTooltipLines(mc.player,TooltipFlag.Default.NORMAL).stream().map(Component::getString).toList();
            boolean tab=com.gtl.enhancedcore.GTLEnhancedcore.MAIN_TAB.get().contains(stack);
            note("equipment."+id,List.of(tab,tip,recipes.stream().map(q->List.of(q.recipe.id.toString(),q.recipe.duration,
                    RecipeHelper.getInputEUt(q.recipe))).toList()));
            require(tab&&tip.size()>1&&!recipes.isEmpty(),"Creative tab, tooltips and JEI "+id);
        }
        var demand=Class.forName("com.gtl.enhancedcore.common.production.StockRule")
                .getDeclaredMethod("demand",boolean.class,long.class,long.class,long.class);
        demand.setAccessible(true);
        var results=new ArrayList<Boolean>();boolean active=false;
        for(long stock:new long[]{1100000,1000000,990000,1200000,4900000,5000000,1200000}){
            active=(boolean)demand.invoke(null,active,stock,1000000L,5000000L);results.add(active);
        }
        var batches=StockControl.class.getDeclaredMethod("batches",long.class,long.class,long.class,long.class,long.class);
        batches.setAccessible(true);
        long cap=(long)batches.invoke(null,5000000L,4900000L,100000L,1L,99L);
        long ceil=(long)batches.invoke(null,5000000L,4900000L,99999L,144L,99L);
        long extreme=(long)batches.invoke(null,Long.MAX_VALUE,0L,0L,2L,Integer.MAX_VALUE);
        note("edges",List.of(results,cap,ceil,extreme));
        require(results.equals(List.of(false,false,true,true,true,false,false))&&cap==0&&ceil==1&&extreme==Integer.MAX_VALUE,"Demand edges");
    }
    private void ports(){
        List<String> names=new ArrayList<>();
        for(String machine:List.of("plasma_machine_tool","hadron_catalytic_refinery","quantum_mass_spectrum_array",
                "superconducting_fusion_assembler","universal_joint_factory","hydrothermal_leaching_complex"))
            names.add("gtl_enhancedcore:"+machine);
        for(String id:IvMachineScope.NATIVE_IDS)names.add("gtceu:"+id);
        IvMachineScope.FOREIGN_NATIVE_IDS.forEach((ns,ids)->ids.forEach(id->names.add(ns+":"+id)));
        names.add("gtceu:large_gas_collector");
        var eligible=new TreeMap<String,Integer>();var absent=new TreeSet<String>();var wrong=new TreeSet<String>();
        for(var name:names){
            var id=new ResourceLocation(name);
            boolean supported=com.gtl.enhancedcore.common.structure.PassivePorts.supports(id);
            if(!(GTRegistries.MACHINES.get(id) instanceof MultiblockMachineDefinition definition)){
                if(supported)absent.add(name);continue;
            }
            var pattern=(BlockPatternAccessor)definition.getPatternFactory().get();
            var counters=Collections.newSetFromMap(new IdentityHashMap<Object,Boolean>());
            var ports=new IdentityHashMap<TraceabilityPredicate,Boolean>();
            int count=0;
            for(var plane:pattern.gtlEnhancedcore$getBlockMatches())for(var line:plane)for(var cell:line) {
                if(ports.computeIfAbsent(cell,c->Stream.concat(c.limited.stream(),c.common.stream()).anyMatch(rule->{
                    if(rule.candidates==null)return false;
                    var candidates=rule.candidates.get();if(candidates==null)return false;
                    for(var info:candidates)if(info!=null&&info.getBlockState().is(Production.hatch.getBlock())){
                        if(!supported||rule.maxCount!=1||rule.minCount>0)wrong.add(name);
                        counters.add(rule);return true;
                    }
                    return false;
                })))count++;
            }
            if(count>0)eligible.put(name,count);
            if(count==0&&supported)absent.add(name);
            if(counters.size()>1)wrong.add(name);
        }
        note("eligible",eligible);note("absent",absent);note("wrong",wrong);
        require(wrong.isEmpty()&&eligible.containsKey("gtl_enhancedcore:plasma_machine_tool")
                &&eligible.containsKey("gtl_enhancedcore:universal_joint_factory")&&!eligible.containsKey("gtceu:large_gas_collector"),
                "Optional passive ports and original counters");
    }
    private void prove(ServerPlayer p){
        ports();
        for(int i=0;i<2;i++){
            var host=machines[i];var err=host.getMultiblockState().error;
            var node=parts[i].getMainNode().getNode();var n=buffers[i].getMainNode().getNode();
            var net=store(p).getMainNode().getNode();
            note("formation"+i,List.of(host.isFormed(),err==null?"":err.getErrorInfo().getString()+" "+err.getPos(),
                    host.getParts().stream().map(x->x.getClass().getSimpleName()).toList(),
                    String.valueOf(node),String.valueOf(n),host.getTier(),IvMachineScope.activeThreads(host),IvMachineScope.budget(host),
                    IvBuffers.controller(buffers[i])==host,net!=null&&node!=null&&n!=null&&node.getGrid()==net.getGrid()&&n.getGrid()==net.getGrid(),
                    Arrays.stream(host.getRecipeTypes()).map(q->q.registryName.toString()).toList()));
            require(host.isFormed()&&IvBuffers.controller(buffers[i])==host,"Full pattern and controller "+i);
            require(node.isActive()&&n.isActive()&&n.getGrid()==node.getGrid()&&node.getGrid()==net.getGrid(),"Shared grid "+i);
        }
        var machine=machines[0];
        var opts=new ArrayList<GTRecipe>();
        for(var type:machine.getRecipeTypes())for(var rec:IvBuffers.recipes(p.serverLevel(),type)){
            var a=rec.inputs.get(ItemRecipeCapability.CAP);
            var b=rec.outputs.get(ItemRecipeCapability.CAP);
            if(a==null||a.size()!=1||b==null||b.size()!=1||rec.inputs.size()!=1||rec.outputs.size()!=1||
                    !rec.conditions.isEmpty()||!IvBuffers.supported(rec,machine)||a.getFirst().chance<a.getFirst().maxChance||
                    b.getFirst().chance<b.getFirst().maxChance||rec.duration<60||RecipeHelper.getInputEUt(rec)<1||
                    RecipeHelper.getInputEUt(rec)>2048||rec.id.toString().length()>60)continue;
            var in=ItemRecipeCapability.CAP.of(a.getFirst().content);
            var out=ItemRecipeCapability.CAP.of(b.getFirst().content);
            if(in.getItems().length==0||out.getItems().length==0||in.getItems()[0].isEmpty()||out.getItems()[0].isEmpty()||
                    in.getItems()[0].is(out.getItems()[0].getItem())||IvRecipeInputs.itemAmount(in)>512)continue;
            opts.add(rec);
        }
        opts.sort(Comparator.comparingLong((GTRecipe r)->Math.abs(r.duration-400)+
                (RecipeHelper.getInputEUt(r)>512?-200:0)).thenComparing(r->r.id));
        var recipe=opts.getFirst();route=recipe.id.toString();
        var in=ItemRecipeCapability.CAP.of(recipe.inputs.get(ItemRecipeCapability.CAP).getFirst().content);
        var out=ItemRecipeCapability.CAP.of(recipe.outputs.get(ItemRecipeCapability.CAP).getFirst().content);
        raw=AEItemKey.of(in.getItems()[0]);product=AEItemKey.of(out.getItems()[0]);
        amount=IvRecipeInputs.itemAmount(in);quantity=IvRecipeInputs.itemAmount(out);
        var pattern=PatternDetailsHelper.encodeProcessingPattern(new GenericStack[]{new GenericStack(raw,amount)},
                new GenericStack[]{new GenericStack(product,quantity)});
        buffers[1].getPatternInventory().setStackInSlot(0,pattern);
        require(IvBuffers.reference(buffers[1],0)!=null,"Installed processing pattern");
        note("route",List.of(route,recipe.recipeType.registryName.toString(),recipe.duration,RecipeHelper.getInputEUt(recipe),
                raw.getId().toString(),amount,product.getId().toString(),quantity,opts.size()));
    }
    private void use(ServerPlayer p,int i,boolean meter){
        var host=machines[i];
        use(p,meter?host.getPos():parts[i].getPos(),host.getFrontFacing(),meter);
    }
    private void use(ServerPlayer p,BlockPos pos,Direction dir,boolean meter){
        var stand=pos.relative(dir,3);
        p.getAbilities().flying=true;p.onUpdateAbilities();
        p.teleportTo(p.serverLevel(),stand.getX()+.5,stand.getY()-.5,stand.getZ()+.5,dir.getOpposite().toYRot(),0);
        p.setShiftKeyDown(false);p.setItemInHand(InteractionHand.MAIN_HAND,meter?Production.meter.asStack():ItemStack.EMPTY);
        var result=p.gameMode.useItemOn(p,p.serverLevel(),p.getMainHandItem(),InteractionHand.MAIN_HAND,
                new BlockHitResult(pos.getCenter(),dir,pos,false));
        note("use"+phase,List.of(pos.toShortString(),meter,result.toString()));
        require(result.consumesAction(),"Right-click");
    }

    private static void poll(PassiveHatch part){
        try{
            var method=StockControl.class.getDeclaredMethod("poll",PassiveHatch.class);
            method.setAccessible(true);method.invoke(null,part);
        }catch(ReflectiveOperationException e){throw new AssertionError(e);}
    }
    private static String state(int i){
        var rules=(List<?>)get(parts[i],"rules");
        return rules.isEmpty()?"empty":get(rules.getFirst(),"status")+"/"+get(rules.getFirst(),"detail")+
                "/"+get(parts[i],"state")+"/"+get(rules.getFirst(),"active");
    }
    private void stage(ServerPlayer p){
        for(var host:machines){
            var e=host.getEnergyContainer();e.changeEnergy(e.getEnergyCapacity());
        }
        // Offer to the installed pattern first, cancel before the first machine tick, then recover every item.
        insert(p,raw,amount);
        var power=machines[1].getEnergyContainer();long saved=power.getEnergyStored();
        power.changeEnergy(1-saved);poll(parts[1]);
        require(state(1).startsWith("power")&&count(p,raw)==amount&&IvBuffers.jobs(buffers[1]).isEmpty(),"1 EU must not reserve feed");
        power.changeEnergy(saved-1);note("lowPower",List.of(1,count(p,raw),state(1)));
        poll(parts[1]);poll(parts[0]);
        var reserved=IvBuffers.jobs(buffers[1]).getFirst();
        require(reserved.slot==0&&reserved.producer!=null&&!reserved.active()&&count(p,raw)==0
                &&IvBuffers.jobs(buffers[0]).isEmpty(),"Reference reservation");
        var snapshot=IvJob.load(reserved.save());
        snapshot.remaining--;snapshot.parallel=1;snapshot.completion.put(product,quantity);
        snapshot.completeBatch();snapshot=IvJob.load(snapshot.save());
        require(snapshot.pendingProduct(raw)==0&&snapshot.pendingProduct(product)==quantity,"Returned inputs are not production");
        IvCancellation.cancel(buffers[1],0);
        require(IvBuffers.jobs(buffers[1]).isEmpty()&&count(p,raw)==amount&&!IvBuffers.state(buffers[1]).accepting
                &&count(p,product)==0,"Cancel and drain");
        note("cancelled",List.of(reserved.slot,reserved.cancelledOperations,count(p,raw),count(p,product)));
        require(storage(p).extract(raw,amount,Actionable.MODULATE,IActionSource.ofPlayer(p))==amount,"Clear recovered feed");
        IvCancellation.resume(buffers[1]);
        beforeEU=machines[0].getEnergyContainer().getEnergyStored();
        poll(parts[0]);poll(parts[1]);
        note("starved",List.of(state(0),state(1),beforeEU));
        require(state(0).startsWith("material")&&state(1).startsWith("material"),"No material");
    }
    private void arm(ServerPlayer p){
        insert(p,raw,amount*3);
        poll(parts[0]);poll(parts[1]);
        note("race",List.of(state(0),state(1),count(p,raw),IvBuffers.jobs(buffers[0]).size(),IvBuffers.jobs(buffers[1]).size()));
        require(IvBuffers.jobs(buffers[0]).size()==1&&IvBuffers.jobs(buffers[1]).isEmpty()&&count(p,raw)==amount*2,"Same missing batch duplicated");
        // Remove the only cell after real extraction. Both network nodes stay powered.
        var inv=store(p).getInternalInventory();cell=inv.getStackInSlot(0);
        inv.setItemDirect(0,ItemStack.EMPTY);
        require(!cell.isEmpty(),"Storage cell");
        // Below actual first-tick cost, but above nominal recipe EU/t. Admission is not a roll.
        var e=machines[0].getEnergyContainer();
        stagedEU=e.getEnergyStored()-16;e.changeEnergy(-stagedEU);
        armed=true;
    }
    private long stagedEU;
    private volatile boolean settle,checkGrid;
    private void gridReceipts(ServerPlayer p) throws ReflectiveOperationException {
        Class<?> type;
        try {type=Class.forName("com.gtl.enhancedcore.common.grid.GridFlow$Receipt");}
        catch(ClassNotFoundException noGrid){note("grid","independent");return;}
        var id=p.getUUID();var initial=WirelessEnergyManager.getUserEU(id);
        var value=BigInteger.valueOf(10000);
        WirelessEnergyManager.setUserEU(id,value);
        try {
            var ticket=type.getConstructor().newInstance();
            var pay=type.getMethod("pay",java.util.function.BooleanSupplier.class);
            var refund=type.getMethod("refund",java.util.function.BooleanSupplier.class);
            require((Boolean)pay.invoke(ticket,(java.util.function.BooleanSupplier)()->
                    WirelessEnergyManager.addEUToGlobalEnergyMap(id,BigInteger.valueOf(-1111),basic[1])),"Charge");
            require((Boolean)refund.invoke(ticket,(java.util.function.BooleanSupplier)()->
                    WirelessEnergyManager.addEUToGlobalEnergyMap(id,BigInteger.valueOf(111),basic[1])),"Refund");
            require(WirelessEnergyManager.addEUToGlobalEnergyMap(id,BigInteger.valueOf(-333),basic[0]),"Other controller");
            long delta=value.subtract(WirelessEnergyManager.getUserEU(id)).longValueExact();
            note("gridPayment",List.of("paid",1111,"refunded",111,"other",333,"ledger",delta));
            require(delta==1333,"Grid movement");checkGrid=true;
        }finally{WirelessEnergyManager.setUserEU(id,initial);}
    }
    private volatile boolean supplyOre;
    private long oreEnergy;
    private void server(TickEvent.ServerTickEvent e){
        if(e.phase!=TickEvent.Phase.END||done)return;
        if(settle&&ProductionMeter.watching(basic[1])){
            settle=false;
            try{gridReceipts(e.getServer().getPlayerList().getPlayers().getFirst());}
            catch(Throwable failure){failure(failure);return;}
        }
        if(supplyOre){
            var energy=m.getEnergyContainer();
            oreEnergy+=energy.changeEnergy(energy.getEnergyCapacity()-energy.getEnergyStored());
        }
        if(!armed)return;
        try{
            var p=e.getServer().getPlayerList().getPlayers().getFirst();
            var energy=machines[0].getEnergyContainer();
            var jobs=IvBuffers.jobs(buffers[0]);
            require(IvBuffers.jobs(buffers[1]).isEmpty(),"Second machine re-issued");
            if(pulse++>650)throw new AssertionError("Order timeout "+state(0)+" "+state(1)+" "+
                    jobs.stream().map(j->j.error+" "+j.elapsed+"/"+j.duration+" "+j.pending).toList());
            if(jobs.isEmpty()){
                require(held&&restored,"Completed during backpressure");
                armed=false;return;
            }
            var j=jobs.getFirst();
            if(stagedEU!=0){
                require(!j.active()&&j.completion.isEmpty()&&j.inventory.getOrDefault(raw,0L)==amount
                        &&energy.getEnergyStored()==16,"Insufficient first tick must not roll or spend");
                if(pulse>=8){
                    note("lowStart",List.of(pulse,energy.getEnergyStored(),j.inventory.toString(),j.error));
                    require(j.error.endsWith(".power"),"First-tick power failure");
                    energy.changeEnergy(stagedEU);stagedEU=0;
                }
                return;
            }
            if(cut&&partial>0){
                if(++loss==25){energy.changeEnergy(partial);partial=0;note("resume","25t");}
            }else if(!cut&&j.active()&&j.elapsed>0){
                partial=energy.getEnergyStored();cut=true;
                energy.changeEnergy(-partial);
                note("cutPower",List.of(j.duration,j.elapsed,partial,j.error));
            }
            if(!j.pending.isEmpty()&&!restored){
                if(!held){
                    note("buffer",List.of(j.pending.toString(),j.completedOperations,j.elapsed,j.error));
                    var copy=IvJob.load(j.save());
                    require(copy.id.equals(j.id)&&copy.pending.equals(j.pending)&&copy.producer.equals(j.producer)
                            &&copy.rule.equals(j.rule)&&copy.networkOwner.equals(j.networkOwner),"Order codec");
                }
                held=true;
                if(++blockedTicks>75){
                    store(p).getInternalInventory().setItemDirect(0,cell);
                    insert(p,product,17);
                    note("external",count(p,product));
                    restored=true;
                }
            }
        }catch(Throwable ex){failure(ex);}
    }
    private long beforeReference;
    private void queueReference(ServerPlayer p){
        machines[0].setWorkingEnabled(false);
        beforeReference=machines[1].getEnergyContainer().getEnergyStored();
        require(storage(p).extract(product,quantity+17,Actionable.MODULATE,IActionSource.ofPlayer(p))==quantity+17,"Withdraw test stock");
        poll(parts[1]);poll(parts[0]);
        var jobs=IvBuffers.jobs(buffers[1]);
        require(jobs.size()==1&&jobs.getFirst().slot==0&&count(p,raw)==amount&&IvBuffers.jobs(buffers[0]).isEmpty(),
                "Reference did not issue "+state(1));
        var inv=store(p).getInternalInventory();cell=inv.getStackInSlot(0);inv.setItemDirect(0,ItemStack.EMPTY);
    }
    private void verifyPrior(CompoundTag report){
        note("priorReport",report.toString());
        var items=report.getList("items",10);var row=items.getCompound(0);
        require(report.getInt("ticks")>0&&report.getInt("batches")==0&&report.getString("eu").equals("0")
                &&items.size()==1&&product.equals(AEKey.fromTagGeneric(row.getCompound("key")))&&row.getString("old").equals(""+quantity)
                &&row.getString("me").equals("0")&&row.getString("out").equals("0")&&row.getString("done").equals("0"),"Prior batch miscounted");
    }
    private void end(ServerPlayer p){
        long spent=beforeEU-machines[0].getEnergyContainer().getEnergyStored();
        note("final",List.of(spent,count(p,raw),count(p,product),state(0),state(1),blockedTicks));
        require(count(p,raw)==amount*2&&count(p,product)==quantity+17&&spent>0,"Balance");
        require(IvBuffers.jobs(buffers[0]).isEmpty()&&IvBuffers.jobs(buffers[1]).isEmpty(),"Orders draining");
        results.put("eu",spent);
    }
    private void measure(CompoundTag report){
        note("report",report.toString());
        require(report.getInt("ticks")==1200&&report.getInt("batches")==1,"Duration & batches");
        require(report.getString("eu").equals(results.get("eu").toString())&&!report.getBoolean("unknownEU"),"Energy");
        int total=0;
        for(String key:report.getAllKeys())if(key.startsWith("ticks."))total+=report.getInt(key);
        require(total==report.getInt("ticks")&&report.getInt("ticks.working")>0&&report.getInt("ticks.output")>0
                &&report.getInt("ticks.material")>0,"Exclusive time");
        require(report.getList("items",10).size()==2,"Input and output");
        for(var v:report.getList("items",10)){
            var row=(CompoundTag)v;var key=AEKey.fromTagGeneric(row.getCompound("key"));
            if(key.equals(raw))require(row.getString("used").equals(""+amount),"Input charged once");
            else require(key.equals(product)&&row.getString("done").equals(""+quantity)
                    &&row.getString("me").equals(""+quantity)&&row.getString("out").equals(""+quantity)
                    &&row.getString("old").equals("0")&&row.getString("held").equals("0"),"ME delivery");
        }
    }
    private static void size(Minecraft mc,int w,int h,int scale){
        mc.options.guiScale().set(scale);GLFW.glfwSetWindowSize(mc.getWindow().getWindow(),w,h);
        GLFW.glfwPollEvents();mc.resizeDisplay();
    }

    private WorkableElectricMultiblockMachine factory;
    private PassiveHatch control;
    private MEPatternBufferPartMachine feed;
    private DriveBlockEntity fluidRack;
    private final Map<AEFluidKey,Long> expected=new LinkedHashMap<>();
    private final Map<AEKey,Long> reagents=new LinkedHashMap<>();
    private long factoryEU;
    private void buildFactory(ServerPlayer p) {
        var level=p.serverLevel();
        var def=(MultiblockMachineDefinition)GTRegistries.MACHINES.get(new ResourceLocation("gtl_enhancedcore:universal_joint_factory"));
        var shape=def.getMatchingShapes().getFirst().getBlocks();
        var origin=new BlockPos(10,132,7);
        BlockPos pos=null;
        for(int x=0;x<shape.length;x++)for(int y=0;y<shape[x].length;y++)for(int z=0;z<shape[x][y].length;z++){
            var info=shape[x][y][z];
            if(info!=null&&info.getBlockState().is(def.getBlock()))pos=origin.offset(x,y,z);
        }
        require(pos!=null,"factory preview");
        int count=0;
        for(int x=0;x<shape.length;x++)for(int y=0;y<shape[x].length;y++)for(int z=0;z<shape[x][y].length;z++){
            var info=shape[x][y][z];
            if(info==null||info.getBlockState().isAir())continue;
            var at=origin.offset(x,y,z);
            var state=info.getBlockState();
            if(!at.equals(pos)){
                String part=at.equals(pos.east())?"gtl_enhancedcore:me_passive_production_hatch":
                        at.equals(pos.east(2))?"gtladditions:me_super_pattern_buffer":
                        at.equals(pos.west())?"gtceu:iv_energy_input_hatch":
                        at.equals(pos.west(2))?"gtceu:auto_maintenance_hatch":null;
                if(part!=null)state=block(part).defaultBlockState();
                else if(state.getBlock() instanceof com.gregtechceu.gtceu.api.block.IMachineBlock)
                    state=block("gtceu:white_metal_sheet").defaultBlockState();
            }
            level.setBlock(at,state,2|16);
            count++;
            if(!(state.getBlock() instanceof com.gregtechceu.gtceu.api.block.IMachineBlock))continue;
            var machine=MetaMachine.getMachine(level,at);
            if(machine instanceof IMachineLife life)life.onMachinePlaced(p,ItemStack.EMPTY);
            if(machine instanceof WorkableElectricMultiblockMachine host)factory=host;
            if(machine instanceof PassiveHatch h)control=h;
            if(machine instanceof MEPatternBufferPartMachine b){feed=b;b.getMainNode().setOwningPlayer(p);}
        }
        note("factory",List.of(pos.toShortString(),count,factory.getFrontFacing().toString(),String.valueOf(control),String.valueOf(feed)));
        feed.setFrontFacing(factory.getFrontFacing());
        var front=pos.relative(factory.getFrontFacing());
        for(int x=1;x<=3;x++)level.setBlockAndUpdate(front.east(x),block(x==3?"ae2:drive":"ae2:creative_energy_cell").defaultBlockState());
        fluidRack=(DriveBlockEntity)level.getBlockEntity(front.east(3));
        fluidRack.getMainNode().setOwningPlayer(p);
        for(int i=0;i<5;i++)fluidRack.getInternalInventory().setItemDirect(i,new ItemStack(ForgeRegistries.ITEMS.getValue(
                new ResourceLocation(i==0?"ae2:item_storage_cell_256k":"ae2:fluid_storage_cell_256k"))));
    }
    private void fluids(ServerPlayer p){
        var err=factory.getMultiblockState().error;
        note("factoryReady",List.of(factory.isFormed(),IvBuffers.controller(feed)==factory,control.getMainNode().isActive(),
                err==null?"":err.getErrorInfo().getString()+" "+err.getPos(),factory.getTier(),feed.getPatternInventory().getSlots()));
        require(factory.isFormed()&&IvBuffers.controller(feed)==factory&&control.getMainNode().isActive(),"Real UJF pattern");
        var candidates=new TreeMap<String,List<String>>();
        var selected=new TreeMap<String,GTRecipe>();
        for(var type:factory.getRecipeTypes())for(var recipe:IvBuffers.recipes(p.serverLevel(),type)){
            if(!recipe.outputs.containsKey(FluidRecipeCapability.CAP)||!IvBuffers.supported(recipe,factory))continue;
            for(var row:recipe.outputs.get(FluidRecipeCapability.CAP)){
                var fluid=FluidRecipeCapability.CAP.of(row.content).copy();
                if(fluid.getStacks().length==0||fluid.getStacks()[0].isEmpty())continue;
                var key=IvRecipeInputs.fluidKey(fluid.getStacks()[0]);var path=key.getId().getPath();
                if(!Set.of("polyethylene","rubber","liquid_rubber","sulfuric_acid").contains(path))continue;
                var options=candidates.computeIfAbsent(path,k->new ArrayList<>());
                if(options.size()<5)options.add(recipe.id+" ×"+fluid.getAmount());
                if(!recipe.conditions.isEmpty()||row.chance!=row.maxChance||row.chance<=0||
                        RecipeHelper.getInputEUt(recipe)<=0||RecipeHelper.getInputEUt(recipe)>2048||
                        !IvRecipeInputs.hasConsumedInputs(recipe)||recipe.inputs.values().stream().flatMap(List::stream)
                                .anyMatch(q->q.chance==0||q.chance<q.maxChance))continue;
                var previous=selected.get(path);
                if(previous==null||complexity(recipe)<complexity(previous))selected.put(path,recipe);
            }
        }
        note("fluidChoices",candidates);
        var root=new CompoundTag();
        control.saveCustomPersistedData(root,false);
        var list=root.getCompound("stockControl").getList("rules",10);
        for(var e:selected.entrySet()){
            var rec=e.getValue();
            var stock=new LinkedHashMap<AEKey,Long>();
            for(var q:rec.inputs.getOrDefault(ItemRecipeCapability.CAP,List.of())){
                var arg=ItemRecipeCapability.CAP.of(q.content);
                stock.merge(AEItemKey.of(arg.getItems()[0]),IvRecipeInputs.itemAmount(arg),Math::addExact);
            }
            for(var q:rec.inputs.getOrDefault(FluidRecipeCapability.CAP,List.of())){
                var arg=FluidRecipeCapability.CAP.of(q.content).copy();
                stock.merge(IvRecipeInputs.fluidKey(arg.getStacks()[0]),arg.getAmount(),Math::addExact);
            }
            var plan=IvRecipeInputs.plan(rec,stock,Map.of(),1);
            require(plan!=null,"Fluid plan");
            plan.forEach((k,v)->reagents.merge(k,v,Math::addExact));
            var out=IvRecipeInputs.outputs(rec.outputs).entrySet().stream()
                    .filter(row->row.getKey().getId().getPath().equals(e.getKey())).findFirst().orElseThrow();
            var key=(AEFluidKey)out.getKey();long n=out.getValue();
            expected.put(key,n);
            var rule=new CompoundTag();
            rule.putUUID("id",UUID.randomUUID());rule.putString("type",rec.recipeType.registryName.toString());
            rule.putString("recipe",rec.id.toString());rule.put("target",key.toTagGeneric());
            rule.putLong("low",1);rule.putLong("high",Math.max(1,n-1));rule.putLong("limit",7);
            rule.putInt("priority",2);rule.putInt("slot",-1);rule.putBoolean("enabled",true);list.add(rule);
            note("fluid."+e.getKey(),List.of(rec.id.toString(),plan.toString(),n,rec.duration,RecipeHelper.getInputEUt(rec)));
        }
        note("selectedFluids",expected.toString());
        require(expected.size()==3,"Find three real fluid recipes");
        root.getCompound("stockControl").put("rules",list);
        control.loadCustomPersistedData(root);
        var energy=factory.getEnergyContainer();
        energy.changeEnergy(energy.getEnergyCapacity());factoryEU=energy.getEnergyStored();
        var inv=fluidRack.getMainNode().getNode().getGrid().getStorageService().getInventory();
        reagents.forEach((k,n)->require(inv.insert(k,n,Actionable.MODULATE,IActionSource.ofPlayer(p))==n,"reagent "+k+" "+n));
        poll(control);
    }
    private static int complexity(GTRecipe r){
        return r.inputs.values().stream().mapToInt(List::size).sum()*1000+
                r.outputs.values().stream().mapToInt(List::size).sum()*200+Math.min(150,r.duration);
    }
    private void balanceFluids(ServerPlayer p){
        var inv=fluidRack.getMainNode().getNode().getGrid().getStorageService().getInventory();
        var received=new TreeMap<String,Long>();
        expected.forEach((k,n)->received.put(k.getId().toString(),inv.extract(k,Long.MAX_VALUE,Actionable.SIMULATE,IActionSource.ofPlayer(p))));
        var rules=(List<?>)get(control,"rules");
        note("fluidResult",List.of(received,factoryEU-factory.getEnergyContainer().getEnergyStored(),
                rules.stream().map(q->get(q,"status")+" "+get(q,"detail")).toList()));
        require(IvBuffers.jobs(feed).isEmpty(),"Drained all fluid orders");
        expected.forEach((k,n)->require(received.get(k.getId().toString()).equals(n),"Fluid yield "+k));
        reagents.forEach((k,n)->require(inv.extract(k,Long.MAX_VALUE,Actionable.SIMULATE,IActionSource.ofPlayer(p))==0,"Excess input "+k));
    }


    private final WorkableElectricMultiblockMachine[] basic=new WorkableElectricMultiblockMachine[2];
    private final ItemBusPartMachine[] inputs=new ItemBusPartMachine[2];
    private ItemBusPartMachine result;
    private FluidHatchPartMachine tank;
    private long supplyEU;

    private MetaMachine place(ServerPlayer p,BlockPos pos,BlockState state) {
        p.serverLevel().setBlockAndUpdate(pos,state);
        var part=MetaMachine.getMachine(p.serverLevel(),pos);
        if(part instanceof IMachineLife life)life.onMachinePlaced(p,ItemStack.EMPTY);
        if(part.hasFrontFacing())part.setFrontFacing(Direction.NORTH);
        return part;
    }
    private void line(ServerPlayer p,int i){
        var id=new ResourceLocation("gtceu",i==0?"vacuum_freezer":"large_gas_collector");
        var def=(MultiblockMachineDefinition)GTRegistries.MACHINES.get(id);
        var pattern=(BlockPatternAccessor)def.getPatternFactory().get();
        var cells=pattern.gtlEnhancedcore$getBlockMatches();
        var center=pattern.enhanced$getCenterOffset();
        var solid=block(i==0?"gtceu:frostproof_machine_casing":"gtceu:solid_machine_casing");
        var cache=new IdentityHashMap<TraceabilityPredicate,List<BlockState>>();
        var ports=new ArrayList<BlockPos>();
        var base=new BlockPos(60,105+18*i,-16);
        for(int z=0;z<cells.length;z++)for(int y=0;y<cells[z].length;y++)for(int x=0;x<cells[z][y].length;x++){
            var rule=cells[z][y][x];
            if(rule.isAny())continue;
            var pos=base.offset(pattern.enhanced$chamberOffset(x-center[0],y-center[1],z-center[4],
                    Direction.NORTH,Direction.NORTH,false));
            if(pos.equals(base))continue;
            var states=cache.computeIfAbsent(rule,r->Stream.concat(r.common.stream(),r.limited.stream())
                    .filter(s->s.candidates!=null).flatMap(s->Arrays.stream(s.candidates.get())).map(s->s.getBlockState()).toList());
            if(states.isEmpty())continue;
            var state=states.getFirst();
            if(states.size()>1&&states.stream().anyMatch(s->s.is(solid))){
                ports.add(pos);state=solid.defaultBlockState();
            }
            p.serverLevel().setBlock(pos,state,2|16);
        }
        place(p,ports.get(0),GTMachines.AUTO_MAINTENANCE_HATCH.defaultBlockState());
        place(p,ports.get(1),GTMachines.ENERGY_INPUT_HATCH[i==0?1:5].defaultBlockState());
        inputs[i]=(ItemBusPartMachine)place(p,ports.get(2),GTMachines.ITEM_IMPORT_BUS[4].defaultBlockState());
        if(i==0)result=(ItemBusPartMachine)place(p,ports.get(3),GTMachines.ITEM_EXPORT_BUS[4].defaultBlockState());
        else {
            place(p,ports.get(3),GTMachines.ITEM_IMPORT_BUS[4].defaultBlockState());
            tank=(FluidHatchPartMachine)place(p,ports.get(4),GTMachines.FLUID_EXPORT_HATCH[4].defaultBlockState());
        }
        var host=basic[i]=(WorkableElectricMultiblockMachine)place(p,base,def.defaultBlockState());
        host.setWorkingEnabled(false);
        note("line"+i,List.of(id.toString(),base.toShortString(),host.getClass().getName(),host.getRecipeLogic().getClass().getName()));
    }
    private void openMeter(ServerPlayer p,WorkableElectricMultiblockMachine host){
        var pos=host.getPos();var dir=host.getFrontFacing();var stand=pos.relative(dir,3);
        p.teleportTo(p.serverLevel(),stand.getX()+.5,stand.getY()-.5,stand.getZ()+.5,dir.getOpposite().toYRot(),0);
        p.setShiftKeyDown(false);p.setItemInHand(InteractionHand.MAIN_HAND,Production.meter.asStack());
        require(p.gameMode.useItemOn(p,p.serverLevel(),p.getMainHandItem(),InteractionHand.MAIN_HAND,
                new BlockHitResult(pos.getCenter(),dir,pos,false)).consumesAction(),"Use meter "+pos);
    }
    private void runLine(ServerPlayer p,int i){
        var host=basic[i];
        require(host.isFormed(),"Ordinary machine pattern");
        var e=host.getEnergyContainer();e.changeEnergy(e.getEnergyCapacity());supplyEU=e.getEnergyStored();
        var type=host.getRecipeType();
        for(int j=0;j<=i;j++){
            var material=j==0?Items.APPLE:Items.CARROT;
            var rec=GTRecipeBuilder.of(new ResourceLocation("enhancedcore_audit","line_"+i+"_"+j),type)
                    .inputItems(material).EUt(i==0?8:32).duration(i==0?32:80);
            if(i==0){
                rec.notConsumable(Items.STICK).outputItems(Items.GOLD_NUGGET);
                inputs[i].getInventory().setStackInSlot(2,new ItemStack(Items.STICK));
            }
            else rec.outputFluids(FluidStack.create(Fluids.WATER,7));
            require(type.getLookup().addRecipe(rec.buildRawRecipe()),"Transient fixture recipe");
            inputs[i].getInventory().setStackInSlot(j,new ItemStack(material));
        }
        host.setWorkingEnabled(true);host.getRecipeLogic().markLastRecipeDirty();
    }
    private void checkLine(ServerPlayer p,int i){
        var host=basic[i];
        long debit=supplyEU-host.getEnergyContainer().getEnergyStored();
        long produced=i==0?result.getInventory().getStackInSlot(0).getCount():tank.tank.getFluidInTank(0).getAmount();
        note("physical"+i,List.of(debit,produced,inputs[i].getInventory().getStackInSlot(0).toString(),
                host.isFormed(),host.getRecipeLogic().getStatus().toString()));
        if(i==0)require(inputs[i].getInventory().getStackInSlot(2).is(Items.STICK),"Reusable input drained");
        results.put("debit"+i,debit);
        require(debit>0&&produced==(i==0?1:14),"Physical "+i);
    }
    private void verifyLine(CompoundTag tag,int i){
        note("ordinary"+i,tag.toString());
        long used=0,done=0,sent=0;
        for(var row:tag.getList("items",10)){
            var r=(CompoundTag)row;
            used+=Long.parseLong(r.getString("used"));done+=Long.parseLong(r.getString("done"));sent+=Long.parseLong(r.getString("out"));
        }
        require(tag.getBoolean("unknownME")&&tag.getInt("batches")>0&&used==i+1&&done==(i==0?1:14)&&sent==done,"Ordinary IO "+i);
        require(!tag.getBoolean("unknownEU")&&tag.getString("eu").equals(results.get("debit"+i).toString()),"Ordinary energy "+i);
        require(tag.getInt("ticks.working")>0,"Ordinary time "+i);
        if(i==1){
            long threads=Long.parseLong(tag.getString("maxThreads"));
            require(threads==20L*tag.getInt("ticks")&&Long.parseLong(tag.getString("maxParallel"))==100000L*threads,
                    "ADD per-recipe ceiling must scale with threads");
            require(Long.parseLong(tag.getString("threads"))==2L*tag.getInt("ticks.working")
                    &&Long.parseLong(tag.getString("parallel"))==2L*tag.getInt("ticks.working"),"Simultaneous ADD work");
        }
    }

    private static <T> T findWidget(com.lowdragmc.lowdraglib.gui.widget.Widget widget,Class<T> type) {
        if(type.isInstance(widget))return type.cast(widget);
        if(widget instanceof com.lowdragmc.lowdraglib.gui.widget.WidgetGroup group)for(var child:group.widgets){
            T answer=findWidget(child,type);if(answer!=null)return answer;
        }
        return null;
    }
    private void step(Minecraft mc)throws Exception {
        delay=10;
        switch(phase){
            case 0 -> {size(mc,960,600,2);delay=42;}
            case 1 -> run(mc,p->{build(p);assemble(p,0);assemble(p,1);});
            case 2 -> {
                if(!baseReady){run(mc,ProductionControlChecks::awaitBase);return;}
                verifyEquipment(mc);
                run(mc,p->{
                    menu(p);
                    var found=p.serverLevel().getRecipeManager().getRecipeIds().filter(x->x.getPath().contains("me_production_meter")
                            ||x.getPath().contains("me_passive_production_hatch")).map(Object::toString).toList();
                    note("equipment",found);require(found.size()==2,"Server assembler recipes");
                });
            }
            case 3 -> {shot(mc,"mine");click(mc,248,70);}
            case 4 -> {click(mc,249,210);delay=35;}
            case 5 -> run(mc,p->{
                bind(p);});
            case 60 -> {
                if(!networkReady){
                    if(age++>30)throw new IllegalStateException("Ore drive failed to boot");
                    run(mc,p->{
                        var n=drive(p).getMainNode().getNode();
                        networkReady=n!=null&&n.isActive();
                        if(age==2||age==28||networkReady)note("network"+age,List.of(String.valueOf(n),n!=null&&n.isActive(),n!=null&&n.isPowered(),
                                n==null?"":n.getGrid().getNodes().toString(),String.valueOf(drive),String.valueOf(core)));
                    });
                    return;
                }
                age=0;
                run(mc,p->{var inv=inventory(p);require(inv.insert(AEItemKey.of(Items.RAW_IRON),128,Actionable.MODULATE,IActionSource.ofPlayer(p))==128,"Raw iron");
                m.getEnergyContainer().changeEnergy(m.getEnergyContainer().getEnergyCapacity());
            });}
            case 6 -> {delay=65;run(mc,ProductionControlChecks::menu);}
            case 7 -> {
                var q=get(panel(mc),"lookup");
                if(((List<?>)get(q,"names")).size()<(int)get(q,"expected"))return;
                note("index",get(q,"expected"));
                for(var s:List.of("粗铁","cutie","ct","RAW IRON","minecraft:raw_iron")){
                    boolean ok=new MaterialSearch(s).matches(AEItemKey.of(Items.RAW_IRON));
                    note("match."+s,ok);require(ok,"Missing search "+s);
                }
                var panel=panel(mc);
                boolean name=(boolean)get(panel,"byName"),stock=(boolean)get(panel,"onlyStocked");
                click(mc,10,136);
                require((int)get(panel,"page")==0&&(boolean)get(panel,"byName")!=name,"Ore sort remains clickable");
                click(mc,10,136);click(mc,10,182);
                require((boolean)get(panel,"byName")==name&&(boolean)get(panel,"onlyStocked")!=stock,"Ore stock filter");
                click(mc,10,182);
                require((boolean)get(panel,"onlyStocked")==stock,"Restore original filter");
                note("sortAndFilter",true);
                query(mc,"ct",14);
            }
            case 8 -> {shot(mc,"raw");clear(mc,14);click(mc,58,15);}
            case 9 -> query(mc,"镍粉",14);
            case 10 -> {ore(mc,"镍粉");clear(mc,14);}
            case 62 -> query(mc,"niefen",14);
            case 11 -> {ore(mc,"niefen");clear(mc,14);}
            case 63 -> query(mc,"nf",14);
            case 12 -> {
                ore(mc,"nf");clear(mc,14);
                mc.getLanguageManager().setSelected("en_us");mc.options.languageCode="en_us";
                mc.getLanguageManager().onResourceManagerReload(mc.getResourceManager());
            }
            case 106 -> {query(mc,"Nickel Dust",14);delay=18;}
            case 107 -> {
                ore(mc,"Nickel Dust");
                var row=((List<?>)get(get(panel(mc),"lookup"),"page")).getFirst();
                var nickel=(AEKey)get(row,"product");
                String label=MaterialSearch.display(nickel).getString();
                note("english",List.of(label,Production.meter.asStack().getHoverName().getString(),Production.hatch.asStack().getHoverName().getString()));
                require(label.toLowerCase(Locale.ROOT).contains("nickel")&&new MaterialSearch(label).matches(nickel)
                        &&new MaterialSearch("gtceu:nickel_dust").matches(nickel)&&!new MaterialSearch("nickel raw_iron").matches(nickel),
                        "English product or multiword search");
                clear(mc,14);
                mc.getLanguageManager().setSelected("zh_cn");mc.options.languageCode="zh_cn";
                mc.getLanguageManager().onResourceManagerReload(mc.getResourceManager());
            }
            case 108 -> {query(mc,"nf",14);delay=16;}
            case 109 -> {
                var hit=((List<?>)get(get(panel(mc),"lookup"),"page")).getFirst();
                require(MaterialSearch.display((AEKey)get(hit,"product")).getString().contains("镍粉"),"Restored Chinese index");
                click(mc,244,113);
            }
            case 13 -> {
                var hits=(List<?>)get(get(panel(mc),"lookup"),"page");
                note("priority",hits.toString());
                require((int)get(hits.getFirst(),"priority")==1,"Priority edit");
                click(mc,108,48);
            }
            case 14 -> {require((int)get(panel(mc),"page")==1,"Recipe page");note("recipeOpened",get(panel(mc),"page"));shot(mc,"route");click(mc,11,16);}
            case 110 -> {
                var hit=((List<?>)get(get(panel(mc),"lookup"),"page")).getFirst();
                var extra=(List<?>)get(hit,"extra");note("nickelRolls",extra.toString());
                require(!extra.isEmpty(),"Repeated products were dropped");
                shot(mc,"rolls");
                double x=(mc.screen.width-310)/2+37, y=(mc.screen.height-228)/2+51;
                mc.screen.mouseClicked(x,y,1);mc.screen.mouseReleased(x,y,1);
            }
            case 111 -> {
                var ui=panel(mc);note("locate",get(ui,"query"));
                require(get(ui,"query").equals("minecraft:raw_iron")&&(int)get(get(ui,"lookup"),"mode")==0,"Right-click ore location");
                shot(mc,"located");
            }
            case 61 -> click(mc,247,91);
            case 15 -> query(mc,"cutie",41);
            case 16 -> {
                var page=panel(mc);
                if(((List<?>)get(page,"filterDirectory")).size()<(int)get(page,"filterTotal"))return;
                shot(mc,"blacklist");note("blacklist",get(page,"filterQuery"));
                require(((Set<?>)get(page,"listed")).isEmpty()&&!((List<?>)get(page,"filteredRows")).isEmpty(),"Read-only search");
                mc.screen.onClose();
            }
            case 81 -> run(mc,p->openMeter(p,m));
            case 82 -> click(mc,108,16);
            case 83 -> click(mc,46,39);
            case 84 -> {
                mc.screen.onClose();
                run(mc,p->{oreEnergy=m.getEnergyContainer().getEnergyStored();supplyOre=true;menu(p);});
            }
            case 85 -> {click(mc,245,70);delay=100;}
            case 86 -> {mc.screen.onClose();run(mc,p->openMeter(p,m));}
            case 87 -> click(mc,101,16);
            case 88 -> click(mc,36,40);
            case 89 -> {
                var report=data(mc).getCompound("last");
                note("oreReport",report.toString());shot(mc,"ore-report");mc.screen.onClose();
                run(mc,p->{
                    supplyOre=false;
                    long debit=oreEnergy-m.getEnergyContainer().getEnergyStored();
                    var inv=inventory(p);
                    long count=0;
                    note("oreDebit",debit);
                    require(report.getString("eu").equals(""+debit)&&debit>0&&report.getInt("batches")>0,"Ore power");
                    for(var value:report.getList("items",10)){
                        var r=(CompoundTag)value;var key=AEKey.fromTagGeneric(r.getCompound("key"));
                        if(key.equals(AEItemKey.of(Items.RAW_IRON)))count+=Long.parseLong(r.getString("used"));
                        else {
                            long stock=inv.extract(key,Long.MAX_VALUE,Actionable.SIMULATE,IActionSource.ofPlayer(p));
                            require(r.getString("done").equals(""+stock)&&r.getString("me").equals(""+stock),"Actual ore rolls "+key);
                        }
                    }
                    require(count==128,"Raw iron consumed "+count);
                });
            }
            case 17 -> {
                run(mc,p->{p.teleportTo(p.serverLevel(),65,85,3,0,0);});delay=65;
            }
            case 18 -> run(mc,this::prove);
            case 19,25 -> {int index=phase==19?0:1;run(mc,p->use(p,index,false));}
            case 20,26 -> {note("hatch"+phase,data(mc).toString());click(mc,phase==20?32:144,37);}
            case 21,27,34 -> {type(mc,route);delay=18;}
            case 22,28,35 -> {
                var rows=(List<?>)get(mc.screen,"filtered");
                if(rows.isEmpty()&&age++<35)return;
                age=0;note("pick"+phase,List.of(rows.toString(),get(mc.screen,"query"),((List<?>)get(mc.screen,"choices")).size()));
                require(!rows.isEmpty(),"Missing recipe");
                if(phase==22||phase==28)shot(mc,phase==22?"picker":"patterns");
                click(mc,54,65);
            }
            case 23,29 -> {
                var q=data(mc).getList("rules",10).getCompound(0);
                note("rule"+phase,q.toString());
                require(q.getString("recipe").equals(route)&&q.getLong("high")==quantity&&q.getInt("slot")== (phase==23?-1:0),"Selected recipe or slot");
                click(mc,271,63);
            }
            case 24,30 -> {
                require(data(mc).getList("rules",10).getCompound(0).getBoolean("enabled"),"Toggle");
                shot(mc,"rules-"+phase);
                if(phase==24)click(mc,41,61);else mc.screen.onClose();
            }
            case 90 -> {shot(mc,"edit");click(mc,175,134);}
            case 91 -> {
                var rules=data(mc).getList("rules",10);
                require(rules.size()==2&&!rules.getCompound(1).getBoolean("enabled"),"Copy must start disabled");
                click(mc,38,91);
            }
            case 92 -> {
                ((net.minecraft.client.gui.components.EditBox)get(mc.screen,"low")).setValue("1000000");
                ((net.minecraft.client.gui.components.EditBox)get(mc.screen,"high")).setValue("5000000");
                ((net.minecraft.client.gui.components.EditBox)get(mc.screen,"limit")).setValue("32");
                click(mc,36,132);
            }
            case 97 -> click(mc,103,134);
            case 93 -> {
                var row=data(mc).getList("rules",10).getCompound(1);
                note("copied",row.toString());
                require(row.getLong("low")==1000000&&row.getLong("high")==5000000&&row.getLong("limit")==32&&row.getInt("priority")==1,"Rule editing");
                click(mc,38,91);
            }
            case 94 -> {shot(mc,"edit-copy");click(mc,255,132);}
            case 95 -> {
                require(data(mc).getList("rules",10).size()==2&&(boolean)get(mc.screen,"confirm"),"Deletion without explicit confirmation");
                click(mc,255,132);
            }
            case 96 -> {
                require(data(mc).getList("rules",10).size()==1,"Confirmed delete");
                note("ruleControls",true);mc.screen.onClose();
            }
            case 116 -> run(mc,p->{
                var b=buffers[1];var original=b.getPatternInventory().getStackInSlot(0);
                var details=((IvBufferMethods)(Object)b).iv$realPattern(0,original);
                require(details!=null,"Published slot route");
                IvCancellation.setAccepting(b,false);
                require(!IvBuffers.push(b,details,new KeyCounter[0])&&IvBuffers.jobs(b).isEmpty(),"Paused buffer must reject dispatch");
                use(p,1,true);
            });
            case 117 -> {
                var check=data(mc).getCompound("check");note("refusal",check.toString());
                require(check.getString("source").equals("refused")&&check.getString("slot").endsWith("#1")
                        &&check.toString().contains("diagnostic.iv_off"),"Rejected slot diagnosis");
                shot(mc,"refused");mc.screen.onClose();run(mc,p->IvCancellation.resume(buffers[1]));
            }
            case 31 -> run(mc,p->use(p,0,true));
            case 32 -> {note("basic",data(mc).getCompound("check").toString());shot(mc,"diagnosis");click(mc,261,57);}
            case 33 -> {shot(mc,"conditions");click(mc,115,58);}
            case 36 -> {
                var check=data(mc).getCompound("check");note("selected",check.toString());
                require(check.getString("source").equals("selected")&&check.getString("recipe").equals(route)
                        &&check.toString().contains("name:\"input\"")&&check.toString().contains("name:\"energy\""),"Select diagnostic");
                shot(mc,"selected");click(mc,110,17);
            }
            case 37 -> {click(mc,46,39);delay=22;}
            case 38 -> {
                note("started",data(mc).getCompound("sample").toString());
                require(data(mc).contains("sample"),"Start");mc.screen.onClose();run(mc,this::stage);delay=43;
            }
            case 39 -> run(mc,this::arm);
            case 40 -> {if(!held){delay=1;return;}run(mc,p->use(p,0,true));}
            case 41 -> {
                var check=data(mc).getCompound("check");note("backpressure",check.toString());
                require(check.getString("source").equals("buffer")&&check.getString("slot").contains("#1"),"Refusal location");
                shot(mc,"blocked");click(mc,110,14);
            }
            case 42 -> {shot(mc,"pending");mc.screen.onClose();delay=90;}
            case 43 -> {if(armed)return;run(mc,this::end);}
            case 44 -> {run(mc,p->use(p,0,true));size(mc,1280,720,3);}
            case 45 -> click(mc,107,14);
            case 46 -> {
                if(data(mc).contains("sample"))return;
                shot(mc,"report");measure(data(mc).getCompound("last"));size(mc,640,480,2);
            }
            case 47 -> {shot(mc,"small");mc.screen.onClose();size(mc,960,600,2);run(mc,this::queueReference);delay=72;}
            case 100 -> run(mc,p->{
                var j=IvBuffers.jobs(buffers[1]).getFirst();
                long debit=beforeReference-machines[1].getEnergyContainer().getEnergyStored();
                note("referenced",List.of(j.slot,j.completedOperations,j.pending.toString(),debit));
                require(j.completedOperations==1&&j.pendingProduct(product)==quantity&&debit>0,"Reference completion");
                use(p,1,true);
            });
            case 101 -> {
                require(data(mc).getCompound("check").getString("source").equals("buffer"),"Prior output diagnosis");
                click(mc,105,16);
            }
            case 102 -> click(mc,35,39);
            case 103 -> {
                require(data(mc).contains("sample"),"Start prior test");run(mc,p->store(p).getInternalInventory().setItemDirect(0,cell));delay=65;
            }
            case 104 -> {
                run(mc,p->{require(IvBuffers.jobs(buffers[1]).isEmpty()&&count(p,product)==quantity,"Prior transfer");});click(mc,40,39);
            }
            case 105 -> {
                verifyPrior(data(mc).getCompound("last"));shot(mc,"previous");mc.screen.onClose();run(mc,this::buildFactory);delay=70;
            }
            case 48 -> {run(mc,this::fluids);delay=390;}
            case 49 -> run(mc,this::balanceFluids);
            case 114 -> run(mc,p->use(p,control.getPos(),factory.getFrontFacing(),false));
            case 115 -> {
                var list=data(mc).getList("rules",10);
                require(list.size()==3,"Fluid rows");
                for(var tag:list){
                    var rule=(CompoundTag)tag;
                    var key=AEKey.fromTagGeneric(rule.getCompound("target"));
                    require(expected.get(key)==rule.getLong("stored")&&rule.getLong("working")==0&&rule.getLong("pending")==0&&
                            rule.getLong("planned")==0,"Settled fluid rule "+key);
                }
                note("ruleFluids",list.toString());shot(mc,"fluids");mc.screen.onClose();
            }
            case 50 -> {run(mc,p->{line(p,0);line(p,1);});delay=60;}
            case 51,71 -> {int i=phase==51?0:1;run(mc,p->openMeter(p,basic[i]));}
            case 52,72 -> click(mc,109,17);
            case 53,73 -> click(mc,41,40);
            case 54,74 -> {int i=phase==54?0:1;run(mc,p->runLine(p,i));delay=100;}
            case 55,75 -> {int i=phase==55?0:1;click(mc,41,40);run(mc,p->checkLine(p,i));}
            case 56,76 -> {
                int i=phase==56?0:1;
                shot(mc,"ordinary-"+i);
                try{verifyLine(data(mc).getCompound("last"),i);}catch(AssertionError error){errors.add(error.toString());}
                mc.screen.onClose();
            }
            case 118 -> {
                run(mc,p->{
                    var pos=basic[0].getPos();var face=basic[0].getFrontFacing();var stand=pos.relative(face,3);
                    p.teleportTo(p.serverLevel(),stand.getX()+.5,stand.getY()-.5,stand.getZ()+.5,face.getOpposite().toYRot(),0);
                    p.setShiftKeyDown(false);
                    p.setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(Objects.requireNonNull(ForgeRegistries.ITEMS.getValue(
                            new ResourceLocation("gtlcore:ultimate_terminal")))));
                    p.inventoryMenu.broadcastChanges();
                });
                delay=20;
            }
            case 119 -> { require(mc.screen==null,"Terminal entry");mc.gameMode.useItem(mc.player,InteractionHand.MAIN_HAND);delay=23; }
            case 120 -> {
                var gui=mc.screen;int x=gui.width/2-8,y=gui.height/2-49;
                gui.mouseClicked(x,y,0);gui.mouseReleased(x,y,0);delay=22;
            }
            case 121 -> {
                require(mc.screen==null,"Pick a hatch controller");
                var at=new BlockPos(60,105,-16);
                mc.gameMode.useItemOn(mc.player,InteractionHand.MAIN_HAND,new BlockHitResult(at.getCenter().add(0,0,-.5),Direction.NORTH,at,false));
                delay=37;
            }
            case 122 -> {
                require(mc.screen!=null&&mc.screen.getClass().getName().endsWith(".builddesk.DeskScreen"),"Open 01 desk");
                shot(mc,"joint-desk");mc.screen.onClose();delay=16;
            }
            case 123 -> {
                run(mc,p->{
                    var tool=new ItemStack(Objects.requireNonNull(ForgeRegistries.ITEMS.getValue(new ResourceLocation("gtl_enhancedcore:me_process_terminal"))));
                    p.setItemInHand(InteractionHand.MAIN_HAND,tool);p.setShiftKeyDown(true);
                    p.teleportTo(p.serverLevel(),rack.getX()+.5,rack.getY()+1.5,rack.getZ()+.5,0,90);
                    var bound=p.gameMode.useItemOn(p,p.serverLevel(),tool,InteractionHand.MAIN_HAND,
                            new BlockHitResult(rack.getCenter(),Direction.UP,rack,false));
                    require(bound.consumesAction()&&p.getMainHandItem().getTagElement("ProcessTerminalGrid")!=null,"Bind 02 review");
                    p.setShiftKeyDown(false);p.inventoryMenu.broadcastChanges();
                });
                delay=18;
            }
            case 124 -> {
                run(mc,p->{
                    var at=machines[1].getPos();var face=machines[1].getFrontFacing();var stand=at.relative(face,3);
                    p.teleportTo(p.serverLevel(),stand.getX()+.5,stand.getY()-.5,stand.getZ()+.5,face.getOpposite().toYRot(),0);
                    p.gameMode.useItemOn(p,p.serverLevel(),p.getMainHandItem(),InteractionHand.MAIN_HAND,
                            new BlockHitResult(at.getCenter(),face,at,false));
                });delay=60;
            }
            case 125 -> {
                require(mc.screen!=null&&mc.screen.getClass().getName().endsWith(".processreview.ReviewScreen"),"Open 02 review");
                shot(mc,"joint-review");mc.screen.onClose();delay=13;
            }
            case 126 -> {run(mc,p->use(p,basic[0].getPos(),basic[0].getFrontFacing(),false));delay=22;}
            case 127 -> {
                var menu=(com.lowdragmc.lowdraglib.gui.modular.ModularUIContainer)mc.player.containerMenu;
                var fancy=findWidget(menu.getModularUI().mainGroup,com.gregtechceu.gtceu.api.gui.fancy.FancyMachineUIWidget.class);
                var tabs=fancy.getSideTabsWidget();
                boolean clicked=false;
                for(int x=tabs.getPositionX()-30;x<tabs.getPositionX()+tabs.getSizeWidth()+40&&!clicked;x+=2)
                    for(int y=tabs.getPositionY()-20;y<tabs.getPositionY()+tabs.getSizeHeight()+50;y+=2){
                        var tab=tabs.getHoveredTab(x,y);
                        if(tab==null||!tab.getClass().getName().endsWith(".grid.GridTab"))continue;
                        mc.screen.mouseClicked(x+2,y+2,0);mc.screen.mouseReleased(x+2,y+2,0);
                        clicked=true;break;
                    }
                require(clicked,"04 settings tab");delay=26;
            }
            case 128 -> {
                var menu=(com.lowdragmc.lowdraglib.gui.modular.ModularUIContainer)mc.player.containerMenu;
                var panel=findWidget(menu.getModularUI().mainGroup,
                        Class.forName("com.gtl.enhancedcore.common.grid.GridPanel"));
                require(panel!=null&&get(panel,"view")!=null,"04 grid settings");
                shot(mc,"joint-settings");mc.screen.onClose();delay=16;
            }
            case 77 -> run(mc,p->{
                try{
                    var type=com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine.class;
                    var start=ProductionMeter.class.getDeclaredMethod("start",ServerPlayer.class,type,boolean.class);
                    var stop=ProductionMeter.class.getDeclaredMethod("stop",ServerPlayer.class,type);
                    start.setAccessible(true);stop.setAccessible(true);
                    require((boolean)start.invoke(null,p,basic[1],false)&&!(boolean)start.invoke(null,p,basic[1],false),"Duplicate sample");
                    stop.invoke(null,p,basic[1]);
                }catch(ReflectiveOperationException ex){throw new AssertionError(ex);}
                openMeter(p,basic[1]);
            });
            case 78 -> click(mc,110,14);
            case 79 -> {
                var sample=data(mc).getCompound("last");
                require(!sample.isEmpty()&&sample.getInt("ticks")==0&&sample.getString("eu").equals("0")&&
                        sample.getString("state").equals("stopped"),"Stopped at tick zero");
                note("zero",sample.toString());shot(mc,"zero");
                settle=true;click(mc,119,39);delay=23;
            }
            case 80 -> {
                require(data(mc).contains("sample")&&!settle,"Remeasure");
                if(checkGrid){
                    var sample=data(mc).getCompound("sample");
                    note("settled",sample.toString());require(sample.getString("eu").equals("1000"),"Grid receipt double counted");
                    shot(mc,"grid");
                }
                mc.screen.onClose();
                run(mc,p->{
                    var nether=Objects.requireNonNull(p.server.getLevel(net.minecraft.world.level.Level.NETHER));
                    p.teleportTo(nether,0.5,152,0.5,0,0);
                });
                delay=55;
            }
            case 112 -> run(mc,p->{
                try{
                    var previous=ProductionMeter.class.getDeclaredMethod("previous",ServerPlayer.class);
                    previous.setAccessible(true);var report=previous.invoke(null,p);
                    note("travel",List.of(p.serverLevel().dimension().location().toString(),get(report,"state"),get(report,"ticks")));
                    require(get(report,"state").equals("interrupted")&&!ProductionMeter.watching(),"Travel interruption");
                    if(checkGrid)require(get(report,"energy").equals(BigInteger.valueOf(1000)),"Confirmed debit");
                }catch(ReflectiveOperationException ex){throw new AssertionError(ex);}
            });
            case 113 -> done=true;
        }
        phase=switch(phase){
            case 5->60;case 60->6;case 10->62;case 62->11;case 11->63;case 63->12;case 12->106;case 109->13;
            case 14->110;case 111->61;case 61->15;case 16->81;case 89->17;case 56->71;case 80->112;case 47->100;case 105->48;case 49->114;case 115->50;case 24->90;case 92->97;case 97->93;case 96->25;case 30->116;case 117->31;
            case 76->run.equals(Files.readString(dir.resolve("production.joint")).trim())?118:77;case 128->77;default->phase+1;
        };
    }
}
