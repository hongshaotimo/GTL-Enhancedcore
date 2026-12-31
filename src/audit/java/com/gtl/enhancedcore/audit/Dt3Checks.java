package com.gtl.enhancedcore.audit;

import com.google.gson.GsonBuilder;
import appeng.api.crafting.PatternDetailsHelper;
import appeng.api.stacks.*;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraftforge.registries.ForgeRegistries;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.data.recipe.builder.GTRecipeBuilder;
import com.gregtechceu.gtceu.common.machine.multiblock.part.EnergyHatchPartMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.ItemBusPartMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.FluidHatchPartMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.ParallelHatchPartMachine;
import com.gregtechceu.gtceu.common.data.GTMachines;

import com.gregtechceu.gtceu.api.registry.GTRegistries;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.*;
import net.minecraft.world.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.fml.common.Mod;
import java.util.*;
import java.nio.file.*;
import java.io.*;


import static com.gtl.enhancedcore.audit.Dt3Fixture.*;
import com.gregtechceu.gtceu.integration.jei.recipe.GTRecipeTypeCategory;
import com.gtl.enhancedcore.common.item.PatternGeneratorRecipes;
import com.gtl.enhancedcore.common.recipe.Dt3RecipeTypes;
import com.gtl.enhancedcore.common.recipe.iv.*;
import com.lowdragmc.lowdraglib.side.fluid.FluidStack;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.gtlcore.gtlcore.common.data.GTLRecipeTypes;
import org.gtlcore.gtlcore.integration.ae2.pattern.PatternQuickUploadMetadata;

