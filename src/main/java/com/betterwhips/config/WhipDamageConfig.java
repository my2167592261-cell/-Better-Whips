package com.betterwhips.config;

import net.minecraftforge.common.ForgeConfigSpec;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Locale;

public final class WhipDamageConfig {
    public static final String FILE_NAME = "better_whips.toml";
    public static final ForgeConfigSpec SPEC;
    public static final ForgeConfigSpec.BooleanValue ALLOW_IN_GAME_CONFIG;
    public static final ForgeConfigSpec.BooleanValue WHIPS_ENCHANTABLE;
    public static final ForgeConfigSpec.BooleanValue ALLOW_OFFHAND_WHIPS;
    public static final ForgeConfigSpec.BooleanValue ALLOW_MIXED_USE;
    public static final ForgeConfigSpec.BooleanValue SLOW_WHILE_USING_WHIP;
    public static final ForgeConfigSpec.BooleanValue WITHER_WHIP_BREAK_BLOCKS;
    private static final List<NumericEntry> DAMAGE_ENTRIES;
    private static final List<NumericEntry> ATTACK_SPEED_ENTRIES;
    private static final List<NumericEntry> SUMMON_MARK_ENTRIES;
    private static final List<NumericEntry> SPECIAL_EFFECT_ENTRIES;
    private static final List<NumericEntry> ALL_ENTRIES;
    private static final Map<ForgeConfigSpec.DoubleValue, Integer> INDEX = new java.util.IdentityHashMap<>();
    private static volatile WhipConfigSnapshot serverValues, remoteValues;
    public static WhipConfigSnapshot effective() { WhipConfigSnapshot snapshot=serverValues; return snapshot != null ? snapshot : remoteValues; }
    public static void setServerValues(WhipConfigSnapshot snapshot) { serverValues = snapshot; }
    public static void setRemoteValues(WhipConfigSnapshot snapshot) { remoteValues = snapshot; }
    public static WhipConfigSnapshot globalSnapshot() {
        double[] values = new double[ALL_ENTRIES.size()];
        for(int i=0;i<values.length;i++) values[i]=ALL_ENTRIES.get(i).value==RelayOption.HITS.entry?Math.round(globalValue(ALL_ENTRIES.get(i).value)):globalValue(ALL_ENTRIES.get(i).value);
        return new WhipConfigSnapshot(globalBool(ALLOW_IN_GAME_CONFIG),globalBool(WHIPS_ENCHANTABLE),globalBool(ALLOW_OFFHAND_WHIPS),globalBool(ALLOW_MIXED_USE),globalBool(SLOW_WHILE_USING_WHIP),globalBool(WITHER_WHIP_BREAK_BLOCKS),values);
    }
    private static boolean globalBool(ForgeConfigSpec.BooleanValue v) { return !SPEC.isLoaded() || v.get(); }
    public static void saveGlobal(WhipConfigSnapshot snapshot) {
        if(!SPEC.isLoaded()) throw new IllegalStateException("Global config not loaded");
        for(int i=0;i<ALL_ENTRIES.size();i++) ALL_ENTRIES.get(i).set(snapshot.value(i));
        setWhipsEnchantable(snapshot.enchantable); setAllowOffhandWhips(snapshot.offhand);
        setAllowMixedUse(snapshot.mixedUse); setSlowWhileUsingWhip(snapshot.slow); WITHER_WHIP_BREAK_BLOCKS.set(snapshot.witherBreakBlocks); save();
    }

    private static final ForgeConfigSpec.DoubleValue LEATHER_WHIP;
    private static final ForgeConfigSpec.DoubleValue CHAIN_WHIP;
    private static final ForgeConfigSpec.BooleanValue SPINE_DAMAGE_MIGRATED, RELAY_DAMAGE_MIGRATED;
    private static final ForgeConfigSpec.DoubleValue SPINE_WHIP;
    private static final ForgeConfigSpec.DoubleValue WITHER_WHIP;
    private static final ForgeConfigSpec.DoubleValue GOLDEN_HEAVY_WHIP;
    private static final ForgeConfigSpec.DoubleValue RELAY_DAMAGE, RELAY_SPEED;
    private static final ForgeConfigSpec.DoubleValue DIAMOND_BLADE_WHIP;
    private static final ForgeConfigSpec.DoubleValue EMERALD_WHIP;
    private static final ForgeConfigSpec.DoubleValue AMETHYST_WHIP;
    private static final ForgeConfigSpec.DoubleValue TRAINER_WHIP;
    private static final ForgeConfigSpec.DoubleValue LIGHTNING_WHIP;
    private static final ForgeConfigSpec.DoubleValue DESTRUCTION_WHIP;
    private static final ForgeConfigSpec.DoubleValue WINDWHISPERER_WHIP;
    private static final ForgeConfigSpec.DoubleValue ROYAL_SLIME_WHIP_BASE;
    private static final ForgeConfigSpec.DoubleValue ROYAL_SLIME_WHIP_SPEED;
    private static final ForgeConfigSpec.DoubleValue UNTAMED_SEA_WHIP;
    private static final ForgeConfigSpec.DoubleValue DARK_HARVEST_WHIP;
    private static final ForgeConfigSpec.DoubleValue POSSESSION_WHIP;

