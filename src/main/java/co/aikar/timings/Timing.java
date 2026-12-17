package co.aikar.timings;

/**
 * Paper timings type. CatRoom has no timings implementation. MythicMobs looks this interface up by name
 * and no-ops when the methods exist.
 */
public interface Timing {
    default void startTimingIfSync() {
    }

    default void stopTimingIfSync() {
    }
}
