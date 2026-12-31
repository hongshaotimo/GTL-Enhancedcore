package com.gtl.enhancedcore.common.acv;

import com.google.gson.JsonParser;
import com.gregtechceu.gtceu.api.pattern.Predicates;
import com.gregtechceu.gtceu.api.pattern.TraceabilityPredicate;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.registries.ForgeRegistries;
import org.gtlcore.gtlcore.integration.terminal.StableBlockCandidates;

import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Objects;

/** The compact ADD controller uses GT heating coils. Only the first construction candidate is ACV-specific. */
public final class Acv1Coils {
    public static final ResourceLocation ID = new ResourceLocation("gtladditions", "arcane_cache_vault");

    private Acv1Coils() {}

    private static ResourceLocation preview() {
        try (var in = Objects.requireNonNull(Acv1Coils.class.getResourceAsStream(
                "/data/gtl_enhancedcore/structures/acv1/coil-performance.json"));
             var reader = new InputStreamReader(in, StandardCharsets.UTF_8)) {
            var rule = JsonParser.parseReader(reader).getAsJsonObject();
            if (!ID.toString().equals(rule.get("machine").getAsString())
                    || !"T".equals(rule.get("symbol").getAsString()) || rule.get("count").getAsInt() != 48
                    || !"heatingCoils".equals(rule.get("mode").getAsString())
                    || !"CoilType".equals(rule.get("contextKey").getAsString())) {
                throw new IllegalStateException("Unexpected ACV-1 coil contract");
            }
            return new ResourceLocation(rule.get("preview").getAsString());
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
    }

    public static TraceabilityPredicate make() {
        // This factory creates a fresh predicate. Its match writes the installed ICoilType
        // and rejects mixed coils, including two different materials at the same temperature.
        var coils = Predicates.heatingCoils();
        var primary = ForgeRegistries.BLOCKS.getValue(preview());
        var selector = coils.common.getFirst();
        var original = selector.candidates;
        selector.candidates = StableBlockCandidates.mark(() -> {
            var choices = original.get().clone();
            Arrays.sort(choices, Comparator.comparing(info -> info.getBlockState().getBlock() != primary));
            return choices;
        });
        return coils;
    }
}
