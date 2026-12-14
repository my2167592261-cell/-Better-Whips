package com.betterwhips.terraria;

public final class TerrariaWhipTiming {
    private static final int VANILLA_FRAMES_PER_TICK = 3;

    private TerrariaWhipTiming() {}

    public static double totalFrames(TerrariaWhipMotion.Kind kind) {
        return kind == TerrariaWhipMotion.Kind.DARK_HARVEST
                ? TerrariaWhipMotion.REAPER_DURATION : TerrariaWhipMotion.POSSESSION_DURATION;
    }

    public static int durationTicks(TerrariaWhipMotion.Kind kind, int attackIntervalTicks) {
        int normal = (int) Math.ceil(totalFrames(kind) / VANILLA_FRAMES_PER_TICK);
        return kind == TerrariaWhipMotion.Kind.DARK_HARVEST
                ? Math.max(1, Math.min(normal, attackIntervalTicks)) : normal;
    }

    public static double frame(TerrariaWhipMotion.Kind kind, int durationTicks, double elapsedTicks) {
        if (kind == TerrariaWhipMotion.Kind.DARK_HARVEST) {
            return elapsedTicks * totalFrames(kind) / Math.max(1, durationTicks);
        }
        return elapsedTicks * VANILLA_FRAMES_PER_TICK;
    }

    public static boolean active(TerrariaWhipMotion.Kind kind, int durationTicks, double elapsedTicks) {
        return elapsedTicks >= 0.0D && frame(kind, durationTicks, elapsedTicks) < totalFrames(kind);
    }
}
