package com.gtl.enhancedcore.audit;

import com.google.gson.GsonBuilder;
import com.gregtechceu.gtceu.api.machine.IMachineBlockEntity;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.WorkableTieredMachine;
import com.gregtechceu.gtceu.api.machine.feature.IRecipeLogicMachine;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IMultiController;
import com.gregtechceu.gtceu.api.machine.trait.RecipeLogic;
import com.gregtechceu.gtceu.api.pattern.BlockPattern;
import com.gregtechceu.gtceu.api.pattern.TraceabilityPredicate;
import com.gregtechceu.gtceu.api.pattern.util.RelativeDirection;
import com.gregtechceu.gtceu.api.registry.GTRegistries;
import com.gregtechceu.gtceu.api.sound.AutoReleasedSound;
import com.gregtechceu.gtceu.common.data.GTSoundEntries;
import com.gtl.enhancedcore.client.machineaudio.MachineAudio;
import com.gtl.enhancedcore.mixin.gtceu.BlockPatternAccessor;
import com.mojang.blaze3d.audio.OggAudioStream;
import java.io.*;
import java.lang.reflect.*;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.sound.PlaySoundEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

/** Isolated only. The real client and its event bus stay muted, even for the dry mix. */
@Mod("enhancedcore_audit")
public final class MachineAudioChecks {
    private static final String WORLD = "machinery";
    private static final String PACKAGE = "com.gtl.enhancedcore.client.machineaudio.";
    private static final BlockPos AT = new BlockPos(8, 96, 8);
    private static final String[] ROW = {"electric_furnace", "electric_furnace", "electric_furnace", "electric_furnace",
            "wiremill", "macerator", "assembler", "bender", "centrifuge", "mixer", "cutter", "compressor"};
    private static final Map<String, Object> results = new LinkedHashMap<>();
    private static final List<String> failures = Collections.synchronizedList(new ArrayList<>());
    private static final List<String> submitted = new ArrayList<>();
    private static volatile boolean stopped, ready, finished;
    private static volatile int step;
    private static int state, serverAge, seen, cancelled, wait, timeout, pauseOutput;
    private static volatile int prod;
    private static Path dir;
    private static Method plan, blend, silence;
    private static Field registry;
    private static boolean tapping;

