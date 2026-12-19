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
import com.gtl.enhancedcore.client.renderer.AstrographRenderer;
import com.gtladd.gtladditions.common.machine.multiblock.controller.ArcanicAstrograph;
import com.gtladd.gtladditions.common.machine.multiblock.controller.module.ArcanicArmillary;
import com.gtladd.gtladditions.common.recipe.GTLAddRecipesTypes;
import com.gtladd.gtladditions.common.items.GTLAddItems;
import com.gregtechceu.gtceu.api.data.chemical.ChemicalHelper;
import org.gtlcore.gtlcore.api.data.tag.GTLTagPrefix;
import com.gtl.enhancedcore.common.structure.DraconicVolumes;
import com.gtl.enhancedcore.common.structure.AstrographShell;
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

import java.math.BigInteger;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

/** Only packaged in the disposable muted Forge test profile. Never opens a saved world. */
@Mod("enhancedcore_audit")
public final class AstrographClientChecks {
    private static final BlockPos CENTER = new BlockPos(0, 148, 0);
    private static final BlockPos CONTROL = CENTER.offset(0,-90,-95);
    private static final BlockPos INPUT = CENTER.offset(-49,-96,-95);
    private static final BlockPos PROBE = CENTER.offset(-2,-89,-96);
    private static final String WORLD = "aa1-fixture";
    private final Map<String,Object> results = Collections.synchronizedMap(new LinkedHashMap<>());
    private MEOutputBusPartMachineAccessor itemOut;
    private MEOutputHatchPartMachineAccessor fluidOut;
    private volatile boolean compressionTest, observedCompression, completedCompression;
    private boolean startedCompression;
    private boolean incomplete;
    private final List<BlockPos> ports = new ArrayList<>();
    private final long[] intervals = new long[360];
    private final List<BlockPos> moving = new ArrayList<>();
    private final BitSet initialMask = new BitSet();
    private ArcanicAstrograph controller;
    private ItemBusPartMachine input;
    private FluidHatchPartMachine h2, he, cosmos;
    private int stage, age, samples;
    private long previous, start, hiddenStart;
    private static final BlockPos SECOND = CONTROL.east(336);
    private net.minecraft.world.entity.item.ItemEntity astralDrop;
    private CompletableFuture<Void> pending;
    private Path dir;
    private Object oldModel;
    private PatternPreviewWidget preview;
    private LazyMultiblockPreviewWidget lazy;
    private volatile boolean consumed, delivered;
    private volatile String serverFailure;
    private volatile int duration;
    private volatile long gas;
    private boolean testPower;
    private BlockPos breakAt;
    private BlockState repair;
    private UUID owner;

    public AstrographClientChecks() {
        MinecraftForge.EVENT_BUS.addListener(this::tick);
        MinecraftForge.EVENT_BUS.addListener(this::render);
        MinecraftForge.EVENT_BUS.addListener(this::serverTick);
    }

    private void mark(String label, Object value) {
        results.put(label, value);
        System.out.println("[AA1] " + label + " = " + value);
    }

