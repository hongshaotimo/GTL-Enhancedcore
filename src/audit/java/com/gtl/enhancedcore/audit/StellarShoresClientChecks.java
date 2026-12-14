package com.gtl.enhancedcore.audit;

import com.gregtechceu.gtceu.api.machine.IMachineBlockEntity;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.common.item.IntCircuitBehaviour;
import com.gregtechceu.gtceu.common.machine.multiblock.part.ItemBusPartMachine;
import com.gtl.enhancedcore.common.machine.GTLEnhancedcoreMachines;
import com.gtl.enhancedcore.common.machine.galaxy.GalaxyConnectionHatch;
import com.gtl.enhancedcore.common.machine.galaxy.StellarVortexSpaceStationMachine;
import com.gtl.enhancedcore.common.structure.DraconicVolumes;
import com.gtl.enhancedcore.common.structure.StellarShell;
import com.gtl.enhancedcore.common.structure.StellarVortexStructure;
import com.hepdd.gtmthings.api.misc.WirelessEnergyManager;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

import java.math.BigInteger;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.CompletableFuture;

@Mod("enhancedcore_audit")
public final class StellarShoresClientChecks {
    private static final boolean REFIT = Boolean.getBoolean("gtl.refit");
    private static final Path ROOT = Path.of("C:/IDEA/GTL-Enhancedcore/_work", REFIT ? "refit-20261213" : "stellar-20261212");
    private RefitTour tour;
    private static final BlockPos CONTROLLER = new BlockPos(0, 88, -42), CENTER = new BlockPos(0, 128, 0);
    private static final BlockPos SOURCE = CONTROLLER.offset(4,-1,0), INPUT = CONTROLLER.offset(-4,-1,0);
    private static final String WORLD = "stellar-fixture";
    private int state, ticks;
    private CompletableFuture<Void> ready;

    public StellarShoresClientChecks() { MinecraftForge.EVENT_BUS.addListener(this::tick); }

    private void tick(TickEvent.ClientTickEvent event) {
        if (state == 4 || event.phase != TickEvent.Phase.END || !Boolean.getBoolean("gtl.stellar.audit")) return;
        var mc = Minecraft.getInstance();
        var dir = mc.gameDirectory.toPath().toAbsolutePath().normalize();
        try {
            check(dir.startsWith(ROOT) && Files.isRegularFile(dir.resolve("stellar.marker")), "fixture only");
            if (state == 0) {
                if (mc.getOverlay() != null || mc.screen == null) return;
                check(mc.level == null && !Files.exists(dir.resolve("saves").resolve(WORLD)), "new world required");
                mc.createWorldOpenFlows().createFreshLevel(WORLD, new LevelSettings(WORLD, GameType.CREATIVE,
                        false, Difficulty.PEACEFUL, true, new GameRules(), WorldDataConfiguration.DEFAULT),
                        new WorldOptions(1211L, false, false), r -> r.registryOrThrow(Registries.WORLD_PRESET)
                                .getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions());
                state = 1;
                return;
            }
            if (mc.player == null || mc.getOverlay() != null) return;
            var server = mc.getSingleplayerServer();
            var id = mc.player.getUUID();
            if (state == 1) {
                ready = CompletableFuture.runAsync(() -> build(server.getPlayerList().getPlayer(id)), server);
                mc.setScreen(null);
                mc.options.hideGui = true;
                state = 2;
                return;
            }
            if (!ready.isDone()) return;
            ready.join();
            if (tour != null) {
                if (tour.tick(mc, dir)) { state = 4; mc.stop(); }
                return;
            }
            if (++ticks > 800) throw new AssertionError("sync timeout " + mc.player.position());
            if (state == 2) {
                if (ticks == 30) ready = CompletableFuture.runAsync(() -> server.getPlayerList().getPlayer(id).connection.teleport(.5,87,-54,0,0),server);
                if (ticks < 120 || !(mc.level.getBlockEntity(CONTROLLER) instanceof IMachineBlockEntity holder)
                        || !((StellarVortexSpaceStationMachine) holder.getMetaMachine()).isFormed()) return;
                if (REFIT) {
                    tour = new RefitTour(true, StellarShoresClientChecks::exercise);
                    return;
                }
                shot(dir,"ports",mc);
                mc.setScreen(new net.minecraft.client.gui.screens.Screen(net.minecraft.network.chat.Component.empty()) {
                    @Override public boolean isPauseScreen() { return false; }
                    @Override public void render(net.minecraft.client.gui.GuiGraphics graphics, int x, int y, float partial) {
                        graphics.renderTooltip(font, new ItemStack(GTLEnhancedcoreMachines.getStellarVortexStation().getBlock()), 16, 60);
                    }
                });
                state = 3;
                ticks = 0;
                return;
            }
            if (ticks == 14) {
                shot(dir,"tooltip",mc);
                mc.setScreen(null);
                ready = CompletableFuture.runAsync(() -> {
                    exercise(server.overworld(),0);
                    server.getPlayerList().getPlayer(id).connection.teleport(.5,193,-280,0,13);
                },server);
            }
            int at = ticks;
            if (at == 95 || at == 140 || at == 190 || at == 240 || at == 300 || at == 340 || at == 380 || at == 430) {
                var station = (StellarVortexSpaceStationMachine) MetaMachine.getMachine(mc.level,CONTROLLER);
                check(station != null && station.isFormed(), "client lost station at " + at);
                int arrays = at <= 140 ? 0 : at == 190 ? 1 : at == 240 ? 63 : 64;
                System.out.println("SHORES at="+at+" online="+station.isFieldActive()+" arrays="+station.getAstralArrayCount()+" camera="+mc.player.position());
                check(station.getAstralArrayCount()==arrays && station.isFieldActive()==(at!=95 && at!=340 && at!=430),"state at "+at);
                shot(dir,"station-"+at,mc);
                ready = CompletableFuture.runAsync(() -> exercise(server.overworld(),at),server);
            }
            if (at == 435) {
                Files.writeString(dir.resolve("stellar.json"),"{\"status\":\"PASS\",\"scope\":\"Four orientations; preview; ports; shell; arrays; source and power; disassembly\"}");
                state=4;
                mc.stop();
            }
        } catch (Throwable failure) {
            failure.printStackTrace();
            state = 4;
            mc.stop();
        }
    }

