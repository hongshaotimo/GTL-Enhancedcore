package com.gtl.enhancedcore.client.machineaudio;

import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IMultiController;
import com.gregtechceu.gtceu.api.sound.AutoReleasedSound;
import com.gregtechceu.gtceu.config.ConfigHolder;
import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.client.afterlight.Afterlight;
import com.gtl.enhancedcore.client.machineaudio.MachineVoices.Voice;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.sound.PlaySoundEvent;
import net.minecraftforge.client.event.sound.SoundEngineLoadEvent;
import net.minecraftforge.event.AddPackFindersEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.resource.PathPackResources;

/** Client-level index and bounded spatial mix. No packet, pattern, entity or chunk requests. */
@Mod.EventBusSubscriber(modid = GTLEnhancedcore.MOD_ID, value = Dist.CLIENT)
public final class MachineAudio {
    private static final ResourceLocation DRAGON = GTLEnhancedcore.id("draconic_ambience");
    private static final int LIMIT = 8;
    private static final Long2ObjectOpenHashMap<Emitter> SOURCES = new Long2ObjectOpenHashMap<>();
    private static final List<Emitter> CANDIDATES = new ArrayList<>();
    private static final List<Emitter> MIX = new ArrayList<>(LIMIT);
    private static final List<Emitter> LIVE = new ArrayList<>(LIMIT);
    private static final Comparator<Emitter> ORDER = Comparator
            .comparingDouble(Emitter::priority).reversed().thenComparingLong(e -> e.pos);
    private static ClientLevel world;
    private static int ticks;

    private MachineAudio() {}

    public static void attach(ClientLevel level, MetaMachine machine) {
        Minecraft mc = Minecraft.getInstance();
        if (!mc.isSameThread() || level != mc.level || !MachineVoices.eligible(machine)) return;
        if (world != level) {
            clear();
            world = level;
        }
        long pos = machine.getPos().asLong();
        Emitter old = SOURCES.get(pos);
        if (old != null) {
            if (old.machine == machine) return;
            remove(old);
        }
        SOURCES.put(pos, new Emitter(machine, pos));
    }

    public static void detach(ClientLevel level, MetaMachine machine) {
        if (world != level || !Minecraft.getInstance().isSameThread()) return;
        Emitter old = SOURCES.get(machine.getPos().asLong());
        if (old != null && old.machine == machine) {
            SOURCES.remove(old.pos);
            remove(old);
        }
    }

    private static void remove(Emitter source) {
        if (LIVE.remove(source)) source.close(Minecraft.getInstance().getSoundManager());
        MIX.remove(source);
        CANDIDATES.remove(source);
    }

    @SubscribeEvent
    public static void intercept(PlaySoundEvent event) {
        SoundInstance sound = event.getSound();
        // GT's recipe sounds are shared with tools and one-shots. Only retire its automatic
        // loops and the old periodic draconic bed, leaving actions and unrelated events alone.
        if ((sound instanceof AutoReleasedSound && sound.isLooping())
                || (sound != null && DRAGON.equals(sound.getLocation()))) event.setSound(null);
    }

    @SubscribeEvent
    public static void unload(LevelEvent.Unload event) {
        if (event.getLevel() == world) clear();
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        clear();
    }

    private static void clear() {
        silence();
        SOURCES.clear();
        world = null;
    }

    private static void silence() {
        if (!LIVE.isEmpty()) {
            var manager = Minecraft.getInstance().getSoundManager();
            for (var source : LIVE) source.close(manager);
        }
        LIVE.clear();
        MIX.clear();
        CANDIDATES.clear();
    }

