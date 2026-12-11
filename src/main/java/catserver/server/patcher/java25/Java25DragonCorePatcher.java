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
import org.objectweb.asm.commons.ClassRemapper;
import org.objectweb.asm.commons.SimpleRemapper;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TypeInsnNode;

/**
 * DragonCore 2.6.2.9 still constructs {@code jdk.nashorn.api.scripting.NashornScriptEngineFactory}.
 * Java 25 does not ship that class. CatRoom already provides the standalone engine as
 * {@code org.openjdk.nashorn}. {@code ScriptUtil.init} only catches {@code Exception}, so the
 * resulting {@code NoClassDefFoundError} aborts plugin enable.
 */
public final class Java25DragonCorePatcher {
    private static final String PATCH_ID = "dragoncore-nashorn";
    private static final String VERSION = "2.6.2.9";
    static final String SCRIPT_UTIL = "eos/moe/dragoncore/util/ScriptUtil";
    static final String LEGACY_FACTORY = "jdk/nashorn/api/scripting/NashornScriptEngineFactory";
    static final String STANDALONE_FACTORY = "org/openjdk/nashorn/api/scripting/NashornScriptEngineFactory";
    private static final String SCRIPT_UTIL_SHA256 = "f39eb57fc0f5299632dbc00ceeb1f4ca253397cd624f6917ab1b839157335fcd";
    private static final String ENGINE_DESC = "()Ljavax/script/ScriptEngine;";

    private final Map<String, byte[]> patchedClasses;

    private Java25DragonCorePatcher(byte[] scriptUtil) {
        patchedClasses = Map.of(SCRIPT_UTIL.replace('/', '.'), scriptUtil);
    }

    /** Prepare the class before the plugin main class initializes. A mismatch skips the patch. */
    public static Java25DragonCorePatcher prepare(String pluginName, String version, JarFile jar, boolean enabled,
                                                   int javaVersion, Consumer<String> info, Consumer<String> warning) {
        if (!"DragonCore".equals(pluginName)) return null;
        String prefix = "[Java25Patcher] " + pluginName + " " + version + " / " + PATCH_ID + ": ";
        if (!enabled) {
            info.accept(prefix + "disabled by plugin.java25patcher.enableDragonCoreNashornCompatible (restart required).");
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
            byte[] scriptUtil = readVerifiedClass(jar, SCRIPT_UTIL, SCRIPT_UTIL_SHA256);
            Java25DragonCorePatcher patcher = new Java25DragonCorePatcher(patchScriptUtil(scriptUtil));
            info.accept(prefix + "prepared ScriptUtil.init to use org.openjdk.nashorn; class SHA-256 check passed.");
            return patcher;
        } catch (IOException | IllegalArgumentException e) {
            warning.accept(prefix + "NOT applied: " + e.getMessage());
            return null;
        }
    }

    public byte[] getPatchedClass(String className) {
        return patchedClasses.get(className);
    }

    static byte[] patchScriptUtil(byte[] bytes) {
        ClassNode node = readClass(bytes, SCRIPT_UTIL);
        MethodNode init = node.methods.stream().filter(m -> m.name.equals("init") && m.desc.equals("()V"))
                .findFirst().orElseThrow(() -> new IllegalArgumentException("missing ScriptUtil.init"));
        boolean constructsLegacy = false;
        boolean readsEngine = false;
        for (AbstractInsnNode instruction : init.instructions) {
            if (instruction instanceof TypeInsnNode type && type.getOpcode() == Opcodes.NEW && LEGACY_FACTORY.equals(type.desc)) {
                constructsLegacy = true;
            }
            if (instruction instanceof MethodInsnNode call && call.getOpcode() == Opcodes.INVOKEVIRTUAL
                    && LEGACY_FACTORY.equals(call.owner) && call.name.equals("getScriptEngine") && ENGINE_DESC.equals(call.desc)) {
                readsEngine = true;
            }
        }
        if (!constructsLegacy || !readsEngine || init.tryCatchBlocks.size() != 1
                || !"java/lang/Exception".equals(init.tryCatchBlocks.get(0).type)) {
            throw new IllegalArgumentException("unexpected ScriptUtil.init Nashorn block");
        }
        // The rewrite only changes the factory owner, so the original stack and frames stay valid.
        ClassWriter writer = new ClassWriter(0);
        node.accept(new ClassRemapper(writer, new SimpleRemapper(Map.of(LEGACY_FACTORY, STANDALONE_FACTORY))));
        return writer.toByteArray();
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

    private static ClassNode readClass(byte[] bytes, String name) {
        ClassNode node = new ClassNode();
        new ClassReader(bytes).accept(node, 0);
        if (!node.name.equals(name)) throw new IllegalArgumentException("unexpected class " + node.name);
        return node;
    }
}
