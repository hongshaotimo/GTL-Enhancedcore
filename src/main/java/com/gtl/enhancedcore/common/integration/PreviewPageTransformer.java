package com.gtl.enhancedcore.common.integration;

import java.util.HashMap;
import java.util.Map;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.*;

/** Checked bridges retain the installed GTLCore material sorting and drop semantics. */
final class PreviewPageTransformer {
    private static final String WIDGET = "org/gtlcore/gtlcore/api/gui/PatternPreviewWidget";
    private static final String PATTERN = WIDGET + "$MBPattern";
    private static final String ACCESS = "com/gtl/enhancedcore/client/preview/PreviewPageAccess";
    private static final String PREPARATION = "com/gtl/enhancedcore/client/preview/PreviewPreparation";
    private static final String MAP = "Ljava/util/Map;";
    private static final String SET = "Ljava/util/Set;";
    private static final String POS = "Lnet/minecraft/core/BlockPos;";
    private static final String INFO = "Lcom/lowdragmc/lowdraglib/utils/BlockInfo;";
    private static final String CONTROLLER = "Lcom/gregtechceu/gtceu/api/machine/feature/multiblock/IMultiController;";
    private static final String DEFINITION = "Lcom/gregtechceu/gtceu/api/machine/MultiblockMachineDefinition;";
    private static final String SHAPE = "Lcom/gregtechceu/gtceu/api/pattern/MultiblockShapeInfo;";
    private static final String DIRECTION = "Lnet/minecraft/core/Direction;";

    private PreviewPageTransformer() {}