    private static final ForgeConfigSpec.DoubleValue LEATHER_WHIP_ATTACK_SPEED;
    private static final ForgeConfigSpec.DoubleValue CHAIN_WHIP_ATTACK_SPEED;
    private static final ForgeConfigSpec.DoubleValue SPINE_WHIP_ATTACK_SPEED;
    private static final ForgeConfigSpec.DoubleValue WITHER_WHIP_ATTACK_SPEED;
    private static final ForgeConfigSpec.DoubleValue GOLDEN_HEAVY_WHIP_ATTACK_SPEED;
    private static final ForgeConfigSpec.DoubleValue DIAMOND_BLADE_WHIP_ATTACK_SPEED;
    private static final ForgeConfigSpec.DoubleValue EMERALD_WHIP_ATTACK_SPEED;
    private static final ForgeConfigSpec.DoubleValue AMETHYST_WHIP_ATTACK_SPEED;
    private static final ForgeConfigSpec.DoubleValue TRAINER_WHIP_ATTACK_SPEED;
    private static final ForgeConfigSpec.DoubleValue LIGHTNING_WHIP_ATTACK_SPEED;
    private static final ForgeConfigSpec.DoubleValue DESTRUCTION_WHIP_ATTACK_SPEED;
    private static final ForgeConfigSpec.DoubleValue WINDWHISPERER_WHIP_ATTACK_SPEED;
    private static final ForgeConfigSpec.DoubleValue ROYAL_SLIME_WHIP_ATTACK_SPEED;
    private static final ForgeConfigSpec.DoubleValue UNTAMED_SEA_WHIP_ATTACK_SPEED;
    private static final ForgeConfigSpec.DoubleValue DARK_HARVEST_MARK_DAMAGE;
    private static final ForgeConfigSpec.DoubleValue POSSESSION_MARK_DAMAGE;
    private static final ForgeConfigSpec.DoubleValue DARK_HARVEST_REAP_DAMAGE;
    private static final ForgeConfigSpec.DoubleValue POSSESSION_OMEN_DAMAGE;

    private static final ForgeConfigSpec.DoubleValue DARK_HARVEST_ATTACK_SPEED;
    private static final ForgeConfigSpec.DoubleValue POSSESSION_ATTACK_SPEED;

    private static final Map<String, ForgeConfigSpec.DoubleValue> CASTLEVANIA_DAMAGE = new LinkedHashMap<>();
    private static final Map<String, ForgeConfigSpec.DoubleValue> CASTLEVANIA_SPEED = new LinkedHashMap<>();
    private static final Map<String, ForgeConfigSpec.DoubleValue> CASTLEVANIA_UNDEAD_MULTIPLIER = new LinkedHashMap<>();
    private static final ForgeConfigSpec.DoubleValue SCULK_SPEED;
    private static final ForgeConfigSpec.DoubleValue[] SCULK_MELEE = new ForgeConfigSpec.DoubleValue[3];
    private static final ForgeConfigSpec.DoubleValue[] SCULK_SONIC = new ForgeConfigSpec.DoubleValue[3];

