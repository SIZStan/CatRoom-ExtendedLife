package catserver.server.patcher.plugin;

import catserver.server.CatServer;
import catserver.server.CatServerConfig;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.world.WorldServer;
import net.minecraftforge.event.world.ChunkWatchEvent;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Method;
import java.util.Collection;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 在开启「每玩家整区块包」限流时，区块 {@link ChunkWatchEvent.Watch} 可能早于客户端收到
 * {@code SPacketChunkData}，Adyeshach 等虚拟实体已对该玩家执行可见逻辑，导致模型/叠加层不可见。
 * Adyeshach 的 {@code refreshEntityManager} 实现仅对 {@code getVisibleEntities} 再调 {@code visible(true)}，
 * 若玩家已在 {@code viewPlayers.visible} 中（服务端认为已显示）但客户端未收到包，{@code VisibilityHandler}
 * 在「仍在默认可视距离内（约 64）」时不会重发，表现为必须走远再回来。因此在 API 刷新之后，对同世界、
 * 为该玩家观察者且处于可视距离内的实体再执行 {@code visible(false)}、{@code visible(true)} 强制重同步。
 * <p>
 * {@link #onPlayerViewContextChanged(EntityPlayer)}：登录/重生/换维后补一次可见性刷新，缓解玩家已在视图距离内
 * 却因追踪器未经历「进出视图」过渡而看不见 NPC 的问题。Kether {@code scriptMap} 死锁补丁在插件 enable 时由
 * {@link catserver.server.patcher.PatcherManager#onPluginEnable} 安装，此处仅作惰性回退。
 */
public final class AdyeshachChunkWatchPatcher {

    private static final Set<UUID> PENDING_REFRESH = ConcurrentHashMap.newKeySet();
    private static volatile boolean coreApiUnavailable;

    private AdyeshachChunkWatchPatcher() {
    }

    public static void onChunkWatch(ChunkWatchEvent.Watch event) {
        CatServerConfig c = CatServer.getConfig();
        if (c.minTicksBetweenChunkSendsPerPlayer <= 0 && c.maxChunkSendsPerPlayerPerTick <= 0) {
            return;
        }
        if (coreApiUnavailable) {
            return;
        }
        Plugin ady = Bukkit.getPluginManager().getPlugin("Adyeshach");
        if (ady == null || !ady.isEnabled()) {
            return;
        }
        AdyeshachKetherScriptCachePatcher.tryInstallAdyeshach(ady);
        EntityPlayerMP nms = event.getPlayer();
        if (nms == null || nms.world == null || nms.world.isRemote) {
            return;
        }
        WorldServer world = (WorldServer) nms.world;
        UUID id = nms.getUniqueID();
        if (!PENDING_REFRESH.add(id)) {
            return;
        }
        Player bukkit = nms.getBukkitEntity();
        // 三连下一 tick 调度，约 3 tick 后再刷新，尽量让 SPacketChunkData 先到客户端再推虚拟实体
        world.addScheduledTask(() -> world.addScheduledTask(() -> world.addScheduledTask(() -> {
            try {
                if (bukkit.isOnline()) {
                    refreshForPlayer(bukkit);
                }
            } catch (ClassNotFoundException e) {
                coreApiUnavailable = true;
            } catch (Throwable ignored) {
            } finally {
                PENDING_REFRESH.remove(id);
            }
        })));
    }

    /**
     * 登录、重生、换维后延迟重同步该玩家对虚拟实体的可见性；与 {@link #onChunkWatch} 一致，开关由 {@link catserver.server.patcher.PatcherManager} 统一判断。
     * 同世界传送不会触发换维等 Forge 事件，由 {@link catserver.server.patcher.PatcherManager} 注册的 Bukkit
     * {@link org.bukkit.event.player.PlayerTeleportEvent}（MONITOR）在本逻辑之外另行触发一次本方法。
     * 不使用 {@link #PENDING_REFRESH}，以免与区块补发刷新互相挤掉。
     */
    public static void onPlayerViewContextChanged(EntityPlayer player) {
        if (coreApiUnavailable) {
            return;
        }
        if (!(player instanceof EntityPlayerMP)) {
            return;
        }
        EntityPlayerMP nms = (EntityPlayerMP) player;
        if (nms.world == null || nms.world.isRemote) {
            return;
        }
        Plugin ady = Bukkit.getPluginManager().getPlugin("Adyeshach");
        if (ady == null || !ady.isEnabled()) {
            return;
        }
        AdyeshachKetherScriptCachePatcher.tryInstallAdyeshach(ady);
        WorldServer world = (WorldServer) nms.world;
        Player bukkit = nms.getBukkitEntity();
        world.addScheduledTask(() -> world.addScheduledTask(() -> world.addScheduledTask(() -> {
            try {
                if (bukkit.isOnline()) {
                    refreshForPlayer(bukkit);
                }
            } catch (ClassNotFoundException e) {
                coreApiUnavailable = true;
            } catch (Throwable ignored) {
            }
        })));
    }

    private static void refreshForPlayer(Player bukkit) throws Exception {
        Class<?> adyClass = Class.forName("ink.ptms.adyeshach.core.Adyeshach");
        Object instance = adyClass.getField("INSTANCE").get(null);
        Method apiMethod = adyClass.getMethod("api");
        Object api = apiMethod.invoke(instance);

        try {
            Method refresh = api.getClass().getMethod("refreshEntityManager", Player.class);
            refresh.invoke(api, bukkit);
        } catch (NoSuchMethodException ignored) {
        }

        forceToggleVisibleForViewerInRange(api, bukkit);
    }

    /**
     * 仅处理「该玩家已是观察者且几何距离在实体可视距离内」的单位，避免对无关世界/玩家误发包。
     * 对满足条件的实体做 hide→show，打破服务端已标记 visible 但客户端未同步的中间态。
     */
    private static void forceToggleVisibleForViewerInRange(Object api, Player bukkit) throws Exception {
        Class<?> managerTypeClass = Class.forName("ink.ptms.adyeshach.core.entity.manager.ManagerType");
        Object[] types = managerTypeClass.getEnumConstants();
        Method getPublic = api.getClass().getMethod("getPublicEntityManager", managerTypeClass);
        Method getPrivate = null;
        try {
            getPrivate = api.getClass().getMethod("getPrivateEntityManager", Player.class, managerTypeClass);
        } catch (NoSuchMethodException ignored) {
        }

        World playerWorld = bukkit.getWorld();
        Method isInVisibleDistanceGlobal = null;
        try {
            Class<?> entityIface = Class.forName("ink.ptms.adyeshach.core.entity.EntityInstance");
            isInVisibleDistanceGlobal = entityIface.getMethod("isInVisibleDistance", Player.class);
        } catch (Throwable ignored) {
        }

        Method visibleMethod = null;
        Method isViewerMethod = null;
        Method isInVisibleDistanceMethod = isInVisibleDistanceGlobal;
        Method getWorldMethod = null;
        Method isRemovedMethod = null;
        Method getLocationMethod = null;

        for (Object type : types) {
            Object mgr = getPublic.invoke(api, type);
            if (mgr != null) {
                VisibleToggleRefs refs = toggleInManager(mgr, bukkit, playerWorld, visibleMethod, isViewerMethod, isInVisibleDistanceMethod, getWorldMethod, isRemovedMethod, getLocationMethod);
                visibleMethod = refs.visible;
                isViewerMethod = refs.isViewer;
                isInVisibleDistanceMethod = refs.isInVisibleDistance;
                getWorldMethod = refs.getWorld;
                isRemovedMethod = refs.isRemoved;
                getLocationMethod = refs.getLocation;
            }
            if (getPrivate != null) {
                Object priv = getPrivate.invoke(api, bukkit, type);
                if (priv != null) {
                    VisibleToggleRefs refs = toggleInManager(priv, bukkit, playerWorld, visibleMethod, isViewerMethod, isInVisibleDistanceMethod, getWorldMethod, isRemovedMethod, getLocationMethod);
                    visibleMethod = refs.visible;
                    isViewerMethod = refs.isViewer;
                    isInVisibleDistanceMethod = refs.isInVisibleDistance;
                    getWorldMethod = refs.getWorld;
                    isRemovedMethod = refs.isRemoved;
                    getLocationMethod = refs.getLocation;
                }
            }
        }
    }

    private static final class VisibleToggleRefs {
        Method visible;
        Method isViewer;
        Method isInVisibleDistance;
        Method getWorld;
        Method isRemoved;
        Method getLocation;

        VisibleToggleRefs(Method v, Method iv, Method dist, Method gw, Method rm, Method gl) {
            this.visible = v;
            this.isViewer = iv;
            this.isInVisibleDistance = dist;
            this.getWorld = gw;
            this.isRemoved = rm;
            this.getLocation = gl;
        }
    }

    /** 比默认 64 略大，用于无 {@code isInVisibleDistance} 时的回退距离判定（平方比较） */
    private static final double ADYESHACH_FALLBACK_VISIBLE_RANGE_SQ = 90.0 * 90.0;

    private static VisibleToggleRefs toggleInManager(
            Object manager,
            Player viewer,
            World playerWorld,
            Method visibleHint,
            Method isViewerHint,
            Method isInVisibleDistanceHint,
            Method getWorldHint,
            Method isRemovedHint,
            Method getLocationHint) throws Exception {
        Method getEntities = manager.getClass().getMethod("getEntities");
        Object listObj = getEntities.invoke(manager);
        if (!(listObj instanceof Collection)) {
            return new VisibleToggleRefs(visibleHint, isViewerHint, isInVisibleDistanceHint, getWorldHint, isRemovedHint, getLocationHint);
        }

        Method visible = visibleHint;
        Method isViewer = isViewerHint;
        Method isInVisibleDistance = isInVisibleDistanceHint;
        Method getWorld = getWorldHint;
        Method isRemoved = isRemovedHint;
        Method getLocation = getLocationHint;

        for (Object entity : (Collection<?>) listObj) {
            if (entity == null) {
                continue;
            }
            try {
                if (isRemoved == null) {
                    try {
                        isRemoved = entity.getClass().getMethod("isRemoved");
                    } catch (NoSuchMethodException ignored) {
                    }
                }
                if (isRemoved != null && Boolean.TRUE.equals(isRemoved.invoke(entity))) {
                    continue;
                }
                if (getWorld == null) {
                    getWorld = entity.getClass().getMethod("getWorld");
                }
                Object ew = getWorld.invoke(entity);
                if (ew != playerWorld) {
                    continue;
                }
                if (isViewer == null) {
                    isViewer = entity.getClass().getMethod("isViewer", Player.class);
                }
                if (!Boolean.TRUE.equals(isViewer.invoke(entity, viewer))) {
                    continue;
                }
                boolean inRange;
                if (isInVisibleDistance != null) {
                    inRange = Boolean.TRUE.equals(isInVisibleDistance.invoke(entity, viewer));
                } else {
                    if (getLocation == null) {
                        getLocation = entity.getClass().getMethod("getLocation");
                    }
                    Location el = (Location) getLocation.invoke(entity);
                    inRange = el != null && el.getWorld() == playerWorld
                            && viewer.getLocation().distanceSquared(el) <= ADYESHACH_FALLBACK_VISIBLE_RANGE_SQ;
                }
                if (!inRange) {
                    continue;
                }
                if (visible == null) {
                    visible = entity.getClass().getMethod("visible", Player.class, boolean.class);
                }
                visible.invoke(entity, viewer, Boolean.FALSE);
                visible.invoke(entity, viewer, Boolean.TRUE);
            } catch (Throwable ignored) {
            }
        }

        return new VisibleToggleRefs(visible, isViewer, isInVisibleDistance, getWorld, isRemoved, getLocation);
    }
}
