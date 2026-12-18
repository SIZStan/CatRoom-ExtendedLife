package catserver.server.patcher.java25;

import catserver.server.CatServerConfig;
import catserver.server.remapper.target.ReflectionMethods;
import co.aikar.timings.Timing;
import co.aikar.timings.Timings;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.event.Cancellable;
import org.bukkit.event.entity.EntityTransformEvent;
import org.bukkit.util.BoundingBox;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.JumpInsnNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TryCatchBlockNode;

import java.lang.reflect.Method;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.jar.JarFile;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class Java25OsPluginPatchTest {
    private static final Path PLUGINS = Path.of("F:/mcdata/定制相关/1.12.2-cleanroom-server/os_test/plugins");

    @TempDir Path temp;

    @Test
    void adyeshachAndAttributePlusInitializersRunWithoutEnsureClassInitialized() throws Exception {
        assertUnsafePatched(PLUGINS.resolve("Adyeshach-2.0.0-snapshot-17.jar"),
                "Adyeshach", "2.0.0-snapshot-17",
                "ink/ptms/adyeshach/taboolib/library/reflex/UnsafeAccess");
        assertUnsafePatched(PLUGINS.resolve("AttributePlus-3.3.2.0.jar"),
                "AttributePlus", "3.3.2.0",
                "org/serverct/ersha/taboolib/library/reflex/UnsafeAccess");
    }

    @Test
    void tabooLibPatchSkipsOtherPluginsAndDisabledSwitch() {
        var messages = new ArrayList<String>();
        assertNull(Java25TabooLibUnsafePatcher.prepare("Chemdah", "0.3.18", null, true, 25, messages::add, message -> fail(message)));
        assertNull(Java25TabooLibUnsafePatcher.prepare("Adyeshach", "2.0.0-snapshot-17", null, false, 25, messages::add, message -> fail(message)));
        assertNull(Java25TabooLibUnsafePatcher.prepare("AttributePlus", "3.3.1.0", null, true, 25, messages::add, message -> fail(message)));
        assertEquals(2, messages.size());
        assertTrue(messages.get(0).contains("enableAdyeshachUnsafeCompatible"));
        assertTrue(messages.get(1).contains("supported version"));
    }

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
    void legacyBukkitTypesUsedByMythicPluginsExist() {
        EntityTransformEvent event = new EntityTransformEvent(null, null, EntityTransformEvent.TransformReason.UNKNOWN);
        assertTrue(event instanceof Cancellable);
        event.setCancelled(true);
        assertTrue(event.isCancelled());
        assertNull(event.getTransformedEntity());
        assertTrue(event.getTransformedEntities().isEmpty());

        BoundingBox box = new BoundingBox(0, 0, 0, 4, 2, 6);
        assertTrue(box.contains(1, 1, 1));
        assertFalse(box.contains(4, 1, 1));
        assertEquals(2, box.getCenterX(), 0.0001);
        assertEquals(1, box.getCenterY(), 0.0001);
        assertTrue(box.clone().expand(1).overlaps(box));

        Timing timing = Timings.of(null, "mythic", null);
        timing.startTimingIfSync();
        timing.stopTimingIfSync();
    }

    @Test
    void configWritesNewJava25Switches() throws Exception {
        Path file = temp.resolve("catserver.yml");
        var config = new CatServerConfig(file.toString());
        config.loadConfig();
        assertTrue(config.enableAdyeshachUnsafeCompatible);
        assertTrue(config.enableAttributePlusUnsafeCompatible);
        assertTrue(config.enableAttributePlusNashornCompatible);
        assertTrue(config.enableVoidGenJsonCompatible);
        assertTrue(config.enableGlowApiReflectionCompatible);
        var yaml = YamlConfiguration.loadConfiguration(file.toFile());
        assertTrue(yaml.getBoolean("plugin.java25patcher.enableAdyeshachUnsafeCompatible"));
        assertTrue(yaml.getBoolean("plugin.java25patcher.enableAttributePlusUnsafeCompatible"));
        assertTrue(yaml.getBoolean("plugin.java25patcher.enableAttributePlusNashornCompatible"));
        assertTrue(yaml.getBoolean("plugin.java25patcher.enableVoidGenJsonCompatible"));
        assertTrue(yaml.getBoolean("plugin.java25patcher.enableGlowApiReflectionCompatible"));
    }

    @Test
    void attributePlusResolvesStandaloneNashornFactory() throws Exception {
        Path jarPath = PLUGINS.resolve("AttributePlus-3.3.2.0.jar");
        assumeTrue(Files.isRegularFile(jarPath), "AttributePlus jar is not available");
        try (JarFile jar = new JarFile(jarPath.toFile())) {
            byte[] patched = Java25AttributePlusNashornPatcher.patchFactory(
                    Java25UnsafeAccessPatch.readVerifiedClass(jar, Java25AttributePlusNashornPatcher.FACTORY,
                            "cec03db46d802d9cfcecc04f243230878268e748ad26e793cf3331f053a15bb3"));
            assertEquals(Java25AttributePlusNashornPatcher.STANDALONE_FACTORY, factoryLookup(patched));
            Java25AttributePlusNashornPatcher patcher = Java25AttributePlusNashornPatcher.prepare(
                    "AttributePlus", "3.3.2.0", jar, true, 25, message -> { }, message -> fail(message));
            assertNotNull(patcher);
            assertNotNull(patcher.getPatchedClass(Java25AttributePlusNashornPatcher.FACTORY.replace('/', '.')));
            assertNull(Java25AttributePlusNashornPatcher.prepare("AttributePlus", "3.3.2.0", jar, false, 25,
                    message -> { }, message -> fail(message)));
        }
    }

    @Test
    void timingsLookupMatchesParameterTypeByNameWhenLoadersDiffer() throws Exception {
        ClassWriter writer = new ClassWriter(0);
        writer.visit(Opcodes.V1_8, Opcodes.ACC_PUBLIC | Opcodes.ACC_ABSTRACT | Opcodes.ACC_INTERFACE,
                "co/aikar/timings/Timing", null, "java/lang/Object", null);
        writer.visitEnd();
        Class<?> foreignTiming = new ForeignTimingLoader().define(writer.toByteArray());
        assertNotEquals(Timing.class, foreignTiming);
        Method method = ReflectionMethods.getDeclaredMethod(Timings.class, "of",
                Class.forName("org.bukkit.plugin.Plugin"), String.class, foreignTiming);
        assertEquals(Timing.class, method.getParameterTypes()[2]);
        assertEquals("of", method.getName());
    }

    private static void assertUnsafePatched(Path jarPath, String plugin, String version, String internalName) throws Exception {
        assumeTrue(Files.isRegularFile(jarPath), jarPath + " is not available");
        String binaryName = internalName.replace('/', '.');
        byte[] original;
        try (JarFile jar = new JarFile(jarPath.toFile());
             InputStream in = jar.getInputStream(jar.getJarEntry(internalName + ".class"))) {
            original = in.readAllBytes();
        }
        assertTrue(callsEnsureClassInitialized(original));
        byte[] patched = Java25UnsafeAccessPatch.patch(original, internalName);
        assertFalse(callsEnsureClassInitialized(patched));
        Class<?> type = new ProbeLoader(binaryName, patched).loadClass(binaryName);
        Object instance = type.getField("INSTANCE").get(null);
        assertNotNull(type.getMethod("getUnsafe").invoke(instance));
        assertEquals("java.lang.invoke.MethodHandles$Lookup", type.getMethod("getLookup").invoke(instance).getClass().getName());

        try (JarFile jar = new JarFile(jarPath.toFile())) {
            Java25TabooLibUnsafePatcher patcher = Java25TabooLibUnsafePatcher.prepare(plugin, version, jar, true, 25,
                    message -> { }, message -> fail(message));
            assertNotNull(patcher);
            assertNotNull(patcher.getPatchedClass(binaryName));
            assertNull(patcher.getPatchedClass("other.Class"));
        }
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

    private static String factoryLookup(byte[] bytes) {
        ClassNode node = new ClassNode();
        new ClassReader(bytes).accept(node, 0);
        String found = null;
        for (MethodNode method : node.methods) {
            for (AbstractInsnNode instruction : method.instructions) {
                if (instruction instanceof LdcInsnNode ldc && ldc.cst instanceof String text
                        && text.contains("NashornScriptEngineFactory")) {
                    assertNull(found);
                    found = text;
                }
            }
        }
        return found;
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

    private static final class ForeignTimingLoader extends ClassLoader {
        private ForeignTimingLoader() {
            super(null);
        }

        private Class<?> define(byte[] bytes) {
            return defineClass("co.aikar.timings.Timing", bytes, 0, bytes.length);
        }
    }

    private static final class ProbeLoader extends ClassLoader {
        private final String binaryName;
        private final byte[] bytes;

        ProbeLoader(String binaryName, byte[] bytes) {
            super(Java25OsPluginPatchTest.class.getClassLoader());
            this.binaryName = binaryName;
            this.bytes = bytes;
        }

        @Override
        protected Class<?> findClass(String name) throws ClassNotFoundException {
            if (!binaryName.equals(name)) throw new ClassNotFoundException(name);
            return defineClass(name, bytes, 0, bytes.length);
        }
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
