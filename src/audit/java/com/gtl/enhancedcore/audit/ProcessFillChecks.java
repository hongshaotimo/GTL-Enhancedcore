package com.gtl.enhancedcore.audit;

import static com.gtl.enhancedcore.common.processreview.ReviewData.*;
import static com.gtl.enhancedcore.common.processreview.FillData.*;
import com.gtl.enhancedcore.common.processreview.ReviewNetwork;
import com.gtl.enhancedcore.common.processreview.RetireData;
import com.gtl.enhancedcore.common.processreview.RoutePlans;
import com.gtl.enhancedcore.mixin.gtceu.BlockPatternAccessor;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableElectricMultiblockMachine;
import com.gregtechceu.gtceu.common.data.GTMachines;
import com.gregtechceu.gtceu.common.item.IntCircuitBehaviour;
import com.gregtechceu.gtceu.common.machine.multiblock.part.FluidHatchPartMachine;
import com.gregtechceu.gtceu.api.GTValues;
import org.gtlcore.gtlcore.api.pattern.AdvancedBlockPattern;
import org.gtlcore.gtlcore.common.item.UltimateTerminalBehavior;

import appeng.api.crafting.PatternDetailsHelper;
import appeng.api.crafting.IPatternDetails;
import appeng.api.networking.crafting.*;
import com.gregtechceu.gtceu.api.machine.WorkableTieredMachine;
import appeng.api.config.Actionable;
import appeng.api.networking.security.IActionSource;
import appeng.api.storage.MEStorage;
import net.minecraft.network.chat.Component;
import appeng.api.networking.GridHelper;
import appeng.api.stacks.*;
import appeng.helpers.patternprovider.PatternContainer;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.recipe.RecipeHelper;
import com.gtl.enhancedcore.client.processreview.ReviewScreen;
import com.gtl.enhancedcore.common.item.PatternGeneratorRecipes;
import com.gtl.enhancedcore.common.recipe.iv.IvBuffers;
import com.gtl.enhancedcore.mixin.gtlcore.PatternCutBufferAccess;
import com.lowdragmc.lowdraglib.side.fluid.FluidStack;
import net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket;
import org.gtlcore.gtlcore.common.item.VirtualIngredientBehavior;
import org.gtlcore.gtlcore.integration.ae2.pattern.PatternQuickUploadMetadata;
import org.gtlcore.gtlcore.integration.ae2.graph.GtlPatternCatalog;
import org.gtlcore.gtlcore.integration.ae2.graph.PatternFingerprint;
import appeng.core.definitions.AEBlocks;
import com.google.gson.GsonBuilder;
import com.gregtechceu.gtceu.api.block.MetaMachineBlock;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.registry.GTRegistries;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;
import org.gtlcore.gtlcore.common.machine.multiblock.part.ae.MEPatternBufferPartMachine;
import org.lwjgl.glfw.GLFW;

/** Explicitly marked child client only; the world and all machines are newly created. */
@Mod("enhancedcore_audit")
public final class ProcessFillChecks {
    private static final boolean RETIRE=Boolean.getBoolean("gtl.enhancedcore.processRetireAudit");
    private static final String TEST="process-"+(RETIRE?"retire":"fill");
    private static final Path ROOT = Path.of(System.getProperty("gtl.audit.projectRoot", "."), "_work/20261229-"+TEST).toAbsolutePath().normalize();
    private static final String WORLD = TEST+"-"+System.getProperty(RETIRE?"gtl.retire.run":"gtl.fill.run","probe");
    private static final BlockPos ANCHOR = new BlockPos(0, 96, 16), TARGET=new BlockPos(0,96,21),CHEM=new BlockPos(-6,96,3),
            OTHER = new BlockPos(10, 96, 11), AE = new BlockPos(4,96,13), EX = new BlockPos(7,96,13);
    private static final InteractionHand HAND = InteractionHand.MAIN_HAND;
    private final List<String> checks = new ArrayList<>(), failures = new ArrayList<>();
    private final List<Map<String, Object>> captures = new ArrayList<>();
    private final Map<String, Object> evidence = new LinkedHashMap<>();
    private Path directory;
    private int stage, frames, ticks;
    private long stageStarted = System.nanoTime();
    private boolean done, opened, connected;
    private volatile boolean serverDone, serverStopped;
    private volatile Throwable serverFailure;

    public ProcessFillChecks() {
        MinecraftForge.EVENT_BUS.addListener(this::tick);
        MinecraftForge.EVENT_BUS.addListener(this::render);
        MinecraftForge.EVENT_BUS.addListener(this::stopped);
        if(RETIRE)MinecraftForge.EVENT_BUS.addListener(this::supplyPower);
    }
    private volatile boolean poweringOld,oldComplete;
    private void supplyPower(TickEvent.ServerTickEvent event) {
        if(!poweringOld||event.phase!=TickEvent.Phase.END)return;
        var m=(WorkableTieredMachine)MetaMachine.getMachine(event.getServer().overworld(),OLD_MACHINE);
        m.energyContainer.addEnergy(m.energyContainer.getEnergyCapacity());
        if(!m.exportFluids.getFluidInTank(0).isEmpty()){
            poweringOld=false;oldComplete=true;
        }
    }
    private void stopped(ServerStoppedEvent event) { serverStopped = true; }
    private void render(TickEvent.RenderTickEvent event) {
        if (!done && event.phase == TickEvent.Phase.END && Minecraft.getInstance().getOverlay() == null) frames++;
    }
    private int stableFrame = -1;
    private boolean rendered() {
        if (stableFrame<0) stableFrame=frames;
        return frames-stableFrame>=6;
    }
    private void next(int value) { stage = value; frames = 0; stableFrame = -1; stageStarted = System.nanoTime(); }

