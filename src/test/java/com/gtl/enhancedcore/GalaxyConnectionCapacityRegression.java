package com.gtl.enhancedcore;

import com.gtl.enhancedcore.common.machine.galaxy.GalaxyLinks;
import com.gtl.enhancedcore.common.machine.hatch.ThreadHatches;
import com.gtl.enhancedcore.common.config.GalaxyConnectionConfig;
import com.gtl.enhancedcore.common.recipe.iv.IvMachineScope;
import java.nio.file.Files;
import java.util.Set;

final class GalaxyConnectionCapacityRegression {
    private static int checks;

    static int run() throws Exception {
        checks = 0;
        torsionOverrides();
        moduleOverrides();
        for (boolean isolated : new boolean[]{false, true}) {
            check(GalaxyLinks.temporaryNativeModeAllowed(isolated) == !isolated,
                    "native stellar mode is available outside explicit IV isolation");
        }
        for (int arrays : new int[]{0, 1, 63}) {
            check(GalaxyLinks.connectionThreads(true, false, arrays, 1) == 10001,
                    "an unfinished station retains its finite native thread grant");
        }
        String modeMixin = Files.readString(java.nio.file.Path.of(
                "src/main/java/com/gtl/enhancedcore/mixin/gtladditions/GalaxyMutableModeMixin.java"));
        String mode = modeMixin.replaceAll("\\s+", " ");
        check(mode.contains("return GalaxyLinks.temporaryNativeModeAllowed( "
                        + "com.gtl.enhancedcore.common.recipe.iv.IvMachineScope.crossRecipeEnabled(machine)) "
                        + "&& (ThreadHatches.extra(machine) > 0 || GalaxyLinks.crossRecipeEnabledByConnection(machine));")
                        && !mode.contains("jobs.isEmpty()"),
                "IV isolation vetoes both a local hatch and an active stellar connection");
        check(mode.contains("galaxy$ownsBatch = !original && galaxy$active(); return original || galaxy$ownsBatch;")
                        && mode.contains("galaxy$paidMode(boolean original) { return original || galaxy$ownsBatch; }")
                        && !mode.replace(" ", "").contains("useMultipleRecipes="),
                "a paid batch survives disconnect without changing the user's native setting");
        int[] bonus = {0};
        ThreadHatches.Controller controller = () -> () -> bonus[0];
        for (int grant : new int[]{-1, 0, 1, 1024, 0}) {
            bonus[0] = grant;
            int base = ThreadHatches.add(controller, 64);
            check(ThreadHatches.extra(controller) == Math.max(0, grant) && base == 64 + Math.max(0, grant),
                    "re-read live hatch grants, including loss of the network");
            check(GalaxyLinks.connectionThreads(false, true, 64, base) == base
                            && GalaxyLinks.connectionThreads(true, true, 63, base) == base + 10_000,
                    "a local grant never implies a connection or a second stellar bonus");
        }
        check(ThreadHatches.extra((ThreadHatches.Controller) () -> null) == 0
                        && ThreadHatches.add((ThreadHatches.Controller) () -> () -> 1024, Integer.MAX_VALUE - 1) == Integer.MAX_VALUE,
                "missing hatch grants nothing and stacking cannot wrap");
        String scope = Files.readString(java.nio.file.Path.of(
                "src/main/java/com/gtl/enhancedcore/common/recipe/iv/IvMachineScope.java"));
        check(scope.contains("return grantGalaxyThreads(machine, batching(machine) ? upstreamBatchThreads(modifier) : nativeThreads(modifier))")
                        && scope.contains("return Math.max(1, mutable.getMultipleThreads())")
                        && scope.contains("return Math.max(1, gtlAdd.getMultipleThreads())"),
                "GTLCore gains stellar threads while ADD transformed getters are not granted twice");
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
                    }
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
        // The 4.4 template includes one more native IV target and one more ADD-only target than 6.8.9.
        var defaults = GalaxyConnectionConfig.defaults();
        check(defaults.size() == 59 && defaults.stream().filter(id -> id.startsWith("gtceu:")).count() == 31
                        && defaults.stream().filter(id -> id.startsWith("gtladditions:")).count() == 7
                        && defaults.stream().filter(id -> id.startsWith("gtl_enhancedcore:")).count() == 21,
                "complete explicit supported default scope including the universal joint factory");
        check(defaults.containsAll(Set.of("gtceu:mega_alloy_blast_smelter", "gtceu:space_cosmic_probe_receivers"))
                        && IvMachineScope.NATIVE_IDS.contains("mega_alloy_blast_smelter")
                        && IvMachineScope.ADD_THREAD_ONLY_IDS.contains("space_cosmic_probe_receivers")
                        && !IvMachineScope.NATIVE_IDS.contains("space_cosmic_probe_receivers")
                        && !defaults.contains("gtceu:mega_wiremill"),
                "both added targets are defaults, while a custom wiremill entry remains opt-in");
        String customList = "\uFEFF# private list\ngtceu:mega_wiremill\ngtceu:mega_wiremill\ngtladditions:lucid_etchdreamer\n";
        check(GalaxyConnectionConfig.parse(customList).equals(Set.of("gtceu:mega_wiremill", "gtladditions:lucid_etchdreamer")),
                "valid non-default IDs and duplicates must not pull in the defaults");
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
            for (String custom : new String[]{customList, "# user deliberately selected one\ncustom:my_machine\n",
                    "# deny all\n", "", "invalid user text"}) {
                Files.writeString(file, custom);
                GalaxyConnectionConfig.ensureDefaultConfig(file);
                check(Files.readString(file).equals(custom), "existing custom text is never replaced or unioned");
            }
        } finally { Files.deleteIfExists(file); Files.delete(file.getParent()); }
        return checks;
    }

    /** Both ADD variants still ship two distinct matrix controllers. The Torsion
     * controller owns both getters; its logic does not delegate through the Warp hook. */
    private static void torsionOverrides() throws Exception {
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
    }

    /** ADD 3.6.12 owns the module parallel getter, but BSL gates a call to the existing thread hook. */
    private static void moduleOverrides() throws Exception {
        String root = "com/gtladd/gtladditions/common/machine/multiblock/controller/";
        String module = root + "module/SuprachronalResonaticCircuitAssemblyModule";
        String laboratory = root + "BiologicalSimulationLaboratory$BiologicalSimulationLaboratoryLogic";
        String parent = "com/gtladd/gtladditions/api/machine/logic/GTLAddMultipleRecipesLogic";
        var hooks = java.nio.file.Path.of("src/main/java/com/gtl/enhancedcore/mixin/gtladditions");
        try (var jar = new java.util.zip.ZipFile(UpstreamPreviewContractRegression.implementationJar("gtladditions-").toFile())) {
            for (String name : new String[]{module, laboratory}) {
                var type = new org.objectweb.asm.tree.ClassNode();
                try (var in = jar.getInputStream(jar.getEntry(name + ".class"))) {
                    new org.objectweb.asm.ClassReader(in).accept(type, org.objectweb.asm.ClassReader.SKIP_DEBUG);
                }
                boolean lab = name.equals(laboratory);
                String getter = lab ? "getMultipleThreads" : "getMaxParallel";
                var method = type.methods.stream().filter(m -> getter.equals(m.name) && "()I".equals(m.desc))
                        .findFirst().orElseThrow();
                var ops = java.util.Arrays.stream(method.instructions.toArray()).filter(x -> x.getOpcode() >= 0).toList();
                if (lab) {
                    var thread = Files.readString(hooks.resolve("GalaxyThreadCapacityMixin.java"));
                    check(type.superName.equals(parent) && thread.contains("\"" + parent.replace('/', '.') + "\"")
                            && !thread.contains("\"" + name.replace('/', '.') + "\""), "BSL receives a single parent grant");
                    check(ops.size() == 8 && ops.get(1) instanceof org.objectweb.asm.tree.MethodInsnNode certificate
                            && certificate.name.equals("isNanCertificate") && certificate.desc.equals("()Z")
                            && ops.get(2).getOpcode() == org.objectweb.asm.Opcodes.IFEQ
                            && ops.get(4) instanceof org.objectweb.asm.tree.MethodInsnNode call
                            && call.getOpcode() == org.objectweb.asm.Opcodes.INVOKESPECIAL
                            && call.owner.equals(parent) && call.name.equals(getter) && call.desc.equals("()I")
                            && ops.get(6).getOpcode() == org.objectweb.asm.Opcodes.ICONST_1
                            && ops.get(7).getOpcode() == org.objectweb.asm.Opcodes.IRETURN,
                            "BSL checks certificate before delegation and otherwise returns one thread");
                } else {
                    var machine = Files.readString(hooks.resolve("GalaxyMachineCapacityMixin.java"));
                    check(ops.size() == 3 && ops.get(1) instanceof org.objectweb.asm.tree.MethodInsnNode call
                            && call.name.equals("getParallel") && call.desc.equals("()I")
                            && machine.contains("\"" + name.replace('/', '.') + "\"")
                            && machine.contains("if (GalaxyLinks.unlimited("), "ADD module uses its own parallel getter and active-link guard");
                }
            }
        }
    }

    private static void check(boolean valid, String message) {
        if (!valid) throw new AssertionError(message);
        checks++;
    }
}
