package com.gtl.enhancedcore.audit;

import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.common.data.GTMachines;
import com.gtl.enhancedcore.common.structure.DraconicModel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.registries.ForgeRegistries;
import com.gregtechceu.gtceu.api.machine.MultiblockMachineDefinition;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableElectricMultiblockMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.ItemBusPartMachine;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import com.gregtechceu.gtceu.api.machine.multiblock.PartAbility;
import com.gregtechceu.gtceu.api.machine.trait.RecipeLogic;
import com.gregtechceu.gtceu.api.registry.GTRegistries;
import com.gregtechceu.gtceu.integration.jei.multipage.MultiblockInfoCategory;
import com.gtl.enhancedcore.client.preview.FormedMachinePreview;
import com.gtl.enhancedcore.client.preview.LazyMultiblockPreviewWidget;
import com.gtl.enhancedcore.common.structure.DraconicVolumes;
import com.gtl.enhancedcore.common.structure.OrbitalMachineShell;
import com.lowdragmc.lowdraglib.jei.ModularWrapper;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.*;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.fml.common.Mod;
import org.gtlcore.gtlcore.api.gui.PatternPreviewWidget;
import org.gtlcore.gtlcore.api.pattern.AdvancedBlockPattern;
import org.gtlcore.gtlcore.common.item.UltimateTerminalBehavior;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

/** Separate fresh Forge world; synthetic working status is only a visual test, never a production test. */
@Mod("enhancedcore_audit")
public final class OrbitalClientChecks {
    private static final Direction[] FRONTS={Direction.NORTH,Direction.EAST,Direction.SOUTH,Direction.WEST};
    private static final int[] HEIGHT={111,5,47,15};
    private static final int[] DEPTH={34,53,83,24};
    private static final boolean FUSION_PRODUCTION = Boolean.getBoolean("gtl.orbital.fusionProduction");
    private static final boolean FUSION_RESTART = Boolean.getBoolean("gtl.orbital.fusionRestart");
    private static final boolean DF3 = Boolean.getBoolean("gtl.orbital.df3");
    private static final boolean HUD = Boolean.getBoolean("gtl.orbital.hud");
    private static final boolean SC2 = Boolean.getBoolean("gtl.orbital.sc2");
    private static final boolean ORIENTATIONS = Boolean.getBoolean("gtl.orbital.orientations");
    private static final boolean FOLLOWUP = Boolean.getBoolean("gtl.orbital.followup");
    private static final boolean FOLLOWUP_REOPEN = Boolean.getBoolean("gtl.orbital.followupReopen");
    private static final boolean PRODUCTION = Boolean.getBoolean("gtl.orbital.production");
    private record Production(WorkableElectricMultiblockMachine machine, ItemBusPartMachine input,
                              ItemBusPartMachine output) {}
    private volatile Production production;
    private volatile boolean workingSeen, outputSeen;
    private static final boolean NATIVE_DRAGON=DF3 && Boolean.getBoolean("gtl.orbital.originalRecipe");
    private int shortTicks, activeTicks, deliveries, lastOutput, peakOutput;
    private volatile int shortOutput;
    private boolean oneTick, disabled, unpowered;
    private int outageTicks, cutProgress;
    private volatile boolean outageObserved;
    private int buildSlot;
    private final BlockPos[] testControls = new BlockPos[4];
    private final AABB[] testCollisions = new AABB[4];
    private final RecipeLogic[] benchmarkLogics = new RecipeLogic[4];
    private final java.util.ArrayList<Double> frameTimes = new java.util.ArrayList<>();
    private final java.util.Map<String, Object> followupEvidence = new java.util.LinkedHashMap<>();
    private long lastFrameNanos;
    private int visibleCount;
    private volatile int returnIndex;
    private volatile boolean serverControlsUnloaded, serverReturned;
    private static final boolean PREVIEW = Boolean.getBoolean("gtl.orbital.preview");
    private static final int[] DISTANCE={105,115,145,56};
    private static final int[] ALTITUDE={79,72,91,44};
    private int orientation;
    private volatile int step;
    private int age, index = Integer.getInteger("gtl.orbital.first", 0);
    private CompletableFuture<?> pending;
    private Object widget;
    private boolean reloaded;
    private volatile RecipeLogic driving;
    private volatile boolean fusionStarted, fusionComplete;
    private volatile Throwable fusionError;
    private volatile BlockPos control;
    private volatile AABB collision;
    private volatile Vec3 testEye;