    private void tick(TickEvent.ClientTickEvent event) {
        if (done || event.phase != TickEvent.Phase.END || !RETIRE && !Boolean.getBoolean("gtl.enhancedcore.processFillAudit")) return;
        Minecraft mc = Minecraft.getInstance();
        try {
            if (++ticks > 21000 || stage > 1 && System.nanoTime() - stageStarted > 390_000_000_000L)
                throw new AssertionError("Client audit timeout at stage " + stage);
            if (serverFailure != null) throw new AssertionError("Server fixture failed", serverFailure);
            if (mc.getOverlay() != null) return;
            switch (stage) {
                case 0 -> {
                    directory = mc.gameDirectory.toPath().toAbsolutePath().normalize();
                    require(directory.getParent().equals(ROOT) && Files.isRegularFile(directory.resolve(TEST+".marker")), "Marked isolated client directory");
                    if (mc.screen instanceof com.gtl.enhancedcore.client.gui.ChangelogScreen) { mc.screen.onClose(); return; }
                    if (!(mc.screen instanceof TitleScreen)) return;
                    require(mc.level == null && mc.getConnection() == null && !Files.exists(directory.resolve("saves/" + WORLD)), "Fresh isolated world only");
                    Files.createDirectories(directory.resolve("screenshots"));
                    var rules = new GameRules(); rules.getRule(GameRules.RULE_DAYLIGHT).set(false, null);
                    rules.getRule(GameRules.RULE_WEATHER_CYCLE).set(false, null); rules.getRule(GameRules.RULE_RANDOMTICKING).set(0, null);
                    next(1);
                    mc.createWorldOpenFlows().createFreshLevel(WORLD, new LevelSettings("Process Terminal Audit", GameType.CREATIVE,
                            false, Difficulty.PEACEFUL, true, rules, WorldDataConfiguration.DEFAULT), new WorldOptions(20261110L, false, false),
                            r -> r.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions());
                }
                case 1 -> {
                    if (mc.level == null || mc.player == null || mc.gameMode == null || mc.getSingleplayerServer() == null) return;
                    mc.setScreen(null); mc.options.pauseOnLostFocus = false; mc.options.hideGui = false;
                    opened=true;
                    server(mc, this::setup); next(2);
                }
                case 2 -> {
                    if (!serverDone || frames < 80) return;
                    server(mc, this::connect); next(3);
                }
                case 3 -> {
                    if (!serverDone || frames < 85) return;
                    resize(mc,960,600,2);
                    mc.getConnection().send(new ServerboundPlayerCommandPacket(mc.player,ServerboundPlayerCommandPacket.Action.PRESS_SHIFT_KEY));
                    var result=mc.gameMode.useItemOn(mc.player,HAND,new BlockHitResult(ANCHOR.getCenter(),Direction.UP,ANCHOR,false));
                    mc.getConnection().send(new ServerboundPlayerCommandPacket(mc.player,ServerboundPlayerCommandPacket.Action.RELEASE_SHIFT_KEY));
                    require(result.consumesAction(),"Shift use on live network");
                    next(4);
                }
                case 4 -> {
                    if (frames<35) return;
                    require(mc.player.getItemInHand(HAND).getTagElement("ProcessTerminalGrid")!=null,"Network binding synchronized");
                    openMachine(mc,TARGET); next(5);
                }
                case 5 -> {
                    if (!ready(mc,"gtceu:qft")) return;
                    evidence.put("network",rows(mc)); capture(mc,"target",480,300);
                    enter(mc); next(6);
                }
                case 6 -> {
                    if(!page(mc,Step.LIST)) return;
                    capture(mc,"routes",480,300);
                    var visible=visible(mc); evidence.put("candidates",visible);
                    var sixteen=visible.stream().filter(o->o.circuit()==2 && o.reason()==Reason.OK).findFirst().orElseThrow();
                    require(sixteen.copies()==2,"Two old water patterns grouped as one new route");
                    require(visible.stream().anyMatch(o->o.circuit()==1 && o.reason()==Reason.OK),"Circuit 1 accepted");
                    require(visible.stream().anyMatch(o->o.reason()==Reason.SOURCE),"Partial old pattern guarded");
                    require(visible.stream().anyMatch(o->o.reason()==Reason.CHANCE),"Chance route guarded");
                    var search=(net.minecraft.client.gui.components.EditBox)field(mc.screen,"search");
                    require(search.visible&&mc.screen.mouseClicked(search.getX()+3,search.getY()+4,0),"AE search is available in fill mode");
                    for(char letter:"jinghuashui".toCharArray())mc.screen.charTyped(letter,0);
                    require(visible(mc).size()==3&&visible(mc).stream().noneMatch(o->o.reason()==Reason.CHANCE),
                            "Pinyin resolves all three water source groups");
                    next(70);
                }
                case 70 -> {
                    if(frames<14)return;
                    capture(mc,"search",480,300);
                    var search=(net.minecraft.client.gui.components.EditBox)field(mc.screen,"search");
                    require(mc.screen.mouseClicked(search.getX()+3,search.getY()+4,1)&&visible(mc).size()==4,
                            "Right-click clears the filter");
                    click(mc,width(mc)-25,13); next(7);
                }
                case 7 -> {
                    if(frames<12)return;
                    require((int)field(pane(mc),"runs")==100,"100-batch display only");
                    capture(mc,"trial",480,300);
                    click(mc,90,82);next(8);
                }
                case 8 -> {
                    if(frames<14||detail(mc)==null)return;
                    var d=detail(mc);
                    require(d.candidate()!=null && d.candidate().materials().stream().anyMatch(m->m.section()==Section.CATALYST&&m.icon().circuit()>=1&&m.amount()==1),"Candidate comparison fixed circuit");
                    evidence.put("comparison",d);capture(mc,"route",480,300);
                    click(mc,width(mc)-42,13); next(9);
                }
                case 9 -> {
                    if(frames<10)return;
                    require(field(mc.screen,"compare")==null,"Selected candidate returned to list");
                    click(mc,36,height(mc)-12);next(10);
                }
                case 10 -> {
                    if(frames<10)return;
                    require(((java.util.Set<?>)field(pane(mc),"checked")).size()==2,"Bulk selects two safe routes only");
                    click(mc,width(mc)-42,height(mc)-12);next(11);
                }
                case 11 -> {
                    if(!page(mc,Step.PREVIEW)) return;
                    var rows=visible(mc);
                    require(rows.size()==2&&rows.get(0).slot()!=rows.get(1).slot(),"Distinct slot reservations");
                    evidence.put("pinned",rows);capture(mc,"preview",480,300);
                    int slot=rows.getLast().slot();
                    server(mc,p->{
                        require(empty(qftBuffer),"Planning did not touch the target");
                        qftBuffer.getTerminalPatternInventory().setItemDirect(slot,recipe(p,"gtceu:qft/make_miracle_crystal"));
                        occupied=slot;
                    });
                    next(12);
                }
                case 12 -> {
                    if(!serverDone||frames<12)return;
                    click(mc,width(mc)-46,height(mc)-12);next(13);
                }
                case 13 -> {
                    if(!page(mc,Step.STOPPED))return;
                    require(state(mc).reason()==Reason.CHANGED&&state(mc).written()==0,"Competing insert invalidates complete preview");
                    capture(mc,"conflict",480,300);
                    server(mc,p->{
                        require(occupied>=0 && !qftBuffer.getPatternInventory().getStackInSlot(occupied).isEmpty()
                            && qftBuffer.getAvailablePatterns().size()==1,"No overwrite or alternate destination");
                        qftBuffer.getTerminalPatternInventory().setItemDirect(occupied,ItemStack.EMPTY);
                        setProgram(IntCircuitBehaviour.stack(0));
                    });next(15);
                }
                case 15 -> {
                    if(!serverDone||frames<15)return;
                    click(mc,width(mc)-45,height(mc)-12);next(16);
                }
                case 16 -> {if(ready(mc,"gtceu:qft")){enter(mc);next(50);}}
                case 50 -> {
                    if(!page(mc,Step.LIST))return;
                    evidence.put("sharedZero",visible(mc));
                    require(visible(mc).stream().filter(o->o.reason()==Reason.CIRCUIT && o.material()!=null &&
                            o.material().circuit()==0).count()==2,"Shared circuit 0 is distinct from no circuit");
                    capture(mc,"circuit-conflict",480,300);
                    mc.screen.onClose();
                    server(mc,p->{
                        require(empty(qftBuffer),"No changes on circuit conflict");
                        setProgram(ItemStack.EMPTY);
                    });
                    next(51);
                }
                case 51 -> {
                    if(!serverDone||frames<16)return;
                    resize(mc,1280,720,3);next(49);
                }
                case 49 -> {if(ready(mc,"gtceu:qft")){enter(mc);next(17);}}
                case 17 -> {
                    if(!page(mc,Step.LIST))return;
                    click(mc,38,height(mc)-12);next(18);
                }
                case 18 -> {
                    if(frames<12)return;
                    capture(mc,"routes-gui3",427,240);click(mc,width(mc)-41,height(mc)-12);next(19);
                }
                case 19 -> {
                    if(!page(mc,Step.PREVIEW))return;
                    resize(mc,960,720,3);next(20);
                }
                case 20 -> {
                    if(frames<16)return;
                    capture(mc,"compact",320,240);
                    var s=state(mc);
                    replay=new Command(s.session(),s.token(),Op.CONFIRM,s.target(),List.of());
                    click(mc,width(mc)-49,height(mc)-12);
                    ReviewNetwork.send(replay);
                    next(21);
                }
                case 21 -> {
                    if(!page(mc,Step.DONE))return;
                    require(state(mc).written()==2,"Batch finished exactly twice");
                    ReviewNetwork.send(replay);
                    resize(mc,960,600,2);next(22);
                }
                case 22 -> {
                    if(frames<26)return;
                    capture(mc,"done",480,300);
                    server(mc,this::verifyWater); next(23);
                }
                case 23 -> {
                    if(!serverDone||frames<8)return;
                    if(RETIRE){click(mc,42,height(mc)-12);next(115);}
                    else{click(mc,width(mc)-45,height(mc)-12);next(24);}
                }
                case 24 -> {if(ready(mc,"gtceu:qft")){enter(mc);next(25);}}
                case 25 -> {
                    if(!page(mc,Step.LIST))return;
                    evidence.put("repeat", visible(mc));
                    require(visible(mc).stream().filter(o->o.reason()==Reason.EXISTS).count()==2,"Reopen detects deployed water routes");
                    capture(mc,"installed",480,300);
                    mc.screen.onClose();mc.screen.onClose();
                    server(mc,p->{
                        power(p,TARGET);
                        testDispatch(qftBuffer);
                        p.teleportTo(p.serverLevel(),CHEM.getX()+.5,96,CHEM.getZ()-2.5,0,6);
                        if(RETIRE)startOrder(p,false);
                    });next(RETIRE?110:26);
                }
                case 26 -> { if(!serverDone||frames<35)return;openMachine(mc,CHEM);next(27); }
                case 27 -> { if(ready(mc,"gtceu:large_chemical_reactor")){enter(mc);next(28);} }
                case 28 -> {
                    if(!page(mc,Step.LIST))return;
                    evidence.put("short",visible(mc));capture(mc,"missing",480,300);
                    require(visible(mc).stream().anyMatch(o->o.reason()==Reason.MISSING),"Missing physical catalyst blocks a route");
                    mc.screen.onClose();mc.screen.onClose();
                    server(mc,p->configure(chemicalBuffer,true,999));
                    next(29);
                }
                case 29 -> {if(!serverDone||frames<20)return;openMachine(mc,CHEM);next(30);}
                case 30 -> {if(ready(mc,"gtceu:large_chemical_reactor")){enter(mc);next(31);}}
                case 31 -> {
                    if(!page(mc,Step.LIST))return;
                    if(chemicalTest==0){
                        evidence.put("oneShort",visible(mc));
                        require(visible(mc).stream().anyMatch(o->o.reason()==Reason.MISSING&&o.amount()==1
                                &&o.material().fluid()),"Missing 1 mB is reported exactly");
                        capture(mc,"one-short",480,300);
                        mc.screen.onClose();mc.screen.onClose();
                        server(mc,p->configure(chemicalBuffer,true,1000));chemicalTest++;next(29);return;
                    }
                    evidence.put("chemical",visible(mc));capture(mc,"fixed",480,300);
                    require(visible(mc).stream().anyMatch(o->o.reason()==Reason.OK&&o.fixed()==3),"Target shared item/fluid and dedicated catalyst accepted");
                    click(mc,38,height(mc)-12);next(32);
                }
                case 32 -> {if(frames<10)return;click(mc,width(mc)-42,height(mc)-12);next(33);}
                case 33 -> {
                    if(!page(mc,Step.PREVIEW))return;
                    require(visible(mc).stream().anyMatch(o->o.fixed()==3&&o.slot()==2),"Dedicated catalyst determines slot 3");
                    if(chemicalTest==1){click(mc,90,82);next(52);return;}
                    capture(mc,"chemical-preview",480,300);
                    click(mc,width(mc)-45,height(mc)-12); next(34);
                }
                case 34 -> {
                    if(!page(mc,Step.DONE)||frames<30)return;
                    server(mc,this::verifyChemical);next(35);
                }
                case 35 -> {
                    if(!serverDone||frames<8)return;
                    mc.screen.onClose();mc.screen.onClose();
                    next(55);
                }
                case 52 -> {
                    if(frames<18||detail(mc)==null||!rendered())return;
                    var list=detail(mc).candidate().materials();
                    evidence.put("virtual",list);
                    require(list.stream().filter(m->m.supply()==Supply.SHARED).count()==2&&list.stream().anyMatch(
                            m->m.supply()==Supply.SLOT_VIRTUAL),"Pinned preview shows shared and virtual slot catalysts separately");
                    capture(mc,"virtual",480,300);mc.screen.onClose();
                    server(mc,p->configure(chemicalBuffer,true,999));
                    next(53);
                }
                case 53 -> {
                    if(!serverDone||!page(mc,Step.PREVIEW))return;
                    click(mc,width(mc)-45,height(mc)-12);next(54);
                }
                case 54 -> {
                    if(!page(mc,Step.STOPPED))return;
                    require(state(mc).reason()==Reason.CHANGED&&state(mc).written()==0,"Catalyst changed after preview prevents writing");
                    capture(mc,"changed-catalyst",480,300);
                    mc.screen.onClose();mc.screen.onClose();
                    server(mc,p->{
                        require(empty(chemicalBuffer),"No chemical pattern written on change");
                        configure(chemicalBuffer,false,1000);
                    });
                    chemicalTest++;next(29);
                }
                case 55 -> {
                    if(!serverDone||frames<(RETIRE?182:100))return;
                    server(mc,p->{
                        verifyProduction(p,1);
                        testDispatch(qftBuffer);testDispatch(chemicalBuffer);
                    });next(56);
                }
                case 56 -> {
                    if(!serverDone||frames<(RETIRE?182:100))return;
                    server(mc,p->verifyProduction(p,2));next(57);
                }
                case 57 -> {
                    if(!serverDone||frames<10)return;
                    if(RETIRE){server(mc,p->submitOrder(p,false));next(128);return;}
                    server(mc,this::moreRoutes);next(58);
                }
                case 58 -> {if(!serverDone||frames<30)return;openMachine(mc,CHEM);next(59);}
                case 59 -> {if(ready(mc,"gtceu:large_chemical_reactor")){enter(mc);next(60);}}
                case 60 -> {
                    if(!page(mc,Step.LIST))return;
                    var rows=visible(mc);
                    evidence.put("mixed",rows);
                    capture(mc,"multi",480,300);
                    var search=(net.minecraft.client.gui.components.EditBox)field(mc.screen,"search");
                    int lock=search.getX()+search.getWidth()+14;
                    require(mc.screen.mouseClicked(lock,search.getY()+4,0)&&visible(mc).size()<rows.size()
                            &&visible(mc).stream().anyMatch(o->o.reason()==Reason.EXTRA_INPUT),"Catalyst filter includes existing costs");
                    require(mc.screen.mouseClicked(lock,search.getY()+4,0)&&visible(mc).size()==rows.size(),"All routes restored");
                    require(rows.stream().anyMatch(o->o.reason()==Reason.EXTRA_INPUT),"Previously encoded physical catalysts flagged as additional cost");
                    var groups=(Map<?,?>)field(pane(mc),"groups");
                    var multi=rows.stream().filter(o->o.reason()==Reason.OK&&((List<?>)groups.get(o.source())).size()>1).findFirst().orElseThrow();
                    multiId=multi.source();
                    click(mc,38,height(mc)-12);
                    var marked=(java.util.Set<?>)field(pane(mc),"checked");
                    require(!marked.isEmpty()&&!marked.contains(multiId),"Select-all skips undecided alternatives");
                    int i=rows.indexOf(multi);
                    require(i>=0&&i<7,"Choice in view");
                    click(mc,18,82+i*26);next(61);
                }
                case 61 -> {
                    if(frames<18||detail(mc)==null||!rendered())return;
                    capture(mc,"choose",480,300);
                    click(mc,width(mc)-42,13);next(62);
                }
                case 62 -> {
                    if(frames<14)return;
                    require(((java.util.Set<?>)field(pane(mc),"checked")).contains(multiId),"Manual route picker confirms a choice");
                    click(mc,width(mc)-42,height(mc)-12);next(63);
                }
                case 63 -> {
                    if(!page(mc,Step.PREVIEW))return;
                    var plan=visible(mc);evidence.put("capacity",plan);
                    capture(mc,"capacity",480,300);
                    require(plan.size()>1&&plan.stream().filter(o->o.reason()==Reason.OK&&o.slot()==0).count()==1
                        &&plan.stream().filter(o->o.reason()==Reason.FULL).count()==plan.size()-1,"Reserved slots cannot be repurposed");
                    click(mc,width(mc)-48,height(mc)-12);mc.screen.onClose();next(64);
                }
                case 64 -> {
                    if(!page(mc,Step.STOPPED))return;
                    require(state(mc).reason()==Reason.CANCELLED&&state(mc).written()==0,"Immediate stop during preflight prevents all writes");
                    capture(mc,"cancelled",480,300);
                    server(mc,p->{
                        require(mixedBefore.equals(sources(p))&&chemicalBuffer.getPatternInventory().getStackInSlot(0).isEmpty(),
                                "No sources or cancelled target changed");
                        for(int i=1;i<36;i++)if(i!=2)require(!((PatternCutBufferAccess)chemicalBuffer).enhancedcore$cutItems()[i]
                                .getStackInSlot(0).isEmpty(),"Reserved catalyst still present in slot "+(i+1));
                    });
                    next(65);
                }
                case 65 -> {if(serverDone&&frames>=10){mc.screen.onClose();mc.screen.onClose();disconnect(mc);}}
                case 14 -> { if(mc.level==null && mc.getSingleplayerServer()==null && serverStopped)finish(mc); }
                default -> {if(!RETIRE)throw new IllegalStateException(); retireTick(mc);}
            }
        } catch (Throwable failure) {
            failures.add("stage " + stage + ": " + failure); failure.printStackTrace(); serverFailure = null;
            if (stage == 14 || mc.level == null && mc.getSingleplayerServer() == null) finish(mc); else disconnect(mc);
        }
    }