    static {
        ForgeConfigSpec.Builder builder = new ForgeConfigSpec.Builder();
        builder.push("general");
        ALLOW_IN_GAME_CONFIG = builder.define("allowInGameConfig", true);
        WHIPS_ENCHANTABLE = builder.define("whipsEnchantable", true);
        ALLOW_OFFHAND_WHIPS = builder.define("allowOffhandWhips", true);
        ALLOW_MIXED_USE = builder.define("allowMixedUse", true);
        SLOW_WHILE_USING_WHIP = builder.define("slowWhileUsingWhip", true);
        WITHER_WHIP_BREAK_BLOCKS = builder.comment("Allow Wither Whip skull impacts to destroy blocks.").define("witherWhipBreakBlocks", true);
        RELAY_DAMAGE_MIGRATED = builder.define("relayBase13Migrated", false);
        SPINE_DAMAGE_MIGRATED = builder.define("spineDamageDefaultMigrated", false);
        builder.pop();

        List<NumericEntry> damageEntries = new ArrayList<>();
        builder.push("damage");
        LEATHER_WHIP = define(builder, damageEntries, "leather_whip", "leatherWhip", 0.2D, 0.0D, 1000000.0D, "config.better_whips.damage.leather_whip");
        CHAIN_WHIP = define(builder, damageEntries, "chain_whip", "chainWhip", 0.6D, 0.0D, 1000000.0D, "config.better_whips.damage.chain_whip");
        SPINE_WHIP = define(builder, damageEntries, "spine_whip", "spineWhip", 0.6D, 0.0D, 1000000.0D, "config.better_whips.damage.spine_whip");
        WITHER_WHIP = define(builder, damageEntries, "wither_whip", "witherWhip", 0.9D, 0.0D, 1000000.0D, "config.better_whips.damage.wither_whip");
        GOLDEN_HEAVY_WHIP = define(builder, damageEntries, "golden_heavy_whip", "goldenHeavyWhip", 2.0D, 0.0D, 1000000.0D, "config.better_whips.damage.golden_heavy_whip");
        RELAY_DAMAGE = define(builder, damageEntries, "crimson_relay", "crimsonRelay", 13D, 0D, 1000000D, "config.better_whips.damage.crimson_relay");
        DIAMOND_BLADE_WHIP = define(builder, damageEntries, "diamond_blade_whip", "diamondBladeWhip", 0.7D, 0.0D, 1000000.0D, "config.better_whips.damage.diamond_blade_whip");
        EMERALD_WHIP = define(builder, damageEntries, "emerald_whip", "emeraldWhip", 0.5D, 0.0D, 1000000.0D, "config.better_whips.damage.emerald_whip");
        AMETHYST_WHIP = define(builder, damageEntries, "amethyst_whip", "amethystWhip", 0.7D, 0.0D, 1000000.0D, "config.better_whips.damage.amethyst_whip");
        TRAINER_WHIP = define(builder, damageEntries, "trainer_whip", "trainerWhip", 0.2D, 0.0D, 1000000.0D, "config.better_whips.damage.trainer_whip");
        LIGHTNING_WHIP = define(builder, damageEntries, "lightning_whip", "lightningWhip", 0.5D, 0.0D, 1000000.0D, "config.better_whips.damage.lightning_whip");
        DESTRUCTION_WHIP = define(builder, damageEntries, "destruction_whip", "destructionWhip", 3.0D, 0.0D, 1000000.0D, "config.better_whips.damage.destruction_whip");
        WINDWHISPERER_WHIP = define(builder, damageEntries, "windwhisperer_whip", "windwhispererWhip", 0.3D, 0.0D, 1000000.0D, "config.better_whips.damage.windwhisperer_whip");
        ROYAL_SLIME_WHIP_BASE = define(builder, damageEntries, "royal_slime_whip_base", "royalSlimeWhipBase", 1.0D, 0.0D, 1000000.0D, "config.better_whips.damage.royal_slime_whip_base");
        ROYAL_SLIME_WHIP_SPEED = define(builder, damageEntries, "royal_slime_whip_speed", "royalSlimeWhipSpeed", 1.5D, 0.0D, 1000000.0D, "config.better_whips.damage.royal_slime_whip_speed");
        UNTAMED_SEA_WHIP = define(builder, damageEntries, "untamed_sea_whip", "untamedSeaWhip", 5.0D, 0.0D, 1000000.0D, "config.better_whips.damage.untamed_sea_whip");
        DARK_HARVEST_WHIP = define(builder, damageEntries, "dark_harvest", "darkHarvest", 33.0D, 0.0D, 1000000.0D, "config.better_whips.damage.dark_harvest");
        POSSESSION_WHIP = define(builder, damageEntries, "possession", "possession", 33.0D, 0.0D, 1000000.0D, "config.better_whips.damage.possession");
        CASTLEVANIA_DAMAGE.put("castlevania_leather_whip", define(builder, damageEntries, "castlevania_leather_whip", "castlevaniaLeatherWhip", com.betterwhips.castlevania.CastlevaniaWhipKind.LEATHER.defaultDamage(), 0D, 1000000D, "config.better_whips.damage.castlevania_leather_whip"));
        CASTLEVANIA_DAMAGE.put("castlevania_thorn_whip", define(builder, damageEntries, "castlevania_thorn_whip", "castlevaniaThornWhip", com.betterwhips.castlevania.CastlevaniaWhipKind.THORN.defaultDamage(), 0D, 1000000D, "config.better_whips.damage.castlevania_thorn_whip"));
        CASTLEVANIA_DAMAGE.put("castlevania_chain_whip", define(builder, damageEntries, "castlevania_chain_whip", "castlevaniaChainWhip", com.betterwhips.castlevania.CastlevaniaWhipKind.CHAIN.defaultDamage(), 0D, 1000000D, "config.better_whips.damage.castlevania_chain_whip"));
        CASTLEVANIA_DAMAGE.put("castlevania_morning_star", define(builder, damageEntries, "castlevania_morning_star", "castlevaniaMorningStar", com.betterwhips.castlevania.CastlevaniaWhipKind.MORNING_STAR.defaultDamage(), 0D, 1000000D, "config.better_whips.damage.castlevania_morning_star"));
        CASTLEVANIA_DAMAGE.put("castlevania_flame_whip", define(builder, damageEntries, "castlevania_flame_whip", "castlevaniaFlameWhip", com.betterwhips.castlevania.CastlevaniaWhipKind.FLAME.defaultDamage(), 0D, 1000000D, "config.better_whips.damage.castlevania_flame_whip"));
        SCULK_MELEE[0] = define(builder, damageEntries, "sculk_whip", "sculkWhipTier1", 7.5D, 0D, 1000000D, "config.better_whips.sculk_melee.tier1");
        SCULK_MELEE[1] = define(builder, damageEntries, "sculk_whip", "sculkWhipTier2", 15D, 0D, 1000000D, "config.better_whips.sculk_melee.tier2");
        SCULK_MELEE[2] = define(builder, damageEntries, "sculk_whip", "sculkWhipTier3", 22.5D, 0D, 1000000D, "config.better_whips.sculk_melee.tier3");
        builder.pop();

        List<NumericEntry> attackSpeedEntries = new ArrayList<>();
        builder.push("attack_speed");
        LEATHER_WHIP_ATTACK_SPEED = define(builder, attackSpeedEntries, "leather_whip", "leatherWhip", 1.6D, 0.05D, 1000.0D, "config.better_whips.attack_speed.leather_whip");
        CHAIN_WHIP_ATTACK_SPEED = define(builder, attackSpeedEntries, "chain_whip", "chainWhip", 1.2D, 0.05D, 1000.0D, "config.better_whips.attack_speed.chain_whip");
        SPINE_WHIP_ATTACK_SPEED = define(builder, attackSpeedEntries, "spine_whip", "spineWhip", 1.6D, 0.05D, 1000.0D, "config.better_whips.attack_speed.spine_whip");
        WITHER_WHIP_ATTACK_SPEED = define(builder, attackSpeedEntries, "wither_whip", "witherWhip", 1.6D, 0.05D, 1000.0D, "config.better_whips.attack_speed.wither_whip");
        GOLDEN_HEAVY_WHIP_ATTACK_SPEED = define(builder, attackSpeedEntries, "golden_heavy_whip", "goldenHeavyWhip", 0.6D, 0.05D, 1000.0D, "config.better_whips.attack_speed.golden_heavy_whip");
        RELAY_SPEED = define(builder, attackSpeedEntries, "crimson_relay", "crimsonRelay", 1D, .6D, 4D, "config.better_whips.attack_speed.crimson_relay");
        DIAMOND_BLADE_WHIP_ATTACK_SPEED = define(builder, attackSpeedEntries, "diamond_blade_whip", "diamondBladeWhip", 2.0D, 0.05D, 1000.0D, "config.better_whips.attack_speed.diamond_blade_whip");
        EMERALD_WHIP_ATTACK_SPEED = define(builder, attackSpeedEntries, "emerald_whip", "emeraldWhip", 2.0D, 0.05D, 1000.0D, "config.better_whips.attack_speed.emerald_whip");
        AMETHYST_WHIP_ATTACK_SPEED = define(builder, attackSpeedEntries, "amethyst_whip", "amethystWhip", 2.0D, 0.05D, 1000.0D, "config.better_whips.attack_speed.amethyst_whip");
        TRAINER_WHIP_ATTACK_SPEED = define(builder, attackSpeedEntries, "trainer_whip", "trainerWhip", 2.0D, 0.05D, 1000.0D, "config.better_whips.attack_speed.trainer_whip");
        LIGHTNING_WHIP_ATTACK_SPEED = define(builder, attackSpeedEntries, "lightning_whip", "lightningWhip", 4.0D, 0.05D, 1000.0D, "config.better_whips.attack_speed.lightning_whip");
        DESTRUCTION_WHIP_ATTACK_SPEED = define(builder, attackSpeedEntries, "destruction_whip", "destructionWhip", 2.0D, 0.05D, 1000.0D, "config.better_whips.attack_speed.destruction_whip");
        WINDWHISPERER_WHIP_ATTACK_SPEED = define(builder, attackSpeedEntries, "windwhisperer_whip", "windwhispererWhip", 1.6D, 0.05D, 1000.0D, "config.better_whips.attack_speed.windwhisperer_whip");
        ROYAL_SLIME_WHIP_ATTACK_SPEED = define(builder, attackSpeedEntries, "royal_slime_whip", "royalSlimeWhip", 1.0D, 0.05D, 1000.0D, "config.better_whips.attack_speed.royal_slime_whip");
        UNTAMED_SEA_WHIP_ATTACK_SPEED = define(builder, attackSpeedEntries, "untamed_sea_whip", "untamedSeaWhip", 1.7D, 0.05D, 1000.0D, "config.better_whips.attack_speed.untamed_sea_whip");
        DARK_HARVEST_ATTACK_SPEED = define(builder, attackSpeedEntries, "dark_harvest", "darkHarvest", 2.0D, 0.05D, 1000.0D, "config.better_whips.attack_speed.dark_harvest");
        POSSESSION_ATTACK_SPEED = define(builder, attackSpeedEntries, "possession", "possession", 2.0D, 0.05D, 1000.0D, "config.better_whips.attack_speed.possession");
        CASTLEVANIA_SPEED.put("castlevania_leather_whip", define(builder, attackSpeedEntries, "castlevania_leather_whip", "castlevaniaLeatherWhip", 2.5D, 0.05D, 1000D, "config.better_whips.attack_speed.castlevania_leather_whip"));
        CASTLEVANIA_SPEED.put("castlevania_thorn_whip", define(builder, attackSpeedEntries, "castlevania_thorn_whip", "castlevaniaThornWhip", 2.5D, 0.05D, 1000D, "config.better_whips.attack_speed.castlevania_thorn_whip"));
        CASTLEVANIA_SPEED.put("castlevania_chain_whip", define(builder, attackSpeedEntries, "castlevania_chain_whip", "castlevaniaChainWhip", 2.5D, 0.05D, 1000D, "config.better_whips.attack_speed.castlevania_chain_whip"));
        CASTLEVANIA_SPEED.put("castlevania_morning_star", define(builder, attackSpeedEntries, "castlevania_morning_star", "castlevaniaMorningStar", 2.5D, 0.05D, 1000D, "config.better_whips.attack_speed.castlevania_morning_star"));
        CASTLEVANIA_SPEED.put("castlevania_flame_whip", define(builder, attackSpeedEntries, "castlevania_flame_whip", "castlevaniaFlameWhip", 2.5D, 0.05D, 1000D, "config.better_whips.attack_speed.castlevania_flame_whip"));
        SCULK_SPEED = define(builder, attackSpeedEntries, "sculk_whip", "sculkWhip", 20D / 18D, 0.05D, 1000D, "config.better_whips.attack_speed.sculk_whip");
        builder.pop();

        List<NumericEntry> summonMarkEntries = new ArrayList<>();
        builder.push("summon_mark_damage");
        DARK_HARVEST_MARK_DAMAGE = define(builder, summonMarkEntries, "dark_harvest", "darkHarvest", 15.0D, 0.0D, 1000000.0D, "config.better_whips.summon_mark_damage.dark_harvest");
        POSSESSION_MARK_DAMAGE = define(builder, summonMarkEntries, "possession", "possession", 25.0D, 0.0D, 1000000.0D, "config.better_whips.summon_mark_damage.possession");
        builder.pop();

        List<NumericEntry> specialEffectEntries = new ArrayList<>();
        builder.push("special_effect_damage");
        DARK_HARVEST_REAP_DAMAGE = define(builder, specialEffectEntries, "dark_harvest", "darkHarvest", 15.0D, 0.0D, 1000000.0D, "config.better_whips.special_effect_damage.dark_harvest");
        POSSESSION_OMEN_DAMAGE = define(builder, specialEffectEntries, "possession", "possession", 20.0D, 0.0D, 1000000.0D, "config.better_whips.special_effect_damage.possession");
        CASTLEVANIA_UNDEAD_MULTIPLIER.put("castlevania_leather_whip", define(builder, specialEffectEntries, "castlevania_leather_whip", "castlevaniaLeatherWhip", 1D, 0D, 1000000D, "config.better_whips.undead_multiplier.castlevania_leather_whip"));
        CASTLEVANIA_UNDEAD_MULTIPLIER.put("castlevania_thorn_whip", define(builder, specialEffectEntries, "castlevania_thorn_whip", "castlevaniaThornWhip", 1D, 0D, 1000000D, "config.better_whips.undead_multiplier.castlevania_thorn_whip"));
        CASTLEVANIA_UNDEAD_MULTIPLIER.put("castlevania_chain_whip", define(builder, specialEffectEntries, "castlevania_chain_whip", "castlevaniaChainWhip", 1D, 0D, 1000000D, "config.better_whips.undead_multiplier.castlevania_chain_whip"));
        CASTLEVANIA_UNDEAD_MULTIPLIER.put("castlevania_morning_star", define(builder, specialEffectEntries, "castlevania_morning_star", "castlevaniaMorningStar", 1D, 0D, 1000000D, "config.better_whips.undead_multiplier.castlevania_morning_star"));
        CASTLEVANIA_UNDEAD_MULTIPLIER.put("castlevania_flame_whip", define(builder, specialEffectEntries, "castlevania_flame_whip", "castlevaniaFlameWhip", 1D, 0D, 1000000D, "config.better_whips.undead_multiplier.castlevania_flame_whip"));
        SCULK_SONIC[0] = define(builder, specialEffectEntries, "sculk_whip", "sculkWhipSonicTier1", 6D, 0D, 1000000D, "config.better_whips.sculk_sonic.tier1");
        SCULK_SONIC[1] = define(builder, specialEffectEntries, "sculk_whip", "sculkWhipSonicTier2", 10D, 0D, 1000000D, "config.better_whips.sculk_sonic.tier2");
        SCULK_SONIC[2] = define(builder, specialEffectEntries, "sculk_whip", "sculkWhipSonicTier3", 15D, 0D, 1000000D, "config.better_whips.sculk_sonic.tier3");
        builder.pop();

        builder.push("crimson_relay");
        List<NumericEntry> skills=new ArrayList<>();
        for(var opt:RelayOption.values()){
            opt.entry=define(builder,skills,"crimson_relay",opt.path(),opt.base,opt.min,opt.max,opt.key());
        }
        builder.pop();
        SPEC = builder.build();
        DAMAGE_ENTRIES = Collections.unmodifiableList(damageEntries);
        ATTACK_SPEED_ENTRIES = Collections.unmodifiableList(attackSpeedEntries);
        SUMMON_MARK_ENTRIES = Collections.unmodifiableList(summonMarkEntries);
        SPECIAL_EFFECT_ENTRIES = Collections.unmodifiableList(specialEffectEntries);
        List<NumericEntry> allEntries = new ArrayList<>(damageEntries.size() + attackSpeedEntries.size() + summonMarkEntries.size() + specialEffectEntries.size());
        allEntries.addAll(damageEntries);
        allEntries.addAll(attackSpeedEntries);
        allEntries.addAll(summonMarkEntries);
        allEntries.addAll(specialEffectEntries);
        allEntries.addAll(skills);
        ALL_ENTRIES = Collections.unmodifiableList(allEntries);
        for(int i=0;i<ALL_ENTRIES.size();i++) INDEX.put(ALL_ENTRIES.get(i).value,i);
    }

