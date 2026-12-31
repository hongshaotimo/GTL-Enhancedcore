import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.file.Path;
import java.util.jar.JarFile;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.*;
import org.objectweb.asm.util.TraceClassVisitor;

/**
 * For incremental builds only. The deployed plugin owns compatibility gates that the
 * incomplete checkout cannot recreate. Keep that exact class and take only the
 * javac-generated postApply method, after checking its entire instruction sequence.
 *
 * java -cp <asm;asm-tree;asm-util> PreserveProductionPlugin.java <base.jar> <remapped-delta.jar>
 * Writes one class file to stdout. No JARs are modified. Fail on any unexpected method change.
 */
public final class PreserveProductionPlugin implements Opcodes {
    private static final String ROOT = "com/gtl/enhancedcore/";
    private static final String PLUGIN = ROOT + "common/performance/PerformanceMixinPlugin";
    private static final String HOOK = ROOT + "common/parallelcheck/OrdinaryStockBinding";
    private static final String STOCK = "com.gtl.enhancedcore.mixin.parallelcheck.OrdinaryStockMixin";
    private static final String NEXT = ROOT + "common/performance/OverlimitCraftingHostBinding";
    private static final String NODE = "Lorg/objectweb/asm/tree/ClassNode;";
    private static final String STRING = "Ljava/lang/String;";

    private static ClassReader read(String path) throws IOException {
        try (var jar = new JarFile(Path.of(path).toFile())) {
            var entry = jar.getJarEntry(PLUGIN + ".class");
            if (entry == null) throw new IOException("Missing " + PLUGIN + " in " + path);
            try (var in = jar.getInputStream(entry)) { return new ClassReader(in); }
        }
    }

    private static ClassNode parse(ClassReader bytes, int flags) {
        var node = new ClassNode();
        bytes.accept(node, flags);
        if (!PLUGIN.equals(node.name)) throw new IllegalStateException(node.name);
        return node;
    }

    private static MethodNode post(ClassNode node) {
        var matches = node.methods.stream().filter(m -> m.name.equals("postApply")).toList();
        if (matches.size() != 1) throw new IllegalStateException("Ambiguous plugin entry point");
        return matches.getFirst();
    }

    private static String canonical(ClassNode node) {
        var out = new StringWriter();
        node.accept(new TraceClassVisitor(new PrintWriter(out)));
        return out.toString();
    }

    private static boolean local(AbstractInsnNode at, int slot) {
        return at instanceof VarInsnNode v && v.getOpcode() == ALOAD && v.var == slot;
    }

    /** This model is only for comparison. The emitted frames and labels come from the compiler. */
    private static void expectBinding(MethodNode method) {
        var body = method.instructions;
        AbstractInsnNode anchor = null;
        for (var op : body) {
            if (!(op instanceof MethodInsnNode call)) continue;
            if (HOOK.equals(call.owner)) throw new IllegalStateException("Stock binding is already installed");
            if (!NEXT.equals(call.owner) || !call.name.equals("postApply")) continue;
            if (anchor != null || call.getOpcode() != INVOKESTATIC || !call.desc.equals("(" + NODE + STRING + ")V")
                    || !local(op.getPrevious(), 3) || !local(op.getPrevious().getPrevious(), 2)) {
                throw new IllegalStateException("Changed postApply call site");
            }
            anchor = op.getPrevious().getPrevious();
        }
        if (anchor == null) throw new IllegalStateException("Missing postApply call site");
        var expected = new InsnList();
        var resume = new LabelNode();
        expected.add(new LdcInsnNode(STOCK));
        expected.add(new VarInsnNode(ALOAD, 3));
        expected.add(new MethodInsnNode(INVOKEVIRTUAL, "java/lang/String", "equals", "(Ljava/lang/Object;)Z", false));
        expected.add(new JumpInsnNode(IFEQ, resume));
        expected.add(new VarInsnNode(ALOAD, 2));
        expected.add(new MethodInsnNode(INVOKESTATIC, HOOK, "bind", "(" + NODE + ")V", false));
        expected.add(resume);
        body.insertBefore(anchor, expected);
    }

    public static void main(String[] args) throws IOException {
        if (args.length != 2) throw new IllegalArgumentException("Expected base and compiled delta");
        var original = read(args[0]);
        var addition = read(args[1]);
        var flags = ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES;
        var expected = parse(original, flags);
        expectBinding(post(expected));
        var merged = parse(original, 0);
        merged.methods.set(merged.methods.indexOf(post(merged)), post(parse(addition, 0)));
        var writer = new ClassWriter(original, 0);
        merged.accept(writer);
        var result = writer.toByteArray();
        if (!canonical(expected).equals(canonical(parse(new ClassReader(result), flags)))) {
            throw new IllegalStateException("Plugin changes extend beyond the reviewed OrdinaryStockMixin hook");
        }
        System.out.write(result);
        System.out.flush();
    }
}
