package catserver.server.launch;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodType;
import java.lang.reflect.Field;
import java.net.URL;
import java.util.jar.Attributes;
import java.util.jar.Manifest;

/**
 * Java 25 keeps manifest implementation versions on {@code Package.versionInfo}.
 * Writing the final fields inside the shared null version record does not stick, so expansions
 * that read {@code Package.getImplementationVersion()} see null. Replace the whole record.
 */
public final class PackageVersionFix {
    private PackageVersionFix() {}

    public static void apply(Package pkg, Manifest manifest) {
        if (pkg == null || manifest == null) {
            return;
        }
        Attributes attr = manifest.getMainAttributes();
        if (attr == null) {
            return;
        }
        String implVersion = attr.getValue(Attributes.Name.IMPLEMENTATION_VERSION);
        if (implVersion == null || implVersion.equals(pkg.getImplementationVersion())) {
            return;
        }
        try {
            if (!Java11Support.enable || Java11Support.unsafe == null) {
                Java11Support.setup();
            }
            Object versionInfo = newVersionInfo(attr);
            Field field = Package.class.getDeclaredField("versionInfo");
            Java11Support.unsafe.putObject(pkg, Java11Support.unsafe.objectFieldOffset(field), versionInfo);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Cannot apply package implementation version for " + pkg.getName(), e);
        }
    }

    private static Object newVersionInfo(Attributes attr) throws ReflectiveOperationException {
        Class<?> type = Class.forName("java.lang.Package$VersionInfo");
        MethodHandle constructor = Java11Support.EnumHelper.trustedLookup().findConstructor(type, MethodType.methodType(
                void.class, String.class, String.class, String.class, String.class, String.class, String.class, URL.class));
        try {
            return constructor.invoke(
                    attr.getValue(Attributes.Name.SPECIFICATION_TITLE),
                    attr.getValue(Attributes.Name.SPECIFICATION_VERSION),
                    attr.getValue(Attributes.Name.SPECIFICATION_VENDOR),
                    attr.getValue(Attributes.Name.IMPLEMENTATION_TITLE),
                    attr.getValue(Attributes.Name.IMPLEMENTATION_VERSION),
                    attr.getValue(Attributes.Name.IMPLEMENTATION_VENDOR),
                    null);
        } catch (Throwable throwable) {
            throw new ReflectiveOperationException(throwable);
        }
    }
}
