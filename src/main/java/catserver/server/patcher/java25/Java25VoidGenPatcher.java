package catserver.server.patcher.java25;

import java.io.IOException;
import java.util.Map;
import java.util.function.Consumer;
import java.util.jar.JarFile;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.JumpInsnNode;
import org.objectweb.asm.tree.LabelNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TryCatchBlockNode;
import org.objectweb.asm.tree.TypeInsnNode;
import org.objectweb.asm.tree.VarInsnNode;

/**
 * VoidGen 2.2.1 treats only {@code FileNotFoundException} as a missing config. A {@code configuration.json}
 * whose root is a JSON string throws {@code JsonSyntaxException} and aborts enable before the metrics field
 * is assigned, so disable then NPEs.
 */
public final class Java25VoidGenPatcher {
    private static final String PATCH_ID = "voidgen-json";
    private static final String VERSION = "2.2.1";
    static final String PLUGIN = "de/xtkq/voidgen/VoidGen";
    static final String CONFIG = "de/xtkq/voidgen/c/a";
    private static final String PLUGIN_SHA256 = "46c4f21d4f04658fb855b7228021ef9ea77f76638fabf257218d0339b4f920d6";
    private static final String CONFIG_SHA256 = "ea2d9d38e786ef33617fd4d0d86bc18046327cd1fd7d96e7863d4b8c22057434";
    private static final String SETTINGS = "de/xtkq/voidgen/c/b";
    private static final String METRICS = "de/xtkq/voidgen/a/a";

    private final Map<String, byte[]> patchedClasses;

    private Java25VoidGenPatcher(byte[] plugin, byte[] config) {
        patchedClasses = Map.of(
                PLUGIN.replace('/', '.'), plugin,
                CONFIG.replace('/', '.'), config);
    }

    public static Java25VoidGenPatcher prepare(String pluginName, String version, JarFile jar, boolean enabled,
                                                int javaVersion, Consumer<String> info, Consumer<String> warning) {
        if (!"VoidGen".equals(pluginName)) return null;
        String prefix = "[Java25Patcher] " + pluginName + " " + version + " / " + PATCH_ID + ": ";
        if (!enabled) {
            info.accept(prefix + "disabled by plugin.java25patcher.enableVoidGenJsonCompatible (restart required).");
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
            byte[] plugin = Java25UnsafeAccessPatch.readVerifiedClass(jar, PLUGIN, PLUGIN_SHA256);
            byte[] config = Java25UnsafeAccessPatch.readVerifiedClass(jar, CONFIG, CONFIG_SHA256);
            Java25VoidGenPatcher patcher = new Java25VoidGenPatcher(patchDisable(plugin), patchConfig(config));
            info.accept(prefix + "prepared configuration.json object fallback and onDisable null guard; class SHA-256 check passed.");
            return patcher;
        } catch (IOException | IllegalArgumentException e) {
            warning.accept(prefix + "NOT applied: " + e.getMessage());
            return null;
        }
    }

    public byte[] getPatchedClass(String className) {
        return patchedClasses.get(className);
    }

    static byte[] patchDisable(byte[] bytes) {
        ClassNode node = readClass(bytes, PLUGIN);
        MethodNode onDisable = method(node, "onDisable", "()V");
        FieldInsnNode metrics = null;
        for (AbstractInsnNode instruction : onDisable.instructions) {
            if (instruction instanceof FieldInsnNode field && field.getOpcode() == Opcodes.GETFIELD
                    && field.owner.equals(PLUGIN) && field.name.equals("b")
                    && field.desc.equals("L" + METRICS + ";")) {
                metrics = field;
                break;
            }
        }
        if (metrics == null) throw new IllegalArgumentException("missing VoidGen metrics field read in onDisable");
        // The original aload stays in front of this getfield. A second getfield in front of it leaves
        // that aload on the stack when the null path jumps to return, so the two edges disagree.
        LabelNode popAndReturn = new LabelNode();
        LabelNode end = new LabelNode();
        InsnList afterRead = new InsnList();
        afterRead.add(new InsnNode(Opcodes.DUP));
        afterRead.add(new JumpInsnNode(Opcodes.IFNULL, popAndReturn));
        onDisable.instructions.insert(metrics, afterRead);
        AbstractInsnNode ret = onDisable.instructions.getLast();
        while (ret != null && ret.getOpcode() != Opcodes.RETURN) {
            ret = ret.getPrevious();
        }
        if (ret == null) throw new IllegalArgumentException("missing VoidGen.onDisable return");
        InsnList nullReturn = new InsnList();
        nullReturn.add(new JumpInsnNode(Opcodes.GOTO, end));
        nullReturn.add(popAndReturn);
        nullReturn.add(new InsnNode(Opcodes.POP));
        nullReturn.add(end);
        onDisable.instructions.insertBefore(ret, nullReturn);
        return writeClass(node);
    }

