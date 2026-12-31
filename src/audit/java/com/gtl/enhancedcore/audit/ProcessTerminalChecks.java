package com.gtl.enhancedcore.audit;

import static com.gtl.enhancedcore.common.processreview.ReviewData.*;

import appeng.api.crafting.PatternDetailsHelper;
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
public final class ProcessTerminalChecks {
    private static final Path ROOT = Path.of(System.getProperty("gtl.audit.projectRoot", "."), "_work/pattern-review-20261227").toAbsolutePath().normalize();
    private static final String WORLD = "process-review-network";
    private static final BlockPos ANCHOR = new BlockPos(0, 96, 1), FIRST = new BlockPos(3, 96, 1),
            SECOND = new BlockPos(6, 96, 1), OTHER = new BlockPos(9, 96, 1), AE = new BlockPos(0,96,5), EX = new BlockPos(3,96,5);
    private static final InteractionHand HAND = InteractionHand.MAIN_HAND;
    private static final BlockPos TARGET = new BlockPos(0,96,4);
    private final List<String> checks = new ArrayList<>(), failures = new ArrayList<>();
    private final List<Map<String, Object>> captures = new ArrayList<>();
    private final Map<String, Object> evidence = new LinkedHashMap<>();
    private Path directory;
    private int stage, frames, ticks;
    private long stageStarted = System.nanoTime();
    private boolean done, opened, connected;
    private volatile boolean serverDone, serverStopped;
    private volatile Throwable serverFailure;

    public ProcessTerminalChecks() {
        MinecraftForge.EVENT_BUS.addListener(this::tick);
        MinecraftForge.EVENT_BUS.addListener(this::render);
        MinecraftForge.EVENT_BUS.addListener(this::stopped);
    }
    private void stopped(ServerStoppedEvent event) { serverStopped = true; }
    private void render(TickEvent.RenderTickEvent event) {
        if (!done && event.phase == TickEvent.Phase.END && Minecraft.getInstance().getOverlay() == null) frames++;
    }
    private void next(int value) { stage = value; frames = 0; stageStarted = System.nanoTime(); }

