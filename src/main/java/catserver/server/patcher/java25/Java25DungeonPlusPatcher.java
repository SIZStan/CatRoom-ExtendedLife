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
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;

/**
 * DungeonPlus 1.4.2's TabooLib {@code UnsafeAccess} calls
 * {@code sun.misc.Unsafe.ensureClassInitialized}. Java 25 removed that method, and the
 * initializer catches the resulting {@code NoSuchMethodError} as {@code Unsafe not found}.
 */
public final class Java25DungeonPlusPatcher {
    private static final String PATCH_ID = "dungeonplus-unsafe";
    private static final String VERSION = "1.4.2";
    static final String UNSAFE_ACCESS = "org/serverct/ersha/dungeon/taboolib/library/reflex/UnsafeAccess";
    private static final String UNSAFE_ACCESS_SHA256 = "d6d96c333c00030f4ed7efc4a59ee6648c99162c7474c1be274eb7e9e34d6467";

    private final Map<String, byte[]> patchedClasses;

    private Java25DungeonPlusPatcher(byte[] unsafeAccess) {
        patchedClasses = Map.of(UNSAFE_ACCESS.replace('/', '.'), unsafeAccess);
    }

    /** Prepare the class before the plugin main class initializes. A mismatch skips the patch. */
    public static Java25DungeonPlusPatcher prepare(String pluginName, String version, JarFile jar, boolean enabled,
                                                    int javaVersion, Consumer<String> info, Consumer<String> warning) {
        if (!"DungeonPlus".equals(pluginName)) return null;
        String prefix = "[Java25Patcher] " + pluginName + " " + version + " / " + PATCH_ID + ": ";
        if (!enabled) {
            info.accept(prefix + "disabled by plugin.java25patcher.enableDungeonPlusUnsafeCompatible (restart required).");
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
            byte[] unsafeAccess = readVerifiedClass(jar, UNSAFE_ACCESS, UNSAFE_ACCESS_SHA256);
            Java25DungeonPlusPatcher patcher = new Java25DungeonPlusPatcher(patchUnsafeAccess(unsafeAccess));
            info.accept(prefix + "prepared UnsafeAccess.<clinit> without Unsafe.ensureClassInitialized; class SHA-256 check passed.");
            return patcher;
        } catch (IOException | IllegalArgumentException e) {
            warning.accept(prefix + "NOT applied: " + e.getMessage());
            return null;
        }
    }

    public byte[] getPatchedClass(String className) {
        return patchedClasses.get(className);
    }

    static byte[] patchUnsafeAccess(byte[] bytes) {
        ClassNode node = readClass(bytes, UNSAFE_ACCESS);
        MethodNode clinit = node.methods.stream().filter(method -> method.name.equals("<clinit>"))
                .findFirst().orElseThrow(() -> new IllegalArgumentException("missing UnsafeAccess.<clinit>"));
        MethodInsnNode call = null;
        for (AbstractInsnNode instruction : clinit.instructions) {
            if (instruction instanceof MethodInsnNode method && method.owner.equals("sun/misc/Unsafe")
                    && method.name.equals("ensureClassInitialized")
                    && method.desc.equals("(Ljava/lang/Class;)V")) {
                call = method;
                break;
            }
        }
        if (call == null) {
            throw new IllegalArgumentException("missing Unsafe.ensureClassInitialized");
        }
        AbstractInsnNode lookupClass = previousOpcode(call);
        AbstractInsnNode unsafe = previousOpcode(lookupClass);
        if (!(lookupClass instanceof LdcInsnNode ldc) || !Type.getType("Ljava/lang/invoke/MethodHandles$Lookup;").equals(ldc.cst)
                || !(unsafe instanceof FieldInsnNode field) || field.getOpcode() != Opcodes.GETSTATIC
                || !field.owner.equals(UNSAFE_ACCESS) || !field.name.equals("unsafe")) {
            throw new IllegalArgumentException("unexpected ensureClassInitialized operands");
        }
        clinit.instructions.remove(unsafe);
        clinit.instructions.remove(lookupClass);
        clinit.instructions.remove(call);
        return writeClass(node);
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
        ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        node.accept(writer);
        return writer.toByteArray();
    }
}
