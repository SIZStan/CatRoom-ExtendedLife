package catserver.server;

import catserver.server.launch.Java11Support;
import catserver.server.launch.Java14Support;
import catserver.server.launch.LibrariesManager;
import catserver.server.utils.LanguageUtils;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.lang.management.ManagementFactory;
import java.net.URLClassLoader;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class CatServerLaunch {
    private static final boolean skipCheckLibraries = Boolean.parseBoolean(System.getProperty("catserver.skipCheckLibraries"));
    private static final String CLIENT_LIBRARY_NAME = "minecraft_client.1.12.2.jar";
    private static final String SERVER_LIBRARY_NAME = "minecraft_server.1.12.2.jar";
    private static final String EMBEDDED_CLIENT_LIBRARY = "/catroom/launch/" + CLIENT_LIBRARY_NAME;
    private static final String RESTART_PROPERTY = "catroom.launch.restarted";

    public static void main(String[] args) throws Throwable {
//        System.out.println("Loading libraries, please wait...");
//        checkJavaVersion();
//        if (!skipCheckLibraries) LibrariesManager.checkLibraries();
        if (prepareSurfaceLibraries()) {
            if (Boolean.getBoolean(RESTART_PROPERTY)) {
                throw new IllegalStateException("Surface libraries were rewritten, but this process may already have opened the previous files.");
            }
            relaunch(args);
            return;
        }
        Class.forName("net.minecraftforge.fml.relauncher.ServerLaunchWrapper").getDeclaredMethod("main", String[].class).invoke(null, new Object[] { args });
    }

    private static boolean prepareSurfaceLibraries() throws IOException {
        boolean restart = moveBundledServerJar();
        if (installClientLibrary()) {
            restart = true;
        }
        return restart;
    }

    private static boolean moveBundledServerJar() {
        File rootJar = new File(LibrariesManager.serverJarDir, SERVER_LIBRARY_NAME);
        File libraryJar = new File(LibrariesManager.librariesDir, SERVER_LIBRARY_NAME);
        if (!rootJar.isFile()) {
            return false;
        }
        if (!LibrariesManager.librariesDir.isDirectory() && !LibrariesManager.librariesDir.mkdirs()) {
            throw new IllegalStateException("Cannot create " + LibrariesManager.librariesDir.getAbsolutePath());
        }
        if (!libraryJar.exists()) {
            if (!rootJar.renameTo(libraryJar)) {
                throw new IllegalStateException("Cannot move " + rootJar.getAbsolutePath());
            }
            System.out.println("Moved " + SERVER_LIBRARY_NAME + " into libraries");
            return true;
        }
        if (!rootJar.delete()) {
            System.out.println("Could not remove the extra root copy of " + SERVER_LIBRARY_NAME);
        }
        return false;
    }

    private static boolean installClientLibrary() throws IOException {
        byte[] embedded = readEmbeddedClientLibrary();
        File libraryJar = new File(LibrariesManager.librariesDir, CLIENT_LIBRARY_NAME);
        if (!LibrariesManager.librariesDir.isDirectory() && !LibrariesManager.librariesDir.mkdirs()) {
            throw new IllegalStateException("Cannot create " + LibrariesManager.librariesDir.getAbsolutePath());
        }
        if (libraryJar.isFile() && Arrays.equals(embedded, Files.readAllBytes(libraryJar.toPath()))) {
            return false;
        }
        boolean replaceExisting = libraryJar.exists();
        Path temporary = libraryJar.toPath().resolveSibling(CLIENT_LIBRARY_NAME + ".tmp");
        Files.write(temporary, embedded);
        try {
            Files.move(temporary, libraryJar.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException e) {
            Files.move(temporary, libraryJar.toPath(), StandardCopyOption.REPLACE_EXISTING);
        }
        System.out.println((replaceExisting ? "Replaced " : "Wrote ") + "libraries/" + CLIENT_LIBRARY_NAME);
        return replaceExisting;
    }

    private static byte[] readEmbeddedClientLibrary() throws IOException {
        try (InputStream input = CatServerLaunch.class.getResourceAsStream(EMBEDDED_CLIENT_LIBRARY)) {
            if (input == null) {
                throw new IllegalStateException("Surface jar is missing " + EMBEDDED_CLIENT_LIBRARY);
            }
            return input.readAllBytes();
        }
    }

    private static void relaunch(String[] args) throws Exception {
        String java = ProcessHandle.current().info().command().orElseThrow(() -> new IllegalStateException("Cannot find the current Java executable."));
        List<String> command = new ArrayList<>();
        command.add(java);
        Set<String> toolOptions = javaToolOptions();
        for (String argument : ManagementFactory.getRuntimeMXBean().getInputArguments()) {
            if (toolOptions.contains(argument) || argument.startsWith("-D" + RESTART_PROPERTY + "=")) {
                continue;
            }
            command.add(argument);
        }
        command.add("-D" + RESTART_PROPERTY + "=true");
        command.add("-jar");
        command.add(currentJar().getAbsolutePath());
        command.addAll(Arrays.asList(args));
        System.out.println("Restarting so the generated libraries are visible to this jar.");
        Process process = new ProcessBuilder(command).inheritIO().start();
        System.exit(process.waitFor());
    }

    private static File currentJar() {
        File rootJar = new File(LibrariesManager.serverJarDir, "catroom-server.jar");
        if (rootJar.isFile()) {
            return rootJar;
        }
        throw new IllegalStateException("Cannot find catroom-server.jar beside the running server.");
    }

    private static Set<String> javaToolOptions() {
        String raw = System.getenv("JAVA_TOOL_OPTIONS");
        Set<String> options = new HashSet<>();
        if (raw == null || raw.isBlank()) {
            return options;
        }
        Matcher matcher = Pattern.compile("\"([^\"]*)\"|(\\S+)").matcher(raw);
        while (matcher.find()) {
            String token = matcher.group(1) != null ? matcher.group(1) : matcher.group(2);
            if (!token.isEmpty()) {
                options.add(token);
            }
        }
        return options;
    }

    public static void checkJavaVersion() {
        if (!(CatServerLaunch.class.getClassLoader() instanceof URLClassLoader)) {
            System.out.printf((LanguageUtils.I18nToString("launch.java_wrong")) + "%n", System.getProperty("java.version"));
            try {
                System.out.println(LanguageUtils.I18nToString("launch.java11_compatibility"));
                Thread.sleep(5000);
//                Java11Support.setup();
//                Java14Support.setup();
            } catch (Exception e) {
                e.printStackTrace();
                System.exit(1);
            }
        }
    }
}
