package com.gtl.enhancedcore.audit;

import appeng.api.config.Actionable;
import appeng.api.crafting.PatternDetailsHelper;
import appeng.api.networking.crafting.*;
import appeng.api.networking.security.IActionSource;
import appeng.api.parts.PartHelper;
import appeng.api.stacks.*;
import appeng.api.storage.MEStorage;
import appeng.api.util.AEColor;
import appeng.blockentity.crafting.PatternProviderBlockEntity;
import appeng.core.definitions.*;
import appeng.menu.MenuOpener;
import appeng.menu.locator.MenuLocators;
import appeng.menu.me.crafting.CraftingStatusMenu;
import appeng.parts.reporting.ItemTerminalPart;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.common.machine.OverlimitCraftingStorageMachine;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.Future;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraftforge.client.ForgeHooksClient;
import com.gtl.enhancedcore.client.ordertrace.TracePanel;
import com.gtl.enhancedcore.common.ordertrace.TraceView;
import org.lwjgl.glfw.GLFW;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.*;
import net.minecraft.world.Difficulty;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.level.material.Fluids;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

/** Runs only in an isolated, mute, fresh creative world. All screens are opened by the server. */
@Mod("enhancedcore_audit")
public final class OrderTraceChecks {
    static final BlockPos POS = new BlockPos(8, 64, 8);
    static final String RUN = System.getProperty("gtl.trace.check", "");
    static final boolean MACHINES = RUN.startsWith("field");
    static final boolean NET = RUN.startsWith("fieldnet");
    static final boolean RELOAD = RUN.startsWith("fieldreload");
    static final boolean QUIET = RUN.contains("clean");
    static final boolean NARROW = RUN.contains("narrow");
    static final boolean LIMITED = RUN.startsWith("looplimit");
    static final boolean SCROLL = RUN.startsWith("scroll");
    static final boolean NOTICE = RUN.startsWith("notice");
    static final boolean SEED = RUN.startsWith("loopseed");
    static int enumerations, traceEnumerations;
    static final AEKey INPUT = AEItemKey.of(Items.IRON_INGOT), OUTPUT = AEItemKey.of(Items.IRON_BLOCK);
    static final AEKey WATER = AEFluidKey.of(Fluids.WATER), SECOND = AEItemKey.of(Items.GOLD_INGOT);
    static Path dir;
    static volatile boolean start, done;
    static int phase, frames, ticks, step;
    static ItemTerminalPart terminal;
    static OverlimitCraftingStorageMachine storage;
    static final Map<AEKey, Long> stock = new HashMap<>();
    static final List<Future<ICraftingPlan>> plans = new ArrayList<>();
    static final StringBuilder log = new StringBuilder();

    public OrderTraceChecks() {
        if (!RUN.isEmpty()) {
            if (net.minecraftforge.fml.loading.FMLEnvironment.dist.isClient()) {
                MinecraftForge.EVENT_BUS.addListener(this::client);
                if (!NET) MinecraftForge.EVENT_BUS.addListener(this::server);
            } else if (NET) {
                dir = Path.of("").toAbsolutePath().normalize();
                require(dir.getParent().getParent().endsWith("_work") && dir.endsWith("dedicated")
                        && Files.isRegularFile(dir.resolve("trace.marker")), "dedicated isolation");
                MinecraftForge.EVENT_BUS.addListener(this::server);
            }
        }
    }

    static void require(boolean test, String why) { if (!test) throw new AssertionError(why); }
    static synchronized void record(String msg) {
        System.out.println("[ORDER-CHECK] " + msg);
        log.append(ticks).append(" ").append(msg).append("\n");
        try { Files.writeString(dir.resolve(RUN + ".txt"), log); } catch (Exception e) { e.printStackTrace(); }
    }
    static void fail(Throwable error) { error.printStackTrace(); record("FAIL " + error); done = true; }

