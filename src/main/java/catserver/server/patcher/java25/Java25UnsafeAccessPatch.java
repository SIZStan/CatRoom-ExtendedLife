package catserver.server.patcher.java25;

import java.io.IOException;
import java.io.InputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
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
 * TabooLib {@code UnsafeAccess.<clinit>} calls {@code Unsafe.ensureClassInitialized}, which Java 25 removed.
 * The initializer then reports every failure as {@code Unsafe not found}.
 */
final class Java25UnsafeAccessPatch {
    private Java25UnsafeAccessPatch() {
    }

    static byte[] patch(byte[] bytes, String internalName) {
        ClassNode node = readClass(bytes, internalName);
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
                || !field.owner.equals(internalName) || !field.name.equals("unsafe")) {
            throw new IllegalArgumentException("unexpected ensureClassInitialized operands");
        }
        clinit.instructions.remove(unsafe);
        clinit.instructions.remove(lookupClass);
        clinit.instructions.remove(call);
        return writeClass(node);
    }

    static byte[] readVerifiedClass(JarFile jar, String name, String expectedHash) throws IOException {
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
