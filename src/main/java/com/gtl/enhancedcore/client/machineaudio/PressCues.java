package com.gtl.enhancedcore.client.machineaudio;

import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gtl.enhancedcore.common.machine.InfinitySingularityCompressorMachine;
import java.lang.reflect.Method;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;

/** Travel is supplied by the visual clocks, independently of audio pitch and channel start time. */
final class PressCues {
    private static final int[] CONTACT = {49, 75, 98, 198, 207, 230, 320, 358};
    private static final String[] SOUND = {"intake", "stroke", "lock", "lock", "crush", "unload", "return", "lock"};
    private int last = -1;
    private long entered = Long.MIN_VALUE;

    void reset() {
        last = -1;
        entered = Long.MIN_VALUE;
    }

    String next(MetaMachine machine, String family, long tick) {
        if (machine instanceof InfinitySingularityCompressorMachine compressor) {
            long start = compressor.pressStart();
            if (start == InfinitySingularityCompressorMachine.IDLE || start > tick) {
                reset();
                return null;
            }
            return cross(Math.floorMod(tick - start, 400), true);
        }
        if (!family.equals("mega_presser")) return null;
        if (entered == Long.MIN_VALUE) entered = tick;
        int frame = Ram.frame(machine.getLevel(), machine.getPos());
        return cross(frame <= 0 ? (int) ((tick - entered) % 80) : frame % 80, false);
    }

    String cross(int now, boolean sixFace) {
        int prev = last;
        last = now;
        // Don't replay missed blows when the listener enters range or the server corrects the clock.
        if (prev < 0 || now <= prev || now - prev > 5) return null;
        if (!sixFace) return prev < 78 && now >= 78 ? "stroke" : null;
        for (int i = 0; i < CONTACT.length; i++) {
            if (prev < CONTACT[i] && now >= CONTACT[i]) return SOUND[i];
        }
        return null;
    }

    /** Some installations use the conventional press without the optional MPR-1 animation. */
    private static final class Ram {
        private static final Method FRAME = hook();

        private static Method hook() {
            try {
                return Class.forName("com.gtl.enhancedcore.common.mpr.Mpr1Site")
                        .getMethod("frame", Level.class, BlockPos.class, float.class);
            } catch (ClassNotFoundException | NoSuchMethodException absent) {
                return null;
            }
        }

        static int frame(Level level, BlockPos pos) {
            if (FRAME == null) return 0;
            try {
                return ((Float) FRAME.invoke(null, level, pos, 0F)).intValue();
            } catch (ReflectiveOperationException ex) {
                throw new IllegalStateException("Failed to read press travel", ex);
            }
        }
    }
}