    public OrbitalClientChecks() {
        if (Boolean.getBoolean("gtl.orbital.audit")) {
            MinecraftForge.EVENT_BUS.addListener(this::tick);
            MinecraftForge.EVENT_BUS.addListener(this::serverTick);
            if (FOLLOWUP || ((SC2 || DF3) && !PRODUCTION && !PREVIEW && !ORIENTATIONS)) MinecraftForge.EVENT_BUS.addListener(this::sampleFrame);
        }
    }
    private void serverTick(TickEvent.LevelTickEvent tick) {
        if (tick.phase != TickEvent.Phase.END || tick.level.isClientSide || tick.level.dimension()!=Level.OVERWORLD) return;
        if (FUSION_PRODUCTION && fusionStarted && !fusionComplete && fusionError==null) {
            try {
                fusionComplete = GiantRecipeChecks.step(tick.level.getServer());
            } catch (Throwable error) {
                fusionError = error;
            }
        }
        if (DF3 && step == 14) {
            var level = (net.minecraft.server.level.ServerLevel) tick.level;
            serverControlsUnloaded = DraconicVolumes.of(level).orbital().length == 0
                    && level.getChunkSource().getChunkNow(control.getX() >> 4, control.getZ() >> 4) == null;
        }
        if (FOLLOWUP && (step == 7 || step == 9)) {
            var level = (net.minecraft.server.level.ServerLevel) tick.level;
            if (step == 7) {
                serverControlsUnloaded = DraconicVolumes.of(level).orbital().length == 0
                        && Arrays.stream(testControls).allMatch(at ->
                        level.getChunkSource().getChunkNow(at.getX() >> 4, at.getZ() >> 4) == null);
                if (level.getGameTime() % 100 == 0) System.out.println("ORBITAL server unload registryEntries="
                        + DraconicVolumes.of(level).orbital().length + " forced=" + level.getForcedChunks().size());
            } else if (returnIndex < 4) {
                var at = testControls[returnIndex];
                var chunk = level.getChunkSource().getChunkNow(at.getX() >> 4, at.getZ() >> 4);
                serverReturned = chunk != null && MetaMachine.getMachine(level, at) instanceof WorkableMultiblockMachine m
                        && m.isFormed() && !level.noCollision(testCollisions[returnIndex]);
            }
        }
        if (FOLLOWUP && (step==5 || step==6)) {
            for (var active : benchmarkLogics) {
                if (active != null) active.setStatus(RecipeLogic.Status.WORKING);
            }
        }
        var running = production;
        if (running != null) {
            var logic = running.machine().getRecipeLogic();
            var energy = running.machine().getEnergyContainer();
            if (NATIVE_DRAGON) {
                energy.addEnergy(energy.getEnergyCapacity()-energy.getEnergyStored());
                if (logic.isWorking()) { activeTicks++; if (activeTicks==1) System.out.println("DF3 native duration="+logic.getDuration()); }
                int amount=0;
                var items=running.output().getInventory();
                for(int i=0;i<items.getSlots();i++) {
                    var stack=items.getStackInSlot(i);
                    if (!stack.isEmpty() && "kubejs:draconium_dust".equals(ForgeRegistries.ITEMS.getKey(stack.getItem()).toString())) amount+=stack.getCount();
                }
                shortOutput=amount;
                return;
            }
            if (DF3) {
                shortTicks++;
                if (shortTicks==12) running.machine().setWorkingEnabled(false);
                if (shortTicks==25) running.machine().setWorkingEnabled(true);
                if (shortTicks>=38 && shortTicks<60) {
                    energy.removeEnergy(energy.getEnergyStored());
                    if (shortTicks>=50 && !logic.isWorking()) unpowered=true;
                } else energy.addEnergy(energy.getEnergyCapacity()-energy.getEnergyStored());
                if (shortTicks==60) logic.markLastRecipeDirty();
                if (!logic.isWorkingEnabled()) disabled=true;
                if (logic.isWorking()) { activeTicks++; if (logic.getDuration()==1) oneTick=true; }
                var inventory=running.output().getInventory();
                int total=0;
                for(int i=0;i<inventory.getSlots();i++) {
                    var stack=inventory.getStackInSlot(i);
                    if (stack.is(Items.ECHO_SHARD)) total+=stack.getCount();
                }
                if (total>lastOutput) {
                    deliveries++; peakOutput=Math.max(peakOutput,total-lastOutput); lastOutput=total;
                    if (deliveries<=3) System.out.println("DF3 short delivery tick="+shortTicks+" total="+total+" duration="+logic.getDuration());
                }
                shortOutput=total;
                return;
            }
            if (SC2 && (outageTicks>0 || (logic.isWorking() && logic.getProgress()>=8)) && outageTicks<30) {
                if (outageTicks==0) cutProgress=logic.getProgress();
                if (energy.getEnergyStored()>0) energy.removeEnergy(energy.getEnergyStored());
                if (++outageTicks==30) {
                    outageObserved=energy.getEnergyStored()==0 && !logic.isWorking() && logic.getProgress()<=cutProgress;
                    System.out.println("SC2 outage start="+cutProgress+" end="+logic.getProgress()+" status="+logic.getStatus());
                }
            } else energy.addEnergy(energy.getEnergyCapacity() - energy.getEnergyStored());
            workingSeen |= logic.isWorking() && logic.getLastRecipe() != null;
            var inventory = running.output().getInventory();
            for (int slot = 0; slot < inventory.getSlots(); slot++) {
                var result = inventory.getStackInSlot(slot);
                if (result.is(Items.ECHO_SHARD) && result.getCount() == 3
                        && running.input().getInventory().getStackInSlot(0).isEmpty()) outputSeen = true;
            }
        }
        var logic=driving;
        if (logic!=null) logic.setStatus(RecipeLogic.Status.WORKING);
    }
    private void tick(TickEvent.ClientTickEvent event) {
        if (event.phase!=TickEvent.Phase.END || step<0) return;
        var mc=Minecraft.getInstance(); var where=mc.gameDirectory.toPath();
        try {
            check(Files.isRegularFile(where.resolve("orbital.marker")),"Isolated test only");
            if (step==0) {
                if (mc.getOverlay()!=null || !(mc.screen instanceof net.minecraft.client.gui.screens.TitleScreen)) return;
                if (FUSION_RESTART || FOLLOWUP_REOPEN) {
                    mc.createWorldOpenFlows().loadLevel(mc.screen, "orbital-fixture");
                    next(); return;
                }
                mc.createWorldOpenFlows().createFreshLevel("orbital-fixture",new LevelSettings("Orbital",
                        GameType.CREATIVE,false,Difficulty.PEACEFUL,true,new GameRules(),WorldDataConfiguration.DEFAULT),
                        new WorldOptions(1214,false,false), r->r.registryOrThrow(Registries.WORLD_PRESET)
                        .getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions());
                next(); return;
            }
            if ((FUSION_RESTART || FOLLOWUP_REOPEN) && mc.player == null) {
                if (++age > 2400) throw new AssertionError("Isolated SF-5 save did not reopen: " + mc.screen);
                if (mc.getOverlay() == null && mc.screen instanceof net.minecraft.client.gui.screens.ConfirmScreen confirm
                        && confirm.getTitle().getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents title
                        && "selectWorld.backupQuestion.experimental".equals(title.getKey())) {
                    for (var child : confirm.children()) {
                        if (child instanceof net.minecraft.client.gui.components.Button button && button.active
                                && net.minecraft.network.chat.CommonComponents.GUI_PROCEED.equals(button.getMessage())) {
                            button.onPress();
                            break;
                        }
                    }
                }
                return;
            }
            if (mc.player==null || mc.getOverlay()!=null) return;
            if (pending!=null) { if (!pending.isDone()) return; pending.join(); pending=null; }
            if (HUD) { hud(mc,where); return; }
            if (FUSION_PRODUCTION) {
                if (fusionError!=null) throw new AssertionError("Native fusion audit", fusionError);
                if (step==1) {
                    onServer(mc,p -> {
                        GiantRecipeChecks.setup(p.getServer(), FUSION_RESTART);
                        fusionStarted=true;
                    });
                    next(); return;
                }
                if (fusionComplete) {
                    String scope = FUSION_RESTART ? "native SF-5 paid progress reload and delivery"
                            : "native SF-5 recipe cycles, obstruction, power cut and paid progress save";
                    Files.writeString(where.resolve("checks.json"), "{\"status\":\"PASS\",\"scope\":\"" + scope + "\"}");
                    step=-1; mc.stop();
                }
                if (++age>7000) throw new AssertionError("Native fusion audit timed out");
                return;
            }
            if (PRODUCTION) {
                runProduction(mc, where);
                return;
            }
            if (FOLLOWUP) {
                followup(mc, where);
                return;
            }
            if (++age>(PREVIEW?11000:1600)) throw new AssertionError("Timeout machine="+index+" stage="+step);
            var spec=OrbitalMachineShell.Spec.ALL.get(index);
            if (PREVIEW) {
                if (step==1) { if (age<40) return; jei(spec); next(); return; }
                var p=widget instanceof LazyMultiblockPreviewWidget lazy ? lazy.readyTransferWidget() : (PatternPreviewWidget)widget;
                if (p==null || p.getPreviewControls().scene().getRenderer().isCompiling() || age<100) return;
                var scene=p.getPreviewControls().scene();
                check(((FormedMachinePreview.SceneAccess)scene.getRenderer()).enhanced$modelClearance()==HEIGHT[index]
                        && !scene.getCore().isEmpty(),"JEI model placement: "+spec.id);
                if (DF3 && !reloaded) {
                    shot(mc,where,"jei");
                    Files.writeString(where.resolve("config/GTL-Enhancedcore/galaxy_effects.properties"),"quality=0\n");
                    reloaded=true; age=0; return;
                }
                if (DF3) check(com.gtl.enhancedcore.client.config.GalaxyEffectSettings.quality()==0,"JEI effects not disabled");
                shot(mc,where,DF3 ? "jei-quiet" : "jei"); mc.setScreen(null);
                advance(mc,where,"four native JEI previews with formed scenes and model clearance");
                return;
            }
            if (ORIENTATIONS) {
                if (step==1) {
                    if (age<30) return;
                    control=new BlockPos(index*640,35+HEIGHT[index],orientation*320);
                    onServer(mc,p -> {
                        build(p,spec);
                        var world=p.serverLevel();
                        var machine=(WorkableMultiblockMachine)MetaMachine.getMachine(world,control);
                        machine.onStructureInvalid(); world.removeBlock(control,false);
                        check(world.noCollision(collision),"Server collision remained after controller removal");
                    });
                    next(); return;
                }
                if (++orientation<8) { step=1; age=0; }
                else {
                    orientation=0;
                    advance(mc,where,"four machines across all 32 facing/mirror combinations, real port rays and static shell removal");
                }
                return;
            }
            if (SC2 || DF3) { singleVisuals(mc, where, spec); return; }
            if (step==1) {
                if (age<60 && index==0) return;
                mc.options.hideGui=true;
                control=new BlockPos(index*640,35+HEIGHT[index],0);
                onServer(mc,p -> build(p,spec));
                next(); return;
            }
            var shell=Arrays.stream(DraconicVolumes.of(mc.level).orbital()).filter(s->s.spec==spec && s.machine.isFormed()).findFirst().orElse(null);
            var m=shell!=null?(WorkableMultiblockMachine)shell.machine:null;
            if (step==2) {
                onServer(mc,p -> positionCamera(p,spec,false));
                next(); return;
            }
            if (step==3) {
                if (shell==null || shell.layout()==null || age<80) return;
                check(testEye!=null && mc.player.getEyePosition().distanceTo(testEye)<3,"Camera mismatch: "+mc.player.getEyePosition()+" vs "+testEye);
                System.out.println("ORBITAL camera "+mc.player.getEyePosition()+" yaw="+mc.player.getYRot()+" pitch="+mc.player.getXRot());
                check(collision!=null && !mc.level.noCollision(collision),"Client static shell not present at "+collision);
                shot(mc,where,"idle");
                onServer(mc, p -> {
                    var server=(WorkableMultiblockMachine) MetaMachine.getMachine(p.serverLevel(),control);
                    driving=server.getRecipeLogic();
                });
                next();
            } else if (step==4) {
                if (m==null || !m.getRecipeLogic().isWorking() || age<65) return;
                shot(mc,where,"working-fixture");
                onServer(mc, p -> { driving.setStatus(RecipeLogic.Status.IDLE); driving=null; });
                next();
            } else if (step==5) {
                if (m==null || m.getRecipeLogic().isWorking() || age<20) return;
                shot(mc,where,"stopped");
                onServer(mc,p -> positionCamera(p,spec,true));
                next();
            } else if (step==6) {
                if (shell==null || shell.layout()==null || age<45) return;
                check(testEye!=null && mc.player.getEyePosition().distanceTo(testEye)<3,"Distant camera mismatch");
                if (index==0 && !reloaded) {
                    reloaded=true;
                    pending=mc.reloadResourcePacks();
                    age=0;
                    return;
                }
                shot(mc,where,"distance");
                onServer(mc, p0 -> {
                    var server=(WorkableMultiblockMachine) MetaMachine.getMachine(p0.serverLevel(),control);
                    server.onStructureInvalid(); p0.serverLevel().removeBlock(control,false);
                });
                next();
            } else if (step==7) {
                if (m!=null || age<30) return;
                check(mc.level.noCollision(collision),"Shell remained after controller removal");
                advance(mc,where,"four autobuilt machines, native patterns, client/server collision, idle and synchronized synthetic WORKING, stop, distance, resource reload and shell cleanup");
            }
        } catch (Throwable e) {
            e.printStackTrace();
            if (FOLLOWUP || PRODUCTION || SC2 || DF3) {
                followupEvidence.put("status", "FAIL");
                followupEvidence.put("error", e.toString());
                try { Files.writeString(where.resolve("checks.json"), new com.google.gson.GsonBuilder().setPrettyPrinting().create().toJson(followupEvidence)); }
                catch (java.io.IOException writeError) { writeError.printStackTrace(); }
            }
            step=-1;
            mc.stop();
        }
    }
    private long pausedAt;
    private float jadeStart;
    private long jadeNanos;
    private void hud(Minecraft mc, Path where) throws Exception {
        if (++age>700) throw new AssertionError("HUD fixture timed out");
        if (age==40) onServer(mc,p -> {
            teleport(p,new Vec3(.5,65,.5),new Vec3(.5,65,5));
            for (int x=-6;x<=6;x++) for (int y=60;y<=70;y++)
                p.serverLevel().setBlockAndUpdate(new BlockPos(x,y,4),Blocks.IRON_BLOCK.defaultBlockState());
            p.serverLevel().setDayTime(6000);
        });
        if (age==232 || age==292) {
            var renderer=Class.forName("snownee.jade.overlay.OverlayRenderer");
            var current=renderer.getField("ticks").getFloat(null);
            if (age==232) { jadeStart=current; jadeNanos=System.nanoTime(); }
            else {
                followupEvidence.put("jadeTicksOver60ClientTicks",current-jadeStart);
                followupEvidence.put("elapsedSeconds",(System.nanoTime()-jadeNanos)*1e-9);
            }
        }
        if (age==130 || age==160 || age==190 || age==220 || age==300) {
            var key=mc.options.keyTogglePerspective;
            var view=mc.options.getCameraType();
            System.out.println("HUD test "+age+" perspective="+view+" key="+key.getKey()+" screen="+mc.screen+" modifier="+key.getKeyModifier());
            followupEvidence.put("view"+age,view.toString());
            shot(mc,where,"hud-"+age);
            if (age<220) {
                var send=net.minecraft.client.KeyboardHandler.class.getDeclaredMethod("m_90893_",long.class,int.class,int.class,int.class,int.class);
                send.setAccessible(true);
                for (int action : new int[]{1,0}) send.invoke(mc.keyboardHandler,mc.getWindow().getWindow(),294,63,action,0);
                if (age==160 && Boolean.getBoolean("gtl.hud.drain")) {
                    check(key.consumeClick(),"Missing injected press");
                    followupEvidence.put("drainedSecondClick",true);
                }
            } else if(age==300) {
                var cache=Class.forName("com.renderpulse.client.hud.GpuHudCache");
                var active=cache.getDeclaredMethod("isActive",Minecraft.class);active.setAccessible(true);
                followupEvidence.put("active",active.invoke(null,mc));
                followupEvidence.put("skipPercent",cache.getMethod("getSkipPercent").invoke(null));
                check("FIRST_PERSON".equals(followupEvidence.get("view130")) && "THIRD_PERSON_BACK".equals(followupEvidence.get("view160"))
                        && "THIRD_PERSON_FRONT".equals(followupEvidence.get("view190")) && "FIRST_PERSON".equals(followupEvidence.get("view220")),"Perspective cycle");
                if (!Boolean.getBoolean("gtl.hud.baseline")) {
                    check(Boolean.FALSE.equals(followupEvidence.get("active")),"HUD cache was re-enabled");
                    check(((Number)followupEvidence.get("jadeTicksOver60ClientTicks")).floatValue()>45,"Jade timer lag");
                }
                finishFollowup(mc,where);
            }
        }
    }

