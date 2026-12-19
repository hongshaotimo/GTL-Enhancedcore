package com.gtl.enhancedcore;

import com.gtl.enhancedcore.common.machine.galaxy.GalaxyLinks;
import com.gtl.enhancedcore.common.config.GalaxyConnectionConfig;
import java.nio.file.Files;
import java.util.Set;

final class GalaxyConnectionCapacityRegression {
    static int run() throws Exception {
        int capacityChecks = torsionOverrides();
        for (boolean isolated : new boolean[]{false, true}) {
            check(GalaxyLinks.temporaryNativeModeAllowed(isolated) == !isolated,
                    "native stellar mode is available outside explicit IV isolation");
            capacityChecks++;
        }
        for (int arrays : new int[]{0, 1, 63}) {
            check(GalaxyLinks.connectionThreads(true, false, arrays, 1) == 10001,
                    "an unfinished station retains its finite native thread grant");
            capacityChecks++;
        }
        String modeMixin = Files.readString(java.nio.file.Path.of(
                "src/main/java/com/gtl/enhancedcore/mixin/gtladditions/GalaxyMutableModeMixin.java"));
        check(modeMixin.contains("GalaxyLinks.temporaryNativeModeAllowed(")
                        && modeMixin.contains("&& GalaxyLinks.crossRecipeEnabledByConnection(machine)")
                        && !modeMixin.contains("jobs.isEmpty()"),
                "transformed ADD mode follows actual connection and isolation gates");
        capacityChecks++;
        String scope = Files.readString(java.nio.file.Path.of(
                "src/main/java/com/gtl/enhancedcore/common/recipe/iv/IvMachineScope.java"));
        check(scope.contains("return grantGalaxyThreads(machine, batching(machine) ? upstreamBatchThreads(modifier) : nativeThreads(modifier))")
                        && scope.contains("return Math.max(1, mutable.getMultipleThreads())")
                        && scope.contains("return Math.max(1, gtlAdd.getMultipleThreads())"),
                "GTLCore gains stellar threads while ADD transformed getters are not granted twice");
        capacityChecks++;
        for (int arrays = 0; arrays <= 64; arrays++) {
            for (boolean active : new boolean[]{false, true}) {
                for (boolean modifier : new boolean[]{false, true}) {
                    boolean unlimited = active && arrays == 64;
                    check(GalaxyLinks.connectionProvidesUnlimitedCapacity(active, modifier, arrays) == unlimited,
                            "a full active station grants unlimited capacity with or without Omega");
                    for (int base : new int[]{1, 64, 128, 192, Integer.MAX_VALUE - 5}) {
                        int expected = !active ? base : unlimited ? Integer.MAX_VALUE
                                : (int)Math.min(Integer.MAX_VALUE, (long)base + 10_000);
                        check(GalaxyLinks.connectionThreads(active, modifier, arrays, base) == expected,
                                "finite bonus stacks with native Omega threads and preserves disconnect and saturation");
                        capacityChecks++;
                    }
                    capacityChecks++;
                }
            }
        }
        check(GalaxyLinks.ordinaryBatchBudget(17) == 170017, "ordinary finite budget adds exactly 10,000 lanes");
        check(GalaxyLinks.ordinaryBatchBudget(Long.MAX_VALUE) == Long.MAX_VALUE, "large budget cannot overflow");
        var ids = GalaxyConnectionConfig.parse("# allowlist\ngtceu:mage_assembler\ngtl_enhancedcore:large_furnace\n");
        check(ids.size() == 2 && ids.contains("gtceu:mage_assembler"), "allowlist keeps complete IDs");
        check(GalaxyConnectionConfig.parse("# deny all\n").isEmpty(), "empty allowlist denies every target");
        for (String invalid : new String[]{"mage_assembler", "*:machine", "GTCEU:mage_assembler", "gtceu:mage_assembler gtceu:qft"}) {
            boolean rejected = false;
            try { GalaxyConnectionConfig.parse(invalid); } catch (IllegalArgumentException expected) { rejected = true; }
            check(rejected, "incomplete, wildcard or combined IDs are rejected");
        }
        check(GalaxyConnectionConfig.defaults().contains("gtceu:mage_assembler")
                && !GalaxyConnectionConfig.defaults().contains("gtceu:primitive_blast_furnace"),
                "default scope follows enhanced support instead of every machine");
        // The universal joint factory joined the original 56 targets. Pin the namespace split as well.
        var defaults = GalaxyConnectionConfig.defaults();
        check(defaults.size() == 57 && defaults.stream().filter(id -> id.startsWith("gtceu:")).count() == 29
                        && defaults.stream().filter(id -> id.startsWith("gtladditions:")).count() == 7
                        && defaults.stream().filter(id -> id.startsWith("gtl_enhancedcore:")).count() == 21,
                "complete explicit supported default scope including the universal joint factory");
        check(GalaxyConnectionConfig.defaults().containsAll(Set.of(
                "gtl_enhancedcore:universal_joint_factory", "gtl_enhancedcore:industrial_steam_platform", "gtl_enhancedcore:causality_terminal",
                "gtl_enhancedcore:infinity_singularity_compressor", "gtl_enhancedcore:platinum_refining_matrix",
                "gtl_enhancedcore:void_constrained_mining_field", "gtl_enhancedcore:dragon_field_proliferation_core")),
                "previously omitted own electric controllers are explicitly configurable");
        check(GalaxyConnectionConfig.defaults().stream().noneMatch(id -> Set.of(
                "gtl_enhancedcore:weather_anchor",
                "gtl_enhancedcore:stellar_vortex_space_station", "gtl_enhancedcore:extreme_reactor",
                "gtl_enhancedcore:stellar_confinement_fusion_reactor").contains(id)),
                "no-input receivers, storage and source station are not targets");
        check(GalaxyConnectionConfig.parse(GalaxyConnectionConfig.defaultText()).equals(GalaxyConnectionConfig.defaults()),
                "generated template contains every supported default exactly");
        var file = Files.createTempDirectory("enhancedcore-galaxy-list-").resolve("galaxy_connections.txt");
        try {
            GalaxyConnectionConfig.ensureDefaultConfig(file);
            check(GalaxyConnectionConfig.parse(Files.readString(file)).equals(GalaxyConnectionConfig.defaults()),
                    "new file receives complete defaults");
            for (String custom : new String[]{"# user deliberately selected one\ncustom:my_machine\n",
                    "# deny all\n", "", "invalid user text"}) {
                Files.writeString(file, custom);
                GalaxyConnectionConfig.ensureDefaultConfig(file);
                check(Files.readString(file).equals(custom), "existing custom text is never replaced or unioned");
            }
        } finally { Files.deleteIfExists(file); Files.delete(file.getParent()); }
        return 18 + capacityChecks;
    }

