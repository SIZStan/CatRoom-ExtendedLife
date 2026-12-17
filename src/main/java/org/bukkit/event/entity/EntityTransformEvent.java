package org.bukkit.event.entity;

import java.util.Collections;
import java.util.List;
import org.bukkit.entity.Entity;
import org.bukkit.event.Cancellable;
import org.bukkit.event.HandlerList;

/**
 * 1.13 entity conversion event. Minecraft 1.12 never fires it. The class exists so plugins
 * that reference it, including MythicMobs 4.11 {@code MobListeners}, can register their other listeners.
 */
public class EntityTransformEvent extends EntityEvent implements Cancellable {
    private static final HandlerList handlers = new HandlerList();
    private final TransformReason transformReason;
    private final Entity transformed;
    private boolean cancelled;

    public EntityTransformEvent(Entity original, Entity transformed, TransformReason transformReason) {
        super(original);
        this.transformed = transformed;
        this.transformReason = transformReason == null ? TransformReason.UNKNOWN : transformReason;
    }

    public Entity getTransformedEntity() {
        return transformed;
    }

    public List<Entity> getTransformedEntities() {
        return transformed == null ? Collections.<Entity>emptyList() : Collections.singletonList(transformed);
    }

    public TransformReason getTransformReason() {
        return transformReason;
    }

    @Override
    public boolean isCancelled() {
        return cancelled;
    }

    @Override
    public void setCancelled(boolean cancel) {
        this.cancelled = cancel;
    }

    @Override
    public HandlerList getHandlers() {
        return handlers;
    }

    public static HandlerList getHandlerList() {
        return handlers;
    }

    public enum TransformReason {
        DROWNED,
        CURED,
        INFECTED,
        SHEARED,
        LIGHTNING,
        SPLIT,
        PIGLIN_ZOMBIFIED,
        METAMORPHOSIS,
        UNKNOWN
    }
}
