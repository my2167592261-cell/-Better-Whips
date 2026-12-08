package com.betterwhips.config;

import net.minecraftforge.common.ForgeConfigSpec;

/** Local visual option, never synchronized to the server. */
public final class WhipShadowConfig {
    public static final ForgeConfigSpec SPEC;
    private static final ForgeConfigSpec.BooleanValue ENABLED;
    static {
        ForgeConfigSpec.Builder b = new ForgeConfigSpec.Builder();
        ENABLED = b.comment("Draw held whip geometry in shader-pack shadow passes. Set false to restore legacy shadow behavior.")
                .define("whipShadows", true);
        SPEC = b.build();
    }
    public static boolean enabled() { return !SPEC.isLoaded() || ENABLED.get(); }
    private WhipShadowConfig() {}
}
