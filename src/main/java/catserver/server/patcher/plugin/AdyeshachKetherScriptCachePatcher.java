package catserver.server.patcher.plugin;

import catserver.server.CatServer;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

/**
 * TabooLib Kether（Adyeshach / Chemdah 等插件内 shaded）在 {@code KetherShell.Cache.scriptMap} 上使用
 * {@link ConcurrentHashMap#computeIfAbsent(Object, Function)} 缓存解析结果；在 Java 8 下若映射函数内再次触碰同一 map，
 * 可能与 Bukkit {@code getPlugins}/{@code callEvent} 等锁叠加触发死锁。此处通过反射将 {@code scriptMap} 换为对
 * {@code computeIfAbsent} 串行化（可重入）的子类实例，其它 Map 行为仍委托给 {@link ConcurrentHashMap}。
 * <p>
 * 须在对应插件 {@code enable} 之后、用该插件 {@link ClassLoader} 安装；勿用服务端 ClassLoader 的 {@code Class.forName}。
 */
public final class AdyeshachKetherScriptCachePatcher {

    private static final String[] ADYESHACH_KETHER_SHELL = {
            "ink.ptms.adyeshach.taboolib.module.kether.KetherShell",
            "taboolib.module.kether.KetherShell"
    };

    private static final String[] CHEMDAH_KETHER_SHELL = {
            "ink.ptms.chemdah.taboolib.module.kether.KetherShell"
    };

    /** 已成功替换 scriptMap 的 KetherShell 全限定类名 */
    private static final Set<String> INSTALLED_CLASSES = ConcurrentHashMap.newKeySet();
    /** 已对某插件打过「未找到 / 失败」日志，避免区块 watch 回退路径刷屏 */
    private static final Set<String> LOGGED_FAILURE_PLUGINS = ConcurrentHashMap.newKeySet();

    private AdyeshachKetherScriptCachePatcher() {
    }

    /**
     * 在 Adyeshach / Chemdah 启用后由 {@link catserver.server.patcher.PatcherManager} 调用。
     */
    public static void tryInstallForPlugin(Plugin plugin) {
        if (plugin == null) {
            return;
        }
        String name = plugin.getDescription().getName();
        ClassLoader cl = plugin.getClass().getClassLoader();
        if ("Adyeshach".equals(name)) {
            tryInstall(name, cl, ADYESHACH_KETHER_SHELL);
        } else if ("Chemdah".equals(name)) {
            tryInstall(name, cl, CHEMDAH_KETHER_SHELL);
        }
    }

    /**
     * 惰性回退：区块 watch 等路径仍可再试（已安装则跳过）。
     */
    public static void tryInstallAdyeshach(Plugin adyeshach) {
        if (adyeshach == null) {
            return;
        }
        tryInstall("Adyeshach", adyeshach.getClass().getClassLoader(), ADYESHACH_KETHER_SHELL);
    }

    private static void tryInstall(String pluginName, ClassLoader classLoader, String[] ketherShellClassNames) {
        if (classLoader == null || ketherShellClassNames == null) {
            return;
        }
        boolean anyPending = false;
        for (String className : ketherShellClassNames) {
            if (INSTALLED_CLASSES.contains(className)) {
                continue;
            }
            anyPending = true;
            try {
                Class<?> ketherShell = Class.forName(className, true, classLoader);
                doInstall(ketherShell);
                INSTALLED_CLASSES.add(className);
                CatServer.log.info("[Patcher] Patched Kether scriptMap for " + pluginName + " (" + className + ")");
                return;
            } catch (ClassNotFoundException ignored) {
            } catch (Throwable t) {
                if (LOGGED_FAILURE_PLUGINS.add(pluginName)) {
                    CatServer.log.warn("[Patcher] Failed to patch Kether scriptMap for " + pluginName + " (" + className + ")", t);
                }
                return;
            }
        }
        if (anyPending && LOGGED_FAILURE_PLUGINS.add(pluginName)) {
            CatServer.log.warn("[Patcher] KetherShell not found for " + pluginName + ", scriptMap patch skipped");
        }
    }

    private static void doInstall(Class<?> ketherShell) throws Exception {
        Field mainCacheField = ketherShell.getDeclaredField("mainCache");
        mainCacheField.setAccessible(true);
        Object mainCache = Modifier.isStatic(mainCacheField.getModifiers())
                ? mainCacheField.get(null)
                : mainCacheField.get(ketherShell.getField("INSTANCE").get(null));
        if (mainCache == null) {
            throw new IllegalStateException(ketherShell.getName() + ".mainCache is null");
        }
        Field scriptMapField = mainCache.getClass().getDeclaredField("scriptMap");
        scriptMapField.setAccessible(true);
        @SuppressWarnings("unchecked")
        ConcurrentHashMap<Object, Object> old = (ConcurrentHashMap<Object, Object>) scriptMapField.get(mainCache);
        if (old instanceof SafeScriptMap) {
            return;
        }
        SafeScriptMap<Object, Object> replacement = new SafeScriptMap<>();
        if (old != null && !old.isEmpty()) {
            replacement.putAll(old);
        }
        // Field.set cannot write a final field on Java 25. Unsafe still can.
        setFinalField(mainCache, scriptMapField, replacement);
    }

    private static void setFinalField(Object target, Field field, Object value) throws Exception {
        field.setAccessible(true);
        sun.misc.Unsafe unsafe = unsafe();
        if (Modifier.isStatic(field.getModifiers())) {
            Object base = unsafe.staticFieldBase(field);
            unsafe.putObject(base, unsafe.staticFieldOffset(field), value);
        } else {
            unsafe.putObject(target, unsafe.objectFieldOffset(field), value);
        }
    }

    private static sun.misc.Unsafe unsafe() throws Exception {
        Field field = sun.misc.Unsafe.class.getDeclaredField("theUnsafe");
        field.setAccessible(true);
        return (sun.misc.Unsafe) field.get(null);
    }

    /**
     * 仅串行化 {@code computeIfAbsent}；{@code synchronized(this)} 对同线程可重入，避免映射函数内再次 computeIfAbsent 时自死锁。
     */
    static final class SafeScriptMap<K, V> extends ConcurrentHashMap<K, V> {
        private static final long serialVersionUID = 1L;

        @Override
        public V computeIfAbsent(K key, Function<? super K, ? extends V> mappingFunction) {
            Objects.requireNonNull(mappingFunction);
            synchronized (this) {
                V v = super.get(key);
                if (v != null) {
                    return v;
                }
                V u = mappingFunction.apply(key);
                if (u == null) {
                    return null;
                }
                V w = super.putIfAbsent(key, u);
                return w != null ? w : u;
            }
        }
    }
}
