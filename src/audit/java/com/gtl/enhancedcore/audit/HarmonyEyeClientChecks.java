package com.gtl.enhancedcore.audit;

import com.google.gson.GsonBuilder;
import com.gregtechceu.gtceu.api.machine.MachineDefinition;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.MultiblockMachineDefinition;
import com.gregtechceu.gtceu.api.registry.GTRegistries;
import com.gregtechceu.gtceu.common.data.GTMachines;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.item.IntCircuitBehaviour;
import com.gregtechceu.gtceu.common.machine.multiblock.part.FluidHatchPartMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.ItemBusPartMachine;
import com.gregtechceu.gtceu.integration.jei.multipage.MultiblockInfoCategory;
import com.gtl.enhancedcore.client.config.GalaxyEffectSettings;
import com.gtl.enhancedcore.client.preview.FormedMachinePreview;
import com.gtl.enhancedcore.client.preview.LazyMultiblockPreviewWidget;
import com.gtl.enhancedcore.client.preview.PreviewPageAccess;
import com.gtl.enhancedcore.client.renderer.HarmonyRenderer;
import com.gtl.enhancedcore.common.recipe.HarmonyAddRecipeLogic;
import com.gtl.enhancedcore.common.recipe.HarmonyAddRecipes;
import com.gtl.enhancedcore.common.structure.DraconicVolumes;
import com.gtl.enhancedcore.common.structure.HarmonyShell;
import com.gtl.enhancedcore.common.structure.StructureData;
import com.gtl.enhancedcore.mixin.gtceu.BlockPatternAccessor;
import com.gtladd.gtladditions.mixin.gtlcore.machine.HarmonyMachineAccessor;
import com.hepdd.gtmthings.api.misc.WirelessEnergyManager;
import com.lowdragmc.lowdraglib.jei.ModularWrapper;
import org.gtlcore.gtlcore.mixin.gtm.ae.machine.MEOutputBusPartMachineAccessor;
import org.gtlcore.gtlcore.mixin.gtm.ae.machine.MEOutputHatchPartMachineAccessor;
import org.gtlcore.gtlcore.api.recipe.RecipeRunnerHelper;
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
import net.minecraft.world.level.block.Rotation;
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
import org.gtlcore.gtlcore.common.data.GTLMaterials;
import org.gtlcore.gtlcore.common.data.GTLRecipeTypes;
import org.gtlcore.gtlcore.common.item.UltimateTerminalBehavior;
import org.gtlcore.gtlcore.common.machine.multiblock.electric.HarmonyMachine;

import java.math.BigInteger;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

/** Only packaged in the disposable muted Forge test profile. Never opens a saved world. */
@Mod("enhancedcore_audit")
public final class HarmonyEyeClientChecks {
    private static final BlockPos CENTER = new BlockPos(0, 171, 0);
    private static final BlockPos CONTROL = CENTER.offset(0,-111,-112);
    private static final BlockPos INPUT = CONTROL.west(3);
    private static final BlockPos PROBE = CENTER.offset(-29,0,-96);
    private static final String WORLD = "eh2-fixture";
    private final Map<String,Object> results = Collections.synchronizedMap(new LinkedHashMap<>());
    private MEOutputBusPartMachineAccessor itemOut;
    private MEOutputHatchPartMachineAccessor fluidOut;
    private int withoutPower;
    private boolean powered;
    private boolean incomplete;
    private final List<BlockPos> ports = new ArrayList<>();
    private final long[] intervals = new long[360];
    private final List<BlockPos> moving = new ArrayList<>();
    private final BitSet initialMask = new BitSet();
    private HarmonyMachine controller;
    private ItemBusPartMachine input;
    private FluidHatchPartMachine h2, he, cosmos;
    private int stage, age, samples;
    private long previous, start;
    private CompletableFuture<Void> pending;
    private Path dir;
    private Object oldModel;
    private PatternPreviewWidget preview;
    private LazyMultiblockPreviewWidget lazy;
    private volatile boolean consumed, delivered;
    private volatile String serverFailure;
    private volatile int duration, count;
    private volatile long gas;
    private boolean testPower;
    private BlockPos breakAt;
    private BlockState repair;
    private UUID owner;

    public HarmonyEyeClientChecks() {
        MinecraftForge.EVENT_BUS.addListener(this::tick);
        MinecraftForge.EVENT_BUS.addListener(this::render);
        MinecraftForge.EVENT_BUS.addListener(this::serverTick);
    }

    private void mark(String label, Object value) {
        results.put(label, value);
        System.out.println("[EH2] " + label + " = " + value);
    }

