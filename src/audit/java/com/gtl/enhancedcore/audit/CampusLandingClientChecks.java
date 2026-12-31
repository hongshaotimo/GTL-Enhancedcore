package com.gtl.enhancedcore.audit;

import com.google.gson.GsonBuilder;
import com.gtl.enhancedcore.client.plot.CampusPlanScreen;
import com.gtl.enhancedcore.common.item.PortableCentralTeleporterItem;
import com.gtl.enhancedcore.common.world.campus.CampusDeviceBlocks;
import com.gtl.enhancedcore.common.world.campus.CampusPlanAccess;
import com.gtl.enhancedcore.common.world.plot.PlotChunkGenerator;
import com.gtl.enhancedcore.common.world.plot.PlotSettings;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;
import org.lwjgl.glfw.GLFW;

import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gregtechceu.gtceu.api.registry.GTRegistries;
import com.gtl.enhancedcore.common.world.campus.VirtualMarkerBlockEntity;
import com.gtl.enhancedcore.common.world.plot.FileCampus;
import com.gtl.enhancedcore.common.world.plot.PlannedCampus;
import com.gtl.enhancedcore.mixin.gtceu.StructureSearchFormationInvoker;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.event.entity.EntityTeleportEvent;
import org.gtlcore.gtlcore.api.pattern.AdvancedBlockPattern;
import org.gtlcore.gtlcore.common.item.UltimateTerminalBehavior;

/** New-world audit only. Walk and flight probes run on the integrated server; UI checks use the real packet path. */
@Mod("enhancedcore_audit")
public final class CampusLandingClientChecks {
    private static final String ID = System.getProperty("gtl.audit.landingPreset", "star_vault_v1");
    private static final PlotSettings SETTINGS = PlotSettings.fileCampus(ID);
    private static final BlockPos CENTRE = new BlockPos(0, SETTINGS.surfaceY() + 1, 0);
    private static final InteractionHand HAND = InteractionHand.MAIN_HAND;
    private static final int[][] SIZES = {{960,600,2}, {1280,720,3}, {640,480,2}};
    private static final String ORE = "gtl_enhancedcore:me_ore_processing_center";
    private static final String HIGH = "gtceu:create_aggregation";
    private static final String FORGE = "gtladditions:forge_of_the_antichrist";
    private static final String CRACKER = "gtceu:cracker";
    private final CampusPlanAccess.Plan plan = CampusPlanAccess.of(SETTINGS);
    private final List<String> checks = new ArrayList<>(), failures = new ArrayList<>();
    private final List<Map<String,Object>> trips = new ArrayList<>(), survey = new ArrayList<>();
    private volatile boolean serverDone, stopped, scan, done;
    private volatile Throwable error;
    private volatile int swept;
    private volatile String intercept = "";
    private int stage, frames, ticks, size, run;
    private int since;
    private Path root;
    private Screen screen;
    private double clickX, clickY;
    private CampusPlanAccess.Target target;
    private BlockPos before;
    private Direction actual;
    private MultiblockControllerMachine machine;
    private final boolean extended = Boolean.getBoolean("gtl.audit.landingExtra");
    private final boolean walkAll = Boolean.getBoolean("gtl.audit.landingAll");
    private final String[] actions = extended
            ? new String[]{"fixed", "portable", "bank", "cancel", "block", "rotate", "built", "ae"}
            : new String[]{"fixed", "portable", "bank"};

    public CampusLandingClientChecks() {
        MinecraftForge.EVENT_BUS.addListener(this::tick);
        MinecraftForge.EVENT_BUS.addListener(this::sweep);
        MinecraftForge.EVENT_BUS.addListener(this::intercept);
        MinecraftForge.EVENT_BUS.addListener(this::stop);
    }

    private void stop(ServerStoppedEvent event) { stopped = true; }
    private void next(int s) { stage = s; frames = 0; since = ticks; }
    private void require(boolean ok, String message) { if (!ok) throw new AssertionError(message); }
    private static BlockPos anchor(PlannedCampus.Plot p) {
        return new BlockPos(p.controllerX(), SETTINGS.surfaceY() + p.controllerY(), p.controllerZ());
    }
    private static Direction front(PlannedCampus.Plot plot) {
        return Direction.byName(FileCampus.of(ID).primary(plot).frontFacing());
    }
    private CampusPlanAccess.Target choose(String id) {
        return plan.targets().stream().filter(t -> t.plot() != null && t.plot().id().equals(id)).findFirst().orElseThrow();
    }