    private WhipDamageConfig() {
    }

    private static ForgeConfigSpec.DoubleValue define(ForgeConfigSpec.Builder builder, List<NumericEntry> entries,
                                               String id, String path, double defaultValue, double min, double max,
                                               String translationKey) {
        ForgeConfigSpec.DoubleValue value = builder.defineInRange(path, defaultValue, min, max);
        entries.add(new NumericEntry(id, translationKey, defaultValue, min, max, value));
        return value;
    }

    public static void onConfigLoading(net.minecraftforge.fml.event.config.ModConfigEvent.Loading event) {
        if (event.getConfig().getSpec() != SPEC || !SPEC.isLoaded()) return;
        if (!RELAY_DAMAGE_MIGRATED.get()) {
            if (Double.compare(RELAY_DAMAGE.get(), 12D) == 0) RELAY_DAMAGE.set(13D);
            RELAY_DAMAGE_MIGRATED.set(true);
            SPEC.save();
        }
        if (SPINE_DAMAGE_MIGRATED.get()) return;
        if (Double.compare(SPINE_WHIP.get(), 0.7D) == 0) {
            SPINE_WHIP.set(0.6D);
        }
        SPINE_DAMAGE_MIGRATED.set(true);
        SPEC.save();
    }

    public static boolean isLoaded() {
        return SPEC.isLoaded();
    }