    static void apply(ClassNode node) {
        require(WIDGET.equals(node.name), "unexpected target " + node.name);
        require(!node.interfaces.contains(ACCESS), "duplicate page transformation");
        MethodNode initializer = method(node, "ensurePreview", "()V");
        int cacheCalls = 0;
        for (var insn : initializer.instructions.toArray()) {
            if (insn instanceof MethodInsnNode call && call.owner.equals("java/util/Map")
                    && call.name.equals("computeIfAbsent")) {
                initializer.instructions.insertBefore(call, new VarInsnNode(Opcodes.ALOAD, 0));
                call.setOpcode(Opcodes.INVOKESTATIC);
                call.owner = PREPARATION;
                call.name = "patterns";
                call.desc = "(" + MAP + "Ljava/lang/Object;Ljava/util/function/Function;Ljava/lang/Object;)Ljava/lang/Object;";
                call.itf = false;
                cacheCalls++;
            }
        }
        require(cacheCalls == 1, "ensurePreview cache calls=" + cacheCalls);
        MethodNode page = method(node, "setPage", "(ILcom/lowdragmc/lowdraglib/gui/util/ClickData;)V");
        InsnList guard = new InsnList();
        LabelNode proceed = new LabelNode();
        guard.add(new VarInsnNode(Opcodes.ALOAD, 0));
        guard.add(new VarInsnNode(Opcodes.ILOAD, 1));
        guard.add(new VarInsnNode(Opcodes.ALOAD, 2));
        guard.add(new MethodInsnNode(Opcodes.INVOKESTATIC, PREPARATION, "requestPage",
                "(Ljava/lang/Object;ILcom/lowdragmc/lowdraglib/gui/util/ClickData;)Z", false));
        guard.add(new JumpInsnNode(Opcodes.IFEQ, proceed));
        guard.add(new InsnNode(Opcodes.RETURN));
        guard.add(proceed);
        page.instructions.insert(guard);

        node.interfaces.add(ACCESS);
        MethodNode array = bridge(node, "enhanced$newPatterns", "(I)[Ljava/lang/Object;");
        array.instructions.add(new VarInsnNode(Opcodes.ILOAD, 1));
        array.instructions.add(new TypeInsnNode(Opcodes.ANEWARRAY, PATTERN));
        array.instructions.add(new InsnNode(Opcodes.ARETURN));
        var patternsField = node.fields.stream().filter(field -> field.name.equals("patterns")
                && field.desc.equals("[L" + PATTERN + ";")).toList();
        require(patternsField.size() == 1, "missing patterns field");
        patternsField.getFirst().access &= ~Opcodes.ACC_FINAL;
        MethodNode replace = bridge(node, "enhanced$replacePatterns", "([Ljava/lang/Object;)V");
        replace.instructions.add(new VarInsnNode(Opcodes.ALOAD, 0));
        replace.instructions.add(new VarInsnNode(Opcodes.ALOAD, 1));
        replace.instructions.add(new TypeInsnNode(Opcodes.CHECKCAST, "[L" + PATTERN + ";"));
        replace.instructions.add(new FieldInsnNode(Opcodes.PUTFIELD, WIDGET, "patterns", "[L" + PATTERN + ";"));
        replace.instructions.add(new InsnNode(Opcodes.RETURN));
        MethodNode world = bridge(node, "enhanced$previewWorld", "()Lcom/lowdragmc/lowdraglib/utils/TrackedDummyWorld;");
        // The deferred JEI widget needs the dummy level for matching, not a throwaway SceneWidget.
        method(node, "ensureLevel", "()V");
        world.instructions.add(new MethodInsnNode(Opcodes.INVOKESTATIC, WIDGET, "ensureLevel", "()V", false));
        world.instructions.add(new FieldInsnNode(Opcodes.GETSTATIC, WIDGET, "LEVEL",
                "Lcom/lowdragmc/lowdraglib/utils/TrackedDummyWorld;"));
        world.instructions.add(new InsnNode(Opcodes.ARETURN));
        delegate(node, "enhanced$nextRegion", "locateNextRegion", "()" + POS, true);
        delegate(node, "enhanced$previewController", "previewController", "(" + INFO + POS
                + ")Lnet/minecraft/world/level/block/entity/BlockEntity;", true);
        delegate(node, "enhanced$plainBlock", "reusableBlockInfo",
                "(Lnet/minecraft/world/level/block/state/BlockState;)" + INFO, false);
        delegate(node, "enhanced$formPreview", "loadControllerFormed",
                "(Ljava/util/Collection;" + CONTROLLER + ")V", false);
        String module = WIDGET + "$Module";
        String params = DEFINITION + SHAPE + POS + DIRECTION + DIRECTION + "Z";
        String initialize = "(" + params + ")L" + module + ";";
        method(node, "initializeModule", initialize);
        var createModule = bridge(node, "enhanced$initializeModule", "(" + params + ")Ljava/lang/Object;");
        for (int slot = 1; slot <= 5; slot++) createModule.instructions.add(new VarInsnNode(Opcodes.ALOAD, slot));
        createModule.instructions.add(new VarInsnNode(Opcodes.ILOAD, 6));
        createModule.instructions.add(new MethodInsnNode(Opcodes.INVOKESTATIC, WIDGET, "initializeModule", initialize, false));
        createModule.instructions.add(new InsnNode(Opcodes.ARETURN));
        var mc = bridge(node, "enhanced$moduleController", "(Ljava/lang/Object;)" + CONTROLLER);
        mc.instructions.add(new VarInsnNode(Opcodes.ALOAD, 1));
        mc.instructions.add(new TypeInsnNode(Opcodes.CHECKCAST, module));
        mc.instructions.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, module, "controller", "()" + CONTROLLER, false));
        mc.instructions.add(new InsnNode(Opcodes.ARETURN));
        var positions = bridge(node, "enhanced$moduleBlocks", "(Ljava/lang/Object;)Ljava/util/Set;");
        positions.instructions.add(new VarInsnNode(Opcodes.ALOAD, 1));
        positions.instructions.add(new TypeInsnNode(Opcodes.CHECKCAST, module));
        positions.instructions.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, module, "blocks", "()" + MAP, false));
        positions.instructions.add(new MethodInsnNode(Opcodes.INVOKEINTERFACE, "java/util/Map", "keySet", "()Ljava/util/Set;", true));
        positions.instructions.add(new InsnNode(Opcodes.ARETURN));
        discoverModules(node, initializer);
        extractDrop(node);
        extractFinish(node);
    }

    /** Native fix1 scans every page while attaching the toolbar. A staged page is null until first visited.
     * Keep its genuine control factory, callback, tooltip, translation and layout, including when a later page
     * is the first module host. Offscreen shapes are never built by this lookup. */
    private static void discoverModules(ClassNode node, MethodNode init) {
        MethodInsnNode match = null;
        for (var i : init.instructions) if (i instanceof MethodInsnNode c && c.owner.equals("java/util/stream/Stream")
                && c.name.equals("anyMatch") && c.desc.equals("(Ljava/util/function/Predicate;)Z")) {
            require(match == null, "ambiguous native module button scan"); match = c;
        }
        require(match != null && previousCode(match) instanceof InvokeDynamicInsnNode indy &&
                previousCode(indy) instanceof MethodInsnNode stream && stream.owner.equals("java/util/Arrays")
                && stream.name.equals("stream") && previousCode(stream) instanceof FieldInsnNode field &&
                field.owner.equals(WIDGET) && field.name.equals("patterns"), "missing fix1 module scan");
        AbstractInsnNode branch = match.getNext();
        while (branch != null && branch.getOpcode() < 0) branch = branch.getNext();
        require(branch instanceof JumpInsnNode j && j.getOpcode() == Opcodes.IFEQ, "module scan branch changed");
        var end = ((JumpInsnNode) branch).label; var last = previousCode(end);
        require(last != null && last.getOpcode() == Opcodes.POP && previousCode(last) instanceof MethodInsnNode add
                && add.owner.equals(WIDGET) && add.name.equals("addWidget"), "native module-button factory changed");
        int hints=0; for(var i=branch.getNext();i!=end;i=i.getNext()) if (i instanceof LdcInsnNode l && "gui.gtlcore.preview.module_hint".equals(l.cst)) hints++;
        require(hints==1, "native module button identity changed");
        match.setOpcode(Opcodes.INVOKESTATIC); match.owner = PREPARATION; match.name = "readyPagesMatch";
        match.desc = "(Ljava/util/stream/Stream;Ljava/util/function/Predicate;)Z"; match.itf = false;
        String flag="enhanced$moduleButtonInstalled";
        require(node.fields.stream().noneMatch(f -> f.name.equals(flag)),"duplicate module button state");
        node.fields.add(new FieldNode(Opcodes.ACC_PRIVATE | Opcodes.ACC_SYNTHETIC,flag,"Z",null,null));
        var method=bridge(node,"enhanced$discoverPageModules","(Ljava/lang/Object;)V");
        var done=new LabelNode();
        method.instructions.add(new VarInsnNode(Opcodes.ALOAD,0));
        method.instructions.add(new FieldInsnNode(Opcodes.GETFIELD,WIDGET,flag,"Z"));
        method.instructions.add(new JumpInsnNode(Opcodes.IFNE,done));
        method.instructions.add(new VarInsnNode(Opcodes.ALOAD,1));
        method.instructions.add(new JumpInsnNode(Opcodes.IFNULL,done));
        method.instructions.add(new VarInsnNode(Opcodes.ALOAD,1));
        method.instructions.add(new TypeInsnNode(Opcodes.CHECKCAST,PATTERN));
        method.instructions.add(new FieldInsnNode(Opcodes.GETFIELD,PATTERN,"modules","Ljava/util/List;"));
        method.instructions.add(new MethodInsnNode(Opcodes.INVOKEINTERFACE,"java/util/List","isEmpty","()Z",true));
        method.instructions.add(new JumpInsnNode(Opcodes.IFNE,done));
        copyRange(init,method,branch.getNext(),end,Map.of());
        method.instructions.add(markModuleButton(flag));
        method.instructions.add(done); method.instructions.add(new InsnNode(Opcodes.RETURN));
        init.instructions.insert(last,markModuleButton(flag));
    }

    private static InsnList markModuleButton(String flag) {
        var out=new InsnList();out.add(new VarInsnNode(Opcodes.ALOAD,0));out.add(new InsnNode(Opcodes.ICONST_1));
        out.add(new FieldInsnNode(Opcodes.PUTFIELD,WIDGET,flag,"Z"));return out;
    }

    private static void extractDrop(ClassNode node) {
        MethodNode original = method(node, "gatherBlockDrops", "(Lcom/lowdragmc/lowdraglib/utils/TrackedDummyWorld;" + MAP + MAP + ")" + MAP);
        AbstractInsnNode start = null, end = null;
        for (var insn : original.instructions) {
            if (insn instanceof MethodInsnNode call && call.owner.equals("java/util/Map$Entry")
                    && call.name.equals("getKey")) {
                require(start == null, "multiple drop entry reads");
                start = previousCode(insn);
            }
            if (insn instanceof FieldInsnNode field && field.getOpcode() == Opcodes.PUTFIELD
                    && field.owner.equals(WIDGET + "$PartInfo") && field.name.equals("amount")) {
                require(end == null, "multiple drop counter writes");
                end = insn.getNext();
            }
        }
        require(start instanceof VarInsnNode load && load.getOpcode() == Opcodes.ALOAD && load.var == 6
                && end != null, "drop loop signature changed");
        MethodNode drop = bridge(node, "enhanced$gatherDrop", "(" + MAP + MAP + "Ljava/util/IdentityHashMap;Ljava/util/Map$Entry;)V");
        // New upstream map 2 records native material keys; preserve it alongside the drop count.
        drop.instructions.add(new FieldInsnNode(Opcodes.GETSTATIC, WIDGET, "LEVEL",
                "Lcom/lowdragmc/lowdraglib/utils/TrackedDummyWorld;"));
        drop.instructions.add(new VarInsnNode(Opcodes.ASTORE, 5));
        copyRange(original, drop, start, end, Map.ofEntries(Map.entry(0, 5), Map.entry(2, 2), Map.entry(3, 1), Map.entry(4, 3), Map.entry(6, 4), Map.entry(7, 7), Map.entry(8, 8), Map.entry(9, 9), Map.entry(10, 10), Map.entry(11, 11)));
        drop.instructions.add(new InsnNode(Opcodes.RETURN));
    }

    private static void extractFinish(ClassNode node) {
        MethodNode original = method(node, "initializePattern",
                "(Lcom/gregtechceu/gtceu/api/pattern/MultiblockShapeInfo;)L" + PATTERN + ";");
        String ctor = "(" + MAP + MAP + CONTROLLER + "Ljava/util/List;)V";
        int found = 0;
        for (var i : original.instructions) if (i instanceof MethodInsnNode c && c.owner.equals(PATTERN)
                && c.name.equals("<init>") && c.desc.equals(ctor)) found++;
        require(found == 1, "fix1 host/module constructor changed");
        var finish = bridge(node, "enhanced$finishPattern",
                "(" + MAP + CONTROLLER + MAP + "Ljava/util/List;)Ljava/lang/Object;");
        finish.instructions.add(new TypeInsnNode(Opcodes.NEW, PATTERN));
        finish.instructions.add(new InsnNode(Opcodes.DUP));
        for (int slot : new int[]{1, 3, 2, 4}) finish.instructions.add(new VarInsnNode(Opcodes.ALOAD, slot));
        finish.instructions.add(new MethodInsnNode(Opcodes.INVOKESPECIAL, PATTERN, "<init>", ctor, false));
        finish.instructions.add(new InsnNode(Opcodes.ARETURN));
    }

    private static void copyRange(MethodNode original, MethodNode target, AbstractInsnNode start,
            AbstractInsnNode end, Map<Integer, Integer> locals) {
        Map<LabelNode, LabelNode> labels = new HashMap<>();
        for (var insn = start; insn != end; insn = insn.getNext()) {
            require(insn != null, "invalid extraction range");
            if (insn instanceof LabelNode label) labels.put(label, new LabelNode());
        }
        for (var insn = start; insn != end; insn = insn.getNext()) {
            if (insn instanceof FrameNode || insn instanceof LineNumberNode) continue;
            if (insn instanceof JumpInsnNode jump) require(labels.containsKey(jump.label), "extraction jumps outside phase");
            var clone = insn.clone(labels);
            if (clone instanceof VarInsnNode variable && !locals.isEmpty()) {
                require(locals.containsKey(variable.var), "unexpected phase local " + variable.var);
                variable.var = locals.get(variable.var);
            }
            target.instructions.add(clone);
        }
        for (var handler : original.tryCatchBlocks) {
            boolean overlaps = labels.containsKey(handler.start) || labels.containsKey(handler.end) || labels.containsKey(handler.handler);
            require(!overlaps, "extracted phase acquired an exception handler");
        }
    }

    private static AbstractInsnNode previousCode(AbstractInsnNode insn) {
        do { insn = insn.getPrevious(); } while (insn != null && insn.getOpcode() < 0);
        return insn;
    }

    private static void delegate(ClassNode node, String bridgeName, String original, String descriptor, boolean isStatic) {
        method(node, original, descriptor);
        MethodNode bridge = bridge(node, bridgeName, descriptor);
        if (!isStatic) bridge.instructions.add(new VarInsnNode(Opcodes.ALOAD, 0));
        int slot = 1;
        for (Type argument : Type.getArgumentTypes(descriptor)) {
            bridge.instructions.add(new VarInsnNode(argument.getOpcode(Opcodes.ILOAD), slot));
            slot += argument.getSize();
        }
        bridge.instructions.add(new MethodInsnNode(isStatic ? Opcodes.INVOKESTATIC : Opcodes.INVOKESPECIAL,
                WIDGET, original, descriptor, false));
        bridge.instructions.add(new InsnNode(Type.getReturnType(descriptor).getOpcode(Opcodes.IRETURN)));
    }

    private static MethodNode bridge(ClassNode node, String name, String descriptor) {
        require(node.methods.stream().noneMatch(method -> method.name.equals(name)), "duplicate bridge " + name);
        MethodNode method = new MethodNode(Opcodes.ACC_PUBLIC | Opcodes.ACC_SYNTHETIC, name, descriptor, null, null);
        // Mixin's final writer recomputes frames and maxima for these generated methods.
        method.maxStack = 16;
        method.maxLocals = 32;
        node.methods.add(method);
        return method;
    }

    private static MethodNode method(ClassNode node, String name, String descriptor) {
        var matches = node.methods.stream().filter(method -> method.name.equals(name) && method.desc.equals(descriptor)).toList();
        require(matches.size() == 1, "expected one " + name + descriptor + ", found " + matches.size());
        return matches.getFirst();
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new IllegalStateException("GTLCore staged preview: " + message);
    }
}