    // Use the actual production solver, including its server-level reads and collision shapes.
    private static final class Probe {
        static final Constructor<?> create;
        static final Method find, feet, hover, valid, yaw, pitch;
        static {
            try {
                Class<?> solver = Class.forName("com.gtl.enhancedcore.common.world.campus.CampusLanding");
                create = solver.getDeclaredConstructor(ServerLevel.class, ServerPlayer.class, PlotSettings.class,
                        CampusPlanAccess.Plan.class, CampusPlanAccess.Target.class);
                create.setAccessible(true);
                find = solver.getDeclaredMethod("find");
                var spot = find.getReturnType();
                feet = spot.getDeclaredMethod("feet");
                hover = spot.getDeclaredMethod("hover");
                yaw = spot.getDeclaredMethod("yaw", ServerPlayer.class);
                pitch = spot.getDeclaredMethod("pitch", ServerPlayer.class);
                valid = solver.getDeclaredMethod("stillSafe", spot);
                for (var m : List.of(find, feet, hover, valid, yaw, pitch)) m.setAccessible(true);
            } catch (ReflectiveOperationException ex) { throw new IllegalStateException(ex); }
        }
    }

    private void sweep(TickEvent.ServerTickEvent event) {
        if (!scan || done || event.phase != TickEvent.Phase.END || error != null) return;
        try {
            ServerPlayer p = event.getServer().getPlayerList().getPlayers().getFirst();
            ServerLevel level = p.serverLevel();
            var t = plan.targets().get(swept);
            var row = new LinkedHashMap<String,Object>();
            row.put("index", swept);
            row.put("id", t.plot() == null ? t.kind().name() : t.plot().id());
            var pos = t.plot() == null ? null : anchor(t.plot());
            var dir = t.plot() == null ? null : front(t.plot());
            var ability = p.getAbilities();
            boolean mayFly = ability.mayfly, flying = ability.flying;
            try {
                for (var flight : new boolean[]{false,true}) {
                    ability.mayfly = flight;
                    ability.flying = false;
                    Object lookup = Probe.create.newInstance(level, p, SETTINGS, plan, t);
                    Object spot = Probe.find.invoke(lookup);
                    var label = flight ? "fly" : "walk";
                    if (spot == null) {
                        failures.add("no " + label + " spot for " + swept + " " + row.get("id"));
                        continue;
                    }
                    BlockPos at = (BlockPos) Probe.feet.invoke(spot);
                    boolean hover = (Boolean) Probe.hover.invoke(spot);
                    require((Boolean) Probe.valid.invoke(lookup, spot), "Recheck failed at " + at);
                    require(!hover || flight, "No hovering without permission");
                    if (!hover) require(level.getBlockState(at.below()).isFaceSturdy(level, at.below(), Direction.UP), "No floor at " + at);
                    var box = p.getDimensions(Pose.STANDING).makeBoundingBox(at.getX()+.5, at.getY(), at.getZ()+.5);
                    require(level.noCollision(p,box) && level.getFluidState(at).isEmpty() && level.getFluidState(at.above()).isEmpty(), "Bad clearance " + at);
                    if (pos == null) {
                        require(at.getY() == CENTRE.getY() && Math.abs(at.getX() - t.arrivalX()) <= 8 && Math.abs(at.getZ() - t.arrivalZ()) <= 8,
                                "Shared destination changed");
                    } else {
                        require(level.getBlockEntity(pos) instanceof VirtualMarkerBlockEntity marker && marker.machineId().equals(t.plot().id())
                                && marker.frontFacing().equals(dir.getName()) && marker.slotIndex() == t.plot().slotIndex(), "Marker mismatch " + pos);
                        checkView(at, p.getEyeHeight(), pos, dir, (float) Probe.yaw.invoke(spot,p), (float) Probe.pitch.invoke(spot,p));
                        if (flight && at.distSqr(pos) > 25) failures.add("too far after flight " + swept + " " + at);
                    }
                    row.put(label, List.of(at.getX(), at.getY(), at.getZ(), hover));
                }
            } finally { ability.mayfly = mayFly; ability.flying = flying; }
            survey.add(row);
            swept++;
            if (swept % 20 == 0 || swept == plan.targets().size()) {
                System.out.println("CAMPUS " + ID + " processed " + swept + "/" + plan.targets().size() + " " + failures);
                write("survey.json", survey);
            }
            if (swept == plan.targets().size()) scan = false;
        } catch (Throwable ex) { error = ex; scan = false; }
    }