    @net.minecraftforge.api.distmarker.OnlyIn(net.minecraftforge.api.distmarker.Dist.CLIENT)
    void client(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        var mc = Minecraft.getInstance();
        try {
            if (mc.getOverlay() != null) return;
            if (NET && phase==1 && (mc.screen instanceof net.minecraft.client.gui.screens.DisconnectedScreen || ++frames>2000)) {
                shot(mc,"join-failed");
                throw new AssertionError("join failed "+mc.screen);
            }
            if (phase == 0) {
                dir = mc.gameDirectory.toPath().toAbsolutePath().normalize();
                require(dir.getParent().getParent().endsWith("_work") && Files.isRegularFile(dir.resolve("trace.marker")), "isolation");
                if (mc.screen instanceof com.gtl.enhancedcore.client.gui.ChangelogScreen) { mc.screen.onClose(); return; }
                if (!(mc.screen instanceof TitleScreen)) return;
                if (NET) { OrderTraceLinkChecks.connect(mc);return; }
                if (RELOAD) {
                    String fresh = RUN.replaceFirst("fieldreload", "fieldpersist");
                    require(fresh.matches("fieldpersist[0-9]+") && mc.getConnection()==null, "scratch reload only");
                    String world = "trace-" + fresh;
                    var save = dir.resolve("saves").resolve(world);
                    require(save.toRealPath().equals(save) && Files.isRegularFile(save.resolve("level.dat")), "save");
                    var old = Files.readAllLines(dir.resolve(fresh+".txt")).stream().filter(l -> l.contains("blocked normal CPU order="))
                            .findFirst().orElseThrow();
                    OrderTraceMachineChecks.blockedOrder=UUID.fromString(old.split("order=")[1].split(" ")[0]);
                    OrderTraceMachineChecks.persisted=UUID.fromString(old.split("task=")[1]);
                    record("reload expected "+old);
                    phase=1;
                    mc.createWorldOpenFlows().loadLevel(mc.screen,world);
                    return;
                }
                String world = "trace-" + RUN;
                require(mc.getConnection() == null && !Files.exists(dir.resolve("saves/" + world)), "fresh world");
                var rules = new GameRules();
                rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
                rules.getRule(GameRules.RULE_DAYLIGHT).set(false, null);
                phase = 1;
                mc.createWorldOpenFlows().createFreshLevel(world, new LevelSettings("Trace", GameType.CREATIVE,
                        false, Difficulty.PEACEFUL, true, rules, WorldDataConfiguration.DEFAULT),
                        new WorldOptions(20261231L, false, false), r -> r.registryOrThrow(Registries.WORLD_PRESET)
                                .getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions());
            } else if (phase == 1 && RELOAD && mc.screen instanceof net.minecraft.client.gui.screens.ConfirmScreen confirm
                    && confirm.getTitle().getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents title
                    && "selectWorld.backupQuestion.experimental".equals(title.getKey())) {
                require(Files.isRegularFile(dir.resolve("trace.marker")) && OrderTraceMachineChecks.persisted!=null,"isolated save");
                for(var child:confirm.children()) if(child instanceof net.minecraft.client.gui.components.Button button
                        && button.active && net.minecraft.network.chat.CommonComponents.GUI_PROCEED.equals(button.getMessage())) {
                    record("isolated world metadata acknowledged");
                    button.onPress();return;
                }
            } else if (phase == 1 && mc.level != null && mc.player != null && (NET || mc.getSingleplayerServer() != null)) {
                mc.setScreen(null);
                phase = 2;
                frames=0;
                start = true;
            } else if (phase == 2 && done) {
                mc.level.disconnect();
                mc.clearLevel();
                mc.setScreen(new TitleScreen());
                phase = 3;
            } else if (phase == 3 && mc.getSingleplayerServer() == null) {
                phase = 4;
                mc.stop();
            } else if (phase == 2 && NET) {
                OrderTraceLinkChecks.client(mc);
            } else if (phase == 2 && MACHINES) {
                OrderTraceMachineChecks.client(mc);
            } else if (phase == 2 && SCROLL) {
                OrderTraceScrollChecks.client(mc);
            } else if (phase == 2 && NOTICE) {
                OrderTraceNoticeChecks.client(mc);
            } else if (phase == 2 && SEED) {
                OrderTraceSeedChecks.client(mc);
            } else if (phase == 2 && NARROW && RUN.contains("shortcut") && frames >= 162) {
                OrderTraceShortcutChecks.client(mc, ++frames);
            } else if (phase == 2 && QUIET && frames >= 76) {
                int f=++frames;
                if(f==98) {
                    mouse(mc,45,20);
                    record("normal provider "+mc.screen+" "+mc.player.containerMenu);
                } else if(f==103) {
                    shot(mc,"provider");
                    require(mc.player.containerMenu instanceof appeng.menu.AEBaseMenu ae && ae.getTarget() instanceof PatternProviderBlockEntity,
                            "provider host");
                    var providerMenu = (appeng.menu.AEBaseMenu) mc.player.containerMenu;
                    var patterns = providerMenu.getSlots(appeng.menu.SlotSemantics.ENCODED_PATTERN);
                    int index = RUN.contains("extprovider") ? 187 : 1;
                    var mark = patterns.get(index);
                    var highlighted = com.gtl.enhancedcore.client.ordertrace.TraceClient.class.getDeclaredField("highlighted");
                    highlighted.setAccessible(true);
                    record("provider slots=" + patterns.size() + " slot=" + (index+1) + " at=" + mark.x + "," + mark.y);
                    require(mark.x > 0 && mark.y > 0 && highlighted.get(null) == mark && !mark.getItem().isEmpty(),"correct visible slot");
                    if (RUN.contains("extprovider")) {
                        var core = appeng.client.gui.AEBaseScreen.class.getDeclaredField("gtlcore$exPatternProviderPage");
                        core.setAccessible(true);
                        int corePage = core.getInt(mc.screen);
                        int plusPage = (int) mc.screen.getClass().getMethod("eap$getCurrentPage").invoke(mc.screen);
                        record("native page counters=" + (corePage+1) + " / " + (plusPage+1));
                        require(corePage == 5 && plusPage == corePage && patterns.get(0).x < 0, "native page 6");
                    }
                    escape(mc);
                } else if (f==124) {
                    inspect(mc);
                    if (panel(mc).open()) escape(mc);
                    mc.options.guiScale().set(3);
                    GLFW.glfwSetWindowSize(mc.getWindow().getWindow(),1280,720);
                    mc.resizeDisplay();
                } else if (f==134) {
                    mouse(mc,185,12);
                } else if (f==145) {
                    shot(mc,"narrow");entry(mc);
                } else if (f==157) {
                    shot(mc,"narrow-detail");escape(mc);
                    done=true;
                }
            } else if (phase == 2 && CYCLES && confirmed > 0) {
                if (++frames == 14) mouse(mc,135,25);
                if (frames == 24) {
                    shot(mc, "plan" + cycle);
                    if(LIMITED) {
                        require(mc.screen instanceof org.gtlcore.gtlcore.client.ae2.graph.GraphPlanningErrorScreen,
                                "real limit screen "+mc.screen);
                        require(serviceFailure.contains("limit") || serviceFailure.contains("budget")
                                || serviceFailure.contains("timeout") || serviceFailure.contains("steps")
                                || serviceFailure.contains("size"),"limit reason "+serviceFailure);
                    }
                    if (!(mc.screen instanceof TracePanel.Host)) {
                        record("native failed plan "+mc.screen);
                        frames=0;confirmed=0;return;
                    }
                    inspect(mc);
                    entry(mc);
                } else if (frames == 33) {
                    shot(mc, "detail" + cycle);
                    require(panel(mc).open(), "entry");
                    if (cycle==0) {
                        var s=(AbstractContainerScreen<?>)mc.screen;
                        mouse(mc,s.getGuiLeft()+75,s.getGuiTop()+75);
                        ForgeHooksClient.onScreenMouseScrollPre(mc.mouseHandler,mc.screen,-1);
                        ForgeHooksClient.onScreenMouseScrollPre(mc.mouseHandler,mc.screen,-1);
                        ForgeHooksClient.onScreenMouseScrollPre(mc.mouseHandler,mc.screen,-1);
                        mouse(mc,135,25);
                    } else if (cycle==7) {
                        local(mc,40,26);
                        var s=(AbstractContainerScreen<?>)mc.screen;
                        mouse(mc,s.getGuiLeft()+75,s.getGuiTop()+27);
                    } else escape(mc);
                } else if(frames==38 && cycle==7) {
                    shot(mc,"long-hover");
                    mouse(mc,135,25);
                } else if(frames==42 && cycle==7) {
                    shot(mc,"long-name");escape(mc);escape(mc);
                } else if (frames==39 && cycle==0) {
                    shot(mc,"cycle-steps");
                    record("scroll="+field(panel(mc),"localScroll"));
                    local(mc,54,86);
                } else if (frames==47 && cycle==0) {
                    shot(mc,"cycle-first");
                    require((int)field(panel(mc),"step")>=0,"first step");
                    local(mc,100,122);
                } else if (frames==69 && cycle==0) {
                    shot(mc,"cycle-first-provider");
                    record("cycle provider "+mc.player.containerMenu);
                    require(mc.player.containerMenu instanceof appeng.menu.implementations.PatternProviderMenu,"first provider");
                    escape(mc);
                } else if (frames==99 && cycle==0) {
                    shot(mc,"cycle-resumed");
                    inspect(mc);require(panel(mc).open(),"recheck");
                    escape(mc);
                } else if (frames==106 && cycle==0) {
                    local(mc,54,103);
                } else if (frames==113 && cycle==0) {
                    shot(mc,"cycle-second");
                    require((int)field(panel(mc),"step")>=0,"second step");local(mc,100,122);
                } else if (frames==136 && cycle==0) {
                    shot(mc,"cycle-second-provider");
                    require(mc.player.containerMenu instanceof appeng.menu.implementations.PatternProviderMenu,"second provider");
                    escape(mc);
                } else if (frames==164 && cycle==0) {
                    require(panel(mc).open(),"second return");
                    escape(mc);escape(mc);
                } else if (frames == (cycle==0 ? 173 : 45)) {
                    require(!panel(mc).open(), "back");
                    frames = 0;
                    confirmed = 0;
                }
            } else if (phase == 2 && mc.screen instanceof appeng.client.gui.me.crafting.CraftingStatusScreen) {
                if (++frames == 12) {
                    mouse(mc,115,25);
                    if (NARROW) {
                        mc.options.guiScale().set(3);
                        GLFW.glfwSetWindowSize(mc.getWindow().getWindow(),1280,720);
                        mc.resizeDisplay();
                    }
                } else if (frames == 24) {
                    // Match the baseline's all-dispatched state even under the newer per-tick CPU limit.
                    if (RUN.startsWith("cleanexact") && ticks < 450) { --frames; return; }
                    shot(mc, "normal");
                    if (RUN.startsWith("before")) { done = true; return; }
                    inspect(mc);
                    if (QUIET) require(view(mc).cpus().values().stream().noneMatch(v->v.severity()>0),"normal order");
                    entry(mc);
                } else if (frames == 36) {
                    shot(mc, "normal-check");
                    require(panel(mc).open(), "entry");
                    escape(mc);
                } else if (frames == 45) {
                    require(!panel(mc).open(), "back");
                    var v = view(mc);
                    int other = v.cpus().keySet().stream().filter(k->k!=v.selected()).findFirst().orElseThrow();
                    ((CraftingStatusMenu)mc.player.containerMenu).selectCpu(other);
                } else if (frames == 67) {
                    shot(mc,"secondary");
                    inspect(mc);
                    if(NARROW) {
                        var s=(AbstractContainerScreen<?>)mc.screen;
                        mouse(mc,s.getGuiLeft()+17,s.getGuiTop()+26);
                    } else entry(mc);
                } else if(NARROW && frames==72) {
                    shot(mc,"large-hover");mouse(mc,180,16);entry(mc);
                } else if (frames == 76) {
                    shot(mc,"secondary-check");
                    if (QUIET) {
                        require(view(mc).cpus().values().stream().noneMatch(v->v.severity()>0),"normal second order");
                        local(mc,110,145);return;
                    }
                    escape(mc);
                    if(NARROW) return;
                    record("normal screen OK");
                    done = true;
                } else if(NARROW && frames==162) {
                    inspect(mc);
                    record("large open 162 client ticks; storage enumerations overall="+enumerations+" from trace="+traceEnumerations);
                    require(traceEnumerations==0,"no storage scans from order trace");
                    if (!RUN.contains("shortcut")) done=true;
                }
            }
        } catch (Throwable error) { fail(error); mc.stop(); }
    }
    @net.minecraftforge.api.distmarker.OnlyIn(net.minecraftforge.api.distmarker.Dist.CLIENT)
    static TracePanel panel(Minecraft mc) { return ((TracePanel.Host)mc.screen).trace$panel(); }
    static Object field(Object obj, String name) {
        try {
            var field = obj.getClass().getDeclaredField(name);
            field.setAccessible(true);
            return field.get(obj);
        } catch (ReflectiveOperationException e) { throw new IllegalStateException(e); }
    }
    @net.minecraftforge.api.distmarker.OnlyIn(net.minecraftforge.api.distmarker.Dist.CLIENT)
    static TraceView view(Minecraft mc) { return (TraceView) field(panel(mc), "latest"); }
    @net.minecraftforge.api.distmarker.OnlyIn(net.minecraftforge.api.distmarker.Dist.CLIENT)
    static void inspect(Minecraft mc) {
        var v = view(mc);
        require(v != null, "snapshot");
        record("view " + v.order() + " " + v.product() + " selected=" + v.selected() + " cpu=" + v.cpus().keySet() + " partial=" + v.partial());
        for (var i : v.issues()) {
            record("issue " + i.severity() + " " + i.item() + " " + i.reason().getString() + " tip=" + i.tip().getString() +
                    " actions=" + i.actions() + " " + i.lines().stream().map(l -> l.text().getString()).toList());
        }
    }
    @net.minecraftforge.api.distmarker.OnlyIn(net.minecraftforge.api.distmarker.Dist.CLIENT)
    static void entry(Minecraft mc) {
        var b = panel(mc).button();
        record("toolbar " + b.getX() + " " + b.getY() + " " + b.visible + " " + b.active);
        click(mc, b.getX()+7, b.getY()+7);
    }
    @net.minecraftforge.api.distmarker.OnlyIn(net.minecraftforge.api.distmarker.Dist.CLIENT)
    static void local(Minecraft mc, int x, int y) {
        var s = (AbstractContainerScreen<?>)mc.screen;
        click(mc, s.getGuiLeft()+x, s.getGuiTop()+y);
    }
    @net.minecraftforge.api.distmarker.OnlyIn(net.minecraftforge.api.distmarker.Dist.CLIENT)
    static void mouse(Minecraft mc, int x, int y) {
        // Only the scratch client's own rendered pointer, no system pointer movement.
        var mouse = mc.mouseHandler;
        double scale=mc.getWindow().getGuiScale();
        try {
            var h=net.minecraft.client.MouseHandler.class;
            for(String name : List.of("f_91507_", "f_91508_")) {
                var f=h.getDeclaredField(name);
                f.setAccessible(true);
                f.setDouble(mouse, (name.equals("f_91507_") ? x : y) * scale);
            }
        } catch (ReflectiveOperationException e) { throw new IllegalStateException(e); }
        if(mc.screen!=null)mc.screen.mouseMoved(x,y);
    }
    @net.minecraftforge.api.distmarker.OnlyIn(net.minecraftforge.api.distmarker.Dist.CLIENT)
    static void click(Minecraft mc, int x, int y) {
        var s = mc.screen;
        if (!ForgeHooksClient.onScreenMouseClickedPre(s,x,y,0))
            ForgeHooksClient.onScreenMouseClickedPost(s,x,y,0,s.mouseClicked(x,y,0));
        if (!ForgeHooksClient.onScreenMouseReleasedPre(s,x,y,0))
            ForgeHooksClient.onScreenMouseReleasedPost(s,x,y,0,s.mouseReleased(x,y,0));
    }
    @net.minecraftforge.api.distmarker.OnlyIn(net.minecraftforge.api.distmarker.Dist.CLIENT)
    static void escape(Minecraft mc) {
        var s = mc.screen;
        if (!ForgeHooksClient.onScreenKeyPressedPre(s,GLFW.GLFW_KEY_ESCAPE,1,0))
            s.keyPressed(GLFW.GLFW_KEY_ESCAPE,1,0);
    }
    @net.minecraftforge.api.distmarker.OnlyIn(net.minecraftforge.api.distmarker.Dist.CLIENT)
    static void shot(Minecraft mc, String name) {
        var win = mc.getWindow();
        record(name + " " + win.getWidth() + "x" + win.getHeight() + " gui " + win.getGuiScale() + " " + mc.screen);
        Screenshot.grab(mc.gameDirectory, RUN + "-" + name + ".png", mc.getMainRenderTarget(), t -> {});
    }
    static final boolean CYCLES = RUN.startsWith("loop");
    static volatile int cycle;
    static volatile int confirmed;
    static volatile String serviceFailure="";
    static final AEKey[] targets = {AEItemKey.of(Items.COPPER_BLOCK), AEItemKey.of(Items.DIAMOND),
            AEItemKey.of(Items.EMERALD), AEItemKey.of(Items.REDSTONE_BLOCK), AEItemKey.of(Items.SLIME_BALL),
            AEItemKey.of(Items.IRON_NUGGET),AEItemKey.of(Items.NETHER_STAR), AEItemKey.of(Items.ENCHANTED_GOLDEN_APPLE),
            AEItemKey.of(Items.SPONGE)};
    static void recipe(PatternProviderBlockEntity host, int slot, AEKey out, int made, AEKey in, int take) {
        host.getLogic().getPatternInv().setItemDirect(slot, PatternDetailsHelper.encodeProcessingPattern(
                new GenericStack[]{new GenericStack(in, take)}, new GenericStack[]{new GenericStack(out, made)}));
    }
    static void cycles(PatternProviderBlockEntity host) {
        var copper = AEItemKey.of(Items.COPPER_INGOT);
        recipe(host, 2, targets[0], 1, copper, 9);
        recipe(host, 3, copper, 9, targets[0], 1);
        for (int i = 1; i < 3; ++i) {
            var middle = AEItemKey.of(i == 1 ? Items.DIAMOND_BLOCK : Items.EMERALD_BLOCK);
            recipe(host, i*2+2, targets[i], 2, middle, 1);
            recipe(host, i*2+3, middle, 1, targets[i], 1);
        }
        stock.put(targets[2], 1L);
        var red = AEItemKey.of(Items.REDSTONE);
        recipe(host, 8, targets[3], 1, red, 9);
        var more = provider((ServerLevel)host.getLevel(), POS.east());
        recipe(more, 0, red, 9, targets[3], 1);
        recipe(more, 1, red, 9, INPUT, 1);
        var lava=AEFluidKey.of(Fluids.LAVA);
        more.getLogic().getPatternInv().setItemDirect(2,PatternDetailsHelper.encodeProcessingPattern(
                new GenericStack[]{new GenericStack(lava,1296)},
                new GenericStack[]{new GenericStack(targets[4],1),new GenericStack(lava,864)}));
        stock.put(lava,432L);
        var shears=AEItemKey.of(Items.SHEARS);
        more.getLogic().getPatternInv().setItemDirect(3,PatternDetailsHelper.encodeProcessingPattern(
                new GenericStack[]{new GenericStack(shears,1),new GenericStack(INPUT,1)},
                new GenericStack[]{new GenericStack(targets[5],9),new GenericStack(shears,1)}));
        stock.put(shears,1L);
        var left=AEItemKey.of(Items.STONE);
        var right=AEItemKey.of(Items.COBBLESTONE);
        var coal=AEItemKey.of(Items.CHARCOAL);
        recipe(more,4,left,1,coal,1);
        recipe(more,5,right,1,coal,1);
        more.getLogic().getPatternInv().setItemDirect(6,PatternDetailsHelper.encodeProcessingPattern(
                new GenericStack[]{new GenericStack(left,1),new GenericStack(right,1)},
                new GenericStack[]{new GenericStack(targets[6],1)}));
        stock.put(coal,99L);
        var a=new net.minecraft.world.item.ItemStack(Items.PAPER);
        a.setHoverName(Component.literal("高纯度超导磁流体约束等离子机床特殊生产线样板凭证"));
        a.getOrCreateTag().putInt("batch",1);
        var b=a.copy();b.getOrCreateTag().putInt("batch",2);
        stock.put(AEItemKey.of(a),512L);
        more.getLogic().getPatternInv().setItemDirect(7,PatternDetailsHelper.encodeProcessingPattern(
                new GenericStack[]{new GenericStack(AEItemKey.of(b),123456789),new GenericStack(AEItemKey.of(Items.COAL),4)},
                new GenericStack[]{new GenericStack(targets[7],1)}));
        more.getLogic().updatePatterns();
    }

