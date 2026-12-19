package com.gtl.enhancedcore.audit;

import com.google.gson.GsonBuilder;
import com.gregtechceu.gtceu.api.machine.MachineDefinition;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.MultiblockMachineDefinition;
import com.gregtechceu.gtceu.api.registry.GTRegistries;
import com.gregtechceu.gtceu.common.data.GTMachines;
import com.gregtechceu.gtceu.common.item.IntCircuitBehaviour;
import com.gregtechceu.gtceu.common.machine.multiblock.part.ItemBusPartMachine;
import com.gregtechceu.gtceu.integration.jei.multipage.MultiblockInfoCategory;
import com.gtl.enhancedcore.client.config.GalaxyEffectSettings;
import com.gtl.enhancedcore.client.preview.FormedMachinePreview;
import com.gtl.enhancedcore.client.preview.LazyMultiblockPreviewWidget;
import com.gtl.enhancedcore.client.preview.PreviewPageAccess;
import com.gtl.enhancedcore.client.renderer.GateRenderer;
import com.gtl.enhancedcore.common.structure.DraconicVolumes;
import com.gtl.enhancedcore.common.structure.GateShell;
import com.gtl.enhancedcore.common.structure.StructureData;
import com.gtl.enhancedcore.mixin.gtceu.BlockPatternAccessor;
import com.lowdragmc.lowdraglib.jei.ModularWrapper;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;
import org.gtlcore.gtlcore.api.gui.PatternPreviewWidget;
import org.gtlcore.gtlcore.api.pattern.AdvancedBlockPattern;
import org.gtlcore.gtlcore.common.data.GTLMachines;
import org.gtlcore.gtlcore.common.item.UltimateTerminalBehavior;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import com.gregtechceu.gtceu.common.machine.multiblock.part.EnergyHatchPartMachine;
import com.gtl.enhancedcore.common.structure.GateFrame;
import com.gtl.enhancedcore.common.structure.GateRig;
import com.gtladd.gtladditions.common.machine.multiblock.controller.mutable.DoorOfCreate;
import com.gtladd.gtladditions.common.items.GTLAddItems;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import org.gtlcore.gtlcore.utils.MachineUtil;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

/** Only packaged in the disposable muted Forge test profile. Never opens a saved world. */
@Mod("enhancedcore_audit")
public final class GateClientChecks {
private static final BlockPos CENTER = new BlockPos(0,165,0), CONTROL=CENTER.below(87), PIT=CONTROL.below(13);
    private static final String WORLD = "dc1-disposable", ROLE = System.getProperty("gtl.dc1.role","single");
    private static final long EU=8053063680L;
    private final Map<String,Object> results=Collections.synchronizedMap(new LinkedHashMap<>());
    private final List<BlockPos> ports=new ArrayList<>();
    private final long[] intervals=new long[720];
    private int stage,age,samples;
    private long previous,start;
    private CompletableFuture<Void> pending;
    private Path dir;
    private Object oldModel;
    private PatternPreviewWidget preview;
    private LazyMultiblockPreviewWidget lazy;
    private volatile String serverFailure;
    private volatile int action;
    private int phaseAge,cycles,lastProg;
    private long acceptedEU,priorEu,paidEU,paidTicks;
    private boolean paidOnce;
    private int fullTicks;
    private GateFrame previousFrame;
    private final List<String> trace=new ArrayList<>();
    private DoorOfCreate controller;
    private EnergyHatchPartMachine energy;
    private ItemBusPartMachine input;
    private ServerLevel world;
    private ServerPlayer player;
    private BlockPos probe,energyPos,inputPos,breakAt;
    private BlockState repair;
    private UUID owner;
    private int anchorTicks;
    private boolean sawOpen;
    private int observedPeak;
    private BlockPos at(int x,int y,int z) {
        return BlockPos.of(GateShell.placement(controller).pos(x,y,z));
    }
    private GateShell shell() {
        for (var v:DraconicVolumes.of(world).gates()) if (v.machine==controller) return v;
        throw new AssertionError("No DC-1 server shell");
    }
    public GateClientChecks() {
        MinecraftForge.EVENT_BUS.addListener(this::tick);
        MinecraftForge.EVENT_BUS.addListener(this::render);
        MinecraftForge.EVENT_BUS.addListener(this::serverTick);
    }

    private void mark(String label, Object value) {
        results.put(label, value);
        System.out.println("[DC1] " + label + " = " + value);
    }

