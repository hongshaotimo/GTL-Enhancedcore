package com.gtl.enhancedcore.client.renderer;

import com.gregtechceu.gtceu.common.data.GTBlocks;
import com.gtl.enhancedcore.common.machine.FactoryPresentation;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.LightLayer;

/** Local-only clocks for WFC-1 and GH-A1. This code never alters a greenhouse's native light field. */
final class OrbitalStationMotion {
    record Pose(int mode, float frame, float gain) {}
    private static final Pose REST = new Pose(0, 0, 1);
    private long probe = Long.MIN_VALUE, lastPulse = FactoryPresentation.NO_PULSE;
    private double time = Double.NaN, phase, gain, hold = Double.NEGATIVE_INFINITY;
    private boolean enoughSky;

    void reset(long pulse) {
        phase = gain = 0;
        hold = Double.NEGATIVE_INFINITY;
        time = Double.NaN;
        lastPulse = pulse;
    }

    Pose sampler(long tick, float partial, boolean allow, boolean working, long pulse) {
        if (!allow) {
            reset(pulse);
            return REST;
        }
        double now = tick + (double) partial;
        double dt = delta(now);
        boolean fresh = pulse != lastPulse && pulse != FactoryPresentation.NO_PULSE
                && pulse >= tick - 12 && pulse <= tick + 6;
        lastPulse = pulse;
        if (working || fresh) hold = now + 12.;
        if (now <= hold) {
            phase = (phase + dt) % 160.;
            return new Pose(1, sample(phase), 1);
        }
        // Do not show a fake operating light during the visual return.
        phase = phase <= 80. ? Math.max(0., phase - 4. * dt) : phase + 4. * dt;
        if (phase >= 160.) phase = 0.;
        return new Pose(0, sample(phase), 1);
    }

    Pose greenhouse(long tick, float partial, boolean effects, boolean working, boolean idle) {
        return process(tick, partial, effects, working, idle, 24.);
    }

    Pose chemical(long tick, float partial, boolean effects, boolean working, boolean idle) {
        return process(tick, partial, effects, working, idle, 18.);
    }

    private Pose process(long tick, float partial, boolean effects, boolean working, boolean idle, double parkTicks) {
        if (!effects) {
            reset(FactoryPresentation.NO_PULSE);
            return REST;
        }
        double now = tick + (double) partial;
        double dt = delta(now);
        if (working) hold = now + 2.;
        if (working) {
            gain = Math.min(1., gain + dt / 4.);
            phase = (phase + dt) % 160.;
        } else if (idle && now <= hold) {
            phase = (phase + dt) % 160.;
        } else {
            gain = Math.max(0., gain - dt / parkTicks);
            if (gain == 0.) phase = 0.;
        }
        // Show only the machinery pose during the ramp or coast. Dew and
        // operation lamps require real work and native-equivalent sky light.
        int mode = working && gain == 1. ? 1 : 0;
        return new Pose(mode, sample(phase), (float) gain);
    }

    private double delta(double now) {
        if (Double.isFinite(time) && now < time - 1.) reset(FactoryPresentation.NO_PULSE);
        double dt = Double.isFinite(time) ? Math.max(0., now - time) : 0.;
        time = Double.isFinite(time) ? Math.max(now, time) : now;
        return dt;
    }

    private static float sample(double phase) {
        return Math.min((float) (phase * 1.2), Math.nextDown(192f));
    }

    /** GTLCore 1.2.3.4 scans a world-axis 32-point cross, NOT the oriented shell. */
    boolean greenhouseSky(ClientLevel level, BlockPos origin) {
        long tick = level.getGameTime();
        if (probe == tick) return enoughSky;
        probe = tick;
        enoughSky = false;
        int minimum = 15;
        var glass = GTBlocks.CASING_TEMPERED_GLASS.get();
        int skyDarken = level.getSkyDarken();
        var pos = new BlockPos.MutableBlockPos();
        for (int x = -3; x <= 3; x++) for (int z = -3; z <= 3; z++) {
            if (x == 0 && z == 0 || Math.abs(x) > 1 && Math.abs(z) > 1) continue;
            pos.set(origin.getX() + x, origin.getY() + 2, origin.getZ() + z);
            if (!level.hasChunkAt(pos)) return false;
            if (level.getBlockState(pos).is(glass)) {
                pos.set(pos.getX(), pos.getY() + 1, pos.getZ());
                minimum = Math.min(minimum, level.getBrightness(LightLayer.SKY, pos) - skyDarken);
            }
        }
        return enoughSky = minimum >= 13;
    }
}