    private void checkView(BlockPos at, float eyeHeight, BlockPos pos, Direction dir, float yaw, float pitch) {
        require((at.getX()-pos.getX())*dir.getStepX() + (at.getZ()-pos.getZ())*dir.getStepZ() > 0, "Behind machine " + at + " " + dir + " " + pos);
        Vec3 target = pos.getCenter();
        if (actual == null) target = target.add(0,-.375,0);
        Vec3 look = target.subtract(Vec3.atBottomCenterOf(at).add(0,eyeHeight,0)).normalize();
        require(look.dot(Vec3.directionFromRotation(pitch,yaw)) > .999, "Not facing controller " + at + " " + yaw + "/" + pitch);
    }

    private void intercept(EntityTeleportEvent.TeleportCommand event) {
        if (intercept.isEmpty() || !(event.getEntity() instanceof ServerPlayer p)) return;
        var dest = BlockPos.containing(event.getTargetX(),event.getTargetY(),event.getTargetZ());
        if (intercept.equals("cancel")) event.setCanceled(true);
        if (intercept.equals("block")) p.serverLevel().setBlockAndUpdate(dest, Blocks.STONE.defaultBlockState());
        intercept = "";
    }
    private void tick(TickEvent.ClientTickEvent event) {
        if (done || event.phase != TickEvent.Phase.END || !Boolean.getBoolean("gtl.audit.campusLanding")) return;
        var mc = Minecraft.getInstance();
        try {
            if (error != null) throw new IllegalStateException("server fixture", error);
            if (++ticks - since > (scan ? 36000 : 3000)) throw new AssertionError("Stalled at " + stage + "/" + run + " " + mc.screen);
            if (mc.getOverlay() != null) return;
            frames++;
            switch (stage) {
                case 0 -> {
                    root = mc.gameDirectory.toPath().toRealPath();
                    require(root.equals(Path.of(System.getProperty("gtl.audit.landingDir")).toRealPath())
                            && Files.isRegularFile(root.resolve("campus-landing.marker")) && !Files.exists(root.resolve("saves/landing")),
                            "Only a fresh marked test directory");
                    if (mc.screen instanceof com.gtl.enhancedcore.client.gui.ChangelogScreen) { mc.screen.onClose(); return; }
                    if (!(mc.screen instanceof TitleScreen)) return;
                    require(mc.level == null && mc.getConnection() == null, "Unexpected connection");
                    Files.createDirectories(root.resolve("screenshots"));
                    next(1);
                    mc.createWorldOpenFlows().createFreshLevel("landing", new LevelSettings("Campus landing",GameType.CREATIVE,false,
                            Difficulty.PEACEFUL,true,new GameRules(),WorldDataConfiguration.DEFAULT),new WorldOptions(20261229L,false,false),
                            r -> r.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions()
                                    .replaceOverworldGenerator(r,new PlotChunkGenerator(r.registryOrThrow(Registries.BIOME).getHolderOrThrow(Biomes.PLAINS),SETTINGS)));
                }
                case 1 -> {
                    if (mc.player == null || mc.gameMode == null || mc.getSingleplayerServer() == null) return;
                    mc.setScreen(null);
                    mc.options.pauseOnLostFocus = false;
                    server(mc,p -> {
                        var level = p.serverLevel();
                        require(level.getChunkSource().getGenerator() instanceof PlotChunkGenerator g && g.settings().campusPresetId().equals(ID), "Generator");
                        level.getChunkAt(CENTRE);
                        require(level.getBlockState(CENTRE).is(CampusDeviceBlocks.CENTRAL_TELEPORTER.get()), "No native teleporter");
                        p.getInventory().selected = 0;
                        equip(p,ItemStack.EMPTY);
                        fixture(p,2.5);
                    });
                    next(2);
                }
                case 2 -> {
                    if (!serverDone || frames < 36 || !mc.player.getMainHandItem().isEmpty() || !atCentre(mc)) return;
                    if (walkAll && swept == 0 && !scan) scan = true;
                    if (scan) return;
                    target = choose(ORE);
                    useCentre(mc);
                    next(3);
                }
                case 3 -> {
                    if (!(mc.screen instanceof CampusPlanScreen) || frames < 15) return;
                    screen = mc.screen;
                    select();
                    if (extended && run == 0) { resize(mc); next(4); }
                    else next(5);
                }
                case 4 -> {
                    if (frames < 14) return;
                    select();
                    int[] req = SIZES[size];
                    require(mc.getWindow().getWidth() == req[0] && mc.getWindow().getHeight() == req[1], "Wrong viewport");
                    if (size == 2) require(screen.width == 320 && screen.height == 240, "Minimum window");
                    for (var child : screen.children()) if (child instanceof AbstractWidget w && w.visible)
                        require(w.getX() >= 0 && w.getY() >= 0 && w.getX()+w.getWidth() <= screen.width
                                && w.getY()+w.getHeight() <= screen.height, "Clipped widget");
                    shot(mc,"map-"+size);
                    if (++size < SIZES.length) { resize(mc); next(4); }
                    else { size = 0; resize(mc); next(5); }
                }
                case 5 -> {
                    if (frames < 20) return;
                    if (run == 0 && extended) select();
                    String mode = actions[run];
                    if (mode.equals("cancel") || mode.equals("block")) intercept = mode;
                    before = mc.player.blockPosition();
                    require(screen.mouseClicked(clickX,clickY,1), "Root map right-click " + mode);
                    screen.mouseReleased(clickX,clickY,1);
                    next(6);
                }
                case 6 -> {
                    if (frames < 25) return;
                    String mode = actions[run];
                    if (mode.equals("cancel") || mode.equals("block")) {
                        if (intercept.length() != 0 || (boolean)get("pending")) return;
                        require(mc.screen == screen && before.equals(mc.player.blockPosition()), "Move after protection " + mode);
                        checks.add(mode);
                        screen.onClose(); next(7);
                    } else {
                        if (mc.screen instanceof CampusPlanScreen) {
                            if (!(boolean)get("pending")) throw new AssertionError(mode + " failed " + get("status"));
                            return;
                        }
                        if (!mc.level.hasChunkAt(mc.player.blockPosition()) || frames < 55) return;
                        if (extended) shot(mc,mode);
                        if (target.plot()!=null) checkView(mc.player.blockPosition(),mc.player.getEyeHeight(),anchor(target.plot()),
                                actual == null ? front(target.plot()) : actual,mc.player.getYRot(),mc.player.getXRot());
                        server(mc,p -> verify(p,mode));
                        next(7);
                    }
                }
                case 7 -> {
                    if (!serverDone || frames < 27) return;
                    if (++run == actions.length) {
                        next(11); return;
                    }
                    prepareTrip(mc,actions[run]);
                    next(8);
                }
                case 8 -> {
                    if (!serverDone || frames < 30 || !(mc.player.getMainHandItem().getItem() instanceof PortableCentralTeleporterItem)) return;
                    if (run == 1) { if (!atCentre(mc)) return; useCentre(mc); next(9); }
                    else next(10);
                }
                case 9 -> {
                    if (frames < 15 || PortableCentralTeleporterItem.binding(mc.player.getMainHandItem()) == null) return;
                    require(mc.screen == null, "Binding opened menu");
                    server(mc,p -> fixture(p,24.5));
                    next(10);
                }
                case 10 -> {
                    if (!serverDone || frames < 35 || mc.player.distanceToSqr(CENTRE.getCenter()) <= 64) return;
                    require(mc.gameMode.useItem(mc.player,HAND).consumesAction(), "Remote portable open");
                    next(3);
                }
                case 11 -> {
                    if (scan || frames < 10) return;
                    require(!walkAll || swept == plan.targets().size(), "Incomplete destination sweep");
                    next(12); mc.level.disconnect(); mc.clearLevel(); mc.setScreen(new TitleScreen());
                }
                case 12 -> { if (stopped) finish(mc); }
            }
        } catch (Throwable ex) { failures.add(ex.toString()); ex.printStackTrace(); finish(mc); }
    }