    private static void build(ServerPlayer player) {
        var world = player.serverLevel();
        player.teleportTo(world,.5,87,-54,0,0);
        player.getAbilities().flying = true;
        player.onUpdateAbilities();
        world.setDayTime(REFIT ? 5000 : 16000);
        world.getGameRules().getRule(GameRules.RULE_RANDOMTICKING).set(0,world.getServer());
        var definition = GTLEnhancedcoreMachines.getStellarVortexStation();
        var preview = StellarVortexStructure.preview(definition);
        check(preview.length == 451 && preview[225][69][67].hasBlockEntity(), "preview");
        check(preview[229][68][67].getBlockState().is(GTLEnhancedcoreMachines.getGalaxySourceHatch().getBlock()),"preview source");
        var samples = new java.util.HashMap<ResourceLocation, BlockPos>();
        int count = 0;
        var chunks = new java.util.HashSet<net.minecraft.world.level.ChunkPos>();
        for (int x=0;x<451;x++) for (int y=0;y<219;y++) for (int z=0;z<219;z++) {
            var info = preview[x][y][z];
            if (info == null) continue;
            count++;
            var pos = CENTER.offset(x-225,y-109,z-109);
            samples.putIfAbsent(ForgeRegistries.BLOCKS.getKey(info.getBlockState().getBlock()), pos);
            var chunk = new net.minecraft.world.level.ChunkPos(pos);
            if (chunks.add(chunk)) world.setChunkForced(chunk.x,chunk.z,true);
            if (!pos.equals(CONTROLLER)) world.setBlock(pos,pos.equals(INPUT) ? ForgeRegistries.BLOCKS.getValue(new ResourceLocation("gtceu:iv_input_bus")).defaultBlockState() : info.getBlockState(),Block.UPDATE_CLIENTS);
        }
        check(count==73758,"preview count="+count);
        world.setChunkForced(15,-1,true);
        world.setBlockAndUpdate(CONTROLLER,definition.defaultBlockState());
        var m = (StellarVortexSpaceStationMachine) MetaMachine.getMachine(world,CONTROLLER);
        m.onMachinePlaced(player,ItemStack.EMPTY);
        check(StellarShell.placement(m).origin().equals(CENTER), "center="+StellarShell.placement(m).origin());
        var lock=m.getPatternLock(); lock.lock();
        try {
            check(m.checkPattern(), "initial stable casings");
            var legacy = java.util.Map.of(
                    "gtlcore:sps_casing", Blocks.SMOOTH_QUARTZ,
                    "gtlcore:space_elevator_mechanical_casing", Blocks.DARK_PRISMARINE,
                    "gtlcore:echo_casing", Blocks.POLISHED_DEEPSLATE,
                    "gtlcore:hyper_mechanical_casing", Blocks.POLISHED_BLACKSTONE,
                    "kubejs:glowing_iron_pillar", Blocks.SEA_LANTERN,
                    "gtlcore:graviton_field_constraint_casing", Blocks.GOLD_BLOCK,
                    "gtlcore:dragon_strength_tritanium_casing", Blocks.CUT_COPPER,
                    "gtlcore:lafium_mechanical_casing", Blocks.LAPIS_BLOCK);
            for (var entry : legacy.entrySet()) {
                var pos = samples.get(new ResourceLocation(entry.getKey()));
                check(pos != null, "missing preview material " + entry.getKey());
                var original = world.getBlockState(pos);
                var rejected = entry.getValue() == Blocks.CUT_COPPER
                        ? new Block[]{Blocks.CUT_COPPER, Blocks.WEATHERED_CUT_COPPER, Blocks.WAXED_CUT_COPPER}
                        : new Block[]{entry.getValue()};
                for (var old : rejected) {
                    world.setBlock(pos, old.defaultBlockState(), Block.UPDATE_CLIENTS);
                    check(!m.checkPattern(), "accepted legacy " + old);
                }
                world.setBlock(pos, original, Block.UPDATE_CLIENTS);
            }
            check(m.checkPattern(), "repair stable casings");
            System.out.println("SHORES rejected eight legacy blocks and weathered/waxed copper; repaired");
            var spare = CONTROLLER.offset(8,0,0);
            var casing = world.getBlockState(spare);
            var source = world.getBlockState(SOURCE);
            var input = world.getBlockState(INPUT);
            world.setBlockAndUpdate(SOURCE,casing);
            check(!m.checkPattern(),"no source");
            world.setBlockAndUpdate(spare,source);
            check(m.checkPattern(),"relocated source");
            world.setBlockAndUpdate(spare,casing);
            world.setBlockAndUpdate(SOURCE,source);
            world.setBlockAndUpdate(spare,source);
            check(!m.checkPattern(),"two sources");
            world.setBlockAndUpdate(spare,GTLEnhancedcoreMachines.getGalaxyTargetHatch().defaultBlockState());
            check(!m.checkPattern(),"target");
            world.setBlockAndUpdate(spare,casing);
            world.setBlockAndUpdate(INPUT,casing);
            check(!m.checkPattern(),"no bus");
            world.setBlockAndUpdate(INPUT,input);
            boolean ok=m.checkPattern();
            System.out.println("SHORES preview="+count+" chunks="+chunks.size()+" match="+ok+" pos="+m.getMultiblockState().getPos());
            check(ok,"match: "+m.getMultiblockState().error);
        } finally {lock.unlock();}
    }

