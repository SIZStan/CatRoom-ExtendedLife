package catserver.server;

import com.google.common.collect.Lists;
import net.minecraft.server.MinecraftServer;
import net.minecraftforge.fml.common.FMLLog;
import net.openhft.affinity.Affinity;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;
import java.util.stream.IntStream;

public class CatServerConfig {
    private final File configFile;
    private YamlConfiguration config;

    public boolean keepSpawnInMemory = true;
    public boolean enableSkipEntityTick = true;
    public boolean enableSkipTileEntityTick = false;
    public int worldGenMaxTickTime = 15;
    public List<String> disableForgeGenerateWorlds = Lists.newArrayList("ExampleCustomWorld");
    public boolean preventBlockLoadChunk = false;
    public List<Integer> autoUnloadDimensions = Lists.newArrayList(99999999);
    public boolean enableRealtime = false;
    public boolean forceSaveOnWatchdog = true;
    public int maxEntityCollision = 8;
    public boolean saveBukkitWorldDimensionId = true;

    public List<String> fakePlayerPermissions = Lists.newArrayList("essentials.build");
    public boolean fakePlayerEventPass = false;

    public boolean fixPlayBossSoundToOtherWorld = true;
    public boolean fixLessCrystalRespawnDragon = false;
    public boolean preventPistonPushTileEntity = true;
    public boolean preventPistonPushRail = false;
    public boolean preventPistonPushSlimeBlock = false;

    public boolean enableDynmapCompatible = true;
    public boolean enableCoreProtectModBlockCompatible = true;
    public boolean enableEssentialsNewVersionCompatible = true;
    public boolean enableMythicMobsPatcherCompatible = true;
    public boolean enableWorldEditCompatible = true;
    public boolean enableCitizensCompatible = true;
    public boolean enableSuperiorSkyblock2Compatible = true;
    public boolean enableAdyeshachCompatible = true;
    public boolean enableChemdahCompatible = true;
    public boolean enableDungeonPlusCompatible = true;
    public boolean enableEssentialsLegacyCurrencyCompatible = true;
    public boolean enableDragonCoreNashornCompatible = true;
    public boolean enableDungeonPlusUnsafeCompatible = true;
    public boolean enableAdyeshachUnsafeCompatible = true;
    public boolean enableAttributePlusUnsafeCompatible = true;
    public boolean enableAttributePlusNashornCompatible = true;
    public boolean enableVoidGenJsonCompatible = true;
    public boolean enableGlowApiReflectionCompatible = true;
    public List<String> disableHopperMoveEventWorlds = Lists.<String>newArrayList();

    public boolean waitForgeServerChatEvent = false;

    public boolean bridgeForgeExplosionEventToBukkit = true; // CatRoom
    public boolean bridgeForgeAttackEventToBukkit = true; // CREF

    public int craftRequestThrottle = 20;
    /** 每 tick、每个维度从 pending 队列最多完成多少次整区块列发送。原版等价为 82。 */
    public int maxChunkSendsPerTick = 82;
    /** 每名玩家两次完整区块包之间最少相隔的世界 tick。小于等于 0 关闭。 */
    public int minTicksBetweenChunkSendsPerPlayer = 0;
    /** 每 tick、每个维度每名玩家最多接收多少条完整区块包。小于等于 0 不限制。 */
    public int maxChunkSendsPerPlayerPerTick = 0;
    /** 每 tick、每个维度最多广播多少批区块内方块差分。0 不限制。 */
    public int maxChunkBlockDeltaBroadcastsPerTick = 0;
    /** 差分预算用尽时：false 留到下个 tick，true 丢弃本批。 */
    public boolean discardBlockDeltasWhenOverBudget = false;
    public int itemNBTThrottle = 200;
    public boolean limitFastClickGUI = false;
    public int clickGUIThrottle = 50;
    public int releaseUseItemThrottle = 20;

    public boolean disableUpdateGameProfile = false;
    public boolean disableFMLHandshake = false;
    public boolean disableFMLStatusModInfo = false;
    public boolean disableAsyncCatchWarn = false;
    public boolean versionCheck = true;

