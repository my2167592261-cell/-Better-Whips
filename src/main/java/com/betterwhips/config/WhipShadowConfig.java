package com.betterwhips.config;

import net.minecraftforge.common.ForgeConfigSpec;

public final class WhipShadowConfig {
    public static final ForgeConfigSpec SPEC;
    private static final ForgeConfigSpec.BooleanValue ENABLED, PAUSE_PACK, VOICE, CARD, MOTION;
    public static boolean local(int index){
        return !SPEC.isLoaded()||option(index).get();
    }
    private static ForgeConfigSpec.BooleanValue option(int index){
        return index==0?VOICE:index==1?CARD:MOTION;
    }
    public static void toggle(int index){
        if(SPEC.isLoaded()){option(index).set(!local(index));SPEC.save();}
    }
    public static boolean pauseRealmShaders(){return !SPEC.isLoaded()||PAUSE_PACK.get();}
    private static final ForgeConfigSpec.EnumValue<Reflection> REFLECTIONS;
    public enum Reflection { OFF, LOW, HIGH }
    public static Reflection reflections(){return SPEC.isLoaded()?REFLECTIONS.get():Reflection.LOW;}
    static {
        ForgeConfigSpec.Builder b = new ForgeConfigSpec.Builder();
        ENABLED = b.comment("Draw held whip geometry in shader-pack shadow passes. Set false to restore legacy shadow behavior.")
                .define("whipShadows", true);
        REFLECTIONS=b.comment("Realm surface reflections. OFF keeps the terrain tint and sky. LOW uses fewer samples, HIGH resolves more detail.")
            .defineEnum("realmReflections",Reflection.LOW);
        PAUSE_PACK=b.comment("Temporarily suspend a supported external shader pack for local realm participants. Disable to avoid pack reload latency.")
            .define("pauseRealmShaders",true);
        VOICE=b.define("relayVoice",true);
        CARD=b.define("relayTooltip",true);
        MOTION=b.define("relayTooltipMotion",true);
        SPEC = b.build();
    }
    public static boolean enabled() { return !SPEC.isLoaded() || ENABLED.get(); }
    private WhipShadowConfig() {}
}