    private static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }

    private void finish(Minecraft mc, String status) {
        stage = -1;
        mark("status", status);
        try { Files.writeString(dir.resolve("dc1.json"), new GsonBuilder().setPrettyPrinting().create().toJson(results)); }
        catch (Exception e) { e.printStackTrace(); }
        try { Files.write(dir.resolve("client_gate.tsv"),clientSamples);
            if (!serverSamples.isEmpty()) Files.write(dir.resolve("server_gate.tsv"),serverSamples); } catch(Exception ex){ ex.printStackTrace(); }
        mc.stop();
    }

    private void next() { ++stage; age=0; previous=0; samples=0; System.out.println("[DC1] stage " + stage); }
    private void server(Minecraft mc, Consumer<ServerPlayer> job) {
        var server=mc.getSingleplayerServer(); var id=mc.player.getUUID();
        pending=CompletableFuture.runAsync(() -> job.accept(server.getPlayerList().getPlayer(id)),server);
    }
    private static Object rendererField(String name) throws Exception {
        var field=GateRenderer.class.getDeclaredField(name); field.setAccessible(true); return field.get(null);
    }
    private void shot(Minecraft mc,String name) throws Exception {
        try (var image=Screenshot.takeScreenshot(mc.getMainRenderTarget())) {image.writeToFile(dir.resolve(name+".png"));}
        System.out.println("[DC1] screenshot "+name+" camera="+mc.gameRenderer.getMainCamera().getPosition());
    }
    private void render(TickEvent.RenderTickEvent e) {
        if(e.phase!=TickEvent.Phase.END || stage<2 || samples>=intervals.length || age<30 || pending!=null) return;
        long now=System.nanoTime();
        if(previous!=0) intervals[samples++]=now-previous;
        previous=now;
    }
    private void stats(String label) {
        if(samples<1) return;
        var a=Arrays.copyOf(intervals,samples); Arrays.sort(a);
        mark(label, Map.of("samples",samples,"medianMs",a[samples/2]/1e6,"p95Ms",a[(int)(.95*(samples-1))]/1e6));
    }
    private void openJei() {
        var runtime=PreviewJeiAudit.runtime;
        var manager=runtime.getRecipeManager();
        var def=(MultiblockMachineDefinition)GTRegistries.MACHINES.get(GateShell.ID);
        var wrapper=manager.createRecipeLookup(MultiblockInfoCategory.RECIPE_TYPE).get()
                .filter(recipe->recipe.definition==def).findFirst().orElseThrow();
        var widget=((ModularWrapper<?>)wrapper).getWidget();
        if(widget instanceof LazyMultiblockPreviewWidget w)lazy=w;
        else preview=(PatternPreviewWidget)widget;
        runtime.getRecipesGui().showRecipes(manager.getRecipeCategory(MultiblockInfoCategory.RECIPE_TYPE),List.of(wrapper),List.of());
    }
    private static MachineDefinition highest(MachineDefinition[] defs) {
        for(int i=defs.length-1;i>=0;i--)if(defs[i]!=null)return defs[i];
        throw new AssertionError("Missing tiered part");
    }
    private static MetaMachine part(Level level,BlockPos pos,MachineDefinition def) {
        level.setBlockAndUpdate(pos,def.defaultBlockState());
        var part=MetaMachine.getMachine(level,pos);
        part.setFrontFacing(Direction.UP);
        return part;
    }
    private void textures() throws Exception {
        Object model=rendererField("model");
        var field=model.getClass().getDeclaredField("textures");field.setAccessible(true);
        int[] ids=(int[])field.get(model);
        int target=org.lwjgl.opengl.GL11.GL_TEXTURE_2D;
        int prev=org.lwjgl.opengl.GL11.glGetInteger(org.lwjgl.opengl.GL11.GL_TEXTURE_BINDING_2D);
        try {
            for (int i=0;i<ids.length;i++){
                check(ids[i]!=0,"Missing texture "+i);
                org.lwjgl.opengl.GL11.glBindTexture(target,ids[i]);
                int w=org.lwjgl.opengl.GL11.glGetTexLevelParameteri(target,0,org.lwjgl.opengl.GL11.GL_TEXTURE_WIDTH);
                int h=org.lwjgl.opengl.GL11.glGetTexLevelParameteri(target,0,org.lwjgl.opengl.GL11.GL_TEXTURE_HEIGHT);
                check(w==(i==0?3072:i==1?2560:2048)&&h==(i==0?2048:i==1?4096:2048),"DC-1 texture dimensions "+i);
                if(i!=0)check(org.lwjgl.opengl.GL11.glGetTexLevelParameteri(target,i==1?12:11,org.lwjgl.opengl.GL11.GL_TEXTURE_WIDTH)==1,"Missing mip chain "+i);
            }
        }finally{org.lwjgl.opengl.GL11.glBindTexture(target,prev);}
        mark("textureDimensionsAndMips",true);
    }
