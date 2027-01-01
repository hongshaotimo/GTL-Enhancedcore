package com.gtl.enhancedcore;

import com.google.gson.JsonParser;
import com.gtl.enhancedcore.common.integration.MultiblockPreviewLaziness;
import org.objectweb.asm.tree.analysis.Analyzer;
import org.objectweb.asm.tree.analysis.BasicVerifier;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import java.util.zip.ZipFile;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.FieldNode;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.VarInsnNode;

/** Contracts for the installed native preview and its small client extensions. */
public final class PreviewMaterialRowsRegression {
    private static final String WIDGET = "org/gtlcore/gtlcore/api/gui/PatternPreviewWidget";
    private static final String CONTROLS = "org/gtlcore/gtlcore/client/preview/PreviewControls";
    private static final String PANEL = "org/gtlcore/gtlcore/client/preview/PreviewCandidatePanel";
    private static int assertions;

    public static void main(String[] args) throws Exception {
        System.out.println("Native preview contracts passed: " + run() + " assertions");
    }

    static int run() throws Exception {
        assertions = 0;
        identityIndex();
        try (var jar = new ZipFile(UpstreamPreviewContractRegression.implementationJar("gtlcore-").toFile())) {
            stagedPreview(jar);
            var widget = read(jar, WIDGET);
            var controls = read(jar, CONTROLS);
            var selected = method(widget, "onPosSelected",
                    "(Lnet/minecraft/core/BlockPos;Lnet/minecraft/core/Direction;)V");
            check(calls(selected, PANEL + "$Group", "of") > 0
                            && calls(selected, CONTROLS, "setCandidates") == 1,
                    "Native block selection forwards predicate candidate groups to fullscreen controls");
            var candidates = method(controls, "setCandidates", "(Ljava/util/List;)V");
            check(calls(candidates, PANEL, "setGroups") == 1,
                    "Native controls update the candidate panel directly");
            check(fieldRead(candidates, CONTROLS, "candidatePanel", "L" + PANEL + ";"),
                    "Candidate groups reach the installed native panel");
            // GTLCore fix2 handles selection and the manual toggle separately.
            method(controls, "toggleCandidates", "()V");
            check(controls.methods.stream().noneMatch(m -> m.name.equals("showCandidates")),
                    "the obsolete helper must not be invoked on fix2");
            method(controls, "fullscreen", "()Z");
            method(controls, "heightText", "()Lnet/minecraft/network/chat/Component;");
            method(controls, "drawInfo", "(Lnet/minecraft/client/gui/GuiGraphics;)V");
            method(controls, "dimensions", "()Lorg/gtlcore/gtlcore/client/preview/PreviewHeight$Dimensions;");
            check(PreviewMaterialRowsRegression.class.getClassLoader().getResource(
                    "com/gtl/enhancedcore/mixin/gtlcore/client/PreviewCandidateSelectionMixin.class") == null,
                    "the old selection hook must not be packaged with the native panel");
            var ledger = hooks("StructureLedgerMixin", widget);
            String plan = "com/gtl/enhancedcore/client/preview/StructureMaterialPlan";
            String callback = "(Lorg/spongepowered/asm/mixin/injection/callback/CallbackInfoReturnable;)V";
            var resolve = method(ledger, "g2$plan", "(Ljava/util/List;)L" + plan + "$Plan;");
            var order = method(ledger, "g2$order", callback);
            method(widget, "patternIngredients", "(Z)Ljava/util/List;");
            check(calls(resolve, plan, "resolve") == 1
                            && calls(method(ledger, "g2$ui", callback), ledger.name, "g2$plan") == 1
                            && calls(order, ledger.name, "g2$plan") == 1 && calls(order, ledger.name, "g2$rows") == 1
                            && calls(order, plan + "$Plan", "required") == 2,
                    "JEI and AE orders share the same material plan and preserve mandatory inputs");
            var memory = hooks("PreviewPatternMemoryMixin", read(jar, WIDGET + "$MBPattern"));
            var rows = method(memory, "enhanced$finishRows",
                    "(Lcom/lowdragmc/lowdraglib/utils/TrackedDummyWorld;Ljava/util/Map;Ljava/util/Map;"
                            + "Lcom/llamalad7/mixinextras/injector/wrapoperation/Operation;)Ljava/util/Map;");
            String prepared = "com/gtl/enhancedcore/client/preview/PreviewPreparation";
            check(calls(rows, prepared, "preparedRows") == 1
                            && calls(rows, prepared + "$PreparedRows", "materials") == 1
                            && calls(rows, prepared + "$PreparedRows", "parts") == 1
                            && calls(rows, "com/llamalad7/mixinextras/injector/wrapoperation/Operation", "call") == 1,
                    "staged hosts provide their own material and part maps; other pages keep the native gather");
            hooks("PreviewFootprintInfoMixin", controls);
            candidatesClosedOnEntry(hooks("PreviewControlsBehaviorMixin", controls), candidates);
            hooks("PreviewAppearanceMixin", controls);
            hooks("PreviewCandidateAppearanceMixin", read(jar, PANEL));
            hooks("PreviewTextControlAppearanceMixin", widget);
            hooks("FullscreenPreviewAppearanceMixin", read(jar,
                    "org/gtlcore/gtlcore/client/preview/FullscreenPreviewScreen"));
        }
        var config = JsonParser.parseString(Files.readString(Path.of(
                "src/main/resources/gtl_enhancedcore.mixins.json"))).getAsJsonObject();
        var enabled = new HashSet<String>();
        for (String section : List.of("mixins", "client", "server")) {
            if (config.has(section)) config.getAsJsonArray(section).forEach(entry -> enabled.add(entry.getAsString()));
        }
        var client = config.getAsJsonArray("client").asList().stream().map(entry -> entry.getAsString()).toList();
        for (String extension : List.of("PreviewPatternMemoryMixin", "StructureLedgerMixin", "PreviewFootprintInfoMixin",
                "PreviewControlsBehaviorMixin", "PreviewAppearanceMixin", "PreviewCandidateAppearanceMixin",
                "PreviewTextControlAppearanceMixin", "FullscreenPreviewAppearanceMixin")) {
            check(client.contains("gtlcore.client." + extension), extension + " is enabled only on the client");
            check(!config.getAsJsonArray("mixins").asList().stream()
                    .anyMatch(entry -> entry.getAsString().equals("gtlcore.client." + extension)),
                    extension + " is absent from common mixins");
        }
        for (String retired : List.of("PreviewCandidateSelectionMixin", "PreviewMaterialRowsMixin", "PreviewMaterialLayoutMixin", "PreviewVisibilityMixin")) {
            check(!enabled.contains("gtlcore.client." + retired), retired + " no longer overrides native UI");
        }
        return assertions;
    }

