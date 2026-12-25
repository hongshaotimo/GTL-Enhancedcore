package com.gtl.enhancedcore.common.structure;

import com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gtl.enhancedcore.common.config.MachineOverrideConfig;
import com.gtl.enhancedcore.common.machine.EicV1Presentation;
import com.gtl.enhancedcore.common.machine.FactoryPresentation;
import com.gtl.enhancedcore.common.machine.LargeFurnaceMachine;
import com.gtl.enhancedcore.common.structure.DraconicModel.Placement;
import com.gtl.enhancedcore.mixin.gtceu.BlockPatternAccessor;
import java.util.Locale;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;

/** Placement and one analytical clock shared by factory attachments and air contacts. */
public enum FactoryFittings {
    ALLOY(80,12,6,9), GAS(100,14,10,14), WOOD(110,18,12,16),
    ASSEMBLY(100), CRACKER(100), DESULFURIZER(100), SAMPLER(160),
    MEGA_ALLOY(120,20,9,0), BLAST(160,12,5,18), NEUTRON(120,10,6,0),
    LOCK(0), IMPLOSION(0);

    private final int period, hold, ramp, stop;
    FactoryFittings(int period) { this(period, 7, 0, 0); }
    FactoryFittings(int period, int hold, int ramp, int stop) {
        this.period = period;
        this.hold = hold;
        this.ramp = ramp;
        this.stop = stop;
    }

    public static FactoryFittings of(ResourceLocation id) {
        if (FactoryPresentation.SMELTER.equals(id)) return ALLOY;
        if (FactoryPresentation.GAS.equals(id)) return GAS;
        if (FactoryPresentation.WOOD.equals(id)) return WOOD;
        if (FactoryPresentation.SAMPLER.equals(id)) return SAMPLER;
        if (FourthBatchPatterns.NCF.equals(id)) return NEUTRON;
        if (FourthBatchPatterns.MABS.equals(id)) return MEGA_ALLOY;
        if (FourthBatchPatterns.MBF.equals(id)) return BLAST;
        if (DesulfurizerDs01.ID.equals(id)) return DESULFURIZER;
        if (LargeCrackerLr01.ID.equals(id)) return CRACKER;
        if (AssemblyLineK1.ID.equals(id)) return null; // ASL-1 owns its own physically sampled contacts
        if (EicV1Structure.target(id)) return IMPLOSION;
        return null;
    }

    public record Travel(double phase, float gain) {
        public static final Travel PARK = new Travel(0, 0);
        public float frame(int keys) {
            return Math.min(Math.nextDown((float)keys), (float)phase * keys);
        }
    }

    /** Preserve the angle when the next paid packet is accepted. Integrate only from that packet. */
    public Travel sample(double base, float initial, long pulse, long tick, float partial) {
        if (pulse == Long.MIN_VALUE || tick < pulse || period == 0) return new Travel(base, 0);
        double elapsed = tick - pulse + (double)partial;
        double drive = Math.min(elapsed, hold);
        double released = elapsed - drive;
        double at = base * period + drive;
        double gain;
        if (ramp != 0) {
            double attack = Math.min(drive, ramp * (1-initial));
            double peak = Math.min(1, initial + attack / ramp);
            gain = stop > 0 ? Math.max(0, peak - released / stop) : released == 0 ? peak : 0;
            if (this == GAS || this == WOOD) {
                double coast = Math.min(peak * stop, released);
                at = base * period + attack * (initial + peak) * .5 + (drive-attack) * peak
                        + coast * (peak + gain) * .5;
            } else if (this == ALLOY) {
                at = Math.floorMod(tick, period) + partial;
            } else if (this == BLAST && gain == 0) at = 0;
        } else {
            // Finish the stroke after the last batch. The sample arm parks by the shorter path.
            at %= period;
            if (released > 0) {
                if (this == SAMPLER && at <= period * .5) at = Math.max(0, at - released * 4);
                else at = Math.min(period, at + released * 4);
            }
            gain = released == 0 || at > 0 && at < period ? 1 : 0;
        }
        return new Travel((at % period) / period, (float)gain);
    }

    Travel travel(WorkableMultiblockMachine m, long now) {
        if (this == LOCK) return Travel.PARK;
        if (this == IMPLOSION) {
            var clock = EicV1Presentation.of(m);
            if (clock == null || clock.start() == EicV1Presentation.NONE || now < clock.start()
                    || clock.paid() < clock.start() || now - clock.start() >= EicV1Presentation.PERIOD)
                return Travel.PARK;
            return new Travel((now - clock.start()) / (double)EicV1Presentation.PERIOD, 1);
        }
        var clock = FactoryPresentation.of(m);
        return clock == null ? Travel.PARK : clock.travel(this, now, 0);
    }

    int stage(WorkableMultiblockMachine m) {
        if (this == LOCK) return m instanceof LargeFurnaceMachine ? 1 : 0;
        if (!MachineOverrideConfig.current().replaceOriginalStructures()) return 0;
        if (this == IMPLOSION) return EicV1Structure.selected(m) && EicV1Presentation.of(m) != null ? 1 : 0;
        var clock = FactoryPresentation.of(m);
        if (clock == null) return 0;
        if (this == ASSEMBLY) return AssemblyLineK1.enabled(m) ? clock.assemblyInputs() : 0;
        boolean active = switch (this) {
            case MEGA_ALLOY -> FourthBatchPatterns.matches(m,23,19,23,11,2,19);
            case BLAST -> FourthBatchPatterns.matches(m,43,34,39,21,2,37);
            case NEUTRON -> FourthBatchPatterns.matches(m,23,21,21,11,1,20);
            default -> StructurePatterns.usesReplacement(m.getDefinition());
        };
        return active ? 1 : 0;
    }

    String mesh(String path, int stage) {
        return switch (this) {
            case LOCK -> "large_furnace_lock";
            case ASSEMBLY -> String.format(Locale.ROOT, "assembly_line_alk1_i%02d", stage);
            case CRACKER -> "large_cracker_lr01";
            case DESULFURIZER -> "desulfurizer_ds01";
            case IMPLOSION -> "electric_implosion_compressor_eicv1";
            case NEUTRON -> "neutron_control_factory_sq1";
            default -> path;
        };
    }

    public Placement placement(MultiblockControllerMachine m) {
        return switch (this) {
            case MEGA_ALLOY, BLAST, SAMPLER -> Placement.patternAxes(m);
            case NEUTRON -> Placement.ofPatternOrigin(m);
            case CRACKER -> LargeCrackerLr01.placement(m);
            case DESULFURIZER -> DesulfurizerDs01.placement(m);
            case ASSEMBLY -> AssemblyLineK1.placement(m);
            case IMPLOSION -> EicV1Structure.placement(m);
            default -> {
                var base = Placement.ofPatternOrigin(m);
                var origin = base.origin();
                if (this == GAS) {
                    var c = ((BlockPatternAccessor)m.getPattern()).enhanced$getCenterOffset();
                    origin = BlockPos.of(base.pos(c[0] - 6, 1 - c[1], c[2] - 7));
                }
                yield new Placement(origin, base.x().multiply(-1), base.y(), base.z());
            }
        };
    }
}