private void build(ServerPlayer user) {
        player=user; owner=player.getUUID(); world=player.serverLevel();
        world.setDayTime(6000);
        world.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false,world.getServer());
        player.getAbilities().flying=true; player.onUpdateAbilities();
        player.connection.teleport(.5,170,-230,0,2);
        var def=(MultiblockMachineDefinition)GTRegistries.MACHINES.get(GateShell.ID);
        world.setBlockAndUpdate(CONTROL,def.defaultBlockState());
        controller=(DoorOfCreate)MetaMachine.getMachine(world,CONTROL);

        mark("fixedController",world.getBlockState(CONTROL)+" front="+controller.getFrontFacing()+" up="+controller.getUpwardsFacing());
        mark("basis",GateShell.placement(controller).toString());
        check(GateShell.placement(controller).origin().equals(CENTER),"native placement center");
        var lock=controller.getPatternLock(); lock.lock();
        try {
            for (int x=-9;x<=8;x++) for (int z=-5;z<=4;z++) world.setChunkForced(x,z,true);
            long t=System.nanoTime();
            var shape=def.getMatchingShapes().getFirst().getBlocks();
            mark("previewDimensions",List.of(shape.length,shape[0].length,shape[0][0].length));
            check(shape.length*shape[0].length*shape[0][0].length==9959325,"preview volume");
            mark("shapeMs",(System.nanoTime()-t)/1e6);
            t=System.nanoTime();
            AdvancedBlockPattern.getAdvancedBlockPattern(controller.getPattern()).autoBuild(player,controller.getMultiblockState(),
                    new UltimateTerminalBehavior.AutoBuildSetting());
            mark("autoBuildMs",(System.nanoTime()-t)/1e6);
            int[] z={72},cells={0},opv={0};
            var p=GateShell.placement(controller);
            var fallback=ForgeRegistries.BLOCKS.getValue(new ResourceLocation("gtceu:opv_machine_casing")).defaultBlockState();
            try (var stream=StructureData.class.getResourceAsStream("/data/gtl_enhancedcore/structures/gtl/door_of_create.pattern.gz")) {
                StructureData.read(stream).forEachAisle(rows->{
                    for (int y=0;y<241;y++) for(int x=0;x<285;x++) {
                        char c=rows[y].charAt(x); if (c==' ') continue;
                        BlockPos pos=BlockPos.of(p.pos(142-x,y-120,z[0]));
                        if (c=='#') ports.add(pos);
                        if (c=='K' && networkCells.size()<5000) networkCells.add(pos);
                        if (c=='@') check(pos.equals(CONTROL),"control");
                        if (c=='U' && world.getBlockState(pos).is(fallback.getBlock())) opv[0]++;
                        if (c!='#' && c!='@' && pos.distSqr(CONTROL)<100) {
                            breakAt=pos; repair=world.getBlockState(pos);
                        }
                        if (world.isEmptyBlock(pos)) throw new AssertionError("Missing automatic build "+pos+" "+c);
                        cells[0]++;
                    }
                    z[0]--;
                });
            } catch(java.io.IOException e) {throw new IllegalStateException(e);}
            mark("autoBuiltOccupied",cells[0]);mark("candidatePorts",ports.size());mark("fixedOpV",opv[0]);
            check(cells[0]==277385 && ports.size()==8 && opv[0]==2288,"occupied, OPV or port count");
            for (var pos:ports) {
                world.setBlockAndUpdate(pos,fallback);
                for (int dy=1;dy<=13;dy++) check(world.isEmptyBlock(pos.above(dy)),"hatch clearance");
            }
            energyPos=at(12,-87,0); inputPos=at(-3,-87,0);
            var extra=at(8,-87,0);
            check(ports.containsAll(List.of(energyPos,inputPos,extra)),"control deck");
            mark("topFaces",List.of(energyPos.toShortString(),inputPos.toShortString()));
            var energyDef=highest(GTMachines.ENERGY_INPUT_HATCH_16A);
            mark("selectedHatch",energyDef.getId().toString());
            input=(ItemBusPartMachine)part(world,inputPos,highest(GTMachines.ITEM_IMPORT_BUS));
            energy=(EnergyHatchPartMachine)part(world,energyPos,energyDef);
            check(input.getFrontFacing()==Direction.UP && energy.getFrontFacing()==Direction.UP,"upward hatches");
            part(world,extra,energyDef);
            if (controller.isFormed()) controller.onStructureInvalid();
            check(!controller.checkPattern(),"duplicate energy accepted");
            mark("rejectedSecondEnergy",true);
            part(world,extra,highest(GTMachines.ITEM_IMPORT_BUS));
            check(controller.checkPattern(),"preview count treated as item input cap");
            mark("acceptedTwoItemImports",true);
            world.setBlockAndUpdate(extra,fallback);
            t=System.nanoTime();
            if (!controller.checkPattern()) {
                var e=controller.getMultiblockState().error;
                throw new AssertionError("valid DC-1: "+e.getErrorInfo().getString()+" "+e.getPos());
            }
            mark("nativePatternMs",(System.nanoTime()-t)/1e6);
            controller.setFlipped(controller.getMultiblockState().isNeededFlip());
            controller.onStructureFormed();
            var saved=com.gregtechceu.gtceu.api.pattern.MultiblockWorldSavedData.getOrCreate(world);
            saved.addMapping(controller.getMultiblockState()); saved.removeAsyncLogic(controller);
            var volumes=DraconicVolumes.of(world);volumes.update();
            check(controller.isFormed() && controller.getParts().size()==2,"main assembly");
            if (breakAt==null) {breakAt=extra;repair=fallback;}
            mark("rebuildTestAt",breakAt.toShortString());
            mark("nativeRecipes",world.getRecipeManager().getAllRecipesFor(controller.getRecipeType()).stream()
                    .map(q->q.id+" duration="+q.duration).toList());
            var e=energy.energyContainer;
            mark("supply",Map.of("V",e.getInputVoltage(),"A",e.getInputAmperage(),"capacity",e.getEnergyCapacity(),
                    "controllerMax",controller.getMaxVoltage(),"oc",controller.getOverclockVoltage()));
            check(e.getInputVoltage()*e.getInputAmperage()>=EU && e.inputsEnergy(Direction.UP),"insufficient throughput");
            probe=at(-8,-45,14);
            check(!world.noCollision(new AABB(probe).deflate(.02)),"closed seal absent");
            for (var pos:ports) {
                var state=world.getBlockState(pos);
                check(!volumes.hidden(pos.asLong(),state) && volumes.collision(pos,state)==null,"part covered");
                for(int i=1;i<=13;i++) free(volumes,pos.above(i));
            }
            for (int i=1;i<=13;i++) free(volumes,CONTROL.above(i));
            for (int x=-10;x<10;x++) for(int y=-10;y<10;y++) for(int dz=-10;dz<10;dz++) free(volumes,PIT.offset(x,y,dz));
            for (int x=-12;x<=12;x++) free(volumes,at(x,-81,-5));
            for (int dz=-73;dz<=-5;dz++) free(volumes,at(12,-81,dz));
            mark("clearPitAndWiring",true);
            if (ROLE.equals("host")) prepareNetwork();
            mark("controllerAndModel",CONTROL+" / "+CENTER+" pit="+PIT);
        } finally {lock.unlock();}
    }
    private void free(DraconicVolumes volumes,BlockPos p) {
        check(volumes.collision(p,world.getBlockState(p))==null,"air overlay at "+p);
        check(world.isEmptyBlock(p),"real block at "+p);
    }
