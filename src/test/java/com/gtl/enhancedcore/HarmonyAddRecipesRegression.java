package com.gtl.enhancedcore;

import com.google.gson.JsonParser;
import com.gtl.enhancedcore.common.recipe.iv.IvMachineScope;
import com.gtl.enhancedcore.common.util.TooltipPolicy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.zip.ZipFile;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Handle;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.InvokeDynamicInsnNode;
import org.objectweb.asm.tree.JumpInsnNode;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TypeInsnNode;

/** Audit the installed ADD ABI and native Harmony lifecycles without loading a Minecraft world. */
final class HarmonyAddRecipesRegression {
    private static int assertions;
    private static final String ADD = "com/gtladd/gtladditions/";
    private static final String ASTRO = ADD + "common/machine/multiblock/controller/ArcanicAstrograph";
    private static final String LOGIC = ASTRO + "$Companion$ArcanicAstrographRecipeLogic";
    private static final String HARMONY = "org/gtlcore/gtlcore/common/machine/multiblock/electric/HarmonyMachine";

    static int run() throws Exception {
        assertions = 0;
        var dependencies = JsonParser.parseString(Files.readString(Path.of("gradle/local-dependencies.json"))).getAsJsonObject();
        var jars = dependencies.getAsJsonArray("implementation").asList().stream()
                .map(value -> value.getAsString())
                .filter(name -> name.startsWith("gtladditions-") && name.endsWith(".jar")).toList();
        check(jars.size() == 1, "Exactly one ADD variant must be selected");
        try (var additions = new ZipFile(Path.of("libs", jars.getFirst()).toFile());
             var core = new ZipFile(UpstreamPreviewContractRegression.implementationJar("gtlcore-").toFile())) {
            String kotlin = "kotlinforforge-4.11.0-all.jar";
            check(dependencies.getAsJsonArray("compileOnly").asList().stream().anyMatch(value -> value.getAsString().equals(kotlin))
                            && dependencies.getAsJsonArray("implementation").asList().stream().noneMatch(value -> value.getAsString().equals(kotlin)),
                    "ADD's bundled Kotlin ABI is a compiler-only dependency and is not added to runtime packaging");
            var bundledKotlin = additions.getEntry("META-INF/jars/" + kotlin);
            check(bundledKotlin != null, "Current ADD artifact supplies the exact Kotlin compiler ABI dependency");
            try (var stream = additions.getInputStream(bundledKotlin);
                 var localKotlin = new ZipFile("libs/" + kotlin)) {
                var digest = MessageDigest.getInstance("SHA-256");
                check(Arrays.equals(digest.digest(stream.readAllBytes()), digest.digest(Files.readAllBytes(Path.of("libs", kotlin))))
                                && localKotlin.getEntry("kotlin/jvm/functions/Function2.class") != null,
                        "Local Kotlin SHA-256 matches the installed ADD's nested artifact and exposes Function2");
            }
            checkNativeMatcher(additions, core);
            checkArmillary(additions);
            var harmony = read(core, HARMONY);
            var traversal = read(core, "org/gtlcore/gtlcore/api/recipe/IAdditionalRecipeIterator");
            method(traversal, "setUseDiveIngredientTreeFind", "(Z)V");
            check(Files.readString(Path.of("src/main/java/com/gtl/enhancedcore/common/recipe/HarmonyAddRecipes.java"))
                            .contains("((IAdditionalRecipeIterator) iterator).setUseDiveIngredientTreeFind(true)"),
                    "No-energy Harmony explicitly enables ADD's exhaustive recipe traversal API");
            check(harmony.superName.endsWith("/NoEnergyMultiblockMachine"),
                    "Harmony remains a no-energy machine and cannot use the electric Mutable supplier");
            var astro = read(additions, ASTRO);
            check((astro.access & Opcodes.ACC_FINAL) != 0 && astro.superName.equals(HARMONY),
                    "Arcanic's final native entity retains the Harmony storage and startup lifecycle");
            check(calls(method(astro, "getRecipeLogic", "()L" + LOGIC + ";"), null, "getRecipeLogic")
                            && casts(method(astro, "getRecipeLogic", "()L" + LOGIC + ";"), LOGIC),
                    "Arcanic's covariant getter requires its original final RecipeLogic type");
            var logic = read(additions, LOGIC);
            var cosmos = method(logic, "findCosmosSimulationRecipe", "(L" + ASTRO + ";)Lcom/gregtechceu/gtceu/api/recipe/GTRecipe;");
            check(calls(cosmos, ASTRO, "consumeStartup$gtladditions") && calls(cosmos, ASTRO, "applyCreateDataOutput")
                            && calls(cosmos, null, "getOc") && calls(cosmos, ASTRO, "getParallelAmount"),
                    "Current ADD cosmos ABI exposes startup, CreateData, duration and star-array parallel rules");
            check(calls(method(logic, "getRecipe", "()Lcom/gregtechceu/gtceu/api/recipe/GTRecipe;"),
                            LOGIC, "findCompressedAstralArrayRecipe"),
                    "The original hidden compression fallback remains available");
            check(calls(method(astro, "onWorking", "()Z"), null, "handleCompressionWorking")
                            && calls(method(astro, "afterWorking", "()V"), null, "finishCompression"),
                    "Arcanic compression collection and probability settlement remain in the original entity");
            var helper = read(additions, ADD + "utils/recipe/RecipeCalculationHelper");
            var roll = method(helper, "prepareAndConsumeRecipe",
                    "(Lcom/gregtechceu/gtceu/api/machine/feature/IRecipeLogicMachine;"
                            + "Lcom/gregtechceu/gtceu/api/recipe/GTRecipe;)Lcom/gregtechceu/gtceu/api/recipe/GTRecipe;");
            check(calls(roll, "org/gtlcore/gtlcore/api/recipe/IParallelLogic", "getRecipeOutputChance")
                            && calls(roll, "org/gtlcore/gtlcore/api/recipe/RecipeRunnerHelper", "prepareRecipeInput")
                            && calls(roll, "org/gtlcore/gtlcore/api/recipe/RecipeRunner$InputMatch", "consume"),
                    "ADD uses a prepared input transaction and rolls outputs against the same recipe");
            checkHarmonyTransaction();
        }
        for (String id : List.of("eye_of_harmony", "arcanic_astrograph", "arcanic_armillary")) {
            check(!IvMachineScope.NATIVE_IDS.contains(id)
                            && IvMachineScope.FOREIGN_NATIVE_IDS.values().stream().noneMatch(ids -> ids.contains(id))
                            && !IvMachineScope.ADD_THREAD_ONLY_IDS.contains(id),
                    id + " stays outside every IV or generic electric supplier whitelist");
        }
        check(TooltipPolicy.page("harmony_add").summary().contains("tooltip.gtl_enhancedcore.harmony_add.cross_recipe"),
                "The Eye of Harmony exposes its capability in the default tooltip page");
        var zh = JsonParser.parseString(Files.readString(Path.of(
                "src/main/resources/assets/gtl_enhancedcore/lang/zh_cn.json"))).getAsJsonObject();
        var en = JsonParser.parseString(Files.readString(Path.of(
                "src/main/resources/assets/gtl_enhancedcore/lang/en_us.json"))).getAsJsonObject();
        check(zh.get("tooltip.gtl_enhancedcore.harmony_add.cross_recipe").getAsString().equals("支持跨配方并行"),
                "Chinese tooltip states the user-requested cross-recipe capability exactly");
        for (String key : List.of("tooltip.gtl_enhancedcore.harmony_add.cross_recipe",
                "tooltip.gtl_enhancedcore.harmony_add.threads", "gtl_enhancedcore.gui.harmony_add_threads",
                "gtl_enhancedcore.gui.harmony_add_active"))
            check(en.has(key) && zh.has(key), "Both languages include " + key);
        return assertions;
    }

