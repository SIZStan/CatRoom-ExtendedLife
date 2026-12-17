package catserver.server.patcher.java25;

import java.io.IOException;
import java.util.Map;
import java.util.function.Consumer;
import java.util.jar.JarFile;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.MethodNode;

/**
 * AttributePlus 3.3.2.0 resolves {@code jdk.nashorn.api.scripting.NashornScriptEngineFactory} by name
 * and only falls back to {@code org.openjdk.nashorn} on {@code ClassNotFoundException}. A broken
 * {@code jdk.nashorn} is already visible, so the lookup succeeds and script-engine init dies in
 * {@code GlobalConstants} on the removed {@code jdk.internal.org.objectweb.asm.Type}.
 */
public final class Java25AttributePlusNashornPatcher {
    private static final String PATCH_ID = "attributeplus-nashorn";
    private static final String VERSION = "3.3.2.0";
    static final String FACTORY = "org/serverct/ersha/taboolib/common5/NashornCompilerKt$scriptEngineFactory$2";
    static final String LEGACY_FACTORY = "jdk.nashorn.api.scripting.NashornScriptEngineFactory";
    static final String STANDALONE_FACTORY = "org.openjdk.nashorn.api.scripting.NashornScriptEngineFactory";
    private static final String FACTORY_SHA256 = "cec03db46d802d9cfcecc04f243230878268e748ad26e793cf3331f053a15bb3";

    private final Map<String, byte[]> patchedClasses;

    private Java25AttributePlusNashornPatcher(byte[] factory) {
        patchedClasses = Map.of(FACTORY.replace('/', '.'), factory);
    }

    public static Java25AttributePlusNashornPatcher prepare(String pluginName, String version, JarFile jar, boolean enabled,
                                                             int javaVersion, Consumer<String> info, Consumer<String> warning) {
        if (!"AttributePlus".equals(pluginName)) return null;
        String prefix = "[Java25Patcher] " + pluginName + " " + version + " / " + PATCH_ID + ": ";
        if (!enabled) {
            info.accept(prefix + "disabled by plugin.java25patcher.enableAttributePlusNashornCompatible (restart required).");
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
            byte[] factory = Java25UnsafeAccessPatch.readVerifiedClass(jar, FACTORY, FACTORY_SHA256);
            Java25AttributePlusNashornPatcher patcher = new Java25AttributePlusNashornPatcher(patchFactory(factory));
            info.accept(prefix + "prepared script engine factory lookup to use org.openjdk.nashorn; class SHA-256 check passed.");
            return patcher;
        } catch (IOException | IllegalArgumentException e) {
            warning.accept(prefix + "NOT applied: " + e.getMessage());
            return null;
        }
    }

    public byte[] getPatchedClass(String className) {
        return patchedClasses.get(className);
    }

    static byte[] patchFactory(byte[] bytes) {
        ClassNode node = readClass(bytes, FACTORY);
        int replaced = 0;
        for (MethodNode method : node.methods) {
            for (AbstractInsnNode instruction : method.instructions) {
                if (instruction instanceof LdcInsnNode ldc && LEGACY_FACTORY.equals(ldc.cst)) {
                    ldc.cst = STANDALONE_FACTORY;
                    replaced++;
                }
            }
        }
        if (replaced != 1) throw new IllegalArgumentException("unexpected Nashorn factory lookup count: " + replaced);
        ClassWriter writer = new ClassWriter(0);
        node.accept(writer);
        return writer.toByteArray();
    }

    private static ClassNode readClass(byte[] bytes, String name) {
        ClassNode node = new ClassNode();
        new ClassReader(bytes).accept(node, 0);
        if (!node.name.equals(name)) throw new IllegalArgumentException("unexpected class " + node.name);
        return node;
    }
}
