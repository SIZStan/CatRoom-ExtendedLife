package org.bukkit.plugin.java;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.JarURLConnection;
import java.net.MalformedURLException;
import java.net.URL;
import java.net.URLClassLoader;
import java.security.CodeSigner;
import java.security.CodeSource;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.jar.Attributes;
import java.util.jar.JarFile;
import java.util.jar.Manifest;

import catroom.asm.GuavaFuturesFix;
import io.netty.util.internal.ConcurrentSet;
import net.minecraft.launchwrapper.LaunchClassLoader;
import net.minecraft.server.MinecraftServer;
import org.apache.commons.lang3.Validate;
import org.bukkit.plugin.InvalidPluginException;
import org.bukkit.plugin.PluginDescriptionFile;

import catserver.server.CatServer;
import catserver.server.patcher.IPatcher;
import catserver.server.patcher.PatcherManager;
import catserver.server.launch.PackageVersionFix;
import catserver.server.patcher.java25.Java25AttributePlusNashornPatcher;
import catserver.server.patcher.java25.Java25DragonCorePatcher;
import catserver.server.patcher.java25.Java25DungeonPlusPatcher;
import catserver.server.patcher.java25.Java25GlowApiPatcher;
import catserver.server.patcher.java25.Java25PluginPatcher;
import catserver.server.patcher.java25.Java25TabooLibUnsafePatcher;
import catserver.server.patcher.java25.Java25VoidGenPatcher;
import catserver.server.remapper.*;

import net.md_5.specialsource.JarMapping;
import net.md_5.specialsource.provider.ClassLoaderProvider;
import net.md_5.specialsource.provider.JointProvider;
import net.md_5.specialsource.repo.RuntimeRepo;

/**
 * A ClassLoader for plugins, to allow shared classes across multiple plugins
 */