    private Object retire(Minecraft mc)throws Exception{return field(mc.screen,"retirement");}
    private RetireData.Update routeState(Minecraft mc)throws Exception{return (RetireData.Update) field(retire(mc),"state");}
    @SuppressWarnings("unchecked")
    private List<RetireData.Route> routes(Minecraft mc)throws Exception{
        return List.copyOf((List<RetireData.Route>)field(retire(mc),"visible"));
    }
    private boolean routesReady(Minecraft mc,RetireData.Step step)throws Exception{
        if(frames<20||!(mc.screen instanceof ReviewScreen))return false;
        if(retire(mc)==null)throw new AssertionError("No route selection in "+field(mc.screen,"report"));
        var update=routeState(mc);
        if(update==null||(boolean)field(retire(mc),"waiting")||!rendered())return false;
        if(update.step()!=step)throw new AssertionError("Expected "+step+" got "+update);
        return true;
    }
    private void action(Minecraft mc)throws Exception{click(mc,width(mc)-48,height(mc)-12);}
    private GtlPatternCatalog catalog;
    private void testPlans(ServerPlayer p,MEPatternBufferPartMachine buffer,boolean switched,String name){
        var service=buffer.getMainNode().getNode().getGrid().getCraftingService();
        var data=new ArrayList<String>();
        for(var to:buffer.getAvailablePatterns()){
            var key=to.getPrimaryOutput().what();
            var raw=service.getCraftingFor(key);
            var filtered=RoutePlans.select(service,key,raw);
            data.add(key+" "+raw.size()+" -> "+filtered.size());
            require(raw.contains(to)&&raw.size()>1,"Original and new providers remain registered "+key);
            require(filtered.contains(to)&&filtered.size()==raw.size()-(switched?1:0),name+" selects expected plans "+data);
            if(buffer==chemicalBuffer){
                if(catalog==null)catalog=new GtlPatternCatalog();
                var budget=new org.cgse.core.PlanningBudget(2_000_000_000L,5_000_000L,()->false);
                budget.start();
                var snapshot=catalog.capture(buffer.getMainNode().getNode().getGrid(),
                        (appeng.me.service.CraftingService)service,p.serverLevel(),REQUEST,key,budget);
                var options=snapshot.structure().dependencies().getOrDefault(key,List.of()).stream()
                        .map(GtlPatternCatalog.Signature::values).toList();
                record("graph."+name,options.stream().map(o->o.inputs().size()).sorted().toList());
                require(options.size()==(switched?1:2)&&options.contains(PatternFingerprint.capture(to))
                                &&options.contains(PatternFingerprint.capture(oldProcess))!=switched,
                        "Actual GTL planner candidates match both exact slot fingerprints "+name);
            }
            for(var from:raw)if(!filtered.contains(from)){
                require(((appeng.me.service.CraftingService)service).getProviders(from).iterator().hasNext(),"Old provider callable "+key);
                var alone=List.of(from);
                require(RoutePlans.select(service,key,alone)==alone,"No masking without replacement in candidate list");
            }
        }
        record(name,data);
        require(!data.isEmpty()&&prior.equals(sources(p)),"Old stacks unchanged "+name);
    }
    private boolean firstSwitch=true,firstWater=true;
    private BlockPos qftPart,chemicalPart;
    private ItemStack removedNew;
    private void rejoinGrid(ServerPlayer p){
        qftBuffer=buffer(p,qftPart);
        chemicalBuffer=buffer(p,chemicalPart);
        var level=p.serverLevel();
        var node=GridHelper.getExposedNode(level,ANCHOR,Direction.UP);
        // Wireless test connections are transient. Reconnect the saved, unmodified providers.
        for(var other:List.of(qftBuffer.getMainNode().getNode(),chemicalBuffer.getMainNode().getNode(),
                GridHelper.getExposedNode(level,AE,Direction.UP),GridHelper.getExposedNode(level,EX,Direction.UP)))
            if(node.getGrid()!=other.getGrid())GridHelper.createConnection(node,other);
        require(prior.equals(sources(p)),"Original provider slots survived a real world reload");
    }
    private void retireTick(Minecraft mc)throws Exception{
        switch(stage){
            case 80 -> {if(ready(mc,"gtceu:large_chemical_reactor")){action(mc);next(81);}}
            case 81 -> {
                if(!routesReady(mc,RetireData.Step.LIST))return;
                var list=routes(mc);
                capture(mc,"switch-chemical",480,300);
                record("chemicalRoutes",list);
                require(list.size()==1&&list.getFirst().status()==RetireData.Status.READY
                        &&list.getFirst().fixed()==3,"Exactly one validated chemical replacement");
                if(firstSwitch){click(mc,95,83);next(130);return;}
                click(mc,18,83);next(82);
            }
            case 82 -> {if(frames>=9){action(mc);next(83);}}
            case 83 -> {
                if(!routesReady(mc,RetireData.Step.PREVIEW))return;
                if(firstSwitch){
                    server(mc,p->configure(chemicalBuffer,false,999));next(84);return;
                }
                var s=routeState(mc);
                action(mc);
                ReviewNetwork.send(new RetireData.Command(s.session(),s.token(),RetireData.Op.CONFIRM,List.of()));
                next(87);
            }
            case 84 -> {if(serverDone&&frames>16){action(mc);next(85);}}
            case 85 -> {
                if(!routesReady(mc,RetireData.Step.STOPPED))return;
                require(routeState(mc).status()==RetireData.Status.CHANGED,"Reject missing 1 mB on confirmation");
                capture(mc,"switch-stale",480,300);
                mc.screen.onClose();mc.screen.onClose();
                server(mc,p->{testPlans(p,chemicalBuffer,false,"aborted");configure(chemicalBuffer,false,1000);});
                firstSwitch=false;next(86);
            }
            case 86 -> {if(serverDone&&frames>=30){openMachine(mc,CHEM);next(80);}}
            case 87 -> {
                if(!routesReady(mc,RetireData.Step.DONE))return;
                mc.screen.onClose();mc.screen.onClose();
                server(mc,p->{
                    testPlans(p,chemicalBuffer,true,"chemicalActive");
                    configure(chemicalBuffer,false,999);
                });next(88);
            }
            case 88 -> {
                if(!serverDone||frames<60)return;
                server(mc,p->testPlans(p,chemicalBuffer,false,"chemicalFallback"));next(89);
            }
            case 89 -> {
                if(!serverDone||frames<12)return;
                require(mc.gameMode.useItem(mc.player,HAND).consumesAction(),"Open terminal in air");
                next(90);
            }
            case 90 -> {if(ready(mc,"")){action(mc);next(91);}}
            case 91 -> {
                if(!routesReady(mc,RetireData.Step.LIST))return;
                record("fallback",routes(mc));capture(mc,"switch-fallback",480,300);
                require(routeState(mc).history()&&routes(mc).size()==1&&routes(mc).getFirst().status()==RetireData.Status.FALLBACK,
                        "One suspended history record after double confirmation");
                mc.screen.onClose();mc.screen.onClose();
                server(mc,p->{configure(chemicalBuffer,false,1000);p.teleportTo(p.serverLevel(),.5,96,17.5,0,10);});
                next(92);
            }
            case 92 -> {
                if(!serverDone||frames<65)return;
                server(mc,p->{
                    testPlans(p,chemicalBuffer,true,"chemicalResumed");
                    require(cpu.isBusy()&&cpu.getJobStatus()!=null&&cpu.getJobStatus().crafting().what().equals(oldProcess.getPrimaryOutput().what()),
                            "Old CPU job still pending after switch");
                    place(p,OLD_MACHINE,"gtceu:ev_chemical_reactor");
                    var m=(WorkableTieredMachine)MetaMachine.getMachine(p.serverLevel(),OLD_MACHINE);
                    m.energyContainer.addEnergy(m.energyContainer.getEnergyCapacity());
                    poweringOld=true;
                    startOrder(p,true);
                });next(111);
            }
            case 93 -> {if(serverDone&&ready(mc,"gtceu:qft")){action(mc);next(94);}}
            case 94 -> {
                if(!routesReady(mc,RetireData.Step.LIST))return;
                var list=routes(mc);record("qftRoutes",list);
                capture(mc,"switch",480,300);
                require(list.stream().filter(o->o.status()==RetireData.Status.READY).count()==2
                    &&list.stream().filter(o->o.status()==RetireData.Status.READY).mapToInt(o->o.origins().size()).sum()==3,
                    "Two water circuits and three origins, no partial patterns");
                int i=list.indexOf(list.stream().filter(o->o.origins().size()==2&&o.circuit()==2).findFirst().orElseThrow());
                click(mc,93,83+i*32);next(95);
            }
            case 95 -> {
                if(frames<18||!rendered())return;
                require(field(retire(mc),"detail")!=null,"All duplicates open in detail");
                capture(mc,"switch-detail",480,300);mc.screen.onClose();next(96);
            }
            case 96 -> {if(frames>12){click(mc,36,height(mc)-12);next(97);}}
            case 97 -> {if(frames>12){action(mc);next(98);}}
            case 98 -> {
                if(!routesReady(mc,RetireData.Step.PREVIEW))return;
                require(routes(mc).size()==2,"Preview only selected water processes");
                if(firstWater){
                    server(mc,p->setProgram(IntCircuitBehaviour.stack(2)));next(137);return;
                }
                capture(mc,"switch-preview",480,300);
                resize(mc,960,720,3);next(99);
            }
            case 99 -> {
                if(frames<30||!rendered())return;
                capture(mc,"switch-compact",320,240);action(mc);next(100);
            }
            case 100 -> {
                if(!routesReady(mc,RetireData.Step.DONE))return;
                resize(mc,960,600,2);server(mc,p->testPlans(p,qftBuffer,true,"qftActive"));next(101);
            }
            case 101 -> {
                if(!serverDone||frames<28||!rendered())return;
                capture(mc,"switch-done",480,300);click(mc,37,height(mc)-12);next(102);
            }
            case 102 -> {
                if(!routesReady(mc,RetireData.Step.LIST))return;
                var list=routes(mc);record("active",list);
                require(list.size()==3&&list.stream().allMatch(o->o.status()==RetireData.Status.ACTIVE),"All three groups recorded exactly once");
                capture(mc,"switch-history",480,300);
                mc.screen.onClose();mc.screen.onClose();
                server(mc,p->setProgram(IntCircuitBehaviour.stack(0)));next(116);
            }
            case 103 -> {if(frames>12){action(mc);next(104);}}
            case 104 -> {
                if(!routesReady(mc,RetireData.Step.PREVIEW))return;
                capture(mc,"switch-restore",480,300);action(mc);next(105);
            }
            case 105 -> {
                if(!routesReady(mc,RetireData.Step.DONE))return;
                capture(mc,"switch-restored",480,300);
                server(mc,p->{
                    testPlans(p,qftBuffer,false,"qftRestored");
                    chemicalBuffer.getTerminalPatternInventory().setItemDirect(2,removedNew);
                });
                next(106);
            }
            case 106 -> {
                if(!serverDone||frames<65)return;
                server(mc,p->testPlans(p,chemicalBuffer,false,"chemicalRestored"));next(127);
            }
            case 110 -> {if(serverDone&&frames>=42&&calculation.isDone())next(26);}
            case 111 -> {
                if(!serverDone||!oldComplete&&frames<580||!calculation.isDone())return;
                server(mc,this::returnOldOutput);next(112);
            }
            case 112 -> {
                if(!serverDone||frames<65)return;
                server(mc,p->{verifyOrder(p,false);submitOrder(p,true);});next(113);
            }
            case 113 -> {
                if(!serverDone||frames<150)return;
                server(mc,p->verifyOrder(p,true));next(114);
            }
            case 114 -> {if(serverDone&&frames>15){openMachine(mc,TARGET);next(93);}}
            case 115 -> {
                if(!routesReady(mc,RetireData.Step.LIST))return;
                require(routes(mc).stream().filter(o->o.status()==RetireData.Status.READY).count()==2,
                        "Jump directly from fill receipt rescans newly published targets");
                mc.screen.onClose();next(24);
            }
            case 116 -> {
                if(!serverDone||frames<60)return;
                server(mc,p->testPlans(p,qftBuffer,false,"sharedZeroConflict"));
                require(mc.gameMode.useItem(mc.player,HAND).consumesAction(),"Check shared circuit conflict from air");next(134);
            }
            case 117 -> {
                if(!serverDone||frames<65)return;
                server(mc,p->{
                    testPlans(p,qftBuffer,true,"circuitResumed");
                    qftPart=qftBuffer.getPos().immutable();chemicalPart=chemicalBuffer.getPos().immutable();
                    for(int i=0;i<2;i++)require(IntCircuitBehaviour.getCircuitConfiguration(qftBuffer.getCircuitForRecipe(i))==2-i,
                            "No switch changed circuit "+(2-i));
                });next(118);
            }
            case 118 -> {
                if(!serverDone||frames<12)return;
                catalog=null;cpu=null;calculation=null;
                mc.level.disconnect();mc.clearLevel();mc.setScreen(new TitleScreen());next(119);
            }
            case 119 -> {
                if(!serverStopped||mc.level!=null||mc.getSingleplayerServer()!=null||!(mc.screen instanceof TitleScreen))return;
                var path=directory.resolve("saves/"+WORLD+"/data/gtl_enhancedcore_process_routes.dat");
                var root=net.minecraft.nbt.NbtIo.readCompressed(path.toFile()).getCompound("data");
                var list=root.getList("routes",10);
                require(root.getInt("schema")==1&&list.size()==3&&list.getCompound(0).getLong("restored")==0
                        &&!root.toString().contains("processing_pattern"),"Three active route references persisted without provider items");
                serverStopped=false;
                next(120);mc.createWorldOpenFlows().loadLevel(mc.screen,WORLD);
            }
            case 120 -> {
                if(frames==100||frames==430)record("rejoin."+frames,mc.screen==null?"world":mc.screen.getClass().getName()+" "+mc.screen.getTitle());
                if(frames>2300)throw new AssertionError("World did not reopen "+mc.screen);
                if(mc.screen instanceof net.minecraft.client.gui.screens.ConfirmScreen confirm
                        &&confirm.getTitle().getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents title
                        &&"selectWorld.backupQuestion.experimental".equals(title.getKey())){
                    require(directory.getParent().equals(ROOT)&&Files.isRegularFile(directory.resolve(TEST+".marker"))
                            &&Files.isRegularFile(directory.resolve("saves/"+WORLD+"/data/gtl_enhancedcore_process_routes.dat")),
                            "Continue only the marked disposable world on the experimental-settings screen");
                    for(var child:confirm.children())if(child instanceof net.minecraft.client.gui.components.Button button
                            &&button.active&&net.minecraft.network.chat.CommonComponents.GUI_PROCEED.equals(button.getMessage())){
                        record("experimentalWorldAccepted",true);button.onPress();return;
                    }
                }
                if(mc.level==null||mc.player==null||mc.gameMode==null||mc.getSingleplayerServer()==null)return;
                mc.setScreen(null);next(121);
            }
            case 121 -> {if(frames>=120){server(mc,this::rejoinGrid);next(122);}}
            case 122 -> {
                if(!serverDone||frames<215)return;
                server(mc,p->{
                    testPlans(p,qftBuffer,true,"qftReloaded");testPlans(p,chemicalBuffer,true,"chemicalReloaded");
                    var inv=chemicalBuffer.getTerminalPatternInventory();
                    removedNew=inv.getStackInSlot(2).copy();inv.setItemDirect(2,ItemStack.EMPTY);
                });next(123);
            }
            case 123 -> {
                if(!serverDone||frames<75)return;
                server(mc,p->{
                    var key=oldProcess.getPrimaryOutput().what();
                    var service=chemicalBuffer.getMainNode().getNode().getGrid().getCraftingService();
                    var raw=service.getCraftingFor(key);
                    require(raw.size()==1&&RoutePlans.select(service,key,raw).size()==1&&raw.contains(oldProcess),
                            "Removal of the replacement never suppresses the remaining source");
                });
                require(mc.gameMode.useItem(mc.player,HAND).consumesAction(),"Reopen in air after reload");
                next(124);
            }
            case 124 -> {if(serverDone&&ready(mc,"")){action(mc);next(125);}}
            case 125 -> {
                if(!routesReady(mc,RetireData.Step.LIST))return;
                record("reloaded",routes(mc));
                require(routes(mc).size()==3&&routes(mc).stream().filter(o->o.status()==RetireData.Status.FALLBACK&&o.target()<0).count()==1,
                        "Can restore old processing without the new pattern installed");
                capture(mc,"switch-offline",480,300);click(mc,36,height(mc)-12);next(103);
            }
            case 127 -> {if(serverDone&&frames>=12){mc.screen.onClose();mc.screen.onClose();disconnect(mc);}}
            case 128 -> {if(serverDone&&frames>=45){openMachine(mc,CHEM);next(80);}}
            case 130 -> {if(frames>=15){click(mc,width(mc)-42,13);next(131);}}
            case 131 -> {
                if(frames<15||detail(mc)==null||!rendered())return;
                var list=detail(mc).candidate().materials();
                record("installedSupplies",list);
                require(list.stream().filter(m->m.section()==Section.CATALYST).count()==3
                        &&list.stream().filter(m->m.supply()==Supply.SHARED).count()==2,
                        "Pinned comparison reads published slots and both actual shared conditions");
                capture(mc,"switch-supplies",480,300);mc.screen.onClose();next(132);
            }
            case 132 -> {if(frames>=12){mc.screen.onClose();next(133);}}
            case 133 -> {if(frames>=12){click(mc,18,83);next(82);}}
            case 134 -> {if(serverDone&&ready(mc,"")){action(mc);next(135);}}
            case 135 -> {
                if(!routesReady(mc,RetireData.Step.LIST))return;
                record("circuitHistory",routes(mc));
                require(routes(mc).stream().filter(x->x.status()==RetireData.Status.FALLBACK&&x.issue()==Reason.CIRCUIT).count()==2,
                        "Shared zero reports a separate conflict on both programmed slots");
                capture(mc,"switch-circuits",480,300);mc.screen.onClose();mc.screen.onClose();
                server(mc,p->setProgram(IntCircuitBehaviour.stack(2)));next(136);
            }
            case 136 -> {
                if(!serverDone||frames<65)return;
                server(mc,p->{
                    var s=qftBuffer.getMainNode().getNode().getGrid().getCraftingService();
                    int tested=0;
                    for(var pattern:qftBuffer.getAvailablePatterns()){
                        var key=pattern.getPrimaryOutput().what();
                        var raw=s.getCraftingFor(key);
                        var usable=RoutePlans.select(s,key,raw);
                        boolean two=key.getId().getPath().contains("16");
                        require(raw.size()-usable.size()==(two?1:0)&&usable.contains(pattern),
                                "Shared #2 resumes only the matching slot "+key);
                        tested++;
                    }
                    require(tested==2,"Both circuit assignments tested");
                    setProgram(ItemStack.EMPTY);
                });next(117);
            }
            case 137 -> {if(serverDone&&frames>=15){action(mc);next(138);}}
            case 138 -> {
                if(!routesReady(mc,RetireData.Step.STOPPED))return;
                require(routeState(mc).status()==RetireData.Status.CHANGED,"Batch rejected on late circuit change");
                mc.screen.onClose();mc.screen.onClose();firstWater=false;
                server(mc,p->{testPlans(p,qftBuffer,false,"qftRejected");setProgram(ItemStack.EMPTY);});next(114);
            }
            default -> throw new IllegalStateException("Unknown retirement stage "+stage);
        }
    }

