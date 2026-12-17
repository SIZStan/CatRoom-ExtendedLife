package catserver.server.patcher.java25;

import java.io.IOException;
import java.util.Map;
import java.util.function.Consumer;
import java.util.jar.JarFile;

/**
 * Adyeshach and AttributePlus shade the same TabooLib {@code UnsafeAccess} initializer that DungeonPlus does.
 * Each copy is pinned by plugin version and class SHA-256. Chemdah is intentionally not in this table.
 */
public final class Java25TabooLibUnsafePatcher {
    private static final Target[] TARGETS = {
            new Target("Adyeshach", "2.0.0-snapshot-17",
                    "ink/ptms/adyeshach/taboolib/library/reflex/UnsafeAccess",
                    "8ec236c745df330187c0e3f8e37acbc30c4f83db9e7c0eea68c613a42bf00ef2",
                    "enableAdyeshachUnsafeCompatible"),
            new Target("AttributePlus", "3.3.2.0",
                    "org/serverct/ersha/taboolib/library/reflex/UnsafeAccess",
                    "3fa9ea566e8a6fd931d3b88b323e56bfffd093d6faa5dda1a6d291c0833c17f6",
                    "enableAttributePlusUnsafeCompatible")
    };

    private final Map<String, byte[]> patchedClasses;

    private Java25TabooLibUnsafePatcher(String internalName, byte[] unsafeAccess) {
        patchedClasses = Map.of(internalName.replace('/', '.'), unsafeAccess);
    }

    public static Java25TabooLibUnsafePatcher prepare(String pluginName, String version, JarFile jar, boolean enabled,
                                                       int javaVersion, Consumer<String> info, Consumer<String> warning) {
        Target target = null;
        for (Target candidate : TARGETS) {
            if (candidate.pluginName.equals(pluginName)) {
                target = candidate;
                break;
            }
        }
        if (target == null) return null;
        String prefix = "[Java25Patcher] " + pluginName + " " + version + " / taboo-unsafe: ";
        if (!enabled) {
            info.accept(prefix + "disabled by plugin.java25patcher." + target.configKey + " (restart required).");
            return null;
        }
        if (javaVersion != 25) {
            info.accept(prefix + "skipped; verified only on Java 25, current Java is " + javaVersion + ".");
            return null;
        }
        if (!target.version.equals(version)) {
            info.accept(prefix + "skipped; supported version is " + target.version + ".");
            return null;
        }
        try {
            byte[] unsafeAccess = Java25UnsafeAccessPatch.readVerifiedClass(jar, target.internalName, target.sha256);
            Java25TabooLibUnsafePatcher patcher = new Java25TabooLibUnsafePatcher(target.internalName,
                    Java25UnsafeAccessPatch.patch(unsafeAccess, target.internalName));
            info.accept(prefix + "prepared UnsafeAccess.<clinit> without Unsafe.ensureClassInitialized; class SHA-256 check passed.");
            return patcher;
        } catch (IOException | IllegalArgumentException e) {
            warning.accept(prefix + "NOT applied: " + e.getMessage());
            return null;
        }
    }

    public byte[] getPatchedClass(String className) {
        return patchedClasses.get(className);
    }

    private static final class Target {
        private final String pluginName;
        private final String version;
        private final String internalName;
        private final String sha256;
        private final String configKey;

        private Target(String pluginName, String version, String internalName, String sha256, String configKey) {
            this.pluginName = pluginName;
            this.version = version;
            this.internalName = internalName;
            this.sha256 = sha256;
            this.configKey = configKey;
        }
    }
}