    /** Validate the selected fix1 build, without replacing any upstream gameplay or XEI logic. */
    private static void checkArmillary(ZipFile additions) throws Exception {
        var init = method(read(additions, ADD + "data/recipes/Misc"), "init", "(Ljava/util/function/Consumer;)V");
        var ids = new ArrayList<String>();
        boolean injection = false;
        for (var instruction : init.instructions) {
            if (instruction instanceof FieldInsnNode field && field.name.equals("ARCANIC_ASTRAL_INJECTION")) {
                injection = true;
            } else if (injection && instruction instanceof LdcInsnNode constant && constant.cst instanceof String id) {
                ids.add(id);
                injection = false;
            }
        }
        check(ids.size() == 2 && ids.containsAll(List.of("arcanic_astral_injection", "create_data")),
                "Both Armillary injections are registered on the native type");
        var logic = read(additions, ADD + "common/machine/multiblock/controller/module/"
                + "ArcanicArmillary$Companion$ArcanicArmillaryLogic");
        check(calls(method(logic, "findInjection", "()Lcom/gregtechceu/gtceu/api/recipe/GTRecipe;"),
                        ASTRO, "isRunningAstralCompression"),
                "Armillary injections still require active compression on the linked Astrograph");
        var allocate = method(logic, "calculateParallels", "()L" + ADD + "common/data/ParallelData;");
        var lookup = method(read(additions, ADD + "api/machine/logic/GTLAddMultipleRecipesLogic"),
                "lookupRecipeIterator", "()Ljava/util/Set;");
        check(calls(allocate, ASTRO, "getParallelAmount") && calls(allocate, logic.name, "lookupRecipeIterator")
                        && calls(lookup, null, "isLock") && calls(lookup, null, "getLockRecipe")
                        && calls(allocate, ADD + "utils/recipe/FairShare", "allocate"),
                "Native lock-aware allocation shares one Astrograph budget across injections");
        var batch = method(logic, "buildFinalWirelessRecipe", "(L" + ADD + "common/data/ParallelData;L"
                + ADD + "api/machine/trait/IWirelessNetworkEnergyHandler;)L" + ADD + "api/recipe/WirelessGTRecipe;");
        check(calls(batch, ASTRO, "getAstralArrayCompression")
                        && calls(batch, ADD + "common/machine/trait/AstralArrayCompressionTrait", "calculateCompressionOutputs")
                        && calls(batch, "java/util/ListIterator", "set") && calls(batch, "java/util/ListIterator", "remove"),
                "Each injected item uses the chart's output chance and zero results are omitted");
    }

