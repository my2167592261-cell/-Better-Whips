package com.betterwhips.registry;

import com.google.common.collect.ImmutableSet;
import net.minecraft.world.entity.npc.VillagerProfession;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

public final class ModProfessions {
    private ModProfessions() {}
    public static final DeferredRegister<VillagerProfession> PROFESSIONS =
            DeferredRegister.create(ForgeRegistries.VILLAGER_PROFESSIONS, "better_whips");
    // This profession is assigned by the village recruitment system, not a workstation.
    public static final RegistryObject<VillagerProfession> WHIPMASTER = PROFESSIONS.register("whipmaster",
            () -> new VillagerProfession("whipmaster", poi -> false, poi -> false,
                    ImmutableSet.of(), ImmutableSet.of(), null));
    public static void register(IEventBus bus) { PROFESSIONS.register(bus); }
}
