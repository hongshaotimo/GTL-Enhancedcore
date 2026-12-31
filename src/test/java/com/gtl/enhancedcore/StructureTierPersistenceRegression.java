package com.gtl.enhancedcore;

import java.io.IOException;
import java.util.List;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.ClassNode;

/** A drop carries upgrade data separately. It cannot prove that a chunk save includes the trait. */
final class StructureTierPersistenceRegression {
    private static final String TRAIT = "Lcom/gtladd/gtladditions/common/machine/trait/StructureTierTrait;";
    private static final String ANNOTATION = "Lcom/lowdragmc/lowdraglib/syncdata/annotation/";

    static int run() throws IOException {
        int checks = 0;
        for (String controller : List.of("ore/OreCenterMachine", "NanoForgeSeriesMachine",
                "FusionSeriesMachine", "CompressedFusionSeriesMachine")) {
            var node = new ClassNode();
            // Inspect compiled fields without initializing GTCEu or the Minecraft registries.
            try (var in = StructureTierPersistenceRegression.class.getResourceAsStream(
                    "common/machine/" + controller + ".class")) {
                if (in == null) throw new AssertionError("Missing controller " + controller);
                new ClassReader(in).accept(node, ClassReader.SKIP_CODE | ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
            }
            var field = node.fields.stream().filter(f -> f.name.equals("tiers") && f.desc.equals(TRAIT))
                    .findFirst().orElseThrow(() -> new AssertionError(controller + " lost its tiers save key"));
            for (String name : List.of("Persisted", "DescSynced")) {
                if (field.visibleAnnotations == null || field.visibleAnnotations.stream()
                        .noneMatch(a -> a.desc.equals(ANNOTATION + name + ";"))) {
                    throw new AssertionError(controller + ".tiers is missing @" + name);
                }
                checks++;
            }
        }
        return checks;
    }
}