    private static void stagedPreview(ZipFile jar) throws Exception {
        String target = WIDGET.replace('/', '.');
        String marker = "com.gtl.enhancedcore.mixin.jei.StagedMultiblockPreviewMixin";
        var original = read(jar, WIDGET);
        var transformed = read(jar, WIDGET);
        MultiblockPreviewLaziness.postApply(target, transformed, marker);
        check(transformed.interfaces.contains("com/gtl/enhancedcore/client/preview/PreviewPageAccess"), "Opaque preview bridge installed");
        String preparation = "com/gtl/enhancedcore/client/preview/PreviewPreparation";
        var ensure = method(transformed, "ensurePreview", "()V");
        check(calls(method(original, "ensurePreview", "()V"), "java/util/Map", "computeIfAbsent") == 1
                        && calls(ensure, preparation, "patterns") == 1 && calls(ensure, "java/util/Map", "computeIfAbsent") == 0,
                "Only the native lazy cache boundary is staged");
        var world = method(transformed, "enhanced$previewWorld", "()Lcom/lowdragmc/lowdraglib/utils/TrackedDummyWorld;");
        check(calls(world, WIDGET, "ensureLevel") == 1 && calls(world, WIDGET, "ensurePreview") == 0,
                "Staged matching initializes only the virtual level");
        String controller = "Lcom/gregtechceu/gtceu/api/machine/feature/multiblock/IMultiController;";
        var form = method(original, "loadControllerFormed", "(Ljava/util/Collection;" + controller + ")V");
        String pattern = "L" + WIDGET + "$MBPattern;";
        var simple = method(original, "setupScene", "(" + pattern + ")V");
        var draw = method(original, "setupScene", "(" + pattern + "Z)V");
        check(opcodes(simple).equals(List.of("ALOAD 0", "ALOAD 1", "ICONST_0",
                        "INVOKEVIRTUAL " + WIDGET + ".setupScene" + draw.desc, "RETURN")),
                "setupScene(pattern) delegates once with preserveView=false and never draws directly");
        String scene = "com/lowdragmc/lowdraglib/gui/widget/SceneWidget";
        check(calls(form, "com/gregtechceu/gtceu/api/machine/feature/multiblock/IMultiController", "isFormed") == 1
                        && calls(form, scene, "setRenderedCore") == 1
                        && calls(draw, scene, "setRenderedCore") == 1,
                "Native formation has a single temporary scene write and setupScene owns the final draw");
        var page = method(transformed, "setPage", "(ILcom/lowdragmc/lowdraglib/gui/util/ClickData;)V");
        check(calls(page, preparation, "requestPage") == 1, "Page selection delegates to the staged guard once");
        for (String untouched : List.of("<init>", "initializePattern", "initializeModules", "setupScene", "onPosSelected",
                "loadControllerFormed", "toggleModules", "gatherBlockDrops")) {
            var overloads = original.methods.stream().filter(m -> m.name.equals(untouched)).toList();
            check(!overloads.isEmpty() && overloads.size() == transformed.methods.stream().filter(m -> m.name.equals(untouched)).count(),
                    "preserve overloads of " + untouched);
            for (var before : overloads) {
                var after = method(transformed, untouched, before.desc);
                check(opcodes(before).equals(opcodes(after)), "Original feature retained: " + untouched + before.desc);
            }
        }
        for (var method : transformed.methods) {
            if (!method.name.startsWith("enhanced$")) continue;
            new Analyzer<>(new BasicVerifier()).analyze(transformed.name, method);
            check(true, "Generated bridge stack verified: " + method.name);
        }
        var finish = method(transformed, "enhanced$finishPattern",
                "(Ljava/util/Map;" + controller + "Ljava/util/Map;Ljava/util/List;)Ljava/lang/Object;");
        String ctor = "(Ljava/util/Map;Ljava/util/Map;" + controller + "Ljava/util/List;)V";
        method(read(jar, WIDGET + "$MBPattern"), "<init>", ctor);
        check(opcodes(finish).equals(List.of("NEW " + WIDGET + "$MBPattern", "DUP",
                        "ALOAD 1", "ALOAD 3", "ALOAD 2", "ALOAD 4",
                        "INVOKESPECIAL " + WIDGET + "$MBPattern.<init>" + ctor, "ARETURN")),
                "finalize exactly once with blocks, predicates, controller and modules in native order");
        var drop = method(transformed, "enhanced$gatherDrop",
                "(Ljava/util/Map;Ljava/util/Map;Ljava/util/IdentityHashMap;Ljava/util/Map$Entry;)V");
        var gather = method(original, "gatherBlockDrops",
                "(Lcom/lowdragmc/lowdraglib/utils/TrackedDummyWorld;Ljava/util/Map;Ljava/util/Map;)Ljava/util/Map;");
        checkDropLoop(gather, drop);
        boolean duplicateRejected = false;
        try { MultiblockPreviewLaziness.postApply(target, transformed, marker); }
        catch (IllegalStateException expected) { duplicateRejected = true; }
        check(duplicateRejected, "Duplicate transform rejected");
        var changed = read(jar, WIDGET);
        changed.methods.removeIf(method -> method.name.equals("gatherBlockDrops"));
        boolean changedRejected = false;
        try { MultiblockPreviewLaziness.postApply(target, changed, marker); }
        catch (IllegalStateException expected) { changedRejected = true; }
        check(changedRejected, "Upstream signature drift rejected");
        ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        transformed.accept(writer);
        check(writer.toByteArray().length > 0, "Generated methods serialize");
    }