    private static void exercise(ServerLevel world, int at) {
        var m = (StellarVortexSpaceStationMachine) MetaMachine.getMachine(world,CONTROLLER);
        var source = (GalaxyConnectionHatch) MetaMachine.getMachine(world,SOURCE);
        var bus = ((ItemBusPartMachine) MetaMachine.getMachine(world,INPUT)).getCircuitInventory();
        var wing = new AABB(CENTER.offset(249,18,-12)).deflate(.05);
        check(DraconicVolumes.of(world).intersects(wing) && !world.noCollision(wing),"missing wing");
        check(!DraconicVolumes.of(world).intersects(new AABB(CENTER.offset(170,155,110))),"empty pages");
        check(world.noCollision(new AABB(CENTER).inflate(1)),"star collision");
        for (int dx : new int[]{-8,-4,0,4,8}) for (int dy : Math.abs(dx)==4 ? new int[]{-1,1} : new int[]{0})
            check(world.noCollision(new AABB(CONTROLLER.offset(dx,dy,-1)).expandTowards(0,0,-11).deflate(.04)),"blocked port " + dx + "/" + dy);
        switch (at) {
            case 0 -> {
                check(!m.isFieldActive(),"no circuit");
                bus.setStackInSlot(0,IntCircuitBehaviour.stack(1));
            }
            case 95, 400 -> {
                check(!m.isFieldActive(),"no power");
                WirelessEnergyManager.addEUToGlobalEnergyMap(m.getUserId(), BigInteger.valueOf(StellarVortexSpaceStationMachine.EU_PER_TICK).multiply(BigInteger.valueOf(5000)),m);
            }
            case 140,190,240 -> m.increaseAstralArrayCount(at==190?62:1);
            case 300 -> source.setWorkingEnabled(false);
            case 340 -> source.setWorkingEnabled(true);
            case 380 -> WirelessEnergyManager.addEUToGlobalEnergyMap(m.getUserId(),WirelessEnergyManager.getUserEU(m.getUserId()).negate(),m);
            case 430 -> {
                check(m.isFieldActive() == REFIT && !bus.getStackInSlot(0).isEmpty(),"power state / circuit");
                m.onStructureInvalid();
                DraconicVolumes.of(world).update();
                check(world.noCollision(wing),"lingering shell");
                rotateFixture(world);
            }
        }
    }
    // Rotate only the blocks of this disposable fixture. The north run above uses normal auto-formation.
    private static void rotateFixture(ServerLevel world) {
        var definition = GTLEnhancedcoreMachines.getStellarVortexStation();
        var preview = StellarVortexStructure.preview(definition);
        var cells = new java.util.HashMap<BlockPos, net.minecraft.world.level.block.state.BlockState>();
        for (int x=0;x<451;x++) for (int y=0;y<219;y++) for (int z=0;z<219;z++) {
            if (preview[x][y][z] == null) continue;
            var delta = new BlockPos(x-225,y-109,z-109);
            cells.put(delta,world.getBlockState(CENTER.offset(delta)));
        }
        var old = net.minecraft.world.level.block.Rotation.NONE;
        for (var turn : net.minecraft.world.level.block.Rotation.values()) {
            if (turn == net.minecraft.world.level.block.Rotation.NONE) continue;
            for (var delta : cells.keySet()) world.setBlock(CENTER.offset(delta.rotate(old)),net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(),18);
            var chunks = new java.util.HashSet<net.minecraft.world.level.ChunkPos>();
            var control = CENTER.offset(CONTROLLER.subtract(CENTER).rotate(turn));
            for (var cell : cells.entrySet()) {
                var pos = CENTER.offset(cell.getKey().rotate(turn));
                var chunk = new net.minecraft.world.level.ChunkPos(pos);
                if (chunks.add(chunk)) world.setChunkForced(chunk.x,chunk.z,true);
                if (!pos.equals(control)) world.setBlock(pos,cell.getValue(),18);
            }
            world.setBlockAndUpdate(control,definition.defaultBlockState());
            var m = (StellarVortexSpaceStationMachine) MetaMachine.getMachine(world,control);
            var front = turn.rotate(net.minecraft.core.Direction.NORTH);
            m.setFrontFacing(front);
            var lock = m.getPatternLock(); lock.lock();
            try {
                check(m.checkPattern(),"rotation "+front+" at "+m.getMultiblockState().getPos());
                if (!m.isFormed()) m.onStructureFormed();
                check(StellarShell.placement(m).origin().equals(CENTER),"center "+front);
                var volumes = DraconicVolumes.of(world);
                volumes.track(m);
                volumes.update();
                var wing = CENTER.offset(new BlockPos(249,18,-12).rotate(turn));
                check(volumes.intersects(new AABB(wing)) && volumes.collision(wing,world.getBlockState(wing))!=null,"wing "+front);
                m.onStructureInvalid();
                var spare = control.offset(new BlockPos(8,0,0).rotate(turn));
                var casing = world.getBlockState(spare);
                world.setBlock(spare,net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(),18);
                check(!m.checkPattern(),"broken "+front);
                world.setBlock(spare,casing,18);
                check(m.checkPattern(),"repair "+front);
                System.out.println("SHORES rotated, wing and repair="+front);
            } finally { lock.unlock(); }
            old = turn;
        }
    }
    private static void check(boolean ok,String message) { if (!ok) throw new AssertionError(message); }
    private static void shot(Path dir, String name, Minecraft mc) throws Exception {
        try (var image = Screenshot.takeScreenshot(mc.getMainRenderTarget())) { image.writeToFile(dir.resolve(name + ".png")); }
    }
}
