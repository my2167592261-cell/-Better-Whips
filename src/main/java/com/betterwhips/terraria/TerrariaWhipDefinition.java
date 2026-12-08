package com.betterwhips.terraria;

import com.betterwhips.config.WhipDamageConfig;
import com.betterwhips.network.TerrariaWhipNetwork;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import java.math.BigDecimal;
import java.util.*;
import java.util.function.*;

/** Explicit gameplay registration. Adding a whip cannot silently inherit Possession's behavior. */
public record TerrariaWhipDefinition(ResourceLocation id, DoubleSupplier damage, DoubleSupplier attackSpeed,
                                      double knockback, float penetrationLoss, float swingPitch,
                                      SummonMarkType mark, Consumer<WhipHit> onWhipHit,
                                      Consumer<List<Component>> effectTooltip) {
    public record WhipHit(ServerLevel level, ServerPlayer owner, LivingEntity victim, Vec3 contact, Vec3 direction) {}
    private static final Map<TerrariaWhipMotion.Kind, TerrariaWhipDefinition> DEFINITIONS =
            new EnumMap<>(TerrariaWhipMotion.Kind.class);
    static {
        SummonMarkType dark = new SummonMarkType(id("dark_harvest"), WhipDamageConfig::darkHarvestMarkDamage,
                TerrariaSummonMark.DURATION_TICKS, SummonMarkType.Visual.DARK_ENERGY, false,
                hit -> DarkHarvestReaping.activate(hit.level(), hit.owner(), hit.victim(), hit.origin(), hit.direct()));
        SummonMarkType possession = new SummonMarkType(id("possession"), WhipDamageConfig::possessionMarkDamage,
                TerrariaSummonMark.DURATION_TICKS, SummonMarkType.Visual.OMEN, true,
                hit -> PossessionOmenEffect.activate(hit.level(), hit.owner().getUUID(), hit.victim()));
        register(TerrariaWhipMotion.Kind.DARK_HARVEST, new TerrariaWhipDefinition(id("dark_harvest"),
                WhipDamageConfig::darkHarvestDamage, WhipDamageConfig::darkHarvestAttackSpeed,
                0.3, 0.10F, 1.02F, dark, hit -> {
                    HarvestTimeEffect.refresh(hit.owner());
                    TerrariaWhipNetwork.broadcastDarkHarvestHit(hit.level(), hit.contact(), hit.direction());
                }, TerrariaWhipDefinition::darkTooltip));
        register(TerrariaWhipMotion.Kind.POSSESSION, new TerrariaWhipDefinition(id("possession"),
                WhipDamageConfig::possessionDamage, WhipDamageConfig::possessionAttackSpeed,
                0.4, 0.05F, 1.15F, possession,
                hit -> TerrariaWhipNetwork.broadcastPossessionHit(hit.level(), hit.contact(), hit.direction()),
                TerrariaWhipDefinition::possessionTooltip));
    }
    public TerrariaWhipDefinition {
        Objects.requireNonNull(id); Objects.requireNonNull(damage); Objects.requireNonNull(attackSpeed);
        Objects.requireNonNull(mark); Objects.requireNonNull(onWhipHit); Objects.requireNonNull(effectTooltip);
        if (!Double.isFinite(knockback) || knockback < 0 || !Float.isFinite(penetrationLoss)
                || penetrationLoss < 0 || penetrationLoss > 1 || !Float.isFinite(swingPitch) || swingPitch <= 0)
            throw new IllegalArgumentException("Invalid whip profile: " + id);
    }
    public static synchronized void register(TerrariaWhipMotion.Kind kind, TerrariaWhipDefinition definition) {
        Objects.requireNonNull(kind); Objects.requireNonNull(definition);
        if (DEFINITIONS.containsKey(kind) || DEFINITIONS.values().stream().anyMatch(d -> d.id().equals(definition.id())))
            throw new IllegalArgumentException("Duplicate Terraria whip definition: " + definition.id());
        DEFINITIONS.put(kind, definition);
    }
    public static TerrariaWhipDefinition get(TerrariaWhipMotion.Kind kind) {
        TerrariaWhipDefinition result = DEFINITIONS.get(kind);
        if (result == null) throw new IllegalStateException("Missing Terraria whip definition: " + kind);
        return result;
    }
    public float penetrationMultiplier(int successfulHits) {
        return Math.max(0.0F, 1.0F - penetrationLoss * Math.max(0, successfulHits));
    }

    public void appendTooltip(List<Component> lines) {
        add(lines, "tooltip.better_whips.terraria.damage", ChatFormatting.GOLD, number(damage.getAsDouble()));
        add(lines, "tooltip.better_whips.terraria.attack_speed", ChatFormatting.GRAY, number(attackSpeed.getAsDouble()));
        add(lines, "tooltip.better_whips.terraria.tag_damage", ChatFormatting.BLUE,
                number(mark.damage()), number(TerrariaSummonMark.DAMAGE_WINDOW_TICKS / 20.0));
        add(lines, "tooltip.better_whips.terraria.focus", ChatFormatting.GRAY);
        add(lines, "tooltip.better_whips.terraria.summon_weapon", ChatFormatting.GRAY);
        effectTooltip.accept(lines);
        add(lines, "tooltip.better_whips.terraria.penetration", ChatFormatting.DARK_GRAY, number(penetrationLoss * 100.0F));
    }
    private static void darkTooltip(List<Component> lines) {
        add(lines, "tooltip.better_whips.dark_harvest.energy", ChatFormatting.DARK_PURPLE);
        add(lines, "tooltip.better_whips.dark_harvest.harvest_time", ChatFormatting.DARK_PURPLE,
                number(HarvestTimeEffect.ATTACK_SPEED_BONUS * 100), number(HarvestTimeEffect.DURATION_TICKS / 20.0));
        add(lines, "tooltip.better_whips.dark_harvest.reaping", ChatFormatting.DARK_PURPLE,
                number(DarkHarvestReaping.RANGE), number(DarkHarvestReaping.MAX_TARGETS), number(WhipDamageConfig.darkHarvestReapDamage()));
        add(lines, "tooltip.better_whips.dark_harvest.duration", ChatFormatting.GRAY, number(TerrariaSummonMark.DURATION_TICKS / 20.0));
    }
    private static void possessionTooltip(List<Component> lines) {
        add(lines, "tooltip.better_whips.possession.energy", ChatFormatting.GREEN);
        add(lines, "tooltip.better_whips.possession.visions", ChatFormatting.GREEN,
                number(PossessionOmenEffect.PHANTOM_COUNT), number(WhipDamageConfig.possessionOmenDamage()));
        add(lines, "tooltip.better_whips.possession.duration", ChatFormatting.GRAY, number(TerrariaSummonMark.DURATION_TICKS / 20.0));
        add(lines, "tooltip.better_whips.possession.swings", ChatFormatting.GRAY, number(TerrariaWhipMotion.POSSESSION_LASHES));
    }
    private static void add(List<Component> lines, String key, ChatFormatting style, Object... values) {
        lines.add(Component.translatable(key, values).withStyle(style));
    }
    private static String number(double value) { return BigDecimal.valueOf(value).stripTrailingZeros().toPlainString(); }
    private static ResourceLocation id(String path) { return new ResourceLocation("better_whips", path); }
}