    private final KeyCounter stock=new KeyCounter();
    private static final BlockPos OLD_MACHINE=AE.south();
    private java.util.concurrent.Future<ICraftingPlan> calculation;
    private ICraftingCPU cpu;
    private static Map<String,Long> counts(KeyCounter source){
        var counts=new java.util.TreeMap<String,Long>();
        for(var e:source)if(e.getLongValue()!=0)counts.merge(e.getKey().getId().toString(),e.getLongValue(),Long::sum);
        return counts;
    }
    private IPatternDetails oldProcess;
    private static final IActionSource REQUEST=IActionSource.empty();

    private void startOrder(ServerPlayer p,boolean after){
        var grid=chemicalBuffer.getMainNode().getNode().getGrid();
        var service=grid.getCraftingService();
        if(!after){
            oldProcess=PatternDetailsHelper.decodePattern(provider(p,AE).getStackInSlot(3),p.serverLevel());
            record("stocked",counts(stock));
            record("processors",service.getCpus().stream().map(ICraftingCPU::getAvailableStorage).toList());
            cpu=service.getCpus().stream().filter(c->!c.isBusy()&&c.getAvailableStorage()>0).findFirst().orElseThrow();
        }
        var stack=oldProcess.getPrimaryOutput();
        calculation=service.beginCraftingCalculation(p.serverLevel(),()->REQUEST,stack.what(),stack.amount(),CalculationStrategy.REPORT_MISSING_ITEMS);
    }
    private void submitOrder(ServerPlayer p,boolean after){
        ICraftingPlan plan;
        try{plan=calculation.get();}catch(Exception e){throw new AssertionError(e);}
        var expected=after?chemicalBuffer.getAvailablePatterns().getFirst():oldProcess;
        record(after?"nextPlan":"existingPlan",List.of(plan.getClass().getName(),plan.simulation(),plan.multiplePaths(),
            plan.patternTimes().size(),counts(plan.usedItems()),counts(plan.missingItems()),plan.bytes()));
        require(!plan.simulation()&&plan.patternTimes().size()==1&&Long.valueOf(1).equals(plan.patternTimes().get(expected)),
                "CPU planned one "+(after?"new":"old")+" chemical operation");
        var service=chemicalBuffer.getMainNode().getNode().getGrid().getCraftingService();
        var submit=service.submitJob(plan,null,cpu,true,REQUEST);
        require(submit.successful(),"AE submitted "+(after?"new":"old")+" job "+submit);
        // Standalone jobs have no requester link. Check the CPU and actual returned output.
        require(cpu.isBusy(),"CPU is executing");
    }
    private void returnOldOutput(ServerPlayer p){
        var m=(WorkableTieredMachine)MetaMachine.getMachine(p.serverLevel(),OLD_MACHINE);
        var product=oldProcess.getPrimaryOutput();
        var made=m.exportFluids.getFluidInTank(0);
        var log=new ArrayList<String>();
        for(int i=0;i<m.importItems.getSlots();i++)log.add(m.importItems.getStackInSlot(i).toString());
        for(int i=0;i<m.importFluids.getTanks();i++){
            var fluid=m.importFluids.getFluidInTank(i);
            if(!fluid.isEmpty())log.add(fluid.getAmount()+" "+ForgeRegistries.FLUIDS.getKey(fluid.getFluid()));
        }
        record("oldMachine",List.of(m.getDefinition().getId().toString(),m.getRecipeLogic().getProgress(),
                m.getRecipeLogic().getMaxProgress(),log,made.getAmount()+" "+ForgeRegistries.FLUIDS.getKey(made.getFluid()),m.energyContainer.getEnergyStored(),String.valueOf(cpu.getJobStatus())));
        require(AEFluidKey.of(made.getFluid()).equals(product.what())&&made.getAmount()==product.amount(),
                "Existing job actually powered the original single-block machine after the switch");
        var output=m.exportFluids.drain(product.amount(),false);
        var grid=chemicalBuffer.getMainNode().getNode().getGrid();
        require(output.getAmount()==product.amount()&&grid.getStorageService().getInventory()
                .insert(AEFluidKey.of(output.getFluid()),output.getAmount(),Actionable.MODULATE,REQUEST)==output.getAmount(),
                "Returned actual original machine output to ME");
    }
    private void verifyOrder(ServerPlayer p,boolean after){
        var stack=oldProcess.getPrimaryOutput();
        long count=received.get(stack.what());
        record(after?"nextReceipts":"existingReceipts",List.of(count,cpu.isBusy(),counts(stock)));
        require(!cpu.isBusy()&&count==(after?4L:3L)*stack.amount(),
                (after?"Replacement":"Original")+" job completed exactly once");
        for(var in:entry(p,CATALYST_RECIPE).encodedInputs()){
            var name=in.what().getId().getPath();
            long left=after&&name.equals("phthalic_acid")?2:3;
            require(stock.get(in.what())==left*in.amount(),"Exact payment "+name+" "+left);
        }
        require(prior.equals(sources(p))&&chemicalBuffer.getSharedCatalystTank().getFluidInTank(0).getAmount()==1000
                &&chemicalBuffer.getSharedCatalystInventory().getStackInSlot(0).getCount()==1
                &&((PatternCutBufferAccess)chemicalBuffer).enhancedcore$cutItems()[2].getStackInSlot(0).getCount()==1,
                "New buffer's fixed supplies and all original patterns preserved");
    }

