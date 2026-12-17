package co.aikar.timings;

import org.bukkit.plugin.Plugin;

/**
 * Paper {@code Timings.of} entry point. Returns a no-op so MythicMobs 4.11 can finish
 * {@code Minecraft18Timing} initialization on a server that does not record timings.
 */
public final class Timings {
    private static final Timing NO_OP = new Timing() {};

    private Timings() {
    }

    public static Timing of(Plugin plugin, String name, Timing parent) {
        return NO_OP;
    }
}
