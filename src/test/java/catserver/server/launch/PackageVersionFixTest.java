package catserver.server.launch;

import org.junit.jupiter.api.Test;

import java.net.URL;
import java.net.URLClassLoader;
import java.util.jar.Attributes;
import java.util.jar.Manifest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class PackageVersionFixTest {
    @Test
    void replacesNullImplementationVersionFromManifest() throws Exception {
        Manifest manifest = new Manifest();
        Attributes attributes = manifest.getMainAttributes();
        attributes.put(Attributes.Name.MANIFEST_VERSION, "1.0");
        attributes.put(Attributes.Name.IMPLEMENTATION_TITLE, "PAPI-Expansion-Server");
        attributes.put(Attributes.Name.IMPLEMENTATION_VERSION, "2.6.2");
        attributes.put(Attributes.Name.SPECIFICATION_VERSION, "2.6");

        String packageName = "catroom.patch.pkg" + Long.toUnsignedString(System.nanoTime());
        try (NullVersionLoader loader = new NullVersionLoader()) {
            Package pkg = loader.defineEmpty(packageName);
            assertNull(pkg.getImplementationVersion());
            PackageVersionFix.apply(pkg, manifest);
            assertEquals("2.6.2", pkg.getImplementationVersion());
            assertEquals("PAPI-Expansion-Server", pkg.getImplementationTitle());
            assertEquals("2.6", pkg.getSpecificationVersion());
        }
    }

    private static final class NullVersionLoader extends URLClassLoader {
        NullVersionLoader() {
            super(new URL[0], ClassLoader.getPlatformClassLoader());
        }

        Package defineEmpty(String name) {
            return definePackage(name, null, null, null, null, null, null, null);
        }
    }
}