    public static boolean allowInGameConfig() {
        WhipConfigSnapshot snapshot=effective(); return snapshot == null ? globalBool(ALLOW_IN_GAME_CONFIG) : snapshot.allowEditing;
    }

    public static boolean whipsEnchantable() {
        WhipConfigSnapshot snapshot=effective(); return snapshot == null ? globalBool(WHIPS_ENCHANTABLE) : snapshot.enchantable;
    }

    public static boolean allowOffhandWhips() {
        WhipConfigSnapshot snapshot=effective(); return snapshot == null ? globalBool(ALLOW_OFFHAND_WHIPS) : snapshot.offhand;
    }

    public static boolean allowMixedUse() {
        WhipConfigSnapshot snapshot=effective(); return snapshot == null ? globalBool(ALLOW_MIXED_USE) : snapshot.mixedUse;
    }

    public static boolean slowWhileUsingWhip() {
        WhipConfigSnapshot snapshot=effective(); return snapshot == null ? globalBool(SLOW_WHILE_USING_WHIP) : snapshot.slow;
    }

    public static boolean witherWhipBreakBlocks() {
        WhipConfigSnapshot snapshot=effective(); return snapshot == null ? globalBool(WITHER_WHIP_BREAK_BLOCKS) : snapshot.witherBreakBlocks;
    }