    public boolean enableAffinity = false;
    public BitSet affinity = Affinity.getAffinity();

    public boolean enableAsyncCatcher = true;

    public CatServerConfig(String file) {
        this.configFile = new File(file);
    }

    public void loadConfig() {
        config = YamlConfiguration.loadConfiguration(configFile);
        // world
        keepSpawnInMemory = getOrWriteBooleanConfig("world.keepSpawnInMemory", keepSpawnInMemory);
        enableSkipEntityTick = getOrWriteBooleanConfig("world.enableSkipEntityTick", enableSkipEntityTick);
        enableSkipTileEntityTick = getOrWriteBooleanConfig("world.enableSkipTileEntityTick", enableSkipTileEntityTick);
        worldGenMaxTickTime = getOrWriteIntConfig("world.worldGenMaxTick", worldGenMaxTickTime);
        disableForgeGenerateWorlds = getOrWriteStringListConfig("world.disableForgeGenerateWorlds", disableForgeGenerateWorlds);
        preventBlockLoadChunk = getOrWriteBooleanConfig("world.preventBlockLoadChunk", preventBlockLoadChunk);
        autoUnloadDimensions = getOrWriteIntegerListConfig("world.autoUnloadDimensions", autoUnloadDimensions);
        enableRealtime = getOrWriteBooleanConfig("world.enableRealtime", enableRealtime);
        forceSaveOnWatchdog = getOrWriteBooleanConfig("world.forceSaveOnWatchdog", forceSaveOnWatchdog);
        maxEntityCollision = getOrWriteIntConfig("world.maxEntityCollision", maxEntityCollision);
        saveBukkitWorldDimensionId = getOrWriteBooleanConfig("world.saveBukkitWorldDimensionId", saveBukkitWorldDimensionId);
        // fakeplayer
        fakePlayerPermissions = getOrWriteStringListConfig("fakePlayer.permissions", fakePlayerPermissions);
        fakePlayerEventPass = getOrWriteBooleanConfig("fakePlayer.eventPass", fakePlayerEventPass);
        // vanilla
        fixPlayBossSoundToOtherWorld = getOrWriteBooleanConfig("vanilla.fixPlayBossSoundToOtherWorld", fixPlayBossSoundToOtherWorld);
        fixLessCrystalRespawnDragon = getOrWriteBooleanConfig("vanilla.fixLessCrystalRespawnDragon", fixLessCrystalRespawnDragon);
        preventPistonPushTileEntity = getOrWriteBooleanConfig("vanilla.preventPistonPushTileEntity", preventPistonPushTileEntity);
        preventPistonPushRail = getOrWriteBooleanConfig("vanilla.preventPistonPushRail", preventPistonPushRail);
        preventPistonPushSlimeBlock = getOrWriteBooleanConfig("vanilla.preventPistonPushSlimeBlock", preventPistonPushRail);
        // plugin
        enableDynmapCompatible = getOrWriteBooleanConfig("plugin.patcher.enableDynmapCompatible", enableDynmapCompatible);
        enableCoreProtectModBlockCompatible = getOrWriteBooleanConfig("plugin.patcher.enableCoreProtectModBlockCompatible", enableCoreProtectModBlockCompatible);
        enableEssentialsNewVersionCompatible = getOrWriteBooleanConfig("plugin.patcher.enableEssentialsNewVersionCompatible", enableEssentialsNewVersionCompatible);
        enableMythicMobsPatcherCompatible = getOrWriteBooleanConfig("plugin.patcher.enableMythicMobsPatcherCompatible", enableMythicMobsPatcherCompatible);
        enableWorldEditCompatible = getOrWriteBooleanConfig("plugin.patcher.enableWorldEditCompatible", enableWorldEditCompatible);
        enableCitizensCompatible = getOrWriteBooleanConfig("plugin.patcher.enableCitizensCompatible", enableCitizensCompatible);
        enableSuperiorSkyblock2Compatible = getOrWriteBooleanConfig("plugin.patcher.enableSuperiorSkyblock2Compatible", enableSuperiorSkyblock2Compatible);
        enableAdyeshachCompatible = getOrWriteBooleanConfig("plugin.patcher.enableAdyeshachCompatible", enableAdyeshachCompatible);
        enableChemdahCompatible = getOrWriteBooleanConfig("plugin.patcher.enableChemdahCompatible", enableChemdahCompatible);
        enableDungeonPlusCompatible = getOrWriteBooleanConfig("plugin.patcher.enableDungeonPlusCompatible", enableDungeonPlusCompatible);
        enableEssentialsLegacyCurrencyCompatible = getOrWriteBooleanConfig("plugin.java25patcher.enableEssentialsLegacyCurrencyCompatible", enableEssentialsLegacyCurrencyCompatible);
        enableDragonCoreNashornCompatible = getOrWriteBooleanConfig("plugin.java25patcher.enableDragonCoreNashornCompatible", enableDragonCoreNashornCompatible);
        enableDungeonPlusUnsafeCompatible = getOrWriteBooleanConfig("plugin.java25patcher.enableDungeonPlusUnsafeCompatible", enableDungeonPlusUnsafeCompatible);
        enableAdyeshachUnsafeCompatible = getOrWriteBooleanConfig("plugin.java25patcher.enableAdyeshachUnsafeCompatible", enableAdyeshachUnsafeCompatible);
        enableAttributePlusUnsafeCompatible = getOrWriteBooleanConfig("plugin.java25patcher.enableAttributePlusUnsafeCompatible", enableAttributePlusUnsafeCompatible);
        enableAttributePlusNashornCompatible = getOrWriteBooleanConfig("plugin.java25patcher.enableAttributePlusNashornCompatible", enableAttributePlusNashornCompatible);
        enableVoidGenJsonCompatible = getOrWriteBooleanConfig("plugin.java25patcher.enableVoidGenJsonCompatible", enableVoidGenJsonCompatible);
        enableGlowApiReflectionCompatible = getOrWriteBooleanConfig("plugin.java25patcher.enableGlowApiReflectionCompatible", enableGlowApiReflectionCompatible);
        disableHopperMoveEventWorlds = getOrWriteStringListConfig("plugin.disableHopperMoveEventWorlds", disableHopperMoveEventWorlds);
        // async
        waitForgeServerChatEvent = getOrWriteBooleanConfig("async.waitForgeServerChatEvent", waitForgeServerChatEvent);
        // network
        craftRequestThrottle = getOrWriteIntConfig("network.packetLimit.craftRequestThrottle", craftRequestThrottle);
        maxChunkSendsPerTick = Math.max(1, Math.min(256, getOrWriteIntConfig("network.maxChunkSendsPerTick", maxChunkSendsPerTick)));
        minTicksBetweenChunkSendsPerPlayer = Math.max(0, Math.min(2000, getOrWriteIntConfig("network.minTicksBetweenChunkSendsPerPlayer", minTicksBetweenChunkSendsPerPlayer)));
        maxChunkSendsPerPlayerPerTick = Math.max(0, Math.min(512, getOrWriteIntConfig("network.maxChunkSendsPerPlayerPerTick", maxChunkSendsPerPlayerPerTick)));
        maxChunkBlockDeltaBroadcastsPerTick = Math.max(0, Math.min(100000, getOrWriteIntConfig("network.maxChunkBlockDeltaBroadcastsPerTick", maxChunkBlockDeltaBroadcastsPerTick)));
        discardBlockDeltasWhenOverBudget = getOrWriteBooleanConfig("network.discardBlockDeltasWhenOverBudget", discardBlockDeltasWhenOverBudget);
        itemNBTThrottle = getOrWriteIntConfig("network.packetLimit.itemNBTThrottle", itemNBTThrottle);
        limitFastClickGUI = getOrWriteBooleanConfig("network.packetLimit.fastClickGUI", config.getBoolean("vanilla.limitFastClickGUI", limitFastClickGUI));
        clickGUIThrottle = getOrWriteIntConfig("network.packetLimit.clickGUIThrottle", clickGUIThrottle);
        releaseUseItemThrottle = getOrWriteIntConfig("network.packetLimit.releaseUseItemThrottle", releaseUseItemThrottle);
        disableFMLHandshake = getOrWriteBooleanConfig("network.fml.disableHandshake", config.getBoolean("disableFMLHandshake", disableFMLHandshake));
        disableFMLStatusModInfo = getOrWriteBooleanConfig("network.fml.disableStatusModInfo", config.getBoolean("disableFMLStatusModInfo", disableFMLStatusModInfo));
        // compatibility
        bridgeForgeExplosionEventToBukkit = getOrWriteBooleanConfig("compatibility.bridgeForgeExplosionEventToBukkit", bridgeForgeExplosionEventToBukkit);
        bridgeForgeAttackEventToBukkit = getOrWriteBooleanConfig("compatibility.bridgeForgeAttackEventToBukkit", bridgeForgeAttackEventToBukkit);
        // general
        disableUpdateGameProfile = getOrWriteBooleanConfig("disableUpdateGameProfile", disableUpdateGameProfile);
        disableAsyncCatchWarn = getOrWriteBooleanConfig("disableAsyncCatchWarn", disableAsyncCatchWarn);
        versionCheck = getOrWriteBooleanConfig("versionCheck", versionCheck);
        // affinity
        enableAffinity = getOrWriteBooleanConfig("enableAffinity", enableAffinity);
        affinity = validateAndConvertAffinityCFG(config.getIntegerList("affinity"));
        if (enableAffinity) {
            MinecraftServer.LOGGER.info("[CatRoom] CPU Affinity is enabled.");
            Affinity.setAffinity(affinity);
            MinecraftServer.LOGGER.info("[CatRoom] Server Thread is bound cpu: {}", affinity);
        }
        // enable async catcher
        enableAsyncCatcher = getOrWriteBooleanConfig("enableAsyncCatcher", enableAsyncCatcher);
        // remove old config
        config.set("vanilla.limitFastClickGUI", null);
        config.set("disableFMLHandshake", null);
        config.set("disableFMLStatusModInfo", null);
        // save config
        try {
            config.save(configFile);
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    private boolean getOrWriteBooleanConfig(String path, boolean def) {
        if (config.contains(path)) {
            return config.getBoolean(path);
        }
        config.set(path, def);
        return def;
    }

    private int getOrWriteIntConfig(String path, int def) {
        if (config.contains(path)) {
            return config.getInt(path);
        }
        config.set(path, def);
        return def;
    }

    private List<String> getOrWriteStringListConfig(String path, List<String> def) {
        if (config.contains(path)) {
            return config.getStringList(path);
        }
        config.set(path, def);
        return def;
    }

    private List<Integer> getOrWriteIntegerListConfig(String path, List<Integer> def) {
        if (config.contains(path)) {
            return config.getIntegerList(path);
        }
        config.set(path, def);
        return def;
    }

    private BitSet validateAndConvertAffinityCFG(List<Integer> config) {
        if (config.isEmpty()) {
            List<Integer> affinityConfig = new ArrayList<>();
            affinity.stream().forEach(affinityConfig::add);
            this.config.set("affinity", affinityConfig);
            return affinity;
        }

        int maxAvailable = Runtime.getRuntime().availableProcessors();
        FMLLog.info("[CatRoom] Available CPU: {}", maxAvailable);

        BitSet affinity = new BitSet(config.size());
        for (int cpuId : config) {
            if (cpuId < 0 || cpuId >= maxAvailable) {
                FMLLog.warning(String.format("[CatRoom] Unusable CPU #%d, ignored.", cpuId));
                continue;
            }
            affinity.set(cpuId);
        }

        if (affinity.isEmpty()) {
            FMLLog.warning("[CatRoom] Invalid CPU affinity config! Using default affinity (All CPU)...");
            IntStream.range(0, maxAvailable).forEach(affinity::set);
        }

        return affinity;
    }
}
