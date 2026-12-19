package com.gtl.enhancedcore.common.machine;

import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine;
import com.gregtechceu.gtceu.api.machine.trait.MachineTrait;
import com.gtl.enhancedcore.common.config.MachineOverrideConfig;
import com.gtl.enhancedcore.common.structure.StructurePatterns;
import com.lowdragmc.lowdraglib.syncdata.annotation.DescSynced;
import com.lowdragmc.lowdraglib.syncdata.field.ManagedFieldHolder;
import java.io.IOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import net.minecraft.resources.ResourceLocation;

/** Descriptor only. The active Q4 controller never persists or consumes anything through this clock. */
public final class Spq4Presentation extends MachineTrait {
    public static final ResourceLocation ID = new ResourceLocation("gtceu", "super_particle_collider");
    public static final long NONE = Long.MIN_VALUE;
    public static final int PERIOD = 147, RENEW = 12, ATTACK = 5, RELEASE = 10;
    public static final int X = 62, Y = 27, Z = 138;
    public static final int W = 131, H = 55, D = 139;
    private static final String SOURCE = "/data/gtl_enhancedcore/structures/gtl/super_particle_collider.pattern.gz";
    private static final String SOURCE_SHA = "58e170d61aaf96637ef3be3c57ed5190f3776a8f44ee28d4a3d41e188f629284";
    private static final ManagedFieldHolder FIELDS = new ManagedFieldHolder(Spq4Presentation.class);

    @DescSynced private long start = NONE, paid = NONE;
    @DescSynced private int formation;
    private long advanced = NONE;

    public interface Access { Spq4Presentation enhanced$spq4Presentation(); }

    public Spq4Presentation(WorkableMultiblockMachine machine) { super(machine); }
    @Override public ManagedFieldHolder getFieldHolder() { return FIELDS; }

    public static boolean target(ResourceLocation id) { return ID.equals(id); }
    public static boolean enabled() { return MachineOverrideConfig.current().replaceOriginalStructures() && Geometry.PRESENT; }
    public static boolean selected(MultiblockControllerMachine machine) {
        return target(machine.getDefinition().getId()) && enabled() && StructurePatterns.usesReplacement(machine.getDefinition());
    }

    private static final class Geometry {
        static final boolean PRESENT = isQ4();
        private static boolean isQ4() {
            // The retired same-dimension production and true Q4 grids must not share attached artwork.
            try (var in = Spq4Presentation.class.getResourceAsStream(SOURCE)) {
                if (in == null) return false;
                var data = in.readNBytes(1_048_577);
                return data.length <= 1_048_576 && SOURCE_SHA.equals(HexFormat.of().formatHex(
                        MessageDigest.getInstance("SHA-256").digest(data)));
            } catch (IOException | NoSuchAlgorithmException ex) {
                return false;
            }
        }
    }

    public static Spq4Presentation of(WorkableMultiblockMachine machine) {
        return machine instanceof Access access ? access.enhanced$spq4Presentation() : null;
    }
    public long start() { return start; }
    public long paid() { return paid; }
    public int formation() { return formation; }

    public void formed() {
        clear();
        formation++;
    }
    public void clear() { start = paid = advanced = NONE; }

    public static void stop(MetaMachine machine) {
        if (!(machine instanceof WorkableMultiblockMachine m) || !target(m.getDefinition().getId())
                || m.getLevel() == null || m.isRemote()) return;
        var self = of(m);
        if (self != null && self.paid != NONE) self.start = self.paid = NONE; // retain same-tick dedup until the next formation
    }

    /** Reached only after success advanced work in the native recipe engine, ADD or Galaxy. */
    public static void paidAdvance(MetaMachine machine) {
        if (!(machine instanceof WorkableMultiblockMachine m) || !target(m.getDefinition().getId())
                || m.getLevel() == null || m.isRemote() || !m.isFormed() || !selected(m)) return;
        var self = of(m);
        if (self == null) return;
        long now = m.getLevel().getGameTime();
        if (now == self.advanced) return; // multiple engines/jobs at the same server tick: one visual renewal
        long old = self.start;
        if (old == NONE || now < self.advanced) {
            self.start = now;
        } else if (now - old >= PERIOD) {
            self.start = self.advanced >= now - RENEW && now - old < PERIOD + RENEW
                    ? old + PERIOD : now;
        }
        self.advanced = now;
        if (old != self.start || self.paid == NONE || now < self.paid || now - self.paid >= 4) self.paid = now;
    }
}
