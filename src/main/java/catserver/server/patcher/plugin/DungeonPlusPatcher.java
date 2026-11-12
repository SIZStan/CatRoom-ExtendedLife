package catserver.server.patcher.plugin;

import net.minecraft.server.MinecraftServer;
import net.minecraft.world.WorldServer;
import net.minecraftforge.common.DimensionManager;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.bukkit.World;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * DungeonPlus 管理世界命名（与 {@code DungeonMap} / {@code DungeonManager} 一致）：
 * <ul>
 *   <li>实例：{@code dungeon_…_十六进制实例id}（如 {@code dungeon_nl^map^5^dp2_3E33B51C}）</li>
 *   <li>编辑：{@code dungeon_…_edit}（如 {@code dungeon_daynight_edit}）</li>
 * </ul>
 * 仅在 Bukkit 已 unregister 而 Forge 仍保留维度时延迟卸维，避免传送未完成即拆维度；
 * 并对上述世界在 {@code villageCollection} 为空时跳过村庄 tick，避免卸维竞态 NPE。
 * <p>开关由 {@link catserver.server.patcher.PatcherManager#resolveDungeonPlusWorldForTick} 统一判断，未开启时不加载本类。
 */
public final class DungeonPlusPatcher {
    private static final Logger LOGGER = LogManager.getLogger();

    /** DP 副本实例世界名：dungeon_ 前缀 + 任意中间 + 下划线 + 至少 6 位十六进制后缀 */
    private static final Pattern DUNGEON_PLUS_INSTANCE_WORLD = Pattern.compile("^dungeon_.*_[0-9A-Fa-f]{6,}$");

    /** DP 编辑地牢世界名：dungeon_ 前缀 + 任意中间 + _edit（与 DungeonManager.isDungeonEditWorld 一致） */
    private static final Pattern DUNGEON_PLUS_EDIT_WORLD = Pattern.compile("^dungeon_.*_edit$");

    /** Bukkit 侧已 unregister 后，再等多少 tick 才从 DimensionManager 卸下 */
    private static final int ORPHAN_UNLOAD_DELAY_TICKS = 60;

    /** 维度 id -> 首次观察到「Bukkit 未注册该 CraftWorld」时的 MinecraftServer.currentTick */
    private static final Map<Integer, Integer> orphanFirstSeenTick = new HashMap<>();

    private DungeonPlusPatcher() {
    }

    public static boolean isDungeonPlusManagedWorldName(@Nullable String worldName) {
        if (worldName == null || worldName.isEmpty()) {
            return false;
        }
        return DUNGEON_PLUS_INSTANCE_WORLD.matcher(worldName).matches()
                || DUNGEON_PLUS_EDIT_WORLD.matcher(worldName).matches();
    }

    /**
     * 在 {@link MinecraftServer#updateTimeLightAndEntities} 中每个维度 tick 前调用。
     *
     * @return 本 tick 应继续处理的 {@link WorldServer}；若应跳过整段维度 tick 则返回 {@code null}
     */
    @Nullable
    public static WorldServer resolveWorldServerForTick(MinecraftServer server, int dimensionId) {
        WorldServer worldserver = DimensionManager.getWorld(dimensionId);
        if (worldserver == null) {
            orphanFirstSeenTick.remove(dimensionId);
            return null;
        }
        World bw = worldserver.getWorld();
        if (bw == null) {
            orphanFirstSeenTick.remove(dimensionId);
            return worldserver;
        }
        String worldName = bw.getName();
        if (!isDungeonPlusManagedWorldName(worldName)) {
            orphanFirstSeenTick.remove(dimensionId);
            return worldserver;
        }

        World registered = server.server.getWorld(worldName);
        if (registered == bw) {
            orphanFirstSeenTick.remove(dimensionId);
            return worldserver;
        }

        int now = MinecraftServer.currentTick;
        Integer first = orphanFirstSeenTick.get(dimensionId);
        if (first == null) {
            orphanFirstSeenTick.put(dimensionId, now);
            return worldserver;
        }

        if (now - first >= ORPHAN_UNLOAD_DELAY_TICKS) {
            LOGGER.warn("[CatServer] DungeonPlus 兼容: 维度 {} ('{}') 在 Bukkit 中已 unregister 已满 {} tick，从 DimensionManager 卸下。", dimensionId, worldName, ORPHAN_UNLOAD_DELAY_TICKS);
            DimensionManager.setWorld(dimensionId, null, server);
            orphanFirstSeenTick.remove(dimensionId);
            return null;
        }
        return worldserver;
    }
}
