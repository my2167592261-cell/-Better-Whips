package com.betterwhips.terraria;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import com.betterwhips.summon.SummonIdentity;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.DoubleSupplier;

/** A mark's gameplay contract. Proc callbacks run after the original hurt call completes. */
public record SummonMarkType(ResourceLocation id, DoubleSupplier bonusDamage, int durationTicks,
                             Visual visual, boolean consumeOnHit, Consumer<Hit> onSummonHit) {
    public enum Visual { WHITE, OMEN, DARK_ENERGY }
    public record Hit(ServerLevel level, ServerPlayer owner, LivingEntity victim, Vec3 origin,
                      SummonIdentity summon, Entity direct) {}
    public SummonMarkType {
        Objects.requireNonNull(id); Objects.requireNonNull(bonusDamage);
        Objects.requireNonNull(visual); Objects.requireNonNull(onSummonHit);
        if (durationTicks < 1) throw new IllegalArgumentException("Mark duration must be positive");
    }
    public double damage() {
        double value = bonusDamage.getAsDouble();
        return Double.isFinite(value) ? Math.max(0, Math.min(Float.MAX_VALUE, value)) : 0;
    }
}