private static final String STAR="gtceu:magnetohydrodynamicallyconstrainedstarmatter_block";
    private static final String MAG="gtceu:magmatter_ingot";
    private static ItemStack stack(String id,int n) {
        var item=ForgeRegistries.ITEMS.getValue(new ResourceLocation(id));
        check(item!=null && item!=net.minecraft.world.item.Items.AIR,"missing "+id);
        return new ItemStack(item,n);
    }
    private ItemEntity drop(int x,int z,ItemStack item) {
        var e=new ItemEntity(world,PIT.getX()+x+.5,PIT.getY()+.5,PIT.getZ()+z+.5,item);
        e.setDeltaMovement(Vec3.ZERO);e.setNoGravity(true);e.setNeverPickUp();
        check(world.addFreshEntity(e),"drop");return e;
    }
    private ItemEntity star,mag,shield,lowMag,lowShield,outside;
    private void populate() {
        player.connection.teleport(PIT.getX()+.5,PIT.getY(),PIT.getZ()+5.5,0,0);
        check(!MachineUtil.hasFullArmorSet(player),"fresh player equipped");
        star=drop(-6,0,stack(STAR,2)); mag=drop(-3,0,stack(MAG,64));
        shield=drop(0,0,GTLAddItems.INSTANCE.getSHIELDING_MACHINE_CASING().asStack(8));
        lowMag=drop(3,0,stack(MAG,63)); lowShield=drop(6,0,GTLAddItems.INSTANCE.getSHIELDING_MACHINE_CASING().asStack(7));
        outside=drop(0,12,stack(STAR,1));
    }
    private void armor() {
        String stem="kubejs:magnetohydrodynamicallyconstrainedstarmatter_";
        player.setItemSlot(EquipmentSlot.FEET,stack(stem+"boots",1));
        player.setItemSlot(EquipmentSlot.LEGS,stack(stem+"leggings",1));
        player.setItemSlot(EquipmentSlot.CHEST,stack(stem+"chestplate",1));
        player.setItemSlot(EquipmentSlot.HEAD,stack(stem+"helmet",1));
        check(MachineUtil.hasFullArmorSet(player),"full equipment");
        player.connection.teleport(PIT.getX()+.5,PIT.getY(),PIT.getZ()+5.5,0,0);
    }
    private void checkDrops() {
        var found=new TreeMap<String,Integer>();
        for (var e:world.getEntitiesOfClass(ItemEntity.class,new AABB(PIT).inflate(10))) {
            var s=e.getItem();
            found.merge(ForgeRegistries.ITEMS.getKey(s.getItem()).toString(),s.getCount(),Integer::sum);
        }
        mark("nativeOutputs",found);
        check(star.isRemoved() && mag.isRemoved() && shield.isRemoved(),"original input entities consumed");
        check(!lowMag.isRemoved() && !lowShield.isRemoved() && !outside.isRemoved(),"minimum stacks or AABB");
        String product=ForgeRegistries.ITEMS.getKey(GTLAddItems.INSTANCE.getSTELLAR_SHIELDING_CASING().get()).toString();
        check(found.getOrDefault("minecraft:command_block",0)==2 && found.getOrDefault("gtceu:magmatter_block",0)==1
                && found.getOrDefault(product,0)==1,"native outputs");
        check(player.serverLevel()==world,"unarmored teleported");
        mark("unarmoredStayed",true);
    }
    private void circuit(boolean on) {
        input.getCircuitInventory().setStackInSlot(0,on?IntCircuitBehaviour.stack(1):ItemStack.EMPTY);
    }
    private void begin(int id) {
        action=id; phaseAge=0; previousFrame=null; cycles=0; lastProg=-1; fullTicks=0;
        if (id==1 || id==4) circuit(true);
        if (id==1) {
            var e=energy.energyContainer;
            check(e.getEnergyStored()==0,"nonempty startup");
            priorEu=acceptedEU=paidEU=paidTicks=0;
            populate();
        }
    }
    private void inject() {
        var e=energy.energyContainer;
        long v=e.getInputVoltage(),n=e.getInputAmperage();
        long delivered=e.acceptEnergyFromNetwork(Direction.UP,v,n);
        acceptedEU+=delivered*v;
        priorEu=e.getEnergyStored();
        if (phaseAge==1) mark("firstPacket",List.of(v,n,delivered,priorEu));
        check(priorEu>0,"top energy input rejected network packet");
    }
    private void serverTick(TickEvent.LevelTickEvent event) {
        if (event.phase!=TickEvent.Phase.END || world==null || event.level!=world) return;
        if (ROLE.equals("host") && controller!=null && controller.isFormed() && stage>=3 && stage<8)
            sample(serverSamples,shell().frame(world.getGameTime()));
        if (action==0) return;
        try {
            phaseAge++;
            var logic=controller.getRecipeLogic();
            var f=shell().frame(world.getGameTime());
            int progress=logic.getProgress();
            if (progress>0 && (lastProg<=0 || progress<lastProg)) cycles++;
            lastProg=progress;
            if (f.charge()==450) fullTicks++;
            if (phaseAge<=100 && (action==2 || action==3))
                trace.add(action+":"+phaseAge+" gt="+world.getGameTime()+" p="+progress+" "+logic.getStatus()
                        +" frame="+f.charge()+" hold="+f.hold()+" eu="+energy.energyContainer.getEnergyStored());
            if (previousFrame!=null && f.time()==previousFrame.time()+1)
                check(Math.abs(f.charge()-previousFrame.charge())<=25,"discontinuous gate charge");
            previousFrame=f;
            if (phaseAge%100==0) System.out.println("[DC1] action="+action+" elapsed="+phaseAge+" progress="+progress+
                    " status="+logic.getStatus()+" eu="+energy.energyContainer.getEnergyStored()+" frame="+f+" cycles="+cycles);
            if (action==1) {
                check(progress==0 && !star.isRemoved() && f.charge()==0,"unpowered recipe advanced");
                if (phaseAge>=48) {mark("unpowered_ticks",phaseAge); begin(2); inject();}
                return;
            }
            if (action==2 || action==4 || action==5) {
                var e=energy.energyContainer;
                long cost=priorEu-e.getEnergyStored();
                if (cost>0) {paidEU+=cost;paidTicks++;}
                if (progress>0 && !paidOnce) {
                    paidOnce=true;mark("runningRecipe",logic.getLastRecipe().id.toString());
                    mark("runningDuration",logic.getDuration());
                    check(logic.getDuration()==20,"duration");
                    if (action==2) circuit(false);
                }
                if (action==2 && star.isRemoved() && !results.containsKey("nativeOutputs")) {
                    mark("triggerProgressAtEndTick",progress);
                    checkDrops();
                }
                if (action==2 && cycles>0 && progress==0 && !logic.isWorking()) {
                    mark("single",Map.of("paidEu",paidEU,"paidTicks",paidTicks,"acceptedEu",acceptedEU,"cycles",cycles,"charge",f.charge()));
                    check(cycles==1 && paidEU==EU*20L && paidTicks==20 && f.charge()==450 && star.isRemoved(),"single cost or activation");
                    check(world.noCollision(new AABB(probe).deflate(.02)),"server leaf still closed");
                    player.connection.teleport(.5,130,-140,0,6);
                    begin(3); return;
                }
                if (action==4 && cycles>=4 && fullTicks>=56 && !results.containsKey("continuous")) {
                    mark("continuous",Map.of("cycles",cycles,"fullTicks",fullTicks,"drive",f.charge()));
                    check(world.noCollision(new AABB(probe).deflate(.02)),"continuous passage");
                }
                if (action==5 && player.serverLevel()!=world) {
                    mark("armoredDestination",player.serverLevel().dimension().location()+" "+player.position());
                    check("kubejs:create".equals(player.serverLevel().dimension().location().toString()),"destination");
                    action=6;return;
                }
                inject();
            }
            if (action==3 && phaseAge>=82) {
                check(f.charge()==0 && f.hold()==0 && !world.noCollision(new AABB(probe).deflate(.02)),"seat after hold");
                mark("closedAfterSingle",true);
                Files.write(dir.resolve("gate-ticks.txt"),trace);
                action=0;
            }
            check(phaseAge<(action==4?3600:500),"recipe timeout "+action+" "+logic.getStatus());
        } catch(Throwable t) {
            t.printStackTrace();serverFailure=t.toString(); action=0;
            try {Files.write(dir.resolve("gate-ticks.txt"),trace);}catch(Exception ignored){}
        }
    }
