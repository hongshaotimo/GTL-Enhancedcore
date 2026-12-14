package com.gtl.enhancedcore.audit;

import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.PartAbility;
import com.gregtechceu.gtceu.api.machine.trait.NotifiableEnergyContainer;
import com.gregtechceu.gtceu.api.misc.EnergyContainerList;
import com.gregtechceu.gtceu.common.machine.multiblock.part.ItemBusPartMachine;
import com.gtl.enhancedcore.client.renderer.MachineShaders;
import com.gtl.enhancedcore.common.machine.CausalityTerminalMachine;
import com.gtl.enhancedcore.common.machine.GTLEnhancedcoreMachines;
import com.gtl.enhancedcore.common.structure.CausalityShell;
import com.gtl.enhancedcore.common.structure.DraconicVolumes;
import com.gtl.enhancedcore.common.structure.StructureData;
import com.lowdragmc.lowdraglib.misc.ItemStackTransfer;
import net.irisshaders.iris.Iris;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.components.Button;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;
import org.gtlcore.gtlcore.api.pattern.AdvancedBlockPattern;
import org.gtlcore.gtlcore.common.item.UltimateTerminalBehavior;

import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

/** The only forced values are in this fixture, after actual paid input admission. */
@Mod("enhancedcore_audit")
public final class CausalityClientChecks {
    private static final BlockPos CT = new BlockPos(0,61,-101), CENTER = CT.offset(0,94,101);
    private static final BlockPos WING = new BlockPos(171,-51,-46);
    private static final BlockPos INPUT = CT.offset(5,-1,0), OUTPUT = CT.offset(-5,-1,0);
    private static final String WORLD = "ct1-fixture";
    private interface Step { boolean run(Minecraft mc, Path dir) throws Exception; }
    private final ArrayDeque<Step> queue = new ArrayDeque<>();
    private CompletableFuture<Void> pending;
    private int state, age, stepLimit=700;
    private String last="title";
    private NotifiableEnergyContainer testPower;
    private long trialStart, trialEnergy;
    private UUID lastInstance;
    private boolean rejoining;
    private int rejoinWait;
    private final long[] intervals=new long[4096];
    private int count;
    private long frameTime;

    public CausalityClientChecks() {
        MinecraftForge.EVENT_BUS.addListener(this::tick);
        MinecraftForge.EVENT_BUS.addListener(this::frame);
    }

    private void tick(TickEvent.ClientTickEvent event) {
        if (event.phase!=TickEvent.Phase.END || state==4 || !Boolean.getBoolean("gtl.causality.audit")) return;
        var mc=Minecraft.getInstance();
        Path dir=mc.gameDirectory.toPath().toAbsolutePath().normalize();
        try {
            check(dir.startsWith(Path.of("C:/IDEA/GTL-Enhancedcore/_work/causality-ct1")) && Files.isRegularFile(dir.resolve("causality.marker")),"isolated only");
            if (state==0) {
                if (mc.getOverlay()!=null || mc.screen==null) return;
                check(mc.level==null && !Files.exists(dir.resolve("saves").resolve(WORLD)),"fresh world only");
                mc.createWorldOpenFlows().createFreshLevel(WORLD,new LevelSettings(WORLD,GameType.CREATIVE,false,Difficulty.PEACEFUL,
                        true,new GameRules(),WorldDataConfiguration.DEFAULT),new WorldOptions(1211L,false,false),
                        r -> r.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions());
                state=1;
                return;
            }
            if (rejoining && (mc.player==null || mc.getOverlay()!=null)) {
                if (++rejoinWait>2400) throw new AssertionError("rejoin did not open: "+mc.screen);
                if (mc.getOverlay()==null && mc.screen instanceof ConfirmScreen confirm
                        && confirm.getTitle().getContents() instanceof TranslatableContents text
                        && "selectWorld.backupQuestion.experimental".equals(text.getKey())) {
                    for (var child:confirm.children()) if (child instanceof Button button && button.active
                            && CommonComponents.GUI_PROCEED.equals(button.getMessage())) {
                        log("accepting Forge experimental warning for disposable fixture only");
                        button.onPress();return;
                    }
                }
                return;
            }
            if (mc.player==null || mc.getOverlay()!=null) return;
            if (state==1) {
                mc.setScreen(null); mc.options.hideGui=true;
                server(this::build);
                tour(Files.exists(dir.resolve("shader.marker")),Files.exists(dir.resolve("quick.marker")));
                state=2;
            }
            if (pending!=null) {
                if (!pending.isDone()) return;
                pending.join(); pending=null;
            }
            if (queue.isEmpty()) {
                Files.writeString(dir.resolve("causality.json"),"{\"status\":\"PASS\",\"scope\":\"CT-1 isolated integrated-server fixture\"}");
                state=4;mc.stop();return;
            }
            if (++age>stepLimit) throw new AssertionError("timeout after "+last+" remaining="+queue.size());
            if (queue.getFirst().run(mc,dir)) {queue.removeFirst();age=0;}
        } catch (Throwable failure) {failure.printStackTrace();state=4;mc.stop();}
    }

