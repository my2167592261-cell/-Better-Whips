package com.betterwhips.client;

import com.betterwhips.BetterWhipsMod;
import com.betterwhips.castlevania.CastlevaniaWhipKind;
import net.minecraft.resources.ResourceLocation;

/** Fixed model resource routing. There is no runtime appearance override. */
final class WhipModelAppearance {
    private static final String MODEL_ROOT = "/assets/better_whips/models/entity/";
    enum Weapon {
        ROYAL_SLIME("royal_slime_whip"), LEATHER("leather_whip"), LIGHTNING("lightning_whip"),
        CHAIN("chain_whip"), GOLDEN_HEAVY("golden_heavy_whip"), DIAMOND_BLADE("diamond_blade_whip"),
        EMERALD("emerald_whip"), AMETHYST("amethyst_whip"), TRAINER("trainer_whip"),
        UNTAMED_SEA("untamed_sea_whip"), DESTRUCTION("destruction_whip"), WINDWHISPERER("windwhisperer_whip"),
        DARK_HARVEST("dark_harvest"), POSSESSION("possession"),
        CASTLEVANIA_LEATHER("castlevania_leather_whip"), CASTLEVANIA_THORN("castlevania_thorn_whip"),
        CASTLEVANIA_CHAIN("castlevania_chain_whip"), CASTLEVANIA_MORNING_STAR("castlevania_morning_star"),
        CASTLEVANIA_FLAME("castlevania_flame_whip");

        final String id;

        Weapon(String id) {
            this.id = id;
        }

    }
    private WhipModelAppearance() {}
    static Weapon weapon(CastlevaniaWhipKind kind) {
        return switch (kind) {
            case LEATHER -> Weapon.CASTLEVANIA_LEATHER;
            case THORN -> Weapon.CASTLEVANIA_THORN;
            case CHAIN -> Weapon.CASTLEVANIA_CHAIN;
            case MORNING_STAR -> Weapon.CASTLEVANIA_MORNING_STAR;
            case FLAME -> Weapon.CASTLEVANIA_FLAME;
        };
    }
    static boolean useBlocks(Weapon weapon) {
        return switch (weapon) {
            case AMETHYST, EMERALD, DIAMOND_BLADE, LIGHTNING, CASTLEVANIA_THORN, UNTAMED_SEA, GOLDEN_HEAVY, TRAINER, WINDWHISPERER,
                    CASTLEVANIA_CHAIN, CASTLEVANIA_MORNING_STAR, CASTLEVANIA_FLAME -> true;
            default -> false;
        };
    }
    static boolean mcResource(String path) { return path.startsWith(MODEL_ROOT + "mc/"); }
    static ResourceLocation mcTexture(Weapon weapon) {
        return new ResourceLocation(BetterWhipsMod.MOD_ID, "textures/item/mc/" + weapon.id + ".png");
    }
}
