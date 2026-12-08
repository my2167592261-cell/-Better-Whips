package com.betterwhips.terraria;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import java.util.*;
import java.util.function.Consumer;

/** Common tick/teardown registration for persistent summon effects. Register during common setup. */
public final class SummonEffects {
    public enum Phase { BEFORE_PROCS, AFTER_PROCS }
    private record Entry(Phase phase, Consumer<MinecraftServer> tick, Runnable clear) {}
    private static final Map<ResourceLocation, Entry> ENTRIES = new LinkedHashMap<>();
    static {
        register(id("dark_harvest"), Phase.BEFORE_PROCS, DarkHarvestReaping::tick, DarkHarvestReaping::clear);
        register(id("possession"), Phase.AFTER_PROCS, PossessionOmenEffect::tick, PossessionOmenEffect::clear);
    }
    private SummonEffects() {}
    public static synchronized void register(ResourceLocation id, Phase phase, Consumer<MinecraftServer> tick, Runnable clear) {
        Objects.requireNonNull(id); Objects.requireNonNull(phase); Objects.requireNonNull(tick); Objects.requireNonNull(clear);
        if (ENTRIES.putIfAbsent(id, new Entry(phase, tick, clear)) != null)
            throw new IllegalArgumentException("Duplicate summon effect: " + id);
    }
    static void tick(Phase phase, MinecraftServer server) {
        for (Entry entry : ENTRIES.values()) if (entry.phase() == phase) entry.tick().accept(server);
    }
    static void clear() { for (Entry entry : ENTRIES.values()) entry.clear().run(); }
    private static ResourceLocation id(String path) { return new ResourceLocation("better_whips", path); }
}