private void quality(int n) throws Exception {
        var file=dir.resolve("config/GTL-Enhancedcore/galaxy_effects.properties");
        Files.createDirectories(file.getParent());
        Files.writeString(file,"quality="+n+"\n");
    }
    private void tick(TickEvent.ClientTickEvent event) {
        if (event.phase!=TickEvent.Phase.END || stage<0 || !Boolean.getBoolean("gtl.dc1.audit")) return;
        var mc=Minecraft.getInstance();
        dir=mc.gameDirectory.toPath().toAbsolutePath().normalize();
        if (!dir.startsWith(Path.of("C:/IDEA/GTL-Enhancedcore/_work/dc1-20261215")) || !Files.isRegularFile(dir.resolve("dc1.marker"))) return;
        try {
            if (ROLE.equals("peer")) {peer(mc);return;}
            if (stage==0) {
                if (mc.getOverlay()!=null || mc.screen==null) return;
                check(mc.level==null && !Files.exists(dir.resolve("saves").resolve(WORLD)), "Not a fresh client");
                var def=(MultiblockMachineDefinition)GTRegistries.MACHINES.get(GateShell.ID);
                var grid=((BlockPatternAccessor)def.getPatternFactory().get()).gtlEnhancedcore$getBlockMatches();
                mark("pattern",List.of(grid.length,grid[0].length,grid[0][0].length));
                if (Boolean.getBoolean("gtl.dc1.original")) {
                    check(!GateShell.enabled() && grid.length==29 && grid[0].length==29 && grid[0][0].length==29,"original");
                    check(rendererField("hardware")==null && rendererField("passage")==null,"native shaders");
                    finish(mc,"PASS"); return;
                }
                check(GateShell.enabled() && grid.length==145 && grid[0].length==241 && grid[0][0].length==285,"grid");
                check(rendererField("hardware")!=null && rendererField("passage")!=null && GateRig.get()!=null,"DC-1 shaders or rig missing");
                mark("graphics",org.lwjgl.opengl.GL11.glGetString(org.lwjgl.opengl.GL11.GL_RENDERER));
                quality(3);
                mc.createWorldOpenFlows().createFreshLevel(WORLD,new LevelSettings(WORLD,GameType.CREATIVE,false,Difficulty.PEACEFUL,true,
                        new GameRules(),WorldDataConfiguration.DEFAULT),new WorldOptions(4515L,false,false),
                        r->r.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions());
                next();return;
            }
            if (mc.player==null || mc.level==null || mc.getOverlay()!=null) return;
            if (pending!=null) {if (!pending.isDone())return;pending.join();pending=null;}
            if (serverFailure!=null) throw new AssertionError(serverFailure);
            if (++age>2400) throw new AssertionError("Stalled at "+stage+" action="+action);
            var volumes=DraconicVolumes.of(mc.level);
            var shell=volumes.gates().length==1 ? volumes.gates()[0] : null;
            boolean ready=shell!=null && shell.layout()!=null && shell.machine.isFormed();
            var f=ready?shell.frame(mc.level.getGameTime()):GateFrame.idle(0);
            if (age%240==0) System.out.println("[DC1] stage="+stage+" age="+age+" action="+action+" clientReady="+ready+" shells="+volumes.gates().length);
            if (stage==1) {
                mc.setScreen(null);mc.options.hideGui=true;server(mc,this::build);next();return;
            }
            if (ROLE.equals("host")) {if (ready) sample(clientSamples,f);host(mc,ready,f);return;}
            switch(stage) {
                case 2 -> {
                    if (!ready || age<155) return;
                    check(shell.layout().placement().origin().equals(CENTER),"client model origin");
                    check(rendererField("model")!=null && !((Boolean)rendererField("opticsFailed")),"GPU resources");
                    check(!mc.level.noCollision(new AABB(probe).deflate(.02)),"client closed leaf");
                    mark("clientClosed",true); textures();stats("closedFrames");shot(mc,"01-overview");
                    server(mc,p->{world.setDayTime(18000);p.connection.teleport(98,196,-194,27,9);});next();
                }
                case 3 -> {
                    if (!ready || age<95) return;
                    shot(mc,"02-night");stats("nightFrames");
                    server(mc,p->{world.setDayTime(6000);begin(1);});next();
                }
                case 4 -> {
                    observedPeak=Math.max(observedPeak,f.charge());
                    if (!results.containsKey("closedAfterSingle") || !ready || f.charge()!=0) return;
                    mark("singleClientPeak",observedPeak);check(observedPeak==450,"single opening missed");
                    observedPeak=0;
                    server(mc,p->begin(4));next();
                }
                case 5 -> {
                    if (!ready || !results.containsKey("continuous") || f.charge()!=450 || age<110) return;
                    check(mc.level.noCollision(new AABB(probe).deflate(.02)),"open passage on client");
                    stats("activeFrames");shot(mc,"03-open");
                    quality(0); next();
                }
                case 6,7,8,9 -> {
                    int q=stage-6;
                    if (GalaxyEffectSettings.quality()!=q || !ready || age<65) return;
                    check(f.charge()==450 && mc.level.noCollision(new AABB(probe).deflate(.02)),"quality changed physical state");
                    shot(mc,"04-quality-"+q);stats("quality"+q);
                    if (q<3) quality(q+1); else server(mc,p->p.connection.teleport(0.5,125,150,180,5));
                    next();
                }
                case 10 -> {
                    if (!ready || age<100 || f.charge()!=450) return;
                    shot(mc,"05-rear");
                    server(mc,p->{armor();begin(5);});next();
                }
                case 11 -> {
                    if (action!=6 || !mc.level.dimension().location().toString().equals("kubejs:create")) return;
                    check(volumes.gates().length==0,"dimension retained gate");
                    mark("dimensionCleanup",true);
                    server(mc,p->{p.teleportTo(world,.5,137,-165,0,6);p.getAbilities().flying=true;p.onUpdateAbilities();begin(4);});next();
                }
                case 12 -> {
                    if (!ready || f.charge()!=450 || age<90) return;
                    mark("retrackedOpenAfterDimension",true);
                    server(mc,p->{action=0;circuit(false);world.setBlockAndUpdate(breakAt,Blocks.AIR.defaultBlockState());});next();
                }
                case 13 -> {
                    if (ready || age<25) return;
                    check(mc.level.noCollision(new AABB(probe).deflate(.02)),"detached client collision");
                    server(mc,p->{
                        check(!controller.isFormed() && shell().layout()==null && world.noCollision(new AABB(probe).deflate(.02)),"detached server collision");
                        world.setBlockAndUpdate(breakAt,repair);
                    });mark("dismantled",true);next();
                }
                case 14 -> {
                    if (!ready || age<100 || f.charge()!=0) return;
                    check(!mc.level.noCollision(new AABB(probe).deflate(.02)),"missing seal on reform");
                    mark("reformed",true);
                    mc.options.hideGui=false;start=System.nanoTime();openJei();next();
                }
                case 15 -> {
                    if (preview==null && lazy!=null) preview=lazy.readyTransferWidget();
                    if (preview==null || preview.getPreviewControls().scene().getRenderer().isCompiling() || age<100) return;
                    var scene=preview.getPreviewControls().scene();
                    var retained=scene.getCore();
                    var place=((PreviewPageAccess)preview).enhanced$previewWorld();
                    var base=retained.stream().map(p->MetaMachine.getMachine(place,p)).filter(DoorOfCreate.class::isInstance)
                            .map(DoorOfCreate.class::cast).findFirst().orElseThrow();
                    int clearance=((FormedMachinePreview.SceneAccess)scene.getRenderer()).enhanced$modelClearance();
                    mark("jeiAndSettleMs",(System.nanoTime()-start)/1e6);mark("jeiBlocks",retained.size());mark("jeiClearance",clearance);
                    check(base.isFormed() && base.getDefinition().getId().equals(GateShell.ID) && retained.size()==277385 && clearance==33,"JEI assembly");
                    shot(mc,"06-jei");mc.setScreen(null);mc.options.hideGui=true;
                    preview=null;lazy=null;oldModel=rendererField("model");
                    pending=mc.reloadResourcePacks();next();
                }
                case 16 -> {
                    if (!ready || age<90 || rendererField("model")==null) return;
                    check(oldModel!=rendererField("model") && !((Boolean)rendererField("opticsFailed")),"stale resource handles");
                    textures();mark("resourceReload",true);
                    shot(mc,"07-reload");finish(mc,"PASS");
                }
            }
        } catch(Throwable t) {t.printStackTrace();mark("error",t.toString());finish(mc,"FAIL");}
    }