    private void server(Minecraft mc, Consumer<ServerPlayer> action) {
        serverDone = false; var id = mc.player.getUUID();
        mc.getSingleplayerServer().execute(() -> {
            try { action.accept(mc.getSingleplayerServer().getPlayerList().getPlayer(id)); }
            catch (Throwable failure) { serverFailure = failure; }
            finally { serverDone = true; }
        });
    }
    private static void sync(ServerPlayer player) { player.getInventory().setChanged(); player.inventoryMenu.broadcastChanges(); }
    private static void place(ServerPlayer player, BlockPos pos, String id) {
        var definition = GTRegistries.MACHINES.get(new ResourceLocation(id));
        if (definition == null) throw new AssertionError("Missing real machine " + id);
        player.serverLevel().setBlock(pos, definition.defaultBlockState().setValue(
                ((MetaMachineBlock) definition.getBlock()).rotationState.property, Direction.NORTH), 3);
    }
    private static MEPatternBufferPartMachine buffer(ServerPlayer player, BlockPos pos) {
        return (MEPatternBufferPartMachine) MetaMachine.getMachine(player.serverLevel().getChunkAt(pos), pos);
    }
    private static ResourceLocation id(String name) { return new ResourceLocation(name); }

    private static PatternGeneratorRecipes.Entry entry(ServerPlayer player, String name) {
        var recipe = (GTRecipe) player.server.getRecipeManager().byKey(id(name)).orElseThrow(() -> new AssertionError(name));
        return PatternGeneratorRecipes.describe(recipe);
    }