    public static void setSlowWhileUsingWhip(boolean value) {
        SLOW_WHILE_USING_WHIP.set(value);
    }

    public static void setWhipsEnchantable(boolean value) {
        WHIPS_ENCHANTABLE.set(value);
    }

    public static void setAllowOffhandWhips(boolean value) {
        ALLOW_OFFHAND_WHIPS.set(value);
    }

    public static void setAllowMixedUse(boolean value) {
        ALLOW_MIXED_USE.set(value);
    }

    public static List<NumericEntry> damageEntries() {
        return DAMAGE_ENTRIES;
    }

    public static List<NumericEntry> attackSpeedEntries() {
        return ATTACK_SPEED_ENTRIES;
    }

    public static List<NumericEntry> summonMarkEntries() { return SUMMON_MARK_ENTRIES; }

    public static double terrariaMarkDamage(com.betterwhips.terraria.TerrariaWhipMotion.Kind kind) {
        return com.betterwhips.terraria.TerrariaWhipDefinition.get(kind).mark().damage();
    }

    public static double darkHarvestMarkDamage() { return value(DARK_HARVEST_MARK_DAMAGE); }
    public static double possessionMarkDamage() { return value(POSSESSION_MARK_DAMAGE); }

    public static List<NumericEntry> specialEffectEntries() { return SPECIAL_EFFECT_ENTRIES; }

