package com.betterwhips.sculk;

import net.minecraft.world.entity.Entity;

/** A narrow, synchronous source scope for coordinate-only sound events. */
public final class SculkWhipSoundOrigin {
    private static final ThreadLocal<Entity> SOURCE = new ThreadLocal<>();
    private SculkWhipSoundOrigin() {}

    public static Entity current() { return SOURCE.get(); }

    // Do not walk projectile owners, tame owners or indirect game-event sources.
    // Unknown sources remain audible, as do other players and other entities.
    public static boolean isExternal(Entity holder, Entity source) {
        return source == null || (source != holder && !source.getUUID().equals(holder.getUUID()));
    }

    public static void withSource(Entity source, Runnable play) {
        Entity previous = SOURCE.get();
        SOURCE.set(source);
        try { play.run(); }
        finally {
            if (previous == null) SOURCE.remove();
            else SOURCE.set(previous);
        }
    }
}