    private void tick(TickEvent.ClientTickEvent event) {
        if (done || event.phase != TickEvent.Phase.END || !Boolean.getBoolean("gtl.enhancedcore.processReviewAudit")) return;
        Minecraft mc = Minecraft.getInstance();
        try {
            if (++ticks > 18000 || stage > 1 && System.nanoTime() - stageStarted > 90_000_000_000L)
                throw new AssertionError("Client audit timeout at stage " + stage);
            if (serverFailure != null) throw new AssertionError("Server fixture failed", serverFailure);
            if (mc.getOverlay() != null) return;
            switch (stage) {
                case 0 -> {
                    directory = mc.gameDirectory.toPath().toAbsolutePath().normalize();
                    require(directory.getParent().equals(ROOT) && Files.isRegularFile(directory.resolve("process-review.marker")), "Marked isolated client directory");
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
                    server(mc, player -> {
                        var level = player.serverLevel();
                        level.setBlock(ANCHOR, ((net.minecraft.world.level.block.Block)AEBlocks.CREATIVE_ENERGY_CELL.block()).defaultBlockState(), 3);
                        place(player, FIRST, "gtladditions:me_super_pattern_buffer");
                        place(player, SECOND, "gtceu:me_extend_pattern_buffer");
                        place(player, OTHER, "gtladditions:me_super_pattern_buffer");
                        place(player, TARGET, "gtceu:hv_chemical_reactor");
                        level.setBlock(AE,((net.minecraft.world.level.block.Block)AEBlocks.PATTERN_PROVIDER.block()).defaultBlockState(),3);
                        level.setBlock(EX,ForgeRegistries.BLOCKS.getValue(id("expatternprovider:ex_pattern_provider")).defaultBlockState(),3);
                        buffer(player, FIRST).setCustomName("精密化工 · 主线"); buffer(player, SECOND).setCustomName("备用加工线");
                        var terminal = ForgeRegistries.ITEMS.getValue(id("gtl_enhancedcore:me_process_terminal"));
                        player.getInventory().selected = 0; player.setItemInHand(HAND, new ItemStack(terminal));
                        player.getAbilities().flying = true; player.onUpdateAbilities();
                        player.teleportTo(level, .5, 96, 2.5, 180, 15); level.setDayTime(6000); sync(player);
                        verify(level.getRecipeManager().getRecipes().stream().anyMatch(r -> r instanceof GTRecipe gt
                                && gt.id.toString().contains("me_process_terminal") && RecipeHelper.getInputEUt(gt)==7680),
                                "IV assembler recipe registered");
                    });
                    opened = true; next(2);
                }
                case 2 -> {
                    if (!serverDone || frames < 65) return;
                    server(mc,player -> {
                        var level = player.serverLevel();
                        var node = GridHelper.getExposedNode(level,ANCHOR,Direction.UP);
                        for(var p : List.of(FIRST,SECOND)) GridHelper.createConnection(node, buffer(player,p).getMainNode().getNode());
                        for(var p : List.of(AE,EX)) GridHelper.createConnection(node,GridHelper.getExposedNode(level,p,Direction.UP));
                        require(buffer(player, OTHER).getMainNode().getNode().getGrid() != node.getGrid(),"Separate grid");
                        populate(player);
                        connected=true;
                    }); next(3);
                }
                case 3 -> {
                    if (!serverDone || frames<70) return;
                    resize(mc,960,600,2);
                    require(mc.gameMode.useItem(mc.player,HAND).consumesAction(),"Open unbound terminal");
                    next(30);
                }
                case 30 -> {
                    if(!(mc.screen instanceof ReviewScreen s) || frames<25) return;
                    require(((Report)field(s,"report")).phase()==Phase.UNBOUND && rows(mc).isEmpty(),"Unbound terminal reads no network");
                    capture(mc,"unbound",480,300);
                    mc.screen.onClose();next(31);
                }
                case 31 -> {
                    if(frames<22) return;
                    mc.getConnection().send(new ServerboundPlayerCommandPacket(mc.player,ServerboundPlayerCommandPacket.Action.PRESS_SHIFT_KEY));
                    var result=mc.gameMode.useItemOn(mc.player,HAND,new BlockHitResult(ANCHOR.getCenter(),Direction.UP,ANCHOR,false));
                    mc.getConnection().send(new ServerboundPlayerCommandPacket(mc.player,ServerboundPlayerCommandPacket.Action.RELEASE_SHIFT_KEY));
                    require(result.consumesAction(),"Shift use on network block");
                    next(21);
                }
                case 21 -> {
                    if (frames<35) return;
                    require(mc.player.getItemInHand(HAND).getTagElement("ProcessTerminalGrid")!=null,"Handheld binding synchronized");
                    resize(mc,960,600,2);
                    require(mc.gameMode.useItem(mc.player,HAND).consumesAction(),"Handheld right click");
                    next(4);
                }
                case 4 -> {
                    if (!(mc.screen instanceof ReviewScreen s)) return;
                    var rep = (Report) field(s,"report");
                    if (rep.phase().ordinal() < Phase.READY.ordinal()) { frames=0; return; }
                    if (frames<22) return;
                    evidence.put("summary",rep.toString());
                    require(rep.phase()==Phase.READY,"Scan completed: "+rep.phase());
                    var list=rows(mc);
                    evidence.put("rows",list);
                    capture(mc,"overview",480,300);
                    require(rep.providers()==4 && list.size()==expected, "All four real providers and "+expected+" patterns: "+rep.providers()+"/"+list.size());
                    require(list.stream().noneMatch(r -> r.pos().equals(OTHER)), "Unrelated grid excluded");
                    verify(find(list,FIRST,0).state()==State.MATCH && find(list,FIRST,0).copies()==2,"Duplicate pair, same contents");
                    verify(find(list,FIRST,1).state()==State.MATCH,"Reusable fluid and multiple physical catalysts");
                    verify(find(list,FIRST,2).state()==State.MATCH,"Scaled recipe with shared reusable item");
                    verify(find(list,FIRST,3).state()==State.MATCH,"Virtual catalyst");
                    verify(find(list,FIRST,4).state()==State.STALE,"Changed typed recipe detected");
                    verify(find(list,FIRST,5).state()==State.CATALYST,"Unproven catalyst is not a broken recipe");
                    verify(find(list,FIRST,6).state()==State.CHANCE,"Chance recipe classified");
                    verify(find(list,EX,0).state()==State.MATCH && find(list,AE,0).state()==State.MATCH,"AE and ExtendedAE provider slots");
                    verify(find(list,AE,1).state()==State.COMMON && find(list,AE,1).catalysts()==3,
                            "Untagged recipes agree on three catalysts without guessing the machine");
                    verify(find(list,EX,1).state()==State.PARTIAL && find(list,EX,1).catalysts()==1,
                            "Preserve fixed inputs for partial output patterns");
                    require(list.size()>48 && list.get(48).index()==48 && list.getLast().index()==list.size()-1,
                            "Batched result sequence");
                    verify(find(list,FIRST,0).catalysts()==3 && find(list,FIRST,1).catalysts()==3
                            && find(list,FIRST,5).catalysts()==1, "Fixed requirements in row summaries");
                    openRow(mc,FIRST,1); next(5);
                }
                case 5 -> {
                    if (frames<22 || detail(mc)==null) return;
                    var d=detail(mc);
                    evidence.put("mixed",d);
                    var cats = d.current().materials().stream().filter(v->v.section()==Section.CATALYST).toList();
                    verify(cats.size()==3 && cats.stream().anyMatch(v -> v.icon().fluid() && v.amount()==1000)
                            && cats.stream().anyMatch(v->v.supply()==Supply.SHARED)
                            && cats.stream().anyMatch(v->v.supply()==Supply.SLOT),"Catalyst origin and fluid amount");
                    capture(mc,"catalysts",480,300);
                    mc.screen.onClose(); next(6);
                }
                case 6 -> {
                    if(frames<10)return;
                    var v=rows(mc);
                    catalystFilter(mc);
                    require(rows(mc).size()==v.stream().filter(r->r.catalysts()>0).count() && rows(mc).size()<v.size(),
                            "Reusable-only filter includes all and only marked patterns");
                    next(22);
                }
                case 22 -> {
                    if(frames<18)return;
                    capture(mc,"catalyst-filter",480,300);
                    clickTab(mc,3);
                    require(rows(mc).stream().anyMatch(r->r.state()==State.CATALYST) && rows(mc).stream().allMatch(r->r.catalysts()>0),
                            "Combine review and reusable-only filters");
                    clickTab(mc,0); catalystFilter(mc); next(23);
                }
                case 23 -> { if(frames>12){openRow(mc,FIRST,0); next(7);} }
                case 7 -> {
                    if(frames<20 || detail(mc)==null) return;
                    var d = detail(mc);
                    if (d.choice()==0 && d.candidate()!=null) {
                        var pane = field(mc.screen,"compare");
                        var multiplier = pane.getClass().getDeclaredMethod("multiplier",boolean.class);
                        multiplier.setAccessible(true);
                        var scaled = pane.getClass().getDeclaredMethod("scaled",Material.class,java.math.BigInteger.class);
                        scaled.setAccessible(true);
                        var n=(java.math.BigInteger)multiplier.invoke(pane,true);
                        require(n.compareTo(java.math.BigInteger.ONE)>0,"Distinct batch sizes in real comparison");
                        for(var m:d.current().materials()) {
                            var q=java.math.BigInteger.valueOf(m.amount());
                            if(m.section()!=Section.CATALYST)q=q.multiply(n);
                            require(q.equals(scaled.invoke(null,m,n)),"Normalized quantity "+m.icon().id());
                        }
                        evidence.put("equalOutputCurrentMultiplier",n.toString());
                        capture(mc,"equal-output",480,300);
                        int l=(int)field(mc.screen,"left"),t=(int)field(mc.screen,"top");
                        require(mc.screen.mouseClicked(l+38,t+47,0) && java.math.BigInteger.ONE.equals(multiplier.invoke(pane,true)),"Single-batch toggle");
                        require(mc.screen.mouseClicked(l+38,t+47,0) && n.equals(multiplier.invoke(pane,true)),"Equal-output toggle");
                    }
                    if (d.candidate()!=null && !d.candidate().id().contains(":qft/") && d.choice()<5) {
                        mc.screen.keyPressed(GLFW.GLFW_KEY_RIGHT,0,0);
                        next(7); return;
                    }
                    require(d.candidate()!=null && d.candidate().id().contains(":qft/"), "Specific alternative present");
                    evidence.put("comparison", d);
                    capture(mc,"compare",480,300);
                    resize(mc,1280,720,3); next(8);
                }
                case 8 -> {
                    if(frames<25) return;
                    capture(mc,"compare-gui3",427,240);
                    mc.screen.mouseScrolled(mc.screen.width/2,mc.screen.height/2,-6);
                    resize(mc,640,480,2); next(9);
                }
                case 9 -> {
                    if(frames<24) return;
                    capture(mc,"compact",320,240);
                    mc.screen.onClose();next(10);
                }
                case 10 -> {
                    if(frames<16)return;
                    clickTab(mc,4);
                    require(rows(mc).size()==2 && rows(mc).getFirst().group()==rows(mc).getLast().group(),"Duplicate tab");
                    next(11);
                }
                case 11 -> {
                    if(frames<14)return;
                    capture(mc,"copies",320,240);
                    clickTab(mc,2); require(rows(mc).stream().anyMatch(r->r.state()==State.STALE),"Invalid tab");
                    clickTab(mc,1); require(rows(mc).stream().allMatch(r->r.choices()>0),"Alternatives filter");
                    clickTab(mc,0);
                    int l = (int)field(mc.screen,"left"), t = (int)field(mc.screen,"top");
                    mc.screen.mouseClicked(l+42,t+32,0);
                    for(char c:"grade_16".toCharArray()) mc.screen.charTyped(c,0);
                    require(!rows(mc).isEmpty() && rows(mc).stream().allMatch(r->r.icon().id().contains("grade_16")),"Native search entry");
                    next(12);
                }
                case 12 -> {
                    if (frames<15) return;
                    capture(mc,"search",320,240);
                    int l=(int)field(mc.screen,"left"), t=(int)field(mc.screen,"top");
                    mc.screen.mouseClicked(l+45,t+31,1);
                    clickTab(mc,3);
                    next(27);
                }
                case 27 -> {
                    if(frames<20)return;
                    capture(mc,"review",320,240);
                    openRow(mc,AE,1);next(28);
                }
                case 28 -> {
                    if(frames<18 || detail(mc)==null)return;
                    var d=detail(mc);
                    require(d.current().id().isEmpty() && d.current().eut()==0
                            && d.current().materials().stream().filter(m -> m.section()==Section.CATALYST).count()==3,
                            "Shared requirements retain no guessed machine or energy");
                    capture(mc,"common",320,240);
                    mc.screen.onClose();next(29);
                }
                case 29 -> {
                    if(frames<12)return;
                    server(mc, player -> {
                        require(snapshot(player).equals(before),"Source patterns and catalyst stacks unchanged");
                        require(buffer(player,FIRST).getBuffer().isEmpty() && IvBuffers.jobs(buffer(player,FIRST)).isEmpty(),"No material transfer or order");
                    });
                    mc.screen.onClose(); next(13);
                }
                case 13 -> {
                    if(!serverDone || frames<24) return;
                    resize(mc,960,600,2);
                    require(mc.gameMode.useItemOn(mc.player,HAND,new BlockHitResult(TARGET.getCenter(),Direction.UP,TARGET,false))
                            .consumesAction(),"Right click chemical reactor");
                    next(15);
                }
                case 15 -> {
                    if(!(mc.screen instanceof ReviewScreen s)) return;
                    var rep=(Report)field(s,"report");
                    if(rep.phase().ordinal()<Phase.READY.ordinal()){ frames=0; return; }
                    if(frames<30) return;
                    require(rep.phase()==Phase.READY && rep.target().endsWith("hv_chemical_reactor"),"Machine filter active");
                    var v=rows(mc);
                    require(find(v,FIRST,0).choices()==0 && find(v,FIRST,7).choices()>0 && find(v,FIRST,7).connected()>0,
                            "Candidates filtered by machine and linked to detected provider");
                    clickTab(mc,1); next(16);
                }
                case 16 -> {
                    if(frames<20)return;
                    capture(mc,"machine",480,300);
                    int l=(int)field(mc.screen,"left"), t=(int)field(mc.screen,"top"), w=(int)field(mc.screen,"w");
                    require(mc.screen.mouseClicked(l+w-65,t+13,0),"Clear machine filter");
                    next(17);
                }
                case 17 -> {
                    if(frames<30) return;
                    var rep=(Report)field(mc.screen,"report");
                    if(rep.phase().ordinal()<Phase.READY.ordinal()) return;
                    require(rep.phase()==Phase.READY && rep.target().isEmpty() && find(rows(mc),FIRST,0).choices()>0,"Return to network");
                    server(mc,player -> {
                        require(snapshot(player).equals(before),"Read-only after machine filter and rescan");
                        buffer(player,FIRST).getSharedCatalystInventory().setStackInSlot(0,ItemStack.EMPTY);
                    });next(24);
                }
                case 24 -> {
                    if(!serverDone || frames<18) return;
                    openRow(mc,FIRST,1);next(25);
                }
                case 25 -> {
                    if(frames<25) return;
                    require(((Report)field(mc.screen,"report")).phase()==Phase.CHANGED && rows(mc).isEmpty(),
                            "Stale catalyst detected even with original encoded pattern");
                    int l=(int)field(mc.screen,"left"), t=(int)field(mc.screen,"top"), w=(int)field(mc.screen,"w");
                    require(mc.screen.mouseClicked(l+w-36,t+32,0),"Refresh with empty shared slot");
                    next(26);
                }
                case 26 -> {
                    if(frames<32) return;
                    var rep=(Report)field(mc.screen,"report");
                    if(rep.phase().ordinal()<Phase.READY.ordinal())return;
                    require(find(rows(mc),FIRST,1).state()==State.CATALYST,"Missing shared catalyst now requires review");
                    server(mc,player -> {
                        buffer(player, FIRST).getPatternInventory().setStackInSlot(0, ItemStack.EMPTY);
                    });next(18);
                }
                case 18 -> {
                    if(!serverDone || frames<15) return;
                    openRow(mc,FIRST,0); next(19);
                }
                case 19 -> {
                    if(frames<25) return;
                    var rep=(Report)field(mc.screen,"report");
                    require(rep.phase()==Phase.CHANGED && rows(mc).isEmpty(),"Stale comparison discarded on server");
                    capture(mc,"changed",480,300);
                    mc.screen.onClose(); next(20);
                }
                case 20 -> { if(frames>12)disconnect(mc); }
                case 14 -> { if(mc.level==null && mc.getSingleplayerServer()==null && serverStopped)finish(mc); }
                default -> throw new IllegalStateException();
            }
        } catch (Throwable failure) {
            failures.add("stage " + stage + ": " + failure); failure.printStackTrace(); serverFailure = null;
            if (stage == 14 || mc.level == null && mc.getSingleplayerServer() == null) finish(mc); else disconnect(mc);
        }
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
    private static final int expected = 55;
    private String before;

    private static ResourceLocation id(String name) { return new ResourceLocation(name); }

    private static PatternGeneratorRecipes.Entry entry(ServerPlayer player, String name) {
        var recipe = (GTRecipe) player.server.getRecipeManager().byKey(id(name)).orElseThrow(() -> new AssertionError(name));
        return PatternGeneratorRecipes.describe(recipe);
    }

    private static ItemStack recipe(ServerPlayer player, String name) {
        return PatternGeneratorRecipes.encode(entry(player, name), player);
    }

    private static ItemStack scaled(PatternGeneratorRecipes.Entry e, String consumed, int multiplier) {
        var inputs = e.encodedInputs().stream().filter(s -> s.what().getId().getPath().equals(consumed))
                .map(s -> new GenericStack(s.what(), s.amount()*multiplier)).toArray(GenericStack[]::new);
        return pattern(e, inputs, multiplier);
    }

    private static ItemStack pattern(PatternGeneratorRecipes.Entry e, GenericStack[] inputs, int multiplier) {
        var outputs = e.encodedOutputs().stream().map(s -> new GenericStack(s.what(), s.amount()*multiplier))
                .toArray(GenericStack[]::new);
        var pattern = PatternDetailsHelper.encodeProcessingPattern(inputs, outputs);
        PatternQuickUploadMetadata.writeRecipeTypeId(pattern, e.recipe().recipeType.registryName);
        return pattern;
    }

    private static ItemStack item(String name) {
        return new ItemStack(java.util.Objects.requireNonNull(ForgeRegistries.ITEMS.getValue(id(name)), name));
    }

    private static appeng.api.inventories.InternalInventory provider(ServerPlayer player, BlockPos pos) {
        return ((PatternContainer) player.serverLevel().getBlockEntity(pos)).getTerminalPatternInventory();
    }

    private void populate(ServerPlayer player) {
        var first = buffer(player, FIRST);
        var inv = first.getPatternInventory();
        var main = recipe(player,"kubejs:distort/grade_16_purified_water");
        inv.setStackInSlot(0, main.copy());
        buffer(player, SECOND).getPatternInventory().setStackInSlot(0, main.copy());
        buffer(player, OTHER).getPatternInventory().setStackInSlot(0, main.copy());
        inv.setStackInSlot(1, scaled(entry(player,"gtceu:chemical_reactor/terephthalicacid"),"phthalic_acid",3));
        first.getSharedCatalystInventory().setStackInSlot(0, item("gtceu:cadmium_dust"));
        first.getSharedCatalystInventory().setStackInSlot(1, item("gtceu:neutronium_dust"));
        first.getSharedCatalystTank().setFluidInTank(0, FluidStack.create(ForgeRegistries.FLUIDS.getValue(id("gtceu:sulfuric_acid")), 1000));
        ((PatternCutBufferAccess)first).enhancedcore$cutItems()[1].setStackInSlot(0, item("gtceu:sodium_bisulfate_dust"));
        inv.setStackInSlot(2, scaled(entry(player,"gtceu:brewery/grade_8_purified_water"),"grade_7_purified_water",8));
        var circuit = entry(player,"gtceu:qft/grade_8_purified_water");
        var wrapped = circuit.encodedInputs().stream().map(s -> s.what() instanceof AEItemKey i
                ? new GenericStack(AEItemKey.of(VirtualIngredientBehavior.wrap(i.toStack())),1) : s).toArray(GenericStack[]::new);
        inv.setStackInSlot(3, pattern(circuit,wrapped,1));
        inv.setStackInSlot(4, pattern(circuit,new GenericStack[]{new GenericStack(AEItemKey.of(item("minecraft:dirt")),9)},1));
        inv.setStackInSlot(5, scaled(circuit,"water",1));
        inv.setStackInSlot(6, recipe(player,"gtceu:qft/make_miracle_crystal"));
        inv.setStackInSlot(7, recipe(player,"gtceu:large_chemical_reactor/terephthalicacid"));
        // More than one network packet. Use different real recipes to exercise ordering and filtering.
        var seen = new java.util.HashSet<AEKey>();
        int added=0;
        for (var r : player.server.getRecipeManager().getRecipes().stream()
                .filter(r -> r instanceof GTRecipe gt && gt.id.toString().startsWith("gtceu:chemical_reactor/"))
                .map(r -> (GTRecipe)r).sorted(java.util.Comparator.comparing(r -> r.id)).toList()) {
            var entry = PatternGeneratorRecipes.describe(r);
            if (entry.encodedInputs().isEmpty() || entry.encodedInputs().size()>4 || entry.encodedOutputs().size()!=1) continue;
            var output = entry.encodedOutputs().getFirst().what();
            if (output.getId().getPath().contains("grade_") || output.getId().getPath().equals("terephthalicacid")
                    || !seen.add(output)) continue;
            var stack = PatternGeneratorRecipes.encode(entry,player);
            if (8+added < inv.getSlots()) inv.setStackInSlot(8+added, stack);
            else buffer(player,SECOND).getPatternInventory().setStackInSlot(9+added-inv.getSlots(), stack);
            if (++added==expected-13) break;
        }
        require(added==expected-13,"Actual additional chemistry recipes");
        provider(player,AE).setItemDirect(0,recipe(player,"gtceu:pcb_factory/polyethylene_plate"));
        provider(player,EX).setItemDirect(0,recipe(player,"gtceu:pcb_factory/polybenzimidazole_plate"));
        var free = entry(player,"gtceu:chemical_reactor/terephthalicacid");
        provider(player,AE).setItemDirect(1, PatternDetailsHelper.encodeProcessingPattern(
                free.encodedInputs().toArray(GenericStack[]::new), free.encodedOutputs().toArray(GenericStack[]::new)));
        var partial = entry(player,"gtceu:antientropy_condensation/grade_16_purified_water");
        var water = PatternDetailsHelper.encodeProcessingPattern(partial.encodedInputs().toArray(GenericStack[]::new),
                partial.encodedOutputs().stream().filter(s -> s.what() instanceof AEFluidKey).toArray(GenericStack[]::new));
        PatternQuickUploadMetadata.writeRecipeTypeId(water,partial.recipe().recipeType.registryName);
        provider(player,EX).setItemDirect(1,water);
        before = snapshot(player);
    }

    private static String snapshot(ServerPlayer player) {
        var result = new StringBuilder();
        for (var pos : List.of(FIRST, SECOND, OTHER)) {
            var b = buffer(player,pos);
            for(int i=0; i<b.getPatternInventory().getSlots(); i++)
                result.append(b.getPatternInventory().getStackInSlot(i).save(new CompoundTag()));
            for(int i=0; i<b.getSharedCatalystInventory().getSlots(); i++)
                result.append(b.getSharedCatalystInventory().getStackInSlot(i).save(new CompoundTag()));
            for(int i=0; i<b.getSharedCatalystTank().getTanks(); i++) {
                var f = b.getSharedCatalystTank().getFluidInTank(i);
                result.append(f.getFluid()).append(f.getAmount()).append(f.getTag());
            }
        }
        result.append(((PatternCutBufferAccess)buffer(player,FIRST)).enhancedcore$cutItems()[1].getStackInSlot(0).save(new CompoundTag()));
        for(var pos : List.of(AE,EX)) {
            var inventory = provider(player,pos);
            for(int i=0;i<inventory.size();i++)result.append(inventory.getStackInSlot(i).save(new CompoundTag()));
        }
        return result.toString();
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

    private static Row find(List<Row> list,BlockPos pos,int slot) {
        return list.stream().filter(row->row.pos().equals(pos) && row.slot()==slot).findFirst().orElseThrow();
    }

    private static Detail detail(Minecraft mc) throws Exception {
        var pane = field(mc.screen,"compare");
        return pane==null ? null : (Detail)field(pane,"detail");
    }

    private void openRow(Minecraft mc, BlockPos pos, int slot) throws Exception {
        var v = rows(mc);
        int i = v.indexOf(find(v,pos,slot))-(int)field(mc.screen,"listScroll");
        require(i>=0 && i<(int)field(mc.screen,"capacity"),"Test row visible");
        int left = (int)field(mc.screen,"left"), top=(int)field(mc.screen,"top");
        require(mc.screen.mouseClicked(left+42,top+69+26*i+11,0),"Open row "+slot);
    }

    private void catalystFilter(Minecraft mc) throws Exception {
        int left=(int)field(mc.screen,"left"), top=(int)field(mc.screen,"top"), width=(int)field(mc.screen,"w");
        require(mc.screen.mouseClicked(left+width-97,top+32,0),"Toggle catalyst filter");
    }

    private void clickTab(Minecraft mc,int i) throws Exception {
        int left=(int)field(mc.screen,"left"), top=(int)field(mc.screen,"top"), width=(int)field(mc.screen,"w");
        require(mc.screen.mouseClicked(left+7+(width-13)*(i+0.5)/5,top+55,0),"Select tab "+i);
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
            Files.writeString(directory.resolve("process-review-checks.json"), new GsonBuilder().setPrettyPrinting().create().toJson(result));
        } catch (Exception failure) { failure.printStackTrace(); }
        mc.stop();
    }
}