    public MachineAudioChecks() {
        if (!Boolean.getBoolean("gtl.enhancedcore.machineAudioAudit")) return;
        MinecraftForge.EVENT_BUS.addListener(EventPriority.LOWEST, this::client);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.LOWEST, this::observe);
        MinecraftForge.EVENT_BUS.addListener(this::server);
        MinecraftForge.EVENT_BUS.addListener(this::stopped);
    }

    private void stopped(ServerStoppedEvent event) { stopped = true; }

    private static Method method(Class<?> type, String name, Class<?>... args) throws Exception {
        var m = type.getDeclaredMethod(name, args);
        m.setAccessible(true);
        return m;
    }

    private static Field field(Class<?> type, String name) throws Exception {
        var f = type.getDeclaredField(name);
        f.setAccessible(true);
        return f;
    }

    private static void check(boolean ok, String error) {
        if (!ok) throw new AssertionError(error);
    }

    private static void error(Throwable t) {
        var msg = new StringWriter();
        t.printStackTrace(new PrintWriter(msg));
        failures.add(msg.toString());
        System.out.println("[machine-audit] " + msg);
    }

    private static void write(String name, Object data) throws IOException {
        Files.writeString(dir.resolve(name), new GsonBuilder().setPrettyPrinting().create().toJson(data));
    }

    private static void save() throws IOException {
        write("machine.json", Map.of("status", stopped && failures.isEmpty() ? "PASS" : "IN_PROGRESS_OR_FAILED",
                "errors", failures, "serverStopped", stopped, "events", results));
    }

    private static void muted(Minecraft mc) {
        for (var channel : List.of(SoundSource.MASTER, SoundSource.MUSIC, SoundSource.BLOCKS)) {
            check(mc.options.getSoundSourceVolume(channel) == 0F, "Silent instance required: " + channel);
        }
    }

    private void observe(PlaySoundEvent event) {
        var original = event.getOriginalSound();
        if (original instanceof AutoReleasedSound && original.isLooping()) {
            seen++;
            if (event.getSound() == null) cancelled++;
        }
        if (original != null && original.getLocation().getPath().startsWith("machine.")
                && original.getLocation().getNamespace().equals("gtl_enhancedcore")) {
            if (tapping) submitted.add(original.getLocation().getPath());
            else failures.add("Machine sound requested despite master zero");
            if (original.getSource() != SoundSource.BLOCKS) failures.add("Unexpected channel");
            event.setSound(null);
        }
    }

    private static void resources(Minecraft mc) throws Exception {
        var random = RandomSource.create(123);
        var paths = new TreeSet<ResourceLocation>();
        int total = 0;
        for (var id : mc.getSoundManager().getAvailableSounds()) {
            if (!id.getNamespace().equals("gtl_enhancedcore") || !id.getPath().startsWith("machine.")) continue;
            var entry = mc.getSoundManager().getSoundEvent(id);
            check(entry != null && entry.getWeight() > 0, id.toString());
            paths.add(entry.getSound(random).getPath());
            ++total;
        }
        for (int i = 1; i <= 3; i++) paths.add(new ResourceLocation("ad_astra:sounds/gravity/idle_" + i + ".ogg"));
        for (String id : List.of("milky_way_ring_spin", "pegasus_ring_spin", "tollan_ring_spin", "universe_ring_spin", "wormhole_idle"))
            paths.add(new ResourceLocation("sgjourney:sounds/" + id + ".ogg"));
        var files = new TreeMap<String, Object>();
        long frames = 0;
        for (var id : paths) {
            var res = mc.getResourceManager().getResourceOrThrow(id);
            byte[] raw;
            try (var stream = res.open()) { raw = stream.readAllBytes(); }
            String hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(raw));
            try (var sound = new OggAudioStream(new ByteArrayInputStream(raw))) {
                var format = sound.getFormat();
                var decoded = sound.readAll();
                int count = decoded.remaining() / format.getFrameSize();
                files.put(id.toString(), List.of(res.sourcePackId(), hash, format.getChannels(), format.getSampleRate(), count));
                if (format.getChannels() != 1 || format.getSampleRate() != 24000 || count <= 0)
                    failures.add("Unexpected provider " + id + " " + res.sourcePackId());
                frames += count;
            }
        }
        write("loaded.json", files);
        results.put("resources", List.of(total, paths.size(), frames));
        check(total >= 428 && paths.size() >= 372, "Missing sound definitions " + total + "/" + paths.size());
    }

    private static void inventory() throws Exception {
        Class<?> voices = Class.forName(PACKAGE + "MachineVoices");
        var family = method(voices, "family", String.class);
        var eligible = method(voices, "eligible", MetaMachine.class);
        var resolve = method(voices, "resolve", MetaMachine.class, String.class);
        var sample = method(Class.forName(PACKAGE + "MachineVoices$Voice"), "sample");
        var rows = new TreeMap<String, Object>();
        var owners = new HashMap<Object,String>();
        var problems = new TreeMap<String, Object>();
        int count = 0;
        for (var def : GTRegistries.MACHINES.values()) {
            var id = def.getId();
            var row = new TreeMap<String, Object>();
            rows.put(id.toString(), row);
            try {
                row.put("name", def.getBlock().getName().getString());
                var object = def.getBlockEntityType().create(BlockPos.ZERO, def.defaultBlockState());
                if (!(object instanceof IMachineBlockEntity entity)) continue;
                var machine = entity.getMetaMachine();
                row.put("class", machine.getClass().getName());
                row.put("multi", machine instanceof IMultiController);
                var names = new ArrayList<String>();
                var types = def.getRecipeTypes();
                if (types != null) for (var t : types) if (t != null) names.add(String.valueOf(t.registryName));
                row.put("types", names);
                String key = (String) family.invoke(null, id.getPath());
                row.put("family", key);
                if (!(boolean)eligible.invoke(null,machine)) continue;
                ++count;
                row.put("eligible", true);
                var voice = resolve.invoke(null, machine, key);
                var found = Objects.toString(sample.invoke(voice));
                row.put("sample", found);
                check(found.startsWith("gtl_enhancedcore:machine/") && !found.endsWith("/motor"), id + " " + found);
                var prior = owners.putIfAbsent(found,key);
                check(prior == null || prior.equals(key), key + " shares an unexpected sample with " + prior);
            } catch (Throwable t) {
                var cause = t.getCause() == null ? t : t.getCause();
                problems.put(id.toString(), cause + " " + cause.getStackTrace()[0]);
            }
        }
        write("machines.json", rows);
        write("issues.json", problems);
        results.put("machines", List.of(rows.size(), count, problems.size()));
        results.put("families", owners.size());
        check(problems.isEmpty(), "Registry lookup errors " + problems.size());
    }

    private static void directions() throws Exception {
        // Empty matrix to access GT's native offset function, without creating a machine pattern.
        var pattern = new BlockPattern(new TraceabilityPredicate[0][][], new RelativeDirection[]{
                RelativeDirection.LEFT, RelativeDirection.UP, RelativeDirection.FRONT}, new int[0][], new int[5]);
        var project = method(Class.forName(PACKAGE + "MachineField"), "project", BlockPos.class, int[].class,
                Direction.class, Direction.class, boolean.class);
        int count = 0;
        var mismatches = new ArrayList<String>();
        for (var f : Direction.values()) for (var u : Direction.Plane.HORIZONTAL) for (boolean mirror : new boolean[]{false,true}) {
            BlockPos expected = ((BlockPatternAccessor)pattern).enhanced$chamberOffset(3,9,-17,f,u,mirror);
            var point = project.invoke(null, BlockPos.ZERO, new int[]{3,9,-17}, f, u, mirror);
            if (!point.equals(expected)) mismatches.add(f+"/"+u+"/"+mirror+" "+point+" != "+expected);
            count++;
        }
        results.put("orientations", List.of(count, mismatches));
        if (!mismatches.isEmpty()) failures.add("Projection " + mismatches.size());
    }

    private static void clocks() throws Exception {
        Class<?> clock = Class.forName(PACKAGE + "PressCues");
        var make = clock.getDeclaredConstructor();
        make.setAccessible(true);
        var cross = method(clock, "cross", int.class, boolean.class);
        for (boolean six : new boolean[]{false, true}) {
            var instance = make.newInstance();
            var contacts = new TreeMap<Integer,String>();
            for (int t = 0; t < 400; t++) {
                String hit = (String) cross.invoke(instance, six ? t : t % 80, six);
                if (hit != null) contacts.put(t, hit);
            }
            results.put(six ? "sixFace" : "press", contacts);
            check(contacts.size() == (six ? 8 : 5), "Stroke count " + contacts);
            check(cross.invoke(make.newInstance(), six ? 207 : 78, six) == null, "Late entry");
        }
    }

    private static BlockPos spot(int at) { return AT.offset(at % 4, 0, at / 4); }

    private static int find(ClientLevel level, Vec3 ear) throws Exception {
        return ((List<?>) plan.invoke(null, level, ear)).size();
    }

    private static int dry(Minecraft mc) throws Exception {
        muted(mc);
        submitted.clear();
        tapping = true;
        try {
            blend.invoke(null, mc.getSoundManager(), mc.level.getGameTime());
            return submitted.size();
        } finally {
            silence.invoke(null);
            tapping = false;
        }
    }

    private static void checkMix(Minecraft mc) throws Exception {
        Vec3 ear = AT.getCenter().add(0, 1, -2);
        var level = mc.level;
        if (++timeout > 1400) throw new AssertionError("Client timeout, stage " + step);
        var block = MetaMachine.getMachine(level, AT);
        WorkableTieredMachine first = block instanceof WorkableTieredMachine machine ? machine : null;
        if (first != null && timeout % 40 == 0) {
            System.out.println("[machine-audit] " + step + " " + first.getRecipeLogic().getStatus() + " enabled "
                    + first.isWorkingEnabled() + " muffled " + first.isMuffled() + " index " + ((Map<?,?>) registry.get(null)).size()
                    + " plan " + find(level,ear));
        }
        switch (step) {
            case 2 -> {
                if (first == null || !first.getRecipeLogic().isWorking()) return;
                check(find(level, ear) == 1, "Furnace missing from 3D mix");
                check(dry(mc) == 1 && submitted.getFirst().equals("machine.electric_furnace"), "Live voice " + submitted);
                results.put("live", List.copyOf(submitted));
                check(find(level, ear.add(100,0,0)) == 0, "Far source");
                var sound = GTSoundEntries.MACERATOR.playAutoReleasedSound(() -> true, AT, true, 0, 1, 1);
                sound.release();
                check(seen > 0 && cancelled == seen, "Old auto loops " + seen + "/" + cancelled);
                step = 3;
            }
            case 4 -> {
                if (first == null || !first.isMuffled()) return;
                check(find(level, ear) == 0 && dry(mc) == 0, "Muffler leak");
                results.put("muffled", true);
                step = 5;
            }
            case 6 -> {
                if (first == null || first.isMuffled() || first.isWorkingEnabled()) return;
                check(find(level,ear) == 0, "Disabled leak");
                results.put("disabled", true);
                step = 7;
            }
            case 8 -> {
                if (first == null || !first.getRecipeLogic().isWorking() || find(level, ear) != 1 || prod <= pauseOutput) return;
                results.put("resumedOutput", prod);
                step = 9;
            }
            case 10 -> {
                if (first == null || first.getRecipeLogic().isWorking() || ++wait < 12) return;
                check(find(level,ear) == 0, "Power starvation leak");
                results.put("unpowered", first.getRecipeLogic().getStatus().toString());
                first.getRecipeLogic().setStatus(RecipeLogic.Status.WAITING);
                check(find(level,ear) == 0, "WAITING still selected");
                results.put("waitingControlled", true);
                wait = 0;
                pauseOutput = prod;
                step = 15;
            }
            case 16 -> {
                if (first == null || !first.getRecipeLogic().isWorking() || find(level,ear) != 1 || prod <= pauseOutput) return;
                results.put("powerRestored", prod);
                step = 11;
            }
            case 12 -> {
                if (MetaMachine.getMachine(level, spot(ROW.length-1)) == null || ++wait < 8) return;
                for (int i = 0; i < ROW.length; i++) {
                    var device = (IRecipeLogicMachine) MetaMachine.getMachine(level, spot(i));
                    device.getRecipeLogic().setStatus(RecipeLogic.Status.WORKING);
                }
                int size = find(level,ear);
                int channels = dry(mc);
                results.put("controlledMix", List.copyOf(submitted));
                check(size == 8 && channels == 8 && Collections.frequency(submitted, "machine.electric_furnace") <= 2,
                        "Unbounded or missing channels " + size + "/" + channels + " " + submitted);
                step = 13;
            }
            case 14 -> {
                if (first != null || MetaMachine.getMachine(level, spot(ROW.length-1)) != null) return;
                check(find(level, ear) == 0 && ((Map<?,?>)registry.get(null)).isEmpty(), "Detached source leak");
                results.put("removed", true);
                results.put("oldAutoLoops", List.of(cancelled,seen));
                check(cancelled == seen, "Duplicate original");
                finished = true;
            }
        }
    }

    private void server(TickEvent.ServerTickEvent event) {
        if (!ready || finished || event.phase != TickEvent.Phase.END || event.getServer().getPlayerList().getPlayers().isEmpty()) return;
        try {
            var player = event.getServer().getPlayerList().getPlayers().getFirst();
            var world = player.serverLevel();
            if (++serverAge > 1550) throw new AssertionError("Server timeout, stage " + step);
            if (step == 0) {
                player.getAbilities().flying = true;
                player.onUpdateAbilities();
                player.connection.teleport(8.5, 96.5, 4.5, 0, 12);
                player.setNoGravity(true);
                step = 1;
            }
            if (step == 1 && serverAge > 40) {
                var furnace = ForgeRegistries.BLOCKS.getValue(new ResourceLocation("gtceu:lv_electric_furnace"));
                check(furnace != null && furnace != Blocks.AIR, "LV furnace registry");
                world.setBlockAndUpdate(AT, furnace.defaultBlockState());
                var first = (WorkableTieredMachine) MetaMachine.getMachine(world, AT);
                first.energyContainer.addEnergy(32000);
                first.importItems.setStackInSlot(0, new ItemStack(Items.COBBLESTONE, 64));
                step = 2;
            }
            if ((step >= 2 && step < 12) || step == 15 || step == 16) {
                var device = (WorkableTieredMachine) MetaMachine.getMachine(world, AT);
                var output = device.exportItems.getStackInSlot(0);
                if (!output.isEmpty()) {
                    check(output.is(Items.STONE), "Unexpected smelting product " + output);
                    prod += output.getCount();
                    device.exportItems.setStackInSlot(0, ItemStack.EMPTY);
                }
                if (device.importItems.getStackInSlot(0).getCount() <= 8)
                    device.importItems.setStackInSlot(0, new ItemStack(Items.COBBLESTONE, 64));
                if (step < 9 || step >= 15) device.energyContainer.addEnergy(32000);
                if (serverAge % 80 == 0) System.out.println("[machine-audit] production " + device.getRecipeLogic().getStatus() + " " + prod);
                switch (step) {
                    case 3 -> { device.setMuffled(true); step = 4; }
                    case 5 -> { device.setMuffled(false); device.setWorkingEnabled(false); step = 6; }
                    case 7 -> { pauseOutput = prod; device.setWorkingEnabled(true); step = 8; }
                    case 9 -> { device.energyContainer.changeEnergy(-device.energyContainer.getEnergyStored()); step = 10; }
                    case 15 -> step = 16;
                    case 11 -> {
                        for (int i = 1; i < ROW.length; i++) {
                            var b = ForgeRegistries.BLOCKS.getValue(new ResourceLocation("gtceu:lv_" + ROW[i]));
                            check(b != null && b != Blocks.AIR, ROW[i]);
                            world.setBlockAndUpdate(spot(i), b.defaultBlockState());
                        }
                        step = 12;
                    }
                }
            }
            if (step == 13) {
                for (int i = 0; i < ROW.length; i++) world.setBlockAndUpdate(spot(i), Blocks.AIR.defaultBlockState());
                step = 14;
            }
        } catch (Throwable t) { error(t); finished = true; }
    }

    private void client(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || state == 4) return;
        var mc = Minecraft.getInstance();
        try {
            if (mc.getOverlay() != null) return;
            muted(mc);
            if (state == 0) {
                dir = mc.gameDirectory.toPath().toAbsolutePath().normalize();
                check(dir.getParent().equals(Path.of(System.getProperty("gtl.audit.projectRoot", "."), "_work/machine-sound-20261228").toAbsolutePath().normalize())
                        && Files.isRegularFile(dir.resolve("machine.marker")), "Only in marked isolated instance");
                if (mc.screen instanceof com.gtl.enhancedcore.client.gui.ChangelogScreen) {
                    mc.screen.onClose();
                    return;
                }
                if (!(mc.screen instanceof TitleScreen)) return;
                check(!Files.exists(dir.resolve("saves/" + WORLD)) && mc.getConnection() == null, "Fresh save");
                plan = method(MachineAudio.class, "plan", ClientLevel.class, Vec3.class);
                blend = method(MachineAudio.class, "blend", SoundManager.class, long.class);
                silence = method(MachineAudio.class, "silence");
                registry = field(MachineAudio.class, "SOURCES");
                results.put("masterMusicBlocks", List.of(0,0,0));
                resources(mc);
                clocks();
                directions();
                save();
                System.out.println("[machine-audit] assets " + results);
                var rules = new GameRules();
                rules.getRule(GameRules.RULE_DAYLIGHT).set(false,null);
                rules.getRule(GameRules.RULE_WEATHER_CYCLE).set(false,null);
                rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false,null);
                rules.getRule(GameRules.RULE_RANDOMTICKING).set(0,null);
                state = 1;
                mc.createWorldOpenFlows().createFreshLevel(WORLD, new LevelSettings("Machine audio", GameType.CREATIVE,
                        false, Difficulty.PEACEFUL, true, rules, WorldDataConfiguration.DEFAULT), new WorldOptions(20261228L, false, false),
                        r -> r.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions());
            } else if (state == 1 && mc.level != null && mc.player != null && mc.getSingleplayerServer() != null) {
                mc.setScreen(null);
                mc.options.pauseOnLostFocus = false;
                try { inventory(); } catch (Throwable t) { error(t); }
                save();
                System.out.println("[machine-audit] inventory " + results);
                state = 2;
                ready = true;
            } else if (state == 2) {
                try {
                    if (!finished) checkMix(mc);
                } catch (Throwable t) { error(t); finished = true; }
                if (finished) {
                    save();
                    state = 3;
                    mc.level.disconnect();
                    mc.clearLevel();
                    mc.setScreen(new TitleScreen());
                }
            } else if (state == 3 && stopped) {
                save();
                state = 4;
                mc.stop();
            }
        } catch (Throwable t) {
            error(t);
            try { if (dir != null && Files.isRegularFile(dir.resolve("machine.marker"))) save(); } catch (IOException ex) { error(ex); }
            state = 4;
            mc.stop();
        }
    }
}
