package com.gtl.enhancedcore.audit;

import com.google.gson.*;
import com.gregtechceu.gtceu.api.machine.*;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gregtechceu.gtceu.api.machine.trait.RecipeLogic;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.registry.GTRegistries;
import com.gregtechceu.gtceu.common.data.GTMachines;
import org.gtlcore.gtlcore.common.data.GTLMachines;
import com.gregtechceu.gtceu.common.machine.multiblock.part.*;
import com.hepdd.gtmthings.api.misc.WirelessEnergyManager;
import java.math.BigInteger;
import org.gtlcore.gtlcore.api.recipe.RecipeRunnerHelper;
import com.lowdragmc.lowdraglib.side.fluid.FluidStack;
import com.gtl.enhancedcore.common.structure.*;
import com.gtl.enhancedcore.common.throne.*;
import com.gtl.enhancedcore.mixin.gtceu.BlockPatternAccessor;
import com.gtladd.gtladditions.common.machine.multiblock.MultiBlockMachine;
import com.gtladd.gtladditions.common.machine.multiblock.controller.ForgeOfTheAntichrist;
import com.gtladd.gtladditions.common.machine.multiblock.controller.module.ForgeOfTheAntichristModuleBase;
import com.gtladd.gtladditions.common.machine.multiblock.controller.rrf.*;
import com.mojang.authlib.GameProfile;
import dev.ftb.mods.ftbquests.quest.ServerQuestFile;
import dev.ftb.mods.ftbquests.client.ClientQuestFile;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import java.net.ServerSocket;
import java.net.InetAddress;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.*;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.*;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;
import java.util.*;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.io.*;
import java.util.concurrent.*;