    static byte[] patchConfig(byte[] bytes) {
        ClassNode node = readClass(bytes, CONFIG);
        MethodNode load = method(node, "b", "()V");
        TryCatchBlockNode missingFile = null;
        for (TryCatchBlockNode block : load.tryCatchBlocks) {
            if ("java/io/FileNotFoundException".equals(block.type)) {
                missingFile = block;
                break;
            }
        }
        if (missingFile == null) throw new IllegalArgumentException("missing configuration.json FileNotFound handler");
        JumpInsnNode resume = null;
        for (AbstractInsnNode instruction = missingFile.handler; instruction != null; instruction = instruction.getNext()) {
            if (instruction instanceof JumpInsnNode jump && jump.getOpcode() == Opcodes.GOTO) {
                resume = jump;
                break;
            }
        }
        if (resume == null) throw new IllegalArgumentException("missing jump back to configuration writer");
        LabelNode handler = new LabelNode();
        InsnList fallback = new InsnList();
        fallback.add(handler);
        fallback.add(new InsnNode(Opcodes.POP));
        fallback.add(new VarInsnNode(Opcodes.ALOAD, 0));
        fallback.add(new FieldInsnNode(Opcodes.GETFIELD, CONFIG, "a", "Ljava/util/logging/Logger;"));
        fallback.add(new LdcInsnNode("configuration.json is not a JSON object; using the default configuration."));
        fallback.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, "java/util/logging/Logger", "warning", "(Ljava/lang/String;)V", false));
        fallback.add(new VarInsnNode(Opcodes.ALOAD, 0));
        fallback.add(new TypeInsnNode(Opcodes.NEW, SETTINGS));
        fallback.add(new InsnNode(Opcodes.DUP));
        fallback.add(new MethodInsnNode(Opcodes.INVOKESPECIAL, SETTINGS, "<init>", "()V", false));
        fallback.add(new FieldInsnNode(Opcodes.PUTFIELD, CONFIG, "c", "L" + SETTINGS + ";"));
        fallback.add(new JumpInsnNode(Opcodes.GOTO, resume.label));
        AbstractInsnNode ret = load.instructions.getLast();
        while (ret != null && ret.getOpcode() != Opcodes.RETURN) {
            ret = ret.getPrevious();
        }
        if (ret == null) throw new IllegalArgumentException("missing configuration loader return");
        // Both writer exits reach the original RETURN with an empty stack.
        // Only the exception table may enter the handler with a throwable to pop.
        load.instructions.insert(ret, fallback);
        load.tryCatchBlocks.add(new TryCatchBlockNode(missingFile.start, missingFile.end, handler, "java/lang/RuntimeException"));
        return writeClass(node);
    }

    private static MethodNode method(ClassNode node, String name, String desc) {
        for (MethodNode method : node.methods) {
            if (method.name.equals(name) && method.desc.equals(desc)) return method;
        }
        throw new IllegalArgumentException("missing " + node.name + "." + name + desc);
    }

    private static ClassNode readClass(byte[] bytes, String name) {
        ClassNode node = new ClassNode();
        new ClassReader(bytes).accept(node, 0);
        if (!node.name.equals(name)) throw new IllegalArgumentException("unexpected class " + node.name);
        return node;
    }

    private static byte[] writeClass(ClassNode node) {
        ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_FRAMES) {
            @Override
            protected String getCommonSuperClass(String type1, String type2) {
                if (type1.equals(type2)) return type1;
                return "java/lang/Object";
            }
        };
        node.accept(writer);
        return writer.toByteArray();
    }
}