    public static double darkHarvestReapDamage() { return value(DARK_HARVEST_REAP_DAMAGE); }
    public static double possessionOmenDamage() { return value(POSSESSION_OMEN_DAMAGE); }

    public static List<NumericEntry> allEntries() {
        return ALL_ENTRIES;
    }

    private static double globalValue(ForgeConfigSpec.DoubleValue value) { return SPEC.isLoaded() ? value.get() : value.getDefault(); }
    private static double value(ForgeConfigSpec.DoubleValue value) {
        WhipConfigSnapshot snapshot=effective(); Integer index=INDEX.get(value);
        return snapshot != null && index != null ? snapshot.value(index) : globalValue(value);
    }

    public static double leatherWhipDamage() { return value(LEATHER_WHIP); }
    public static double chainWhipDamage() { return value(CHAIN_WHIP); }
    public static double spineWhipDamage() { return value(SPINE_WHIP); }
    public static double witherWhipDamage() { return value(WITHER_WHIP); }
    public static double relayDamage() { return value(RELAY_DAMAGE); }
    static double relay(RelayOption option){return value(option.entry);}
    public static double relaySpeed() { return value(RELAY_SPEED); }
    public static double goldenHeavyWhipDamage() { return value(GOLDEN_HEAVY_WHIP); }
    public static double diamondBladeWhipDamage() { return value(DIAMOND_BLADE_WHIP); }
    public static double emeraldWhipDamage() { return value(EMERALD_WHIP); }
    public static double amethystWhipDamage() { return value(AMETHYST_WHIP); }
    public static double trainerWhipDamage() { return value(TRAINER_WHIP); }
    public static double lightningWhipDamage() { return value(LIGHTNING_WHIP); }
    public static double destructionWhipDamage() { return value(DESTRUCTION_WHIP); }
    public static double windwhispererWhipDamage() { return value(WINDWHISPERER_WHIP); }
    public static double royalSlimeWhipBaseDamage() { return value(ROYAL_SLIME_WHIP_BASE); }
    public static double royalSlimeWhipSpeedDamage() { return value(ROYAL_SLIME_WHIP_SPEED); }
    public static double untamedSeaWhipDamage() { return value(UNTAMED_SEA_WHIP); }
    public static double darkHarvestDamage() { return value(DARK_HARVEST_WHIP); }
    public static double possessionDamage() { return value(POSSESSION_WHIP); }

