package catserver.server.patcher.java25;

import catserver.server.CatServerConfig;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TypeInsnNode;

import javax.script.ScriptEngine;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.jar.JarOutputStream;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class Java25DragonCorePatcherTest {
    @TempDir Path temp;

    @Test
    void legacyFactoryIsMissingButPatchedCallUsesStandaloneNashorn() throws Exception {
        String binaryName = Java25DragonCorePatcher.SCRIPT_UTIL.replace('/', '.');
        byte[] legacy = probe(Java25DragonCorePatcher.SCRIPT_UTIL, Java25DragonCorePatcher.LEGACY_FACTORY);
        var failure = assertThrows(java.lang.reflect.InvocationTargetException.class,
                () -> new ProbeLoader(binaryName, legacy).loadClass(binaryName).getMethod("create").invoke(null));
        assertInstanceOf(NoClassDefFoundError.class, failure.getCause());

        byte[] patched = Java25DragonCorePatcher.patchScriptUtil(legacy);
        Object engine = new ProbeLoader(binaryName, patched).loadClass(binaryName).getMethod("create").invoke(null);
        assertInstanceOf(ScriptEngine.class, engine);
        assertTrue(engine.getClass().getName().startsWith("org.openjdk.nashorn."));
        assertEquals("ok", String.valueOf(((ScriptEngine) engine).eval("'ok'")));
        assertFalse(referencesFactory(patched, Java25DragonCorePatcher.LEGACY_FACTORY));
        assertTrue(referencesFactory(patched, Java25DragonCorePatcher.STANDALONE_FACTORY));
    }

    @Test
    void disabledWrongPluginWrongVersionAndWrongJavaSkipBeforeReadingJar() {
        var messages = new ArrayList<String>();
        var warnings = new ArrayList<String>();
        assertNull(Java25DragonCorePatcher.prepare("DragonCore", "2.6.2.9", null, false, 25, messages::add, warnings::add));
        assertNull(Java25DragonCorePatcher.prepare("DragonCoreHelper", "2.6.2.9", null, true, 25, messages::add, warnings::add));
        assertNull(Java25DragonCorePatcher.prepare("DragonCore", "2.6.2.8", null, true, 25, messages::add, warnings::add));
        assertNull(Java25DragonCorePatcher.prepare("DragonCore", "2.6.2.9", null, true, 21, messages::add, warnings::add));
        assertEquals(3, messages.size());
        assertTrue(messages.getFirst().contains("enableDragonCoreNashornCompatible"));
        assertTrue(warnings.isEmpty());
    }

    @Test
    void unrecognizedClassRejectsPatch() throws Exception {
        Path file = temp.resolve("unrecognized.jar");
        try (var out = new JarOutputStream(Files.newOutputStream(file))) {
            out.putNextEntry(new JarEntry(Java25DragonCorePatcher.SCRIPT_UTIL + ".class"));
            out.write(probe(Java25DragonCorePatcher.SCRIPT_UTIL, Java25DragonCorePatcher.LEGACY_FACTORY));
            out.closeEntry();
        }
        var warnings = new ArrayList<String>();
        try (var jar = new JarFile(file.toFile())) {
            assertNull(Java25DragonCorePatcher.prepare("DragonCore", "2.6.2.9", jar, true, 25,
                    message -> fail("Must not report success"), warnings::add));
        }
        assertTrue(warnings.getFirst().contains("NOT applied"));
    }

    @Test
    void configCreatesDefaultAndPreservesExplicitDisabledValue() throws Exception {
        Path file = temp.resolve("catserver.yml");
        Files.writeString(file, "plugin:\n  patcher:\n    enableEssentialsNewVersionCompatible: false\n");
        var config = new CatServerConfig(file.toString());
        config.loadConfig();
        assertFalse(config.enableEssentialsNewVersionCompatible);
        assertTrue(config.enableEssentialsLegacyCurrencyCompatible);
        assertTrue(config.enableDragonCoreNashornCompatible);
        var yaml = YamlConfiguration.loadConfiguration(file.toFile());
        String key = "plugin.java25patcher.enableDragonCoreNashornCompatible";
        assertTrue(yaml.getBoolean(key));
        yaml.set(key, false);
        yaml.set("plugin.patcher.enableEssentialsNewVersionCompatible", true);
        yaml.save(file.toFile());
        config.loadConfig();
        assertFalse(config.enableDragonCoreNashornCompatible);
        assertTrue(config.enableEssentialsNewVersionCompatible);
        assertTrue(config.enableEssentialsLegacyCurrencyCompatible);
    }

    @Test
    void actualPluginJarRewritesOnlyTheVerifiedScriptUtil() throws Exception {
        String configured = System.getenv("CATROOM_DRAGONCORE_TEST_JAR");
        Path file = configured != null ? Path.of(configured)
                : Path.of("F:/mcdata/定制相关/1.12.2-cleanroom-server/plugins/DragonCore-2.6.2.9-jar-with-dependencies.jar");
        assumeTrue(Files.isRegularFile(file), "DragonCore 2.6.2.9 jar is not available");
        var info = new ArrayList<String>();
        var warnings = new ArrayList<String>();
        try (var jar = new JarFile(file.toFile())) {
            var patcher = Java25DragonCorePatcher.prepare("DragonCore", "2.6.2.9", jar, true, 25, info::add, warnings::add);
            assertNotNull(patcher);
            byte[] patched = patcher.getPatchedClass(Java25DragonCorePatcher.SCRIPT_UTIL.replace('/', '.'));
            assertNotNull(patched);
            assertNull(patcher.getPatchedClass("eos.moe.dragoncore.DragonCore"));
            assertFalse(referencesFactory(patched, Java25DragonCorePatcher.LEGACY_FACTORY));
            assertTrue(referencesFactory(patched, Java25DragonCorePatcher.STANDALONE_FACTORY));
            ClassNode node = new ClassNode();
            new ClassReader(patched).accept(node, 0);
            assertEquals(Java25DragonCorePatcher.SCRIPT_UTIL, node.name);
            assertEquals(1, info.size());
            assertTrue(info.getFirst().contains("org.openjdk.nashorn"));
            assertTrue(warnings.isEmpty());
        }
    }

    private static boolean referencesFactory(byte[] bytes, String internalName) {
        ClassNode node = new ClassNode();
        new ClassReader(bytes).accept(node, 0);
        for (MethodNode method : node.methods) {
            for (AbstractInsnNode instruction : method.instructions) {
                if (instruction instanceof TypeInsnNode type && internalName.equals(type.desc)) return true;
                if (instruction instanceof MethodInsnNode call && internalName.equals(call.owner)) return true;
            }
        }
        return false;
    }

    /** Same call shape as ScriptUtil.init, without Bukkit, so the patched factory can actually run. */
    private static byte[] probe(String internalName, String factory) {
        ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_FRAMES);
        writer.visit(Opcodes.V1_8, Opcodes.ACC_PUBLIC | Opcodes.ACC_SUPER, internalName, null, "java/lang/Object", null);
        MethodVisitor init = writer.visitMethod(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC, "init", "()V", null, null);
        init.visitCode();
        org.objectweb.asm.Label start = new org.objectweb.asm.Label();
        org.objectweb.asm.Label end = new org.objectweb.asm.Label();
        org.objectweb.asm.Label handler = new org.objectweb.asm.Label();
        org.objectweb.asm.Label done = new org.objectweb.asm.Label();
        init.visitTryCatchBlock(start, end, handler, "java/lang/Exception");
        init.visitLabel(start);
        init.visitTypeInsn(Opcodes.NEW, factory);
        init.visitInsn(Opcodes.DUP);
        init.visitMethodInsn(Opcodes.INVOKESPECIAL, factory, "<init>", "()V", false);
        init.visitMethodInsn(Opcodes.INVOKEVIRTUAL, factory, "getScriptEngine", "()Ljavax/script/ScriptEngine;", false);
        init.visitInsn(Opcodes.POP);
        init.visitLabel(end);
        init.visitJumpInsn(Opcodes.GOTO, done);
        init.visitLabel(handler);
        init.visitInsn(Opcodes.POP);
        init.visitLabel(done);
        init.visitInsn(Opcodes.RETURN);
        init.visitMaxs(0, 0);
        init.visitEnd();
        MethodVisitor create = writer.visitMethod(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC, "create",
                "()Ljavax/script/ScriptEngine;", null, null);
        create.visitCode();
        create.visitTypeInsn(Opcodes.NEW, factory);
        create.visitInsn(Opcodes.DUP);
        create.visitMethodInsn(Opcodes.INVOKESPECIAL, factory, "<init>", "()V", false);
        create.visitMethodInsn(Opcodes.INVOKEVIRTUAL, factory, "getScriptEngine", "()Ljavax/script/ScriptEngine;", false);
        create.visitInsn(Opcodes.ARETURN);
        create.visitMaxs(0, 0);
        create.visitEnd();
        writer.visitEnd();
        return writer.toByteArray();
    }

    private static final class ProbeLoader extends ClassLoader {
        private final String binaryName;
        private final byte[] bytes;

        ProbeLoader(String binaryName, byte[] bytes) {
            super(Java25DragonCorePatcherTest.class.getClassLoader());
            this.binaryName = binaryName;
            this.bytes = bytes;
        }

        @Override
        protected Class<?> findClass(String name) throws ClassNotFoundException {
            if (!binaryName.equals(name)) throw new ClassNotFoundException(name);
            return defineClass(name, bytes, 0, bytes.length);
        }
    }
}