    /** ADD 3.6.10 modifies expressions on the native transaction-aware methods.
     * Synthesizing 3.6.9's five-argument overloads is no longer useful and would
     * introduce ambiguous name-only targets for both new injectors. */
    private static void checkNativeMatcher(ZipFile additions, ZipFile core) throws Exception {
        String runnerName = "org/gtlcore/gtlcore/api/recipe/RecipeRunner";
        var runner = read(core, runnerName);
        var mixin = read(additions, ADD + "mixin/gtlcore/recipe/RecipeRunnerMixin");
        var names = List.of("handleInputDistinct", "handleInputNotDistinct");
        String descriptor = "(Lorg/gtlcore/gtlcore/api/machine/trait/IRecipeCapabilityMachine;"
                + "Lcom/gregtechceu/gtceu/api/recipe/GTRecipe;Lit/unimi/dsi/fastutil/objects/Reference2ObjectOpenHashMap;"
                + "ZLorg/gtlcore/gtlcore/api/recipe/RecipeCacheStrategy;L" + runnerName + "$InputMatch;)Z";
        for (var name : names) {
            check(runner.methods.stream().filter(m -> m.name.equals(name)).count() == 1,
                    name + " is unambiguous in GTLCore");
            var matcher = method(runner, name, descriptor);
            check(calls(matcher, "org/gtlcore/gtlcore/api/machine/trait/IRecipeCapabilityMachine",
                            "getAllCachedRecipeHandlesIter")
                            && calls(matcher, "it/unimi/dsi/fastutil/objects/ReferenceSet", "contains"),
                    name + " has both live ADD expression targets");
        }
        var injectors = new ArrayList<AnnotationNode>();
        for (var m : mixin.methods) {
            if (m.visibleAnnotations != null) injectors.addAll(m.visibleAnnotations);
            if (m.invisibleAnnotations != null) injectors.addAll(m.invisibleAnnotations);
        }
        check(injectors.stream().noneMatch(a -> a.desc.equals("Lorg/spongepowered/asm/mixin/Overwrite;")),
                "ADD no longer replaces the input matcher");
        var expressions = injectors.stream()
                .filter(a -> a.desc.equals("Lcom/llamalad7/mixinextras/injector/ModifyExpressionValue;")).toList();
        check(expressions.size() == 2, "ADD has two transaction-aware matcher hooks");
        for (var injector : expressions) {
            var values = injector.values;
            int selector = values.indexOf("method"), require = values.indexOf("require");
            check(selector >= 0 && require >= 0 && values.get(selector + 1) instanceof List<?> targets
                            && targets.size() == names.size() && targets.containsAll(names)
                            && Integer.valueOf(2).equals(values.get(require + 1)),
                    "Both native matchers are required by each ADD hook");
        }
        try (var stream = HarmonyAddRecipesRegression.class.getResourceAsStream(
                "/com/gtl/enhancedcore/common/performance/PerformanceMixinPlugin.class")) {
            var plugin = new ClassNode();
            new ClassReader(stream).accept(plugin, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
            check(plugin.methods.stream().noneMatch(m -> calls(m,
                            "com/gtl/enhancedcore/common/integration/RecipeRunnerCompatibility", "prepare")),
                    "No pre-3.6.10 bytecode bridge applied to native matchers");
        }
    }

    private static void checkHarmonyTransaction() throws Exception {
        try (var stream = HarmonyAddRecipesRegression.class.getResourceAsStream(
                "/com/gtl/enhancedcore/common/recipe/HarmonyAddRecipes.class")) {
            check(stream != null, "Compiled Harmony allocator is present");
            var owner = new ClassNode();
            new ClassReader(stream).accept(owner, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
            var cosmos = owner.methods.stream().filter(m -> m.name.equals("cosmos")).findFirst().orElseThrow();
            var pay = owner.methods.stream().filter(m -> m.name.equals("pay")).findFirst().orElseThrow();
            var admission = transactionCalls(cosmos);
            check(names(admission).equals(List.of("matchRecipeOutput", "prepareRecipeInput", "getRecipeOutputChance",
                            "matchRecipeOutput", "pay")),
                    "Check worst-case capacity, prepare, roll once and check actual capacity before paying");
            for (int index : new int[]{0, 3}) {
                var match = admission.get(index);
                check(match.owner.equals("org/gtlcore/gtlcore/api/recipe/RecipeRunnerHelper")
                                && match.getPrevious() instanceof MethodInsnNode merge
                                && merge.owner.equals(owner.name) && merge.name.equals("merge")
                                && match.getNext() instanceof JumpInsnNode branch && branch.getOpcode() == Opcodes.IFEQ,
                        "Both output checks guard the merged batch");
            }
            var blocked = (JumpInsnNode) admission.get(3).getNext();
            var charge = admission.get(4);
            check(charge.owner.equals(owner.name) && charge.desc.equals(pay.desc)
                            && charge.getNext() instanceof JumpInsnNode success && success.getOpcode() == Opcodes.IFNE
                            && success.getNext() == blocked.label,
                    "A blocked output bypasses payment and takes the same rollback path as a failed payment");

            var payment = transactionCalls(pay);
            check(names(payment).equals(List.of("pay", "consume", "refund", "setHydrogen", "setHelium"))
                            && payment.get(1).owner.equals("org/gtlcore/gtlcore/api/recipe/RecipeRunner$InputMatch"),
                    "Receipt debit, single prepared transfer, refund path and startup gas debit stay separate");
            checkTransfer(owner, payment.get(0), true);
            checkTransfer(owner, payment.get(2), false);
            check(payment.get(0).getNext() instanceof JumpInsnNode debit && debit.getOpcode() == Opcodes.IFNE
                            && debit.getNext().getOpcode() == Opcodes.ICONST_0
                            && debit.getNext().getNext().getOpcode() == Opcodes.IRETURN
                            && pay.instructions.indexOf(debit.label) < pay.instructions.indexOf(payment.get(1)),
                    "Failed wireless debit exits before consuming inputs");
            check(payment.get(1).getNext() instanceof JumpInsnNode consumed && consumed.getOpcode() == Opcodes.IFNE
                            && pay.instructions.indexOf(consumed.label) > pay.instructions.indexOf(payment.get(2))
                            && pay.instructions.indexOf(consumed.label) < pay.instructions.indexOf(payment.get(3))
                            && payment.get(2).getNext().getOpcode() == Opcodes.POP
                            && payment.get(2).getNext().getNext().getOpcode() == Opcodes.ICONST_0
                            && payment.get(2).getNext().getNext().getNext().getOpcode() == Opcodes.IRETURN,
                    "Only failed input transfer refunds and returns before either gas debit");
        }
    }

    // Resolve the actual BooleanSupplier bound at each receipt call, independent of javac's lambda numbering.
    private static void checkTransfer(ClassNode owner, MethodInsnNode call, boolean debit) {
        check(call.owner.equals("com/gtl/enhancedcore/common/grid/GridFlow$Receipt")
                        && call.desc.equals("(Ljava/util/function/BooleanSupplier;)Z")
                        && call.getPrevious() instanceof InvokeDynamicInsnNode factory
                        && factory.bsm.getOwner().equals("java/lang/invoke/LambdaMetafactory")
                        && factory.bsmArgs[1] instanceof Handle target && target.getOwner().equals(owner.name),
                "Receipt uses a local wireless transfer callback");
        var target = (Handle) ((InvokeDynamicInsnNode) call.getPrevious()).bsmArgs[1];
        var callback = method(owner, target.getName(), target.getDesc());
        var calls = new ArrayList<String>();
        for (var insn : callback.instructions)
            if (insn instanceof MethodInsnNode invoke) calls.add(invoke.owner + "." + invoke.name);
        String transfer = "com/hepdd/gtmthings/api/misc/WirelessEnergyManager.addEUToGlobalEnergyMap";
        check(calls.equals(debit ? List.of("java/math/BigInteger.negate", transfer) : List.of(transfer)),
                "One wireless energy transfer per receipt callback, negating only the debit");
    }

    private static List<String> names(List<MethodInsnNode> calls) {
        return calls.stream().map(call -> call.name).toList();
    }

    private static List<MethodInsnNode> transactionCalls(MethodNode method) {
        var calls = new ArrayList<MethodInsnNode>();
        for (var instruction : method.instructions) {
            if (!(instruction instanceof MethodInsnNode call)) continue;
            switch (call.name) {
                case "prepareRecipeInput", "getRecipeOutputChance", "matchRecipeOutput", "pay", "refund",
                        "addEUToGlobalEnergyMap", "consume", "setHydrogen", "setHelium",
                        "prepareAndConsumeRecipe", "handleRecipeInput" -> calls.add(call);
            }
        }
        return calls;
    }

    private static ClassNode read(ZipFile jar, String name) throws Exception {
        var entry = jar.getEntry(name + ".class");
        if (entry == null) throw new AssertionError("Missing current dependency class " + name);
        try (var stream = jar.getInputStream(entry)) {
            var node = new ClassNode();
            new ClassReader(stream).accept(node, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
            return node;
        }
    }

    private static MethodNode method(ClassNode type, String name, String descriptor) {
        return type.methods.stream().filter(m -> m.name.equals(name) && m.desc.equals(descriptor))
                .findFirst().orElseThrow(() -> new AssertionError("Missing current ABI " + type.name + "." + name));
    }

    private static boolean calls(MethodNode method, String owner, String name) {
        for (var instruction : method.instructions)
            if (instruction instanceof MethodInsnNode call && (owner == null || call.owner.equals(owner))
                    && call.name.equals(name)) return true;
        return false;
    }

    private static boolean casts(MethodNode method, String type) {
        for (var instruction : method.instructions)
            if (instruction instanceof TypeInsnNode cast && cast.getOpcode() == Opcodes.CHECKCAST
                    && cast.desc.equals(type)) return true;
        return false;
    }

    private static void check(boolean valid, String message) {
        if (!valid) throw new AssertionError(message);
        assertions++;
    }
}