@Mod("enhancedcore_audit")
public class Dt3Checks {
    static String WORLD;
    static final String NAME="gtceu:dimensionally_transcendent_plasma_forge";
    static volatile String requested;
    static volatile boolean gui, jade, jei;
    static int shotAge;
    static boolean shot;
    static volatile boolean start,done,stopped;
    static int ticks,frames,client;
    static String mode;
    static Path dir;
    static final Map<String,Object> events=Collections.synchronizedMap(new LinkedHashMap<>());
    static final List<String> errors=Collections.synchronizedList(new ArrayList<>());
    public Dt3Checks(){
        if(!Boolean.getBoolean("gtl.dt3Checks"))return;
        MinecraftForge.EVENT_BUS.addListener(this::client);
        MinecraftForge.EVENT_BUS.addListener(this::server);
        MinecraftForge.EVENT_BUS.addListener(this::stopped);
    }
    void stopped(ServerStoppedEvent e){stopped=true;}
    static void note(String key,Object value){
        System.out.println("[dt3probe] "+key+" "+value);events.put(key,value);
    }
    static void require(boolean ok,String text){if(!ok)throw new AssertionError(text);}
    static void fail(Throwable e){var out=new StringWriter();e.printStackTrace(new PrintWriter(out));errors.add(out.toString());e.printStackTrace();}
    static void save(){
        try{Files.writeString(dir.resolve("dt3-"+mode+".json"),new GsonBuilder().setPrettyPrinting().create().toJson(
          Map.of("status",stopped&&errors.isEmpty()?"PASS":"RUNNING_OR_FAILED","errors",errors,"serverStopped",stopped,"events",events)));}
        catch(IOException err){throw new UncheckedIOException(err);}
    }
    void client(TickEvent.ClientTickEvent e){
        if(e.phase!=TickEvent.Phase.END)return;
        var mc=Minecraft.getInstance();
        try{
            if(mc.getOverlay()!=null)return;
            if(client==0){
                dir=mc.gameDirectory.toPath().toAbsolutePath().normalize();
                require(dir.getParent().getParent().endsWith("_work") && Files.isRegularFile(dir.resolve("dt3.marker")), "Isolation");
                mode=Files.readString(dir.resolve("dt3.mode")).trim();
                require(mode.matches("v[0-9]+"), "Isolated run name");
                WORLD="dt3-"+mode;
                if(mc.screen instanceof com.gtl.enhancedcore.client.gui.ChangelogScreen){mc.screen.onClose();return;}
                if(!(mc.screen instanceof TitleScreen))return;
                require(!Files.exists(dir.resolve("saves/"+WORLD))&&mc.getConnection()==null,"Fresh save");
                var rules=new GameRules();
                rules.getRule(GameRules.RULE_DAYLIGHT).set(false,null);
                rules.getRule(GameRules.RULE_WEATHER_CYCLE).set(false,null);
                rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false,null);
                rules.getRule(GameRules.RULE_RANDOMTICKING).set(0,null);
                client=1;
                mc.createWorldOpenFlows().createFreshLevel(WORLD,new LevelSettings("DT-3 shared ports",GameType.CREATIVE,false,Difficulty.PEACEFUL,true,rules,WorldDataConfiguration.DEFAULT),
                    new WorldOptions(20261227L,false,false),r->r.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions());
            }else if(client==1&&mc.level!=null&&mc.player!=null&&mc.getSingleplayerServer()!=null){
                mc.setScreen(null);mc.options.pauseOnLostFocus=false;
                client=2;start=true;
            }else if(client==2&&!done){
                var name = requested;
                if (name == null) { shotAge = 0; return; }
                if (name.equals("jei") && shotAge == 0) checkJei();
                if (name.equals("gui") && mc.screen == null && shotAge++ < 55) return;
                if (mc.screen != null) {
                    // Keep the hidden test client's cursor away from the cancel tooltip.
                    for (var field : mc.mouseHandler.getClass().getDeclaredFields()) {
                        if (Set.of("xpos","ypos","f_91507_","f_91508_").contains(field.getName())) {
                            field.setAccessible(true);
                            field.setDouble(mc.mouseHandler,2);
                        }
                    }
                }
                if (++shotAge < 12) return;
                note("screen-"+name, mc.screen == null ? "game" : mc.screen.getClass().getName());
                try(var img=Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
                    img.writeToFile(dir.resolve(name+"-"+mode+".png"));
                }
                if (name.equals("jade")) jade = true;
                else {
                    if (name.equals("gui")) gui = true;
                    else jei = true;
                    if (mc.screen != null) mc.screen.onClose();
                }
                shotAge = 0;
                requested = null;
            }else if(client==2&&done){
                if(frames==0){mc.setScreen(new Tip());frames++;return;}
                if(frames++<26)return;
                if(!shot){try(var img=Screenshot.takeScreenshot(mc.getMainRenderTarget())){img.writeToFile(dir.resolve("tips-"+mode+".png"));}shot=true;mc.setScreen(null);}
                client=3;mc.level.disconnect();mc.clearLevel();mc.setScreen(new TitleScreen());
            }else if(client==3&&stopped){save();client=4;mc.stop();}
        }catch(Throwable e1){fail(e1);save();client=4;mc.stop();}
    }
    static final class Tip extends Screen {
        Tip(){super(Component.literal("DT-3"));}
        final ItemStack stack=item(NAME);
        boolean recorded=false;
        @Override public boolean isPauseScreen(){return false;}
        @Override public void render(GuiGraphics g,int x,int y,float dt){
            g.fillGradient(0,0,width,height,0x90172439,0xd00a0e16);
            if(!recorded){note("tips",getTooltipFromItem(minecraft,stack).stream().map(Component::getString).toList());recorded=true;}
            g.renderTooltip(font,stack,18,height/2);
        }
    }
    static ResourceLocation id(String s){return new ResourceLocation(s);}
    static ItemStack item(String s){return ForgeRegistries.ITEMS.getValue(id(s)).getDefaultInstance();}

    static void checkJei() {
        var runtime=mezz.jei.common.Internal.getJeiRuntime();
        var manager=runtime.getRecipeManager();
        var seen=new HashSet<ResourceLocation>();
        for(var table : List.of(GTLRecipeTypes.DIMENSIONALLY_TRANSCENDENT_PLASMA_FORGE_RECIPES,
                GTLRecipeTypes.STELLAR_FORGE_RECIPES,Dt3RecipeTypes.hot())) {
            var type=GTRecipeTypeCategory.TYPES.apply(table);
            var category=manager.getRecipeCategory(type);
            var recipes=manager.createRecipeLookup(type).get().toList();
            var catalysts=manager.createRecipeCatalystLookup(type).getItemStack()
                    .map(stack->String.valueOf(ForgeRegistries.ITEMS.getKey(stack.getItem()))).toList();
            note("jei-"+table.registryName.getPath(),List.of(category.getTitle().getString(),recipes.size(),catalysts));
            require(!recipes.isEmpty() && catalysts.contains(NAME),"JEI catalyst "+table.registryName+" "+catalysts);
            for(var wrapper:recipes)require(wrapper.recipe.getType()==table && seen.add(wrapper.recipe.id),"Duplicate JEI entry "+wrapper.recipe.id);
            if(table==Dt3RecipeTypes.hot())runtime.getRecipesGui().showRecipes(category,recipes,List.of());
        }
    }
    static int phase, age, commonTicks, lastProgress, powerStops;
    static long lastTick, actualDrain;
    static ItemBusPartMachine input, output;
    static FluidHatchPartMachine fluid;
    static ParallelHatchPartMachine parallel;
    static int peak;
    static GTRecipe liveHot;
    static long charged;
    static GTRecipe[] orders = new GTRecipe[4];
    static ItemStack[] patterns = new ItemStack[4];
    static final int DURATION = 128;
    static final int[] TEMP = {0, 32000, 32001, 62000};

    @SuppressWarnings({"unchecked","rawtypes"})
    static void recipes(ServerPlayer p) throws Exception {
        var manager = p.serverLevel().getRecipeManager();
        var normal = GTLRecipeTypes.DIMENSIONALLY_TRANSCENDENT_PLASMA_FORGE_RECIPES;
        var stellar = GTLRecipeTypes.STELLAR_FORGE_RECIPES;
        var hot = Dt3RecipeTypes.hot();
        var machineTypes = GTRegistries.MACHINES.get(id(NAME)).getRecipeTypes();
        note("mounted", Arrays.stream(machineTypes).map(t -> t.registryName.toString()).toList());
        require(hot != null && Set.of(machineTypes).equals(Set.of(normal, hot, stellar)), "Three recipe maps");
        var other = GTRegistries.MACHINES.get(id("gtladditions:forge_of_the_antichrist"));
        if (other != null) {
            note("antichrist",Arrays.stream(other.getRecipeTypes()).map(t -> t.registryName.toString()).toList());
            require(Arrays.asList(other.getRecipeTypes()).contains(hot), "Other forge retains hot recipes");
        }
        var types = List.of(stellar,normal,hot);
        var seen = new HashSet<ResourceLocation>();
        for (int i=0;i<3;i++) {
            var type = types.get(i);
            var list = manager.getAllRecipesFor(type);
            note("type-"+i,List.of(type.registryName.toString(),list.size(),
                    list.stream().map(x->x.data.getInt("ebf_temp")).sorted().toList()));
            require(!list.isEmpty(), "No live recipes "+type.registryName);
            for (var r : list) {
                int t = r.data.getInt("ebf_temp");
                require(seen.add(r.id) && r.getType()==type && (i==0 || (t>32000)==(i==2)), "Misrouted "+r.id+" "+t);
                var stack=PatternGeneratorRecipes.encode(PatternGeneratorRecipes.describe(r),p);
                require(PatternQuickUploadMetadata.readRecipeTypeIds(stack).equals(Set.of(type.registryName)), "Generated tag "+r.id);
            }
        }
        note("livePatterns",seen.size());
        // Deliberately identical inputs AND outputs for the first three tests.
        for (int i=0;i<4;i++) {
            var builder = GTRecipeBuilder.of(id("enhancedcore_audit:dt3_"+i),i==0 ? stellar : normal)
                    .inputItems(i==3 ? Items.SAND : Items.DIRT).outputItems(i==3 ? Items.EMERALD : Items.GOLD_INGOT)
                    .outputFluids(FluidStack.create(Fluids.WATER,10)).duration(i==3?12:DURATION).EUt(16);
            if (i>0) builder.blastFurnaceTemp(TEMP[i]);
            var recipe = orders[i] = builder.buildRawRecipe();
            note("raw-"+i, List.of(recipe.id.toString(),recipe.getType().toString(),recipe.data.toString(),Dt3RecipeTypes.route(recipe.recipeType,recipe.data).toString()));
            require(recipe.getType()==types.get(Math.min(i,2)), "Constructor routing "+i+" "+recipe.getType()+" "+recipe.data);
            var pattern = patterns[i] = PatternDetailsHelper.encodeProcessingPattern(
                    new GenericStack[]{new GenericStack(AEItemKey.of(i==3?Items.SAND:Items.DIRT),1)},
                    new GenericStack[]{new GenericStack(AEItemKey.of(i==3?Items.EMERALD:Items.GOLD_INGOT),1),
                            new GenericStack(AEFluidKey.of(Fluids.WATER),10)});
            PatternQuickUploadMetadata.writeRecipeTypeId(pattern,recipe.recipeType.registryName);
            require(PatternQuickUploadMetadata.readRecipeTypeIds(pattern).equals(Set.of(recipe.recipeType.registryName)), "Pattern tag "+i);
        }
        boolean installed = false;
        for (var f : net.minecraft.world.item.crafting.RecipeManager.class.getDeclaredFields()) {
            if (!Map.class.isAssignableFrom(f.getType()) || java.lang.reflect.Modifier.isStatic(f.getModifiers())) continue;
            f.setAccessible(true);
            if (!(f.get(manager) instanceof Map map) || map.isEmpty()) continue;
            if (map.containsKey(normal) && map.get(normal) instanceof Map) {
                var copy = new LinkedHashMap(map);
                for (var recipe : orders) {
                    var byType = new LinkedHashMap((Map)copy.get(recipe.getType()));
                    byType.put(recipe.id,recipe);
                    copy.put(recipe.getType(),byType);
                }
                f.set(manager,copy);
                installed=true;
            } else if (map.keySet().iterator().next() instanceof ResourceLocation && map.values().iterator().next() instanceof net.minecraft.world.item.crafting.Recipe) {
                var copy = new LinkedHashMap(map);
                for (var recipe : orders) copy.put(recipe.id,recipe);
                f.set(manager,copy);
            }
        }
        require(installed && manager.getAllRecipesFor(hot).contains(orders[2]),"Test recipes");
        note("patterns",Arrays.stream(patterns).map(PatternQuickUploadMetadata::readRecipeTypeIds).map(Object::toString).toList());
    }

    static void push(int slot) {
        var original = feed.getPatternInventory().getStackInSlot(slot);
        var details = ((IvBufferMethods)(Object)feed).iv$realPattern(slot,original);
        require(details!=null && details.getDefinition().getTag()!=null &&
                details.getDefinition().getTag().contains(IvBuffers.ROUTE_KEY), "No IV route "+slot+" "+debug());
        var counter = new KeyCounter();
        counter.add(AEItemKey.of(slot==3?Items.SAND:Items.DIRT),slot>=4?2:1);
        int before = IvBuffers.jobs(feed).size();
        require(feed.pushPattern(details, new KeyCounter[]{counter}),"Dispatch "+slot+" "+debug());
        var jobs = IvBuffers.jobs(feed);
        int index=slot>=4?slot-4:slot;
        require(jobs.size()==before+1 && jobs.getLast().recipe.id.equals(orders[index].id)
                && jobs.getLast().recipe.getType()==orders[index].getType(), "Dispatch identity "+slot+" "+debug());
    }

    static String debug() {
        var lines = new ArrayList<Component>();
        forge.addForgeStatus(lines);
        return "formed="+forge.isFormed()+" ticks="+forge.dt3().schedulerTicks()+" proxies="+forge.hasProxies()+
                " controller="+(IvBuffers.controller(feed)==forge)+" mode="+IvMachineScope.crossRecipeEnabled(forge)+
                " msg="+IvBuffers.state(feed).message+" jobs="+IvBuffers.jobs(feed).stream().map(j->j.recipe.id+" "+j.elapsed+"/"+j.duration+" "+j.error).toList()+
                " text="+lines.stream().map(Component::getString).toList();
    }

    static long count(AEKey key) {
        var all = new KeyCounter();
        feed.getMainNode().getGrid().getStorageService().getInventory().getAvailableStacks(all);
        return all.get(key);
    }

    static BlockHitResult hit() {
        return new BlockHitResult(Vec3.atCenterOf(P).add(0,0,-0.5),Direction.NORTH,P,false);
    }

    static void useTerminal(ServerPlayer p, int total) {
        if (p.isCreative()) p.setGameMode(GameType.SURVIVAL);
        p.setNoGravity(true);
        p.getInventory().selected = 0;
        p.setItemInHand(InteractionHand.MAIN_HAND,item("gtlcore:ultimate_terminal"));
        Item coil = item("kubejs:hypogen_coil_block").getItem();
        for (int i=1;i<11;i++) p.getInventory().setItem(i,new ItemStack(coil,64));
        p.setItemInHand(InteractionHand.OFF_HAND,new ItemStack(coil,total-640));
        p.setShiftKeyDown(true);
        var ctx = new UseOnContext(p,InteractionHand.MAIN_HAND,hit());
        var result = p.getMainHandItem().useOn(ctx);
        p.setShiftKeyDown(false);
        note("terminal-"+total,result.toString());
    }

    static void next(int value) { phase=value; age=0; }

    void server(TickEvent.ServerTickEvent e) {
        if(e.phase!=TickEvent.Phase.END||!start||done||e.getServer().getPlayerList().getPlayers().isEmpty())return;
        try {
            var p=e.getServer().getPlayerList().getPlayers().getFirst();
            if(++ticks==2){
                p.getAbilities().flying=true;
                p.onUpdateAbilities();
                p.connection.teleport(128.5,81,97,0,18);
                p.setNoGravity(true);
                recipes(p);
            }
            if(ticks<6)return;
            if(ticks>1450)throw new AssertionError("Timeout "+phase+" "+(forge==null?"build":debug()));
            if(!Dt3Fixture.tick(p))return;
            age++;
            var logic=forge.dt3();
            var energy=power.energyContainer;
            var jobs=phase==8||phase==9 ? List.<IvJob>of() : IvBuffers.jobs(feed);
            if (phase==0) {
                if(age<18)return;
                note("formed", debug());
                require(IvMachineScope.crossRecipeEnabled(forge) && IvBuffers.controller(feed)==forge && forge.getParts().size()==2,"Shared ports");
                for(int i=0;i<4;i++){
                    feed.getTerminalPatternInventory().setItemDirect(i,patterns[i]);
                    ((IvBufferMethods)(Object)feed).iv$patternChanged(i);
                }
                next(1);
            } else if (phase==1) {
                if(age<5)return;
                push(1);push(2);push(0);push(1);
                note("accepted",debug());
                next(2);
            } else if (phase==2) {
                require(age<50,"No concurrent progress "+debug());
                if(forge.runningMask()!=7)return;
                require(jobs.stream().filter(IvJob::active).count()==3 && logic.lastPaid()==48,"Lane payment "+debug());
                for(int i=0;i<3;i++) require(logic.inspect(i).duration()==DURATION && logic.inspect(i).recipe().equals(orders[i].id),"Type "+i);
                note("concurrent",debug());
                lastProgress=logic.inspect(1).progress();
                lastTick=logic.schedulerTicks();
                actualDrain=energy.getEnergyCapacity()-energy.getEnergyStored();
                energy.changeEnergy(-energy.getEnergyStored());
                next(3);
            } else if (phase==3) {
                require(forge.runningMask()==0 && logic.lastPaid()==0 && logic.inspect(1).progress()==lastProgress,"Unpaid work "+debug());
                powerStops++;
                if(age<8)return;
                note("powerLoss",debug());
                energy.changeEnergy(energy.getEnergyCapacity());
                next(4);
            } else if (phase==4) {
                require(age<380,"Delivery timeout "+debug());
                actualDrain+=energy.getEnergyCapacity()-energy.getEnergyStored();
                energy.changeEnergy(energy.getEnergyCapacity());
                if (lastTick != logic.schedulerTicks() && forge.runningMask()==7) commonTicks++;
                lastTick=logic.schedulerTicks();
                require(jobs.stream().filter(IvJob::active).count()<=3,"More than three active");
                if(age==20)requested="jade";
                if(age>35 && jade && requested==null && !gui) {
                    p.gameMode.useItemOn(p,p.serverLevel(),ItemStack.EMPTY,InteractionHand.MAIN_HAND,hit());
                    requested="gui";
                }
                if(age>90 && gui && !jei && requested==null)requested="jei";
                if(!jobs.isEmpty())return;
                long billed=logic.inspect(0).paid()+logic.inspect(1).paid()+logic.inspect(2).paid();
                note("receipt", List.of(count(AEItemKey.of(Items.GOLD_INGOT)),count(AEFluidKey.of(Fluids.WATER)),billed,actualDrain,commonTicks,powerStops));
                require(count(AEItemKey.of(Items.GOLD_INGOT))==4 && count(AEFluidKey.of(Fluids.WATER))==40 && billed==4L*16*DURATION && billed==actualDrain && commonTicks==DURATION-1,"Exact output and power");
                require(jade&&gui&&jei,"Missing display sample");
                push(3);
                next(5);
            } else if (phase==5) {
                if(age<10)return;
                note("cold",debug());
                require(!jobs.isEmpty() && !jobs.getFirst().active() && !logic.hasWork() && "temperature".equals(logic.inspect(2).reason()),"Upgrade gate "+debug());
                useTerminal(p,703);
                next(6);
            } else if (phase==6) {
                if(age<10)return;
                var coil=item("kubejs:hypogen_coil_block").getItem();
                var original=ForgeRegistries.BLOCKS.getValue(id("kubejs:infinity_coil_block"));
                require(p.getInventory().countItem(coil)==703 && forge.centralHeat()==36000 &&
                        coils.stream().allMatch(q->p.serverLevel().getBlockState(q).is(original)), "Partial trade");
                useTerminal(p,704);
                next(7);
            } else if (phase==7) {
                if(age==20) note("reforming",debug());
                require(age<340,"Upgrade timeout "+debug());
                if(!forge.isFormed()||forge.centralHeat()!=62000||!jobs.isEmpty())return;
                int refund=p.getInventory().countItem(item("kubejs:infinity_coil_block").getItem());
                note("upgrade",List.of(forge.centralHeat(),refund,count(AEItemKey.of(Items.EMERALD)),count(AEFluidKey.of(Fluids.WATER))));
                require(refund==704&&p.getInventory().countItem(item("kubejs:hypogen_coil_block").getItem())==0 &&
                        count(AEItemKey.of(Items.EMERALD))==1&&count(AEFluidKey.of(Fluids.WATER))==50,"Upgrade receipt");
                p.setGameMode(GameType.CREATIVE);
                power=(EnergyHatchPartMachine)place(p,P.west(),GTMachines.ENERGY_INPUT_HATCH[2].defaultBlockState());
                parallel=(ParallelHatchPartMachine)place(p,P.east().below(),
                        GTRegistries.MACHINES.get(id("gtceu:uv_parallel_hatch")).defaultBlockState());
                parallel.setCurrentParallel(2);
                next(10);
            } else if (phase==10) {
                require(age<180,"Parallel formation "+forge.getParts());
                if(!forge.isFormed()||!forge.getParts().contains(power)||!forge.getParts().contains(parallel)||age<15)return;
                require(forge.parallel()==2 && IvMachineScope.budget(forge)==4,"Shared parallel budget");
                for(int i=0;i<3;i++){
                    var pattern=PatternDetailsHelper.encodeProcessingPattern(
                            new GenericStack[]{new GenericStack(AEItemKey.of(Items.DIRT),2)},
                            new GenericStack[]{new GenericStack(AEItemKey.of(Items.GOLD_INGOT),2),
                                    new GenericStack(AEFluidKey.of(Fluids.WATER),20)});
                    PatternQuickUploadMetadata.writeRecipeTypeId(pattern,orders[i].recipeType.registryName);
                    feed.getTerminalPatternInventory().setItemDirect(i+4,pattern);
                    ((IvBufferMethods)(Object)feed).iv$patternChanged(i+4);
                }
                energy.changeEnergy(energy.getEnergyCapacity());
                actualDrain=0;
                next(11);
            } else if (phase==11) {
                if(age<4)return;
                for(int i=4;i<7;i++) push(i);
                next(12);
            } else if (phase==12) {
                require(age<290,"Parallel timeout "+debug());
                actualDrain+=energy.getEnergyCapacity()-energy.getEnergyStored();
                energy.changeEnergy(energy.getEnergyCapacity());
                if (forge.runningMask()==7 && logic.lastPaid()>peak) {
                    note("parallel",List.of(logic.lastPaid(),forge.getOverclockVoltage(),logic.inspect(0).duration(),
                            logic.inspect(0).parallel(),logic.inspect(1).parallel(),logic.inspect(2).parallel()));
                    peak=Math.toIntExact(logic.lastPaid());
                }
                if(!jobs.isEmpty())return;
                note("parallelReceipt",List.of(count(AEItemKey.of(Items.GOLD_INGOT)),count(AEFluidKey.of(Fluids.WATER)),actualDrain,peak));
                require(actualDrain==6L*16*DURATION && peak==256 && count(AEItemKey.of(Items.GOLD_INGOT))==10 &&
                        count(AEFluidKey.of(Fluids.WATER))==110,"Parallel receipt");
                parallel.setCurrentParallel(1);
                p.setItemInHand(InteractionHand.MAIN_HAND,item("gtlcore:ultimate_terminal"));
                p.setItemInHand(InteractionHand.OFF_HAND,item("kubejs:eternity_coil_block"));
                p.setShiftKeyDown(true);
                p.getMainHandItem().useOn(new UseOnContext(p,InteractionHand.MAIN_HAND,hit()));
                p.setShiftKeyDown(false);
                next(13);
            } else if (phase==13) {
                require(age<180,"Eternity upgrade "+debug());
                if(age<5||!forge.isFormed()||forge.centralHeat()!=96000)return;
                var table=p.serverLevel().getRecipeManager().getAllRecipesFor(Dt3RecipeTypes.hot());
                liveHot=table.stream().filter(r->r.data.getInt("ebf_temp")==96000 && r.duration==1 &&
                        r.id.getPath().contains("fanbeishikong")).findFirst().orElseThrow(()->new AssertionError(
                                "Missing real 1t recipe "+table.stream().map(r->r.id+"-"+r.duration).toList()));
                power=(EnergyHatchPartMachine)place(p,P.west(),GTRegistries.MACHINES.get(id("gtceu:max_energy_input_hatch")).defaultBlockState());
                next(14);
            } else if (phase==14) {
                require(age<180,"MAX formation "+forge.getParts());
                if(!forge.isFormed()||!forge.getParts().contains(power)||age<15)return;
                var sample=PatternGeneratorRecipes.encodeForBuffer(PatternGeneratorRecipes.describe(liveHot),p);
                feed.getTerminalPatternInventory().setItemDirect(7,sample);
                ((IvBufferMethods)(Object)feed).iv$patternChanged(7);
                energy.changeEnergy(energy.getEnergyCapacity());
                charged=energy.getEnergyStored();
                next(15);
            } else if (phase==15) {
                if(age<5)return;
                var pattern=feed.getPatternInventory().getStackInSlot(7);
                var details=((IvBufferMethods)(Object)feed).iv$realPattern(7,pattern);
                require(details!=null && PatternQuickUploadMetadata.readRecipeTypeIds(pattern).equals(
                        Set.of(Dt3RecipeTypes.hot().registryName)),"Real encoded hot pattern");
                var handed=new KeyCounter();
                for(var input:details.getInputs())handed.add(input.getPossibleInputs()[0].what(),input.getMultiplier());
                require(feed.pushPattern(details,new KeyCounter[]{handed}) && IvBuffers.jobs(feed).getFirst().recipe.id.equals(liveHot.id),
                        "Live recipe identity "+debug());
                note("liveAccepted",List.of(liveHot.id.toString(),forge.centralHeat(),energy.getInputVoltage()));
                next(16);
            } else if (phase==16) {
                require(age<120,"Live delivery timeout "+debug());
                if(forge.runningMask()!=0 && !events.containsKey("liveProcess")) {
                    var measured=logic.inspect(2);
                    note("liveProcess",List.of(measured.progress(),measured.duration(),logic.lastPaid(),forge.runningMask()));
                    require(measured.duration()==1 && measured.progress()==1 && forge.runningMask()==4 &&
                            logic.lastPaid()==2013265920L, "One paid tick, only the hot furnace");
                }
                if(!jobs.isEmpty())return;
                long ingots=count(AEItemKey.of(item("gtceu:spacetime_ingot")));
                long residue=count(AEFluidKey.of(ForgeRegistries.FLUIDS.getValue(id("gtceu:dimensionallytranscendentresidue"))));
                note("liveReceipt",List.of(ingots,residue,charged-energy.getEnergyStored(),age));
                require(events.containsKey("liveProcess") && ingots==1 && residue==144 &&
                        charged-energy.getEnergyStored()==2013265920L,"Real hot recipe receipt");
                power=(EnergyHatchPartMachine)place(p,P.west(),GTMachines.ENERGY_INPUT_HATCH[2].defaultBlockState());
                input=(ItemBusPartMachine)place(p,P.east(),GTMachines.ITEM_IMPORT_BUS[1].defaultBlockState());
                output=(ItemBusPartMachine)place(p,P.west().above(),GTMachines.ITEM_EXPORT_BUS[1].defaultBlockState());
                fluid=(FluidHatchPartMachine)place(p,P.west().below(),GTMachines.FLUID_EXPORT_HATCH[1].defaultBlockState());
                next(8);
            } else if (phase==8) {
                require(age<260,"Ordinary ports did not form "+forge.getParts());
                if(!forge.isFormed()||!forge.getParts().contains(input)||!forge.getParts().contains(output)||!forge.getParts().contains(fluid))return;
                require(!IvMachineScope.crossRecipeEnabled(forge),"Ordinary mode");
                input.getInventory().setStackInSlot(0,new ItemStack(Items.DIRT,3));
                energy.changeEnergy(energy.getEnergyCapacity());
                actualDrain=0;
                commonTicks=0;
                lastTick=logic.schedulerTicks();
                next(9);
            } else if (phase==9) {
                if (lastTick != logic.schedulerTicks() && forge.runningMask()==7) commonTicks++;
                lastTick=logic.schedulerTicks();
                actualDrain+=energy.getEnergyCapacity()-energy.getEnergyStored();
                energy.changeEnergy(energy.getEnergyCapacity());
                var stack=output.getInventory().getStackInSlot(0);
                long water=fluid.tank.getFluidInTank(0).getAmount();
                require(age<240,"Ordinary timeout "+stack+" "+water+" "+logic.inspect(0)+" "+logic.inspect(1)+" "+logic.inspect(2));
                if(stack.getCount()<3)return;
                note("ordinary", List.of(stack.toString(),water,actualDrain,commonTicks));
                require(stack.is(Items.GOLD_INGOT) && stack.getCount()==3 && water==30 && actualDrain==3L*16*DURATION &&
                        commonTicks==DURATION/4 && input.getInventory().getStackInSlot(0).isEmpty(), "Shared ordinary I/O");
                done=true;
            }
        } catch(Throwable ex) { fail(ex);done=true; }
    }
}