    private void prepareTrip(Minecraft mc, String mode) {
        target = switch (mode) {
            case "portable", "bank" -> choose(HIGH);
            case "rotate", "built" -> choose(CRACKER);
            case "ae" -> plan.targets().stream().filter(t -> t.kind() == CampusPlanAccess.Kind.AE_CORE).findFirst().orElseThrow();
            default -> choose(FORGE);
        };
        actual = null;
        server(mc,p -> {
            if (mode.equals("portable")) {
                equip(p,new ItemStack(ForgeRegistries.ITEMS.getValue(new ResourceLocation("gtl_enhancedcore","portable_central_teleporter"))));
                fixture(p,2.5);
            } else if (mode.equals("bank")) {
                fixture(p,24.5);
                p.setGameMode(GameType.SURVIVAL);
                require(!p.getAbilities().mayfly, "Unexpected survival flight");
            } else if (mode.equals("cancel")) {
                p.setGameMode(GameType.CREATIVE);
                fixture(p,24.5);
            } else if (mode.equals("rotate") || mode.equals("built")) {
                var level = p.serverLevel();
                var pos = anchor(target.plot());
                level.getChunkAt(pos);
                actual = front(target.plot()).getClockWise();
                if (mode.equals("rotate")) {
                    var def = GTRegistries.MACHINES.get(new ResourceLocation(CRACKER));
                    level.setChunkForced(pos.getX() >> 4,pos.getZ() >> 4,true);
                    level.getBlockEntity(pos);
                    level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
                    level.setBlockAndUpdate(pos,def.defaultBlockState());
                    machine = (MultiblockControllerMachine) MetaMachine.getMachine(level,pos);
                    machine.setFrontFacing(actual);
                    require(machine.getFrontFacing()==actual, "Fixture rotation");
                } else {
                    machine = (MultiblockControllerMachine) MetaMachine.getMachine(level,pos);
                    var lock = machine.getPatternLock();
                    require(lock.tryLock(), "Waiting on the fixture machine");
                    try {
                        var opt = new UltimateTerminalBehavior.AutoBuildSetting();
                        opt.setNoHatchMode(false);
                        AdvancedBlockPattern.getAdvancedBlockPattern(machine.getPattern()).autoBuild(p,machine.getMultiblockState(),opt);
                        if (!machine.checkPattern()) {
                            var reason = machine.getMultiblockState().error;
                            throw new AssertionError("Fixture needs " + (reason == null ? "unknown" :
                                    reason.getPos() + " " + reason.getErrorInfo().getString()));
                        }
                        ((StructureSearchFormationInvoker)machine).enhancedcore$updateStructure(level,false,"formation");
                        require(machine.isFormed(), "Native formation");
                    } finally { lock.unlock(); }
                    fixture(p,24.5);
                }
            }
        });
    }