    private static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }

    private void finish(Minecraft mc, String status) {
        stage = -1;
        mark("status", status);
        try { Files.writeString(dir.resolve("aa1.json"), new GsonBuilder().setPrettyPrinting().create().toJson(results)); }
        catch (Exception e) { e.printStackTrace(); }
        mc.stop();
    }

    private void next() { ++stage; age=0; previous=0; samples=0; System.out.println("[AA1] stage " + stage); }
    private void server(Minecraft mc, Consumer<ServerPlayer> job) {
        var server=mc.getSingleplayerServer(); var id=mc.player.getUUID();
        pending=CompletableFuture.runAsync(() -> job.accept(server.getPlayerList().getPlayer(id)),server);
    }
    private static Object rendererField(String name) throws Exception {
        var field=AstrographRenderer.class.getDeclaredField(name); field.setAccessible(true); return field.get(null);
    }
    private void shot(Minecraft mc,String name) throws Exception {
        try (var image=Screenshot.takeScreenshot(mc.getMainRenderTarget())) {image.writeToFile(dir.resolve(name+".png"));}
        System.out.println("[AA1] screenshot "+name+" camera="+mc.gameRenderer.getMainCamera().getPosition());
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
        if(e.phase!=TickEvent.Phase.END || stage<0 || !Boolean.getBoolean("gtl.aa1.audit")) return;
        var mc=Minecraft.getInstance(); dir=mc.gameDirectory.toPath().toAbsolutePath().normalize();
        if(!dir.startsWith(Path.of("C:/IDEA/GTL-Enhancedcore/_work/aa1-20261215")) || !Files.isRegularFile(dir.resolve("aa1.marker"))) return;
        try {
            if(stage==0) {
                if(mc.getOverlay()!=null || mc.screen==null) return;
                check(mc.level==null && !Files.exists(dir.resolve("saves").resolve(WORLD)), "Not a fresh client");
                var def=(MultiblockMachineDefinition)GTRegistries.MACHINES.get(AstrographShell.ID);
                var grid=((BlockPatternAccessor)def.getPatternFactory().get()).gtlEnhancedcore$getBlockMatches();
                boolean nativeMode=Boolean.getBoolean("gtl.aa1.original");
                check(AstrographShell.enabled()!=nativeMode, "Structure switch");
                mark("livePatternAxis",List.of(grid.length,grid[0].length,grid[0][0].length));
                if(nativeMode)check(grid.length==33&&grid[0].length==33&&grid[0][0].length==33,"Native dimensions");
                else check(grid.length==191&&grid[0].length==213&&grid[0][0].length==321,"Wrong AA-1 dimensions");
                if(nativeMode){
                    check(rendererField("hardware")==null && rendererField("cosmos")==null, "Unexpected AA-1 shaders");
                    var shape=def.getMatchingShapes().getFirst().getBlocks();
                    check(shape.length==33 && shape[0].length==33 && shape[0][0].length==33,"Native preview");
                    mark("nativePreviewNoReplacement",true);finish(mc,"PASS");return;
                }
                check(rendererField("hardware")!=null && rendererField("cosmos")!=null,"Missing either AA-1 shader");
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
            var shell=volumes.charts().length==1?volumes.charts()[0]:null;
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
                    server(mc,p->p.connection.teleport(126.5,196,-246.5,27,9));stage=22;age=0;
                }
                case 22 -> {
                    if(age<55)return;
                    shot(mc,"01b-three-quarter");
                    server(mc,p->{p.serverLevel().setDayTime(18000);p.connection.teleport(.5,156,-263,0,1);});
                    stage=23;age=0;
                }
                case 23 -> {
                    if(age<60)return;
                    shot(mc,"01c-night");
                    server(mc,p->{p.serverLevel().setDayTime(4000);p.connection.teleport(.5,58.5-p.getEyeHeight(),-98.5,0,0);});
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
                    server(mc,p->p.connection.teleport(-48.5,52.5-p.getEyeHeight(),-98.5,0,0));next();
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
                    server(mc,p->{p.connection.teleport(.5,59,-102,0,-43);supply(p);});next();
                }
                case 7 -> {
                    if(age==64)shot(mc,"04-looking-up");
                    if(age>920) {
                        mark("powerStall",gas); incomplete=true;
                        server(mc,p->p.connection.teleport(.5,152,-220,0,0));
                        stage=11;next();return;
                    }
                    if(!ready || !consumed || !shell.machine.getRecipeLogic().isWorking() || age<64)return;
                    if(age%12==0 || age==64)mark("response",List.of(shell.drive(),shell.clock.driving(mc.level.getGameTime()),shell.clock.arrays(),shell.machine.getRecipeLogic().isWorking()));
                    if(shell.drive()<1 && age<105)return;
                    if(shell.drive()<1){mark("activeDriveFailed",true);incomplete=true;}
                    mark("activeDuration",duration);mark("driveAtWork",shell.drive());
                    server(mc,p->p.connection.teleport(.5,152,-220,0,0));next();
                }
                case 8 -> {
                    if(age<80)return;
                    shot(mc,"05-active");stats("activeFrames");
                    server(mc,p->controller.setWorkingEnabled(false));next();
                }
                case 9 -> {
                    if(!ready || age<50 || shell.machine.getRecipeLogic().isWorking())return;
                    if(shell.drive()!=0 && age<85)return;
                    check(shell.drive()==0,"Residual glow after stop "+shell.drive());
                    mark("suspendedDriveCleared",true);shot(mc,"06-stopped");
                    server(mc,p->{controller.setWorkingEnabled(true);p.connection.teleport(.5,155,-78,0,0);});next();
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
                    check(shell.drive()==0 && shell.compression()==0 && shell.population()==0,"Quality 0 did not reset response");
                    quality(1); server(mc,p->p.connection.teleport(.5,152,-220,0,0));stage=24;age=0;
                }
                case 24 -> {
                    if(GalaxyEffectSettings.quality()!=1 || age<52 || !ready)return;
                    shot(mc,"08b-reduced");stats("reducedFrames");quality(2);stage=11;next();
                }
                case 12 -> {
                    if(GalaxyEffectSettings.quality()!=2 || age<60 || !ready || (!delivered&&!incomplete&&age<720))return;
                    if(!delivered)incomplete=true;
                    if(delivered&&!compressionTest){
                        server(mc,this::compress);stage=25;age=0;return;
                    }
                    oldModel=rendererField("model");start=System.nanoTime();
                    pending=mc.reloadResourcePacks();next();
                }
                case 25 -> {
                    if(!ready || age<55)return;
                    if(age%100==0)mark("compressionProgress",List.of(shell.drive(),shell.compression(),shell.population(),shell.clock.arrays(),shell.clock.compressing(mc.level.getGameTime())));
                    if(!observedCompression && shell.compression()>.95f && shell.drive()>.99f && shell.population()>.01f){
                        mark("compressionSynced",List.of(shell.drive(),shell.compression(),shell.population(),shell.clock.arrays()));
                        shot(mc,"08c-compression");observedCompression=true;
                    }
                    if(!completedCompression && age<940)return;
                    if(!completedCompression||!observedCompression){mark("compressionFailed",true);incomplete=true;}
                    else if(shell.drive()>0||shell.compression()>0)return;
                    stage=12;age=0;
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
                    var base=retained.stream().map(p->MetaMachine.getMachine(world,p)).filter(ArcanicAstrograph.class::isInstance)
                            .map(ArcanicAstrograph.class::cast).findFirst().orElseThrow();
                    int clearance=((FormedMachinePreview.SceneAccess)scene.getRenderer()).enhanced$modelClearance();
                    mark("jeiAndSettleMs",(System.nanoTime()-start)/1e6);mark("jeiBlocks",retained.size()); mark("jeiClearance",clearance);
                    check(base.isFormed() && base.getDefinition().getId().equals(AstrographShell.ID) && retained.size()==274588 && clearance==11,"JEI model/geometry");
                    shot(mc,"10-jei");mc.setScreen(null);
                    server(mc,this::armillary);stage=26;age=0;
                }
                case 26 -> {
                    if(age<35)return;
                    server(mc,this::secondChart);next();
                }
                case 27 -> {
                    if(age<125)return;
                    int live=(int)Arrays.stream(volumes.charts()).filter(s->s.layout()!=null&&s.machine.isFormed()).count();
                    if(live!=2&&age<240)return;
                    mark("clientCharts",live);
                    if(live!=2)incomplete=true;
                    stats("twoChartFrames");shot(mc,"11-two-charts");
                    server(mc,p->p.connection.teleport(168.5,158,-291,180,0));next();
                }
                case 28 -> {
                    if(age<25)return;
                    if(hiddenStart==0)hiddenStart=(Long)rendererField("lastDraw");
                    if(age<82)return;
                    boolean culled=hiddenStart==(Long)rendererField("lastDraw")&&volumes.charts().length==2;
                    if(!culled)incomplete=true;
                    mark("frustumCullsBothLoaded",culled);
                    server(mc,p->{
                        p.serverLevel().removeBlock(SECOND,false);
                        p.connection.teleport(.5,156,-190,0,1);
                        if(Boolean.getBoolean("gtl.aa1.rotate"))prepareRotation(p);else p.serverLevel().removeBlock(CONTROL,false);
                    });
                    stage=16;next();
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

    private void quality(int value)throws Exception {
        Files.writeString(dir.resolve("config/GTL-Enhancedcore/galaxy_effects.properties"),"quality="+value+"\n");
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
                check(w==(i<=1||i==3?3072:4096)&&h==(i<=1||i==4?2048:i==3?3072:4096),"AA-1 texture dimensions "+i);
                if(i>=2)check(org.lwjgl.opengl.GL11.glGetTexLevelParameteri(target,i==3?11:12,org.lwjgl.opengl.GL11.GL_TEXTURE_WIDTH)==1,"Missing mip chain "+i);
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
        var def=(MultiblockMachineDefinition)GTRegistries.MACHINES.get(AstrographShell.ID);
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
        player.getAbilities().flying=true;player.onUpdateAbilities();player.connection.teleport(.5,156,-263,0,1);
        var def=(MultiblockMachineDefinition)GTRegistries.MACHINES.get(AstrographShell.ID);
        world.setBlockAndUpdate(CONTROL,def.defaultBlockState());
        controller=(ArcanicAstrograph)MetaMachine.getMachine(world,CONTROL);
        controller.onMachinePlaced(player,def.asStack()); owner=player.getUUID();
        check(((HarmonyMachineAccessor)(Object)controller).getUserid().equals(owner),"Wireless identity");
        mark("originalLogic",controller.getRecipeLogic().getClass().getName());
        check(controller.getRecipeLogic().getClass().getName().endsWith("ArcanicAstrographRecipeLogic"),"Original logic");
        var lock=controller.getPatternLock();lock.lock();
        try{
            if(controller.getFrontFacing()!=Direction.NORTH)controller.setFrontFacing(Direction.NORTH);
            for(int x=-10;x<=10;x++)for(int z=-8;z<=6;z++)world.setChunkForced(x,z,true);
            long t=System.nanoTime();
            var shape=def.getMatchingShapes().getFirst().getBlocks();
            check(shape.length*shape[0].length*shape[0][0].length==13_059_243,"Preview dimensions");
            mark("shapeMs",(System.nanoTime()-t)/1e6);
            t=System.nanoTime();
            AdvancedBlockPattern.getAdvancedBlockPattern(controller.getPattern()).autoBuild(player,controller.getMultiblockState(),
                    new UltimateTerminalBehavior.AutoBuildSetting());
            mark("autoBuildMs",(System.nanoTime()-t)/1e6);
            var volumes=DraconicVolumes.of(world);
            int[] z={95}, cells={0};
            try(var stream=StructureData.class.getResourceAsStream("/data/gtl_enhancedcore/structures/gtl/arcanic_astrograph.pattern.gz")){
                StructureData.read(stream).forEachAisle(rows->{
                    for(int y=0;y<213;y++)for(int x=0;x<321;x++){
                        char c=rows[y].charAt(x);if(c==' ')continue;
                        BlockPos pos=CENTER.offset(160-x,y-100,z[0]);
                        if(c=='#')ports.add(pos);
                        if(c=='@')check(pos.equals(CONTROL),"Unexpected main position");
                        if(c=='A'&&pos.distSqr(CONTROL)<110){breakAt=pos;repair=world.getBlockState(pos);}
                        if(world.isEmptyBlock(pos))throw new AssertionError("Missing autobuilt block "+pos+" symbol="+c);
                        cells[0]++;
                    }
                    z[0]--;
                });
            }catch(java.io.IOException e){throw new IllegalStateException(e);}
            check(cells[0]==274588 && ports.size()==288,"Live occupied cells and ports");
            mark("autoBuiltOccupied",cells[0]);mark("candidatePorts",ports.size());
            var fallback=ForgeRegistries.BLOCKS.getValue(new ResourceLocation("gtlcore:dimensionally_transcendent_casing")).defaultBlockState();
            for(var pos:ports){
                world.setBlockAndUpdate(pos,fallback);
                for(int step=1;step<=12;step++)check(world.isEmptyBlock(pos.relative(pos.getZ()<0?Direction.NORTH:Direction.SOUTH,step)), "Blocked port "+pos);
            }
            if(breakAt==null){breakAt=ports.get(ports.size()-1);repair=fallback;}
            check(ports.contains(INPUT),"No input on the specified face");
            input=(ItemBusPartMachine)part(world,INPUT,highest(GTMachines.ITEM_IMPORT_BUS));
            h2=(FluidHatchPartMachine)part(world,CENTER.offset(45,-96,-95),highest(GTLMachines.HUGE_FLUID_IMPORT_HATCH));
            he=(FluidHatchPartMachine)part(world,CENTER.offset(49,-96,-95),highest(GTLMachines.HUGE_FLUID_IMPORT_HATCH));
            cosmos=(FluidHatchPartMachine)part(world,CENTER.offset(-45,-96,-95),highest(GTLMachines.HUGE_FLUID_IMPORT_HATCH));
            var rear=ports.stream().filter(p->p.getZ()>0).toList();
            var first=rear.get(0);
            part(world,first,highest(GTMachines.ITEM_IMPORT_BUS));
            if(controller.isFormed())controller.onStructureInvalid();
            check(!controller.checkPattern(),"Second item input accepted");
            mark("rejectedDuplicateItemInput",true);
            world.setBlockAndUpdate(first,fallback);
            // Real ME output buffers with no voiding.
            itemOut=(MEOutputBusPartMachineAccessor)part(world,CENTER.offset(-45,-96,95),
                    GTRegistries.MACHINES.get(new ResourceLocation("gtceu:me_output_bus")));
            fluidOut=(MEOutputHatchPartMachineAccessor)part(world,CENTER.offset(45,-96,95),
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
            check(AstrographShell.placement(controller).origin().equals(CENTER),"Server center");
            check(!world.noCollision(new AABB(PROBE).deflate(.02))&&world.noCollision(new AABB(CENTER).deflate(.02)),"Air shell vs free optical center");
            for(BlockPos pos:ports){
                var state=world.getBlockState(pos);
                check(!volumes.hidden(pos.asLong(),state)&&volumes.collision(pos,state)==null,"Real parts unchanged");
            }
            mark("northServerCollision",true);
            // Sample one clockwork and three press layers against the server collision path.
            for(int x=-34;x<=34;x+=2)for(int y=-34;y<=34;y+=2)for(int dz=0;dz<12;dz++){
                var pos=dz<4 ? CENTER.offset(105+x,y-7,57+dz) : CENTER.offset(x,dz-58,y);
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
        WirelessEnergyManager.setUserEU(owner,BigInteger.TEN.pow(36));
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
    private void primeGas() {
        h2.tank.fill(GTMaterials.Hydrogen.getFluid(1_024_000_000L),false);
        he.tank.fill(GTMaterials.Helium.getFluid(1_024_000_000L),false);
        check(!h2.tank.getFluidInTank(0).isEmpty()&&!he.tank.getFluidInTank(0).isEmpty(),"Gas tank fill failed");
        mark("gasEach",h2.tank.getFluidInTank(0).getAmount());
    }

    private void compress(ServerPlayer player){
        compressionTest=true;
        var inv=input.getInventory();
        for(int i=0;i<inv.getSlots();i++)inv.setStackInSlot(i,ItemStack.EMPTY);
        input.getCircuitInventory().setStackInSlot(0,ItemStack.EMPTY);
        inv.setStackInSlot(0,GTLAddItems.INSTANCE.getBLACK_HOLE_SEED().asStack(64));
        inv.setStackInSlot(1,GTLAddItems.INSTANCE.getBLACK_HOLE_SEED().asStack(64));
        inv.setStackInSlot(2,GTLAddItems.INSTANCE.getBLACK_HOLE_SEED().asStack(16));
        inv.setStackInSlot(3,ChemicalHelper.get(GTLTagPrefix.nanoswarm,GTLMaterials.Eternity,64));
        inv.setStackInSlot(4,ChemicalHelper.get(GTLTagPrefix.nanoswarm,GTLMaterials.SpaceTime,64));
        inv.setStackInSlot(5,new ItemStack(Blocks.REPEATING_COMMAND_BLOCK,64));
        inv.setStackInSlot(6,GTLAddItems.INSTANCE.getASTRAL_ARRAY().asStack(16));
        cosmos.tank.drain(Integer.MAX_VALUE,false);
        cosmos.tank.fill(GTLMaterials.Miracle.getFluid(576_000L),false);
        primeGas();
        mark("compressionItems",storedCharges());
        mark("compressionFluid",cosmos.tank.getFluidInTank(0).toString());
        testPower=true;
    }

    private void secondChart(ServerPlayer player){
        var world=player.serverLevel();
        var def=(MultiblockMachineDefinition)GTRegistries.MACHINES.get(AstrographShell.ID);
        world.setBlockAndUpdate(SECOND,def.defaultBlockState());
        var other=(ArcanicAstrograph)MetaMachine.getMachine(world,SECOND);
        other.onMachinePlaced(player,def.asStack());
        var lock=other.getPatternLock();lock.lock();
        try{
            if(other.getFrontFacing()!=Direction.NORTH)other.setFrontFacing(Direction.NORTH);
            AdvancedBlockPattern.getAdvancedBlockPattern(other.getPattern()).autoBuild(player,other.getMultiblockState(),
                    new UltimateTerminalBehavior.AutoBuildSetting());
            if(!other.isFormed()){
                check(other.checkPattern(),"Second physical chart did not form");
                other.setFlipped(other.getMultiblockState().isNeededFlip());other.onStructureFormed();
            }
            var saved=com.gregtechceu.gtceu.api.pattern.MultiblockWorldSavedData.getOrCreate(world);
            saved.addMapping(other.getMultiblockState());saved.removeAsyncLogic(other);
            check(controller.isFormed()&&other.isFormed(),"Two concurrent machines");
            mark("twoFormed",true);
        }finally{lock.unlock();}
        player.connection.teleport(168.5,158,-291,0,1);
    }

    private void armillary(ServerPlayer player){
        var world=player.serverLevel();
        var pos=CONTROL.north(22);
        check(Arrays.equals(controller.getModuleScanPositions(),new BlockPos[]{pos}),"Unexpected armillary address");
        var def=GTRegistries.MACHINES.get(new ResourceLocation("gtladditions:arcanic_armillary"));
        world.setBlockAndUpdate(pos,def.defaultBlockState());
        var arm=(ArcanicArmillary)MetaMachine.getMachine(world,pos);
        arm.onMachinePlaced(player,def.asStack());
        var lock=arm.getPatternLock();lock.lock();
        try {
            arm.setFrontFacing(Direction.SOUTH);
            check(!arm.isValidHost(controller),"Reverse armillary matched");
            arm.setFrontFacing(Direction.NORTH);
            check(Arrays.equals(arm.getHostScanPositions(),new BlockPos[]{CONTROL})&&arm.isValidHost(controller),"Missing chart for armillary");
            mark("armillarySameFacing22",true);
            AdvancedBlockPattern.getAdvancedBlockPattern(arm.getPattern()).autoBuild(player,arm.getMultiblockState(),
                    new UltimateTerminalBehavior.AutoBuildSetting());
            if(!arm.isFormed()&&arm.checkPattern()){
                arm.setFlipped(arm.getMultiblockState().isNeededFlip());
                arm.onStructureFormed();
            }
            if(!arm.isFormed()){
                var error=arm.getMultiblockState().error;
                mark("armillaryNotFormed",error==null?"unknown":error.getErrorInfo().getString()+" "+error.getPos());
                incomplete=true;
            }else{
                check(arm.getHost()==controller&&controller.connectedArmillary()==arm,"Armillary did not connect after formation");
                mark("armillaryConnected",true);
                mark("armillaryUpkeep",arm.getUpkeepActive());
                arm.onStructureInvalid();
                check(controller.connectedArmillary()==null,"Dangling armillary");
                mark("armillaryDisconnected",true);
            }
        }finally{lock.unlock();}
        world.removeBlock(pos,false);
    }

    private void serverTick(TickEvent.LevelTickEvent event){
        if(!testPower || event.phase!=TickEvent.Phase.END || controller==null || event.level!=controller.getLevel())return;
        try{
            var logic=controller.getRecipeLogic();
            var a=(HarmonyMachineAccessor)(Object)controller;
            gas=a.getHydrogen();
            if(compressionTest) {
                if(controller.isRunningAstralCompression()){
                    if(event.level.getGameTime()%100==0){
                        var shell=DraconicVolumes.of(event.level).charts()[0];
                        mark("compressionServer",List.of(shell.clock.driving(event.level.getGameTime()),shell.clock.compressing(event.level.getGameTime()),shell.clock.arrays(),controller.getAstralArrayCount()));
                    }
                    if(!startedCompression){
                        mark("compressionStarted",logic.getLastRecipe().id+" ticks="+logic.getDuration());
                        mark("absorbedArrays",controller.getAstralArrayCount());
                        var method=controller.getAstralArrayCompression().getClass().getDeclaredMethod("getCompressionCenter");
                        method.setAccessible(true);
                        var at=(net.minecraft.world.phys.Vec3)method.invoke(controller.getAstralArrayCompression());
                        astralDrop=new net.minecraft.world.entity.item.ItemEntity(event.level,at.x,at.y,at.z,GTLAddItems.INSTANCE.getASTRAL_ARRAY().asStack(24));
                        astralDrop.setNoGravity(true);astralDrop.setDeltaMovement(0,0,0);astralDrop.setNeverPickUp();
                        check(event.level.addFreshEntity(astralDrop),"Unable to create native array drop");
                        mark("nativeCompressionPoint",at.toString());
                    }
                    startedCompression=true;
                }else if(startedCompression){
                    check(astralDrop!=null&&astralDrop.isRemoved(),"Native array collection failed");
                    mark("collectedAstralDrop",true);
                    completedCompression=true;
                    mark("compressionFinished",true);testPower=false;
                }else if(event.level.getGameTime()%80==0){
                    for(var recipe:event.level.getRecipeManager().getAllRecipesFor(GTLAddRecipesTypes.COMPRESSED_ASTRAL_ARRAY)){
                        mark("compressionPrereq",recipe.id+" hydrogen="+gas+" helium="+a.getHelium()+" input="+RecipeRunnerHelper.matchRecipeInput(controller,recipe)
                                +" output="+RecipeRunnerHelper.matchRecipeOutput(controller,recipe)+" status="+logic.getStatus());
                    }
                }
            }else if(!consumed){
                if(gas==0&&h2.tank.getFluidInTank(0).isEmpty()&&!charges)primeGas();
                if(gas==1_024_000_000L&&a.getHelium()==gas&&!charges){
                    cosmos.tank.fill(GTLMaterials.CosmicElement.getFluid(2_000_000_000L),false);
                    charge();
                }
                if(event.level.getGameTime()%100==0) {
                    mark("feed",gas+" he="+a.getHelium()+" oc="+a.getOc()+" working="+logic.isWorking()+" first="+input.getInventory().getStackInSlot(0));
                    if(charges)for(var r:event.level.getRecipeManager().getAllRecipesFor(GTLRecipeTypes.COSMOS_SIMULATION_RECIPES)){
                        System.out.println("[AA1] "+r.id+" input="+RecipeRunnerHelper.matchRecipeInput(controller,r)
                                +" output="+RecipeRunnerHelper.matchRecipeOutput(controller,r)
                                +" conditions="+r.checkConditions(logic).isSuccess()
                                +" balance="+WirelessEnergyManager.getUserEU(owner)+" cosmos="+cosmos.tank.getFluidInTank(0));
                    }
                }
                if(logic.isWorking() && logic.getLastRecipe()!=null){
                    var recipe=logic.getLastRecipe();
                    duration=logic.getDuration();
                    mark("startup",recipe.id+" duration="+duration+" gas="+gas);
                    check(recipe.recipeType==GTLRecipeTypes.COSMOS_SIMULATION_RECIPES&&gas==0&&a.getHelium()==0,"Unexpected gas/recipe");
                    var debit=BigInteger.TEN.pow(36).subtract(WirelessEnergyManager.getUserEU(owner));
                    mark("wirelessDebited",debit.toString());
                    mark("chargesRemaining",storedCharges());
                    check(debit.signum()>0,"No wireless charge");
                    consumed=true;
                }
            }else if(!delivered){
                if(event.level.getGameTime()%40==0){
                    var shell=DraconicVolumes.of(event.level).charts()[0];
                    System.out.println("[AA1] work progress="+logic.getProgress()+" status="+logic.getStatus()+" clock="+shell.clock.driving(event.level.getGameTime())+" fields="+shell.clock.getSyncStorage().getSyncFields().length);
                }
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
        int[] dz={95};
        try(var stream=StructureData.class.getResourceAsStream("/data/gtl_enhancedcore/structures/gtl/arcanic_astrograph.pattern.gz")){
            StructureData.read(stream).forEachAisle(rows->{
                for(int y=0;y<213;y++)for(int x=0;x<321;x++){
                    char c=rows[y].charAt(x);if(c==' '||c=='@')continue;
                    var d=new BlockPos(160-x,y-100,dz[0]);
                    cells.put(d,c=='#'?fallback:world.getBlockState(CENTER.offset(d)));
                }
                dz[0]--;
            });
        }catch(java.io.IOException e){throw new IllegalStateException(e);}
        check(cells.size()==274587,"North fixture");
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
        var def=(MultiblockMachineDefinition)GTRegistries.MACHINES.get(AstrographShell.ID);
        boolean flip=(job&1)!=0;
        long started=System.nanoTime();
        var front=job>=8?(job<10?Direction.UP:Direction.DOWN):Rotation.values()[job/2].rotate(Direction.NORTH);
        var control=orient(new BlockPos(0,-90,-95),job);
        var fixture=new HashSet<BlockPos>();
        for(var entry:cells.entrySet()){
            var pos=orient(entry.getKey(),job);fixture.add(pos);
            if(world.getBlockState(pos)!=entry.getValue())world.setBlock(pos,entry.getValue(),18);
        }
        for(BlockPos pos:placed)if(!fixture.contains(pos))world.setBlock(pos,Blocks.AIR.defaultBlockState(),18);
        placed=fixture;
        world.setBlockAndUpdate(control,def.defaultBlockState());
        var machine=(ArcanicAstrograph)MetaMachine.getMachine(world,control);
        var lock=machine.getPatternLock();lock.lock();
        try{
            if(machine.getFrontFacing()!=front)machine.setFrontFacing(front);
            if(machine.getUpwardsFacing()!=upwards)machine.setUpwardsFacing(upwards);
            machine.setFlipped(flip);
            check(machine.getPattern().checkPatternAt(machine.getMultiblockState(),control,front,
                    machine.getUpwardsFacing(),flip,false),"Physical pattern "+front+" mirror="+flip);
            machine.onStructureFormed();
            DraconicVolumes.of(world).update();
            var p=AstrographShell.placement(machine);
            check(machine.isFormed()&&p.origin().equals(CENTER),"Oriented center "+front);
            var bounds=AstrographShell.bounds(p);
            check(bounds.getXsize()*bounds.getYsize()*bounds.getZsize()==322*214*196,"Bounds");
            BlockPos probe=orient(new BlockPos(-2,-89,-96),job);
            check(!world.noCollision(new AABB(probe).deflate(.02))&&world.noCollision(new AABB(CENTER).deflate(.02)),"Oriented shell "+front+" mirror="+flip);
            mark("physical_"+front+"_"+flip+"_ms",(System.nanoTime()-started)/1e6);
            machine.onStructureInvalid();
        }finally{lock.unlock();}
        world.removeBlock(control,false);
}
}
