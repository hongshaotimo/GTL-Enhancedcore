package com.gtl.enhancedcore.common.grid;

import com.gregtechceu.gtceu.api.machine.MetaMachine;
import java.math.BigInteger;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BiConsumer;
import org.slf4j.LoggerFactory;

/** Optional server-side API. Listeners receive a successful debit (+) or its explicit reversal (-). */
public final class GridInsights {
    private GridInsights() {}
    private static final CopyOnWriteArrayList<BiConsumer<MetaMachine, BigInteger>> LISTENERS =
            new CopyOnWriteArrayList<>();

    public static String customName(MetaMachine machine) {
        var profile = GridProfile.of(machine);
        return profile == null ? "" : profile.name;
    }

    public static boolean reserveBlocked(MetaMachine machine) {
        var profile = GridProfile.of(machine);
        return profile != null && profile.blocked();
    }

    public static void listen(BiConsumer<MetaMachine, BigInteger> listener) {
        LISTENERS.addIfAbsent(Objects.requireNonNull(listener));
    }

    public static void unlisten(BiConsumer<MetaMachine, BigInteger> listener) { LISTENERS.remove(listener); }

    static void notify(MetaMachine machine, BigInteger amount) {
        if (machine == null) return;
        for (var observer : LISTENERS) {
            try { observer.accept(machine, amount); }
            catch (RuntimeException fault) {
                LISTENERS.remove(observer);
                LoggerFactory.getLogger("GTLE/Grid").error("Disabled failing grid observer", fault);
            }
        }
    }
}
