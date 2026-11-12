package catserver.server.patcher;

import catserver.server.CatServer;
import catserver.server.patcher.plugin.*;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.WorldServer;
import net.minecraftforge.common.DimensionManager;
import net.minecraftforge.event.world.ChunkWatchEvent;

import org.bukkit.Bukkit;
import org.bukkit.craftbukkit.v1_12_R1.entity.CraftPlayer;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.plugin.Plugin;

import java.util.HashMap;
import java.util.Map;

import javax.annotation.Nullable;

public class PatcherManager {
    private static Map<String, IPatcher> pluginPatcher = new HashMap<>();

    /**
     * 同世界传送不会触发换维/登录等 Forge 事件，需在 Bukkit {@link PlayerTeleportEvent} 上补可见性刷新。
     * 在 Adyeshach enable 时注册；若当时未成功则惰性补注册。
     */
    private static volatile boolean adyeshachTeleportListenerRegistered;

    static {
        if (CatServer.getConfig().enableDynmapCompatible) {
            registerPluginPatcher("dynmap", new DynmapPacher());
        }
        if (CatServer.getConfig().enableCoreProtectModBlockCompatible) {
            registerPluginPatcher("CoreProtect", new CoreProtectPatcher());
        }
        if (CatServer.getConfig().enableEssentialsNewVersionCompatible) {
            registerPluginPatcher("Essentials", new EssentialsPatcher());
        }
        if (CatServer.getConfig().enableMythicMobsPatcherCompatible) {
            registerPluginPatcher("MythicMobs", new MythicMobsPatcher());
        }
        if (CatServer.getConfig().enableWorldEditCompatible) {
            registerPluginPatcher("WorldEdit", new WorldEditPatcher());
        }
        if (CatServer.getConfig().enableCitizensCompatible) {
            registerPluginPatcher("Citizens", new CitizensPatcher());
        }
        if (CatServer.getConfig().enableSuperiorSkyblock2Compatible) {
            registerPluginPatcher("SuperiorSkyblock2", new SuperiorSkyblock2Pathcer());
        }
    }

    public static IPatcher getPluginPatcher(String pluginName) {
        return pluginPatcher.get(pluginName);
    }

    public static boolean registerPluginPatcher(String pluginName, IPatcher patcher) {
        if (!pluginPatcher.containsKey(pluginName) && patcher != null) {
            pluginPatcher.put(pluginName, patcher);
            return true;
        }
        return false;
    }

    /**
     * 插件 {@code onEnable} 完成后调用：尽早安装 TabooLib Kether {@code scriptMap} 死锁补丁，并注册 Adyeshach 传送监听。
     */
    public static void onPluginEnable(Plugin plugin) {
        if (plugin == null) {
            return;
        }
        String name = plugin.getDescription().getName();
        if ("Adyeshach".equals(name) && CatServer.getConfig().enableAdyeshachCompatible) {
            AdyeshachKetherScriptCachePatcher.tryInstallForPlugin(plugin);
            tryRegisterAdyeshachTeleportListener();
        } else if ("Chemdah".equals(name) && CatServer.getConfig().enableChemdahCompatible) {
            AdyeshachKetherScriptCachePatcher.tryInstallForPlugin(plugin);
        }
    }

    /**
     * 未开启 {@link catserver.server.CatServerConfig#enableDungeonPlusCompatible} 时不加载 {@link DungeonPlusPatcher}。
     */
    @Nullable
    public static WorldServer resolveDungeonPlusWorldForTick(MinecraftServer server, int dimensionId) {
        if (!CatServer.getConfig().enableDungeonPlusCompatible) {
            return DimensionManager.getWorld(dimensionId);
        }
        return DungeonPlusPatcher.resolveWorldServerForTick(server, dimensionId);
    }

    /**
     * 村庄 tick 空指针保护：仅开关开启且世界名符合 DP 实例/编辑格式时为 true。
     */
    public static boolean shouldDungeonPlusVillageCollectionNullGuard(@Nullable String worldName) {
        if (!CatServer.getConfig().enableDungeonPlusCompatible) {
            return false;
        }
        return DungeonPlusPatcher.isDungeonPlusManagedWorldName(worldName);
    }

    /**
     * 未开启 {@link catserver.server.CatServerConfig#enableAdyeshachCompatible} 时不加载 {@link AdyeshachChunkWatchPatcher}。
     */
    public static void onAdyeshachChunkWatch(ChunkWatchEvent.Watch event) {
        if (!CatServer.getConfig().enableAdyeshachCompatible) {
            return;
        }
        tryRegisterAdyeshachTeleportListener();
        AdyeshachChunkWatchPatcher.onChunkWatch(event);
    }

    /**
     * 未开启 {@link catserver.server.CatServerConfig#enableAdyeshachCompatible} 时不加载 {@link AdyeshachChunkWatchPatcher}。
     */
    public static void onAdyeshachPlayerViewContextChanged(EntityPlayer player) {
        if (!CatServer.getConfig().enableAdyeshachCompatible) {
            return;
        }
        tryRegisterAdyeshachTeleportListener();
        AdyeshachChunkWatchPatcher.onPlayerViewContextChanged(player);
    }

    private static void tryRegisterAdyeshachTeleportListener() {
        if (adyeshachTeleportListenerRegistered) {
            return;
        }
        if (!CatServer.getConfig().enableAdyeshachCompatible) {
            return;
        }
        synchronized (PatcherManager.class) {
            if (adyeshachTeleportListenerRegistered) {
                return;
            }
            try {
                Plugin ady = Bukkit.getPluginManager().getPlugin("Adyeshach");
                if (ady == null || !ady.isEnabled()) {
                    return;
                }
                Bukkit.getPluginManager().registerEvents(new AdyeshachTeleportRefreshListener(), ady);
                adyeshachTeleportListenerRegistered = true;
            } catch (Throwable ignored) {
            }
        }
    }

    private static final class AdyeshachTeleportRefreshListener implements Listener {

        @EventHandler(ignoreCancelled = true, priority = EventPriority.MONITOR)
        public void onPlayerTeleport(PlayerTeleportEvent event) {
            if (!CatServer.getConfig().enableAdyeshachCompatible) {
                return;
            }
            if (event.getTo() == null) {
                return;
            }
            if (!(event.getPlayer() instanceof CraftPlayer)) {
                return;
            }
            EntityPlayer nms = ((CraftPlayer) event.getPlayer()).getHandle();
            PatcherManager.onAdyeshachPlayerViewContextChanged(nms);
        }
    }
}
