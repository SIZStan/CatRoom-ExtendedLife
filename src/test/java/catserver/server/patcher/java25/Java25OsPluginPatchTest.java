package catserver.server.patcher.java25;

import catserver.server.CatServerConfig;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.JumpInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TryCatchBlockNode;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.jar.JarFile;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class Java25OsPluginPatchTest {
    private static final Path PLUGINS = Path.of("F:/mcdata/定制相关/1.12.2-cleanroom-server/os_test/plugins");

    @TempDir Path temp;

    @Test
    void voidGenFallsBackWhenConfigIsNotAnObjectAndSkipsNullDisable() throws Exception {
        Path jarPath = PLUGINS.resolve("VoidGen-2.2.1.jar");
        assumeTrue(Files.isRegularFile(jarPath), "VoidGen jar is not available");
        Map<String, byte[]> classes = new HashMap<>();
        try (JarFile jar = new JarFile(jarPath.toFile())) {
            jar.stream().forEach(entry -> {
                if (!entry.getName().endsWith(".class")) return;
                try (InputStream in = jar.getInputStream(entry)) {
                    classes.put(entry.getName().substring(0, entry.getName().length() - 6).replace('/', '.'), in.readAllBytes());
                } catch (Exception e) {
                    throw new RuntimeException(e);
                }
            });
            byte[] plugin = Java25VoidGenPatcher.patchDisable(classes.get(Java25VoidGenPatcher.PLUGIN.replace('/', '.')));
            byte[] config = Java25VoidGenPatcher.patchConfig(classes.get(Java25VoidGenPatcher.CONFIG.replace('/', '.')));
            classes.put(Java25VoidGenPatcher.PLUGIN.replace('/', '.'), plugin);
            classes.put(Java25VoidGenPatcher.CONFIG.replace('/', '.'), config);
            assertTrue(hasNullGuard(plugin));
            assertTrue(catchesRuntimeException(config));
            JarPatchLoader loader = new JarPatchLoader(classes);
            // loadClass alone can defer verification until VoidGen is enabled.
            Class.forName(Java25VoidGenPatcher.PLUGIN.replace('/', '.'), true, loader);
            Class.forName(Java25VoidGenPatcher.CONFIG.replace('/', '.'), true, loader);
            assertNull(Java25VoidGenPatcher.prepare("VoidGen", "2.2.1", jar, false, 25, message -> { }, message -> fail(message)));
        }
    }

    @Test
    void configWritesNewJava25Switches() throws Exception {
        Path file = temp.resolve("catserver.yml");
        var config = new CatServerConfig(file.toString());
        config.loadConfig();
        assertTrue(config.enableVoidGenJsonCompatible);
        var yaml = YamlConfiguration.loadConfiguration(file.toFile());
        assertTrue(yaml.getBoolean("plugin.java25patcher.enableVoidGenJsonCompatible"));
    }

    private static boolean hasNullGuard(byte[] plugin) {
        ClassNode node = new ClassNode();
        new ClassReader(plugin).accept(node, 0);
        for (MethodNode method : node.methods) {
            if (!method.name.equals("onDisable")) continue;
            for (AbstractInsnNode instruction : method.instructions) {
                if (instruction instanceof JumpInsnNode jump && jump.getOpcode() == Opcodes.IFNULL) return true;
            }
        }
        return false;
    }

    private static boolean catchesRuntimeException(byte[] config) {
        ClassNode node = new ClassNode();
        new ClassReader(config).accept(node, 0);
        for (MethodNode method : node.methods) {
            if (!method.name.equals("b")) continue;
            for (TryCatchBlockNode block : method.tryCatchBlocks) {
                if ("java/lang/RuntimeException".equals(block.type)) return true;
            }
        }
        return false;
    }

    private static final class JarPatchLoader extends ClassLoader {
        private final Map<String, byte[]> classes;

        JarPatchLoader(Map<String, byte[]> classes) {
            super(Java25OsPluginPatchTest.class.getClassLoader());
            this.classes = classes;
        }

        @Override
        protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
            if (classes.containsKey(name)) {
                Class<?> loaded = findLoadedClass(name);
                if (loaded == null) loaded = findClass(name);
                if (resolve) resolveClass(loaded);
                return loaded;
            }
            return super.loadClass(name, resolve);
        }

        @Override
        protected Class<?> findClass(String name) throws ClassNotFoundException {
            byte[] bytes = classes.get(name);
            if (bytes == null) throw new ClassNotFoundException(name);
            return defineClass(name, bytes, 0, bytes.length);
        }
    }
}
