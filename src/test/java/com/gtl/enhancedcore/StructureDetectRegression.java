package com.gtl.enhancedcore;

import com.google.gson.JsonParser;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.ZipFile;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Handle;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.InvokeDynamicInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;

/** Protects the GTLCore structure detector overrides against upstream ABI drift and mode regressions. */
final class StructureDetectRegression {
    private static int assertions;

    static int run() throws Exception {
        checkUpstream();
        String mixin = Files.readString(Path.of(
                "src/main/java/com/gtl/enhancedcore/mixin/gtlcore/StructureDetectNormalModeMixin.java")).replaceAll("\\s+", " ");
        check(mixin.contains("@Mixin(value = StructureDetection.class")
                        && mixin.contains("@ModifyVariable(method = \"detect\", at = @At(\"HEAD\"), argsOnly = true, ordinal = 0")
                        && mixin.contains("normalDetectionOnly(boolean ignoredLegacyMode) { return false; }"),
                "the detector forces the incoming mirror flag off before scanning");
        check(mixin.contains("@WrapMethod(method = \"check\"")
                        && mixin.contains("@Redirect(method = \"check\"")
                        && mixin.contains("upwards, false, invert)"),
                "the pinned GTLCore scan call forces mirror=false while preserving the normal rotation candidates");
        check(mixin.contains("StructureDetectScanContext.record(matched && !state.hasError())")
                        && mixin.contains("scope.finish(original.call(controller, pattern, false, repeatCount))")
                        && mixin.contains("finally") && mixin.contains("scope.close()"),
                "successful normal rotations suppress errors from other failed rotations");
        var config = JsonParser.parseString(Files.readString(Path.of("src/main/resources/gtl_enhancedcore.mixins.json")))
                .getAsJsonObject();
        check(config.getAsJsonArray("mixins").asList().stream()
                        .filter(entry -> entry.getAsString().equals("gtlcore.StructureDetectNormalModeMixin"))
                        .count() == 1,
                "detector behavior override is registered once on both logical sides");
        for (String lang : new String[]{"zh_cn", "en_us"}) {
            var translations = JsonParser.parseString(Files.readString(Path.of(
                    "src/main/resources/assets/gtl_enhancedcore/lang/" + lang + ".json"))).getAsJsonObject();
            check(translations.has("message.gtl_enhancedcore.structure_detect.normal_only"),
                    "normal-only detector feedback is localized: " + lang);
            check(translations.has("item.gtlcore.structure_detect.tooltip.1")
                            && !translations.get("item.gtlcore.structure_detect.tooltip.1").getAsString()
                                    .toLowerCase(java.util.Locale.ROOT).contains("mirror")
                            && translations.has("message.gtlcore.detection_mode_mirrored"),
                    "GTLCore mirror-mode tooltip and fallback status are replaced: " + lang);
        }
        assertions += StructureDetectScanContextRegression.run();
        return assertions;
    }

    private static void checkUpstream() throws Exception {
        var dependencies = JsonParser.parseString(Files.readString(Path.of("gradle/local-dependencies.json")))
                .getAsJsonObject().getAsJsonArray("implementation");
        String name = dependencies.asList().stream().map(value -> value.getAsString())
                .filter(value -> value.startsWith("gtlcore-")).findFirst().orElseThrow();
        String owner = "org/gtlcore/gtlcore/api/pattern/StructureDetection";
        var detector = new ClassNode();
        try (var jar = new ZipFile(Path.of("libs", name).toFile())) {
            var entry = jar.getEntry(owner + ".class");
            check(entry != null, "GTLCore exposes the normal-mode detection target");
            try (var input = jar.getInputStream(entry)) {
                new ClassReader(input).accept(detector, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
            }
        }
        String gt = "com/gregtechceu/gtceu/api/";
        String controller = "L" + gt + "machine/feature/multiblock/IMultiController;";
        String pattern = gt + "pattern/BlockPattern";
        String scan = "(" + controller + "L" + pattern + ";ZI)Ljava/util/List;";
        String direction = "Lnet/minecraft/core/Direction;";
        String match = "(L" + gt + "pattern/MultiblockState;Lnet/minecraft/core/BlockPos;" + direction + direction + "ZZ)Z";
        var detect = method(detector, "detect", "(Lnet/minecraft/world/entity/player/Player;" + controller + "ZI)V");
        boolean delegates = calls(detect, owner, "check", scan);
        // 1.2.3.4 schedules the check in a lambda. Follow its bound method instead of pinning a synthetic name.
        for (var instruction : detect.instructions) {
            if (instruction instanceof InvokeDynamicInsnNode lambda && lambda.bsmArgs.length > 1
                    && lambda.bsmArgs[1] instanceof Handle target && target.getOwner().equals(owner)) {
                delegates |= calls(method(detector, target.getName(), target.getDesc()), owner, "check", scan);
            }
        }
        check(delegates, "detect delegates to check with the mode flag and repeat count");
        check(calls(method(detector, "check", scan), pattern, "checkPatternAt", match),
                "check still invokes the rotation-aware BlockPattern overload targeted by the redirect");
    }

    private static MethodNode method(ClassNode node, String name, String desc) {
        return node.methods.stream().filter(m -> m.name.equals(name) && m.desc.equals(desc)).findFirst()
                .orElseThrow(() -> new AssertionError("Missing detector method " + name + desc));
    }

    private static boolean calls(MethodNode method, String owner, String name, String desc) {
        for (var instruction : method.instructions) {
            if (instruction instanceof MethodInsnNode call && call.owner.equals(owner)
                    && call.name.equals(name) && call.desc.equals(desc)) return true;
        }
        return false;
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
        assertions++;
    }
}