    private void tour(boolean shader,boolean quick) {
        waitFor("formed",mc -> machine(mc.level,CT)!=null && machine(mc.level,CT).isFormed());
        shot("desk",true,25);
        click(CT); click(INPUT); click(OUTPUT);
        full(-330); shot("idle",true,40);
        waitFor("one-shot interpolation bounds",mc -> {
            try {
                var cls=Class.forName("com.gtl.enhancedcore.client.renderer.CausalityModel");
                var sample=cls.getDeclaredMethod("oneShotFrame",long.class,float.class,float.class,int.class);
                sample.setAccessible(true);
                for (int seconds : new int[]{3,6}) for (float partial : new float[]{Math.nextDown(1f),1f}) {
                    int end=seconds*24;
                    float frame=(float)sample.invoke(null,seconds*20L-1,partial,1.2f,end);
                    check(frame>=end-1 && frame<end,"bounded final interpolation key");
                }
                log("failure/success final interpolation keys bounded");
            } catch (ReflectiveOperationException e) {throw new AssertionError(e);}
            return true;
        });
        server(p -> {
            var level=p.serverLevel(); var m=machine(level,CT);
            shell(level,m,CENTER.offset(WING));
            testPower=new NotifiableEnergyContainer(m,CausalityTerminalMachine.eut()*4000,0,0,0,0);
            power(m,true);
            ((ItemStackTransfer)get(m,"ghostSlots")).setStackInSlot(0,new ItemStack(Items.DIRT));
            ((ItemStackTransfer)get(m,"ghostSlots")).setStackInSlot(1,new ItemStack(Items.DIAMOND));
            invoke(m,"onGhostSlotsChanged");
            material(level,1);
            log("admission energy="+testPower.getEnergyStored()+" eut="+m.eut()+" parts="+get(m,"runPartsReady")+" available="+m.isRecipeLogicAvailable()+" diagnostic="+m.getDiagnostic()+" inputs="+input(level).getSlots());
        });
        waitFor("normal",mc -> active(mc)&&sequence(machine(mc.level,CT))==0);
        shot("active",true,45);
        server(p -> {
            var m=machine(p.serverLevel(),CT);
            check(input(p.serverLevel()).getStackInSlot(0).isEmpty(),"paid sample");
            for (int i=1;i<input(p.serverLevel()).getSlots();i++) check(input(p.serverLevel()).getStackInSlot(i).isEmpty(),"paid catalyst slot "+i);
            material(p.serverLevel(),1); // Next round is ready before RNG resolution.
            trialStart=m.getActiveStart();finish(m,false);
        });
        cue(1,1,"failure",18,48);
        waitFor("continuous during verdict",mc -> active(mc)&&machine(mc.level,CT).getActiveStart()>trialStart);
        server(p -> {var m=machine(p.serverLevel(),CT);check(output(p.serverLevel()).getStackInSlot(0).isEmpty(),"failure output");power(m,false);});
        waitFor("power loss no verdict",mc -> !active(mc)&&sequence(machine(mc.level,CT))==1);
        server(p -> {
            var level=p.serverLevel(); power(machine(level,CT),true);
            var out=output(level);for(int i=0;i<out.getSlots();i++)out.setStackInSlot(i,new ItemStack(Items.COBBLESTONE,64));
            material(level,1);
        });
        waitFor("third paid run",CausalityClientChecks::active);
        server(p -> finish(machine(p.serverLevel(),CT),true));
        queue.add((mc,dir) -> {
            if(age<34)return false;var m=machine(mc.level,CT);
            check(m.getProgressPercent()==100 && active(mc)&&sequence(m)==1,"blocked success must remain neutral");
            return true;
        });
        shot("blocked",false,12);
        server(p -> output(p.serverLevel()).setStackInSlot(0,ItemStack.EMPTY));
        cue(2,2,"success",31,104);
        server(p -> {
            var level=p.serverLevel();var m=machine(level,CT);
            check(output(level).getStackInSlot(0).is(Items.DIAMOND) && output(level).getStackInSlot(0).getCount()==1,"one actual output");
            check(sequence(m)==2,"one each");
        });
        full(-1110);
        waitFor("client controller unloaded",mc -> DraconicVolumes.of(mc.level).terminals().length==0);
        queue.add((mc,dir) -> age>=125);
        full(-455);
        waitFor("client controller returned",mc -> machine(mc.level,CT)!=null && machine(mc.level,CT).isFormed());
        queue.add((mc,dir) -> {
            var m=machine(mc.level,CT);
            check(sequence(m)==2 && mc.level.getGameTime()-m.getVerdictTick()>=120 && m.getActiveStart()<0,"expired event survives without restart");
            return true;
        });
        shot("far-return",true,45);
        if(shader) {
            queue.add((mc,dir) -> {
                var config=Iris.getIrisConfig();config.setShadersEnabled(true);config.save();Iris.reload();return true;
            });
            waitFor("BSL",mc -> age>40 && MachineShaders.shaderPack());
            shot("pack-far",true,45);
            full(-330);shot("pack-idle",true,40);
            server(p -> {output(p.serverLevel()).setStackInSlot(0,ItemStack.EMPTY);material(p.serverLevel(),1);});
            waitFor("pack active",CausalityClientChecks::active);shot("pack-active",true,45);
            server(p -> finish(machine(p.serverLevel(),CT),false));cue(3,1,"pack-failure",25,48);
            server(p -> material(p.serverLevel(),1));waitFor("pack second active",CausalityClientChecks::active);
            if (quick) {
                server(p -> finish(machine(p.serverLevel(),CT),true));cue(4,2,"pack-success",40,104);
            } else {
                server(p -> {
                    var m=machine(p.serverLevel(),CT);
                    check(m.getActiveStart()>=0,"paid before forcing result");
                    trialStart=m.getActiveStart();
                    trialEnergy=testPower.getEnergyStored()+(int)get(m,"progress")*m.eut();
                    set(m,"pendingSuccess",true);
                });
                stepLimit=2350;
                cue(4,2,"pack-success",40,104);
                server(p -> {
                    var m=machine(p.serverLevel(),CT);
                    long ticks=m.getVerdictTick()-trialStart;
                    long paid=trialEnergy-testPower.getEnergyStored();
                    // World time can include ticks skipped during rebinding or a throttled server cycle.
                    check(ticks>=CausalityTerminalMachine.RUN_TICKS
                            && paid==CausalityTerminalMachine.RUN_TICKS*m.eut(),"full paid 2000-tick run: wall="+ticks+" energy="+paid);
                    check(output(p.serverLevel()).getStackInSlot(0).is(Items.DIAMOND),"full run output");
                    log("full paid round worldTicks="+ticks+" EU="+paid+" paidTicks="+(paid/m.eut()));
                });
            }
        }
        int lastSequence=shader?4:2;
        queue.add((mc,dir) -> {
            if (age<130) return false;
            var m=machine(mc.level,CT);
            lastInstance=((CompoundTag)get(m,"verdict")).getUUID("instance");
            rejoining=true;rejoinWait=0;
            mc.level.disconnect();mc.clearLevel();mc.setScreen(new TitleScreen());
            mc.createWorldOpenFlows().loadLevel(mc.screen,WORLD);
            return true;
        });
        waitFor("save reopened and client tracking",mc -> {
            var m=machine(mc.level,CT);
            if (m==null || !m.isFormed() || sequence(m)==0) return false;
            var snapshot=(CompoundTag)get(m,"verdict");
            check(sequence(m)==lastSequence && lastInstance.equals(snapshot.getUUID("instance"))
                    && mc.level.getGameTime()-m.getVerdictTick()>=120 && m.getActiveStart()<0,"persisted expired result must not restart");
            rejoining=false;
            log("world reopened: same expired event #"+lastSequence);
            stepLimit=700;
            return true;
        });
        shot("rejoined",false,45);
        server(p -> rotate(p.serverLevel()));
    }

