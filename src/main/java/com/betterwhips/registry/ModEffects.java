package com.betterwhips.registry;

import com.betterwhips.BetterWhipsMod;
import com.betterwhips.terraria.HarvestTimeEffect;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraftforge.registries.RegistryObject;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;

public final class ModEffects {
    public static final DeferredRegister<MobEffect> MOB_EFFECTS =
            DeferredRegister.create(ForgeRegistries.MOB_EFFECTS, BetterWhipsMod.MOD_ID);

    public static final RegistryObject<MobEffect> HARVEST_TIME =
            MOB_EFFECTS.register("harvest_time", HarvestTimeEffect::new);

    public static final RegistryObject<MobEffect> WATER_PROTECTION_READY =
            MOB_EFFECTS.register("water_protection_ready",
                    () -> new MarkerEffect(MobEffectCategory.BENEFICIAL, 0x45DFF4));

    public static final RegistryObject<MobEffect> WATER_PROTECTION_COOLDOWN =
            MOB_EFFECTS.register("water_protection_cooldown",
                    () -> new MarkerEffect(MobEffectCategory.NEUTRAL, 0x4B7182));

    private static RegistryObject<MobEffect> relay(String key,int color,MobEffectCategory category){
        return MOB_EFFECTS.register(key,()->new MarkerEffect(category,color));
    }
    public static final RegistryObject<MobEffect> OBLITERATE=relay("obliterate_cooldown",0xdc334c,MobEffectCategory.NEUTRAL);
    public static final RegistryObject<MobEffect> INDESTRUCTIBLE=relay("indestructible_cooldown",0x857298,MobEffectCategory.NEUTRAL);
    public static final RegistryObject<MobEffect> DEATH_REALM=relay("death_realm_cooldown",0x654899,MobEffectCategory.NEUTRAL);
    public static final RegistryObject<MobEffect> TRIBUTE=relay("realm_tribute",0xb94af8,MobEffectCategory.BENEFICIAL);
    public static final RegistryObject<MobEffect> BARRIER=relay("relay_barrier",0xf5526b,MobEffectCategory.BENEFICIAL);

    public static final RegistryObject<MobEffect> DARKNESS_RISE=MOB_EFFECTS.register("darkness_rise",
        ()->new DarknessEffect().addAttributeModifier(
            net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED,
            "b17c8a25-7ff5-48a2-8417-60ce3fc7ab3f",.10,
            net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.MULTIPLY_TOTAL));

    private static final class DarknessEffect extends MobEffect {
        DarknessEffect(){super(MobEffectCategory.BENEFICIAL,0xcf1649);}
        @Override public double getAttributeModifierValue(int amplifier, net.minecraft.world.entity.ai.attributes.AttributeModifier modifier){
            return com.betterwhips.config.RelayOption.MOVE.n()/100.;
        }
    }
    private ModEffects() {}

    private static final class MarkerEffect extends MobEffect {
        private MarkerEffect(MobEffectCategory category, int color) {
            super(category, color);
        }
    }
}
