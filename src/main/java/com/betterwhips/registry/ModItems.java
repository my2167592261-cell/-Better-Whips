package com.betterwhips.registry;

import com.betterwhips.castlevania.CastlevaniaWhipItem;
import com.betterwhips.castlevania.CastlevaniaWhipKind;

import com.betterwhips.item.AmethystWhipItem;
import com.betterwhips.item.ChainWhipItem;
import com.betterwhips.item.SpineWhipItem;
import com.betterwhips.item.WitherWhipItem;
import com.betterwhips.item.DestructionWhipItem;
import com.betterwhips.item.DiamondBladeWhipItem;
import com.betterwhips.item.EmeraldWhipItem;
import com.betterwhips.item.GoldenHeavyWhipItem;
import com.betterwhips.item.LeatherWhipItem;
import com.betterwhips.item.LightningWhipItem;
import com.betterwhips.item.RoyalSlimeWhipItem;
import com.betterwhips.item.SeaRippleWhipItem;
import com.betterwhips.item.TrainerWhipItem;
import com.betterwhips.item.WindwhispererWhipItem;
import com.betterwhips.terraria.TerrariaWhipItem;
import com.betterwhips.terraria.TerrariaWhipMotion;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import net.minecraftforge.registries.RegistryObject;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;

public final class ModItems {
    public static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, "better_whips");
    public static final RegistryObject<RoyalSlimeWhipItem> ROYAL_SLIME_WHIP = ITEMS.register("royal_slime_whip", () -> new RoyalSlimeWhipItem(new Item.Properties().stacksTo(1).fireResistant()));
    public static final RegistryObject<LeatherWhipItem> LEATHER_WHIP = ITEMS.register("leather_whip", () -> new LeatherWhipItem(new Item.Properties().stacksTo(1).durability(120)));
    public static final RegistryObject<LightningWhipItem> LIGHTNING_WHIP = ITEMS.register("lightning_whip", () -> new LightningWhipItem(new Item.Properties().stacksTo(1).rarity(Rarity.RARE).durability(1562)));
    public static final RegistryObject<ChainWhipItem> CHAIN_WHIP = ITEMS.register("chain_whip", () -> new ChainWhipItem(new Item.Properties().stacksTo(1).durability(264)));
    public static final RegistryObject<SpineWhipItem> SPINE_WHIP = ITEMS.register("spine_whip", () -> new SpineWhipItem(new Item.Properties().stacksTo(1).durability(250)));
    public static final RegistryObject<Item> DEEP_DARK_SOUL = ITEMS.register("deep_dark_soul", () -> new com.betterwhips.item.DeepDarkSoulItem(new Item.Properties().rarity(Rarity.EPIC)));
    public static final RegistryObject<com.betterwhips.sculk.SculkWhipItem> SCULK_WHIP = ITEMS.register("sculk_whip", () -> new com.betterwhips.sculk.SculkWhipItem(new Item.Properties().stacksTo(1).rarity(Rarity.EPIC)));
    public static final RegistryObject<WitherWhipItem> WITHER_WHIP = ITEMS.register("wither_whip", () -> new WitherWhipItem(new Item.Properties().stacksTo(1).rarity(Rarity.EPIC)));
    public static final RegistryObject<GoldenHeavyWhipItem> GOLDEN_HEAVY_WHIP = ITEMS.register("golden_heavy_whip", () -> new GoldenHeavyWhipItem(new Item.Properties().stacksTo(1).rarity(Rarity.UNCOMMON).durability(500)));
    public static final RegistryObject<com.betterwhips.relay.RelayItem> CRIMSON_RELAY = ITEMS.register("crimson_relay", com.betterwhips.relay.RelayItem::new);
    public static final RegistryObject<DiamondBladeWhipItem> DIAMOND_BLADE_WHIP = ITEMS.register("diamond_blade_whip", () -> new DiamondBladeWhipItem(new Item.Properties().stacksTo(1).rarity(Rarity.UNCOMMON).durability(1562)));
    public static final RegistryObject<EmeraldWhipItem> EMERALD_WHIP = ITEMS.register("emerald_whip", () -> new EmeraldWhipItem(new Item.Properties().stacksTo(1).rarity(Rarity.UNCOMMON).durability(1562)));
    public static final RegistryObject<AmethystWhipItem> AMETHYST_WHIP = ITEMS.register("amethyst_whip", () -> new AmethystWhipItem(new Item.Properties().stacksTo(1).rarity(Rarity.UNCOMMON).durability(1562)));
    public static final RegistryObject<TrainerWhipItem> TRAINER_WHIP = ITEMS.register("trainer_whip", () -> new TrainerWhipItem(new Item.Properties().stacksTo(1).durability(264)));
    public static final RegistryObject<SeaRippleWhipItem> UNTAMED_SEA_WHIP = ITEMS.register("untamed_sea_whip", () -> new SeaRippleWhipItem(new Item.Properties().stacksTo(1).rarity(Rarity.RARE).durability(1562)));
    public static final RegistryObject<DestructionWhipItem> DESTRUCTION_WHIP = ITEMS.register("destruction_whip", () -> new DestructionWhipItem(new Item.Properties().stacksTo(1).rarity(Rarity.EPIC).durability(2032).fireResistant()));
    public static final RegistryObject<WindwhispererWhipItem> WINDWHISPERER_WHIP = ITEMS.register("windwhisperer_whip", () -> new WindwhispererWhipItem(new Item.Properties().stacksTo(1).durability(64)));

    public static final RegistryObject<TerrariaWhipItem> DARK_HARVEST = ITEMS.register("dark_harvest", () -> new TerrariaWhipItem(new Item.Properties().stacksTo(1).rarity(Rarity.EPIC), TerrariaWhipMotion.Kind.DARK_HARVEST));
    public static final RegistryObject<TerrariaWhipItem> POSSESSION = ITEMS.register("possession", () -> new TerrariaWhipItem(new Item.Properties().stacksTo(1).rarity(Rarity.EPIC), TerrariaWhipMotion.Kind.POSSESSION));

    public static final RegistryObject<CastlevaniaWhipItem> CASTLEVANIA_LEATHER = ITEMS.register(CastlevaniaWhipKind.LEATHER.id, () -> new CastlevaniaWhipItem(new Item.Properties().stacksTo(1), CastlevaniaWhipKind.LEATHER));
    public static final RegistryObject<CastlevaniaWhipItem> CASTLEVANIA_THORN = ITEMS.register(CastlevaniaWhipKind.THORN.id, () -> new CastlevaniaWhipItem(new Item.Properties().stacksTo(1), CastlevaniaWhipKind.THORN));
    public static final RegistryObject<CastlevaniaWhipItem> CASTLEVANIA_CHAIN = ITEMS.register(CastlevaniaWhipKind.CHAIN.id, () -> new CastlevaniaWhipItem(new Item.Properties().stacksTo(1), CastlevaniaWhipKind.CHAIN));
    public static final RegistryObject<CastlevaniaWhipItem> CASTLEVANIA_MORNING_STAR = ITEMS.register(CastlevaniaWhipKind.MORNING_STAR.id, () -> new CastlevaniaWhipItem(new Item.Properties().stacksTo(1).rarity(Rarity.RARE), CastlevaniaWhipKind.MORNING_STAR));
    public static final RegistryObject<CastlevaniaWhipItem> CASTLEVANIA_FLAME = ITEMS.register(CastlevaniaWhipKind.FLAME.id, () -> new CastlevaniaWhipItem(new Item.Properties().stacksTo(1).rarity(Rarity.EPIC), CastlevaniaWhipKind.FLAME));

    public static final RegistryObject<Item> WHIPMASTER_SPAWN_EGG = ITEMS.register("whipmaster_spawn_egg", () -> new com.betterwhips.village.WhipmasterSpawnEgg(new Item.Properties()));

    private ModItems() {
    }
}
