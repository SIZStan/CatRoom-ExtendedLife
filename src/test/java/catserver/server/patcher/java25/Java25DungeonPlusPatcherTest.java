package catserver.server.patcher.java25;

import catserver.server.CatServerConfig;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.jar.JarOutputStream;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class Java25DungeonPlusPatcherTest {
    private static final Path PLUGIN_JAR = Path.of(
            "F:/mcdata/定制相关/1.12.2-cleanroom-server/os_test/plugins/DungeonPlus-1.4.2.jar");

    @TempDir Path temp;

    @Test
    void patchedInitializerRunsWithoutEnsureClassInitialized() throws Exception {
        assumeTrue(Files.isRegularFile(PLUGIN_JAR), "DungeonPlus 1.4.2 jar is not available");
        byte[] original;
        try (JarFile jar = new JarFile(PLUGIN_JAR.toFile());
             InputStream in = jar.getInputStream(jar.getJarEntry(Java25DungeonPlusPatcher.UNSAFE_ACCESS + ".class"))) {
            original = in.readAllBytes();
        }
        assertTrue(callsEnsureClassInitialized(original));
        byte[] patched = Java25DungeonPlusPatcher.patchUnsafeAccess(original);
        assertFalse(callsEnsureClassInitialized(patched));

        String binaryName = Java25DungeonPlusPatcher.UNSAFE_ACCESS.replace('/', '.');
        Class<?> type = new ProbeLoader(binaryName, patched).loadClass(binaryName);
        Object instance = type.getField("INSTANCE").get(null);
        assertNotNull(type.getMethod("getUnsafe").invoke(instance));
        assertEquals("java.lang.invoke.MethodHandles$Lookup",
                type.getMethod("getLookup").invoke(instance).getClass().getName());
    }

    @Test
    void disabledWrongPluginWrongVersionAndWrongJavaSkipBeforeReadingJar() {
        var messages = new ArrayList<String>();
        assertNull(Java25DungeonPlusPatcher.prepare("DungeonPlus", "1.4.2", null, false, 25, messages::add, message -> fail(message)));
        assertNull(Java25DungeonPlusPatcher.prepare("DungeonPlusAddon", "1.4.2", null, true, 25, messages::add, message -> fail(message)));
        assertNull(Java25DungeonPlusPatcher.prepare("DungeonPlus", "1.4.1", null, true, 25, messages::add, message -> fail(message)));
        assertNull(Java25DungeonPlusPatcher.prepare("DungeonPlus", "1.4.2", null, true, 21, messages::add, message -> fail(message)));
        assertEquals(3, messages.size());
        assertTrue(messages.getFirst().contains("enableDungeonPlusUnsafeCompatible"));
    }

    @Test
    void unrecognizedClassRejectsPatch() throws Exception {
        assumeTrue(Files.isRegularFile(PLUGIN_JAR), "DungeonPlus 1.4.2 jar is not available");
        byte[] original;
        try (JarFile jar = new JarFile(PLUGIN_JAR.toFile());
             InputStream in = jar.getInputStream(jar.getJarEntry(Java25DungeonPlusPatcher.UNSAFE_ACCESS + ".class"))) {
            original = in.readAllBytes();
        }
        byte[] mutated = original.clone();
        mutated[mutated.length - 1] ^= 0x01;
        Path file = temp.resolve("mutated.jar");
        try (JarOutputStream out = new JarOutputStream(Files.newOutputStream(file))) {
            out.putNextEntry(new JarEntry(Java25DungeonPlusPatcher.UNSAFE_ACCESS + ".class"));
            out.write(mutated);
            out.closeEntry();
        }
        var warnings = new ArrayList<String>();
        try (JarFile jar = new JarFile(file.toFile())) {
            assertNull(Java25DungeonPlusPatcher.prepare("DungeonPlus", "1.4.2", jar, true, 25,
                    message -> fail("Must not report success"), warnings::add));
        }
        assertTrue(warnings.getFirst().contains("NOT applied"));
    }

    @Test
    void configWritesDungeonPlusUnsafeSwitch() throws Exception {
        Path file = temp.resolve("catserver.yml");
        var config = new CatServerConfig(file.toString());
        config.loadConfig();
        assertTrue(config.enableDungeonPlusUnsafeCompatible);
        var yaml = YamlConfiguration.loadConfiguration(file.toFile());
        String key = "plugin.java25patcher.enableDungeonPlusUnsafeCompatible";
        assertTrue(yaml.getBoolean(key));
        yaml.set(key, false);
        yaml.save(file.toFile());
        config.loadConfig();
        assertFalse(config.enableDungeonPlusUnsafeCompatible);
    }

    private static boolean callsEnsureClassInitialized(byte[] bytes) {
        ClassNode node = new ClassNode();
        new ClassReader(bytes).accept(node, 0);
        for (MethodNode method : node.methods) {
            for (AbstractInsnNode instruction : method.instructions) {
                if (instruction instanceof MethodInsnNode call && call.owner.equals("sun/misc/Unsafe")
                        && call.name.equals("ensureClassInitialized")) {
                    return true;
                }
            }
        }
        return false;
    }

    private static final class ProbeLoader extends ClassLoader {
        private final String binaryName;
        private final byte[] bytes;

        ProbeLoader(String binaryName, byte[] bytes) {
            super(Java25DungeonPlusPatcherTest.class.getClassLoader());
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