    private static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }

    private void finish(Minecraft mc, String status) {
        stage = -1;
        mark("status", status);
        try { Files.writeString(dir.resolve("eh2.json"), new GsonBuilder().setPrettyPrinting().create().toJson(results)); }
        catch (Exception e) { e.printStackTrace(); }
        mc.stop();
    }

    private void next() { ++stage; age=0; previous=0; samples=0; System.out.println("[EH2] stage " + stage); }
    private void server(Minecraft mc, Consumer<ServerPlayer> job) {
        var server=mc.getSingleplayerServer(); var id=mc.player.getUUID();
        pending=CompletableFuture.runAsync(() -> job.accept(server.getPlayerList().getPlayer(id)),server);
    }
    private static Object rendererField(String name) throws Exception {
        var field=HarmonyRenderer.class.getDeclaredField(name); field.setAccessible(true); return field.get(null);
    }
    private void shot(Minecraft mc,String name) throws Exception {
        try (var image=Screenshot.takeScreenshot(mc.getMainRenderTarget())) {image.writeToFile(dir.resolve(name+".png"));}
        System.out.println("[EH2] screenshot "+name+" camera="+mc.gameRenderer.getMainCamera().getPosition());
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
    private void tick(TickEvent.ClientTickEvent e) {
        if(e.phase!=TickEvent.Phase.END || stage<0 || !Boolean.getBoolean("gtl.eh2.audit")) return;
        var mc=Minecraft.getInstance(); dir=mc.gameDirectory.toPath().toAbsolutePath().normalize();
        if(!dir.startsWith(Path.of("C:/IDEA/GTL-Enhancedcore/_work/eh2-20261215")) || !Files.isRegularFile(dir.resolve("eh2.marker"))) return;
        try {
            if(stage==0) {
                if(mc.getOverlay()!=null || mc.screen==null) return;
                check(mc.level==null && !Files.exists(dir.resolve("saves").resolve(WORLD)), "Not a fresh client");
                var def=(MultiblockMachineDefinition)GTRegistries.MACHINES.get(HarmonyShell.ID);
                var grid=((BlockPatternAccessor)def.getPatternFactory().get()).gtlEnhancedcore$getBlockMatches();
                boolean nativeMode=Boolean.getBoolean("gtl.eh2.original");
                int size=nativeMode?33:225;
                check(HarmonyShell.enabled()!=nativeMode && grid.length==size && grid[0].length==size && grid[0][0].length==size, "Structure switch/size");
                mark("livePatternAxis",size);
                if(nativeMode){
                    check(rendererField("hardware")==null && rendererField("cosmos")==null, "Unexpected EH-2 shaders");
                    var shape=def.getMatchingShapes().getFirst().getBlocks();
                    check(shape.length==33 && shape[0].length==33 && shape[0][0].length==33,"Native preview");
                    mark("nativePreviewNoReplacement",true);finish(mc,"PASS");return;
                }
                check(rendererField("hardware")!=null && rendererField("cosmos")!=null,"Missing either EH-2 shader");
                mark("graphics",org.lwjgl.opengl.GL11.glGetString(org.lwjgl.opengl.GL11.GL_RENDERER));
                mc.createWorldOpenFlows().createFreshLevel(WORLD,new LevelSettings(WORLD,GameType.CREATIVE,false,Difficulty.PEACEFUL,true,
                        new GameRules(),WorldDataConfiguration.DEFAULT),new WorldOptions(2302L,false,false),
                        r->r.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions());
                next();return;
            }
            if(mc.player==null || mc.getOverlay()!=null) return;
            if(pending!=null){if(!pending.isDone())return;pending.join();pending=null;}
            if(serverFailure!=null)throw new AssertionError(serverFailure);
            if(++age>1800)throw new AssertionError("Stalled at "+stage+" age="+age+" paid="+consumed+" delivered="+delivered+" gas="+gas);
            var volumes=DraconicVolumes.of(mc.level);
            var shell=volumes.eyes().length==1?volumes.eyes()[0]:null;
            boolean ready=shell!=null&&shell.layout()!=null&&shell.machine.isFormed();
            switch(stage) {
                case 1 -> {
                    mc.setScreen(null);mc.options.hideGui=true;
                    server(mc,this::build);next();
                }
                case 2 -> {
                    if(!ready||age<180)return;
                    check(shell.layout().placement().origin().equals(CENTER),"Client center");
                    check(!mc.level.noCollision(new AABB(PROBE).deflate(.02)) && mc.level.noCollision(new AABB(CENTER).deflate(.02)),"Client shell and center");
                    check(rendererField("model")!=null && !((Boolean)rendererField("opticsFailed")),"Initial SHM1 and optical data");
                    textures();stats("idleFrames");shot(mc,"01-overview");
                    server(mc,p->p.connection.teleport(145.5,198,-207.5,35,6));stage=22;age=0;
                }
                case 22 -> {
                    if(age<55)return;
                    shot(mc,"01b-three-quarter");
                    server(mc,p->{p.serverLevel().setDayTime(18000);p.connection.teleport(.5,175,-268,0,1);});
                    stage=23;age=0;
                }
                case 23 -> {
                    if(age<60)return;
                    shot(mc,"01c-night");
                    server(mc,p->{p.serverLevel().setDayTime(4000);p.connection.teleport(.5,60.5-p.getEyeHeight(),-115.5,0,0);});
                    stage=2;next();
                }
                case 3 -> {
                    if(age<20)return;
                    openFace(mc,CONTROL);next();
                }
                case 4 -> {
                    if(age<18)return;
                    check(mc.screen!=null && mc.player.containerMenu!=mc.player.inventoryMenu,"Controller UI failed");
                    shot(mc,"02-controller");mc.player.closeContainer();mc.options.hideGui=true;
                    server(mc,p->p.connection.teleport(-2.5,60.5-p.getEyeHeight(),-115.5,0,0));next();
                }
                case 5 -> {
                    if(age<20)return;
                    openFace(mc,INPUT);next();
                }
                case 6 -> {
                    if(age<18)return;
                    check(mc.screen!=null&&mc.player.containerMenu!=mc.player.inventoryMenu,"Bus UI failed");
                    shot(mc,"03-input");mc.player.closeContainer();mc.options.hideGui=true;
                    mark("controllerAndBusInteractive",true);
                    server(mc,p->{p.connection.teleport(.5,60,-117,0,-43);supply(p);});next();
                }
                case 7 -> {
                    if(age==64)shot(mc,"04-looking-up");
                    if(age>900) {
                        mark("powerStall",gas); incomplete=true;
                        server(mc,p->p.connection.teleport(.5,169,-84,0,0));
                        stage=11;next();return;
                    }
                    if(!ready || !consumed || !shell.machine.getRecipeLogic().isWorking() || age<64)return;
                    check(shell.drive(mc.level.getGameTime(),0,true)==1,"Client active drive");
                    mark("activeDuration",duration);mark("paidThreads",count);
                    server(mc,p->p.connection.teleport(.5,169,-84,0,0));next();
                }
                case 8 -> {
                    if(age<80)return;
                    shot(mc,"05-active");stats("activeFrames");
                    server(mc,p->controller.setWorkingEnabled(false));next();
                }
                case 9 -> {
                    if(!ready || age<50 || shell.machine.getRecipeLogic().isWorking())return;
                    check(shell.drive(mc.level.getGameTime(),0,true)==0,"Residual glow after stop");
                    mark("suspendedDriveCleared",true);shot(mc,"06-stopped");
                    server(mc,p->{controller.setWorkingEnabled(true);p.connection.teleport(.5,169,-18,0,0);});next();
                }
                case 10 -> {
                    if(!ready || age<24 || !shell.machine.getRecipeLogic().isWorking())return;
                    shot(mc,"07-inside");mark("restarted",true);
                    Files.writeString(dir.resolve("config/GTL-Enhancedcore/galaxy_effects.properties"),"quality=0\n");
                    next();
                }
                case 11 -> {
                    if(GalaxyEffectSettings.quality()!=0 || age<52 || !ready)return;
                    check(!mc.level.noCollision(new AABB(PROBE).deflate(.02)),"Quality zero disabled collision");
                    shot(mc,"08-fx-off");mark("offRetainsCollision",true);
                    Files.writeString(dir.resolve("config/GTL-Enhancedcore/galaxy_effects.properties"),"quality=3\n");
                    server(mc,p->p.connection.teleport(.5,169,-84,0,0));next();
                }
                case 12 -> {
                    if(GalaxyEffectSettings.quality()!=3 || age<60 || !ready || (!delivered&&!incomplete&&age<720))return;
                    if(!delivered || count!=2)incomplete=true;
                    oldModel=rendererField("model");start=System.nanoTime();
                    pending=mc.reloadResourcePacks();next();
                }
                case 13 -> {
                    if(age<60 || !ready || rendererField("model")==null)return;
                    check(oldModel!=rendererField("model")&&!((Boolean)rendererField("opticsFailed")), "Resource reload did not recreate shared GPU data");
                    mark("reloadAndSettleMs",(System.nanoTime()-start)/1e6);
                    oldModel=null; textures(); mark("reloaded",true);shot(mc,"09-reloaded");
                    server(mc,p->p.serverLevel().removeBlock(breakAt,false));next();
                }
                case 14 -> {
                    if(ready&&age==100)server(mc,p->{
                        mark("breakServerFormed",controller.isFormed());
                        mark("breakAir",p.serverLevel().isEmptyBlock(breakAt));
                    });
                    if(ready&&age>250){
                        incomplete=true;mark("automaticBreakFailed",true);
                        server(mc,p->{if(controller.isFormed())controller.onStructureInvalid();
                            p.serverLevel().setBlockAndUpdate(breakAt,repair);
                            if(controller.checkPattern())controller.onStructureFormed();
                        });next();return;
                    }
                    if(ready || age<35)return;
                    check(mc.level.noCollision(new AABB(PROBE).deflate(.02)),"Stale collision after breaking");
                    mark("breakRemovedCollision",true);
                    server(mc,p->{check(!controller.isFormed(),"Server did not break");p.serverLevel().setBlockAndUpdate(breakAt,repair);});next();
                }
                case 15 -> {
                    if(!ready&&age==240){
                        incomplete=true;mark("automaticReformFailed",true);
                        server(mc,p->{if(controller.checkPattern()&&!controller.isFormed())controller.onStructureFormed();});
                    }
                    if(!ready || age<40)return;
                    check(!mc.level.noCollision(new AABB(PROBE).deflate(.02)), "Repair did not restore collision");
                    mark("reformed",true);mc.options.hideGui=false;openJei();start=System.nanoTime();next();
                }
                case 16 -> {
                    if(preview==null && lazy!=null)preview=lazy.readyTransferWidget();
                    if(preview==null || preview.getPreviewControls().scene().getRenderer().isCompiling() || age<100)return;
                    var scene=preview.getPreviewControls().scene();
                    var retained=scene.getCore();
                    var world=((PreviewPageAccess)preview).enhanced$previewWorld();
                    var base=retained.stream().map(p->MetaMachine.getMachine(world,p)).filter(HarmonyMachine.class::isInstance)
                            .map(HarmonyMachine.class::cast).findFirst().orElseThrow();
                    int clearance=((FormedMachinePreview.SceneAccess)scene.getRenderer()).enhanced$modelClearance();
                    mark("jeiAndSettleMs",(System.nanoTime()-start)/1e6);mark("jeiBlocks",retained.size()); mark("jeiClearance",clearance);
                    check(base.isFormed() && base.getDefinition().getId().equals(HarmonyShell.ID) && retained.size()==236470 && clearance==1,"JEI model/geometry");
                    shot(mc,"10-jei");mc.setScreen(null);
                    server(mc,p->{if(Boolean.getBoolean("gtl.eh2.rotate"))prepareRotation(p);else p.serverLevel().removeBlock(CONTROL,false);});next();
                }
                case 17 -> {
                    if(rotations!=null && !rotations.isEmpty()){
                        var job=rotations.removeFirst();server(mc,p->rotate(p,job));age=0;return;
                    }
                    if(ready || age<40)return;
                    check(mc.level.noCollision(new AABB(PROBE).deflate(.02)),"Removal left collision");mark("unloaded",true);finish(mc,incomplete?"INCOMPLETE":"PASS");
                }
            }
        } catch(Throwable t) {
            t.printStackTrace();mark("failure",t.toString());mark("failedStage",stage);finish(mc,"FAIL");
        }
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
                check(w==(i==0?1536:4096)&&h==(i==0?1024:4096),"EH-2 texture dimensions "+i);
                if(i!=0)check(org.lwjgl.opengl.GL11.glGetTexLevelParameteri(target,12,org.lwjgl.opengl.GL11.GL_TEXTURE_WIDTH)==1,"Missing mip chain "+i);
            }
        }finally{org.lwjgl.opengl.GL11.glBindTexture(target,prev);}
        mark("textureDimensionsAndMips",true);
    }
    private void openFace(Minecraft mc, BlockPos pos){
        var ray=mc.player.pick(5,1,false);
        check(ray instanceof net.minecraft.world.phys.BlockHitResult hit && hit.getBlockPos().equals(pos)
                && hit.getDirection()==Direction.NORTH,"Cannot target "+pos+" ray="+ray.getLocation());
        mc.options.hideGui=false;
        mc.gameMode.useItemOn(mc.player,net.minecraft.world.InteractionHand.MAIN_HAND,(net.minecraft.world.phys.BlockHitResult)ray);
    }
    private void openJei() {
        var runtime=PreviewJeiAudit.runtime;
        var manager=runtime.getRecipeManager();
        var def=(MultiblockMachineDefinition)GTRegistries.MACHINES.get(HarmonyShell.ID);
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
        part.setFrontFacing(pos.getZ()<0?Direction.NORTH:Direction.SOUTH);
        return part;
    }
    private void build(ServerPlayer player) {
        var world=player.serverLevel();world.setDayTime(4000);world.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false,world.getServer());
        player.getAbilities().flying=true;player.onUpdateAbilities();player.connection.teleport(.5,175,-268,0,1);
        var def=(MultiblockMachineDefinition)GTRegistries.MACHINES.get(HarmonyShell.ID);
        world.setBlockAndUpdate(CONTROL,def.defaultBlockState());
        controller=(HarmonyMachine)MetaMachine.getMachine(world,CONTROL);
        controller.onMachinePlaced(player,def.asStack()); owner=player.getUUID();
        check(((HarmonyMachineAccessor)controller).getUserid().equals(owner),"Wireless identity");
        check(controller.getRecipeLogic() instanceof HarmonyAddRecipeLogic,"Original two-thread adaptor");
        var lock=controller.getPatternLock();lock.lock();
        try{
            if(controller.getFrontFacing()!=Direction.NORTH)controller.setFrontFacing(Direction.NORTH);
            for(int x=-7;x<=7;x++)for(int z=-7;z<=7;z++)world.setChunkForced(x,z,true);
            long t=System.nanoTime();
            var shape=def.getMatchingShapes().getFirst().getBlocks();
            check(shape.length==225&&shape[0].length==225&&shape[0][0].length==225,"Preview dimensions");
            mark("shapeMs",(System.nanoTime()-t)/1e6);
            t=System.nanoTime();
            AdvancedBlockPattern.getAdvancedBlockPattern(controller.getPattern()).autoBuild(player,controller.getMultiblockState(),
                    new UltimateTerminalBehavior.AutoBuildSetting());
            mark("autoBuildMs",(System.nanoTime()-t)/1e6);
            var volumes=DraconicVolumes.of(world);
            int[] z={112}, cells={0};
            try(var stream=StructureData.class.getResourceAsStream("/data/gtl_enhancedcore/structures/gtl/eye_of_harmony.pattern.gz")){
                StructureData.read(stream).forEachAisle(rows->{
                    for(int y=0;y<225;y++)for(int x=0;x<225;x++){
                        char c=rows[y].charAt(x);if(c==' ')continue;
                        BlockPos pos=CENTER.offset(112-x,y-112,z[0]);
                        if(c=='#')ports.add(pos);
                        if(c=='@')check(pos.equals(CONTROL),"Unexpected main position");
                        if(c=='A'&&pos.distSqr(CONTROL)<110){breakAt=pos;repair=world.getBlockState(pos);}
                        if(world.isEmptyBlock(pos))throw new AssertionError("Missing autobuilt block "+pos+" symbol="+c);
                        cells[0]++;
                    }
                    z[0]--;
                });
            }catch(java.io.IOException e){throw new IllegalStateException(e);}
            check(cells[0]==236470 && ports.size()==220,"Live occupied cells and ports");
            mark("autoBuiltOccupied",cells[0]);mark("candidatePorts",ports.size());
            var fallback=ForgeRegistries.BLOCKS.getValue(new ResourceLocation("gtlcore:dimensionally_transcendent_casing")).defaultBlockState();
            for(var pos:ports){
                world.setBlockAndUpdate(pos,fallback);
                for(int step=1;step<=12;step++)check(world.isEmptyBlock(pos.relative(pos.getZ()<0?Direction.NORTH:Direction.SOUTH,step)), "Blocked port "+pos);
            }
            if(breakAt==null){breakAt=ports.get(ports.size()-1);repair=fallback;}
            check(ports.contains(INPUT),"No input on the specified face");
            input=(ItemBusPartMachine)part(world,INPUT,highest(GTMachines.ITEM_IMPORT_BUS));
            h2=(FluidHatchPartMachine)part(world,CONTROL.east(6),highest(GTLMachines.HUGE_FLUID_IMPORT_HATCH));
            he=(FluidHatchPartMachine)part(world,CONTROL.east(3),highest(GTLMachines.HUGE_FLUID_IMPORT_HATCH));
            cosmos=(FluidHatchPartMachine)part(world,CONTROL.west(6),highest(GTLMachines.HUGE_FLUID_IMPORT_HATCH));
            var rear=ports.stream().filter(p->p.getZ()>0).toList();
            var first=rear.get(0);
            part(world,first,highest(GTMachines.ITEM_IMPORT_BUS));
            if(controller.isFormed())controller.onStructureInvalid();
            check(!controller.checkPattern(),"Second item input accepted");
            mark("rejectedDuplicateItemInput",true);
            world.setBlockAndUpdate(first,fallback);
            // The base recipe yields 131,072 carbon dust alone. Use real ME part buffers, no voiding.
            itemOut=(MEOutputBusPartMachineAccessor)part(world,CENTER.offset(11,-111,112),
                    GTRegistries.MACHINES.get(new ResourceLocation("gtceu:me_output_bus")));
            fluidOut=(MEOutputHatchPartMachineAccessor)part(world,CENTER.offset(-11,-111,112),
                    GTRegistries.MACHINES.get(new ResourceLocation("gtceu:me_output_hatch")));
            t=System.nanoTime();
            if(!controller.checkPattern()){
                var e=controller.getMultiblockState().error;throw new AssertionError("North: "+e.getErrorInfo().getString()+" "+e.getPos());
            }
            mark("nativePatternMs",(System.nanoTime()-t)/1e6);
            controller.setFlipped(controller.getMultiblockState().isNeededFlip());
            controller.onStructureFormed();
            // Same bookkeeping as GTCEu's normal successful async check. Removing a fixed block must invalidate it.
            var saved=com.gregtechceu.gtceu.api.pattern.MultiblockWorldSavedData.getOrCreate(world);
            saved.addMapping(controller.getMultiblockState());
            saved.removeAsyncLogic(controller);
            volumes.update();
            check(controller.isFormed()&&controller.getParts().size()==6,"Bound parts "+controller.getParts().size());
            mark("boundParts",controller.getParts().size());
            mark("repairAt",breakAt.toShortString());
            check(HarmonyShell.placement(controller).origin().equals(CENTER),"Server center");
            check(!world.noCollision(new AABB(PROBE).deflate(.02))&&world.noCollision(new AABB(CENTER).deflate(.02)),"Air shell vs free optical center");
            for(BlockPos pos:ports){
                var state=world.getBlockState(pos);
                check(!volumes.hidden(pos.asLong(),state)&&volumes.collision(pos,state)==null,"Real parts unchanged");
            }
            mark("northServerCollision",true);
            // Sample a fixed lattice across the moving ring, well inside the static crown.
            for(int x=-53;x<=53;x+=2)for(int y=-53;y<=53;y+=2)for(int dz=-16;dz<=16;dz+=4){
                double r=Math.sqrt(x*x+y*y+dz*dz);
                if(r<36||r>54)continue;
                var pos=CENTER.offset(x,y,dz);
                if(!world.isEmptyBlock(pos))continue;
                if(volumes.collision(pos,world.getBlockState(pos))!=null)initialMask.set(moving.size());
                moving.add(pos);
            }
            mark("rotorSampleCount",moving.size());mark("initialRotorHits",initialMask.cardinality());
            mark("nativeCosmosRecipes",world.getRecipeManager().getAllRecipesFor(GTLRecipeTypes.COSMOS_SIMULATION_RECIPES).stream().map(r->r.id.toString()).toList());
        }finally{lock.unlock();}
    }
    private void supply(ServerPlayer player){
        var volumes=DraconicVolumes.of(player.serverLevel());
        int changed=0;
        for(int i=0;i<moving.size();i++){
            BlockPos p=moving.get(i);
            if((volumes.collision(p,player.serverLevel().getBlockState(p))!=null)!=initialMask.get(i))changed++;
        }
        mark("changedRotorCells",changed);check(changed>0,"No rotating collision displacement");
        WirelessEnergyManager.setUserEU(owner,BigInteger.ZERO);
        input.getCircuitInventory().setStackInSlot(0,IntCircuitBehaviour.stack(4));
        mark("inputCapacity",h2.tank.getTankCapacity(0));
        testPower=true;
    }
    private boolean charges;
    private void charge(){
        var inv=input.getInventory();
        int slot=0;
        for(String id:List.of("quantum_chromodynamic_charge","leptonic_charge")){
            var item=ForgeRegistries.ITEMS.getValue(new ResourceLocation("kubejs",id));
            int amount=id.equals("leptonic_charge")?2048:1;
            while(amount>0){
                check(slot<inv.getSlots(),"Insufficient input slots for Plus: "+inv.getSlots());
                int n=Math.min(64,amount);
                inv.setStackInSlot(slot++,new ItemStack(item,n));
                amount-=n;
            }
        }
        mark("chargeSlots",slot);mark("chargesInserted",storedCharges());
        charges=true;
    }
    private int storedCharges(){
        var inv=input.getInventory();
        int amount=0;
        for(int i=0;i<inv.getSlots();i++)amount+=inv.getStackInSlot(i).getCount();
        return amount;
    }
    private void serverTick(TickEvent.LevelTickEvent event){
        if(!testPower || event.phase!=TickEvent.Phase.END || controller==null || event.level!=controller.getLevel())return;
        try{
            var logic=controller.getRecipeLogic();
            var a=(HarmonyMachineAccessor)controller;
            gas=a.getHydrogen();
            if(!consumed){
                h2.tank.fill(GTMaterials.Hydrogen.getFluid(100_000_000L),false);
                he.tank.fill(GTMaterials.Helium.getFluid(100_000_000L),false);
                cosmos.tank.fill(GTLMaterials.CosmicElement.getFluid(100_000_000L),false);
                if(!charges && gas>=2_100_000_000L && a.getHelium()>=2_100_000_000L) charge();
                if(charges&&!powered&&++withoutPower>=52) {
                    check(!logic.isWorking() && !input.getInventory().getStackInSlot(0).isEmpty()
                            && !input.getInventory().getStackInSlot(1).isEmpty() && storedCharges()==2049 && gas>=2_100_000_000L && a.getHelium()>=2_100_000_000L,
                            "Wireless outage consumed input");
                    mark("unpaidInputsRetained",true);
                    mark("wirelessCostPerRecipe",a.invokeGetStartupEnergy());
                    WirelessEnergyManager.setUserEU(owner,BigInteger.TEN.pow(22));powered=true;
                }
                if(event.level.getGameTime()%100==0 && charges){
                    for(var r:event.level.getRecipeManager().getAllRecipesFor(GTLRecipeTypes.COSMOS_SIMULATION_RECIPES)){
                        System.out.println("[EH2] "+r.id+" input="+RecipeRunnerHelper.matchRecipeInput(controller,r)
                                +" output="+RecipeRunnerHelper.matchRecipeOutput(controller,r)
                                +" conditions="+r.checkConditions(logic).isSuccess()
                                +" balance="+WirelessEnergyManager.getUserEU(owner)+" cosmos="+cosmos.tank.getFluidInTank(0));
                    }
                }
                if(event.level.getGameTime()%100==0)System.out.println("[EH2] feeding gas="+gas+" He="+a.getHelium()+" OC="+a.getOc()+" working="+logic.isWorking()+" first="+input.getInventory().getStackInSlot(0));
                if(logic.isWorking() && logic.getLastRecipe()!=null){
                    var recipe=logic.getLastRecipe();
                    duration=logic.getDuration();count=recipe.data.getInt(HarmonyAddRecipes.RECIPE_COUNT);
                    mark("startup",recipe.id+" threads="+count+" duration="+duration+" gas="+gas);
                    var debit=BigInteger.TEN.pow(22).subtract(WirelessEnergyManager.getUserEU(owner));
                    mark("wirelessDebited",debit.toString());
                    mark("chargesRemaining",storedCharges());
                    check(debit.equals(BigInteger.valueOf(a.invokeGetStartupEnergy()).multiply(BigInteger.valueOf(count))),"Unexpected wireless cost "+debit);
                    consumed=true;
                }
            }else if(!delivered){
                if(event.level.getGameTime()%80==0)System.out.println("[EH2] work progress="+logic.getProgress()+" status="+logic.getStatus());
                var fluids=fluidOut.gtlcore$getInternalBuffer().storage;
                var items=itemOut.gtlcore$getInternalBuffer().storage;
                if(!items.isEmpty()&&!fluids.isEmpty()){
                    mark("actualOutputs",Map.of("fluidTypes",fluids.size(),"itemTypes",items.size(),
                            "mB",fluids.values().longStream().sum(),"items",items.values().longStream().sum()));
                    delivered=true;testPower=false;
                }
            }
        }catch(Throwable t){t.printStackTrace();serverFailure=t.toString();testPower=false;}
    }
    private final Map<BlockPos,BlockState> cells=new HashMap<>();
    private Set<BlockPos> placed=new HashSet<>();
    private ArrayDeque<Integer> rotations;
    private BlockPatternAccessor nativePattern;
    private Direction upwards;
    private void prepareRotation(ServerPlayer player){
        var world=player.serverLevel();
        if(controller.isFormed())controller.onStructureInvalid();
        BlockState fallback=ForgeRegistries.BLOCKS.getValue(new ResourceLocation("gtlcore:dimensionally_transcendent_casing")).defaultBlockState();
        int[] dz={112};
        try(var stream=StructureData.class.getResourceAsStream("/data/gtl_enhancedcore/structures/gtl/eye_of_harmony.pattern.gz")){
            StructureData.read(stream).forEachAisle(rows->{
                for(int y=0;y<225;y++)for(int x=0;x<225;x++){
                    char c=rows[y].charAt(x);if(c==' '||c=='@')continue;
                    var d=new BlockPos(112-x,y-112,dz[0]);
                    cells.put(d,c=='#'?fallback:world.getBlockState(CENTER.offset(d)));
                }
                dz[0]--;
            });
        }catch(java.io.IOException e){throw new IllegalStateException(e);}
        check(cells.size()==236469,"North fixture");
        for(var key:cells.keySet())placed.add(CENTER.offset(key));
        nativePattern=(BlockPatternAccessor)controller.getPattern();
        upwards=controller.getUpwardsFacing();
        rotations=new ArrayDeque<>();
        for(int i=0;i<8;i++)rotations.add(i);
        mark("upSupported",controller.isFacingValid(Direction.UP));
        mark("downSupported",controller.isFacingValid(Direction.DOWN));
        if(controller.isFacingValid(Direction.UP)){rotations.add(8);rotations.add(9);}
        if(controller.isFacingValid(Direction.DOWN)){rotations.add(10);rotations.add(11);}
        world.removeBlock(CONTROL,false);
    }
    private BlockPos orient(BlockPos d,int job) {
        boolean flip=(job&1)!=0;
        if(job>=8){
            var front=job<10?Direction.UP:Direction.DOWN;
            return CENTER.offset(nativePattern.enhanced$chamberOffset(-d.getX(),d.getY(),-d.getZ(),front,upwards,flip));
        }
        if(flip)d=new BlockPos(-d.getX(),d.getY(),d.getZ());
        return CENTER.offset(d.rotate(Rotation.values()[job/2]));
    }
    private void rotate(ServerPlayer player,int job) {
        var world=player.serverLevel();
        var def=(MultiblockMachineDefinition)GTRegistries.MACHINES.get(HarmonyShell.ID);
        boolean flip=(job&1)!=0;
        long started=System.nanoTime();
        var front=job>=8?(job<10?Direction.UP:Direction.DOWN):Rotation.values()[job/2].rotate(Direction.NORTH);
        var control=orient(new BlockPos(0,-111,-112),job);
        var fixture=new HashSet<BlockPos>();
        for(var entry:cells.entrySet()){
            var pos=orient(entry.getKey(),job);fixture.add(pos);
            if(world.getBlockState(pos)!=entry.getValue())world.setBlock(pos,entry.getValue(),18);
        }
        for(BlockPos pos:placed)if(!fixture.contains(pos))world.setBlock(pos,Blocks.AIR.defaultBlockState(),18);
        placed=fixture;
        world.setBlockAndUpdate(control,def.defaultBlockState());
        var machine=(HarmonyMachine)MetaMachine.getMachine(world,control);
        var lock=machine.getPatternLock();lock.lock();
        try{
            if(machine.getFrontFacing()!=front)machine.setFrontFacing(front);
            if(machine.getUpwardsFacing()!=upwards)machine.setUpwardsFacing(upwards);
            machine.setFlipped(flip);
            check(machine.getPattern().checkPatternAt(machine.getMultiblockState(),control,front,
                    machine.getUpwardsFacing(),flip,false),"Physical pattern "+front+" mirror="+flip);
            machine.onStructureFormed();
            DraconicVolumes.of(world).update();
            var p=HarmonyShell.placement(machine);
            check(machine.isFormed()&&p.origin().equals(CENTER),"Oriented center "+front);
            var bounds=HarmonyShell.bounds(p);
            check(bounds.getXsize()==225&&bounds.getYsize()==225&&bounds.getZsize()==225,"Bounds");
            BlockPos probe=orient(new BlockPos(-29,0,-96),job);
            check(!world.noCollision(new AABB(probe).deflate(.02))&&world.noCollision(new AABB(CENTER).deflate(.02)),"Oriented shell "+front+" mirror="+flip);
            mark("physical_"+front+"_"+flip+"_ms",(System.nanoTime()-started)/1e6);
            machine.onStructureInvalid();
        }finally{lock.unlock();}
        world.removeBlock(control,false);
}
}