    private void singleVisuals(Minecraft mc, Path where, OrbitalMachineShell.Spec spec) throws Exception {
        var quality = where.resolve("config/GTL-Enhancedcore/galaxy_effects.properties");
        if (step==1) {
            if (age<50) return;
            mc.options.hideGui=true;
            control=DF3 ? new BlockPos(-654,40,-287) : new BlockPos(0,146,0);
            onServer(mc,player -> {
                player.serverLevel().setDayTime(6000);
                build(player,spec);
                if (DF3) dragonEye(player,false); else positionCamera(player,spec,false);
            });
            next(); return;
        }
        var shell=Arrays.stream(DraconicVolumes.of(mc.level).orbital()).filter(s -> s.spec==spec && s.machine.isFormed()).findFirst().orElse(null);
        if (DF3 && step==13 && shell!=null && shell.layout()!=null && age>90) {
            check(!mc.level.noCollision(collision),"No reformed client shell");
            shot(mc,where,"reformed");
            onServer(mc,p -> teleport(p,new Vec3(1500,125,1500),new Vec3(1500,126,1510)));
            next();return;
        }
        if (DF3 && step==14) {
            if (age<100 || DraconicVolumes.of(mc.level).orbital().length!=0) return;
            if (!serverControlsUnloaded) return;
            followupEvidence.put("unloadTicks",age);
            onServer(mc,p -> dragonEye(p,false));next();return;
        }
        if (DF3 && step==15) {
            if (age<150 || shell==null || shell.layout()==null || mc.level.noCollision(collision)) return;
            shot(mc,where,"returned");
            followupEvidence.put("returnTicks",age);
            finishFollowup(mc,where);return;
        }
        if (step==12) {
            if (age<40 || shell!=null) return;
            check(mc.level.noCollision(collision),"Client shell remained after removal");
            shot(mc,where,"unformed");
            followupEvidence.put("scope",spec.id+" native autobuild, service face rays, both collisions, synchronized visual fixture, reload and removal");
            if (DF3) {
                onServer(mc,p -> {
                    var level=p.serverLevel();
                    var def=(MultiblockMachineDefinition)GTRegistries.MACHINES.get(spec.id);
                    level.setBlockAndUpdate(control,def.defaultBlockState());
                    var m=(WorkableMultiblockMachine) MetaMachine.getMachine(level,control);
                    var lock=m.getPatternLock(); lock.lock();
                    try {
                        if (m.getFrontFacing()!=Direction.NORTH) m.setFrontFacing(Direction.NORTH);
                        if (m.isFlipped()) m.setFlipped(false);
                        var bounds=spec.bounds(spec.placement(m));
                        int missing=0;
                        for(int x=(int)Math.floor(bounds.minX)>>4;x<=((int)Math.floor(bounds.maxX)>>4);x++)
                            for(int z=(int)Math.floor(bounds.minZ)>>4;z<=((int)Math.floor(bounds.maxZ)>>4);z++) {
                                if (level.getChunkSource().getChunkNow(x,z)==null) missing++;
                                level.getChunk(x,z);
                            }
                        System.out.println("DF3 reload before reform: missing chunks="+missing+" power="+level.getBlockState(control.offset(-2,-2,0)));
                        requireForm(m); m.onStructureFormed(); DraconicVolumes.of(level).update();
                        check(!level.noCollision(collision),"Missing reformed server collision");
                    } finally { lock.unlock(); }
                });next();return;
            }
            finishFollowup(mc,where); return;
        }
        if (shell==null || shell.layout()==null) return;
        var logic=((WorkableMultiblockMachine)shell.machine).getRecipeLogic();
        if (DF3) {
            var t=mc.level.getGameTime();
            float phase=shell.frame(logic.isWorking(),false,t,.5f);
            check(phase>=0 && phase<192 && phase==shell.frame(false,true,t+160,.5f)
                    && phase==((Math.floorMod(t,160L)+.5f)*1.2f)%192f,"DF-3 clock reset");
            if (step==3 && age%40==1 && age<=321) shot(mc,where,"idle-"+age);
            if (step==3 && age==322) { mc.pauseGame(false); return; }
            if (step==3 && age==330) {
                check(mc.isPaused(),"Expected a paused integrated server");
                pausedAt=t;
            }
            if (step==3 && age==360) {
                check(mc.isPaused() && pausedAt==t,"World clock advanced while paused");
                followupEvidence.put("pausedGameTime",t);
                mc.setScreen(null);
            }
            if (step==3 && age<370) return;
        }
        if (step==2 && age>=120) {
            if (DF3 && mc.level.noCollision(collision) && age<300) return;
            check(!mc.level.noCollision(collision),"Missing client collision "+collision+" at "+shell.layout().placement()+" loaded="+mc.level.hasChunkAt(BlockPos.containing(collision.getCenter())));
            check(mc.player.getEyePosition().distanceTo(testEye)<3,"Unexpected eye position "+mc.player.getEyePosition()+" expected="+testEye);
            shot(mc,where,"idle"); next();
        } else if (step==3 && frameTimes.size()>=480) {
            followupEvidence.put("idle",frameSummary());
            onServer(mc,p -> driving=((WorkableMultiblockMachine)MetaMachine.getMachine(p.serverLevel(),control)).getRecipeLogic());
            next();
        } else if (step==4 && logic.isWorking()) {
            if (age==10 || age==40 || age==80 || age==120 || age==150 || age==161) shot(mc,where,"cycle-"+age);
            if (age>=170) next();
        } else if (step==5 && frameTimes.size()>=480) {
            check(logic.isWorking(),"Lost working state");
            followupEvidence.put("workingVisualFixture",frameSummary());
            Files.writeString(quality,"quality=0\n"); next();
        } else if (step==6 && age>=55 && com.gtl.enhancedcore.client.config.GalaxyEffectSettings.quality()==0) {
            check(logic.isWorking(),"Not working with effects disabled");
            shot(mc,where,"effects-off"); Files.writeString(quality,"quality=2\n");
            onServer(mc,p -> { driving.setStatus(RecipeLogic.Status.IDLE); driving=null; }); next();
        } else if (step==7 && !logic.isWorking() && age>=55 && com.gtl.enhancedcore.client.config.GalaxyEffectSettings.quality()>0) {
            shot(mc,where,"stopped");
            if (DF3) {
                onServer(mc,p -> {
                    ((WorkableMultiblockMachine)MetaMachine.getMachine(p.serverLevel(),control)).setWorkingEnabled(false);
                    dragonEye(p,true);
                }); next(); return;
            }
            var c=shell.layout().placement().center();
            onServer(mc,p -> { teleport(p,c.add(4,63,-54),c.add(0,61,0));
                driving=((WorkableMultiblockMachine)MetaMachine.getMachine(p.serverLevel(),control)).getRecipeLogic(); }); next();
        } else if (DF3 && step==8 && !logic.isWorkingEnabled() && age>=100) {
            shot(mc,where,"disabled-back");
            onServer(mc,p -> {
                ((WorkableMultiblockMachine)MetaMachine.getMachine(p.serverLevel(),control)).setWorkingEnabled(true);
                teleport(p,Vec3.atCenterOf(control).add(0,0,-7),Vec3.atCenterOf(control));
            }); next();
        } else if (step==8 && logic.isWorking()) {
            if (age==10) shot(mc,where,"restart");
            if (age<81) return;
            shot(mc,where,"open");
            onServer(mc,p -> { driving.setStatus(RecipeLogic.Status.IDLE); driving=null;
                teleport(p,Vec3.atCenterOf(control).add(0,0,-7),Vec3.atCenterOf(control)); }); next();
        } else if (step==9 && age>=45) {
            shot(mc,where,"control"); onServer(mc,p -> { if (DF3) dragonEye(p,false); else positionCamera(p,spec,true); }); next();
        } else if (step==10 && age>=60) {
            pending=mc.reloadResourcePacks(); next();
        } else if (step==11 && age>=65) {
            check(!mc.level.noCollision(collision),"No collision after reload");
            shot(mc,where,"reloaded");
            onServer(mc,p -> {
                var m=(WorkableMultiblockMachine) MetaMachine.getMachine(p.serverLevel(),control);
                m.onStructureInvalid(); p.serverLevel().removeBlock(control,false);
                check(p.serverLevel().noCollision(collision),"Server shell remained after removal");
            }); next();
        }
    }

