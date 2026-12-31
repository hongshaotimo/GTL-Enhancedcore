package com.gtl.enhancedcore.audit;

import appeng.api.config.Actionable;
import com.gregtechceu.gtceu.common.machine.multiblock.part.ItemBusPartMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.EnergyHatchPartMachine;
import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.common.data.GTMachines;
import com.lowdragmc.lowdraglib.side.fluid.FluidStack;
import com.gregtechceu.gtceu.common.machine.multiblock.part.FluidHatchPartMachine;
import appeng.api.crafting.PatternDetailsHelper;
import appeng.api.networking.security.IActionSource;
import appeng.api.parts.IPartItem;
import appeng.api.parts.PartHelper;
import appeng.api.stacks.*;
import appeng.blockentity.storage.DriveBlockEntity;
import com.google.gson.GsonBuilder;
import com.gregtechceu.gtceu.api.block.ICoilType;
import com.gregtechceu.gtceu.api.capability.recipe.*;
import com.gregtechceu.gtceu.api.machine.*;
import com.gregtechceu.gtceu.api.machine.multiblock.*;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.registry.GTRegistries;
import com.gtl.enhancedcore.common.machine.ore.*;
import com.gtl.enhancedcore.common.recipe.WorldFragmentRecipes;
import com.gtl.enhancedcore.mixin.gtceu.BlockPatternAccessor;
import dev.ftb.mods.ftbchunks.api.FTBChunksAPI;
import dev.ftb.mods.ftblibrary.math.ChunkDimPos;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.*;
import net.minecraft.world.*;
import net.minecraft.world.item.*;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.*;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;
import org.gtlcore.gtlcore.api.pattern.AdvancedBlockPattern;
import org.gtlcore.gtlcore.common.data.GTLRecipeTypes;
import org.gtlcore.gtlcore.common.item.UltimateTerminalBehavior;
import org.gtlcore.gtlcore.common.machine.multiblock.part.ae.MEPatternBufferPartMachine;
import org.gtlcore.gtlcore.integration.ae2.wireless.*;
import java.io.*;
import java.lang.reflect.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.LongAdder;
import java.util.function.Consumer;

/** Run only against a fresh marked flat world. Each observer reads actual server and client state. */
@Mod("enhancedcore_audit")
public final class FactoryFeedbackChecks {
    static final String WORLD="feedback";
    static final Set<String> PARTS = new LinkedHashSet<>(Arrays.asList(System.getProperty("feedback.parts","").split(",")));
    static final BlockPos CORE=new BlockPos(648,96,8), HOST=PARTS.contains("radio")?CORE.offset(88,0,5):PARTS.contains("cross")?CORE.offset(40,0,5):CORE.offset(48,0,-7), BUFFER=PARTS.contains("host")?HOST.offset(3,-1,0):CORE.offset(5,0,0), ORE=new BlockPos(104,96,104),
            DRIVE=ORE.offset(3,0,-3), ACV=new BlockPos(-344,90,8), FX=new BlockPos(40,90,530), UJF=new BlockPos(312,90,300);
    static final String SUPER="gtladditions:me_super_pattern_buffer";
    static final String VAULT="gtladditions:arcane_cache_vault", FURNACE="gtladditions:fuxi_bagua_heaven_forging_furnace";
    static final boolean BASELINE=System.getProperty("feedback.profile","base").equals("base");
    static final Map<String,Object> evidence=Collections.synchronizedMap(new LinkedHashMap<>());
    static final List<String> errors=Collections.synchronizedList(new ArrayList<>());
    static volatile String shot, sampleLabel="";
    static volatile boolean start, done, stopped;
    static volatile Path dir;
    static int stage, age, ticks, client, frames, cycles;
    static long tickStart;
    static final ArrayList<Double> ms=new ArrayList<>();
    static final Map<String,LongAdder> stacks=new ConcurrentHashMap<>();
    static Thread sampler;

