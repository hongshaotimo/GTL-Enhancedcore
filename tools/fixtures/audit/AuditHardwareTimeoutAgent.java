import java.lang.instrument.ClassFileTransformer;
import java.lang.instrument.Instrumentation;
import java.security.ProtectionDomain;
import jdk.internal.org.objectweb.asm.ClassReader;
import jdk.internal.org.objectweb.asm.ClassVisitor;
import jdk.internal.org.objectweb.asm.ClassWriter;
import jdk.internal.org.objectweb.asm.MethodVisitor;
import jdk.internal.org.objectweb.asm.Opcodes;

/** Test-process-only WMI timeout. Does not edit any installed library or Windows service. */
public final class AuditHardwareTimeoutAgent {
    public static void premain(String arguments, Instrumentation instrumentation) {
        instrumentation.addTransformer(new ClassFileTransformer() {
            @Override
            public byte[] transform(ClassLoader loader, String name, Class<?> type,
                                    ProtectionDomain domain, byte[] bytes) {
                if (!"oshi/util/platform/windows/WmiQueryHandler".equals(name)) return null;
                var reader = new ClassReader(bytes);
                var writer = new ClassWriter(reader, ClassWriter.COMPUTE_MAXS);
                reader.accept(new ClassVisitor(Opcodes.ASM8, writer) {
                    @Override
                    public MethodVisitor visitMethod(int access, String method, String descriptor, String signature, String[] exceptions) {
                        var visitor = super.visitMethod(access, method, descriptor, signature, exceptions);
                        if (!method.equals("<clinit>")) return visitor;
                        return new MethodVisitor(Opcodes.ASM8, visitor) {
                            @Override
                            public void visitInsn(int opcode) {
                                if (opcode == Opcodes.RETURN) {
                                    super.visitIntInsn(Opcodes.SIPUSH, 100);
                                    super.visitFieldInsn(Opcodes.PUTSTATIC, name, "globalTimeout", "I");
                                }
                                super.visitInsn(opcode);
                            }
                        };
                    }
                }, 0);
                System.out.println("[AUDIT_ENV] WMI timeout bounded to 100ms in this test process");
                return writer.toByteArray();
            }
        });
    }
}