    private void dragonEye(ServerPlayer player, boolean rear) {
        var center=Vec3.atCenterOf(control).add(0,-5,53);
        teleport(player,center.add(rear?-20:18,75,rear?136:-169),center.add(0,43,0));
    }

    private void sampleFrame(net.minecraftforge.client.event.RenderLevelStageEvent event) {
        if (event.getStage() != net.minecraftforge.client.event.RenderLevelStageEvent.Stage.AFTER_LEVEL
                || (FOLLOWUP ? step != 4 && step != 6 : step != 3 && step != 5)) return;
        var mc = Minecraft.getInstance();
        if (mc.level == null) return;
        visibleCount = (int) Arrays.stream(DraconicVolumes.of(mc.level).orbital())
                .filter(shell -> shell.machine.isFormed() && shell.layout() != null
                        && event.getFrustum().isVisible(shell.layout().bounds())).count();
        if (visibleCount != (FOLLOWUP ? 4 : 1)) { lastFrameNanos = 0; return; }
        long now = System.nanoTime();
        if (lastFrameNanos != 0 && frameTimes.size() < 480) frameTimes.add((now-lastFrameNanos)/1e6);
        lastFrameNanos = now;
    }

    private void followup(Minecraft mc, Path where) throws Exception {
        if (++age > 4800) throw new AssertionError("Followup timeout step="+step+" machine="+index
                +" return="+returnIndex+" visible="+visibleCount+" frames="+frameTimes.size());
        if (step == 1) {
            if (age < 20) return;
            mc.options.hideGui = true;
            if (FOLLOWUP_REOPEN) {
                for (int i = 0; i < 4; i++) testControls[i] = overviewControl(i);
                onServer(mc, player -> teleport(player, observationEye(), observationAim()));
                step = 3;
                age = 0;
                return;
            }
            index = SC2 ? 0 : buildSlot;
            control = overviewControl(buildSlot);
            testControls[buildSlot] = control;
            onServer(mc, player -> {
                build(player, OrbitalMachineShell.Spec.ALL.get(index));
                testCollisions[buildSlot] = collision;
                var machine = (WorkableMultiblockMachine) MetaMachine.getMachine(player.serverLevel(), control);
                machine.setWorkingEnabled(false);
                machine.getRecipeLogic().resetRecipeLogic();
            });
            next();
            return;
        }
        if (step == 2) {
            if (++buildSlot < 4) { step = 1; age = 0; return; }
            onServer(mc, player -> teleport(player,observationEye(), observationAim()));
            next();
            return;
        }
        var shells = DraconicVolumes.of(mc.level).orbital();
        if (step == 3) {
            if (age % 100 == 0) System.out.println("ORBITAL frame fixture step=" + step + " tracks=" + shells.length);
            if (age < 150 || !fourFormed(shells)) return;
            if (FOLLOWUP_REOPEN) {
                onServer(mc, player -> {
                    for (int i = 0; i < 4; i++) {
                        var machine = (WorkableMultiblockMachine) MetaMachine.getMachine(player.serverLevel(), testControls[i]);
                        testCollisions[i] = virtualCollision(player.serverLevel(), machine, OrbitalMachineShell.Spec.ALL.get(SC2 ? 0 : i).placement(machine));
                    }
                    teleport(player, new Vec3(1400, 140, 1400), new Vec3(1410, 130, 1400));
                });
                step = 7;
                age = 0;
                return;
            }
            next();
        } else if (step == 4) {
            if (age % 100 == 0) System.out.println("ORBITAL frame fixture step=" + step + " visible=" + visibleCount + " frames=" + frameTimes.size());
            if (frameTimes.size() < 480) return;
            followupEvidence.put("idle", frameSummary());
            shot(mc, where, "four-idle");
            onServer(mc, player -> {
                for (int i=0;i<4;i++) {
                    var machine = (WorkableMultiblockMachine) MetaMachine.getMachine(player.serverLevel(),testControls[i]);
                    machine.setWorkingEnabled(true);
                    benchmarkLogics[i] = machine.getRecipeLogic();
                }
            });
            next();
        } else if (step == 5) {
            if (age < 100 || !fourFormed(shells)
                    || Arrays.stream(shells).filter(shell -> shell.machine instanceof WorkableMultiblockMachine machine
                        && machine.getRecipeLogic().isWorking()).count() != 4) return;
            next();
        } else if (step == 6) {
            if (age % 100 == 0) System.out.println("ORBITAL frame fixture step=" + step + " visible=" + visibleCount + " frames=" + frameTimes.size());
            if (frameTimes.size() < 480) return;
            followupEvidence.put("workingVisualFixture", frameSummary());
            shot(mc, where, "four-working");
            Files.writeString(where.resolve("frame-times.json"), new com.google.gson.GsonBuilder().setPrettyPrinting().create().toJson(followupEvidence));
            onServer(mc, player -> {
                for (int i=0;i<4;i++) {
                    var logic = benchmarkLogics[i];
                    benchmarkLogics[i] = null;
                    logic.setStatus(RecipeLogic.Status.IDLE);
                    ((WorkableMultiblockMachine) MetaMachine.getMachine(player.serverLevel(),testControls[i])).setWorkingEnabled(false);
                }
                teleport(player, new Vec3(1400, 140, 1400), new Vec3(1410, 130, 1400));
            });
            next();
        } else if (step == 7) {
            boolean clientChunksAbsent = Arrays.stream(testControls).noneMatch(at -> mc.level.hasChunkAt(at));
            if (age % 100 == 0) System.out.println("ORBITAL natural unload serverAbsent=" + serverControlsUnloaded
                    + " clientAbsent=" + clientChunksAbsent + " registryEntries=" + shells.length
                    + " clientPos=" + mc.player.blockPosition());
            if (age < 80 || !serverControlsUnloaded) return;
            if (SC2) {
                long loaded = Arrays.stream(testControls).distinct().filter(at ->
                        mc.level.getChunkSource().getChunk(at.getX() >> 4, at.getZ() >> 4,
                                net.minecraft.world.level.chunk.ChunkStatus.FULL,false)!=null).count();
                if (loaded != 0 || shells.length != 0) {
                    if (age < 600) return;
                    throw new AssertionError("SC-2 client unload: controls=" + loaded + " shells=" + shells.length);
                }
                clientChunksAbsent = true;
                followupEvidence.put("leaveCycle"+returnIndex+"FullChunks",loaded);
                followupEvidence.put("leaveCycle"+returnIndex+"Ticks",age);
                followupEvidence.put("leaveCycle"+returnIndex+"ActiveShells",
                        Arrays.stream(shells).filter(s -> s.layout()!=null && s.machine.isFormed()).count());
            }
            followupEvidence.put("serverNaturalControlChunkUnloadPasses", returnIndex + 1);
            followupEvidence.put("leaveCycle" + returnIndex + "ClientControlChunksAbsent", clientChunksAbsent);
            followupEvidence.put("leaveCycle" + returnIndex + "ClientShellRegistryEntries", shells.length);
            var at = testControls[returnIndex];
            serverReturned = false;
            onServer(mc, player -> teleport(player,
                    new Vec3(at.getX(), Math.min(240,at.getY()+20), at.getZ()-70), Vec3.atCenterOf(at)));
            step = 9;
            age = 0;
        } else if (step == 9) {
            if (age % 100 == 0) System.out.println("ORBITAL natural return machine=" + returnIndex + " serverReturned="
                    + serverReturned + " registryEntries=" + shells.length + " clientPos=" + mc.player.blockPosition());
            if (age < 40 || !serverReturned || mc.player.getEyePosition().distanceTo(testEye) > 3) return;
            final int i=returnIndex;
            if (Arrays.stream(shells).noneMatch(shell -> shell.machine.getPos().equals(testControls[i])
                    && shell.machine.isFormed() && shell.layout() != null)) return;
            if (mc.level.noCollision(testCollisions[i])) return;
            followupEvidence.put((SC2 ? "SC2-"+i : OrbitalMachineShell.Spec.ALL.get(i).id.toString())+"ReturnCollisionBothSides", true);
            shot(mc,where,"return-"+i);
            returnIndex++;
            if (returnIndex == 4) {
                finishFollowup(mc, where);
            } else {
                serverControlsUnloaded = false;
                onServer(mc, player -> teleport(player, new Vec3(1400, 140, 1400), new Vec3(1410, 130, 1400)));
                step = 7;
                age = 0;
            }
        }
    }