    public FactoryFeedbackChecks(){
        if (!Boolean.getBoolean("gtl.enhancedcore.feedbackAudit"))return;
        MinecraftForge.EVENT_BUS.addListener(this::client);
        MinecraftForge.EVENT_BUS.addListener(this::hover);
        MinecraftForge.EVENT_BUS.addListener(this::server);
        MinecraftForge.EVENT_BUS.addListener(this::stopped);
    }
    void hover(net.minecraftforge.client.event.ScreenEvent.Render.Pre e){
        if(!"ore-limits".equals(shot)&&!"ore-help".equals(shot))return;
        var ui=e.getScreen();boolean cap=shot.equals("ore-limits");
        e.setCanceled(true);
        ui.renderWithTooltip(e.getGuiGraphics(),(ui.width-310)/2+(cap?262:288),(ui.height-228)/2+(cap?13:132),e.getPartialTick());
    }
    void stopped(ServerStoppedEvent e){stopped=true;}
    static void record(String k,Object v){
        System.out.println("[feedback] "+k+" "+v);
        evidence.put(k,v);
    }
    static void verify(boolean ok,String reason){
        if(!ok){errors.add(reason);System.out.println("[feedback] FAILED "+reason);}
    }
    static void require(boolean ok,String reason){if(!ok)throw new AssertionError(reason);}
    static void failure(Throwable failure){
        StringWriter s=new StringWriter();failure.printStackTrace(new PrintWriter(s));
        errors.add(s.toString());System.out.println("[feedback] "+s);
    }
    static void save(){
        try{Files.writeString(dir.resolve("feedback.json"),new GsonBuilder().setPrettyPrinting().create().toJson(
                Map.of("status",stopped&&errors.isEmpty()?"PASS":"IN_PROGRESS_OR_FAILED","errors",errors,"serverStopped",stopped,"events",evidence)));}
        catch(IOException err){throw new UncheckedIOException(err);}
    }
    static void shot(String name){frames=0;shot=name;}
    void client(TickEvent.ClientTickEvent e){
        if(e.phase!=TickEvent.Phase.END)return;
        var mc=Minecraft.getInstance();
        try{
            if(mc.getOverlay()!=null)return;
            if(client==0){
                dir=mc.gameDirectory.toPath().toAbsolutePath().normalize();
                require(dir.getParent().equals(Path.of(System.getProperty("gtl.audit.projectRoot", "."), "_work/feedback-133-141-20261227").toAbsolutePath().normalize())&&
                    Files.isRegularFile(dir.resolve("feedback.marker")),"Isolated marker");
                if(mc.screen instanceof com.gtl.enhancedcore.client.gui.ChangelogScreen){mc.screen.onClose();return;}
                if(!(mc.screen instanceof TitleScreen))return;
                if(PARTS.contains("reopen")){
                    require(Files.isRegularFile(dir.resolve("saves/"+WORLD+"/level.dat"))&&mc.getConnection()==null,"Isolated copy");
                    client=1;mc.createWorldOpenFlows().loadLevel(mc.screen,WORLD);return;
                }
                require(!Files.exists(dir.resolve("saves/"+WORLD))&&mc.getConnection()==null,"Fresh save");
                var rules=new GameRules();
                rules.getRule(GameRules.RULE_DAYLIGHT).set(false,null);
                rules.getRule(GameRules.RULE_WEATHER_CYCLE).set(false,null);
                rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false,null);
                rules.getRule(GameRules.RULE_RANDOMTICKING).set(0,null);
                client=1;
                mc.createWorldOpenFlows().createFreshLevel(WORLD,new LevelSettings("Factory feedback",GameType.CREATIVE,false,Difficulty.PEACEFUL,true,rules,WorldDataConfiguration.DEFAULT),
                    new WorldOptions(20261227L,false,false),r->r.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions());
            }else if(client==1&&PARTS.contains("reopen")&&mc.player==null){
                if(++frames==60)record("fx.loadedScreen",mc.screen==null?"null":mc.screen.getClass().getName()+mc.screen.getTitle());
                if(frames>2200)throw new AssertionError("World open timeout "+mc.screen);
                if(mc.screen instanceof net.minecraft.client.gui.screens.ConfirmScreen confirm
                        && confirm.getTitle().getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents title
                        && "selectWorld.backupQuestion.experimental".equals(title.getKey())){
                    for(var child:confirm.children())if(child instanceof net.minecraft.client.gui.components.Button button&&button.active
                            && net.minecraft.network.chat.CommonComponents.GUI_PROCEED.equals(button.getMessage())){
                        record("fx.experimental",true);button.onPress();return;
                    }
                }
            }else if(client==1&&mc.level!=null&&mc.player!=null&&mc.getSingleplayerServer()!=null){
                mc.setScreen(null);mc.options.pauseOnLostFocus=false;
                client=2; start=true;
            }else if(client==2){
                if("ore-priority".equals(shot)&&frames==7&&mc.screen!=null){
                    double a=(mc.screen.width-310)/2+288,b=(mc.screen.height-228)/2+132;
                    mc.screen.mouseClicked(a,b,1);mc.screen.mouseReleased(a,b,1);
                }
                if(shot!=null && ++frames>=20){
                    var label=shot;
                    try(var pic=Screenshot.takeScreenshot(mc.getMainRenderTarget())){pic.writeToFile(dir.resolve(label+".png"));}
                    record("client."+label,List.of(String.valueOf(mc.screen==null?null:mc.screen.getClass().getName()),
                            mc.level.getBlockEntity(CORE)!=null,mc.level.getBlockEntity(ACV)!=null,mc.level.getBlockEntity(FX)!=null));
                    if(label.startsWith("furnace-")){
                        var seen=MetaMachine.getMachine(mc.level,FX);
                        record("visible."+label,seen instanceof WorkableElectricMultiblockMachine m?List.of(m.isFormed(),m.getParts().size()):"absent");
                    }
                    if(label.startsWith("ae-")){
                        var probe=mc.level.getBlockEntity(CORE);
                        var host=MetaMachine.getMachine(mc.level,HOST);
                        record("visible."+label,List.of(probe==null?"absent":String.valueOf(get(probe,"frequency")),host instanceof OreCenterMachine center&&center.isFormed()));
                    }
                    if(mc.screen!=null)mc.screen.onClose();
                    shot=null;
                }
                if(done){
                    client=3;mc.level.disconnect();mc.clearLevel();mc.setScreen(new TitleScreen());
                }
            }else if(client==3&&stopped){
                save();client=4;mc.stop();
            }
        }catch(Throwable ex){failure(ex);save();client=4;mc.stop();}
    }
    static void next(int n){
        if(!ms.isEmpty()){
            var sorted=ms.stream().sorted().toList();
            var hot=stacks.entrySet().stream().sorted((a,b)->Long.compare(b.getValue().sum(),a.getValue().sum())).limit(10).map(t->t.getValue()+" "+t.getKey()).toList();
            record("mspt."+sampleLabel,Map.of("samples",ms.size(),"mean",ms.stream().mapToDouble(Double::doubleValue).average().orElse(0),
              "p50",sorted.get(sorted.size()/2),"p95",sorted.get(sorted.size()*95/100),"max",sorted.getLast(),"hot",hot));
        }
        sampleLabel="";stacks.clear();ms.clear();
        stage=n;age=0;save();System.out.println("[feedback] stage "+n);
    }
    static void sampler(){
        var server=Thread.currentThread();
        sampler=Thread.ofPlatform().daemon().start(()->{
            while(!done&&!stopped){
                try{Thread.sleep(5);}catch(InterruptedException ex){return;}
                String label=sampleLabel;
                if(!label.isEmpty()&&server.getState()==Thread.State.RUNNABLE){
                    var trace=server.getStackTrace();
                    String top=Arrays.stream(trace).filter(s->s.getClassName().startsWith("com.gtl")||s.getClassName().startsWith("org.gtlcore")||s.getClassName().contains("gregtechceu"))
                            .findFirst().map(Object::toString).orElse(trace.length==0?"":trace[0].toString());
                    if(label.equals(sampleLabel))stacks.computeIfAbsent(top,k->new LongAdder()).increment();
                }
            }
        });
    }
    void server(TickEvent.ServerTickEvent e){
        if(!start||done||e.getServer().getPlayerList().getPlayers().isEmpty())return;
        if(e.phase==TickEvent.Phase.START){tickStart=System.nanoTime();return;}
        try{
            if(++ticks>9500)throw new AssertionError("Server stage timeout "+stage);
            if(!sampleLabel.isEmpty()&&tickStart>0)ms.add((System.nanoTime()-tickStart)/1e6);
            if(shot!=null){
                if(stage/10==2&&ore!=null&&ore.liveStage()>0)
                    ore.getEnergyContainer().changeEnergy(ore.getEnergyContainer().getEnergyCapacity());
                return;
            }
            var p=e.getServer().getPlayerList().getPlayers().getFirst();
            age++;
            switch(stage/10){
                case 0 -> {if(age==35){
                    p.getAbilities().flying=true;p.onUpdateAbilities();p.serverLevel().setDayTime(5000);
                    sampler();record("parts",PARTS.toString());
                    if(PARTS.contains("fragment"))fragments(p);
                    next(10);
                }}
                case 1 -> {if(PARTS.contains("ae"))ae(p);else next(20);}
                case 2 -> {if(PARTS.contains("ore"))ore(p);else next(30);}
                case 3 -> {if(PARTS.contains("acv"))vault(p);else next(40);}
                case 4 -> {if(PARTS.contains("ujf"))factory(p);else next(50);}
                case 5 -> {if(PARTS.contains("fx"))furnace(p);else next(60);}
                case 6 -> {if(PARTS.contains("collector"))collector(p);else next(70);}
                case 7 -> {if(PARTS.contains("single"))single(p);else next(80);}
                default -> {save();done=true;}
            }
        }catch(Throwable ex){
            failure(ex);
            if(stage>=60||ticks>9450){save();done=true;}
            else next((stage/10+1)*10);
        }
    }
    static void move(ServerPlayer p,BlockPos pos,int dx,int dy,int dz,float yaw,float pitch){
        p.getAbilities().flying=true;p.onUpdateAbilities();
        p.connection.teleport(pos.getX()+dx+.5,pos.getY()+dy,pos.getZ()+dz+.5,yaw,pitch);
        p.setNoGravity(true);p.getAbilities().flying=true;p.onUpdateAbilities();
    }
    static ResourceLocation id(String id){return new ResourceLocation(id);}
    static BlockState block(String id){
        var b=ForgeRegistries.BLOCKS.getValue(id(id));require(b!=null&&b!=Blocks.AIR,id);return b.defaultBlockState();
    }
    static void ui(ServerPlayer p,WorkableElectricMultiblockMachine m){
        p.setShiftKeyDown(false);p.setItemInHand(InteractionHand.MAIN_HAND,ItemStack.EMPTY);
        var pos=m.getPos();var res=m.tryToOpenUI(p,InteractionHand.MAIN_HAND,new BlockHitResult(pos.getCenter(),m.getFrontFacing(),pos,false));
        require(res.consumesAction(),"Machine UI "+res);
    }
    static Field field(Object o,String name) throws Exception {
        for(Class<?> type=o.getClass();type!=null;type=type.getSuperclass()){
            try{var f=type.getDeclaredField(name);f.setAccessible(true);return f;}catch(NoSuchFieldException ignored){}
        }
        throw new IllegalArgumentException(name);
    }
    static Object get(Object o,String name) throws Exception{return field(o,name).get(o);}
    static void set(Object o,String name,Object value) throws Exception{field(o,name).set(o,value);}
    static UUID frequency;
    static ItemStack chosenTool;
    static MEPatternBufferPartMachine buffer;

    static void use(ServerPlayer p,ItemStack tool,BlockPos pos){
        tool.getItem().onItemUseFirst(tool,new UseOnContext(p,InteractionHand.MAIN_HAND,new BlockHitResult(pos.getCenter(),Direction.UP,pos,false)));
    }
    static List<ChunkDimPos> hostChunks(ServerLevel level){
        List<ChunkDimPos> list=new ArrayList<>();
        for(int x=(HOST.getX()-4)>>4;x<=((HOST.getX()+4)>>4);x++)
            for(int z=HOST.getZ()>>4;z<=((HOST.getZ()+12)>>4);z++)list.add(new ChunkDimPos(level.dimension(),x,z));
        return list;
    }
    static final BlockPos receiver=CORE.offset(272,0,0);
    static BlockPos transmitter;
    static boolean rfMatch;
    static boolean testedDifferentBand;
    static com.extendedae_plus.content.wireless.WirelessTransceiverBlockEntity transceiver(ServerLevel level,BlockPos pos){
        return (com.extendedae_plus.content.wireless.WirelessTransceiverBlockEntity)level.getBlockEntity(pos);
    }
    static BlockPos txPos(BlockPos cable){return cable.above().equals(CORE)?cable.below():cable.above();}
    static void installRadio(ServerPlayer p,BlockPos cable){
        var l=p.serverLevel();transmitter=txPos(cable);
        var claims=FTBChunksAPI.api().getManager().getOrCreateData(p);
        var dim=new ChunkDimPos(l.dimension(),receiver.getX()>>4,receiver.getZ()>>4);
        var src=p.createCommandSourceStack();claims.claim(src,dim,false);claims.forceLoad(src,dim,false);
        require(FTBChunksAPI.api().getManager().getChunk(dim).isForceLoaded(),"Receiver was not forced");
        for(var pos:List.of(transmitter,receiver)){
            l.setBlockAndUpdate(pos,block("extendedae_plus:wireless_transceiver"));
            var radio=transceiver(l,pos);
            radio.setPlacerId(p.getUUID(),p.getScoreboardName());
            radio.setMasterMode(pos.equals(transmitter));radio.setFrequency(0L);
        }
        l.setBlockAndUpdate(receiver.north(),block("ae2:creative_energy_cell"));
        var at=HOST.offset(4,-1,0);var hatch=block("gtmadvancedhatch:adaptive_net_energy_input_hatch");
        l.setBlockAndUpdate(at,hatch);
        var a=(com.xingmot.gtmadvancedhatch.common.machines.adaptivehatch.AdaptiveNetEnergyHatchPartMachine)MetaMachine.getMachine(l,at);
        a.onMachinePlaced(p,hatch.getBlock().asItem().getDefaultInstance());a.setFrequency(2L);
        record("radio.placed",List.of(transmitter.toShortString(),receiver.toShortString(),at.toShortString(),a.getFrequency()));
    }
    static void checkRadio(ServerPlayer p,int internal){
        var l=p.serverLevel();
        var rx=transceiver(l,receiver);
        var tx=l.getChunkSource().getChunkNow(CORE.getX()>>4,CORE.getZ()>>4)==null?null:transceiver(l,transmitter);
        var node=rx==null?null:rx.getGridNode();
        boolean linked=node!=null&&tx!=null&&tx.getGridNode()!=null&&node.getGrid()==tx.getGridNode().getGrid();
        int found=node==null?-1:node.getGrid().getCraftingService().getCraftingFor(AEItemKey.of(Items.DIAMOND)).size();
        var h=l.getChunkSource().getChunkNow(HOST.getX()>>4,HOST.getZ()>>4)==null?null:MetaMachine.getMachine(l,HOST.offset(4,-1,0));
        long f=h instanceof com.xingmot.gtmadvancedhatch.common.machines.adaptivehatch.AdaptiveNetEnergyHatchPartMachine power?power.getFrequency():-1;
        record("radio."+(rfMatch?(testedDifferentBand?1:2):0)+"."+stage+"."+age,List.of(f,tx==null?-1:tx.getFrequency(),rx==null?-1:rx.getFrequency(),linked,internal,found,p.distanceToSqr(HOST.getCenter())));
        if((stage==14||stage==17||stage==19)&&age==200){
            verify(f==2&&internal==1,"Internal network at "+stage);
            verify(rfMatch?linked&&found==1:!linked&&found==0,"Receiver mismatch "+stage+" / "+rfMatch+" / "+found);
        }
    }
    static void ae(ServerPlayer p){
        var l=p.serverLevel();
        var OUTPUT=AEItemKey.of(Items.DIAMOND);var pos=new ChunkDimPos(l.dimension(),CORE.getX()>>4,CORE.getZ()>>4);
        switch(stage){
            case 10 -> {
                if(PARTS.contains("reopen")){
                    if(age!=90&&age!=240)return;
                    var data=WirelessAeSavedData.get(l.getServer());
                    var uuid=data.getFrequencies().stream().filter(f->GlobalPos.of(l.dimension(),CORE).equals(data.getCore(f))).findFirst().orElse(null);
                    int loaded=0;for(var t:hostChunks(l))if(l.getChunkSource().getChunkNow(t.x(),t.z())!=null)loaded++;
                    var m=loaded==hostChunks(l).size()?(OreCenterMachine)MetaMachine.getMachine(l,HOST):null;
                    var active=uuid==null?null:WirelessAeNetworkRuntime.getLoadedCore(l.getServer(),uuid);
                    var node=active==null?null:WirelessAeNetworkRuntime.findBridgeNode(active);
                    int patterns=node==null?-1:node.getGrid().getCraftingService().getCraftingFor(OUTPUT).size();
                    record("remote.open."+age,List.of(p.position().toString(),loaded,m!=null&&m.isFormed(),active!=null,patterns));
                    if(PARTS.contains("radio")&&active!=null){
                        transmitter=txPos(CORE.relative(active.getConnectionSide()));rfMatch=true;
                        checkRadio(p,patterns);
                        var remote=transceiver(l,receiver).getGridNode();
                        if(age==240)verify(remote!=null&&remote.isActive()&&remote.getGrid().getCraftingService().getCraftingFor(OUTPUT).size()==1,"Receiver after distant reload");
                    }
                    if(age<240)return;
                    verify(loaded==hostChunks(l).size()&&m!=null&&m.liveStage()==1&&patterns==1,"Remote world reopen");
                }
                move(p,CORE,0,1,-4,0,15);next(11);
            }
            case 11 -> {
                if(age<40)return;
                if(PARTS.contains("reopen")){
                    if(age<125)return;
                    var data=WirelessAeSavedData.get(l.getServer());
                    frequency=data.getFrequencies().stream().filter(f->GlobalPos.of(l.dimension(),CORE).equals(data.getCore(f))).findFirst().orElseThrow();
                    buffer=(MEPatternBufferPartMachine)MetaMachine.getMachine(l,BUFFER);
                    require(buffer!=null,"No reloaded buffer");
                    if(PARTS.contains("radio")){
                        var active=(WirelessNetworkCoreBlockEntity)l.getBlockEntity(CORE);
                        transmitter=txPos(CORE.relative(active.getConnectionSide()));rfMatch=true;
                    }
                    record("ae.reopen",List.of(frequency.toString(),data.getMemberCount(frequency),p.getUUID().toString()));
                    next(13);return;
                }
                var claims=FTBChunksAPI.api().getManager().getOrCreateData(p);
                var src=p.createCommandSourceStack();
                var claimed=claims.claim(src,pos,false);
                var loaded=claims.forceLoad(src,pos,false);
                record("ftb",List.of(claimed.toString(),loaded.toString(),claims.getMaxForceLoadChunks()));
                require(FTBChunksAPI.api().getManager().getChunk(pos).isForceLoaded(),"FTB claim missing");
                record("ftb.offlineAllowed",claims.canDoOfflineForceLoading());
                l.setBlockAndUpdate(CORE,block("gtlcore:wireless_network_core"));
                if(PARTS.contains("host")){
                    var other=new ChunkDimPos(l.dimension(),HOST.getX()>>4,HOST.getZ()>>4);
                    for(var area:hostChunks(l)){
                        claims.claim(src,area,false);claims.forceLoad(src,area,false);
                        require(FTBChunksAPI.api().getManager().getChunk(area).isForceLoaded(),"host area "+area);
                    }
                    record("ftb.area",hostChunks(l).toString());
                    require(FTBChunksAPI.api().getManager().getChunk(other).isForceLoaded(),"FTB host missing");
                    var def=GTRegistries.MACHINES.get(OreWorks.ID);
                    l.setBlockAndUpdate(HOST,def.defaultBlockState());
                    var host=(OreCenterMachine)MetaMachine.getMachine(l,HOST);
                    host.onMachinePlaced(p,ItemStack.EMPTY);host.setFrontFacing(Direction.NORTH);
                    var setting=new UltimateTerminalBehavior.AutoBuildSetting();setting.setNoHatchMode(false);
                    host.getStructureTierTrait().autoBuild(p,setting);
                    l.setBlockAndUpdate(HOST.offset(4,-1,0),GTMachines.ENERGY_INPUT_HATCH[GTValues.IV].defaultBlockState());
                }
                l.setBlockAndUpdate(BUFFER,block(SUPER));
                buffer=(MEPatternBufferPartMachine)MetaMachine.getMachine(l,BUFFER);
                var w=(WirelessNetworkCoreBlockEntity)l.getBlockEntity(CORE);w.setOwner(p);
                frequency=w.getFrequency();
                var cable=CORE.relative(w.getConnectionSide());
                var side=cable.east().equals(CORE)?Direction.WEST:Direction.EAST;
                l.setBlockAndUpdate(cable.relative(side),block("ae2:creative_energy_cell"));
                PartHelper.setPart(l,cable,null,p,(IPartItem<?>)ForgeRegistries.ITEMS.getValue(id("ae2:fluix_glass_cable")));
                if(PARTS.contains("radio"))installRadio(p,cable);
                var pattern=PatternDetailsHelper.encodeProcessingPattern(new GenericStack[]{new GenericStack(AEItemKey.of(Items.DIRT),9)},
                        new GenericStack[]{new GenericStack(OUTPUT,1)});
                buffer.getTerminalPatternInventory().setItemDirect(0,pattern);
                ((com.gtl.enhancedcore.common.recipe.iv.IvBufferMethods)buffer).iv$patternChanged(0);
                next(12);
            }
            case 12 -> {
                if(age<65)return;
                require(WirelessAeNetworkRuntime.canBindAsWirelessTarget(l,BUFFER),"Not a target");
                var tool=new ItemStack(ForgeRegistries.ITEMS.getValue(id("gtlcore:wireless_network_binding_tool")));
                p.setItemInHand(InteractionHand.MAIN_HAND,tool);p.setShiftKeyDown(true);use(p,tool,CORE);
                chosenTool=tool.copy();p.setShiftKeyDown(false);use(p,tool,BUFFER);p.setItemInHand(InteractionHand.MAIN_HAND,ItemStack.EMPTY);
                next(13);
            }
            case 13,14,15,16,17,18,19 -> {
                if(stage==16&&PARTS.contains("offline")){
                    var pos2=PARTS.contains("radio")?receiver.offset(0,1,-1):CORE.offset(192,0,0);
                    if(age==30)l.setBlockAndUpdate(pos2,block(SUPER));
                    if(age==165){
                        var missing=WirelessAeNetworkRuntime.getLoadedCore(l.getServer(),frequency)==null;
                        record("offline.core",missing);
                        require(missing&&WirelessAeSavedData.get(l.getServer()).getCore(frequency)!=null,"Expected unloaded core");
                        require(WirelessAeNetworkRuntime.canBindAsWirelessTarget(l,pos2),"Test target");
                        p.setItemInHand(InteractionHand.MAIN_HAND,chosenTool);use(p,chosenTool,pos2);
                        p.setItemInHand(InteractionHand.MAIN_HAND,ItemStack.EMPTY);
                        verify(WirelessAeSavedData.get(l.getServer()).getMemberCount(frequency)==1,"Unloaded tool changed network membership");
                        shot("core-offline");
                    }
                }
                if(age!=50&&age!=120&&age!=200)return;
                if(stage==19&&l.getChunkSource().getChunkNow(HOST.getX()>>4,HOST.getZ()>>4)!=null&&MetaMachine.getMachine(l,BUFFER) instanceof MEPatternBufferPartMachine current)buffer=current;
                var node=buffer.getMainNode().getNode();
                var core=WirelessAeNetworkRuntime.getLoadedCore(l.getServer(),frequency);
                var bridge=core==null?null:WirelessAeNetworkRuntime.findBridgeNode(core);
                var linked=bridge!=null&&node!=null&&bridge.getGrid()==node.getGrid();
                record("pattern."+stage+"."+age,List.of(buffer.getAvailablePatterns().size(),buffer.getPatternInventory().getStackInSlot(0).toString(),buffer.getClass().getName()));
                int patterns=bridge==null?-1:bridge.getGrid().getCraftingService().getCraftingFor(OUTPUT).size();
                boolean ftb=FTBChunksAPI.api().getManager().getChunk(pos).isForceLoaded() && l.getChunkSource().getChunkNow(pos.x(),pos.z())!=null;
                var known=WirelessAeSavedData.get(l.getServer()).getMemberCount(frequency);
                record("ae."+stage+"."+age,Map.of("ftb",ftb,"core",core!=null,"online",node!=null&&node.isOnline(),"grid",linked,
                        "patterns",patterns,"known",known,"distance",p.distanceToSqr(CORE.getCenter())));
                if(PARTS.contains("host")){
                    var m=l.getChunkSource().getChunkNow(HOST.getX()>>4,HOST.getZ()>>4)==null?null:(OreCenterMachine)MetaMachine.getMachine(l,HOST);
                    var owner=FTBChunksAPI.api().getManager().getChunk(new ChunkDimPos(l.dimension(),HOST.getX()>>4,HOST.getZ()>>4));
                    record("host."+stage+"."+age,List.of(m!=null&&m.isFormed(),m==null?0:m.liveStage(),owner.isForceLoaded(),l.getChunkSource().getChunkNow(HOST.getX()>>4,HOST.getZ()>>4)!=null,
                            l.getChunkSource().getChunkNow(CORE.getX()>>4,CORE.getZ()>>4)!=null));
                    if(stage!=16&&stage!=18)verify(m!=null&&m.liveStage()==1,"Lost FTB host "+stage+"."+age);
                }
                if(PARTS.contains("radio"))checkRadio(p,patterns);
                if(age==50&&stage<16)shot("ae-"+stage+(PARTS.contains("radio")&&rfMatch?"-linked":""));
                if(age>=120&&stage==14 || age==50&&stage!=14&&stage<16){
                    verify(ftb&&linked&&patterns==1&&known==1,"AE lost at "+stage+"."+age);
                }
                if(stage==13&&age==120){
                    move(p,CORE,PARTS.contains("radio")?272:192,1,-4,0,15);next(14);
                }else if(stage==14&&age==200){
                    if(PARTS.contains("radio")&&!rfMatch){
                        transceiver(l,transmitter).setFrequency(2L);transceiver(l,receiver).setFrequency(2L);
                        rfMatch=true;next(14);return;
                    }
                    if(PARTS.contains("radio")&&PARTS.contains("different")&&!testedDifferentBand){
                        transceiver(l,transmitter).setFrequency(1L);transceiver(l,receiver).setFrequency(1L);
                        testedDifferentBand=true;next(14);return;
                    }
                    if(PARTS.contains("cycle")){
                        FTBChunksAPI.api().getManager().getOrCreateData(p).unForceLoad(p.createCommandSourceStack(),pos,false);
                        next(16);
                    }else{move(p,PARTS.contains("host")?HOST:CORE,0,1,-4,0,15);next(15);}
                }else if(stage==15&&age==120){
                    if(PARTS.contains("saveaway"))move(p,CORE,PARTS.contains("radio")?272:192,1,-4,0,15);
                    next(20);
                }
                else if(stage==16&&age==200){
                    record("core.off",l.getChunkSource().getChunkNow(CORE.getX()>>4,CORE.getZ()>>4)==null);
                    FTBChunksAPI.api().getManager().getOrCreateData(p).forceLoad(p.createCommandSourceStack(),pos,false);
                    next(17);
                }else if(stage==17&&age==200){
                    verify(ftb&&linked&&patterns==1&&known==1,"Core reconnect failed");
                    for(var group:hostChunks(l))FTBChunksAPI.api().getManager().getOrCreateData(p).unForceLoad(p.createCommandSourceStack(),group,false);
                    next(18);
                }else if(stage==18&&age==200){
                    record("host.off",l.getChunkSource().getChunkNow(HOST.getX()>>4,HOST.getZ()>>4)==null);
                    for(var group:hostChunks(l))FTBChunksAPI.api().getManager().getOrCreateData(p).forceLoad(p.createCommandSourceStack(),group,false);
                    next(19);
                }else if(stage==19&&age==200){
                    verify(ftb&&linked&&patterns==1&&known==1,"Host reconnect failed");
                    move(p,HOST,0,1,-5,0,15);next(15);
                }
            }
        }
    }
    static OreCenterMachine ore;
    static Object book;
    static long amount(Item item) throws Exception{
        var entry=((Map<?,?>)get(book,"stock")).get(AEItemKey.of(item));
        return entry==null?0L:(long)get(entry,"amount");
    }
    static int priority(Item item)throws Exception{return (int)get(((Map<?,?>)get(book,"stock")).get(AEItemKey.of(item)),"priority");}
    static List<Long> counts() throws Exception{return List.of(amount(Items.RAW_IRON),amount(Items.RAW_COPPER),amount(Items.RAW_GOLD));}
    static long allOres()throws Exception{return counts().stream().mapToLong(v->v).sum();}
    static long original,preferredStart,previousDust;
    static Item preferred;
    static long dust(ServerLevel l,ServerPlayer p){
        var drive=(DriveBlockEntity)l.getBlockEntity(DRIVE);
        var inv=drive.getMainNode().getNode().getGrid().getStorageService().getInventory();
        String name=preferred==Items.RAW_IRON?"iron":preferred==Items.RAW_COPPER?"copper":"gold";
        return inv.extract(AEItemKey.of(ForgeRegistries.ITEMS.getValue(id("gtceu:"+name+"_dust"))),1_000_000,Actionable.SIMULATE,IActionSource.ofPlayer(p));
    }
    static final Map<Item,Long> previousLevels=new LinkedHashMap<>();
    static final Set<Item> passed=new LinkedHashSet<>();
    static int batches;
    @SuppressWarnings("unchecked")
    static void addBulk(ServerPlayer p,appeng.api.storage.MEStorage inv)throws Exception {
        var getCatalog=OreCatalog.class.getDeclaredMethod("get",ServerLevel.class);getCatalog.setAccessible(true);
        var entries=(Map<Item,List<?>>)get(getCatalog.invoke(null,p.serverLevel()),"recipes");
        var candidates=new ArrayList<Item>();
        for(var item:entries.keySet()){
            if(!ForgeRegistries.ITEMS.getKey(item).getPath().startsWith("raw_"))continue;
            for(var route:entries.get(item)){
                if((int)get(route,"voltage")>GTValues.MV||(int)get(route,"circuit")!=1||!((Map<?,?>)get(route,"fluids")).isEmpty()
                        ||(long)get(route,"consume")!=1||(long)get(route,"energy")>4200||
                        !((net.minecraft.world.item.crafting.Ingredient)get(route,"input")).test(item.getDefaultInstance()))continue;
                candidates.add(item);break;
            }
        }
        candidates.sort(Comparator.comparing(item->ForgeRegistries.ITEMS.getKey(item).toString()));
        record("bulk.candidates",candidates.size());
        for(var item:candidates.subList(0,Math.min(24,candidates.size()))){
            var n=inv.insert(AEItemKey.of(item),5000,Actionable.MODULATE,IActionSource.ofPlayer(p));
            require(n==5000,"AE input rejected "+item);previousLevels.put(item,n);
        }
        require(previousLevels.size()==24,"Not enough MV candidates "+previousLevels.size());
    }
    static void verifyBatchPanel(ServerPlayer p,boolean active)throws Exception {
        var constructor=OrePanel.class.getDeclaredConstructor(OreCenterMachine.class,net.minecraft.world.entity.player.Player.class);
        constructor.setAccessible(true);
        var panel=constructor.newInstance(ore,p);
        var call=OrePanel.class.getDeclaredMethod("snapshot",net.minecraft.network.FriendlyByteBuf.class);
        call.setAccessible(true);
        var buffer=new net.minecraft.network.FriendlyByteBuf(io.netty.buffer.Unpooled.buffer());
        try{
            call.invoke(panel,buffer);
            for(int k=0;k<4;k++)buffer.readVarInt();
            int working=buffer.readVarInt();long n=buffer.readVarLong();
            record(active?"bulk.finalTick":"bulk.paused",List.of(get(book,"status"),get(book,"remaining"),working,n));
            verify(active?working==20&&n==(long)get(book,"parallel"):working==0&&n==0,"Incorrect final or paused batch counters");
        }finally{buffer.release();}
    }
    static boolean finalSeen;
    static void bulk(ServerPlayer p)throws Exception {
        if(age==170){
            var start=new LinkedHashMap<String,Long>();
            for(Item item:previousLevels.keySet())start.put(item.toString(),amount(item));
            record("bulk.start",start);
            require(start.values().stream().allMatch(n->n==5000),"Missing bulk inputs");
            var lines=new ArrayList<Component>();ore.addDisplayText(lines);
            record("bulk.display",lines.stream().map(Component::getString).toList());
            var tooltips=ore.getDefinition().asStack().getTooltipLines(p,net.minecraft.world.item.TooltipFlag.Default.NORMAL);
            record("bulk.item",tooltips.stream().map(Component::getString).toList());
            set(book,"process",true);
        }
        if(age>170&&(int)get(book,"remaining")==39){
            var active=new LinkedHashMap<String,Long>();
            for(var entry:previousLevels.entrySet()){
                long left=amount(entry.getKey());
                if(left<entry.getValue()){
                    active.put(entry.getKey().toString(),entry.getValue()-left);
                    passed.add(entry.getKey());entry.setValue(left);
                }
            }
            int n=(int)get(book,"running");long count=(long)get(book,"parallel");
            record("bulk.batch."+(++batches),List.of(n,count,active,passed.size()));
            verify(count<=ore.limits().parallel()&&n<=ore.limits().threads()&&n==active.size(),"Thread limit");
            if(batches==1){
                verify(n==20,"Expected 20 MV threads, got "+n);
                var tag=new CompoundTag();ore.saveToItem(tag);
                var copy=book.getClass().getDeclaredConstructor();copy.setAccessible(true);var instance=copy.newInstance();
                var read=book.getClass().getDeclaredMethod("load",CompoundTag.class);read.setAccessible(true);
                read.invoke(instance,tag.getCompound("oreBook"));
                var anchor=((AEItemKey[])get(book,"lastServed"))[0];
                verify(anchor!=null&&anchor.equals(((AEItemKey[])get(instance,"lastServed"))[0]),"Unstable rotation anchor");
                record("bulk.saved",anchor.toString());
                ui(p,ore);shot("ore-limits");
            }else if(batches==2){
                verify(passed.size()==24,"Some ores skipped after 2 batches: "+passed.size());
                set(book,"process",false);
            }
        }
        if(batches>=2&&(int)get(book,"remaining")==0){
            if(!finalSeen){
                require("working".equals(get(book,"status")),"No final paid tick");
                verifyBatchPanel(p,true);finalSeen=true;return;
            }
            require("paused".equals(get(book,"status")),"Pause not applied");
            verifyBatchPanel(p,false);
            record("bulk.complete",passed.size());next(30);
        }else if(age>400)throw new AssertionError("Bulk batches "+batches);
    }
    static void ore(ServerPlayer p) throws Exception {
        var l=p.serverLevel();
        if(ore!=null&&ore.liveStage()>0)ore.getEnergyContainer().changeEnergy(ore.getEnergyContainer().getEnergyCapacity());
        switch(stage){
            case 20 -> {move(p,ORE,0,0,-4,0,8);next(21);}
            case 21 -> {
                if(age<30)return;
                var def=GTRegistries.MACHINES.get(OreWorks.ID);
                l.setBlockAndUpdate(ORE,def.defaultBlockState());
                ore=(OreCenterMachine)MetaMachine.getMachine(l,ORE);ore.onMachinePlaced(p,ItemStack.EMPTY);
                ore.setFrontFacing(Direction.NORTH);
                var setting=new UltimateTerminalBehavior.AutoBuildSetting();setting.setNoHatchMode(false);
                ore.getStructureTierTrait().autoBuild(p,setting);
                l.setBlockAndUpdate(DRIVE,block("ae2:drive"));
                l.setBlockAndUpdate(DRIVE.below(),block("ae2:creative_energy_cell"));
                var drive=(DriveBlockEntity)l.getBlockEntity(DRIVE);
                for(int i=0;i<3;i++)drive.getInternalInventory().setItemDirect(i,new ItemStack(ForgeRegistries.ITEMS.getValue(id(i==2?"ae2:fluid_storage_cell_256k":"ae2:item_storage_cell_256k"))));
                next(22);
            }
            case 22 -> {
                if(age<80)return;
                if(age==80){
                    record("ore.mv",ore.limits().toString());
                    require(ore.liveStage()>0,"Ore initial pattern failed");
                    var positions=ore.getParts().stream().map(part->part.self().getPos()).toList();
                    record("ore.placements",positions.toString());
                    require(positions.size()>=2,"Need power and fluid locations");
                    l.setBlockAndUpdate(positions.get(0),GTMachines.ENERGY_INPUT_HATCH[PARTS.contains("mv")?GTValues.MV:PARTS.contains("peak")?GTValues.LuV:GTValues.IV].defaultBlockState());
                    l.setBlockAndUpdate(positions.get(1),PARTS.contains("super")?block(SUPER):GTMachines.FLUID_IMPORT_HATCH[GTValues.IV].defaultBlockState());
                    return;
                }
                if(age<160)return;
                if(ore.liveStage()==0){
                    var err=ore.getMultiblockState().error;
                    record("ore.error",err==null?"unknown":err.getErrorInfo().getString()+" "+err.getPos());
                }
                require(ore.liveStage()>0,"Ore did not reform");
                var drive=(DriveBlockEntity)l.getBlockEntity(DRIVE);
                var node=drive.getMainNode().getNode();
                require(node!=null&&node.isActive(),"Offline drive");
                var link=get(ore,"link");
                var bind=Arrays.stream(link.getClass().getDeclaredMethods()).filter(m->m.getName().equals("bind")).findFirst().orElseThrow();
                bind.setAccessible(true);bind.invoke(link,l,DRIVE,Direction.UP,node);
                var inv=node.getGrid().getStorageService().getInventory();
                if(PARTS.contains("bulk"))addBulk(p,inv);
                else for(var item:List.of(Items.RAW_IRON,Items.RAW_GOLD,Items.RAW_COPPER)){
                    require(inv.insert(AEItemKey.of(item),5000,Actionable.MODULATE,IActionSource.ofPlayer(p))==5000,"ME ore input");
                }
                book=get(ore,"book");set(book,"process",false);
                record("ore.parts",ore.getParts().stream().map(v->v.getClass().getSimpleName()).toList());
                record("ore.power",List.of(ore.getMaxVoltage(),ore.limits().toString()));
                next(23);
            }
            case 23 -> {
                if(PARTS.contains("bulk")){bulk(p);return;}
                if(age==50){
                    var method=OreWorks.class.getDeclaredMethod("limits",int.class,int.class);
                    method.setAccessible(true);
                    var levels=new ArrayList<String>();
                    for(int tier=GTValues.MV;tier<=GTValues.IV;tier++){
                        var limits=(OreWorks.Limits)method.invoke(null,1,tier);
                        int n=tier-GTValues.MV;
                        levels.add(limits.toString());
                        if(!BASELINE)verify(limits.parallel()==20*(64+100*n)&&limits.threads()==20*(1+4*n),"Tier "+tier);
                    }
                    record("ore.early",levels);
                    record("ore.start.in",counts());
                    if(PARTS.contains("fair")){
                        require(allOres()==15000,"Missing intake");
                        set(book,"process",true);
                    }
                }
                if(age==60&&PARTS.contains("fair")){
                    record("ore.first",List.of(ore.limits().toString(),counts(),get(book,"parallel"),get(book,"running"),get(book,"debt").toString()));
                    if(PARTS.contains("peak"))verify((long)get(book,"parallel")==7280,"Peak did not hit the tier limit");
                    if(!BASELINE)verify((int)get(book,"running")==3&&counts().stream().allMatch(c->c<5000),"Equal-priority ores did not share the first batch");
                    set(book,"process",false);
                }
                if(age<110)return;
                if(age==110){ui(p,ore);shot("ore-priority");return;}
                if(age==115){ui(p,ore);shot("ore-help");return;}
                if(age<118)return;
                record("ore.priority",stock());
                var selected=new ArrayList<Item>();
                for(var item:List.of(Items.RAW_IRON,Items.RAW_COPPER,Items.RAW_GOLD))if(priority(item)==3)selected.add(item);
                if(!BASELINE)require(selected.size()==1,"Expected one P3 ore after right-click");
                preferred=selected.isEmpty()?Items.RAW_IRON:selected.getFirst();
                original=allOres();preferredStart=amount(preferred);previousDust=dust(l,p);
                record("ore.preferred",List.of(preferred.toString(),preferredStart,previousDust));
                var trait=ore.getStructureTierTrait();var settings=new UltimateTerminalBehavior.AutoBuildSetting();settings.setNoHatchMode(false);
                for(int cell:trait.getLayout().cells(2))l.getChunkAt(trait.getLayout().position(cell,ore,ore.isFlipped()));
                var unlock=trait.unlock(p);require(trait.getUnlockedTier()==2,"No LuV "+unlock);
                trait.autoBuild(p,settings);
                var result=trait.activate(p.blockPosition());require(ore.liveStage()==2,"LuV activation "+result.getMessages());
                record("ore.luv",List.of(ore.limits().toString(),ore.getParts().stream().map(v->v.getClass().getSimpleName()).toList()));
                var handlers=ore.getCapabilitiesProxy().get(IO.IN,FluidRecipeCapability.CAP);
                require(handlers!=null&&!handlers.isEmpty(),"Fluid input missing");
                record("ore.handlers",handlers.stream().map(v->v.getClass().getName()).toList());
                record("ore.stock",stock());set(book,"circuit",2);set(book,"process",true);next(24);
            }
            case 24 -> {
                if(age<35)return;
                record("ore.missing",List.of(get(book,"status"),stock()));
                verify("fluid".equals(get(book,"status")),"Missing fluid not reported");
                verify(original==allOres()&&get(book,"debt").equals(java.math.BigInteger.ZERO)&&((Map<?,?>)get(book,"delivery")).isEmpty(),"Deducted on missing fluid");
                ui(p,ore);shot("ore-missing");next(25);
            }
            case 25 -> {
                if(age<10)return;
                var fluid=ForgeRegistries.FLUIDS.getValue(id("gtceu:distilled_water"));
                var drive=(DriveBlockEntity)l.getBlockEntity(DRIVE);
                var inv=drive.getMainNode().getNode().getGrid().getStorageService().getInventory();
                long inserted=inv.insert(AEFluidKey.of(fluid),250_000,Actionable.MODULATE,IActionSource.ofPlayer(p));
                record("ore.refill",inserted);next(26);
            }
            case 26 -> {
                if(age%20==0)record("ore.batch."+age,List.of(get(book,"status"),stock()));
                if(age>145){
                    var fluid=ForgeRegistries.FLUIDS.getValue(id("gtceu:distilled_water"));
                    var drive=(DriveBlockEntity)l.getBlockEntity(DRIVE);
                    var inv=drive.getMainNode().getNode().getGrid().getStorageService().getInventory();
                    long available=inv.extract(AEFluidKey.of(fluid),1_000_000,Actionable.SIMULATE,IActionSource.ofPlayer(p));
                    long outputs=dust(l,p)-previousDust;
                    long used=original-allOres();
                    record("ore.final",Map.of("before",original,"after",counts(),"used",used,"usedPreferred",preferredStart-amount(preferred),"dust",outputs,"water",available,"status",get(book,"status")));
                    verify(used>0&&used==preferredStart-amount(preferred)&&outputs>0,"P3 not processed");
                    verify(250_000-available==used*150,"Water payment mismatch");
                    next(30);
                }
            }
        }
    }
    static String stock(){
        var n=new CompoundTag();ore.saveToItem(n);return n.getCompound("oreBook").toString();
    }
    static List<BlockPos> locations(WorkableElectricMultiblockMachine m,java.util.function.Predicate<BlockState> accept){
        var a=(BlockPatternAccessor)(Object)m.getPattern();
        var arr=a.gtlEnhancedcore$getBlockMatches();var c=a.enhanced$getCenterOffset();
        var f=m.getFrontFacing();var u=m.getUpwardsFacing();var l=m.getLevel();
        var result=new ArrayList<BlockPos>();
        for(int z=0;z<arr.length;z++)for(int y=0;y<arr[z].length;y++)for(int x=0;x<arr[z][y].length;x++){
            if(arr[z][y][x].isAny())continue;
            var at=m.getPos().offset(a.enhanced$chamberOffset(x-c[0],y-c[1],z-c[4],f,u,m.isFlipped()));
            if(accept.test(l.getBlockState(at)))result.add(at);
        }
        return result;
    }
    static WorkableElectricMultiblockMachine build(ServerPlayer p,String id,BlockPos at,int half,int behind){
        var l=p.serverLevel();
        var def=(MultiblockMachineDefinition)GTRegistries.MACHINES.get(id(id));
        for(int x=(at.getX()-half)>>4;x<=((at.getX()+half)>>4);x++)
            for(int z=(at.getZ()-behind)>>4;z<=((at.getZ()+behind)>>4);z++)l.setChunkForced(x,z,true);
        double init=System.nanoTime();
        l.setBlockAndUpdate(at,def.defaultBlockState());
        var m=(WorkableElectricMultiblockMachine)MetaMachine.getMachine(l,at);
        if(m instanceof com.gregtechceu.gtceu.api.machine.feature.IMachineLife life)life.onMachinePlaced(p,def.asStack());
        var lock=m.getPatternLock();lock.lock();
        try{
            if(m.getFrontFacing()!=Direction.NORTH)m.setFrontFacing(Direction.NORTH);
            var pattern=m.getPattern();
            var a=(BlockPatternAccessor)(Object)pattern;
            var c=a.enhanced$getCenterOffset();
            var arr=a.gtlEnhancedcore$getBlockMatches();
            record("dimensions."+id,List.of(arr[0][0].length,arr[0].length,arr.length,Arrays.toString(c),m.getClass().getName()));
            var settings=new UltimateTerminalBehavior.AutoBuildSetting();settings.setNoHatchMode(false);
            AdvancedBlockPattern.getAdvancedBlockPattern(pattern).autoBuild(p,m.getMultiblockState(),settings);
            record("buildMs."+id,(System.nanoTime()-init)/1e6);
            readFormation(m,id);
        }finally{lock.unlock();}
        return m;
    }
    static void readFormation(WorkableElectricMultiblockMachine m,String label){
        if(m.isFormed())m.onStructureInvalid();
        var ok=m.checkPattern();
        if(!ok){
            var e=m.getMultiblockState().error;
            var desc=e==null?"null":e.getClass().getSimpleName()+" "+e.getPos()+" "+e.getErrorInfo().getString();
            throw new AssertionError(label+" mismatch "+desc);
        }
        var commit=(com.gtl.enhancedcore.mixin.gtceu.StructureSearchFormationInvoker)(Object)m;
        boolean committed=commit.enhancedcore$updateStructure((ServerLevel)m.getLevel(),false,"feedback-fixture");
        require(committed&&m.isFormed(),"Unable to commit "+label);
        var lines=new ArrayList<Component>();m.addDisplayText(lines);
        var coil=(ICoilType)m.getMultiblockState().getMatchContext().get("CoilType");
        record("formed."+label,List.of(m.isFormed(),m.getParts().stream().map(v->v.getClass().getSimpleName()).toList(),coil==null?0:coil.getCoilTemperature(),
                lines.stream().map(Component::getString).toList(),m.getRecipeLogic().getClass().getSimpleName()));
    }
    static WorkableElectricMultiblockMachine acv,fx;
    static List<BlockPos> coils;
    static ItemBusPartMachine packIn,packOut;
    static ItemStack packed;
    static void packer(ServerPlayer p){
        var l=p.serverLevel();
        var all=l.getRecipeManager().getAllRecipesFor(acv.getRecipeType());
        for(GTRecipe recipe:all){
            var in=recipe.getInputContents(ItemRecipeCapability.CAP);
            var out=recipe.getOutputContents(ItemRecipeCapability.CAP);
            if(!recipe.getInputContents(FluidRecipeCapability.CAP).isEmpty()||in.size()!=2||out.size()!=1||
                !recipe.getOutputContents(FluidRecipeCapability.CAP).isEmpty()||!recipe.conditions.isEmpty()||recipe.duration>160
                ||com.gregtechceu.gtceu.api.recipe.RecipeHelper.getInputEUt(recipe)>128||out.get(0).chance<out.get(0).maxChance)continue;
            ItemStack material=ItemStack.EMPTY;int circuit=-1;
            for(var c:in){
                var stacks=ItemRecipeCapability.CAP.of(c.content).getItems();if(stacks.length==0)continue;
                var stack=stacks[0].copy();
                if(com.gregtechceu.gtceu.common.item.IntCircuitBehaviour.isIntegratedCircuit(stack)){
                    circuit=com.gregtechceu.gtceu.common.item.IntCircuitBehaviour.getCircuitConfiguration(stack);
                }else if(c.chance==c.maxChance)material=stack;
            }
            if(circuit<0||material.isEmpty()||material.hasTag()||material.getCount()>material.getMaxStackSize())continue;
            var produced=ItemRecipeCapability.CAP.of(out.get(0).content).getItems();if(produced.length==0)continue;
            packed=produced[0].copy();
            record("pack.route",List.of(recipe.id.toString(),circuit,material.toString(),packed.toString(),recipe.duration));
            var lock=acv.getPatternLock();lock.lock();
            try{
                var enc=acv.getParts().stream().filter(e->e instanceof com.gtl.enhancedcore.common.machine.hatch.CircuitEncoderHatchMachine).toList();
                var power=acv.getParts().stream().filter(e->e.getClass().getSimpleName().contains("Energy")).findFirst().orElseThrow().self().getPos();
                l.setBlockAndUpdate(power,GTMachines.ENERGY_INPUT_HATCH[GTValues.IV].defaultBlockState());
                var i=enc.get(0).self().getPos();var o=enc.get(1).self().getPos();
                l.setBlockAndUpdate(i,GTMachines.ITEM_IMPORT_BUS[GTValues.IV].defaultBlockState());
                l.setBlockAndUpdate(o,GTMachines.ITEM_EXPORT_BUS[GTValues.IV].defaultBlockState());
                packIn=(ItemBusPartMachine)MetaMachine.getMachine(l,i);packOut=(ItemBusPartMachine)MetaMachine.getMachine(l,o);
                for(int j=2;j<enc.size();j++){
                    var e=(com.gtl.enhancedcore.common.machine.hatch.CircuitEncoderHatchMachine)enc.get(j);
                    e.setAllCircuits(false);e.toggleCircuit(circuit);
                }
                readFormation(acv,"pack");
            }finally{lock.unlock();}
            var rest=packIn.getInventory().insertItem(0,material,false);
            require(rest.isEmpty(),"ACV input rejected");
            return;
        }
        throw new AssertionError("No matching real packer recipe among "+all.size());
    }
    static void vault(ServerPlayer p)throws Exception{
        var l=p.serverLevel();
        switch(stage){
            case 30 -> {move(p,ACV,0,1,-5,0,12);next(31);}
            case 31 -> {if(age==60)sampleLabel="before";if(age>=170)next(32);}
            case 32 -> {
                acv=build(p,VAULT,ACV,36,44);
                if(PARTS.contains("encoders")){
                    var ports=positions(acv,block("gtl_enhancedcore:circuit_encoder_hatch").getBlock());
                    var controllers=acv.getParts().stream().map(part->part.self().getPos()).filter(pos->{
                        var n=MetaMachine.getMachine(l,pos).getClass().getSimpleName();return n.contains("Maintenance")||n.contains("Energy")||n.contains("Laser");
                    }).toList();
                    record("acv.ports",List.of(ports.size(),controllers.toString()));
                    var lock=acv.getPatternLock();lock.lock();
                    try{
                        if(PARTS.contains("fixed")){
                            controllers=List.of(ports.getLast(),ports.get(ports.size()-2));
                            l.setBlockAndUpdate(controllers.getFirst(),GTMachines.ENERGY_INPUT_HATCH[GTValues.IV].defaultBlockState());
                            l.setBlockAndUpdate(controllers.getLast(),block("gtceu:maintenance_hatch"));
                        }
                        int count=0;
                        for(var pos:ports)if(!controllers.contains(pos)&&MetaMachine.getMachine(l,pos)!=null)
                            l.setBlockAndUpdate(pos,block("gtlcore:oxidation_resistant_hastelloy_n_mechanical_casing"));
                        for(var pos:ports)if(!controllers.contains(pos)&&count<236){
                            l.setBlockAndUpdate(pos,block("gtl_enhancedcore:circuit_encoder_hatch"));count++;
                        }
                        readFormation(acv,"encoders");
                        record("acv.encoders",acv.getParts().stream().filter(q->q instanceof com.gtl.enhancedcore.common.machine.hatch.CircuitEncoderHatchMachine).count());
                    }finally{lock.unlock();}
                }
                coils=locations(acv,s->ForgeRegistries.BLOCKS.getKey(s.getBlock()).getPath().endsWith("_coil_block"));
                require(coils.size()==48,"Coils "+coils.size());
                record("acv.initial",List.of(l.getBlockState(coils.getFirst()).toString(),acv.getClass().getMethod("getMaxParallel").invoke(acv)));
                if(!BASELINE){
                    var coil=(ICoilType)acv.getMultiblockState().getMatchContext().get("CoilType");
                    int parallel=(int)acv.getClass().getMethod("getMaxParallel").invoke(acv);
                    var lines=new ArrayList<Component>();acv.addDisplayText(lines);
                    record("acv.temperature",List.of(coil.getCoilTemperature(),parallel,lines.stream().map(Component::getString).toList()));
                    verify(coil.getCoilTemperature()==7200&&parallel==256&&lines.stream().anyMatch(x->x.getString().contains("7200 K")),"ACV display");
                }
                next(33);
            }
            case 33 -> {
                if(PARTS.contains("fixed"))acv.getEnergyContainer().changeEnergy(acv.getEnergyContainer().getEnergyCapacity());
                if(age==32&&PARTS.contains("encoders")){
                    var lookup=acv.getRecipeType().getLookup();
                    var prepare=lookup.getClass().getDeclaredMethod("prepareRecipeFind",IRecipeCapabilityHolder.class);
                    prepare.setAccessible(true);
                    List<?> groups=(List<?>)prepare.invoke(lookup,acv);
                    var sizes=groups.stream().map(t->((List<?>)t).size()).toList();
                    record("acv.search",sizes);
                    if(!BASELINE)verify(sizes.stream().mapToInt(i->i).sum()==33,"Unexpected ACV circuit search size "+sizes);
                }
                if(age==40)sampleLabel="formed";
                if(age>=190){ui(p,acv);shot("vault-controller");next(34);}
            }
            case 34 -> {
                if(age<15)return;
                if(PARTS.contains("pack")){packer(p);next(38);return;}
                move(p,ACV,0,9,-58,0,-15);next(35);
            }
            case 38 -> {
                acv.getEnergyContainer().changeEnergy(acv.getEnergyContainer().getEnergyCapacity());
                if(age==50)sampleLabel="packer";
                if(age>=190){
                    var made=packOut.getInventory().getStackInSlot(0);
                    var input=packIn.getInventory().getStackInSlot(0);
                    record("pack.result",List.of(made.toString(),input.toString(),acv.isFormed(),acv.getEnergyContainer().getEnergyStored()));
                    verify(ItemStack.isSameItemSameTags(made,packed)&&made.getCount()==packed.getCount()&&input.isEmpty(),"Actual packer result "+made+" / "+packed);
                    move(p,ACV,0,9,-58,0,-15);next(35);
                }
            }
            case 35 -> {
                if(age<65)return;
                shot("vault-model");
                var lock=acv.getPatternLock();lock.lock();
                try{
                    var newState=block("gtceu:kanthal_coil_block");
                    l.setBlockAndUpdate(coils.getFirst(),newState);
                    boolean mixed=acv.checkPattern();record("acv.mixed",mixed);verify(!mixed,"Mixed coils accepted");
                    for(var c:coils)l.setBlockAndUpdate(c,newState);
                    boolean ok=acv.checkPattern();record("acv.kanthal",ok);
                    if(ok){
                        readFormation(acv,"kanthal");
                        var coil=(ICoilType)acv.getMultiblockState().getMatchContext().get("CoilType");
                        int parallel=(int)acv.getClass().getMethod("getMaxParallel").invoke(acv);
                        record("acv.kanthal.stats",List.of(coil.getCoilTemperature(),parallel));
                        verify(coil.getCoilTemperature()==2700&&parallel==8,"Kanthal parallel");
                    }
                    else if(!BASELINE)throw new AssertionError("Kanthal not recognized");else acv.onStructureInvalid();
                }finally{lock.unlock();}
                next(36);
            }
            case 36 -> {
                if(age<35)return;
                l.setBlockAndUpdate(coils.getFirst(),Blocks.AIR.defaultBlockState());next(37);
            }
            case 37 -> {
                if(age==40)sampleLabel="removed";
                if(age>=150){verify(!acv.isFormed(),"ACV stayed formed");next(40);}
            }
        }
    }
    static FluidHatchPartMachine furnaceIn,furnaceOut;
    static ItemBusPartMachine furnaceBus;
    static ItemStack furnaceItem;
    static FluidStack furnaceFluid;
    static boolean fired;
    static void configureFurnace(ServerPlayer p){
        var l=p.serverLevel();
        var lock=fx.getPatternLock();lock.lock();
        try{
            var coils=locations(fx,block->block.is(ForgeRegistries.BLOCKS.getValue(id("gtceu:cupronickel_coil_block"))));
            var ports=fx.getParts().stream().filter(part->part instanceof ItemBusPartMachine||
                    part instanceof com.gtl.enhancedcore.common.machine.hatch.CircuitEncoderHatchMachine)
                    .map(part->part.self().getPos()).toList();
            var sources=fx.getParts().stream().filter(part->part.getClass().getSimpleName().contains("Laser")).map(part->part.self().getPos()).toList();
            record("fx.ports",List.of(coils.size(),ports.size(),sources.size()));
            require(!sources.isEmpty()&&ports.size()>=3,"Furnace ports");
            for(var pos:sources)l.setBlockAndUpdate(pos,GTMachines.LASER_INPUT_HATCH_256[GTValues.UEV].defaultBlockState());
            l.setBlockAndUpdate(ports.get(0),GTMachines.ITEM_IMPORT_BUS[GTValues.IV].defaultBlockState());
            l.setBlockAndUpdate(ports.get(1),GTMachines.FLUID_IMPORT_HATCH[GTValues.UV].defaultBlockState());
            l.setBlockAndUpdate(ports.get(2),GTMachines.FLUID_EXPORT_HATCH[GTValues.UV].defaultBlockState());
            var grade=com.gregtechceu.gtceu.api.GTCEuAPI.HEATING_COILS.entrySet().stream()
                .max(Comparator.comparingInt(e->e.getKey().getCoilTemperature())).orElseThrow();
            var hot=grade.getValue().get().defaultBlockState();
            record("fx.heating",List.of(hot.toString(),grade.getKey().getCoilTemperature()));
            for(var pos:coils)l.setBlockAndUpdate(pos,hot);
            readFormation(fx,"fired");
            furnaceBus=(ItemBusPartMachine)MetaMachine.getMachine(l,ports.get(0));
            furnaceIn=(FluidHatchPartMachine)MetaMachine.getMachine(l,ports.get(1));
            furnaceOut=(FluidHatchPartMachine)MetaMachine.getMachine(l,ports.get(2));
            var recipe=l.getRecipeManager().getAllRecipesFor(fx.getRecipeType()).stream().filter(r->r.id.getPath().endsWith("/oxygen")).findFirst().orElseThrow();
            furnaceItem=ItemRecipeCapability.CAP.of(recipe.getInputContents(ItemRecipeCapability.CAP).getFirst().content).getItems()[0].copy();
            furnaceFluid=FluidRecipeCapability.CAP.of(recipe.getInputContents(FluidRecipeCapability.CAP).getFirst().content).getStacks()[0].copy();
            record("fx.charge",List.of(recipe.id.toString(),furnaceItem.toString(),furnaceItem.getOrCreateTag().toString(),
                    ForgeRegistries.FLUIDS.getKey(furnaceFluid.getFluid()).toString(),furnaceFluid.getAmount(),recipe.data.toString()));
            if(furnaceItem.getTag().isEmpty())furnaceItem.setTag(null);
            furnaceFluid.setAmount(1_000_000L);
        }finally{lock.unlock();}
    }
    static long plasma;
    static void runFurnace(){
        fx.getEnergyContainer().changeEnergy(fx.getEnergyContainer().getEnergyCapacity());
        if(furnaceBus.getCircuitInventory().getStackInSlot(0).isEmpty())furnaceBus.getCircuitInventory().setStackInSlot(0,furnaceItem.copy());
        furnaceIn.tank.fill(furnaceFluid.copy(),false);
        var output=furnaceOut.tank.drain(1_000_000L,false);
        if(!output.isEmpty()){
            if(plasma==0)record("fx.output",List.of(ForgeRegistries.FLUIDS.getKey(output.getFluid()).toString(),output.getAmount()));
            plasma+=output.getAmount();
        }
        fired|=fx.getRecipeLogic().isWorking();
    }
    static void furnaceChunks(ServerLevel level,boolean forced) {
        for(int x=(FX.getX()-96)>>4;x<=((FX.getX()+96)>>4);x++)
            for(int z=(FX.getZ()-111)>>4;z<=((FX.getZ()+111)>>4);z++)level.setChunkForced(x,z,forced);
    }
    static void furnace(ServerPlayer p){
        var l=p.serverLevel();
        switch(stage){
            case 50 -> {move(p,FX,0,3,-14,0,-20);next(51);}
            case 51 -> {
                if(age<45)return;
                if(PARTS.contains("reopen")){
                    fx=(WorkableElectricMultiblockMachine)MetaMachine.getMachine(p.serverLevel(),FX);
                    require(fx!=null&&fx.getDefinition().getId().equals(id(FURNACE)),"Missing FX on reopen");
                    record("fx.reopen",List.of(fx.isFormed(),fx.getParts().size(),p.position().toString()));
                }else fx=build(p,FURNACE,FX,96,111);
                var recipes=l.getRecipeManager().getAllRecipesFor(fx.getRecipeType());
                record("fx.recipes",List.of(fx.getRecipeType().toString(),recipes.size(),recipes.stream()
                    .sorted(Comparator.comparingLong(r->com.gregtechceu.gtceu.api.recipe.RecipeHelper.getInputEUt(r)))
                    .limit(4).map(r->List.of(r.id.toString(),r.duration,com.gregtechceu.gtceu.api.recipe.RecipeHelper.getInputEUt(r),
                        r.getInputContents(ItemRecipeCapability.CAP).size(),r.getInputContents(FluidRecipeCapability.CAP).size(),
                        r.getOutputContents(FluidRecipeCapability.CAP).size(),r.conditions.toString())).toList()));
                next(52);
            }
            case 52 -> {
                if(PARTS.contains("active")){
                    if(age==30)configureFurnace(p);
                    if(age>=55)runFurnace();
                    if(age<215)return;
                    var lines=new ArrayList<Component>();fx.addDisplayText(lines);
                    record("fx.run",List.of(fired,plasma,lines.stream().map(Component::getString).toList(),fx.getEnergyContainer().getEnergyStored(),fx.getEnergyContainer().getEnergyCapacity()));
                    if(plasma==0){
                        var rec=l.getRecipeManager().getAllRecipesFor(fx.getRecipeType()).stream().filter(r->r.id.getPath().endsWith("/oxygen")).findFirst().orElseThrow();
                        var mod=fx.fullModifyRecipe(rec.copy(),new com.gregtechceu.gtceu.api.recipe.logic.OCParams(),new com.gregtechceu.gtceu.api.recipe.logic.OCResult());
                        record("fx.attempt",List.of(furnaceBus.getCircuitInventory().getStackInSlot(0).toString(),furnaceIn.tank.getFluidInTank(0).getAmount(),
                            org.gtlcore.gtlcore.api.recipe.RecipeRunnerHelper.matchRecipeInputNocache(fx,rec),rec.checkConditions(fx.getRecipeLogic()).isSuccess(),
                            org.gtlcore.gtlcore.api.recipe.RecipeRunnerHelper.matchRecipeOutput(fx,rec),mod!=null,rec.matchTickRecipe(fx).isSuccess()));
                    }
                    verify(plasma>0,"No oxygen plasma");
                }
                if(age<155)return;
                verify(fx.isFormed(),"FX invalidated");shot("furnace-close");next(53);
            }
            case 53 -> {move(p,FX,0,43,-93,0,-8);next(54);}
            case 54 -> {
                if(PARTS.contains("active"))runFurnace();
                if(age<125)return;
                shot("furnace-wide");next(55);
            }
            case 55 -> {
                move(p,FX,0,40,-341,0,0);
                if(PARTS.contains("unforce"))furnaceChunks(l,false);
                next(56);
            }
            case 56 -> {
                if(age<160)return;
                boolean unloaded=l.getChunkSource().getChunkNow(FX.getX()>>4,FX.getZ()>>4)==null;
                record("fx.unloaded",unloaded);
                if(PARTS.contains("unforce"))verify(unloaded,"FV controller still active");
                shot("furnace-away");next(57);
            }
            case 57 -> {move(p,FX,0,10,-32,0,-16);next(58);}
            case 58 -> {
                if(age<165)return;
                if(age==165&&PARTS.contains("unforce")){
                    var fresh=(WorkableElectricMultiblockMachine)MetaMachine.getMachine(l,FX);
                    record("fx.partial",List.of(fresh!=null&&fresh.isFormed(),fresh!=fx));
                    furnaceChunks(l,true);
                    shot("furnace-partial");
                    return;
                }
                if(age<365&&PARTS.contains("unforce"))return;
                fx=(WorkableElectricMultiblockMachine)MetaMachine.getMachine(l,FX);
                require(fx!=null,"FX absent on return");
                verify(fx.isFormed(),"FX unformed on return");
                if(PARTS.contains("active")){
                    var h=(FluidHatchPartMachine)MetaMachine.getMachine(l,furnaceOut.getPos());
                    record("fx.return.output",List.of(h.tank.getFluidInTank(0).getAmount(),fx.getRecipeLogic().isWorking()));
                }
                record("fx.back",List.of(fx.isFormed(),fx.getParts().size(),p.position().toString()));shot("furnace-return");next(60);
            }
        }
    }
    static void fragments(ServerPlayer p){
        var type=GTLRecipeTypes.FRAGMENT_WORLD_COLLECTION;
        var routes=WorldFragmentRecipes.routes(type);
        var data=new LinkedHashMap<String,Object>();
        for(var r:routes){
            var in=r.getInputContents(ItemRecipeCapability.CAP).stream().map(v->{
                var s=ItemRecipeCapability.CAP.of(v.content).getItems()[0];
                return s.getCount()+"x"+ForgeRegistries.ITEMS.getKey(s.getItem())+"@"+v.chance;
            }).toList();
            data.put(r.id.toString(),List.of(in,r.getInputContents(FluidRecipeCapability.CAP).size(),r.getOutputContents(ItemRecipeCapability.CAP).size(),r.getOutputContents(FluidRecipeCapability.CAP).size(),r.duration));
        }
        evidence.put("fragments",data);record("routes",routes.size());
    }
    static final BlockPos WFC=new BlockPos(904,90,8);
    static WorkableElectricMultiblockMachine collector;
    static com.gregtechceu.gtceu.api.machine.trait.NotifiableItemStackHandler feed;
    static BlockPos feedPos;
    static String feeder="bus";
    static MEPatternBufferPartMachine orders;
    static final String[] COLLECTION_ROUTES={"3_1","10_5_1","10_1"};
    static GenericStack[] orderInputs(int slot){
        var io=new GenericStack(AEItemKey.of(stack("gtlcore:world_fragments_io",1)),1);
        var drill=new GenericStack(AEItemKey.of(stack("gtceu:steel_drill_head",1)),16);
        var end=new GenericStack(AEItemKey.of(stack("gtlcore:world_fragments_end",1)),1);
        return switch(slot){case 0->new GenericStack[]{end};case 1->new GenericStack[]{io,drill};default->new GenericStack[]{io};};
    }
    static void preparePatterns(ServerLevel l,ServerPlayer p){
        var power=feedPos.north();
        require(l.getBlockState(power).isAir(),"Need power clearance "+power);
        orders.setFrontFacing(Direction.NORTH);
        l.setBlockAndUpdate(power.north(),block("ae2:creative_energy_cell"));
        l.setBlockAndUpdate(power.east(),block("ae2:drive"));
        var drive=(DriveBlockEntity)l.getBlockEntity(power.east());
        PartHelper.setPart(l,power,null,p,(IPartItem<?>)ForgeRegistries.ITEMS.getValue(id("ae2:fluix_glass_cable")));
        for(int i=0;i<4;i++)drive.getInternalInventory().setItemDirect(i,stack(i==3?"ae2:fluid_storage_cell_256k":"ae2:item_storage_cell_256k",1));
        for(int slot=0;slot<COLLECTION_ROUTES.length;slot++){
            String path="digging_"+COLLECTION_ROUTES[slot];
            var route=WorldFragmentRecipes.routes(GTLRecipeTypes.FRAGMENT_WORLD_COLLECTION).stream()
                .filter(r->r.id.getPath().endsWith(path)).findFirst().orElseThrow();
            var out=ItemRecipeCapability.CAP.of(route.getOutputContents(ItemRecipeCapability.CAP).getFirst().content).getItems()[0];
            var pattern=PatternDetailsHelper.encodeProcessingPattern(orderInputs(slot),new GenericStack[]{new GenericStack(AEItemKey.of(out),out.getCount())});
            orders.getTerminalPatternInventory().setItemDirect(slot,pattern);
            ((com.gtl.enhancedcore.common.recipe.iv.IvBufferMethods)orders).iv$patternChanged(slot);
        }
    }
    static Map<AEKey,?> storedOrder(int n){
        return ((com.gtladd.gtladditions.common.machine.multiblock.part.MESuperPatternBufferPartMachine)orders).wideSlot(n).wideInputs();
    }
    static void submit(int slot){
        var stacks=orderInputs(slot);
        var storage=orders.getTerminalPatternInventory();
        var request=new KeyCounter[stacks.length];
        for(int i=0;i<request.length;i++){request[i]=new KeyCounter();request[i].add(stacks[i].what(),stacks[i].amount());}
        var pattern=PatternDetailsHelper.decodePattern(storage.getStackInSlot(slot),orders.getLevel());
        boolean ok=orders.pushPattern(pattern,request);
        record("ordered."+stage+"."+slot,List.of(orders.getMainNode().isActive(),orders.getAvailablePatterns().size(),ok,orderInventory()));
        require(ok&&!storedOrder(slot).isEmpty(),"Order rejected at "+slot);
    }
    static List<String> orderInventory(){
        return java.util.stream.IntStream.range(0,3).mapToObj(n->storedOrder(n).toString()).toList();
    }
    static void stageOrder()throws Exception {
        Object[] slots=orders.getInternalInventory();
        var update=(Runnable)get(slots[1],"onContentsChanged");
        switch(stage){
            case 62,64,68->submit(1);
            case 63->{
                var removed=storedOrder(1).remove(AEItemKey.of(stack("gtceu:steel_drill_head",1)));
                require(removed!=null,"No drill to remove");update.run();
            }
            case 66->{storedOrder(1).clear();update.run();submit(0);}
            case 67->submit(2);
        }
    }
    static com.gtl.enhancedcore.common.machine.WorldFragmentCollectorMachine single;
    static long fluidSingle,countSingle;
    static void single(ServerPlayer p){
        var l=p.serverLevel();
        var at=WFC.offset(0,0,-9);
        if(stage==70){
            if(age==1)move(p,at,0,1,-4,0,15);
            if(age<45)return;
            var choices=Arrays.stream(org.gtlcore.gtlcore.common.data.GTLMachines.FRAGMENT_WORLD_COLLECTION_MACHINE).filter(Objects::nonNull).toList();
            var definition=choices.get(Math.min(3,choices.size()-1));
            l.setBlockAndUpdate(at,definition.defaultBlockState());
            single=(com.gtl.enhancedcore.common.machine.WorldFragmentCollectorMachine)MetaMachine.getMachine(l,at);
            record("single.start",List.of(definition.getId().toString(),single.importItems.getSlots()));
            require(single.importItems.getSlots()>=2,"No drill slot");
            single.importItems.storage.insertItem(0,stack("gtlcore:world_fragments_io",1),false);
            single.importItems.storage.insertItem(1,stack("gtceu:steel_drill_head",16),false);
            next(71);return;
        }
        single.energyContainer.addEnergy(single.energyContainer.getEnergyCapacity());
        if(age%4==0){
            for(int i=0;i<single.exportItems.getSlots();i++)countSingle+=single.exportItems.extractItem(i,10000,false).getCount();
            fluidSingle+=single.exportFluids.drain(1_000_000L,false).getAmount();
        }
        if(age==60){fluidSingle=0;countSingle=0;}
        var logic=single.getRecipeLogic();
        if(age>60&&logic.isWorking()&&logic.getLastRecipe()!=null)workByRoute.merge(logic.getLastRecipe().id.getPath().split("digging_")[1],1,Integer::sum);
        if(age<160)return;
        record("single."+stage,List.of(Map.copyOf(workByRoute),countSingle,fluidSingle,single.importItems.getStackInSlot(1).toString()));
        verify(workByRoute.size()==1&&workByRoute.containsKey(stage==72?"10_1":"10_5_1"),"Single route "+stage+" "+workByRoute);
        verify(stage==72?countSingle>0:fluidSingle>0,"Single output "+stage);
        workByRoute.clear();
        if(stage==71)single.importItems.storage.extractItem(1,999,false);
        if(stage==72)single.importItems.storage.insertItem(1,stack("gtceu:steel_drill_head",16),false);
        next(stage==73?80:stage+1);
    }
    static void changeCollector(ServerPlayer p,String kind){
        var l=p.serverLevel();var lock=collector.getPatternLock();lock.lock();
        try{
            feeder=kind;
            var block=kind.equals("me")?block("gtceu:me_input_bus"):block(SUPER);
            l.setBlockAndUpdate(feedPos,block);
            var machine=MetaMachine.getMachine(l,feedPos);
            feed=machine instanceof ItemBusPartMachine bus?bus.getInventory():((MEPatternBufferPartMachine)machine).getSharedCatalystInventory();
            if(kind.equals("super")){orders=(MEPatternBufferPartMachine)machine;preparePatterns(l,p);}
            record("collector.input."+kind,List.of(machine.getClass().getName(),feed.getClass().getName(),feed.getSlots()));
            readFormation(collector,"collector."+kind);
        }finally{lock.unlock();}
        next(62);
    }
    static final Map<String,Integer> workByRoute=new TreeMap<>();
    static long startInventory,startFluid;
    static long[] collectorTotals(){
        long item=inventoryOut,fluid=fluidOut;
        if(orders!=null){
            var counter=new KeyCounter();
            orders.getMainNode().getNode().getGrid().getStorageService().getInventory().getAvailableStacks(counter);
            for(var entry:((com.gtladd.gtladditions.common.machine.multiblock.part.MESuperPatternBufferPartMachine)orders).widePending().entrySet())
                counter.add(entry.getKey(),entry.getValue().longValueExact());
            for(var entry:orders.getBuffer().object2LongEntrySet())counter.add(entry.getKey(),entry.getLongValue());
            for(var entry:counter){
                if(entry.getKey() instanceof AEItemKey)item+=entry.getLongValue();
                if(entry.getKey() instanceof AEFluidKey)fluid+=entry.getLongValue();
            }
            if(age==100)record("ae.outputs."+stage,List.of(item,fluid,((com.gtladd.gtladditions.common.machine.multiblock.part.MESuperPatternBufferPartMachine)orders).widePending().size()));
        }
        return new long[]{item,fluid};
    }
    static ItemStack stack(String id,int count){
        var s=new ItemStack(ForgeRegistries.ITEMS.getValue(id(id)),count);require(!s.isEmpty(),id);return s;
    }
    static long inventoryOut,fluidOut;
    static void emptyCollector(){
        for(var part:collector.getParts()){
            if(part instanceof ItemBusPartMachine bus&&bus.getInventory().getHandlerIO()==IO.OUT){
                for(int i=0;i<bus.getInventory().getSlots();i++)inventoryOut+=bus.getInventory().extractItem(i,Integer.MAX_VALUE,false).getCount();
            }
            if(part instanceof FluidHatchPartMachine fluid){
                fluidOut+=fluid.tank.drain(1_000_000L,false).getAmount();
            }
        }
    }
    static void collectFeed(int slot,ItemStack item){
        var bus=feed;
        if(bus instanceof com.gregtechceu.gtceu.integration.ae2.slot.ExportOnlyAEItemList me){
            me.getInventory()[slot].setStock(item.isEmpty()?null:new GenericStack(AEItemKey.of(item),item.getCount()));
            require(item.isEmpty()?bus.getStackInSlot(slot).isEmpty():ItemStack.isSameItemSameTags(item,bus.getStackInSlot(slot)),"ME input rejected "+item);
            return;
        }
        if(!item.isEmpty())item.setCount(Math.min(item.getCount(),item.getMaxStackSize()));
        if(!bus.getStackInSlot(slot).isEmpty())bus.extractItemInternal(slot,1000,false);
        require(bus.getStackInSlot(slot).isEmpty(),"Cannot clear "+slot);
        if(!item.isEmpty()){
            var rest=feeder.equals("super")?bus.insertItemInternal(slot,item,false):bus.insertItem(slot,item,false);
            record("stack."+feeder+"."+stage+"."+slot,List.of(item.toString(),rest.toString(),bus.getStackInSlot(slot).toString(),bus.getSlots()));
            require(rest.isEmpty()&&ItemStack.isSameItemSameTags(item,bus.getStackInSlot(slot)),"Feed rejected "+item);
        }
    }
    static void collector(ServerPlayer p)throws Exception {
        var l=p.serverLevel();
        if(collector!=null&&collector.isFormed())collector.getEnergyContainer().changeEnergy(collector.getEnergyContainer().getEnergyCapacity());
        switch(stage){
            case 60->{move(p,WFC,0,0,-4,0,9);next(61);}
            case 61->{
                if(age<40)return;
                collector=build(p,"gtceu:large_fragment_world_collection_machine",WFC,10,14);
                var ports=collector.getParts().stream().map(part->part.self().getPos()).toList();
                record("collector.ports",ports.stream().map(pos->pos.toString()+l.getBlockState(pos).getBlock()).toList());
                var lock=collector.getPatternLock();lock.lock();
                try{
                    var in=positions(collector,GTMachines.ITEM_IMPORT_BUS[GTValues.UV].getBlock());
                    var out=positions(collector,GTMachines.ITEM_EXPORT_BUS[GTValues.UV].getBlock());
                    var fluid=positions(collector,GTMachines.FLUID_EXPORT_HATCH[GTValues.UV].getBlock());
                    var pow=positions(collector,GTMachines.ENERGY_INPUT_HATCH[GTValues.UV].getBlock());
                    record("collector.choices",List.of(in.size(),out.size(),fluid.size(),pow.size(),positions(collector,block(SUPER).getBlock()).size()));
                    var pin=ports.stream().filter(s->l.getBlockState(s).getBlock().toString().contains("import")||l.getBlockState(s).getBlock().toString().contains("input_bus")).findFirst().orElse(in.getFirst());
                    var pout=ports.stream().filter(s->l.getBlockState(s).getBlock().toString().contains("output_bus")||l.getBlockState(s).getBlock().toString().contains("export")).findFirst().orElse(out.getLast());
                    var pp=ports.stream().filter(s->l.getBlockState(s).getBlock().toString().contains("energy")).findFirst().orElse(pow.getFirst());
                    l.setBlockAndUpdate(pp,GTMachines.ENERGY_INPUT_HATCH[GTValues.EV].defaultBlockState());
                    l.setBlockAndUpdate(pin,GTMachines.ITEM_IMPORT_BUS[GTValues.UV].defaultBlockState());
                    l.setBlockAndUpdate(pout,GTMachines.ITEM_EXPORT_BUS[GTValues.UV].defaultBlockState());
                    fluid.stream().filter(s->!ports.contains(s)).limit(2).forEach(s->l.setBlockAndUpdate(s,GTMachines.FLUID_EXPORT_HATCH[GTValues.UV].defaultBlockState()));
                    out.stream().filter(s->MetaMachine.getMachine(l,s)==null).limit(3).forEach(s->l.setBlockAndUpdate(s,GTMachines.ITEM_EXPORT_BUS[GTValues.UV].defaultBlockState()));
                    feedPos=pin;feed=((ItemBusPartMachine)MetaMachine.getMachine(l,pin)).getInventory();
                    readFormation(collector,"collector");
                }finally{lock.unlock();}
                if(PARTS.contains("direct"))changeCollector(p,"super");else next(62);
            }
            case 62->{
                if(age<50)return;
                if(orders!=null){
                    if(!orders.getMainNode().isActive()&&age<200)return;
                    stageOrder();next(63);return;
                }
                collectFeed(0,stack("gtlcore:world_fragments_io",1));
                collectFeed(1,stack("gtceu:steel_drill_head",64));next(63);
            }
            case 63,64,65,66,67,68,69->{
                var logic=collector.getRecipeLogic();var last=logic.getLastRecipe();
                var lock=(org.gtlcore.gtlcore.api.machine.trait.ILockRecipe)logic;
                if(age%4==0)emptyCollector();
                if(orders!=null&&age==96&&workByRoute.isEmpty()){
                    var ids=new ArrayList<String>();var display=new ArrayList<Component>();collector.addDisplayText(display);
                    for(var r:WorldFragmentRecipes.routes(GTLRecipeTypes.FRAGMENT_WORLD_COLLECTION)){
                        if(Arrays.stream(COLLECTION_ROUTES).noneMatch(s->r.id.getPath().endsWith("digging_"+s)))continue;
                        ids.add(r.id+" match="+WorldFragmentRecipes.matching(collector).test(r)+" full="+org.gtlcore.gtlcore.api.recipe.RecipeRunnerHelper.matchRecipe(collector,r));
                    }
                    record("orders.idle."+stage,List.of(display.stream().map(Component::getString).toList(),ids,get(logic,"subscription")!=null));
                }
                if(age==32){var total=collectorTotals();startFluid=total[1];startInventory=total[0];}
                if(age>32&&logic.isWorking()&&last!=null)workByRoute.merge(last.id.getPath().substring(last.id.getPath().indexOf("digging_")+8),1,Integer::sum);
                if(age<100)return;
                var totals=collectorTotals();long made=totals[0]-startInventory,drained=totals[1]-startFluid;
                String expected=switch(stage){case 63,66,69->"10_5_1";case 64,65->"10_1";case 67->"3_1";default->"plain";};
                var stacks=orders!=null?orderInventory():java.util.stream.IntStream.range(0,3).mapToObj(slot->feed.getStackInSlot(slot).toString()).toList();
                record("collector."+feeder+"."+stage,List.of(collector.isFormed(),lock.isLock(),stacks,Map.copyOf(workByRoute),made,drained));
                if(!BASELINE){
                    boolean routeOk=expected.equals("plain")?workByRoute.containsKey("3_1")||workByRoute.containsKey("10_1"):workByRoute.containsKey(expected);
                    verify(routeOk&&workByRoute.size()==1,"Unexpected collection at "+stage+" "+workByRoute);
                    verify(expected.equals("10_5_1")?drained>0:made>0,"No delivery at stage "+stage);
                    verify(lock.isLock()==(stage==65),"Lock mismatch in "+stage);
                }
                workByRoute.clear();
                if(orders!=null)stageOrder();
                else if(stage==63||stage==67)collectFeed(1,ItemStack.EMPTY);
                if(stage==64){
                    lock.setLock(true);
                    lock.setLockRecipe(WorldFragmentRecipes.routes(GTLRecipeTypes.FRAGMENT_WORLD_COLLECTION).stream().filter(r->r.id.getPath().endsWith("digging_10_1")).findFirst().orElseThrow());
                }
                if(stage==65){lock.setLock(false);lock.setLockRecipe(null);}
                if(orders==null&&(stage==64||stage==68))collectFeed(1,stack("gtceu:steel_drill_head",64));
                if(orders==null&&(stage==66))collectFeed(0,stack("gtlcore:world_fragments_end",1));
                if(orders==null&&(stage==67))collectFeed(2,stack("gtlcore:world_fragments_io",1));
                if(stage==69){
                    record("collector.delivery."+feeder,List.of(totals[0],totals[1]));
                    if(feeder.equals("bus")&&PARTS.contains("cme")){changeCollector(p,"me");return;}
                    if(!feeder.equals("super")&&PARTS.contains("csuper")){changeCollector(p,"super");return;}
                }
                next(stage+1);
            }
        }
    }
    static List<BlockPos> positions(WorkableElectricMultiblockMachine m,net.minecraft.world.level.block.Block block){
        var a=(BlockPatternAccessor)(Object)m.getPattern();
        var arr=a.gtlEnhancedcore$getBlockMatches();var c=a.enhanced$getCenterOffset();
        var f=m.getFrontFacing();var u=m.getUpwardsFacing();
        var cache=new IdentityHashMap<com.gregtechceu.gtceu.api.pattern.TraceabilityPredicate,Boolean>();
        var result=new ArrayList<BlockPos>();
        for(int z=0;z<arr.length;z++)for(int y=0;y<arr[z].length;y++)for(int x=0;x<arr[z][y].length;x++){
            if(arr[z][y][x].isAny()||!cache.computeIfAbsent(arr[z][y][x],t->java.util.stream.Stream.concat(t.common.stream(),t.limited.stream())
                    .anyMatch(s->s.candidates!=null&&Arrays.stream(s.candidates.get()).anyMatch(q->q!=null&&q.getBlockState().is(block)))))continue;
            result.add(m.getPos().offset(a.enhanced$chamberOffset(x-c[0],y-c[1],z-c[4],f,u,m.isFlipped())));
        }
        return result;
    }
    static void factory(ServerPlayer p){
        var l=p.serverLevel();
        switch(stage){
            case 40->{move(p,UJF,0,0,-5,0,12);next(41);}
            case 41->{
                if(age<40)return;
                var m=build(p,"gtl_enhancedcore:universal_joint_factory",UJF,55,43);
                var slots=positions(m,block(SUPER).getBlock());record("ujf.slots",slots.size());
                var lock=m.getPatternLock();lock.lock();
                try{
                    require(slots.size()>=35,"UJF slots");
                    for(var pos:slots)if(MetaMachine.getMachine(l,pos)!=null)l.setBlockAndUpdate(pos,block("gtceu:white_metal_sheet"));
                    l.setBlockAndUpdate(slots.getLast(),GTMachines.ENERGY_INPUT_HATCH[GTValues.IV].defaultBlockState());
                    int limit=BASELINE?30:33;
                    for(int i=0;i<limit;i++)l.setBlockAndUpdate(slots.get(i),block(SUPER));
                    readFormation(m,"ujf"+limit);
                    var count=m.getParts().stream().filter(part->part instanceof MEPatternBufferPartMachine).count();
                    record("ujf.count",count);verify(count==limit,"UJF buffer count");
                    l.setBlockAndUpdate(slots.get(limit),block(SUPER));boolean accepted=m.checkPattern();
                    record("ujf.over",accepted);verify(!accepted,"UJF accepted "+(limit+1));
                    l.setBlockAndUpdate(slots.get(limit),block("gtceu:white_metal_sheet"));readFormation(m,"ujf.restored");
                }finally{lock.unlock();}
                next(50);
            }
        }
    }
}