    static void deepPlan(ServerLevel level) {
        AEKey prior = INPUT;
        for (int i=0;i<120;i++) {
            var pos=POS.offset(1+i%15,0,i/15);
            OrderTraceMachineChecks.cable(level,pos);
            var machine=provider(level,pos.above());
            for(int k=0;k<9;k++) {
                int n=i*9+k;
                var item=new net.minecraft.world.item.ItemStack(Items.PAPER);
                item.getOrCreateTag().putInt("tracePlanNode",n);
                AEKey next=n==1079 ? targets[0] : AEItemKey.of(item);
                recipe(machine,k,next,1,prior,1);
                prior=next;
            }
            machine.getLogic().updatePatterns();
        }
        record("1080 real single-input patterns in 120 native providers, acyclic");
    }

    void plans(ServerPlayer player) {
        if (cycle == targets.length || RUN.startsWith("looplimit") && cycle==1) { record("plans OK"); done = true; return; }
        if (step == 2 && ticks > 60) {
            if (LIMITED) {
                if(ticks<125) return;
                int published=storage.getGrid().getCraftingService().getCraftingFor(targets[0]).size();
                require(published==1,"final pattern "+published);
                record("final pattern published="+published);
            }
            require(MenuOpener.open(appeng.menu.me.crafting.CraftConfirmMenu.TYPE, player, MenuLocators.forPart(terminal)), "confirm");
            var menu = (appeng.menu.me.crafting.CraftConfirmMenu)player.containerMenu;
            require(menu.planJob(targets[cycle], cycle<4?8:1, CalculationStrategy.REPORT_MISSING_ITEMS), "plan");
            step = 3;
        } else if (step == 3 && player.containerMenu instanceof appeng.menu.me.crafting.CraftConfirmMenu menu) {
            var graph = (org.gtlcore.gtlcore.integration.ae2.graph.GraphPlanMenu)(Object) menu;
            if (graph.gtlcore$graphPlan() != null) {
                var plan = graph.gtlcore$graphPlan().graph();
                record("cycle=" + cycle + " result=" + plan.result() + " initial=" + plan.initialExact() + " missing=" + plan.missingExact()
                    + " seed=" + plan.seeds() + " chosen=" + plan.patternTimesExact().size() + " recipes=" + plan.recipes().size());
                for (var key : plan.missingExact().keySet()) record("boundary " + key + " " + plan.missingBoundary(key));
                for (var e : plan.recipes().entrySet()) record("  " + e.getValue().inputs() + " => " + e.getValue().outputs() + " runs=" + plan.patternTimesExact().get(e.getKey()));
            } else if (!graph.gtlcore$planningFailure().isEmpty()) {
                serviceFailure=graph.gtlcore$planningFailure();
                record("failure "+serviceFailure);
            }
            else if (menu.getPlan() != null) record("legacy " + menu.getPlan().isSimulation());
            else return;
            step = 4;
            confirmed = cycle + 1;
        } else if (step == 4 && confirmed == 0) { ++cycle; step = 2; }
    }

