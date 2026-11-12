package catserver.server.patcher.java25;

import java.io.IOException;
import java.io.InputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Map;
import java.util.function.Consumer;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.*;

/** Per-plugin, preflighted Java 25 patches. Original plugin JARs are never modified. */
public final class Java25PluginPatcher {
    private static final String PATCH_ID = "essentials-legacy-currency";
    private static final String VERSION = "2.15.0.45";
    static final String SETTINGS = "com/earth2me/essentials/Settings";
    static final String NUMBER_UTIL = "com/earth2me/essentials/utils/NumberUtil";
    static final String SETTER = "catroom$setPrettyFormat";
    private static final String FORMAT_DESC = "Ljava/text/NumberFormat;";
    private static final String SETTER_DESC = "(" + FORMAT_DESC + ")V";
    private static final String SETTINGS_SHA256 = "5c08bf8cd1b2e225b189f5e2e99dc559ce1dbfc601015a585ac0ddda1d1db93d";
    private static final String NUMBER_UTIL_SHA256 = "1670c6b93d7e4930ccd5f7029cf38a4effb456ee841e97d2596d1a763eb2e83f";

    private final Map<String, byte[]> patchedClasses;

    private Java25PluginPatcher(byte[] settings, byte[] numberUtil) {
        patchedClasses = Map.of(SETTINGS.replace('/', '.'), settings, NUMBER_UTIL.replace('/', '.'), numberUtil);
    }

    /** Prepare both classes before initializing the plugin main class; a mismatch skips the entire patch. */
    public static Java25PluginPatcher prepare(String pluginName, String version, JarFile jar, boolean enabled,
                                              int javaVersion, Consumer<String> info, Consumer<String> warning) {
        if (!"Essentials".equals(pluginName)) return null;
        String prefix = "[Java25Patcher] " + pluginName + " " + version + " / " + PATCH_ID + ": ";
        if (!enabled) {
            info.accept(prefix + "disabled by plugin.java25patcher.enableEssentialsLegacyCurrencyCompatible (restart required).");
            return null;
        }
        if (javaVersion != 25) {
            info.accept(prefix + "skipped; verified only on Java 25, current Java is " + javaVersion + ".");
            return null;
        }
        if (!VERSION.equals(version)) {
            info.accept(prefix + "skipped; supported version is " + VERSION + ".");
            return null;
        }
        try {
            byte[] settings = readVerifiedClass(jar, SETTINGS, SETTINGS_SHA256);
            byte[] numberUtil = readVerifiedClass(jar, NUMBER_UTIL, NUMBER_UTIL_SHA256);
            Java25PluginPatcher patcher = new Java25PluginPatcher(patchSettings(settings), patchNumberUtil(numberUtil));
            info.accept(prefix + "prepared Settings._getCurrencyFormat and NumberUtil.PRETTY_FORMAT; both class SHA-256 checks passed.");
            return patcher;
        } catch (IOException | IllegalArgumentException e) {
            warning.accept(prefix + "NOT applied to either class: " + e.getMessage());
            return null;
        }
    }

    public byte[] getPatchedClass(String className) {
        return patchedClasses.get(className);
    }

    private static byte[] readVerifiedClass(JarFile jar, String name, String expectedHash) throws IOException {
        JarEntry entry = jar.getJarEntry(name + ".class");
        if (entry == null) throw new IOException("missing " + name);
        byte[] bytes;
        try (InputStream stream = jar.getInputStream(entry)) {
            bytes = stream.readAllBytes();
        }
        try {
            String hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
            if (!expectedHash.equals(hash)) throw new IOException("unrecognized bytecode for " + name + " (SHA-256 " + hash + ")");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is unavailable", e);
        }
        return bytes;
    }

