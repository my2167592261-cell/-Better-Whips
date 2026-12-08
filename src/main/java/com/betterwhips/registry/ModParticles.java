package com.betterwhips.registry;

import com.betterwhips.BetterWhipsMod;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

public final class ModParticles {
    public static final DeferredRegister<ParticleType<?>> PARTICLES =
            DeferredRegister.create(ForgeRegistries.PARTICLE_TYPES, BetterWhipsMod.MOD_ID);
    public static final RegistryObject<SimpleParticleType> DARK_HARVEST_SPARK =
            PARTICLES.register("dark_harvest_spark", () -> new SimpleParticleType(false));
    public static final RegistryObject<SimpleParticleType> DARK_HARVEST_REAPING =
            PARTICLES.register("dark_harvest_reaping", () -> new SimpleParticleType(false));

    private ModParticles() {}
}