    /** Both ADD variants still ship two distinct matrix controllers. The Torsion
     * controller owns both getters; its logic does not delegate through the Warp hook. */
    private static int torsionOverrides() throws Exception {
        String matrix = "com.gtladd.gtladditions.common.machine.multiblock.controller.ApocalypticTorsionQuantumMatrix";
        String[] classes = {matrix, matrix + "$Companion$ApocalypticTorsionQuantumMatrixLogic"};
        String[] methods = {"getMaxParallel", "getMultipleThreads"};
        String[] mixins = {"GalaxyMachineCapacityMixin", "GalaxyThreadCapacityMixin"};
        var root = java.nio.file.Path.of("src/main/java/com/gtl/enhancedcore/mixin/gtladditions");
        try (var jar = new java.util.zip.ZipFile(UpstreamPreviewContractRegression.implementationJar("gtladditions-").toFile())) {
            for (int i = 0; i < classes.length; ++i) {
                var name = classes[i];
                var slot = jar.getEntry(name.replace('.', '/') + ".class");
                check(slot != null, "Installed matrix implementation: " + name);
                var type = new org.objectweb.asm.tree.ClassNode();
                try (var stream = jar.getInputStream(slot)) {
                    new org.objectweb.asm.ClassReader(stream).accept(type, org.objectweb.asm.ClassReader.SKIP_DEBUG);
                }
                String getter = methods[i];
                var found = type.methods.stream().filter(m -> getter.equals(m.name) && "()I".equals(m.desc))
                        .findFirst().orElseThrow(() -> new AssertionError("Missing getter " + name + "." + getter));
                for (var op : found.instructions) {
                    if (op instanceof org.objectweb.asm.tree.MethodInsnNode call)
                        check(!getter.equals(call.name) || !"()I".equals(call.desc),
                                "Do not double grant capacity on a delegating getter: " + name);
                }
                String hooks = Files.readString(root.resolve(mixins[i] + ".java"));
                check(hooks.contains("\"" + name + "\""), "Capacity coverage for " + name);
            }
        }
        return 4;
    }

    private static void check(boolean valid, String message) {
        if (!valid) throw new AssertionError(message);
    }
}
