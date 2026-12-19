package com.gtl.enhancedcore;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.ConcurrentModificationException;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.StreamSupport;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.loading.moddiscovery.ModAnnotation.EnumHolder;

/** Replays the conflicting interleaving without scheduling threads or launching Forge. */
final class ModernFixScanDataRegression {
    private static int assertions;

    static int run() throws ReflectiveOperationException {
        assertions = 0;
        Method guard = Class.forName("com.gtl.enhancedcore.mixin.modernfix.ModFileScanDataCompactorMixin")
                .getDeclaredMethod("gtl$canTrimAnnotationList", ArrayList.class, Map.Entry.class);
        guard.setAccessible(true);

        // Even when capacity == size, trimToSize changes the modCount of an already bound stream.
        var control = new ArrayList<>(List.of("CLIENT"));
        var reader = control.spliterator();
        reader.getExactSizeIfKnown();
        control.trimToSize();
        try {
            reader.forEachRemaining(value -> {});
            throw new AssertionError("unguarded trim failed to reproduce concurrent modification");
        } catch (ConcurrentModificationException expected) {
            assertions++;
        }

        var client = new EnumHolder("Lnet/minecraftforge/api/distmarker/Dist;", "CLIENT");
        var server = new EnumHolder("Lnet/minecraftforge/api/distmarker/Dist;", "DEDICATED_SERVER");
        readSides(guard, List.of(client), EnumSet.of(Dist.CLIENT));
        readSides(guard, List.of(server), EnumSet.of(Dist.DEDICATED_SERVER));
        readSides(guard, List.of(server, client), EnumSet.allOf(Dist.class));
        check(canTrim(guard, "other", new ArrayList<>(List.of(client))), "unrelated annotation key");
        check(canTrim(guard, "value", new ArrayList<>(List.of(new EnumHolder("Lother/Dist;", "CLIENT")))),
                "unrelated enum");
        check(canTrim(guard, "value", new ArrayList<>(List.of("CLIENT"))), "string array");
        check(canTrim(guard, "value", new ArrayList<>()), "untyped empty array");
        return assertions;
    }

    private static void readSides(Method guard, List<EnumHolder> expected, EnumSet<Dist> sides)
            throws ReflectiveOperationException {
        var values = new ArrayList<>(expected);
        var source = Map.of("value", values);
        var cursor = source.get("value").spliterator();
        cursor.getExactSizeIfKnown();
        if (canTrim(guard, "value", values)) values.trimToSize();
        var actual = StreamSupport.stream(cursor, false)
                .map(holder -> Dist.valueOf(holder.getValue()))
                .collect(Collectors.toCollection(() -> EnumSet.noneOf(Dist.class)));
        check(actual.equals(sides), "wrong subscriber sides");
        check(source.get("value") == values && values.equals(expected), "changed annotation data");
    }

    private static boolean canTrim(Method guard, String key, ArrayList<?> values) throws ReflectiveOperationException {
        return (boolean) guard.invoke(null, values, Map.entry(key, values));
    }

    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
        assertions++;
    }

    public static void main(String[] args) throws ReflectiveOperationException {
        System.out.println("ModernFix scan data: " + run() + " assertions passed");
    }
}