// TODO: i think this possible to optimize
public /* CatServer - protected -> public */ final class PluginClassLoader extends URLClassLoader {
    private final JavaPluginLoader loader;
    private final Map<String, Class<?>> classes = new HashMap<>();
    private final PluginDescriptionFile description;
    private final File dataFolder;
    private final File file;
    private final JarFile jar;
    private final Manifest manifest;
    private final URL url;
    final JavaPlugin plugin;
    private JavaPlugin pluginInit;
    private IllegalStateException pluginState;

    private LaunchClassLoader launchClassLoader;
    private CatServerRemapper remapper;
    private JarMapping jarMapping;

    private IPatcher patcher;
    private final Java25PluginPatcher java25Patcher;
    private final Java25DragonCorePatcher java25DragonCorePatcher;
    private final Java25DungeonPlusPatcher java25DungeonPlusPatcher;
    private final Java25TabooLibUnsafePatcher java25TabooLibUnsafePatcher;
    private final Java25AttributePlusNashornPatcher java25AttributePlusNashornPatcher;
    private final Java25VoidGenPatcher java25VoidGenPatcher;
    private final Java25GlowApiPatcher java25GlowApiPatcher;

    private ConcurrentSet<Package> fixedPackages = new ConcurrentSet<Package>();

    PluginClassLoader(final JavaPluginLoader loader, final ClassLoader parent, final PluginDescriptionFile description, final File dataFolder, final File file) throws IOException, InvalidPluginException, MalformedURLException {
        super(new URL[] {file.toURI().toURL()}, parent);
        Validate.notNull(loader, "Loader cannot be null");

        this.loader = loader;
        this.description = description;
        this.dataFolder = dataFolder;
        this.file = file;
        this.jar = new JarFile(file);
        this.manifest = jar.getManifest();
        this.url = file.toURI().toURL();

        this.launchClassLoader = parent instanceof LaunchClassLoader ? (LaunchClassLoader)parent : (LaunchClassLoader) MinecraftServer.getServerInst().getClass().getClassLoader();
        this.jarMapping = MappingLoader.loadMapping();
        JointProvider provider = new JointProvider();
        provider.add(new ClassInheritanceProvider());
        provider.add(new ClassLoaderProvider(this));
        this.jarMapping.setFallbackInheritanceProvider(provider);
        this.remapper = new CatServerRemapper(jarMapping);

        this.patcher = PatcherManager.getPluginPatcher(description.getName());
        this.java25Patcher = Java25PluginPatcher.prepare(description.getName(), description.getVersion(), jar,
                CatServer.getConfig().enableEssentialsLegacyCurrencyCompatible, Runtime.version().feature(),
                message -> CatServer.log.info(message), message -> CatServer.log.warn(message));
        this.java25DragonCorePatcher = Java25DragonCorePatcher.prepare(description.getName(), description.getVersion(), jar,
                CatServer.getConfig().enableDragonCoreNashornCompatible, Runtime.version().feature(),
                message -> CatServer.log.info(message), message -> CatServer.log.warn(message));
        this.java25DungeonPlusPatcher = Java25DungeonPlusPatcher.prepare(description.getName(), description.getVersion(), jar,
                CatServer.getConfig().enableDungeonPlusUnsafeCompatible, Runtime.version().feature(),
                message -> CatServer.log.info(message), message -> CatServer.log.warn(message));
        this.java25TabooLibUnsafePatcher = Java25TabooLibUnsafePatcher.prepare(description.getName(), description.getVersion(), jar,
                tabooLibUnsafeEnabled(description.getName()), Runtime.version().feature(),
                message -> CatServer.log.info(message), message -> CatServer.log.warn(message));
        this.java25AttributePlusNashornPatcher = Java25AttributePlusNashornPatcher.prepare(description.getName(), description.getVersion(), jar,
                "AttributePlus".equals(description.getName()) && CatServer.getConfig().enableAttributePlusNashornCompatible,
                Runtime.version().feature(),
                message -> CatServer.log.info(message), message -> CatServer.log.warn(message));
        this.java25VoidGenPatcher = Java25VoidGenPatcher.prepare(description.getName(), description.getVersion(), jar,
                CatServer.getConfig().enableVoidGenJsonCompatible, Runtime.version().feature(),
                message -> CatServer.log.info(message), message -> CatServer.log.warn(message));
        this.java25GlowApiPatcher = Java25GlowApiPatcher.prepare(description.getName(), description.getVersion(), jar,
                CatServer.getConfig().enableGlowApiReflectionCompatible, Runtime.version().feature(),
                message -> CatServer.log.info(message), message -> CatServer.log.warn(message));

        try {
            Class<?> jarClass;
            try {
                jarClass = Class.forName(description.getMain(), true, this);
            } catch (ClassNotFoundException ex) {
                throw new InvalidPluginException("Cannot find main class `" + description.getMain() + "'", ex);
            }

            Class<? extends JavaPlugin> pluginClass;
            try {
                pluginClass = jarClass.asSubclass(JavaPlugin.class);
            } catch (ClassCastException ex) {
                throw new InvalidPluginException("main class `" + description.getMain() + "' does not extend JavaPlugin", ex);
            }

            plugin = pluginClass.newInstance();
        } catch (IllegalAccessException ex) {
            throw new InvalidPluginException("No public constructor", ex);
        } catch (InstantiationException ex) {
            throw new InvalidPluginException("Abnormal plugin type", ex);
        }
    }

    @Override
    protected Class<?> findClass(String name) throws ClassNotFoundException {
        return findClass(name, true);
    }

    Class<?> findClass(String name, boolean checkGlobal) throws ClassNotFoundException {
        if (RemapRules.isNMSPackage(name)) {
            String remappedClass = jarMapping.classes.getOrDefault(name.replace(".", "/"), name);
            return launchClassLoader.findClass(remappedClass);
        }

        if (name.startsWith("org.bukkit.")) {
            throw new ClassNotFoundException(name);
        }

        Class<?> result = classes.get(name);
        synchronized (name.intern()) {
            if (result == null) {
                if (checkGlobal) {
                    result = loader.getClassByName(name);
                }

                if (result == null) {
                    result = remappedFindClass(name);

                    if (result != null) {
                        loader.setClass(name, result);
                    }
                }

                if (result == null) {
                    if (checkGlobal) {
                        try {
                            result = launchClassLoader.getClass().getClassLoader().loadClass(name);
                        } catch (Throwable throwable) {
                            throw new ClassNotFoundException(name, throwable);
                        }
                    }
                }

                if (result == null) {
                    throw new ClassNotFoundException(name);
                }

                classes.put(name, result);
            }
        }
        return result;
    }

    @Override
    public void close() throws IOException {
        try {
            super.close();
        } finally {
            jar.close();
        }
    }

    Set<String> getClasses() {
        return classes.keySet();
    }

    synchronized void initialize(JavaPlugin javaPlugin) {
        Validate.notNull(javaPlugin, "Initializing plugin cannot be null");
        Validate.isTrue(javaPlugin.getClass().getClassLoader() == this, "Cannot initialize plugin outside of this class loader");
        if (this.plugin != null || this.pluginInit != null) {
            throw new IllegalArgumentException("Plugin already initialized!", pluginState);
        }

        pluginState = new IllegalStateException("Initial initialization");
        this.pluginInit = javaPlugin;

        javaPlugin.init(loader, loader.server, description, dataFolder, file, this);
    }

    private byte[] patchedJava25Class(String name) {
        if (java25Patcher != null) {
            byte[] patched = java25Patcher.getPatchedClass(name);
            if (patched != null) return patched;
        }
        if (java25DragonCorePatcher != null) {
            byte[] patched = java25DragonCorePatcher.getPatchedClass(name);
            if (patched != null) return patched;
        }
        if (java25DungeonPlusPatcher != null) {
            byte[] patched = java25DungeonPlusPatcher.getPatchedClass(name);
            if (patched != null) return patched;
        }
        if (java25TabooLibUnsafePatcher != null) {
            byte[] patched = java25TabooLibUnsafePatcher.getPatchedClass(name);
            if (patched != null) return patched;
        }
        if (java25AttributePlusNashornPatcher != null) {
            byte[] patched = java25AttributePlusNashornPatcher.getPatchedClass(name);
            if (patched != null) return patched;
        }
        if (java25GlowApiPatcher != null) {
            return java25GlowApiPatcher.getPatchedClass(name);
        }
        if (java25VoidGenPatcher != null) {
            return java25VoidGenPatcher.getPatchedClass(name);
        }
        return null;
    }

    private static boolean tabooLibUnsafeEnabled(String pluginName) {
        if ("Adyeshach".equals(pluginName)) return CatServer.getConfig().enableAdyeshachUnsafeCompatible;
        if ("AttributePlus".equals(pluginName)) return CatServer.getConfig().enableAttributePlusUnsafeCompatible;
        return false;
    }

    private Class<?> remappedFindClass(String name) throws ClassNotFoundException {
        Class<?> result = null;

        try {
            // Load the resource to the name
            String path = name.replace('.', '/').concat(".class");
            URL url = this.findResource(path);
            if (url != null) {
                InputStream stream = url.openStream();
                if (stream != null) {
                    JarURLConnection jarURLConnection = (JarURLConnection) url.openConnection(); // parses only
                    URL jarURL = jarURLConnection.getJarFileURL();

                    // Remap the classes. Java 25 patches replace the original bytes before remap.
                    byte[] java25Class = patchedJava25Class(name);
                    InputStream classStream = stream;
                    if (java25Class != null) {
                        stream.close();
                        classStream = new ByteArrayInputStream(java25Class);
                    }
                    byte[] bytecode = this.remapper.remapClassFile(classStream, RuntimeRepo.getInstance());
                    if (this.patcher != null) bytecode = this.patcher.transform(name.replace("/", "."), bytecode);
                    bytecode = ReflectionTransformer.transform(bytecode);
                    bytecode = GuavaFuturesFix.transform(bytecode); // CREF - Commented in GuavaFuturesFix

                    // Fix the package
                    int dot = name.lastIndexOf('.');
                    if (dot != -1) {
                        String pkgName = name.substring(0, dot);
                        Package pkg = getPackage(pkgName);
                        if (pkg == null) {
                            try {
                                if (manifest != null) {
                                    pkg = definePackage(pkgName, manifest, url);
                                } else {
                                    pkg = definePackage(pkgName, null, null, null, null, null, null, null);
                                }
                            } catch (Exception e) {
                                // do nothing
                            }
                        }
                        if (pkg != null && manifest != null) {
                            fixPackage(pkg);
                        }
                    }

                    // Define the classes
                    CodeSource codeSource = new CodeSource(jarURL, new CodeSigner[0]);
                    result = this.defineClass(name, bytecode, 0, bytecode.length, codeSource);
                    if (result != null) {
                        // Resolve it - sets the class loader of the class
                        this.resolveClass(result);
                    }
                }
            }
        } catch (Throwable t) {
            throw new ClassNotFoundException("Failed to remap class "+name, t);
        }

        return result;
    }

//    // CatServer - remap package
//    protected Package getPackage(String name) {
//        if ("org.bukkit.craftbukkit".equals(name))
//            name = "org.bukkit.craftbukkit." + CatServer.getNativeVersion();
//        return super.getDefinedPackage(name);
//    }

    private void fixPackage(Package pkg) {
        if (!fixedPackages.contains(pkg)) {
            Attributes attr = manifest.getMainAttributes();
            if (attr != null) {
                try {
                    PackageVersionFix.apply(pkg, manifest);
                } catch (RuntimeException e) {
                    CatServer.log.warn("[CatRoom] Could not apply package manifest version for " + pkg.getName() + ": " + e.getMessage());
                } finally {
                    fixedPackages.add(pkg);
                }
            }
        }
    }

    // CatServer
    public PluginDescriptionFile getDescription() {
        return description;
    }
}