private Path pairPath() {
        var n=System.getProperty("gtl.dc1.pair","");
        check(n.matches("pair[0-9]+"),"pair isolation");
        return dir.getParent().resolve(n);
    }
    private void signal(String name,String text) throws Exception {
        var tmp=pairPath().resolve(name+".tmp");
        Files.writeString(tmp,text,StandardOpenOption.CREATE_NEW);
        Files.move(tmp,pairPath().resolve(name),StandardCopyOption.ATOMIC_MOVE);
    }
    private void host(Minecraft mc,boolean ready,GateFrame f) throws Exception {
        if (stage==2 && ready && age>=40) {
            var address=InetAddress.getByAddress(new byte[]{127,0,0,1}); int port;
            try(var s=new ServerSocket(0,1,address)){port=s.getLocalPort();}
            Objects.requireNonNull(world.getServer().getConnection()).startTcpServerListener(address,port);
            signal("local",""+port);mark("listener","IPv4 loopback only");next();return;
        }
        if (stage==3) {
            var visitor=world.getServer().getPlayerList().getPlayerByName("DC1Peer");
            if (visitor==null) return;
            server(mc,host->{
                visitor.setGameMode(GameType.CREATIVE);
                visitor.getAbilities().flying=true;visitor.onUpdateAbilities();
                visitor.connection.teleport(.5,124,-66,0,0);
            });next();return;
        }
        if (stage==4 && Files.exists(pairPath().resolve("closed"))) {
            server(mc,p->begin(4));next();return;
        }
        if (stage==5 && ready && f.charge()==450 && results.containsKey("continuous") && Files.exists(pairPath().resolve("open"))) {
            shot(mc,"host-open");
            mark("hostOpen",f.toString());

            server(mc,p->world.setDayTime(18000));next();return;
        }
        if (stage==6 && age>=65 && Files.exists(pairPath().resolve("returned"))) {
            check(ready && f.charge()==450,"overlap");
            shot(mc,"host-night-open");
            mark("peerReturnedDuringRecipe",true);
            server(mc,p->{controller.setWorkingEnabled(false);action=0;});next();return;
        }
        if (stage==7 && ready && f.charge()==0 && Files.exists(pairPath().resolve("reclosed"))) {
            mark("hostReclosed",f.toString());signal("done","ok");next();return;
        }
        if (stage==8 && Files.exists(pairPath().resolve("peerpass")) && world.getServer().getPlayerList().getPlayerCount()==1) {
            server(mc,this::removeForRepair);next();return;
        }
        if (stage==9 && !ready && age>=22) {
            server(mc,this::repairViaNetwork);next();return;
        }
        if (stage==10 && ready && age>=70) {
            mark("reformedAfterAE",true);
            server(mc,p->p.connection.teleport(.5,CONTROL.getY()+2.0,.5,0,90));next();return;
        }
        if (stage==11 && ready && age>=32) {
            var ray=mc.player.pick(5,1,false);
            check(ray instanceof net.minecraft.world.phys.BlockHitResult hit && hit.getBlockPos().equals(CONTROL)
                    && hit.getDirection()==Direction.UP,"top hit "+ray);
            mark("controllerHit","UP");
            mc.options.hideGui=false;
            mc.gameMode.useItemOn(mc.player,net.minecraft.world.InteractionHand.MAIN_HAND,(net.minecraft.world.phys.BlockHitResult)ray);
            next(); return;
        }
        if (stage==12 && age>=36) {
            check(mc.screen!=null,"top face UI did not open");
            mark("topScreen",mc.screen.getClass().getName());shot(mc,"host-controller");mc.setScreen(null);
            finish(mc,"PASS");
        }
    }
    private void peer(Minecraft mc) throws Exception {
        if (++age>5500) throw new AssertionError("peer timeout "+stage+" "+mc.screen);
        if (stage==0 || stage==3) {
            if (stage==3 && age<65) return;
            if (mc.getOverlay()!=null || mc.screen==null || !Files.isRegularFile(pairPath().resolve("local"))) return;
            int port=Integer.parseInt(Files.readString(pairPath().resolve("local")).trim());
            check(port>=1024 && port<=65535,"loopback port");
            var address="127.0.0.1:"+port;
            ConnectScreen.startConnecting(mc.screen,mc,ServerAddress.parseString(address),new ServerData("DC-1 local test",address,true),false);
            next();return;
        }
        if (mc.player==null || mc.level==null || mc.getOverlay()!=null) return;
        var gates=DraconicVolumes.of(mc.level).gates();
        if (gates.length!=1 || gates[0].layout()==null) return;
        mc.setScreen(null);mc.options.hideGui=true;
        var f=gates[0].frame(mc.level.getGameTime());
        sample(clientSamples,f);
        var point=BlockPos.of(gates[0].layout().placement().pos(-8,-45,14));
        boolean clear=mc.level.noCollision(new AABB(point).deflate(.02));
        if (stage==1 && f.charge()==0 && !clear && age>50) {
            mark("peerClosed",f.toString());signal("closed",f.toString());next();return;
        }
        if (stage==2) {
            if (f.charge()>0 && f.charge()<450) sawOpen=true;
            if (f.charge()==450 && clear && f.working() && age>55) {
                mark("peerOpen",f.toString());mark("peerSawRise",sawOpen);shot(mc,"peer-open");

                signal("open",f.toString());
                check(mc.getSingleplayerServer()==null,"not remote");
                mc.level.disconnect();
                mc.clearLevel(); mc.setScreen(new net.minecraft.client.gui.screens.TitleScreen());
                next();return;
            }
        }
        if (stage==4 && clear && f.charge()==450 && f.working() && age>45) {
            mark("reconnectedDuringWork",f.toString());signal("returned",f.toString());next();return;
        }
        if (stage==5 && f.charge()==0 && !clear && !f.working()) {
            mark("peerReclosed",f.toString());signal("reclosed",f.toString());next();return;
        }
        if (stage==6 && Files.exists(pairPath().resolve("done"))) {
            signal("peerpass","ok");finish(mc,"PASS");
        }
    }