    static byte[] patchNumberUtil(byte[] bytes) {
        ClassNode node = readClass(bytes, NUMBER_UTIL);
        FieldNode field = node.fields.stream().filter(f -> f.name.equals("PRETTY_FORMAT") && f.desc.equals(FORMAT_DESC))
                .findFirst().orElseThrow(() -> new IllegalArgumentException("missing PRETTY_FORMAT"));
        if ((field.access & (Opcodes.ACC_STATIC | Opcodes.ACC_FINAL)) != (Opcodes.ACC_STATIC | Opcodes.ACC_FINAL)
                || node.methods.stream().anyMatch(m -> m.name.equals(SETTER))) {
            throw new IllegalArgumentException("unexpected NumberUtil field or setter");
        }
        // Keep the original visibility; only this field needs to become mutable.
        field.access &= ~Opcodes.ACC_FINAL;
        MethodNode setter = new MethodNode(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC | Opcodes.ACC_SYNTHETIC,
                SETTER, SETTER_DESC, null, null);
        setter.instructions.add(new VarInsnNode(Opcodes.ALOAD, 0));
        setter.instructions.add(new FieldInsnNode(Opcodes.PUTSTATIC, NUMBER_UTIL, "PRETTY_FORMAT", FORMAT_DESC));
        setter.instructions.add(new InsnNode(Opcodes.RETURN));
        node.methods.add(setter);
        return writeClass(node);
    }

    static byte[] patchSettings(byte[] bytes) {
        ClassNode node = readClass(bytes, SETTINGS);
        MethodNode method = node.methods.stream().filter(m -> m.name.equals("_getCurrencyFormat")
                        && m.desc.equals("()" + FORMAT_DESC))
                .findFirst().orElseThrow(() -> new IllegalArgumentException("missing _getCurrencyFormat"));
        AbstractInsnNode start = null;
        int formatLocal = -1;
        // Preserve config reads, locale selection, DecimalFormat construction and FLOOR rounding verbatim.
        for (AbstractInsnNode instruction : method.instructions) {
            if (instruction instanceof MethodInsnNode call && call.owner.equals("java/text/DecimalFormat")
                    && call.name.equals("setRoundingMode") && call.desc.equals("(Ljava/math/RoundingMode;)V")) {
                AbstractInsnNode mode = previousOpcode(instruction);
                AbstractInsnNode format = previousOpcode(mode);
                if (mode instanceof FieldInsnNode field && field.owner.equals("java/math/RoundingMode")
                        && field.name.equals("FLOOR") && format instanceof VarInsnNode variable
                        && variable.getOpcode() == Opcodes.ALOAD) {
                    formatLocal = variable.var;
                }
            }
            if (instruction instanceof LdcInsnNode ldc && Type.getObjectType(NUMBER_UTIL).equals(ldc.cst)) {
                start = instruction;
                break;
            }
        }
        if (start == null || formatLocal < 0 || method.tryCatchBlocks.size() != 2
                || method.tryCatchBlocks.stream().anyMatch(t -> !"java/lang/NoSuchFieldException".equals(t.type)
                    && !"java/lang/IllegalAccessException".equals(t.type))) {
            throw new IllegalArgumentException("unexpected legacy currency reflection block");
        }
        // The verified method ends with the reflective write, its catch block, and returning the same formatter.
        for (AbstractInsnNode instruction = start; instruction != null;) {
            AbstractInsnNode next = instruction.getNext();
            method.instructions.remove(instruction);
            instruction = next;
        }
        method.instructions.add(new VarInsnNode(Opcodes.ALOAD, formatLocal));
        method.instructions.add(new MethodInsnNode(Opcodes.INVOKESTATIC, NUMBER_UTIL, SETTER, SETTER_DESC, false));
        method.instructions.add(new VarInsnNode(Opcodes.ALOAD, formatLocal));
        method.instructions.add(new InsnNode(Opcodes.ARETURN));
        method.tryCatchBlocks.clear();
        // Debug scopes from the deleted reflection/catch block no longer have valid end labels.
        if (method.localVariables != null) method.localVariables.clear();
        method.visibleLocalVariableAnnotations = null;
        method.invisibleLocalVariableAnnotations = null;
        return writeClass(node);
    }

    private static AbstractInsnNode previousOpcode(AbstractInsnNode instruction) {
        if (instruction == null) return null;
        do {
            instruction = instruction.getPrevious();
        } while (instruction != null && instruction.getOpcode() < 0);
        return instruction;
    }

    private static ClassNode readClass(byte[] bytes, String name) {
        ClassNode node = new ClassNode();
        new ClassReader(bytes).accept(node, 0);
        if (!node.name.equals(name)) throw new IllegalArgumentException("unexpected class " + node.name);
        return node;
    }

    private static byte[] writeClass(ClassNode node) {
        // Existing frames in the retained prefix stay valid; avoid resolving any plugin classes during preflight.
        ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        node.accept(writer);
        return writer.toByteArray();
    }
}