    private static ItemStack recipe(ServerPlayer player, String name) {
        return PatternGeneratorRecipes.encode(entry(player, name), player);
    }

    private static ItemStack item(String name) {
        return new ItemStack(java.util.Objects.requireNonNull(ForgeRegistries.ITEMS.getValue(id(name)), name));
    }

    private static appeng.api.inventories.InternalInventory provider(ServerPlayer player, BlockPos pos) {
        return ((PatternContainer) player.serverLevel().getBlockEntity(pos)).getTerminalPatternInventory();
    }

    private static Object field(Object o, String name) throws Exception {
        var f=o.getClass().getDeclaredField(name);
        f.setAccessible(true);
        return f.get(o);
    }

    private static List<Row> rows(Minecraft mc) throws Exception {
        List<Row> result = new ArrayList<>();
        for (var entry : (List<?>)field(mc.screen,"visible")) result.add((Row)field(entry,"row"));
        return result;
    }

    private static Detail detail(Minecraft mc) throws Exception {
        var pane = field(mc.screen,"compare");
        return pane==null ? null : (Detail)field(pane,"detail");
    }

    private MEPatternBufferPartMachine qftBuffer,chemicalBuffer;
    private int occupied=-1;
    private int chemicalTest;
    private final Map<BlockPos,List<BlockPos>> outputs=new LinkedHashMap<>();
    private final KeyCounter received=new KeyCounter();
    private int multiId;
    private String mixedBefore;
    private Command replay;
    private String prior;
    private int width(Minecraft mc)throws Exception{return (int)field(mc.screen,"w");}
    private int height(Minecraft mc)throws Exception{return (int)field(mc.screen,"h");}
    private void click(Minecraft mc,int x,int y)throws Exception{
        int left=(int)field(mc.screen,"left"),top=(int)field(mc.screen,"top");
        if(!mc.screen.mouseClicked(left+x,top+y,0))throw new AssertionError("Click missed "+x+","+y);
    }
    private Object pane(Minecraft mc)throws Exception{return field(mc.screen,"fill");}
    private void enter(Minecraft mc)throws Exception{click(mc,width(mc)-160,13);}
    private boolean ready(Minecraft mc,String machine)throws Exception{
        if(!(mc.screen instanceof ReviewScreen)||frames<20)return false;
        Report report=(Report)field(mc.screen,"report");
        if(report.phase().ordinal()>Phase.READY.ordinal())throw new AssertionError("Report "+report);
        if(report.phase()!=Phase.READY || !rendered())return false;
        require(machine.equals(report.target()),"Filtered by actual controller "+machine);
        return true;
    }
    private boolean page(Minecraft mc,Step expected)throws Exception{
        if(frames<18||!(mc.screen instanceof ReviewScreen))return false;
        if(pane(mc)==null)throw new AssertionError("No fill page "+field(mc.screen,"report"));
        var u=state(mc);
        if(u==null||(boolean)field(pane(mc),"waiting")||u.step()==Step.WRITING)return false;
        if (!rendered())return false;
        if(u.step()!=expected)throw new AssertionError("Waiting for "+expected+" got "+u);
        return true;
    }
    private Update state(Minecraft mc)throws Exception{return (Update)field(pane(mc),"state");}
    @SuppressWarnings("unchecked")
    private List<Option> visible(Minecraft mc)throws Exception{return List.copyOf((List<Option>)field(pane(mc),"visible"));}
    private void openMachine(Minecraft mc,BlockPos host) {
        require(mc.gameMode.useItemOn(mc.player,HAND,new BlockHitResult(host.getCenter(),Direction.NORTH,host,false)).consumesAction(),"Right click controller "+host);
    }
    private static final String SUPER="gtladditions:me_super_pattern_buffer";
    private static final String NORMAL="gtceu:me_extend_pattern_buffer";
    private static final String CATALYST_RECIPE="gtceu:chemical_reactor/terephthalicacid";
    private static final String WATER16="kubejs:distort/grade_16_purified_water";
    private static final String WATER8="gtceu:brewery/grade_8_purified_water";
    private void record(String name,Object value){evidence.put(name,value);System.out.println("[FillProbe] "+name+" "+value);}
    private static String block(net.minecraft.world.level.block.state.BlockState state){
        return ForgeRegistries.BLOCKS.getKey(state.getBlock()).toString();
    }
    private MEPatternBufferPartMachine build(ServerPlayer player,BlockPos pos,String id, String dest) {
        var level = player.serverLevel();
        int rx=id.endsWith(":qft")?83:6;
        int rz=id.endsWith(":qft")?163:8;
        for(int x=(pos.getX()-rx)>>4;x<=((pos.getX()+rx)>>4);x++)
            for(int z=(pos.getZ()-5)>>4;z<=((pos.getZ()+rz)>>4);z++)level.setChunkForced(x,z,true);
        place(player,pos,id);
        var host=(WorkableElectricMultiblockMachine)MetaMachine.getMachine(level,pos);
        if(host instanceof com.gregtechceu.gtceu.api.machine.feature.IMachineLife life)
            life.onMachinePlaced(player,host.getDefinition().asStack());
        var lock=host.getPatternLock();lock.lock();
        try {
            var pattern=host.getPattern();
            var a=(BlockPatternAccessor)(Object)pattern;
            var c=a.enhanced$getCenterOffset();var arr=a.gtlEnhancedcore$getBlockMatches();
            record(id+".shape",List.of(arr[0][0].length,arr[0].length,arr.length,java.util.Arrays.toString(c)));
            var config=new UltimateTerminalBehavior.AutoBuildSetting();config.setNoHatchMode(false);
            AdvancedBlockPattern.getAdvancedBlockPattern(pattern).autoBuild(player,host.getMultiblockState(),config);
            record(id+".assembled",true);
            var sites=new ArrayList<BlockPos>();var energy=new ArrayList<BlockPos>();
            var previous=new LinkedHashMap<BlockPos,String>();
            var candidates=new java.util.IdentityHashMap<com.gregtechceu.gtceu.api.pattern.TraceabilityPredicate,java.util.Set<String>>();
            for(int z=0;z<arr.length;z++)for(int y=0;y<arr[z].length;y++)for(int x=0;x<arr[z][y].length;x++){
                var cell=arr[z][y][x];
                if(cell.isAny())continue;
                var ids=candidates.computeIfAbsent(cell, t->{
                    var set=new java.util.LinkedHashSet<String>();
                    for(var simple:java.util.stream.Stream.concat(t.common.stream(),t.limited.stream()).toList()){
                        if(simple.candidates==null)continue;
                        var list=simple.candidates.get();
                        if(list!=null)for(var item:list)if(item!=null)set.add(block(item.getBlockState()));
                    }
                    return set;
                });
                if(!ids.contains(dest)&&!ids.contains("gtceu:uv_energy_input_hatch"))continue;
                var at=pos.offset(a.enhanced$chamberOffset(x-c[0],y-c[1],z-c[4],host.getFrontFacing(),host.getUpwardsFacing(),host.isFlipped()));
                var current=block(level.getBlockState(at));
                if(ids.contains(dest))sites.add(at);
                if(ids.contains("gtceu:uv_energy_input_hatch"))energy.add(at);
                if(MetaMachine.getMachine(level,at)!=null)previous.put(at,current);
            }
            record(id+".sites",List.of(sites.size(),energy.size(),previous.toString()));
            if(sites.isEmpty())throw new AssertionError("No "+dest+" site "+candidates.values().stream().flatMap(java.util.Collection::stream).filter(i->i.contains("pattern_buffer")).distinct().toList());
            sites.sort(java.util.Comparator.comparingLong(p->p.distManhattan(pos)));
            BlockPos port=sites.stream().filter(p->!previous.containsKey(p)).findFirst().orElseThrow();
            for(var at:energy)if(previous.getOrDefault(at,"").contains("energy_input_hatch"))
                level.setBlockAndUpdate(at,GTMachines.ENERGY_INPUT_HATCH[GTValues.UEV].defaultBlockState());
            if(energy.stream().noneMatch(p->previous.getOrDefault(p,"").contains("energy_input_hatch"))&&!energy.isEmpty()){
                var at=energy.stream().filter(p->!p.equals(port)&&!previous.containsKey(p)).findFirst().orElseThrow();
                level.setBlockAndUpdate(at,GTMachines.ENERGY_INPUT_HATCH[GTValues.UEV].defaultBlockState());
            }
            place(player,port,dest);
            var outlets=sites.stream().filter(p->!p.equals(port)&&!previous.containsKey(p)
                    &&MetaMachine.getMachine(level,p)==null).limit(id.endsWith(":qft")?2:1).toList();
            for(var at:outlets)level.setBlockAndUpdate(at,GTMachines.FLUID_EXPORT_HATCH[GTValues.UV].defaultBlockState());
            outputs.put(pos,outlets);
            var buffer=buffer(player,port);
            buffer.setCustomName(id.endsWith(":qft")?"量子操纵者 · 净水线":"精密化工 · 新线");
            if(host.isFormed())host.onStructureInvalid();
            if(!host.checkPattern()){
                var e=host.getMultiblockState().error;
                throw new AssertionError("Formation "+id+" "+(e==null?"?":e.getPos()+" "+e.getErrorInfo().getString())+" "+port);
            }
            var commit=(com.gtl.enhancedcore.mixin.gtceu.StructureSearchFormationInvoker)(Object)host;
            require(commit.enhancedcore$updateStructure(level,false,"process-fill")&&host.isFormed(),"Formed "+id);
            require(host.getParts().contains(buffer),"Buffer is a real part of "+id);
            record(id+".host",List.of(port,host.getOverclockVoltage(),host.getRecipeType().registryName.toString(),IvBuffers.isolated(buffer)));
            return buffer;
        }finally{lock.unlock();}
    }

