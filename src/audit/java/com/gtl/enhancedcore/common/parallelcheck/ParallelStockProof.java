package com.gtl.enhancedcore.common.parallelcheck;

import java.util.jar.JarFile;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.*;
import org.objectweb.asm.tree.analysis.Analyzer;
import org.objectweb.asm.tree.analysis.BasicVerifier;

/** Read an installed GTLCore as bytes. Never load the game or write back any transformed class. */
public final class ParallelStockProof {
    private static ClassNode read(byte[] bytes) {
        var node = new ClassNode();
        new ClassReader(bytes).accept(node, 0);
        return node;
    }
    private static MethodNode calculator(ClassNode c) {
        return c.methods.stream().filter(m -> m.name.equals("calculate")).findFirst().orElseThrow();
    }
    private static byte[] encode(ClassNode node) {
        var writer = new ClassWriter(0);
        node.accept(writer);
        return writer.toByteArray();
    }
    public static void main(String[] args) throws Exception {
        byte[] bytes;
        try (var jar = new JarFile(args[0])) {
            var entry = jar.getJarEntry("org/gtlcore/gtlcore/api/recipe/IParallelLogic.class");
            try (var stream = jar.getInputStream(entry)) { bytes = stream.readAllBytes(); }
        }
        var node = read(bytes);
        int before = calculator(node).instructions.size();
        OrdinaryStockBinding.bind(node);
        OrdinaryStockBinding.bind(node);
        var output = read(encode(node));
        var verified = calculator(output);
        int calls = 0;
        for (var instruction : verified.instructions) {
            if (instruction instanceof MethodInsnNode m && m.name.equals("stock")
                    && m.owner.equals("com/gtl/enhancedcore/common/parallelcheck/OrdinaryParallel")) calls++;
        }
        if (verified.instructions.size() != before + 5 || calls != 1) throw new AssertionError("observer count");
        new Analyzer<>(new BasicVerifier()).analyze(output.name, verified);

        for (int test = 0; test < 4; test++) {
            var other = read(bytes);
            var method = calculator(other);
            if (test == 0) other.name += "Unrelated";
            else if (test == 1) method.name += "Unrelated";
            else for (var insn : method.instructions) {
                if (test == 2 && insn instanceof VarInsnNode v && v.getOpcode() == Opcodes.LSTORE && v.var == 9) v.var = 13;
                if (test == 3 && insn instanceof MethodInsnNode m && m.name.equals("remove")) m.name = "unknown";
            }
            var original = encode(other);
            OrdinaryStockBinding.bind(other);
            if (!java.util.Arrays.equals(original, encode(other))) throw new AssertionError("changed shape " + test);
        }
        System.out.println("PASS stock observer " + before + " -> " + verified.instructions.size()
                + " maxStack=" + verified.maxStack + " incompatible shapes skipped=4");
    }
}
