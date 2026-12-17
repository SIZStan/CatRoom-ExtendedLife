package catserver.server.patcher.java25;

import java.io.IOException;
import java.util.Map;
import java.util.function.Consumer;
import java.util.jar.JarFile;

/**
 * DungeonPlus 1.4.2's TabooLib {@code UnsafeAccess} calls
 * {@code sun.misc.Unsafe.ensureClassInitialized}. Java 25 removed that method, and the
 * initializer catches the resulting {@code NoSuchMethodError} as {@code Unsafe not found}.
 */
public final class Java25DungeonPlusPatcher {
    private static final String PATCH_ID = "dungeonplus-unsafe";
    private static final String VERSION = "1.4.2";
    static final String UNSAFE_ACCESS = "org/serverct/ersha/dungeon/taboolib/library/reflex/UnsafeAccess";
    private static final String UNSAFE_ACCESS_SHA256 = "d6d96c333c00030f4ed7efc4a59ee6648c99162c7474c1be274eb7e9e34d6467";

    private final Map<String, byte[]> patchedClasses;

    private Java25DungeonPlusPatcher(byte[] unsafeAccess) {
        patchedClasses = Map.of(UNSAFE_ACCESS.replace('/', '.'), unsafeAccess);
    }

    /** Prepare the class before the plugin main class initializes. A mismatch skips the patch. */
    public static Java25DungeonPlusPatcher prepare(String pluginName, String version, JarFile jar, boolean enabled,
                                                    int javaVersion, Consumer<String> info, Consumer<String> warning) {
        if (!"DungeonPlus".equals(pluginName)) return null;
        String prefix = "[Java25Patcher] " + pluginName + " " + version + " / " + PATCH_ID + ": ";
        if (!enabled) {
            info.accept(prefix + "disabled by plugin.java25patcher.enableDungeonPlusUnsafeCompatible (restart required).");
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
            byte[] unsafeAccess = Java25UnsafeAccessPatch.readVerifiedClass(jar, UNSAFE_ACCESS, UNSAFE_ACCESS_SHA256);
            Java25DungeonPlusPatcher patcher = new Java25DungeonPlusPatcher(patchUnsafeAccess(unsafeAccess));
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

    static byte[] patchUnsafeAccess(byte[] bytes) {
        return Java25UnsafeAccessPatch.patch(bytes, UNSAFE_ACCESS);
    }
}