    private static Vec3 observationEye() { return SC2 ? new Vec3(0,162,-211) : new Vec3(25,255,-190); }
    private static Vec3 observationAim() { return SC2 ? new Vec3(0,162,34) : new Vec3(25,55,32); }

    private static BlockPos overviewControl(int i) {
        if (SC2) return new BlockPos(i%2==0 ? -72 : 72, 146+(i/2)*134, 0);
        // The DF hull is 252 blocks wide. Keep both rows physically disjoint.
        int[] x = {-100, 150, -100, 150};
        int[] z = {-104, -105, 128, 128};
        return new BlockPos(x[i], 35+HEIGHT[i], z[i]-DEPTH[i]);
    }

    private boolean fourFormed(OrbitalMachineShell[] shells) {
        return Arrays.stream(shells).filter(shell -> shell.machine.isFormed() && shell.layout()!=null).count()==4;
    }

    private java.util.Map<String, Object> frameSummary() {
        var sorted = frameTimes.stream().sorted().toList();
        var out = java.util.Map.<String,Object>of("samples", sorted.size(), "p50Ms", sorted.get(sorted.size()/2),
                "p95Ms", sorted.get((int)Math.ceil(sorted.size()*.95)-1), "p99Ms", sorted.get((int)Math.ceil(sorted.size()*.99)-1),
                "visibleMachines", visibleCount);
        frameTimes.clear();
        lastFrameNanos=0;
        return out;
    }

    private void teleport(ServerPlayer player, Vec3 eye, Vec3 aim) {
        var d=aim.subtract(eye);
        testEye=eye;
        player.setGameMode(DF3 ? GameType.SPECTATOR : GameType.CREATIVE);
        player.getAbilities().flying = true;
        player.onUpdateAbilities();
        player.setDeltaMovement(Vec3.ZERO);
        player.teleportTo(player.serverLevel(), eye.x, eye.y-player.getEyeHeight(), eye.z,
                (float)Math.toDegrees(Math.atan2(-d.x,d.z)), (float)-Math.toDegrees(Math.atan2(d.y,d.horizontalDistance())));
    }

    private void finishFollowup(Minecraft mc, Path where) throws Exception {
        boolean failed = PRODUCTION && followupEvidence.values().stream()
                .anyMatch(value -> value instanceof java.util.Map<?, ?> result && Boolean.FALSE.equals(result.get("passed")));
        followupEvidence.put("status", failed ? "FAIL" : "PASS");
        Files.writeString(where.resolve("checks.json"), new com.google.gson.GsonBuilder().setPrettyPrinting().create().toJson(followupEvidence));
        step=-1;
        mc.stop();
    }

    private static Block energyPort(String name) {
        return PartAbility.INPUT_ENERGY.getAllBlocks().stream()
                .filter(block -> ForgeRegistries.BLOCKS.getKey(block).getPath().equals(name))
                .findFirst().orElseThrow();
    }

    private static BlockPos productionPort(Level world, BlockPos controller, Direction front, int sideways,
                                           int vertical, Block block) {
        var position = controller.relative(front.getClockWise(), sideways).above(vertical);
        world.setBlockAndUpdate(position, block.defaultBlockState());
        MetaMachine.getMachine(world, position).setFrontFacing(front);
        return position;
    }