    private static void checkDropLoop(MethodNode gather, MethodNode drop) {
        // fix2 caches by item identity, verifies the stack, then counts the matching part.
        // Compare the entire native loop body after mapping its local slots to the bridge arguments.
        var nativeCode = opcodes(gather, Map.of(0, 5, 2, 2, 3, 1, 4, 3, 6, 4));
        int start = nativeCode.indexOf("INVOKEINTERFACE java/util/Map$Entry.getKey()Ljava/lang/Object;") - 1;
        int end = nativeCode.indexOf("PUTFIELD " + WIDGET + "$PartInfo.amount:I");
        check(start >= 0 && end > start && calls(gather, "java/util/Map$Entry", "getKey") == 1,
                "one native loop from the entry key through the part increment");
        var expected = new ArrayList<String>();
        expected.add("GETSTATIC " + WIDGET + ".LEVEL:Lcom/lowdragmc/lowdraglib/utils/TrackedDummyWorld;");
        expected.add("ASTORE 5");
        expected.addAll(nativeCode.subList(start, end + 1));
        expected.add("RETURN");
        check(opcodes(drop).equals(expected), "retain the native per-entry loop and distinct parts/material/cache slots");
        check(calls(drop, "java/util/IdentityHashMap", "get") == 1 && calls(drop, "java/util/IdentityHashMap", "put") == 1
                        && calls(drop, "java/util/Map", "get") == 1 && calls(drop, "java/util/Map", "put") == 2
                        && calls(drop, "appeng/api/stacks/AEItemKey", "of") == 1,
                "one position key, one part insertion and one identity-cache update");
    }