    private void setup(ServerPlayer player) {
        var level=player.serverLevel();
        player.getAbilities().flying=true;player.onUpdateAbilities();level.setDayTime(6000);
        player.teleportTo(level,.5,96,17.5,0,10);
        player.getInventory().selected=0;player.setItemInHand(HAND,item("gtl_enhancedcore:me_process_terminal"));sync(player);
        qftBuffer=build(player,TARGET,"gtceu:qft",SUPER);
        chemicalBuffer=build(player,CHEM,"gtceu:large_chemical_reactor",NORMAL);
        level.setBlock(ANCHOR,((net.minecraft.world.level.block.Block)AEBlocks.CREATIVE_ENERGY_CELL.block()).defaultBlockState(),3);
        if(RETIRE)level.setBlockAndUpdate(ANCHOR.west(),((net.minecraft.world.level.block.Block)AEBlocks.CRAFTING_STORAGE_64K.block()).defaultBlockState());
        level.setBlock(AE,((net.minecraft.world.level.block.Block)AEBlocks.PATTERN_PROVIDER.block()).defaultBlockState(),3);
        level.setBlock(EX,ForgeRegistries.BLOCKS.getValue(id("expatternprovider:ex_pattern_provider")).defaultBlockState(),3);
        place(player,OTHER,SUPER);
        sync(player);
    }
    private String sources(ServerPlayer player){
        var txt=new StringBuilder();
        for(var pos:List.of(AE,EX)) for(int i=0;i<provider(player,pos).size();i++)
            txt.append(provider(player,pos).getStackInSlot(i).save(new CompoundTag()));
        return txt.toString();
    }
    private void connect(ServerPlayer player) {
        var level=player.serverLevel();
        var node=GridHelper.getExposedNode(level,ANCHOR,Direction.UP);
        if(RETIRE)for(var input:entry(player,CATALYST_RECIPE).encodedInputs())stock.add(input.what(),4*input.amount());
        for(var buffer:List.of(qftBuffer,chemicalBuffer))GridHelper.createConnection(node,buffer.getMainNode().getNode());
        for(var p:List.of(AE,EX))GridHelper.createConnection(node,GridHelper.getExposedNode(level,p,Direction.UP));
        node.getGrid().getStorageService().addGlobalStorageProvider(mounts -> mounts.mount(new MEStorage(){
            @Override public void getAvailableStacks(KeyCounter out) {
                for(var entry:received)out.add(entry.getKey(),entry.getLongValue());
                for(var entry:stock)out.add(entry.getKey(),entry.getLongValue());
            }
            @Override public long extract(AEKey key,long amount,Actionable mode,IActionSource source) {
                long taken=Math.min(stock.get(key),amount);
                if(taken>0&&mode==Actionable.MODULATE)stock.remove(key,taken);
                return taken;
            }
            @Override public long insert(AEKey key,long amount,Actionable mode,IActionSource source) {
                if(mode==Actionable.MODULATE)received.add(key,amount);
                return amount;
            }
            @Override public Component getDescription(){return Component.literal("Process fill receipts");}
        }));
        require(buffer(player,OTHER).getMainNode().getNode().getGrid()!=node.getGrid(),"Separate ME grid");
        provider(player,AE).setItemDirect(0,recipe(player,WATER16));
        provider(player,EX).setItemDirect(0,recipe(player,WATER16));
        provider(player,AE).setItemDirect(1,recipe(player,WATER8));
        provider(player,AE).setItemDirect(2,recipe(player,"gtceu:qft/make_miracle_crystal"));
        provider(player,AE).setItemDirect(3,recipe(player,CATALYST_RECIPE));
        var partial=entry(player,"gtceu:antientropy_condensation/grade_16_purified_water");
        var water=PatternDetailsHelper.encodeProcessingPattern(partial.encodedInputs().toArray(GenericStack[]::new),
                partial.encodedOutputs().stream().filter(s->s.what() instanceof AEFluidKey).toArray(GenericStack[]::new));
        PatternQuickUploadMetadata.writeRecipeTypeId(water,partial.recipe().recipeType.registryName);
        provider(player,EX).setItemDirect(1,water);
        prior=sources(player);connected=true;
        record("buffers",List.of(qftBuffer.getTerminalPatternInventory().size(),chemicalBuffer.getTerminalPatternInventory().size()));
    }
    private boolean empty(MEPatternBufferPartMachine b){
        for(int i=0;i<b.getTerminalPatternInventory().size();i++)if(!b.getTerminalPatternInventory().getStackInSlot(i).isEmpty())return false;
        return true;
    }
    private void setProgram(ItemStack stack){
        var inventory=qftBuffer.getSharedCircuitInventory();
        inventory.storage.setStackInSlot(0,stack);
        inventory.onContentsChanged();
    }
    private void configure(MEPatternBufferPartMachine b,boolean virtual,int amount){
        b.getSharedCatalystInventory().setStackInSlot(0,item("gtceu:cadmium_dust"));
        b.getSharedCatalystInventory().onContentsChanged();
        b.getSharedCatalystTank().setFluidInTank(0,FluidStack.create(ForgeRegistries.FLUIDS.getValue(id("gtceu:sulfuric_acid")),amount));
        b.getSharedCatalystTank().onContentsChanged();
        var slot=((PatternCutBufferAccess)b).enhancedcore$cutItems()[2];
        var token=item("gtceu:sodium_bisulfate_dust");
        slot.setStackInSlot(0,virtual?VirtualIngredientBehavior.wrap(token):token);
        slot.onContentsChanged();
    }
    /** A second, entirely synthetic layout in the same disposable world using only real registry recipes. */
    private void moreRoutes(ServerPlayer p){
        var base=entry(p,"gtceu:large_chemical_reactor/terephthalicacid");
        chemicalBuffer.getTerminalPatternInventory().setItemDirect(2,PatternGeneratorRecipes.encode(base,p));
        var slots=((PatternCutBufferAccess)chemicalBuffer).enhancedcore$cutItems();
        for(int i=1;i<36;i++)if(i!=2){
            slots[i].setStackInSlot(0,item("minecraft:nether_star"));
            slots[i].onContentsChanged();
        }
        var map=new LinkedHashMap<AEKey,List<PatternGeneratorRecipes.Entry>>();
        var targets=PatternGeneratorRecipes.recipes(p,base.recipe().recipeType);
        for(var e:targets)for(var product:e.encodedOutputs())
            map.computeIfAbsent(product.what(),k->new ArrayList<>()).add(e);
        var old=PatternGeneratorRecipes.recipes(p,entry(p,CATALYST_RECIPE).recipe().recipeType);
        var chosen=new java.util.HashSet<AEKey>();
        var names=new ArrayList<String>();
        int singles=0,multi=0;
        for(var e:old){
            if(e.encodedOutputs().size()!=1 || e.encodedInputs().isEmpty())continue;
            var key=e.encodedOutputs().getFirst().what();
            if(key.equals(base.encodedOutputs().getFirst().what())||chosen.contains(key))continue;
            var options=map.get(key);
            if(options==null||options.isEmpty()||options.size()>12)continue;
            if(options.size()==1 ? singles>=3 : multi>=5)continue;
            if(options.stream().noneMatch(t->t.encodedOutputs().size()==1&&
                    PatternGeneratorRecipes.bufferInputs(t).size()==t.encodedInputs().size()))continue;
            var stack=PatternGeneratorRecipes.encode(e,p);
            if(stack.isEmpty())continue;
            provider(p,EX).setItemDirect(2+names.size(),stack);
            names.add(e.id());chosen.add(key);
            if(options.size()==1)singles++;else multi++;
            if(multi==5&&singles==3)break;
        }
        record("additionalSources",names);mixedBefore=sources(p);
    }
    private void power(ServerPlayer p, BlockPos pos){
        var machine=(WorkableElectricMultiblockMachine)MetaMachine.getMachine(p.serverLevel(),pos);
        var energy=machine.getEnergyContainer();energy.addEnergy(energy.getEnergyCapacity());
        record("charge."+pos,energy.getEnergyStored());
    }
    private void verifyWater(ServerPlayer player){
        var b=qftBuffer;
        require(b.getAvailablePatterns().size()==2,"Two patterns only after replay");
        var programs=new java.util.TreeSet<Integer>();
        for(int i=0;i<2;i++){
            var item=b.getPatternInventory().getStackInSlot(i);
            var raw=PatternDetailsHelper.decodePattern(item,b.getLevel());
            int circuit=com.gregtechceu.gtceu.common.item.IntCircuitBehaviour.getCircuitConfiguration(b.getCircuitForRecipe(i));
            programs.add(circuit);
            var output=raw.getPrimaryOutput();
            require(output.amount()==1000,"One batch despite 100x trial");
            long volume=output.what().getId().getPath().contains("16")?16000:8000;
            require(circuit==volume/8000,"Slot circuit matches real recipe");
            require(raw.getInputs().length==2 && PatternQuickUploadMetadata.readRecipeTypeIds(item).contains(id("gtceu:qft")),"Typed raw pattern retains circuit");
            var detail=b.getAvailablePatterns().stream().filter(x->x.getPrimaryOutput().equals(output)).findFirst().orElseThrow();
            var input=detail.getInputs();
            require(input.length==1 && input[0].getPossibleInputs()[0].what().getId().toString().equals("minecraft:water")
                    && input[0].getMultiplier()*input[0].getPossibleInputs()[0].amount()==volume,"AE requests water only");
            require(b.getMainNode().getNode().getGrid().getCraftingService().getCraftingFor(output.what()).contains(detail),"AE service sees output "+i);
            record("water."+i,List.of(volume,circuit,output.what().getId().toString(),output.amount()));
        }
        require(programs.equals(java.util.Set.of(1,2)),"Distinct slot-local circuits");
        require(prior.equals(sources(player))&&empty(buffer(player,OTHER))&&empty(chemicalBuffer),"Source, disconnected and unrelated buffers untouched");
    }
    private void testDispatch(MEPatternBufferPartMachine b){
        for(var pattern:b.getAvailablePatterns()){
            var input=pattern.getInputs()[0];
            var key=input.getPossibleInputs()[0];
            var holder=new KeyCounter();holder.add(key.what(),key.amount()*input.getMultiplier());
            require(b.pushPattern(pattern,new KeyCounter[]{holder}),"Real buffer accepted dispatch without a circuit item");
        }
    }
    private void verifyChemical(ServerPlayer p){
        var b=chemicalBuffer;
        require(!b.getPatternInventory().getStackInSlot(2).isEmpty(),"Physical slot 3 written");
        var d=b.getAvailablePatterns().getFirst();
        var input=d.getInputs();
        require(input.length==1&&input[0].getPossibleInputs()[0].what().getId().getPath().equals("phthalic_acid"),"Catalysts excluded from ME costs");
        require(b.getMainNode().getNode().getGrid().getCraftingService().getCraftingFor(d.getPrimaryOutput().what()).contains(d),"Chemical publication reaches grid");
        power(p,CHEM);
        testDispatch(b);
        require(b.getSharedCatalystInventory().getStackInSlot(0).getCount()==1&&
            ((PatternCutBufferAccess)b).enhancedcore$cutItems()[2].getStackInSlot(0).getCount()==1&&
            b.getSharedCatalystTank().getFluidInTank(0).getAmount()==1000,"Slot, shared item and fluid retained");
        require(prior.equals(sources(p)),"Original pattern NBT preserved throughout");
    }
    private void verifyProduction(ServerPlayer p,int pass){
        var made=new LinkedHashMap<String,Long>();
        outputs.forEach((pos,ports)->{
            var m=(WorkableElectricMultiblockMachine)MetaMachine.getMachine(p.serverLevel(),pos);
            for(var at:ports){
                var hatch=(FluidHatchPartMachine)MetaMachine.getMachine(p.serverLevel(),at);
                var fluid=hatch.tank.getFluidInTank(0);
                if(!fluid.isEmpty())made.merge(ForgeRegistries.FLUIDS.getKey(fluid.getFluid()).toString(),fluid.getAmount(),Long::sum);
            }
            var logic=m.getRecipeLogic();
            record("powered."+pass+"."+pos,List.of(logic.isWorking(),logic.getProgress(),logic.getMaxProgress(),m.getEnergyContainer().getEnergyStored()));
        });
        var network=new LinkedHashMap<String,Long>();
        for(var entry:received)network.merge(entry.getKey().getId().toString(),entry.getLongValue(),Long::sum);
        var pending=new LinkedHashMap<String,Long>();
        for(var b:List.of(chemicalBuffer,qftBuffer))for(var entry:b.getBuffer().object2LongEntrySet())
            pending.merge(entry.getKey().getId().toString(),entry.getLongValue(),Long::sum);
        for(var entry:((com.gtladd.gtladditions.common.machine.multiblock.part.MESuperPatternBufferPartMachine)qftBuffer).widePending().entrySet())
            pending.merge(entry.getKey().getId().toString(),entry.getValue().longValueExact(),Long::sum);
        record("outlets."+pass,new LinkedHashMap<>(made));record("received."+pass,network);record("pending."+pass,pending);
        network.forEach((key,value)->made.merge(key,value,Long::sum));
        record("made."+pass,made);
        for(var b:List.of(chemicalBuffer,qftBuffer))for(var pattern:b.getAvailablePatterns()){
            var stack=pattern.getPrimaryOutput();
            require(made.getOrDefault(stack.what().getId().toString(),0L)==pass*stack.amount(),"Actual powered output "+pass+" "+stack);
        }
        require(made.size()==3&&pending.isEmpty(),"All receipts accounted for");
        var b=chemicalBuffer;
        require(b.getSharedCatalystInventory().getStackInSlot(0).getCount()==1&&
                ((PatternCutBufferAccess)b).enhancedcore$cutItems()[2].getStackInSlot(0).getCount()==1&&
                b.getSharedCatalystTank().getFluidInTank(0).getAmount()==1000,"Three fixed catalysts remain after production");
        require(prior.equals(sources(p)),"All source NBT intact after production");
        for(int slot=0;slot<2;slot++){
            int config=IntCircuitBehaviour.getCircuitConfiguration(qftBuffer.getCircuitForRecipe(slot));
            var pattern=PatternDetailsHelper.decodePattern(qftBuffer.getPatternInventory().getStackInSlot(slot),qftBuffer.getLevel());
            require(config==(pattern.getPrimaryOutput().what().getId().getPath().contains("16")?2:1),"Water circuit preserved after production");
        }
    }
    private static void resize(Minecraft mc, int width, int height, int scale) {
        mc.options.guiScale().set(scale); GLFW.glfwSetWindowSize(mc.getWindow().getWindow(), width, height);
        GLFW.glfwPollEvents(); mc.resizeDisplay();
    }
    private void capture(Minecraft mc, String name, int width, int height) throws Exception {
        require(mc.getWindow().getGuiScaledWidth() == width && mc.getWindow().getGuiScaledHeight() == height,
                "Actual GUI logical dimensions " + width + "x" + height);
        String file = "screenshots/" + name + ".png";
        try (var image = Screenshot.takeScreenshot(mc.getMainRenderTarget())) { image.writeToFile(directory.resolve(file)); }
        captures.add(Map.of("file", file, "logicalWidth", width, "logicalHeight", height));
    }
    private void disconnect(Minecraft mc) {
        next(14); if (mc.level != null) mc.level.disconnect(); mc.clearLevel(); mc.setScreen(new TitleScreen());
    }
    private void require(boolean valid, String message) { if (!valid) throw new AssertionError(message); checks.add(message); }
    private void verify(boolean valid, String message) { if (!valid) failures.add(message); else checks.add(message); }
    private void finish(Minecraft mc) {
        done = true;
        try {
            var result = new LinkedHashMap<String, Object>();
            result.put("status", failures.isEmpty() && opened && connected && serverStopped && captures.size() >= 7 ? "PASS" : "FAIL");
            result.put("checks", checks); result.put("failures", failures); result.put("screenshots", captures);
            result.put("evidence", evidence); result.put("worldOpened", opened); result.put("serverStopped", serverStopped);
            Files.writeString(directory.resolve(TEST+"-checks.json"), new GsonBuilder().setPrettyPrinting().create().toJson(result));
        } catch (Exception failure) { failure.printStackTrace(); }
        mc.stop();
    }
}
