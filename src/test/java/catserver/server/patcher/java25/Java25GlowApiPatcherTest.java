package catserver.server.patcher.java25;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.jar.JarOutputStream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class Java25GlowApiPatcherTest {
    private static final String VERSION = "1.4.6-SNAPSHOT";
    private static final Path GLOW = Path.of(System.getProperty("catroom.glowApiJar",
            "F:/mcdata/定制相关/1.12.2-cleanroom-server/os_test/plugins/GlowAPI_v1.4.6-SNAPSHOT.jar"));

    private static final class EntityStub {
        private static final Object FLAGS = new Object();
        private int packetId;
    }

    @Test
    void readsStaticFinalKeyAndStillWritesNormalPacketFields() throws Exception {
        assumeTrue(Files.isRegularFile(GLOW), "GlowAPI jar unavailable");
        try (JarFile jar = new JarFile(GLOW.toFile())) {
            var patcher = Java25GlowApiPatcher.prepare("GlowAPI", VERSION, jar, true, 25,
                    msg -> { }, msg -> fail(msg));
            assertNotNull(patcher);
            assertNull(patcher.getPatchedClass("org.inventivetalent.glow.GlowAPI"));
            String name = Java25GlowApiPatcher.ACCESS.replace('/', '.');
            byte[] bytes = patcher.getPatchedClass(name);
            Class<?> access = new ClassLoader(null) {
                Class<?> loadPatched() { return defineClass(name, bytes, 0, bytes.length); }
            }.loadPatched();
            var setAccessible = access.getMethod("setAccessible", Field.class);
            Field key = EntityStub.class.getDeclaredField("FLAGS");
            assertSame(key, setAccessible.invoke(null, key));
            assertTrue(Modifier.isFinal(key.getModifiers()));
            assertSame(EntityStub.FLAGS, key.get(null));

            var packet = new EntityStub();
            Field id = EntityStub.class.getDeclaredField("packetId");
            assertSame(id, setAccessible.invoke(null, id));
            id.setInt(packet, 34);
            assertEquals(34, packet.packetId);
        }
    }

    @Test
    void skipsOtherPluginsVersionsAndDisabledSwitchBeforeOpeningJar() {
        var log = new ArrayList<String>();
        assertNull(Java25GlowApiPatcher.prepare("Other", VERSION, null, true, 25, log::add, msg -> fail(msg)));
        assertTrue(log.isEmpty());
        assertNull(Java25GlowApiPatcher.prepare("GlowAPI", VERSION, null, false, 25, log::add, msg -> fail(msg)));
        assertTrue(log.getFirst().contains("enableGlowApiReflectionCompatible"));
        assertNull(Java25GlowApiPatcher.prepare("GlowAPI", VERSION, null, true, 21, log::add, msg -> fail(msg)));
        assertNull(Java25GlowApiPatcher.prepare("GlowAPI", "1.4.7", null, true, 25, log::add, msg -> fail(msg)));
        assertEquals(3, log.size());
    }

    @Test
    void rejectsDifferentBytecodeWithSamePluginVersion(@TempDir Path directory) throws Exception {
        Path file = directory.resolve("other.jar");
        try (var out = new JarOutputStream(Files.newOutputStream(file))) {
            out.putNextEntry(new JarEntry(Java25GlowApiPatcher.ACCESS + ".class"));
            out.write(42);
        }
        try (var jar = new JarFile(file.toFile())) {
            var log = new ArrayList<String>();
            assertNull(Java25GlowApiPatcher.prepare("GlowAPI", VERSION, jar, true, 25, msg -> fail(msg), log::add));
            assertTrue(log.getFirst().contains("SHA-256"));
        }
    }
}