/** Explicit opt-in test in a disposable client. Never shipped in the main mod. */
@Mod("enhancedcore_audit")
public final class ThroneClientChecks {
  static final String BASE="/data/gtl_enhancedcore/structures/gtl/", WORLD="throne-disposable";
  static final String TAG="gtl_enhancedcore:fa1";
  static final BlockPos O=new BlockPos(0,64,0);
  static final long Q0=0x7A10E001ABC15411L, STEP=0x100000000L;
  static final ResourceLocation INPUT_BUS=new ResourceLocation("gtceu:lv_input_bus");
  static final int[] INVENTORY={388574,1687,1455,1688,1645,1686};
  record Cell(BlockPos d,BlockState state,char symbol){}
  static List<List<Cell>> sets;
  static List<BlockPos> placed = new ArrayList<>();
  static MultiblockControllerMachine[] machines=new MultiblockControllerMachine[17];
  static ForgeOfTheAntichrist host;
  static ServerLevel world;
  static ServerPlayer player;
  static Path target;
  static volatile Throwable error;
  static CompletableFuture<Void> pending;
  static int stage,age;
  static final List<String> pass = new java.util.concurrent.CopyOnWriteArrayList<>();
  static void ok(boolean b, String m) { if(!b) throw new AssertionError(m); }
  static void mark(String m){pass.add(m);System.out.println("FA1 PASS "+m);}
  static void step(){stage++;age=0;}
  static void field(Class<?> k,Object o,String name,Object value) throws Exception{
    var f=k.getDeclaredField(name); f.setAccessible(true);f.set(o,value);
  }
  static ItemBusPartMachine input,output;
  static FluidHatchPartMachine fin,fout;
  static String unmet="";
  static final String ROLE=System.getProperty("gtl.fa1.role","single");
  static final long START=System.nanoTime();
  static ServerPlayer guest;
  static Path pairPath(){
    String name=System.getProperty("gtl.fa1.pair","");
    ok(name.matches("pair[0-9]+"),"pair isolation");
    return target.getParent().resolve(name);
  }
  static void signal(String name,String text) throws Exception{
    var tmp=pairPath().resolve(name+".tmp");
    Files.writeString(tmp,text,StandardCharsets.US_ASCII,StandardOpenOption.CREATE_NEW);
    Files.move(tmp,pairPath().resolve(name),StandardCopyOption.ATOMIC_MOVE);
  }
  static void openGuest()throws Exception{
    InetAddress address=InetAddress.getByAddress(new byte[]{127,0,0,1});int port;
    try(var sock=new ServerSocket(0,1,address)){port=sock.getLocalPort();}
    var listener=Objects.requireNonNull(world.getServer().getConnection());
    listener.startTcpServerListener(address,port);
    signal("local",Integer.toString(port));mark("new disposable integrated world listening only on IPv4 loopback");
  }
  static boolean remoteProgress(){
    var cf=ClientQuestFile.INSTANCE;
    if(cf==null||cf.selfTeamData==null)return false;
    for(int i=0;i<4;i++){
      var t=cf.getTask(Q0+i*STEP);
      if(t==null||cf.selfTeamData.getProgress(t)<1)return false;
    }
    return true;
  }
  static void remote(Minecraft mc)throws Exception{
    if(stage==0){
      if(mc.getOverlay()!=null||mc.screen==null||!Files.isRegularFile(pairPath().resolve("local")))return;
      ok(ThroneHooks.enabled()&&ready(),"guest resources");
      int port=Integer.parseInt(Files.readString(pairPath().resolve("local")).trim());
      ok(port>=1024&&port<=65535,"local port");
      String address="127.0.0.1:"+port;
      ConnectScreen.startConnecting(mc.screen,mc,ServerAddress.parseString(address),new ServerData("FA-1 local test",address,true),false);
      mark("separate Forge profile connecting to isolated loopback world");
      step();return;
    }
    if(mc.player==null||mc.level==null||mc.getOverlay()!=null){
      if(++age%300==0)System.out.println("FA1 pair waiting guest "+mc.screen);
      return;
    }
    if(stage==1){
      mc.setScreen(null);mc.options.hideGui=true;
      var m=MetaMachine.getMachine(mc.level,O);
      if(!(m instanceof ForgeOfTheAntichrist o)||!o.isFormed()||ThronePlan.mask(ThroneHooks.state(o).frame(mc.level.getGameTime()).seats())!=65535)return;
      mark("remote client sees formed 16-seat live frame");signal("joined","yes");step();return;
    }
    if(stage==2&&remoteProgress()){
      mark("remote client FTB progress for four tasks");shot(mc,"second-client");
      signal("received","yes");step();return;
    }
    if(stage==3&&Files.exists(pairPath().resolve("finished"))){
      write("PASS");stage=-1;mc.stop();
    }
  }
  static boolean hostPair(Minecraft mc)throws Exception{
    if(stage==20){
      if(!Files.exists(pairPath().resolve("joined")))return true;
      server(mc,()->{
        var list=world.getServer().getPlayerList();
        guest=list.getPlayerByName("FA1Peer");
        ok(guest!=null&&guest!=player&&guest.serverLevel()==world&&list.getPlayerCount()==2,"two network players");
        var file=ServerQuestFile.INSTANCE;
        var data=file.getOrCreateTeamData(guest);
        ok(data!=file.getOrCreateTeamData(player),"separate teams");
        data.setCompleted(0x743D7460FEE6E666L,new Date());
        guest.getAbilities().flying=true;guest.onUpdateAbilities();
        guest.connection.teleport(2.5,72,20,180,0);
        player.connection.teleport(.5,72,20,180,0);
        mark("two independent local profiles in distinct FTB teams");
      });step();return true;
    }
    if(stage==21){
      if(age<60)return true;
      server(mc,()->{
        testRitual();
        for(int i=0;i<4;i++){
          var key=new ResourceLocation("gtl_enhancedcore","forge/"+ThronePlan.EVENTS.get(i));
          var adv=world.getServer().getAdvancements().getAdvancement(key);
          ok(adv!=null&&guest.getAdvancements().getOrStartProgress(adv).isDone(),"remote event "+key);
        }
      });step();return true;
    }
    if(stage==22){
      if(age<140||!remoteProgress()||!Files.exists(pairPath().resolve("received")))return true;
      server(mc,()->{
        verifyQuest();
        var file=ServerQuestFile.INSTANCE;var team=file.getOrCreateTeamData(guest);
        for(int i=0;i<4;i++)ok(team.getProgress(file.getTask(Q0+i*STEP))>0,"guest team "+i);
        mark("both server teams and two clients synchronized four milestones");
        signal("finished","yes");
      });step();return true;
    }
    if(stage==23){
      if(age<85)return true;
      write("PASS");stage=-1;mc.stop();return true;
    }
    return false;
  }
  static volatile boolean paid=false,done=false,seen=false;
  static int nativeTicks=0;
  static int observedDuration=-1;
  static final BigInteger ENERGY=BigInteger.TEN.pow(22);
  static MachineDefinition highest(MachineDefinition[] defs){
    for(int i=defs.length-1;i>=0;i--)if(defs[i]!=null)return defs[i];
    throw new AssertionError("missing port");
  }
  static MetaMachine port(BlockPos pos,MachineDefinition[] defs,Direction face){
    world.setBlockAndUpdate(pos,highest(defs).defaultBlockState());
    var m=MetaMachine.getMachine(world,pos);
    if(m.getFrontFacing()!=face)m.setFrontFacing(face);
    return m;
  }
  static int inventoryChests(){
    var reward=ForgeRegistries.ITEMS.getValue(new ResourceLocation(ThronePlan.REWARD));int count=0;
    var inv=player.getInventory();
    for(int i=0;i<inv.getContainerSize();i++)if(inv.getItem(i).is(reward))count+=inv.getItem(i).getCount();
    return count;
  }
  static void reopening(Minecraft mc)throws Exception{
    if(stage==40){
      if(age==1){mc.setScreen(null);mc.options.hideGui=true;return;}
      var m=MetaMachine.getMachine(mc.level,O);
      if(age%100==0)System.out.println("FA1 reopen t="+age+" controller="+m+" tasks="+remoteProgress());
      if(age<135||!(m instanceof ForgeOfTheAntichrist o)||!o.isFormed()||!remoteProgress()
         ||ThronePlan.mask(ThroneHooks.state(o).frame(mc.level.getGameTime()).seats())!=65535)return;
      mark("reopened test-world copy: live 16-seat S2C and four client FTB tasks restored from disk");
      server(mc,()->{
        host=(ForgeOfTheAntichrist)MetaMachine.getMachine(world,O);
        ok(host.isFormed()&&host.getModuleSet().size()==16,"server restore 17 formed");
        ok(host.getUuid().equals(player.getUUID()),"previous wireless owner on reload");
        verifyQuest();
        ok(!saved().contains(TAG),"completed ritual did not restart");
        var items=results();
        System.out.println("FA1 reopen chests in world="+items.size()+" inventory="+inventoryChests());
        if(Boolean.getBoolean("gtl.fa1.picked")){
          ok(items.isEmpty()&&inventoryChests()==1,"repeat spawn on second reload");
          mark("second disk reload retained exactly one picked reward and no extra world chest");
        }else{
          ok(items.size()==1&&inventoryChests()==0,"persisted chest count");
          items.getFirst().playerTouch(player);
          ok(inventoryChests()==1&&results().isEmpty(),"normal pickup");
          mark("one world reward after full restart; player pickup once, no duplicate");
        }
        player.connection.teleport(.5,140,-110,0,0);world.setDayTime(5000L);
      });step();return;
    }
    if(stage==41){
      if(age<230)return;
      shot(mc,"FA1-day");
      server(mc,()->{world.setDayTime(18000L);player.connection.teleport(43.5,153,-108,11,3);});step();return;
    }
    if(stage==42){
      if(age<95)return;shot(mc,"FA1-night");
      server(mc,()->{ok(results().isEmpty()&&inventoryChests()==1,"no remint after 325 live ticks");mark("no remint after waiting through a full cooldown");});step();return;
    }
    if(stage==43){
      write("PASS");stage=-1;mc.stop();
    }
  }
  static boolean ready() throws Exception {
    var f=ThroneShell.class.getDeclaredField("clientReady"); f.setAccessible(true); return f.getBoolean(null);
  }
  static void shot(Minecraft mc,String name) throws Exception {
    try(var image=Screenshot.takeScreenshot(mc.getMainRenderTarget())){image.writeToFile(target.resolve(name+".png"));}
  }
  static void write(String status) throws Exception {
    Files.writeString(target.resolve("throne.json"),new GsonBuilder().setPrettyPrinting().create().toJson(Map.of(
       "status",status,"passes",pass,"failure",error==null?"":error.toString(),"stage",stage)));
  }
  interface Work { void run() throws Exception; }
  static void server(Minecraft mc,Work job) {
    var server=mc.getSingleplayerServer();var id=mc.player.getUUID();
    pending=CompletableFuture.runAsync(()->{try{player=server.getPlayerList().getPlayer(id);world=player.serverLevel();job.run();}
      catch(Throwable t){error=t;t.printStackTrace();}},server);
  }
  public ThroneClientChecks(){if(Boolean.getBoolean("gtl.fa1.audit")){
    MinecraftForge.EVENT_BUS.addListener(this::clientTick);
    MinecraftForge.EVENT_BUS.addListener(this::observe);
  }}
  private void clientTick(TickEvent.ClientTickEvent e){
    if(e.phase!=TickEvent.Phase.END||stage<0) return;
    var mc=Minecraft.getInstance();
    target=mc.gameDirectory.toPath().toAbsolutePath().normalize();
    try{
      ok(target.startsWith(Path.of("C:/IDEA/GTL-Enhancedcore/_work/fa1-20261215"))&&Files.exists(target.resolve("throne.marker")),"fixture only");
      if(error!=null)throw error;
      if(!ROLE.equals("single")&&System.nanoTime()-START>1050_000_000_000L)throw new AssertionError("pair timeout "+ROLE+" stage "+stage);
      if(ROLE.equals("peer")){remote(mc);return;}
      if(stage==0){
        if(mc.getOverlay()!=null||mc.screen==null)return;
        ok(ThroneHooks.enabled()&&ready(),"FA-1 runtime shaders and 6 meshes");
        if(ROLE.equals("reopen")){
          ok(Files.isRegularFile(target.resolve("throne-copy.marker"))&&Files.isRegularFile(target.resolve("saves").resolve(WORLD).resolve("level.dat")),"disposable clone only");
          stage=40;age=0;mc.createWorldOpenFlows().loadLevel(mc.screen,WORLD);return;
        }
        ok(!Files.exists(target.resolve("saves").resolve(WORLD)),"new world only");
        mark("Forge transformed, meshes/GLSL loaded; six definitions enabled");
        mc.createWorldOpenFlows().createFreshLevel(WORLD,new LevelSettings(WORLD,GameType.CREATIVE,false,Difficulty.PEACEFUL,true,new GameRules(),WorldDataConfiguration.DEFAULT),
          new WorldOptions(123456L,false,false),r->r.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions());
        step();return;
      }
      if(mc.player==null||mc.getOverlay()!=null)return;
      if(pending!=null){if(!pending.isDone())return;pending.join();pending=null;if(error!=null)throw error;}
      if(++age>(stage>=20?19000:3600))throw new AssertionError("timeout stage "+stage);
      if(ROLE.equals("reopen")){reopening(mc);return;}
      if(ROLE.equals("host")&&hostPair(mc))return;
      if(stage==1){
        mc.setScreen(null);mc.options.hideGui=true;
        server(mc,ThroneClientChecks::init);step();return;
      }
      if(stage==2){if(age<12)return;
        server(mc,()->{
          if(Boolean.getBoolean("gtl.fa1.rotate")) {
            for(var turn:new Rotation[]{Rotation.CLOCKWISE_90,Rotation.CLOCKWISE_180,Rotation.COUNTERCLOCKWISE_90,Rotation.NONE})
              for(boolean flip:new boolean[]{true,false})build(turn,flip);
          } else build(Rotation.NONE,false);
          prepareQuests();
          var mapping=com.gregtechceu.gtceu.api.pattern.MultiblockWorldSavedData.getOrCreate(world);
          for(var ctrl:machines){mapping.addMapping(ctrl.getMultiblockState());mapping.removeAsyncLogic(ctrl);}
          ok(host.getParts().size()==4,"4 bound host ports="+host.getParts().size());
        });step();return;
      }
      if(stage==3){
        if(age<50)return;
        var client=MetaMachine.getMachine(mc.level,O);
        if(!(client instanceof ForgeOfTheAntichrist obj)||!obj.isFormed()||ThronePlan.mask(ThroneHooks.state(obj).frame(mc.level.getGameTime()).seats())!=65535){
          if(age%200==0)System.out.println("FA1 waiting for client assembly "+client+" shells="+DraconicVolumes.of(mc.level).thrones().length);return;}
        mark("S2C live 16-seat frame, assembled client, shells="+DraconicVolumes.of(mc.level).thrones().length);
        if(ROLE.equals("host")){server(mc,ThroneClientChecks::openGuest);stage=20;age=0;return;}
        server(mc,()->{player.connection.teleport(.5,140,-110,0,0);});step();return;
      }
      if(stage==4){
        if(age<115)return; shot(mc,"01-formed");
        server(mc,ThroneClientChecks::supply);step();return;
      }
      if(stage==5){
        if(!done)return;
        if(age<85)return; shot(mc,"02-work");
        server(mc,()->{player.connection.teleport(.5,72,20,180,0);testRitual();});step();return;
      }
      if(stage==6){
        if(age<125)return;
        server(mc,ThroneClientChecks::verifyQuest);step();return;
      }
      if(stage==7){
        if(age<30)return;
        var cf=ClientQuestFile.INSTANCE;
        ok(cf!=null&&cf.selfTeamData!=null,"client team");
        for(int i=0;i<4;i++){
          var t=cf.getTask(Q0+i*STEP);
          ok(t!=null,"client quest "+i);ok(cf.selfTeamData.getProgress(t)>0,"client progress "+i);
        }
        mark("client FTB four synchronized event tasks");
        shot(mc,"02-ritual-site");
        pending=mc.reloadResourcePacks();step();return;
      }
      if(stage==8){
        if(age<60)return;ok(ready(),"GLSL reload");
        mark("resource-pack reload shaders/meshes ready");
        shot(mc,"03-after-reload");ok(unmet.isEmpty(),unmet);write("PASS");stage=-1;mc.stop();
      }
    }catch(Throwable t){
      error=t;t.printStackTrace();
      try{write("FAIL");}catch(Exception ignored){}
      stage=-1;mc.stop();
    }
  }
  static ResourceLocation id(String name){return new ResourceLocation("gtladditions",name);}
  static MultiblockMachineDefinition def(int i){return (MultiblockMachineDefinition)GTRegistries.MACHINES.get(id(ThronePlan.TYPES.get(i)));}
  static void init() throws Exception{
    world.setDayTime(5000);world.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false,world.getServer());
    player.getAbilities().flying=true;player.onUpdateAbilities();player.connection.teleport(.5,80,-8,0,0);
    JsonObject all;
    try(var reader=new InputStreamReader(StructureData.class.getResourceAsStream(BASE+"upgrades_20261102.json"),StandardCharsets.UTF_8)){
       all=JsonParser.parseReader(reader).getAsJsonObject();
    }
    sets=new ArrayList<>();
    for(int i=0;i<6;i++){
      final int k=i;String name=ThronePlan.TYPES.get(k);
      var binds=all.getAsJsonObject(name).getAsJsonObject("bindings");
      var map=new HashMap<Character,BlockState>();
      for(var e:binds.entrySet()){
        char h=e.getKey().charAt(0);if(h==' '||h=='@')continue;
        var v=e.getValue().getAsJsonObject();
        String block=h=='J'?"gtladditions:god_forge_trim_casing":v.get(h=='#'?"fallback":"block").getAsString();
        var state=ForgeRegistries.BLOCKS.getValue(new ResourceLocation(block)).defaultBlockState();
        ok(!state.isAir(),"missing "+block);map.put(h,state);
      }
      var cells=new ArrayList<Cell>();
      int[] depth={k==0?172:14};
      try(var input=StructureData.class.getResourceAsStream(BASE+name+".pattern.gz")){
        StructureData.read(input).forEachAisle(rows->{
          for(int y=0;y<rows.length;y++)for(int x=0;x<rows[y].length();x++){
            char h=rows[y].charAt(x);if(h==' '||h=='@')continue;
            cells.add(new Cell(new BlockPos((k==0?120:7)-x,y-(k==0?1:0),depth[0]),map.get(h),h));
          }
          depth[0]--;
        });
      }
      ok(cells.size()==INVENTORY[k]-1,"size "+name);sets.add(cells);
      var shape=def(k).getMatchingShapes().getFirst().getBlocks();
      ok(shape.length==(k==0?241:15)&&shape[0].length==(k==0?181:17)&&shape[0][0].length==(k==0?173:15),"JEI "+name);
    }
    mark("all six JEI shapes and packaged geometry inventories");
  }
  static BlockPos orient(BlockPos d,Rotation r,boolean flip){return (flip?new BlockPos(-d.getX(),d.getY(),d.getZ()):d).rotate(r);}
  static void build(Rotation turn,boolean flip)throws Exception{
    long start=System.nanoTime();var front=turn.rotate(Direction.NORTH);
    var registry=com.gregtechceu.gtceu.api.pattern.MultiblockWorldSavedData.getOrCreate(world);
    if(host!=null){
      for(var m:machines)if(m!=null){
        var lock=m.getPatternLock();
        ok(lock.tryLock(5,TimeUnit.SECONDS),"timeout clearing "+m.getPos());
        try{
          if(m.isFormed())m.onStructureInvalid();
          registry.removeAsyncLogic(m);
          world.setBlock(m.getPos(),Blocks.AIR.defaultBlockState(),18);
        }finally{lock.unlock();}
      }
      for(var p:placed)world.setBlock(p,Blocks.AIR.defaultBlockState(),18);
      placed.clear();
    }
    var seatPos=new BlockPos[17];seatPos[0]=O;
    for(int i=1;i<=16;i++){
      var s=ThronePlan.seat(i-1);seatPos[i]=O.offset(orient(new BlockPos(-s.x(),s.y(),-s.z()),turn,flip));
    }
    var forced=new HashSet<ChunkPos>();
    for(int x=-128;x<=128;x+=16)for(int z=0;z<=176;z+=16){
      var cp=new ChunkPos(O.offset(orient(new BlockPos(x,0,z),turn,flip)));if(forced.add(cp))world.setChunkForced(cp.x,cp.z,true);
    }
    for(int i=0;i<=16;i++) {
      int k=i==0?0:ThronePlan.example(i-1);var base=seatPos[i];
      int ports=0;
      for(var cell:sets.get(k)){
        var pos=base.offset(orient(cell.d,turn,flip));
        if(cell.symbol=='J')continue;
        if(i==0 && cell.symbol=='#' && ports<4){
          switch(ports++){
            case 0 -> input=(ItemBusPartMachine)port(pos,GTMachines.ITEM_IMPORT_BUS,front);
            case 1 -> output=(ItemBusPartMachine)port(pos,GTMachines.ITEM_EXPORT_BUS,front);
            case 2 -> fin=(FluidHatchPartMachine)port(pos,GTLMachines.HUGE_FLUID_IMPORT_HATCH,front);
            case 3 -> fout=(FluidHatchPartMachine)port(pos,GTLMachines.HUGE_FLUID_EXPORT_HATCH,front);
          }
          placed.add(pos);continue;
        }
        world.setBlock(pos,cell.state,18);placed.add(pos);
      }
    }
    // Do not expose a controller to GTCEu's async matcher while another controller is being rotated.
    for(int i=16;i>=0;i--){
      int k=i==0?0:ThronePlan.example(i-1);var base=seatPos[i];
      world.setBlockAndUpdate(base,def(k).defaultBlockState());
      var m=(MultiblockControllerMachine)MetaMachine.getMachine(world,base);
      ok(m!=null,"controller "+base);machines[i]=m;
      var lock=m.getPatternLock();
      ok(lock.tryLock(5,TimeUnit.SECONDS),"timeout setting "+base);
      try{
        registry.removeAsyncLogic(m);
        if(m.isFormed())m.onStructureInvalid();
        if(m.getFrontFacing()!=front)m.setFrontFacing(front);
        m.setFlipped(flip);
        if(m instanceof ForgeOfTheAntichrist forge){
          host=forge;forge.onMachinePlaced(player,def(k).asStack());
        }
        var mb=m.getMultiblockState();boolean match=m.getPattern().checkPatternAt(mb,m.getPos(),front,m.getUpwardsFacing(),flip,false);
        if(!match){var e=mb.error;throw new AssertionError("pattern "+m.getDefinition().getId()+" #"+i+" "+(e==null?"?":e.getErrorInfo().getString()+" "+e.getPos()));}
        m.onStructureFormed();m.setFlipped(flip);ok(m.isFormed(),"not formed "+i);
        registry.removeAsyncLogic(m);
      } finally{lock.unlock();}
    }
    ok(host.getModulesForRendering().size()==16,"JEI seats");ok(host.getUuid().equals(player.getUUID()),"wireless owner");
    ok(host.getModuleSet().size()==16,"connected "+host.getModuleSet().size()+" candidates "+host.getModuleScanPositions().length);
    for(int i=1;i<=16;i++){
      var mod=(ForgeOfTheAntichristModuleBase)machines[i];ok(mod.getHost()==host&&O.equals(mod.getHostPosition())&&Arrays.asList(mod.getHostScanPositions()).contains(O),"reverse "+i);
      ok(ThroneHooks.placement(mod,ThronePlan.MODULE).origin().equals(mod.getPos().above(7).relative(front.getOpposite(),7)),"module center");
    }
    var vol=DraconicVolumes.of(world);vol.update();
    var p=ThroneHooks.placement(host,ThronePlan.STAR);ok(p.origin().equals(O.above(81).relative(front.getOpposite(),108)),"host center");
    var shell=Arrays.stream(vol.thrones()).filter(t->t.machine==host&&t.layout()!=null).findFirst().orElseThrow(()->new AssertionError("tracked FA-1 "+vol.thrones().length));
    int solid=0;outer:for(int x=-110;x<=110;x++)for(int y=-60;y<=80;y++)for(int z=-42;z<65;z++){
      if(shell.rig.stationary.mask(x,y,z)==0)continue;BlockPos hit=BlockPos.of(p.pos(x,y,z));
      if(world.isEmptyBlock(hit)&&!world.noCollision(new AABB(hit).deflate(.02))){if(++solid>=3)break outer;}
    }
    ok(solid>=3,"air shell collision "+solid);
    mark("physical "+front+" flip="+flip+" 17 formed 16 mixed bidirectional links 3 air collisions "+(System.nanoTime()-start)/1000000+"ms");
  }
  static void prepareQuests(){
    var file=ServerQuestFile.INSTANCE;var team=file.getOrCreateTeamData(player);
    ok(file.getQuest(0x743D7460FEE6E666L)!=null,"prerequisite");
    team.setCompleted(0x743D7460FEE6E666L,new Date());
    for(int i=0;i<4;i++)ok(file.getTask(Q0+i*STEP)!=null,"task "+i);
    mark("server FTB 4 advancement tasks, only old prerequisite seeded in fresh team");
  }
  static void verifyQuest(){
    var file=ServerQuestFile.INSTANCE;var team=file.getOrCreateTeamData(player);
    for(int i=0;i<4;i++){
      var k=ThronePlan.EVENTS.get(i);var adv=world.getServer().getAdvancements().getAdvancement(new ResourceLocation("gtl_enhancedcore","forge/"+k));
      ok(adv!=null&&player.getAdvancements().getOrStartProgress(adv).isDone(),"event "+k);
      var t=file.getTask(Q0+i*STEP);ok(team.getProgress(t)>0,"team progress "+k);
    }
    mark("server FTB progress, four earned advancements");
  }
  static void supply()throws Exception{
    RecipeLogic l=host.getRecipeLogic();
    var types=host.getRecipeTypes();
    for(var type:types){
      var rs=world.getRecipeManager().getAllRecipesFor(type);
      if(!rs.isEmpty())System.out.println("FA1 native recipe type "+type.registryName+" populated="+rs.size()+" min="+rs.stream().mapToInt(r->r.duration).min().orElse(0));
    }
    ok(host.hasProxies(),"host hatch proxies");
    var owner=player.getUUID();
    WirelessEnergyManager.setUserEU(owner,BigInteger.ZERO);
    var inv=input.getInventory();
    inv.setStackInSlot(0,new ItemStack(ForgeRegistries.ITEMS.getValue(new ResourceLocation("gtceu:cosmicneutronium_rod")),12));
    inv.setStackInSlot(1,new ItemStack(ForgeRegistries.ITEMS.getValue(new ResourceLocation("gtceu:celestialtungsten_rod")),24));
    var fluid=ForgeRegistries.FLUIDS.getValue(new ResourceLocation("gtceu:exciteddtec"));
    ok(fluid!=null&&fin.tank.fill(FluidStack.create(fluid,1000),false)==1000,"native fluid input");
    System.out.println("FA1 native hatches "+host.getParts().size()+" fluid="+fin.tank.getFluidInTank(0)+" proxies="+host.hasProxies());
    diagnose();
    paid=true;
  }
  static void diagnose(){
    RecipeLogic l=host.getRecipeLogic();
    for(var r:world.getRecipeManager().getAllRecipesFor(host.getRecipeTypes()[0])){
      if(!r.id.toString().contains("hypercube")&&r.duration!=2400&&r.duration!=1)continue;
      System.out.println("FA1 native "+r.id+" d="+r.duration+" input="+RecipeRunnerHelper.matchRecipeInput(host,r)
        +" output="+RecipeRunnerHelper.matchRecipeOutput(host,r)+" conditions="+r.checkConditions(l).isSuccess()+" inputData="+r.inputs+" data="+r.data);
    }
  }
  private void observe(TickEvent.LevelTickEvent e){
    if(!paid||done||e.phase!=TickEvent.Phase.END||world!=e.level)return;
    try{
      var id=player.getUUID();RecipeLogic l=host.getRecipeLogic();nativeTicks++;
      if(nativeTicks==15){
        ok(!l.isWorking()&&host.getRunningSecs()==0,"unpaid run");
        WirelessEnergyManager.setUserEU(id,ENERGY);
        ok(host.getWirelessNetworkEnergyHandler().isOnline(),"wireless network offline");
        l.updateTickSubscription();
        mark("empty wireless map blocked work for 14 game ticks; original owner recharged");
        diagnose();
      }
      if(l.isWorking()&&!seen){
        seen=true;observedDuration=l.getDuration();
        System.out.println("FA1 native started "+(l.getLastRecipe()==null?"?":l.getLastRecipe().id)+" d="+observedDuration+" tick="+nativeTicks);
      }
      if(nativeTicks==65&&!seen){
        diagnose();System.out.println("FA1 native automatic not seen; asking ADD for lookup at real tick 65");
        l.findAndHandleRecipe();
      }
      if(nativeTicks%50==0)System.out.println("FA1 native t="+nativeTicks+" status="+l.getStatus()+" d="+l.getDuration()+" p="+l.getProgress()+" runningSecs="+host.getRunningSecs()+" EU="+WirelessEnergyManager.getUserEU(id)+" rf="+input.getInventory().getStackInSlot(0)+" tank="+fin.tank.getFluidInTank(0));
      var actual=output.getInventory().getStackInSlot(0);
      if(!actual.isEmpty()){
        var eu=ENERGY.subtract(WirelessEnergyManager.getUserEU(id));
        ok(actual.is(ForgeRegistries.ITEMS.getValue(new ResourceLocation("kubejs:hypercube")))&&actual.getCount()==1,"native output "+actual);
        ok(eu.signum()>0&&host.getRunningSecs()>0,"real wireless consumption + onWorking");
        ok(input.getInventory().getStackInSlot(0).isEmpty()&&input.getInventory().getStackInSlot(1).isEmpty()&&fin.tank.getFluidInTank(0).isEmpty(),"native input debited");
        mark("native hypercube through 4 real hatches: 12 + 24 rods and 1000 mB, 1 output, "+observedDuration+" recipe ticks, wireless debit "+eu);
        done=true;
      } else if(!seen&&nativeTicks>130 || nativeTicks>2660){
        throw new AssertionError("native output missing at "+nativeTicks+" ticks");
      }
    }catch(Throwable t){t.printStackTrace();unmet+=" native="+t;done=true;}
  }
  static CompoundTag saved(){
    var tag=new CompoundTag();host.getStarRitual().saveCustomPersistedData(tag,false);return tag;
  }
  static void tick(ThroneState s,long t)throws Exception{
    var m=ThroneState.class.getDeclaredMethod("serverTick",MultiblockControllerMachine.class,int.class,long.class);
    m.setAccessible(true);m.invoke(s,host,0,t);
  }
  static List<ItemEntity> results(){
     var item=ForgeRegistries.ITEMS.getValue(new ResourceLocation(ThronePlan.REWARD));
     return world.getEntitiesOfClass(ItemEntity.class,new AABB(O.offset(0,5,25)).inflate(2),d->d.isAlive()&&d.getItem().is(item));
  }
  static void testRitual()throws Exception{
    // Control upstream array/boost inputs in the disposable integrated server; use the real original gate.
    var r=MultiBlockMachine.INSTANCE;
    var ra=O.offset(15,0,-9);var be=O.offset(20,0,-9);
    world.setBlockAndUpdate(ra,r.getRECURSIVE_REVERSE_ARRAY().defaultBlockState());
    world.setBlockAndUpdate(be,r.getSUPRATEMPORAL_BOOSTING_ENGINE().defaultBlockState());
    var array=(RecursiveReverseArray)MetaMachine.getMachine(world,ra);
    var engine=(SupratemporalBoostingEngine)MetaMachine.getMachine(world,be);
    field(MultiblockControllerMachine.class,array,"isFormed",true);
    field(MultiblockControllerMachine.class,engine,"isFormed",true);
    field(RecursiveReverseArray.class,array,"enabled",true);
    field(SupratemporalBoostingEngine.class,engine,"temperature",95000);
    field(SupratemporalBoostingEngine.class,engine,"overheated",false);
    field(RecipeLogic.class,engine.getRecipeLogic(),"status",RecipeLogic.Status.WORKING);
    engine.setHost(array);array.getModuleSet().add(engine);array.updateBoundSource(host);
    host.setBoundTarget(array);
    field(ForgeOfTheAntichrist.class,host,"stasisAnchoredActive",true);
    field(ForgeOfTheAntichrist.class,host,"runningSecs",14399L);
    ok(!host.canStarRitualStart(),"early 14399"); var s=ThroneHooks.state(host);
    long base=world.getGameTime()/20*20;
    tick(s,base);ok(!s.frame(base).full(),"preheat");
    field(ForgeOfTheAntichrist.class,host,"runningSecs",14400L);
    field(SupratemporalBoostingEngine.class,engine,"temperature",92999);
    ok(!host.canStarRitualStart(),"below 93000");
    field(SupratemporalBoostingEngine.class,engine,"temperature",95000);
    ok(host.canStarRitualStart(),"actual upstream gate");
    field(ForgeOfTheAntichrist.class,host,"stasisAnchoredActive",false);ok(!host.canStarRitualStart(),"no stasis");
    field(ForgeOfTheAntichrist.class,host,"stasisAnchoredActive",true);
    mark("fixture boundary 14399/14400 s, 92999/95000 K, stasis and native array gate");
    ServerPlayer second=guest!=null?guest:FakePlayerFactory.get(world,new GameProfile(UUID.randomUUID(),"FA1Second"));
    ItemEntity[] offerings=new ItemEntity[5];
    for(int i=0;i<5;i++){
      var source=(i%2==0?player:second);var d=ThronePlan.altar(i%4);
      var pos=O.offset(-d.x(),d.y(),-d.z());
      var stack=new ItemStack(ForgeRegistries.ITEMS.getValue(new ResourceLocation(ThronePlan.OFFERS.get(i%4))));
      int slot=25+i;
      ok(source.getInventory().getItem(slot).isEmpty(),"fresh offering slot");
      source.getInventory().setItem(slot,stack);
      var item=source.drop(source.getInventory().removeItem(slot,1),false,true);
      ok(item!=null&&source.getInventory().getItem(slot).isEmpty(),"offer drop "+i);
      item.setPos(Vec3.atCenterOf(pos));item.setDeltaMovement(Vec3.ZERO);offerings[i]=item;
    }
    tick(s,base+20);
    var tag=saved();var n=tag.getCompound(TAG);
    ok(n.getInt("Seals")==15&&n.getInt("Tick")==0&&n.hasUUID("Rite"),"save seals "+tag);
    ok(Arrays.stream(offerings).filter(ItemEntity::isAlive).count()==1,"one duplicate remains");
    var uuid=n.getUUID("Rite");ok(s.frame(base+20).full(),"full flip");
    var drop=new CompoundTag();host.getStarRitual().saveCustomPersistedData(drop,true);
    ok(!drop.contains(TAG),"no duplication by block drop");
    for(int i=1;i<=139;i++){
      if(i==17){
        field(SupratemporalBoostingEngine.class,engine,"temperature",97001);
        tick(s,base+20+i);ok(saved().getCompound(TAG).getInt("Tick")==16,"pause");
        field(SupratemporalBoostingEngine.class,engine,"temperature",95000);
      }
      tick(s,base+20+i);
      if(i==53){var x=saved();host.getStarRitual().loadCustomPersistedData(x);ok(saved().equals(x),"real trait roundtrip");}
    }
    ok(results().isEmpty(),"no early chest");var pre=saved();
    var center=O.offset(0,5,25);
    var old=world.getBlockState(center);ok(old.isAir(),"clear output "+old);
    world.setBlock(center,Blocks.STONE.defaultBlockState(),18);tick(s,base+160);
    ok(results().isEmpty()&&saved().getCompound(TAG).getInt("Tick")==139,"blocked output pending");
    world.setBlock(center,old,18);tick(s,base+161);
    ok(results().size()==1&&results().getFirst().getUUID().equals(uuid),"mint once");
    host.getStarRitual().loadCustomPersistedData(pre);tick(s,base+162);
    ok(results().size()==1&&saved().getCompound(TAG).getInt("Tick")==140,"replay same UUID");
    for(int i=1;i<=102;i++)tick(s,base+162+i);
    ok(results().size()==1&&!saved().contains(TAG),"cooldown");
    mark((guest==null?"local + Forge FakePlayer":"two connected Forge players")+": same-tick inventory drops, 4 seals + duplicate, pause, blocked spawn retry, NBT replay, 1 chest, cooldown");
    field(ForgeOfTheAntichrist.class,host,"stasisAnchoredActive",false);
    host.setBoundTarget(null);array.getModuleSet().clear();engine.setHost(null);
    field(MultiblockControllerMachine.class,array,"isFormed",false);
    field(MultiblockControllerMachine.class,engine,"isFormed",false);
    world.removeBlock(ra,false);world.removeBlock(be,false);
  }
}