    private void runProduction(Minecraft mc, Path evidence) throws Exception {
        if (++age > 1000) {
            if (DF3) throw new AssertionError("DF-3 production timeout");
            lastProductionResult(false);
            completeProductionCase(mc, evidence);
            return;
        }
        if (step == 1) {
            if (age < 30) return;
            control = new BlockPos(index * 450, 40 + HEIGHT[index], 0);
            onServer(mc, player -> {
                build(player, OrbitalMachineShell.Spec.ALL.get(index));
                positionCamera(player, OrbitalMachineShell.Spec.ALL.get(index), false);
            });
            next();
        } else if (step == 2) {
            if (age < 55) return;
            onServer(mc, player -> {
                var world = player.serverLevel();
                var machine = (WorkableElectricMultiblockMachine) MetaMachine.getMachine(world, control);
                var front = machine.getFrontFacing();
                int offset = index == 3 ? 3 : 2;
                var input = (ItemBusPartMachine) MetaMachine.getMachine(world, control.relative(front.getClockWise(), -offset));
                var output = (ItemBusPartMachine) MetaMachine.getMachine(world, control.relative(front.getClockWise(), offset));
                check(machine.getParts().stream().anyMatch(part -> part == input)
                        && machine.getParts().stream().anyMatch(part -> part == output), "Physical production bays are not bound");
                check(machine.getEnergyContainer().getEnergyCapacity() > 0, "No wired energy storage");
                System.out.println("ORBITAL production setup " + machine.getDefinition().getId()
                        + " type=" + machine.getRecipeType().registryName + " input=" + input.getPos() + " output=" + output.getPos());
                var type = machine.getRecipeType();
                if (NATIVE_DRAGON) {
                    var fluid=(com.gregtechceu.gtceu.common.machine.multiblock.part.FluidHatchPartMachine)MetaMachine.getMachine(world,control.above());
                    var breath=ForgeRegistries.FLUIDS.getValue(new ResourceLocation("gtceu","dragon_breath"));
                    var card=ForgeRegistries.ITEMS.getValue(new ResourceLocation("gtlcore","conversion_simulate_card"));
                    production=new Production(machine,input,output);
                    machine.setWorkingEnabled(true);
                    var energy=machine.getEnergyContainer(); energy.addEnergy(energy.getEnergyCapacity()-energy.getEnergyStored());
                    for(int i=0;i<8;i++) input.getInventory().setStackInSlot(i,new ItemStack(Items.OBSIDIAN,64));
                    input.getInventory().setStackInSlot(8,new ItemStack(card,1));
                    fluid.tank.setFluidInTank(0,com.lowdragmc.lowdraglib.side.fluid.FluidStack.create(breath,52));
                    machine.getRecipeLogic().markLastRecipeDirty();
                    System.out.println("DF3 real recipe voltage="+machine.getOverclockVoltage()+" stored="+energy.getEnergyStored());
                    return;
                }
                if (SC2) {
                    var routes = com.gtl.enhancedcore.common.recipe.WorldFragmentRecipes.routes(type);
                    check(!routes.isEmpty(),"No live fragment recipes");
                    followupEvidence.put("loadedFragmentRecipes",routes.size());
                    var materials = new java.util.TreeSet<>(List.of("gtceu:clean_machine_casing", "gtceu:inert_machine_casing",
                            "gtceu:watertight_casing", "gtlcore:iridium_casing", "kubejs:iron_pillar",
                            "kubejs:glowing_iron_pillar", "kubejs:marked_iron_pillar", "gtl_enhancedcore:star_core_stripper"));
                    var found = new java.util.TreeMap<String,String>();
                    var cap=com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability.CAP;
                    for (var loaded:world.getRecipeManager().getRecipes()) {
                        if (loaded instanceof com.gregtechceu.gtceu.api.recipe.GTRecipe gt) {
                            for (var outputEntry:gt.getOutputContents(cap)) {
                                for (var stack:cap.of(outputEntry.content).getItems()) {
                                    var id=ForgeRegistries.ITEMS.getKey(stack.getItem()).toString();
                                    if (materials.contains(id)) found.putIfAbsent(id,gt.getId()+" x"+stack.getCount());
                                }
                            }
                        } else if (loaded instanceof net.minecraft.world.item.crafting.CraftingRecipe craft) {
                            var stack=craft.getResultItem(world.registryAccess());
                            var id=ForgeRegistries.ITEMS.getKey(stack.getItem()).toString();
                            if (materials.contains(id)) found.putIfAbsent(id,craft.getId()+" x"+stack.getCount());
                        }
                    }
                    followupEvidence.put("loadedRecipes",found);
                    System.out.println("SC2 registered outputs "+found);
                }
                var recipe = com.gregtechceu.gtceu.data.recipe.builder.GTRecipeBuilder.of(
                                new ResourceLocation("gtl_enhancedcore", "orbital_audit_native_" + index), type)
                        .inputItems(new ItemStack(Items.POISONOUS_POTATO, 2))
                        .outputItems(new ItemStack(Items.ECHO_SHARD, 3)).EUt(DF3 ? 2048 : 32).duration(DF3 ? 1 : 800).buildRawRecipe();
                var recipes = new java.util.ArrayList<>(world.getRecipeManager().getRecipes());
                recipes.add(recipe);
                world.getRecipeManager().replaceRecipes(recipes);
                check(type.getLookup().addRecipe(recipe), "Fixture recipe not admitted by native lookup");
                if (index == 0) registerFragmentFixture(type, recipe);
                production = new Production(machine, input, output);
                machine.setWorkingEnabled(true);
                input.getInventory().setStackInSlot(0, new ItemStack(Items.POISONOUS_POTATO, 2));
                if (DF3) {
                    for(int i=0;i<8;i++) input.getInventory().setStackInSlot(i,new ItemStack(Items.POISONOUS_POTATO,64));
                }
                machine.getRecipeLogic().markLastRecipeDirty();
                var energy = machine.getEnergyContainer();
                energy.addEnergy(energy.getEnergyCapacity() - energy.getEnergyStored());
                System.out.println("ORBITAL production admission " + machine.getDefinition().getId() + " voltage="
                        + machine.getOverclockVoltage() + " stored=" + energy.getEnergyStored() + " match="
                        + recipe.matchRecipe(machine).isSuccess() + " tickMatch=" + recipe.matchTickRecipe(machine).isSuccess());
            });
            next();
        } else if (step==3 && NATIVE_DRAGON) {
            if (age==100 || age==220) shot(mc,evidence,"real-"+age);
            if (shortOutput!=512 && age<880) return;
            onServer(mc,p -> {
                var input=production.input().getInventory();
                var fluid=(com.gregtechceu.gtceu.common.machine.multiblock.part.FluidHatchPartMachine)MetaMachine.getMachine(p.serverLevel(),control.above());
                for(int i=0;i<8;i++) check(input.getStackInSlot(i).isEmpty(),"Obsidian remains");
                check(fluid.tank.getFluidInTank(0).isEmpty(),"Dragon breath remains");
                check(input.getStackInSlot(8).getCount()==1 && input.getStackInSlot(8).is(ForgeRegistries.ITEMS.getValue(new ResourceLocation("gtlcore","conversion_simulate_card"))),"Catalyst lost");
                check(shortOutput==512 && activeTicks>0,"Native output mismatch");
            });next();
        } else if (step==4 && NATIVE_DRAGON) {
            followupEvidence.put("realRecipe","512 obsidian, 52 mB dragon breath, 1 retained card");
            followupEvidence.put("draconium_dust",shortOutput); followupEvidence.put("activeTicks",activeTicks);
            finishFollowup(mc,evidence);
        } else if (step==3 && DF3) {
            var shell=Arrays.stream(DraconicVolumes.of(mc.level).orbital()).filter(x->x.spec==OrbitalMachineShell.Spec.DRAGON).findFirst().orElse(null);
            check(shell!=null && shell.layout()!=null,"Lost DF-3 model in production");
            var t=mc.level.getGameTime();
            check(shell.frame(false,false,t,0)==shell.frame(true,false,t,0) && shell.frame(true,false,t,0)>=0,"Recipe-dependent frame");
            if (age==16 || age==48 || age==65) shot(mc,evidence,"production-"+age);
            if (shortOutput!=768 && age<700) return;
            followupEvidence.put("oneTick",oneTick); followupEvidence.put("disabled",disabled); followupEvidence.put("unpowered",unpowered);
            followupEvidence.put("output",shortOutput); followupEvidence.put("ticks",shortTicks); followupEvidence.put("deliveries",deliveries);
            followupEvidence.put("peakBatchOutput",peakOutput); followupEvidence.put("workingTicks",activeTicks);
            check(oneTick && disabled && unpowered && deliveries>5 && shortOutput==768,"DF-3 short recipe fixture failed");
            finishFollowup(mc,evidence);
        } else if (step == 3 && outputSeen) {
            check(workingSeen, "Output appeared without native recipe status");
            if (SC2) {
                followupEvidence.put("powerCutStoppedThenDelivered",outageObserved);
                check(outageObserved,"Did not observe a stop during the wired power cut");
            }
            lastProductionResult(true);
            completeProductionCase(mc, evidence);
        } else if (step == 4) {
            if (age < 25) return;
            index = index == 0 ? 1 : 3;
            step = 1;
            age = 0;
        }
    }

    private void lastProductionResult(boolean passed) {
        var id = OrbitalMachineShell.Spec.ALL.get(index).id.toString();
        followupEvidence.put(id, java.util.Map.of("passed", passed, "input", "2 poisonous potatoes",
                "expectedOutput", "3 echo shards", "workingObserved", workingSeen, "outputObserved", outputSeen,
                "isolatedRecipe", true));
        System.out.println("ORBITAL production " + (passed ? "PASS " : "FAIL ") + id);
    }