    private static List<String> opcodes(MethodNode method) {
        return opcodes(method, Map.of());
    }

    private static List<String> opcodes(MethodNode method, Map<Integer, Integer> slots) {
        var labels = new java.util.IdentityHashMap<org.objectweb.asm.tree.LabelNode, Integer>();
        int pc = 0;
        for (var insn : method.instructions) {
            if (insn instanceof org.objectweb.asm.tree.LabelNode label) labels.put(label, pc);
            if (insn.getOpcode() >= 0) pc++;
        }
        var result = new ArrayList<String>();
        for (var insn : method.instructions) {
            if (insn.getOpcode() < 0) continue;
            String signature = org.objectweb.asm.util.Printer.OPCODES[insn.getOpcode()];
            if (insn instanceof VarInsnNode var) signature += " " + slots.getOrDefault(var.var, var.var);
            if (insn instanceof MethodInsnNode call) signature += " " + call.owner + "." + call.name + call.desc;
            if (insn instanceof FieldInsnNode field) signature += " " + field.owner + "." + field.name + ":" + field.desc;
            if (insn instanceof org.objectweb.asm.tree.TypeInsnNode type) signature += " " + type.desc;
            if (insn instanceof org.objectweb.asm.tree.JumpInsnNode jump) signature += " " + (labels.get(jump.label) - result.size());
            result.add(signature);
        }
        return result;
    }