    private void verify(ServerPlayer p, String mode) {
        var at = p.blockPosition();
        if (run != 0) require(PortableCentralTeleporterItem.binding(p.getMainHandItem()) != null, "Binding lost");
        var row = new LinkedHashMap<String,Object>();
        row.put("mode",mode); row.put("feet",List.of(at.getX(),at.getY(),at.getZ()));
        row.put("yaw",p.getYRot()); row.put("pitch",p.getXRot()); row.put("flight",p.getAbilities().flying);
        if (target.plot() != null) {
            var pos = anchor(target.plot());
            var direction = actual == null ? front(target.plot()) : actual;
            row.put("machine",target.plot().id());
            row.put("controller",List.of(pos.getX(),pos.getY(),pos.getZ()));
            row.put("front",direction.getName());
            row.put("old",List.of(target.arrivalX(),CENTRE.getY(),target.arrivalZ()));
            checkView(at,p.getEyeHeight(),pos,direction,p.getYRot(),p.getXRot());
            if (!mode.equals("bank")) require(at.distSqr(pos) <= 25, "Not near machine");
            if (mode.equals("portable")) require(p.getAbilities().flying && p.getAbilities().mayfly, "Lost hover");
            if (mode.equals("bank")) require(!p.getAbilities().mayfly && !p.getAbilities().flying &&
                    p.serverLevel().getBlockState(at.below()).isFaceSturdy(p.serverLevel(),at.below(),Direction.UP), "No solid bank");
            if (mode.equals("built")) {
                require(machine.isFormed(), "Native machine did not form");
                p.serverLevel().setChunkForced(pos.getX() >> 4,pos.getZ() >> 4,false);
            }
            if (!mode.equals("bank")) {
                var hit = p.pick(5,1,false);
                require(hit instanceof BlockHitResult part && part.getBlockPos().equals(pos), "Crosshair missed " + hit);
                row.put("crosshair", true);
            }
        } else require(at.getY()==CENTRE.getY() && at.distSqr(new BlockPos(target.arrivalX(),CENTRE.getY(),target.arrivalZ()))<=128,"AE");
        require(p.serverLevel().noCollision(p,p.getBoundingBox()), "Occupied arrival");
        trips.add(row);
        System.out.println("TRIP " + ID + " " + row);
    }
    private void fixture(ServerPlayer p,double x) {
        p.teleportTo(p.serverLevel(),x,CENTRE.getY()+1,2.5,0,0);
        p.getAbilities().flying = false; p.onUpdateAbilities();
        p.fallDistance = 0; p.setDeltaMovement(0,0,0);
    }
    private boolean atCentre(Minecraft mc) {
        return mc.player.distanceToSqr(CENTRE.getCenter()) < 48
                && mc.level.getBlockState(CENTRE).is(CampusDeviceBlocks.CENTRAL_TELEPORTER.get());
    }
    private void useCentre(Minecraft mc) {
        require(mc.gameMode.useItemOn(mc.player,HAND,new BlockHitResult(CENTRE.getCenter(),Direction.UP,CENTRE,false))
                .consumesAction(),"Use native central block");
    }
    private void server(Minecraft mc,Consumer<ServerPlayer> action) {
        serverDone = false;
        var uuid = mc.player.getUUID();
        var server = mc.getSingleplayerServer();
        server.execute(() -> {
            try { action.accept(server.getPlayerList().getPlayer(uuid)); }
            catch (Throwable ex) { error = ex; }
            finally { serverDone = true; }
        });
    }
    private static void equip(ServerPlayer player, ItemStack stack) {
        player.setItemInHand(HAND,stack);
        player.getInventory().setChanged();
        player.inventoryMenu.broadcastChanges();
    }
    private Object get(String name) throws Exception {
        var field = CampusPlanScreen.class.getDeclaredField(name);
        field.setAccessible(true); return field.get(screen);
    }
    private double number(String name) throws Exception { return ((Number)get(name)).doubleValue(); }
    private void select() throws Exception {
        var bounds = plan.bounds();
        double side = number("baseSize")*number("zoom");
        double wx = (target.bounds().minX()+target.bounds().maxX())/2.0, wz = (target.bounds().minZ()+target.bounds().maxZ())/2.0;
        clickX = (number("mapLeftEdge")+number("mapRightEdge"))/2+(wx-number("centerX"))*side/bounds.width();
        clickY = (number("mapTop")+number("mapBottom"))/2+(wz-number("centerZ"))*side/bounds.depth();
        require(screen.mouseClicked(clickX,clickY,0) && screen.mouseReleased(clickX,clickY,0) && target.equals(get("selected"))
                && !(boolean)get("pending"), "Map selection " + target.index() + " " + clickX + " " + clickY);
    }
    private void resize(Minecraft mc) {
        var s = SIZES[size];
        mc.options.guiScale().set(s[2]);
        GLFW.glfwSetWindowSize(mc.getWindow().getWindow(),s[0],s[1]);
        GLFW.glfwPollEvents(); mc.resizeDisplay();
    }
    private void shot(Minecraft mc,String id) throws Exception {
        try (var image=Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
            image.writeToFile(root.resolve("screenshots/"+id+".png"));
        }
    }
    private void write(String name, Object result) throws Exception {
        Files.writeString(root.resolve(name),new GsonBuilder().setPrettyPrinting().create().toJson(result));
    }
    private void finish(Minecraft mc) {
        done = true; scan = false;
        try {
            write("landing.json",Map.of("status",failures.isEmpty() && stopped && stage==12 ? "PASS":"FAIL",
                    "preset",ID,"trips",trips,"checks",checks,"failures",failures,"stage",stage,"run",run,"swept",swept));
        } catch (Throwable ex) { ex.printStackTrace(); }
        mc.stop();
    }
}