    public static double leatherWhipAttackSpeed() { return value(LEATHER_WHIP_ATTACK_SPEED); }
    public static double chainWhipAttackSpeed() { return value(CHAIN_WHIP_ATTACK_SPEED); }
    public static double spineWhipAttackSpeed() { return value(SPINE_WHIP_ATTACK_SPEED); }
    public static double witherWhipAttackSpeed() { return value(WITHER_WHIP_ATTACK_SPEED); }
    public static double goldenHeavyWhipAttackSpeed() { return value(GOLDEN_HEAVY_WHIP_ATTACK_SPEED); }
    public static double diamondBladeWhipAttackSpeed() { return value(DIAMOND_BLADE_WHIP_ATTACK_SPEED); }
    public static double emeraldWhipAttackSpeed() { return value(EMERALD_WHIP_ATTACK_SPEED); }
    public static double amethystWhipAttackSpeed() { return value(AMETHYST_WHIP_ATTACK_SPEED); }
    public static double trainerWhipAttackSpeed() { return value(TRAINER_WHIP_ATTACK_SPEED); }
    public static double lightningWhipAttackSpeed() { return value(LIGHTNING_WHIP_ATTACK_SPEED); }
    public static double destructionWhipAttackSpeed() { return value(DESTRUCTION_WHIP_ATTACK_SPEED); }
    public static double windwhispererWhipAttackSpeed() { return value(WINDWHISPERER_WHIP_ATTACK_SPEED); }
    public static double royalSlimeWhipAttackSpeed() { return value(ROYAL_SLIME_WHIP_ATTACK_SPEED); }
    public static double untamedSeaWhipAttackSpeed() { return value(UNTAMED_SEA_WHIP_ATTACK_SPEED); }
    public static double darkHarvestAttackSpeed() { return value(DARK_HARVEST_ATTACK_SPEED); }
    public static double possessionAttackSpeed() { return value(POSSESSION_ATTACK_SPEED); }

    public static double castlevaniaDamage(String id) { return value(CASTLEVANIA_DAMAGE.get(id)); }
    public static double castlevaniaAttackSpeed(String id) { return value(CASTLEVANIA_SPEED.get(id)); }
    public static double castlevaniaUndeadMultiplier(String id) { return value(CASTLEVANIA_UNDEAD_MULTIPLIER.get(id)); }
    public static double sculkAttackSpeed() { return value(SCULK_SPEED); }
    public static double sculkMelee(int tier) { return value(SCULK_MELEE[tier]); }
    public static double sculkSonic(int tier) { return value(SCULK_SONIC[tier]); }

    public static double attackSpeedModifier(double attackSpeed) {
        return attackSpeed - 4.0D;
    }

    public static void save() {
        SPEC.save();
    }

    public static String format(double value) {
        String text = String.format(Locale.ROOT, "%.3f", value);
        int end = text.length();
        while (end > 0 && text.charAt(end - 1) == '0') end--;
        if (end > 0 && text.charAt(end - 1) == '.') end--;
        return text.substring(0, end);
    }

    public static String formatInput(double value) {

        return java.math.BigDecimal.valueOf(value).stripTrailingZeros().toPlainString();
    }

    public static final class NumericEntry {
        private final String id;
        private final String translationKey;
        private final double defaultValue;
        private final double min;
        private final double max;
        private final ForgeConfigSpec.DoubleValue value;

        private NumericEntry(String id, String translationKey, double defaultValue, double min, double max,
                             ForgeConfigSpec.DoubleValue value) {
            this.id = id;
            this.translationKey = translationKey;
            this.defaultValue = defaultValue;
            this.min = min;
            this.max = max;
            this.value = value;
        }

        public String id() { return id; }
        public String translationKey() { return translationKey; }
        public double defaultValue() { return defaultValue; }
        public double min() { return min; }
        public double max() { return max; }
        public double get() { return WhipDamageConfig.value(value); }
        public void set(double newValue) { value.set(newValue); }
        public boolean valid(double newValue) { return (!translationKey.equals("config.better_whips.relay.hits")||newValue==Math.rint(newValue)) && Double.isFinite(newValue) && newValue >= min && newValue <= max; }
    }
}