private final BlockPos accessPos=new BlockPos(2,87,-78);
    private final List<BlockPos> networkCells=new ArrayList<>();
    private final List<String> serverSamples=new ArrayList<>();
    private final List<String> clientSamples=new ArrayList<>();
    private void sample(List<String> samples,GateFrame f) {
        samples.add(f.time()+"\t"+f.working()+"\t"+f.hold()+"\t"+f.charge()+"\t"+f.previous());
    }
    private void prepareNetwork() {
        world.setBlock(accessPos,appeng.core.definitions.AEBlocks.WIRELESS_ACCESS_POINT.block().defaultBlockState(),3);
        var access=(appeng.blockentity.networking.WirelessAccessPointBlockEntity)world.getBlockEntity(accessPos);
        var power=accessPos.relative(access.getOrientation().getSide(appeng.api.orientation.RelativeSide.BACK));
        world.setBlock(power,appeng.core.definitions.AEBlocks.CREATIVE_ENERGY_CELL.block().defaultBlockState(),3);
        world.setBlock(power.east(),appeng.core.definitions.AEBlocks.DRIVE.block().defaultBlockState(),3);
        ((appeng.blockentity.storage.DriveBlockEntity)world.getBlockEntity(power.east()))
                .getInternalInventory().setItemDirect(0,appeng.core.definitions.AEItems.ITEM_CELL_1K.stack());
        check(networkCells.size()==5000,"ME sample size");
    }
    private void removeForRepair(ServerPlayer p) {
        check(world.dimension()==Level.OVERWORLD && world.getServer().getWorldData().getLevelName().equals(WORLD),"fixture");
        check(world.getServer().getPlayerList().getPlayerCount()==1 && p==player,"solo repair");
        int n=0;
        for (var cell:networkCells) {
            check(world.getBlockState(cell).is(ForgeRegistries.BLOCKS.getValue(new ResourceLocation("gtlcore:hyper_mechanical_casing"))),"ME sample type");
            if (world.setBlock(cell,Blocks.AIR.defaultBlockState(),3)) n++;
        }
        mark("networkMissing",n);check(n==5000,"repair population");
    }
    private void repairViaNetwork(ServerPlayer p) {
        check(!controller.isFormed(),"missing blocks not detected");
        var access=(appeng.blockentity.networking.WirelessAccessPointBlockEntity)world.getBlockEntity(accessPos);
        check(access.isActive(),"ME access point offline");
        var storage=access.getGrid().getStorageService().getInventory();
        var material=stack("gtlcore:hyper_mechanical_casing",1);
        var key=appeng.api.stacks.AEItemKey.of(material);
        long before=storage.getAvailableStacks().get(key);
        p.setGameMode(GameType.SURVIVAL);
        try {
            var source=appeng.api.networking.security.IActionSource.ofPlayer(p);
            long n=storage.insert(key,networkCells.size(),appeng.api.config.Actionable.MODULATE,source);
            check(n==5000,"ME drive rejected inputs "+n);
            var settings=new UltimateTerminalBehavior.AutoBuildSetting();
            settings.setAeMode(true);
            settings.setBoundAE(net.minecraft.core.GlobalPos.of(world.dimension(),accessPos));
            long start=System.nanoTime();
            AdvancedBlockPattern.getAdvancedBlockPattern(controller.getPattern()).autoBuild(p,controller.getMultiblockState(),settings);
            long elapsed=System.nanoTime()-start;
            long occupied=networkCells.stream().filter(pos->world.getBlockState(pos).is(ForgeRegistries.BLOCKS.getValue(
                    new ResourceLocation("gtlcore:hyper_mechanical_casing")))).count();
            long remaining=storage.getAvailableStacks().get(key);
            mark("aeRepair",Map.of("before",before,"inserted",n,"repaired",occupied,"after",remaining,"ms",elapsed/1e6));
            check(remaining==before && occupied==n,"survival network repair accounting");
        } finally {
            p.setGameMode(GameType.CREATIVE);p.getAbilities().flying=true;p.onUpdateAbilities();
        }
    }
}
