package catserver.server.patcher.java25;

import java.io.IOException;
import java.util.function.Consumer;
import java.util.jar.JarFile;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodNode;

/** GlowAPI needs to read the static final entity flags key. Clearing FINAL makes
 * Java 25 request a setter for that read, which fails during DataWatcher initialization. */
public final class Java25GlowApiPatcher {
    static final String ACCESS = "org/inventivetalent/glow/reflection/util/AccessUtil";
    private static final String BINARY_NAME = ACCESS.replace('/', '.');
    private static final String SHA256 = "c6ffe395fb7c779045086a8854a4d3e8dc5f7064ca4b1025b7a372e8a3e68202";
    private static final String VERSION = "1.4.6-SNAPSHOT";
    private static final String FIELD_DESC = "(Ljava/lang/reflect/Field;)Ljava/lang/reflect/Field;";
    private final byte[] accessUtil;

    private Java25GlowApiPatcher(byte[] accessUtil) {
        this.accessUtil = accessUtil;
    }

    public static Java25GlowApiPatcher prepare(String pluginName, String version, JarFile jar, boolean enabled,
                                              int javaVersion, Consumer<String> info, Consumer<String> warning) {
        if (!"GlowAPI".equals(pluginName)) return null;
        String prefix = "[Java25Patcher] GlowAPI " + version + " / glow-reflection: ";
        if (!enabled) {
            info.accept(prefix + "disabled by plugin.java25patcher.enableGlowApiReflectionCompatible (restart required).");
            return null;
        }
        if (javaVersion != 25 || !VERSION.equals(version)) {
            info.accept(prefix + "skipped, verified only for GlowAPI " + VERSION + " on Java 25.");
            return null;
        }
        try {
            byte[] bytes = Java25UnsafeAccessPatch.readVerifiedClass(jar, ACCESS, SHA256);
            Java25GlowApiPatcher patcher = new Java25GlowApiPatcher(preserveFieldModifiers(bytes));
            info.accept(prefix + "prepared AccessUtil.setAccessible(Field) preserving final modifiers, SHA-256 verified.");
            return patcher;
        } catch (IOException | IllegalArgumentException e) {
            warning.accept(prefix + "NOT applied: " + e.getMessage());
            return null;
        }
    }

    public byte[] getPatchedClass(String name) {
        return BINARY_NAME.equals(name) ? accessUtil : null;
    }

    private static byte[] preserveFieldModifiers(byte[] bytes) {
        ClassNode node = new ClassNode();
        new ClassReader(bytes).accept(node, 0);
        if (!ACCESS.equals(node.name)) throw new IllegalArgumentException("unexpected class " + node.name);
        MethodNode method = node.methods.stream()
                .filter(m -> m.name.equals("setAccessible") && m.desc.equals(FIELD_DESC)
                        && (m.access & Opcodes.ACC_STATIC) != 0)
                .findFirst().orElseThrow(() -> new IllegalArgumentException("missing setAccessible(Field)"));
        // Keep field.setAccessible(true) and return the same Field. Only the Field
        // overload modifies Field.modifiers in the verified version of AccessUtil.
        method.instructions.clear();
        method.tryCatchBlocks.clear();
        method.localVariables = null;
        method.visitVarInsn(Opcodes.ALOAD, 0);
        method.visitInsn(Opcodes.ICONST_1);
        method.visitMethodInsn(Opcodes.INVOKEVIRTUAL, "java/lang/reflect/Field", "setAccessible", "(Z)V", false);
        method.visitVarInsn(Opcodes.ALOAD, 0);
        method.visitInsn(Opcodes.ARETURN);
        method.visitMaxs(2, 1);
        ClassWriter writer = new ClassWriter(0);
        node.accept(writer);
        return writer.toByteArray();
    }
}