    void server(TickEvent.ServerTickEvent event) {
        if (done || event.phase != TickEvent.Phase.END || !NET && !start) return;
        var level = event.getServer().overworld();
        var player = NET ? event.getServer().getPlayerList().getPlayerByName("OrderCheck")
                : event.getServer().getPlayerList().getPlayers().stream().findFirst().orElse(null);
        if (player == null) return;
        try {
            if (NET && !OrderTraceLinkChecks.ready(player)) return;
            require(++ticks < (NET || RUN.startsWith("fieldlong") ? 3500 : 1200), "timeout step=" + step + " menu=" + player.containerMenu);
            if (RELOAD) { OrderTraceMachineChecks.reload(player); return; }
            if (step == 0) {
                level.setDayTime(6000);
                player.getAbilities().flying = true;
                player.onUpdateAbilities();
                player.teleportTo(level, 8.5, 64, 12.5, Set.of(), 180, 18);
                level.setBlockAndUpdate(POS, ForgeRegistries.BLOCKS.getValue(GTLEnhancedcore.id("overlimit_crafting_storage")).defaultBlockState());
                storage = (OverlimitCraftingStorageMachine) MetaMachine.getMachine(level, POS);
                level.setBlockAndUpdate(POS.west(), AEBlocks.CREATIVE_ENERGY_CELL.block().defaultBlockState());
                PartHelper.setPart(level, POS.south(), null, player, AEParts.GLASS_CABLE.item(AEColor.TRANSPARENT));
                terminal = PartHelper.setPart(level, POS.south(), Direction.SOUTH, player, AEParts.TERMINAL.m_5456_());
                var provider = provider(level, POS.north());
                provider.getLogic().getPatternInv().setItemDirect(0, PatternDetailsHelper.encodeProcessingPattern(
                        new GenericStack[]{new GenericStack(INPUT, 9)}, new GenericStack[]{new GenericStack(OUTPUT, 1)}));
                provider.getLogic().getPatternInv().setItemDirect(1, PatternDetailsHelper.encodeProcessingPattern(
                        new GenericStack[]{new GenericStack(WATER, 1000), new GenericStack(INPUT, 1)}, new GenericStack[]{new GenericStack(SECOND, 1)}));
                if (QUIET) {
                    var material = AEItemKey.of(Items.COPPER_INGOT);
                    provider.getLogic().getPatternInv().setItemDirect(1, net.minecraft.world.item.ItemStack.EMPTY);
                    recipe(provider, RUN.contains("extprovider") ? 187 : 1, SECOND, 1, material, 1);
                    stock.put(material,500L);
                }
                if (SCROLL) OrderTraceScrollChecks.chain(level);
                else if (LIMITED) deepPlan(level);
                else if (CYCLES) cycles(provider);
                provider.getLogic().updatePatterns();
                level.setBlockAndUpdate(POS.north(2), Blocks.CHEST.defaultBlockState());
                stock.put(INPUT, Long.MAX_VALUE);
                stock.put(WATER, Long.MAX_VALUE);
                if (MACHINES) OrderTraceMachineChecks.build(player);
                record("setup " + terminal);
                step++;
                return;
            }
            var grid = storage.getGrid();
            if (!storage.isOperational() || grid == null || terminal.getGridNode() == null || !terminal.getGridNode().isActive()) return;
            var service = grid.getCraftingService();
            var source = IActionSource.ofPlayer(player);
            if (step == 1) {
                if (!service.getCpus().contains(storage.getCapacityCpu()) || service.getCraftingFor(OUTPUT).isEmpty()) return;
                grid.getStorageService().addGlobalStorageProvider(mounts -> mounts.mount(new MEStorage() {
                    public void getAvailableStacks(KeyCounter counter) {
                        if (NARROW) {
                            enumerations++;
                            if(StackWalker.getInstance().walk(s -> s.anyMatch(f->f.getClassName().contains(".ordertrace."))))
                                traceEnumerations++;
                        }
                        stock.forEach(counter::add);
                    }
                    public long extract(AEKey key, long amount, Actionable mode, IActionSource actor) {
                        long n = Math.min(stock.getOrDefault(key, 0L), amount);
                        if (mode == Actionable.MODULATE && n > 0) stock.merge(key, -n, Long::sum);
                        return n;
                    }
                    public Component getDescription() { return Component.literal("Trace"); }
                    public long insert(AEKey key, long amount, Actionable mode, IActionSource actor) {
                        if (!SEED && (!MACHINES || OrderTraceMachineChecks.reject(key))) return 0;
                        if (mode == Actionable.MODULATE) stock.merge(key, amount, Long::sum);
                        return amount;
                    }
                }));
                step++;
            } else if (MACHINES) { OrderTraceMachineChecks.server(player, service, source);
            } else if (SEED) { OrderTraceSeedChecks.server(player);
            } else if (CYCLES) { plans(player);
            } else if (NOTICE) { OrderTraceNoticeChecks.server(player);
            } else if (SCROLL && step == 2 && ticks > 65) {
                for(int n=0;n<8;n++) plans.add(service.beginCraftingCalculation(level, () -> source, SECOND,
                        10+n, CalculationStrategy.REPORT_MISSING_ITEMS));
                plans.add(service.beginCraftingCalculation(level, () -> source, targets[0], 2,
                        CalculationStrategy.REPORT_MISSING_ITEMS));
                step++;
            } else if (!SCROLL && step == 2 && ticks > 55) {
                plans.add(service.beginCraftingCalculation(level, () -> source, OUTPUT, 32, CalculationStrategy.REPORT_MISSING_ITEMS));
                plans.add(service.beginCraftingCalculation(level, () -> source, SECOND, QUIET ? 123 : 123456789, CalculationStrategy.REPORT_MISSING_ITEMS));
                step++;
            } else if (step == 3 && plans.stream().allMatch(Future::isDone)) {
                for (var future : plans) {
                    var plan = future.get();
                    var result = service.submitJob(plan, null, null, true, source);
                    record("submit " + plan.getClass().getSimpleName() + " " + plan.finalOutput() + " " + result.successful());
                    require(result.successful(), "submit " + result.errorCode());
                }
                step++;
            } else if (step == 4 && ticks > 90) {
                require(MenuOpener.open(CraftingStatusMenu.TYPE, player, MenuLocators.forPart(terminal)), "open");
                step++;
            }
        } catch (Throwable error) { fail(error); }
    }
    static PatternProviderBlockEntity provider(ServerLevel level, BlockPos pos) {
        var block = RUN.contains("extprovider") ?
                OrderTraceMachineChecks.block("expatternprovider:ex_pattern_provider") : AEBlocks.PATTERN_PROVIDER.block();
        level.setBlockAndUpdate(pos, block.defaultBlockState());
        if (RUN.contains("extprovider")) record("ExtendedAE provider " + level.getBlockEntity(pos).getClass().getName());
        return (PatternProviderBlockEntity) level.getBlockEntity(pos);
    }
}