    private void build(ServerPlayer player) {
        var world=player.serverLevel();var definition=GTLEnhancedcoreMachines.getCausalityTerminal();
        world.setDayTime(4000);
        world.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false,world.getServer());
        player.getAbilities().flying=true;player.onUpdateAbilities();
        player.connection.teleport(.5,60,-110,0,0);
        for(int x=-8;x<=8;x++)for(int z=-8;z<=8;z++)world.setChunkForced(x,z,true);
        world.setBlockAndUpdate(CT,definition.defaultBlockState());
        var m=machine(world,CT);m.setFrontFacing(Direction.NORTH);
        var shape=definition.getMatchingShapes().getFirst().getBlocks();
        check(shape.length==209 && shape[0].length==185 && shape[0][0].length==191,"GT preview dimensions");
        long begin=System.nanoTime();
        AdvancedBlockPattern.getAdvancedBlockPattern(m.getPattern()).autoBuild(player,m.getMultiblockState(),new UltimateTerminalBehavior.AutoBuildSetting());
        log("autoBuild returned ms="+((System.nanoTime()-begin)/1e6));
        // Verify auto-build populated every fixed coordinate before selecting the actual X options.
        var cells=layout();int checked=0;
        for(var cell:cells.entrySet()) if(cell.getValue()!='C' && cell.getValue()!='X') {
            check(!world.getBlockState(cell.getKey()).isAir(),"autobuild missing fixed cell "+cell.getKey());checked++;
        }
        log("GT preview and autobuild fixed cells="+checked);
        for(var cell:cells.entrySet())if(cell.getValue()=='X')world.setBlockAndUpdate(cell.getKey(),block("gtceu:high_power_casing"));
        place(world,INPUT,block("gtceu:iv_input_bus"));place(world,OUTPUT,block("gtceu:iv_output_bus"));
        place(world,CT.offset(11,-1,0),PartAbility.INPUT_LASER.getAllBlocks().iterator().next().defaultBlockState());
        var lock=m.getPatternLock();lock.lock();
        try {check(m.checkPattern(),"north predicate "+m.getMultiblockState().error);}
        finally {lock.unlock();}
    }

    private static Map<BlockPos,Character> layout() {
        var cells=new HashMap<BlockPos,Character>();
        try {
            var data=StructureData.read(StructureData.class.getResourceAsStream("/data/gtl_enhancedcore/structures/causality_terminal.pattern.gz"));
            int[] z={190};data.forEachAisle(rows -> {
                for(int y=0;y<rows.length;y++) for(int x=0;x<rows[y].length();x++) {
                    char c=rows[y].charAt(x);if(c!=' ')cells.put(CT.offset(104-x,y-5,z[0]),c);
                }
                z[0]--;
            });
        } catch(java.io.IOException e){throw new java.io.UncheckedIOException(e);}
        check(cells.size()==188607 && cells.get(CT)=='C',"exact delivered layout");
        return cells;
    }

    private void rotate(ServerLevel world) {
        Map<BlockPos,BlockState> cells=new HashMap<>();
        layout().forEach((pos,c) -> cells.put(pos.subtract(CENTER),world.getBlockState(pos)));
        Rotation old=Rotation.NONE;boolean prevMirror=false;
        for(var turn:Rotation.values()) for(boolean mirror:new boolean[]{false,true}) {
            if(turn==Rotation.NONE && !mirror)continue;
            for(var pos:cells.keySet())world.setBlock(CENTER.offset(transform(pos,old,prevMirror)),Blocks.AIR.defaultBlockState(),18);
            var control=CENTER.offset(transform(CT.subtract(CENTER),turn,mirror));
            for(var cell:cells.entrySet())world.setBlock(CENTER.offset(transform(cell.getKey(),turn,mirror)),cell.getValue().rotate(turn),18);
            var m=machine(world,control);m.setFrontFacing(turn.rotate(Direction.NORTH));m.setFlipped(mirror);
            var lock=m.getPatternLock();lock.lock();
            try {
                check(m.checkPattern() && m.isFlipped()==mirror,"rotate "+turn+" mirror "+mirror);
                m.onStructureFormed();
                var wing=CENTER.offset(transform(WING,turn,mirror));
                shell(world,m,wing);
                m.onStructureInvalid();DraconicVolumes.of(world).update();
                check(world.noCollision(new AABB(wing).deflate(.05)),"disassembled shell");
                log("formed + shell + invalid rotated="+turn+" mirror="+mirror);
            } finally {lock.unlock();}
            old=turn;prevMirror=mirror;
        }
    }

    private static BlockPos transform(BlockPos pos,Rotation turn,boolean mirror) {
        return (mirror ? new BlockPos(-pos.getX(),pos.getY(),pos.getZ()) : pos).rotate(turn);
    }

    private static void shell(ServerLevel level,CausalityTerminalMachine machine,BlockPos wing) {
        check(CausalityShell.placement(machine).origin().equals(CENTER),"aligned work center");
        var volumes=DraconicVolumes.of(level);volumes.track(machine);volumes.update();
        check(level.isEmptyBlock(wing) && volumes.intersects(new AABB(wing)) && !level.noCollision(new AABB(wing).deflate(.05)),"wing shell "+wing);
        check(level.noCollision(new AABB(CENTER).inflate(1)),"projection has collision");
        for(int x:new int[]{-11,-8,-5,0,5,8,11}) for(int y:x==0 ? new int[]{0} : new int[]{-1,1}) {
            var placement=CausalityShell.placement(machine);
            var front=placement.z();var pos=BlockPos.of(placement.pos(x,y-94,-102));
            check(level.noCollision(new AABB(pos).expandTowards(-front.getX()*15,-front.getY()*15,-front.getZ()*15).deflate(.02)),"port shell "+pos);
        }
    }

    private void power(CausalityTerminalMachine m,boolean on) {
        testPower.setEnergyStored(on?testPower.getEnergyCapacity():0);
        set(m,"energyContainer",new EnergyContainerList(List.of(testPower)));
    }

    private static void finish(CausalityTerminalMachine m,boolean success) {
        check(m.getActiveStart()>=0,"must already be paid and running");
        set(m,"pendingSuccess",success);set(m,"progress",CausalityTerminalMachine.RUN_TICKS-1);
    }

    private static void material(Level level,int samples) {
        var in=input(level);in.setStackInSlot(0,new ItemStack(Items.DIRT,samples));
        var fish=ForgeRegistries.ITEMS.getValue(CausalityTerminalMachine.FISHBIG_ID);
        check(fish!=null && fish!=Items.AIR,"registered fishbig");
        int left=CausalityTerminalMachine.FISHBIG_COST, limit=new ItemStack(fish).getMaxStackSize();
        for(int i=1;i<in.getSlots();i++) {
            int n=Math.min(left,limit);in.setStackInSlot(i,n==0?ItemStack.EMPTY:new ItemStack(fish,n));left-=n;
        }
        check(left==0,"fixture bus holds catalyst");
    }

    private static com.gregtechceu.gtceu.api.machine.trait.NotifiableItemStackHandler input(Level level) {return ((ItemBusPartMachine)MetaMachine.getMachine(level,INPUT)).getInventory();}
    private static com.gregtechceu.gtceu.api.machine.trait.NotifiableItemStackHandler output(Level level) {return ((ItemBusPartMachine)MetaMachine.getMachine(level,OUTPUT)).getInventory();}
    private static CausalityTerminalMachine machine(Level level,BlockPos pos) {return (CausalityTerminalMachine)MetaMachine.getMachine(level,pos);}
    private static boolean active(Minecraft mc) {return machine(mc.level,CT).getActiveStart()>=0;}
    private static long sequence(CausalityTerminalMachine m) {return ((CompoundTag)get(m,"verdict")).getLong("sequence");}
    private static void place(ServerLevel level,BlockPos pos,BlockState state) {
        level.setBlockAndUpdate(pos,state);MetaMachine.getMachine(level,pos).setFrontFacing(Direction.NORTH);
    }
    private static BlockState block(String id) {return ForgeRegistries.BLOCKS.getValue(new ResourceLocation(id)).defaultBlockState();}

    private void full(double z) { move(new Vec3(.5,184,z+.5),Vec3.atCenterOf(CENTER)); }
    private void move(Vec3 eye,Vec3 target) {
        var d=target.subtract(eye);
        float yaw=(float)Math.toDegrees(Math.atan2(-d.x,d.z)),pitch=(float)-Math.toDegrees(Math.atan2(d.y,d.horizontalDistance()));
        server(p -> p.connection.teleport(eye.x,eye.y-p.getEyeHeight(),eye.z,yaw,pitch));
    }
    private void click(BlockPos pos) {
        move(Vec3.atCenterOf(pos.north(4)),Vec3.atCenterOf(pos));
        waitFor("click ray "+pos,mc -> {
            if(age<15)return false;
            var ray=mc.player.pick(5,1,false);
            check(ray instanceof BlockHitResult && ((BlockHitResult)ray).getBlockPos().equals(pos) && ((BlockHitResult)ray).getDirection()==Direction.NORTH,"north access "+pos);
            mc.gameMode.useItemOn(mc.player,InteractionHand.MAIN_HAND,(BlockHitResult)ray);return true;
        });
        waitFor("menu opened "+pos,mc -> {
            if(age<15 || mc.screen==null)return false;
            log("opened "+pos+" "+mc.screen.getClass().getSimpleName());mc.player.closeContainer();return true;
        });
    }
    private void cue(long seq,int kind,String name,int early,int late) {
        for(int at:new int[]{early,late}) queue.add((mc,dir) -> {
            var m=machine(mc.level,CT);long elapsed=mc.level.getGameTime()-m.getVerdictTick();
            if(sequence(m)!=seq || m.getVerdictKind()!=kind || elapsed<at)return false;
            check(elapsed<(kind==1?60:120),"late verdict capture "+name+" "+elapsed);
            save(mc,dir,name+"-"+at);log(name+" event #"+seq+" age="+elapsed+" active="+active(mc));return true;
        });
    }
    private void shot(String name,boolean timed,int after) {
        queue.add((mc,dir) -> {
            if(age<after)return false;
            if(timed && frameTime==0){count=0;frameTime=System.nanoTime();return false;}
            if(timed && (age<after+45 || count<30))return false;
            frameTime=0;save(mc,dir,name);
            if(timed){Arrays.sort(intervals,1,count);log(String.format(Locale.ROOT,"frame %s median=%.3f p95=%.3f n=%d",name,intervals[count/2]/1e6,intervals[(int)((count-1)*.95)]/1e6,count-1));}
            return true;
        });
    }
    private void frame(TickEvent.RenderTickEvent ev) {
        if(ev.phase!=TickEvent.Phase.END || frameTime==0 || count==intervals.length)return;
        long next=System.nanoTime();intervals[count++]=next-frameTime;frameTime=next;
    }
    private void server(Consumer<ServerPlayer> work) {
        queue.add((mc,dir) -> {
            var server=mc.getSingleplayerServer();var id=mc.player.getUUID();
            pending=CompletableFuture.runAsync(() -> work.accept(server.getPlayerList().getPlayer(id)),server);return true;
        });
    }
    private void waitFor(String label,java.util.function.Predicate<Minecraft> condition) {
        queue.add((mc,dir) -> {last=label;return condition.test(mc);});
    }
    private void save(Minecraft mc,Path dir,String name) throws java.io.IOException {
        last=name;try(var image=Screenshot.takeScreenshot(mc.getMainRenderTarget())){image.writeToFile(dir.resolve(name+".png"));}
        log("shot "+name+" eye="+mc.gameRenderer.getMainCamera().getPosition()+" BSL="+MachineShaders.shaderPack());
    }
    private static Field field(Object o,String name)throws Exception {
        for(Class<?> t=o.getClass();t!=null;t=t.getSuperclass())try{var f=t.getDeclaredField(name);f.setAccessible(true);return f;}catch(NoSuchFieldException ignored){}
        throw new NoSuchFieldException(name);
    }
    private static Object get(Object o,String name) {try{return field(o,name).get(o);}catch(Exception e){throw new AssertionError(e);}}
    private static void set(Object o,String name,Object v) {try{field(o,name).set(o,v);}catch(Exception e){throw new AssertionError(e);}}
    private static void invoke(Object o,String name) {try{var m=o.getClass().getDeclaredMethod(name);m.setAccessible(true);m.invoke(o);}catch(Exception e){throw new AssertionError(e);}}
    private static void log(String line){System.out.println("CT1 "+line);}
    private static void check(boolean value,String text){if(!value)throw new AssertionError(text);}
}