    private void completeProductionCase(Minecraft mc, Path evidence) throws Exception {
        if (SC2 || index == 3) {
            finishFollowup(mc, evidence);
            return;
        }
        onServer(mc, player -> {
            var running = production;
            production = null;
            if (running != null) running.machine().setWorkingEnabled(false);
            player.serverLevel().removeBlock(control, false);
            workingSeen = outputSeen = false;
        });
        step = 4;
        age = 0;
    }

    private static void registerFragmentFixture(com.gregtechceu.gtceu.api.recipe.GTRecipeType type,
                                                com.gregtechceu.gtceu.api.recipe.GTRecipe recipe) {
        try {
            var f = com.gtl.enhancedcore.common.recipe.WorldFragmentRecipes.class.getDeclaredField("mergedRoutes");
            f.setAccessible(true);
            @SuppressWarnings("unchecked") var routes = (java.util.Map<com.gregtechceu.gtceu.api.recipe.GTRecipeType,
                    List<com.gregtechceu.gtceu.api.recipe.GTRecipe>>) f.get(null);
            var replacement = new java.util.IdentityHashMap<>(routes);
            var augmented = new java.util.ArrayList<>(replacement.getOrDefault(type, List.of()));
            augmented.add(recipe);
            replacement.put(type, List.copyOf(augmented));
            f.set(null, java.util.Map.copyOf(replacement));
        } catch (ReflectiveOperationException e) { throw new IllegalStateException(e); }
    }

    private void build(ServerPlayer p, OrbitalMachineShell.Spec spec) {
        var world=p.serverLevel(); var pos=control; var front=(FOLLOWUP || (DF3 && !ORIENTATIONS))?Direction.NORTH:FRONTS[ORIENTATIONS?orientation/2:index];
        boolean flipped=!FOLLOWUP && !PRODUCTION && (!DF3 || ORIENTATIONS) && (ORIENTATIONS?orientation:index)%2!=0;
        var def=(MultiblockMachineDefinition)GTRegistries.MACHINES.get(spec.id);
        p.setGameMode(GameType.CREATIVE);
        world.setBlockAndUpdate(pos,def.defaultBlockState());
        var m=(WorkableMultiblockMachine)MetaMachine.getMachine(world,pos);
        var lock=m.getPatternLock(); lock.lock();
        DraconicModel.Placement placement;
        try {
            if (m.getFrontFacing()!=front) m.setFrontFacing(front);
            if (m.isFlipped()!=flipped) m.setFlipped(flipped);
            placement=spec.placement(m);
            check(placement.origin().equals(pos.below(HEIGHT[index]).relative(front.getOpposite(),DEPTH[index])),"Work center moved");
            var bounds=spec.bounds(placement);
            for (int x=((int)Math.floor(bounds.minX))>>4;x<=((int)Math.floor(bounds.maxX))>>4;x++)
                for (int z=((int)Math.floor(bounds.minZ))>>4;z<=((int)Math.floor(bounds.maxZ))>>4;z++) world.getChunk(x,z);
            var settings=new UltimateTerminalBehavior.AutoBuildSetting();
            settings.setFlipped(flipped);
            AdvancedBlockPattern.getAdvancedBlockPattern(m.getPattern()).autoBuild(p,m.getMultiblockState(),settings);
            if (index==3 && !FOLLOWUP && !PRODUCTION) factoryPorts(world,m,placement,front);
            if (index==3 && FOLLOWUP) {
                placePort(world, placement, front, -1, -5, energyPort("mv_4a_net_energy_input_hatch"));
                placePort(world, placement, front, -3, 0, GTMachines.ITEM_IMPORT_BUS[GTValues.IV].defaultBlockState().getBlock());
                placePort(world, placement, front, 3, 0, GTMachines.ITEM_EXPORT_BUS[GTValues.IV].defaultBlockState().getBlock());
            }
            if (PRODUCTION) {
                int offset = index == 3 ? 3 : 2;
                productionPort(world, pos, front, -offset, 0, GTMachines.ITEM_IMPORT_BUS[GTValues.IV].defaultBlockState().getBlock());
                productionPort(world, pos, front, offset, 0, GTMachines.ITEM_EXPORT_BUS[GTValues.IV].defaultBlockState().getBlock());
                productionPort(world, pos, front, 0, -1, GTMachines.ENERGY_INPUT_HATCH[NATIVE_DRAGON ? GTValues.UEV : GTValues.IV].defaultBlockState().getBlock());
                if (NATIVE_DRAGON) productionPort(world,pos,front,0,1,GTMachines.FLUID_IMPORT_HATCH[GTValues.UV].defaultBlockState().getBlock());
            }
            BlockPos sample = null;
            if (ORIENTATIONS && index<3) {
                sample = BlockPos.of(placement.pos(2,HEIGHT[index]-2,-DEPTH[index]));
                world.setBlockAndUpdate(sample,GTMachines.ITEM_IMPORT_BUS[GTValues.IV].defaultBlockState());
                MetaMachine.getMachine(world,sample).setFrontFacing(front);
            }
            if (index==1 && !m.checkPattern()) {
                var power=PartAbility.INPUT_ENERGY.getAllBlocks().stream()
                        .filter(b -> ForgeRegistries.BLOCKS.getKey(b).getPath().equals("uev_4a_net_energy_input_hatch"))
                        .findFirst().orElseThrow();
                var socket=BlockPos.of(placement.pos(DF3 ? -2 : 2,3,-53));
                world.setBlockAndUpdate(socket,power.defaultBlockState());
                MetaMachine.getMachine(world,socket).setFrontFacing(front);
                System.out.println("ORBITAL DF autobuild supplemented with required energy port at "+socket);
            }
            if (DF3 && ORIENTATIONS) {
                var hatch=world.getBlockState(sample);
                var fallback=ForgeRegistries.BLOCKS.getValue(new ResourceLocation("gtlcore","dragon_strength_tritanium_casing"));
                world.setBlockAndUpdate(sample,fallback.defaultBlockState());
                requireForm(m);
                world.setBlockAndUpdate(sample,hatch);
                MetaMachine.getMachine(world,sample).setFrontFacing(front);
            }
            requireForm(m);
            if (SC2 || DF3) {
                // Every hatch has a dedicated wiring lane. The controller itself must stay clear.
                var wiring = new java.util.ArrayList<BlockPos>();
                for (int dx=-2; dx<=2; dx++) for (int dy=-2; dy<=2; dy++) {
                    if (dx==0 && dy==0) continue;
                    var port=pos.relative(front.getClockWise(),dx).above(dy);
                    for (int depth=1; depth<=(DF3?7:2); depth++) {
                        var line=port.relative(front,depth);
                        check(world.isEmptyBlock(line),"Unexpected autobuild obstruction "+line);
                        wiring.add(line);
                        world.setBlockAndUpdate(line,Blocks.STONE.defaultBlockState());
                    }
                }
                requireForm(m);
                for (var line:wiring) world.removeBlock(line,false);
                world.setBlockAndUpdate(pos.relative(front),Blocks.STONE.defaultBlockState());
                check(!m.checkPattern(),"Blocked controller accepted");
                world.removeBlock(pos.relative(front),false);
                requireForm(m);
                System.out.println(spec.id+" verified "+wiring.size()+" wiring cells, controller obstruction and restoration");
            }
            if (index<=1) {
                var pass=BlockPos.of(placement.pos(2,HEIGHT[index]-2,-DEPTH[index]-1));
                var air=BlockPos.of(placement.pos(0,HEIGHT[index]+(index==0?4:5),-DEPTH[index]-1));
                check(world.isEmptyBlock(pass) && world.isEmptyBlock(air),"Port corridor or air lane unexpectedly blocked");
                world.setBlockAndUpdate(pass,Blocks.STONE.defaultBlockState());
                requireForm(m);
                world.removeBlock(pass,false);
                world.setBlockAndUpdate(air,Blocks.STONE.defaultBlockState());
                check(!m.checkPattern(),"Marked air accepted a solid block");
                world.removeBlock(air,false);
                requireForm(m);
                System.out.println("ORBITAL native pass-through and air verified "+spec.id);
            }
            if (m.isFormed()) m.onStructureInvalid();
            m.onStructureFormed();
            if (index==3 && !FOLLOWUP && !PRODUCTION) check(m.getParts().size()==33,"Thirty buffers, two energy hatches and maintenance must bind: "+m.getParts().size());
            if (ORIENTATIONS) {
                check(m.isFlipped()==flipped && m.getFrontFacing()==front,"Formation orientation mismatch");
                verifyFace(p,m,control,front);
                if (index==3) for (var part:m.getParts()) {
                    check(part.hasController(control),"Front panel part not bound to controller");
                    verifyFace(p,m,part.self().getPos(),front);
                }
                else {
                    var part=sample;
                    check(m.getParts().stream().anyMatch(candidate -> candidate.hasController(control) && candidate.self().getPos().equals(part)),"Sample input bus not bound");
                    verifyFace(p,m,part,front);
                }
            }
        } finally { lock.unlock(); }
        collision = virtualCollision(world, m, placement);
        if (SC2 || DF3) {
            for (int dx=-2; dx<=2; dx++) for (int dy=-2; dy<=2; dy++)
                verifyFace(p,m,pos.relative(front.getClockWise(),dx).above(dy),front);
            System.out.println(spec.id+" all 25 service faces reachable with active CTV1");
        }
        System.out.println("ORBITAL formed " + spec.id+" "+front+" flip="+m.isFlipped()+" "+placement.origin());
    }