    @Mod.EventBusSubscriber(modid = GTLEnhancedcore.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
    public static final class Reload {
        /** Forge groups base mod resources into one pack; do not depend on jar discovery order. */
        @SubscribeEvent
        public static void machinePack(AddPackFindersEvent event) {
            if (event.getPackType() != PackType.CLIENT_RESOURCES) return;
            var owner = ModList.get().getModFileById(GTLEnhancedcore.MOD_ID).getFile();
            var path = owner.findResource("resourcepacks", "machine_audio");
            event.addRepositorySource(consumer -> {
                var pack = Pack.readMetaAndCreate("gtle_machine_audio", Component.translatable("pack.gtl_enhancedcore.machines"),
                        true, key -> new PathPackResources(key, true, path), PackType.CLIENT_RESOURCES,
                        Pack.Position.TOP, PackSource.BUILT_IN);
                if (pack != null) consumer.accept(pack);
            });
        }

        @SubscribeEvent
        public static void reset(SoundEngineLoadEvent event) {
            Minecraft.getInstance().execute(() -> {
                silence();
                MachineVoices.clear();
            });
        }
    }

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || world == null) return;
        var mc = Minecraft.getInstance();
        if (world != mc.level) {
            clear();
            return;
        }
        if (mc.isPaused()) return;
        ++ticks;
        if (ticks % 80 == 0) SOURCES.values().removeIf(e -> !e.present(world));
        if (mc.player == null || Afterlight.showing() || !ConfigHolder.INSTANCE.machines.machineSounds
                || mc.options.getSoundSourceVolume(SoundSource.MASTER) <= 0
                || mc.options.getSoundSourceVolume(SoundSource.BLOCKS) <= 0) {
            if (!LIVE.isEmpty()) silence();
            return;
        }
        if (ticks % 3 == 0) plan(world, mc.gameRenderer.getMainCamera().getPosition());
        blend(mc.getSoundManager(), world.getGameTime());
    }

    private static void blend(SoundManager manager, long now) {
        // Hard stops take priority over release tails. Retiring voices still count against the cap.
        for (int i = LIVE.size() - 1; i >= 0; i--) {
            var e = LIVE.get(i);
            if (!e.present(world) || !MachineVoices.enabled(e.machine) || e.playing != e.voice
                    || (!MIX.contains(e) && e.gain <= .007F)) {
                e.close(manager);
                LIVE.remove(i);
            }
        }
        for (var e : MIX) {
            if (LIVE.size() == LIMIT) break;
            if (!LIVE.contains(e) && e.present(world) && MachineVoices.enabled(e.machine)
                    && MachineVoices.working(e.machine)) {
                e.playing = e.voice;
                LIVE.add(e);
            }
        }
        for (var e : LIVE) e.update(manager, now, MIX.contains(e) && MachineVoices.working(e.machine));
    }

    /** Plan independently of OpenAL so the same selection can be inspected under a muted client. */
    static List<Emitter> plan(ClientLevel level, Vec3 ear) {
        MIX.clear();
        CANDIDATES.clear();
        for (var e : SOURCES.values()) {
            double distance = e.machine.getPos().distToCenterSqr(ear);
            if (distance > (e.multi ? 512 * 512 : 18 * 18) || !e.present(level)
                    || !MachineVoices.enabled(e.machine) || !MachineVoices.working(e.machine)) continue;
            e.voice = MachineVoices.resolve(e.machine, e.family);
            if (e.voice.event() == null) continue;
            if (e.field == null) e.field = new MachineField();
            float distanceGain = e.field.gain(e.machine, ear, e.multi ? e.voice.reach() : 18);
            if (distanceGain < .025F) continue;
            e.target = distanceGain * (e.multi ? .56F : .43F);
            CANDIDATES.add(e);
        }
        CANDIDATES.sort(ORDER);
        double power = 0;
        for (var e : CANDIDATES) {
            int same = 0;
            for (var other : MIX) if (e.voice.sample().equals(other.voice.sample())) ++same;
            if (same >= 2) continue;
            if (same == 1) e.target *= .55F;
            MIX.add(e);
            power += e.target * e.target;
            if (MIX.size() == LIMIT) break;
        }
        float trim = (float) Math.min(1, .65 / Math.sqrt(Math.max(.001, power)));
        for (var e : MIX) e.target *= trim;
        CANDIDATES.clear();
        return MIX;
    }

    static final class Emitter {
        final MetaMachine machine;
        final long pos;
        final String family;
        final boolean multi;
        MachineField field;
        Voice voice, playing;
        float target, gain;
        private int retry;
        private Channel loop;
        private Channel hit, decay;
        private PressCues clock;

        Emitter(MetaMachine machine, long pos) {
            this.machine = machine;
            this.pos = pos;
            this.family = MachineVoices.family(machine.getDefinition().getId().getPath());
            this.multi = machine instanceof IMultiController;
        }

        double priority() {
            return target * (playing == voice ? 1.22F : 1F);
        }

        boolean present(ClientLevel level) {
            var holder = machine.getHolder().self();
            if (holder.isRemoved() || holder.getLevel() != level) return false;
            var at = holder.getBlockPos();
            var chunk = level.getChunkSource().getChunkNow(at.getX() >> 4, at.getZ() >> 4);
            return chunk != null && chunk.getBlockEntities().get(at) == holder;
        }

        void update(SoundManager manager, long now, boolean selected) {
            gain += ((selected ? target : 0) - gain) * (selected ? .35F : .46F);
            if (selected && (loop == null || ticks >= retry)) {
                if (loop == null || !manager.isActive(loop)) {
                    if (loop != null) loop.end(manager);
                    loop = new Channel(playing.event(), MachineVoices.pitch(machine), true);
                    loop.move(field, gain);
                    manager.play(loop);
                }
                retry = ticks + 20;
            }
            if (loop != null) loop.move(field, gain);
            if (hit != null) {
                hit.move(field, gain * 1.19F);
                if (!manager.isActive(hit)) hit = null;
            }
            if (decay != null) {
                decay.move(field, gain * 1.19F);
                if (!manager.isActive(decay)) decay = null;
            }
            if (!selected) {
                if (clock != null) clock.reset();
                return;
            }
            if (!family.equals("mega_presser") && !family.equals("infinity_singularity_compressor")) return;
            if (clock == null) clock = new PressCues();
            String contact = clock.next(machine, family, now);
            if (contact != null) {
                var event = MachineVoices.find("cue_" + contact).event();
                if (event == null) return;
                // Leave the previous impact's natural tail under the latch or relief valve.
                if (decay != null) decay.end(manager);
                decay = hit;
                hit = new Channel(event, 1, false);
                hit.move(field, gain * 1.19F);
                manager.play(hit);
            }
        }

        void close(SoundManager manager) {
            if (loop != null) loop.end(manager);
            if (hit != null) hit.end(manager);
            if (decay != null) decay.end(manager);
            loop = hit = decay = null;
            playing = null;
            gain = 0;
            if (clock != null) clock.reset();
        }
    }

    private static final class Channel extends AbstractTickableSoundInstance {
        Channel(ResourceLocation event, float pitch, boolean loop) {
            super(net.minecraft.sounds.SoundEvent.createVariableRangeEvent(event), SoundSource.BLOCKS,
                    SoundInstance.createUnseededRandom());
            this.pitch = pitch;
            this.looping = loop;
            // Distance is evaluated at the nearest machine part; OpenAL still pans the mono image.
            attenuation = Attenuation.NONE;
        }

        void move(MachineField field, float gain) {
            x = field.x;
            y = field.y;
            z = field.z;
            volume = gain;
        }

        void end(SoundManager manager) {
            looping = false;
            stop();
            manager.stop(this);
        }

        @Override public void tick() {
            // One client tick updates the entire mix, independent of OpenAL's per-channel callbacks.
        }
    }
}