    private static void identityIndex() throws Exception {
        // Never conflate two occurrences with distinct state or NBT, nor use equality callbacks.
        class Token {
            @Override public boolean equals(Object another) { throw new AssertionError("equality lookup"); }
            @Override public int hashCode() { throw new AssertionError("value hash"); }
        }
        var old = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<Token, Boolean>());
        var next = new it.unimi.dsi.fastutil.objects.ReferenceOpenHashSet<Token>();
        Token[] order = new Token[70_013];
        java.util.Arrays.setAll(order, ignored -> new Token());
        for (int pass = 0; pass < 3; pass++) {
            for (int i = 0; i < order.length; i++) {
                var item = order[(i * 37 + pass) % order.length];
                check(old.add(item) == next.add(item), "Preview material identity and first encounter");
            }
        }
        check(next.size() == order.length, "Every distinct identity reached the index");
        // Confirm that the tested collection is the one used by the transformed widget source.
        var node = new ClassNode();
        try (var in = PreviewMaterialRowsRegression.class.getClassLoader().getResourceAsStream(
                "com/gtl/enhancedcore/client/preview/LazyMultiblockPreviewWidget.class")) {
            if (in == null) throw new AssertionError("Missing lazy widget");
            new ClassReader(in).accept(node, 0);
        }
        var index = node.methods.stream().filter(m -> m.name.equals("addIndexedMaterials")).findFirst().orElseThrow();
        check(calls(index, "it/unimi/dsi/fastutil/objects/ReferenceOpenHashSet", "<init>") == 1,
                "Use one identity-only table across all matching shapes");
    }

    private static ClassNode hooks(String name, ClassNode target) throws Exception {
        var entry = "com/gtl/enhancedcore/mixin/gtlcore/client/" + name + ".class";
        var mixin = new ClassNode();
        try (var input = PreviewMaterialRowsRegression.class.getClassLoader().getResourceAsStream(entry)) {
            if (input == null) throw new AssertionError("Missing compiled Mixin: " + name);
            new ClassReader(input).accept(mixin, 0);
        }
        for (var field : mixin.fields) {
            if (annotations(field.visibleAnnotations, field.invisibleAnnotations).stream()
                    .anyMatch(annotation -> annotation.desc.endsWith("/Shadow;"))) {
                check(target.fields.stream().anyMatch(actual -> actual.name.equals(field.name) && actual.desc.equals(field.desc)),
                        name + " shadow field exists: " + field.name);
            }
        }
        int injections = 0;
        for (var hook : mixin.methods) {
            for (var annotation : annotations(hook.visibleAnnotations, hook.invisibleAnnotations)) {
                if (annotation.desc.endsWith("/Shadow;")) method(target, hook.name, hook.desc);
                if (!annotation.desc.endsWith("/Inject;") && !annotation.desc.endsWith("/ModifyExpressionValue;")
                        && !annotation.desc.endsWith("/WrapOperation;") && !annotation.desc.endsWith("/Redirect;")) continue;
                injections++;
                for (Object selector : (List<?>) value(annotation, "method")) {
                    var signature = (String) selector;
                    int split = signature.indexOf('(');
                    if (split >= 0) method(target, signature.substring(0, split), signature.substring(split));
                    else check(target.methods.stream().filter(actual -> actual.name.equals(signature)).count() == 1,
                            name + " injection target exists uniquely: " + signature);
                }
                Object points = value(annotation, "at");
                for (Object point : points instanceof List<?> list ? list : List.of(points)) {
                    var at = (AnnotationNode) point;
                    if ((annotation.desc.endsWith("/WrapOperation;") || annotation.desc.endsWith("/Redirect;"))
                            && "INVOKE".equals(value(at, "value"))) {
                        String invocation = (String) value(at, "target");
                        int ownerEnd = invocation.indexOf(';');
                        int descriptorStart = invocation.indexOf('(', ownerEnd);
                        long matches = 0;
                        for (Object selector : (List<?>) value(annotation, "method")) {
                            String signature = (String) selector;
                            for (var actual : target.methods) {
                                if (!(signature.equals(actual.name) || signature.equals(actual.name + actual.desc))) continue;
                                for (var instruction : actual.instructions) if (instruction instanceof MethodInsnNode call
                                        && call.owner.equals(invocation.substring(1, ownerEnd))
                                        && call.name.equals(invocation.substring(ownerEnd + 1, descriptorStart))
                                        && call.desc.equals(invocation.substring(descriptorStart))) matches++;
                            }
                        }
                        int required = (Integer) value(annotation, "require");
                        check(Integer.valueOf(required).equals(value(annotation, "allow")) && matches == required,
                                name + " matches the real installed call count: " + invocation);
                    }
                    if (!"FIELD".equals(value(at, "value"))) continue;
                    String field = (String) value(at, "target");
                    int ownerEnd = field.indexOf(';');
                    int separator = field.indexOf(':', ownerEnd);
                    check(field.substring(1, ownerEnd).equals(target.name)
                                    && target.fields.stream().anyMatch(actual -> actual.name.equals(field.substring(ownerEnd + 1, separator))
                                    && actual.desc.equals(field.substring(separator + 1))),
                            name + " injected field exists: " + field);
                }
            }
        }
        check(injections > 0, name + " contains checked injection targets");
        return mixin;
    }

    private static void candidatesClosedOnEntry(ClassNode mixin, MethodNode selection) throws Exception {
        var source = method(mixin, "enhanced$startWithCandidatesClosed",
                "(IILorg/spongepowered/asm/mixin/injection/callback/CallbackInfo;)V");
        var inject = annotations(source.visibleAnnotations, source.invisibleAnnotations).stream()
                .filter(annotation -> annotation.desc.endsWith("/Inject;")).findFirst().orElseThrow();
        var at = (AnnotationNode) ((List<?>) value(inject, "at")).getFirst();
        check(((List<?>) value(inject, "method")).equals(List.of("enter"))
                        && "HEAD".equals(value(at, "value")) && Integer.valueOf(1).equals(value(inject, "require")),
                "Candidate default is applied at the native enter HEAD");
        var axes = method(mixin, "enhanced$hideRotationOrigin",
                "(Lnet/minecraft/client/gui/GuiGraphics;Lorg/spongepowered/asm/mixin/injection/callback/CallbackInfo;)V");
        var hide = annotations(axes.visibleAnnotations, axes.invisibleAnnotations).stream()
                .filter(annotation -> annotation.desc.endsWith("/Inject;")).findFirst().orElseThrow();
        var axesAt = (AnnotationNode) ((List<?>) value(hide, "at")).getFirst();
        check(((List<?>) value(hide, "method")).equals(List.of("drawRotationOrigin"))
                        && "HEAD".equals(value(axesAt, "value"))
                        && Boolean.TRUE.equals(value(hide, "cancellable"))
                        && calls(axes, "org/spongepowered/asm/mixin/injection/callback/CallbackInfo", "cancel") == 1,
                "The complete native rotation-origin drawing is cancelled");

        var probe = new ClassNode();
        probe.version = Opcodes.V17;
        probe.access = Opcodes.ACC_PUBLIC;
        probe.name = "com/gtl/enhancedcore/audit/PreviewControlsEntryProbe";
        probe.superName = "java/lang/Object";
        for (String field : List.of("fullscreen", "showCandidates", "showModules")) {
            probe.fields.add(new FieldNode(Opcodes.ACC_PUBLIC, field, "Z", null, null));
        }
        var constructor = new MethodNode(Opcodes.ACC_PUBLIC, "<init>", "()V", null, null);
        constructor.instructions.add(new VarInsnNode(Opcodes.ALOAD, 0));
        constructor.instructions.add(new MethodInsnNode(Opcodes.INVOKESPECIAL, "java/lang/Object", "<init>", "()V", false));
        constructor.instructions.add(new InsnNode(Opcodes.RETURN));
        probe.methods.add(constructor);
        var entry = new MethodNode(Opcodes.ACC_PUBLIC, source.name, "(IILjava/lang/Object;)V", null, null);
        source.accept(entry);
        // Callback is unused; substitute Object to avoid loading the game or Mixin runtime.
        entry.visibleAnnotations = entry.invisibleAnnotations = null;
        entry.localVariables = null;
        for (var instruction : entry.instructions) if (instruction instanceof FieldInsnNode field
                && field.owner.equals(mixin.name)) field.owner = probe.name;
        probe.methods.add(entry);

        // Run the installed setCandidates branches. Only substitute a recording sink for the GUI panel.
        String sink = "java/util/concurrent/atomic/AtomicReference";
        probe.fields.add(new FieldNode(Opcodes.ACC_PUBLIC, "candidatePanel", "L" + sink + ";", null, null));
        var select = new MethodNode(Opcodes.ACC_PUBLIC, selection.name, selection.desc, null, null);
        selection.accept(select);
        select.localVariables = null;
        for (var instruction : select.instructions) {
            if (instruction instanceof FieldInsnNode field && field.owner.equals(CONTROLS)) {
                field.owner = probe.name;
                if (field.name.equals("candidatePanel")) field.desc = "L" + sink + ";";
            }
            if (instruction instanceof MethodInsnNode call && call.owner.equals(PANEL)
                    && call.name.equals("setGroups") && call.desc.equals("(Ljava/util/List;)V")) {
                call.owner = sink;
                call.name = "set";
                call.desc = "(Ljava/lang/Object;)V";
            }
        }
        probe.methods.add(select);
        var writer = new ClassWriter(ClassWriter.COMPUTE_FRAMES | ClassWriter.COMPUTE_MAXS);
        probe.accept(writer);
        byte[] bytes = writer.toByteArray();
        Class<?> type = new ClassLoader(null) {
            Class<?> define() { return defineClass(probe.name.replace('/', '.'), bytes, 0, bytes.length); }
        }.define();
        Object controls = type.getConstructor().newInstance();
        var fullscreen = type.getField("fullscreen");
        var candidates = type.getField("showCandidates");
        var enter = type.getMethod(entry.name, int.class, int.class, Object.class);
        candidates.setBoolean(controls, true);
        enter.invoke(controls, 960, 600, null);
        check(!candidates.getBoolean(controls), "Compiled production hook closes candidates on first fullscreen entry");
        fullscreen.setBoolean(controls, true);
        candidates.setBoolean(controls, true);
        enter.invoke(controls, 1280, 720, null);
        check(candidates.getBoolean(controls), "Compiled production hook keeps an open candidate panel when fullscreen resizes");

        var panel = new AtomicReference<>();
        type.getField("candidatePanel").set(controls, panel);
        var modules = type.getField("showModules");
        var set = type.getMethod("setCandidates", List.class);
        for (boolean full : new boolean[]{false, true}) {
            for (var groups : List.of(List.of(), List.of(new Object()))) {
                boolean visible = full && !groups.isEmpty();
                fullscreen.setBoolean(controls, full);
                candidates.setBoolean(controls, !visible);
                modules.setBoolean(controls, true);
                panel.set(null);
                set.invoke(controls, groups);
                check(panel.get() == groups && candidates.getBoolean(controls) == visible
                                && modules.getBoolean(controls) == !visible,
                        "only nonempty fullscreen selections open candidates and close the modules panel");
            }
        }
    }

    private static List<AnnotationNode> annotations(List<AnnotationNode> visible, List<AnnotationNode> invisible) {
        var result = new ArrayList<AnnotationNode>();
        if (visible != null) result.addAll(visible);
        if (invisible != null) result.addAll(invisible);
        return result;
    }

    private static Object value(AnnotationNode annotation, String key) {
        if (annotation.values != null) for (int i = 0; i < annotation.values.size(); i += 2) {
            if (key.equals(annotation.values.get(i))) return annotation.values.get(i + 1);
        }
        return null;
    }

    private static ClassNode read(ZipFile jar, String name) throws Exception {
        var node = new ClassNode();
        try (var stream = jar.getInputStream(jar.getEntry(name + ".class"))) {
            new ClassReader(stream).accept(node, 0);
        }
        return node;
    }

    private static MethodNode method(ClassNode owner, String name, String descriptor) {
        var matches = owner.methods.stream().filter(candidate -> candidate.name.equals(name)
                && candidate.desc.equals(descriptor)).toList();
        check(matches.size() == 1, "Installed method exists uniquely: " + owner.name + "." + name + descriptor);
        return matches.getFirst();
    }

    private static long calls(MethodNode method, String owner, String name) {
        long count = 0;
        for (var instruction : method.instructions) if (instruction instanceof MethodInsnNode call
                && call.owner.equals(owner) && call.name.equals(name)) count++;
        return count;
    }

    private static boolean fieldRead(MethodNode method, String owner, String name, String descriptor) {
        for (var instruction : method.instructions) if (instruction instanceof FieldInsnNode field
                && field.getOpcode() == Opcodes.GETFIELD && field.owner.equals(owner)
                && field.name.equals(name) && field.desc.equals(descriptor)) return true;
        return false;
    }

    private static void check(boolean value, String message) {
        assertions++;
        if (!value) throw new AssertionError(message);
    }
}