    private static AABB virtualCollision(Level world, WorkableMultiblockMachine machine, DraconicModel.Placement placement) {
        var volumes=DraconicVolumes.of(world); volumes.update();
        var l=Arrays.stream(volumes.orbital()).filter(s->s.machine==machine).findFirst().orElseThrow().layout();
        check(l!=null,"No server shell");
        for (var page:l.pages().int2ObjectEntrySet()) {
            int key=page.getIntKey(); var cells=page.getValue();
            for (int i=0;i<512;i++) if (cells[i]!=0) {
                var cell=BlockPos.of(placement.pos((byte)(key>>16)*8+(i>>6),(byte)(key>>8)*8+((i>>3)&7),(byte)key*8+(i&7)));
                if (DF3 && (Math.abs(cell.getX()-placement.origin().getX())>38 || cell.getZ()>placement.origin().getZ()+14)) continue;
                var box=new AABB(cell).deflate(.13);
                if (world.isEmptyBlock(cell) && !world.noCollision(box)) return box;
            }
        }
        throw new AssertionError("No real collision in virtual shell " + machine.getDefinition().getId());
    }
    private static void verifyFace(ServerPlayer player, WorkableMultiblockMachine controller, BlockPos at, Direction front) {
        var world=player.serverLevel();
        var target=Vec3.atCenterOf(at);
        var source=Vec3.atCenterOf(at.relative(front,16));
        var hit=world.clip(new ClipContext(source,target,ClipContext.Block.OUTLINE,ClipContext.Fluid.NONE,player));
        check(hit.getBlockPos().equals(at) && hit.getDirection()==front,"Native port face obstructed: "+controller.getDefinition().getId()+" "+at+" hit="+hit);
        var near=Vec3.atCenterOf(at.relative(front));
        check(world.noCollision(new AABB(near,source).inflate(.13)),"Static shell or solid in service path: "+at);
    }
    private static void requireForm(WorkableMultiblockMachine m) {
        if (m.checkPattern()) return;
        var e=m.getMultiblockState().error;
        throw new AssertionError("Cannot form "+m.getDefinition().getId()+": "+e.getErrorInfo().getString()+" at "+e.getPos()
                +" found="+m.getLevel().getBlockState(e.getPos())+" expected="+e.getCandidates());
    }
    private static void factoryPorts(Level level, WorkableMultiblockMachine m, DraconicModel.Placement p, Direction front) {
        var casing=java.util.Objects.requireNonNull(ForgeRegistries.BLOCKS.getValue(new ResourceLocation("gtlcore","multi_functional_casing")));
        var buffer=java.util.Objects.requireNonNull(ForgeRegistries.BLOCKS.getValue(new ResourceLocation("gtladditions","me_super_pattern_buffer")));
        for (int dy=-6;dy<=6;dy++) for (int dx=-5;dx<=5;dx++)
            if (dx!=0 || dy!=0) placePort(level,p,front,dx,dy,casing);
        placePort(level,p,front,0,5,GTMachines.AUTO_MAINTENANCE_HATCH.defaultBlockState().getBlock());
        for (int dx:new int[]{-1,1}) placePort(level,p,front,dx,-5,PartAbility.INPUT_ENERGY.getAllBlocks().stream()
                .filter(b -> ForgeRegistries.BLOCKS.getKey(b).getPath().equals("mv_4a_net_energy_input_hatch"))
                .findFirst().orElseThrow());
        for (int dy:new int[]{-4,-2,0,2,4}) for (int dx:new int[]{-5,-4,-3,3,4,5}) placePort(level,p,front,dx,dy,buffer);
        requireForm(m);
        placePort(level,p,front,0,4,buffer);
        check(!m.checkPattern(),"Factory accepted 31 pattern buffers");
        placePort(level,p,front,0,4,GTMachines.ITEM_IMPORT_BUS[GTValues.MV].defaultBlockState().getBlock());
        check(!m.checkPattern(),"Factory accepted a mix of pattern and ordinary material ports");
        placePort(level,p,front,0,4,casing);
        requireForm(m);
        System.out.println("ORBITAL UJ panel: thirty buffers accepted; 31 and mixed ports rejected");
    }
    private static void placePort(Level level, DraconicModel.Placement p, Direction front, int dx,int dy,Block block) {
        var at=BlockPos.of(p.pos(-dx,15+dy,-24));
        level.setBlockAndUpdate(at,block.defaultBlockState());
        var part=MetaMachine.getMachine(level,at);
        if (part!=null) part.setFrontFacing(front);
    }
    private void positionCamera(ServerPlayer p, OrbitalMachineShell.Spec spec, boolean distant) {
        var m=(WorkableMultiblockMachine)MetaMachine.getMachine(p.serverLevel(),control);
        var center=spec.placement(m).center(); var front=DF3?m.getFrontFacing():FRONTS[index]; var side=front.getClockWise();
        int distance=DISTANCE[index]+(distant?72:0);
        var eye=center.add(front.getStepX()*distance+side.getStepX()*distance*.48,
                ALTITUDE[index]+(distant?25:0),front.getStepZ()*distance+side.getStepZ()*distance*.48);
        var aim=center.add(0,ALTITUDE[index]*.47,0); var d=aim.subtract(eye);
        testEye=eye;
        p.setGameMode(GameType.SPECTATOR);
        p.setDeltaMovement(Vec3.ZERO);
        p.connection.teleport(eye.x,eye.y-p.getEyeHeight(),eye.z,(float)Math.toDegrees(Math.atan2(-d.x,d.z)),
                (float)-Math.toDegrees(Math.atan2(d.y,d.horizontalDistance())));
    }
    private void advance(Minecraft mc, Path where, String scope) throws Exception {
        if (DF3) {
            followupEvidence.put("scope", PREVIEW ? "DF-3 JEI, enabled and disabled" : "DF-3 eight orientations and panel rays");
            finishFollowup(mc, where);
            return;
        }
        if (SC2) {
            followupEvidence.put("scope", PREVIEW ? "SC-2 JEI" : "SC-2 eight orientations and panel rays");
            finishFollowup(mc, where);
            return;
        }
        int first = Integer.getInteger("gtl.orbital.first", 0);
        if (++index==OrbitalMachineShell.Spec.ALL.size()) {
            Files.writeString(where.resolve("checks.json"),"{\"status\":\"PASS\",\"scope\":\""+((first==0 || PREVIEW || ORIENTATIONS) ? scope : "factory: native structure, thirty buffers, collision, idle, synthetic WORKING, stop and removal")+"\"}");
            step=-1; mc.stop();
        } else { step=1; age=0; }
    }
    private void jei(OrbitalMachineShell.Spec spec) {
        var r=java.util.Objects.requireNonNull(PreviewJeiAudit.runtime);
        var def=GTRegistries.MACHINES.get(spec.id);
        var mgr=r.getRecipeManager();
        var recipe=mgr.createRecipeLookup(MultiblockInfoCategory.RECIPE_TYPE).get().filter(v->v.definition==def).findFirst().orElseThrow();
        widget=((ModularWrapper<?>)recipe).getWidget();
        r.getRecipesGui().showRecipes(mgr.getRecipeCategory(MultiblockInfoCategory.RECIPE_TYPE),List.of(recipe),List.of());
    }
    private void onServer(Minecraft mc, Consumer<ServerPlayer> callback) {
        var server=mc.getSingleplayerServer(); var id=mc.player.getUUID();
        pending=CompletableFuture.runAsync(()->callback.accept(server.getPlayerList().getPlayer(id)),server);
    }
    private void shot(Minecraft mc, Path where,String label) throws Exception {
        try (var image=Screenshot.takeScreenshot(mc.getMainRenderTarget())) { image.writeToFile(where.resolve(index+"-"+label+".png")); }
        System.out.println("ORBITAL captured "+index+"-"+label);
    }
    private void next(){step++; age=0;}
    private static void check(boolean ok,String message){if(!ok)throw new AssertionError(message);}
}
