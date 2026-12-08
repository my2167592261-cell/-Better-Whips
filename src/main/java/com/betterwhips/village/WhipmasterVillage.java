package com.betterwhips.village;

import com.betterwhips.castlevania.CastlevaniaWhipCombat;
import com.betterwhips.registry.ModItems;
import com.betterwhips.registry.ModProfessions;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.MobType;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import com.betterwhips.item.WhipEntityTargeting;
import java.util.Comparator;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.entity.ai.village.poi.PoiTypes;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.VillagerProfession;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import java.util.List;
import java.util.UUID;

public final class WhipmasterVillage {
    private WhipmasterVillage() {}
    private static final String PREFIX = "better_whips.whipmaster.";
    private static final UUID ARMOR_ID = UUID.fromString("bf4aaae8-7f30-46a9-9278-b87bb862c32b");
    private static final int VILLAGE_RADIUS = 48;
    public static boolean isWhipmaster(Villager v) {
        return ModProfessions.WHIPMASTER.isPresent() && v.getVillagerData().getProfession() == ModProfessions.WHIPMASTER.get();
    }
    private static final int[] BASE_PRICES = {1, 3, 10, 64};
    private static Item input(int index) {
        return switch(index) {
            case 0 -> ModItems.LEATHER_WHIP.get();
            case 1 -> ModItems.WINDWHISPERER_WHIP.get();
            case 2 -> ModItems.CHAIN_WHIP.get();
            case 3 -> ModItems.CASTLEVANIA_CHAIN.get();
            case 4 -> ModItems.CASTLEVANIA_MORNING_STAR.get();
            default -> throw new IllegalArgumentException("trade index " + index);
        };
    }
    private static Item output(int index) {
        return switch(index) {
            case 0 -> ModItems.CASTLEVANIA_LEATHER.get();
            case 1 -> ModItems.CASTLEVANIA_THORN.get();
            case 2 -> ModItems.CASTLEVANIA_CHAIN.get();
            case 3 -> ModItems.CASTLEVANIA_MORNING_STAR.get();
            case 4 -> ModItems.CASTLEVANIA_FLAME.get();
            default -> throw new IllegalArgumentException("trade index " + index);
        };
    }
    private static int price(Villager v, int index) {
        CompoundTag data = v.getPersistentData();
        String key = PREFIX + "price." + index;
        if (!data.contains(key)) {
            int rolled = (int)Math.ceil(BASE_PRICES[index] * (0.5 + v.getRandom().nextDouble()));
            // Vanilla merchant's second input has one emerald stack, max 64.
            data.putInt(key, Math.max(1, Math.min(Items.EMERALD.getMaxStackSize(), rolled)));
        }
        return data.getInt(key);
    }
    private static boolean hasCleric(Villager v) {
        if (!(v.level() instanceof ServerLevel level) || !level.isVillage(v.blockPosition())) return false;
        return !level.getEntitiesOfClass(Villager.class, v.getBoundingBox().inflate(VILLAGE_RADIUS),
                other -> other.isAlive() && !other.isBaby()
                        && other.distanceToSqr(v) <= VILLAGE_RADIUS * VILLAGE_RADIUS
                        && level.isVillage(other.blockPosition())
                        && other.getVillagerData().getProfession() == VillagerProfession.CLERIC).isEmpty();
    }
    private static void syncOffers(Villager v) {
        if (v.isTrading()) return; // never replace the list beneath an open merchant menu
        CompoundTag data = v.getPersistentData();
        boolean cleric = hasCleric(v);
        boolean migrate = !data.getBoolean(PREFIX + "flameOffersV2");
        MerchantOffers previous = v.getOffers();
        if (!migrate && previous.size() == (cleric ? 5 : 3)
                && previous.stream().anyMatch(o -> o.getResult().is(output(3))) == cleric
                && previous.stream().anyMatch(o -> o.getResult().is(output(4))) == cleric) return;
        MerchantOffers next = new MerchantOffers();
        for (int i = 0; i < 5; i++) {
            int idx = i;
            String saved = PREFIX + (i == 4 ? "flameOffer" : "morningOffer");
            MerchantOffer old = previous.stream().filter(o -> o.getResult().is(output(idx))).findFirst().orElse(null);
            CompoundTag tag = old != null ? old.createTag() : i >= 3 && data.contains(saved) ? data.getCompound(saved).copy() : null;
            ItemStack cost = i == 4 ? new ItemStack(Items.NETHER_STAR) : new ItemStack(Items.EMERALD, price(v, i));
            if (tag == null) tag = new MerchantOffer(new ItemStack(input(i)), cost,
                    new ItemStack(output(i)), 12, 0, 0.0F).createTag();
            tag.put("buyB", cost.save(new CompoundTag()));
            // Fixed trade cost: one whip and one star.
            if (i == 4) {
                tag.put("buy", new ItemStack(input(i)).save(new CompoundTag()));
                tag.putInt("specialPrice", 0);
                tag.putInt("demand", 0);
                tag.putFloat("priceMultiplier", 0.0F);
            }
            if (i >= 3 && !cleric) data.put(saved, tag);
            else { next.add(new MerchantOffer(tag)); if (i >= 3) data.remove(saved); }
        }
        v.setOffers(next);
        data.putBoolean(PREFIX + "pricedOffersV1", true);
        data.putBoolean(PREFIX + "flameOffersV2", true);
    }

    static void initialize(Villager v) {
        if (!v.getPersistentData().getBoolean(PREFIX + "initialized")) {
            v.setVillagerData(v.getVillagerData().setLevel(5));
            v.setVillagerXp(250); // prevents vanilla ResetProfession without a workstation
            v.setOffers(new MerchantOffers());
            v.getPersistentData().putBoolean(PREFIX + "initialized", true);
            v.getPersistentData().putLong(PREFIX + "restock", v.level().getDayTime() / 24000L);
        }
        syncOffers(v);
        AttributeInstance armor = v.getAttribute(Attributes.ARMOR);
        if (armor != null && armor.getModifier(ARMOR_ID) == null) {
            armor.addPermanentModifier(new AttributeModifier(ARMOR_ID, "Whipmaster protection", 7.0,
                    AttributeModifier.Operation.ADDITION));
        }
    }
    public static void onJoin(EntityJoinLevelEvent e) {
        if (!e.getLevel().isClientSide() && e.getEntity() instanceof Villager v && isWhipmaster(v)) initialize(v);
    }
    public static void onLevelTick(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.level instanceof ServerLevel level)
                || level.getGameTime() % 200L != 0) return;
        for (ServerPlayer player : level.players()) {
            if (player.isSpectator()) continue;
            List<Villager> nearby = level.getEntitiesOfClass(Villager.class, player.getBoundingBox().inflate(80),
                    v -> v.isAlive() && !v.isBaby());
            for (Villager anchor : nearby) {
                if (anchor.getVillagerData().getProfession() != VillagerProfession.SHEPHERD) continue;
                if (recruit(level, anchor)) break;
            }
        }
    }
    private static boolean recruit(ServerLevel level, Villager anchor) {
        if (!level.isVillage(anchor.blockPosition())) return false;
        List<Villager> local = level.getEntitiesOfClass(Villager.class, anchor.getBoundingBox().inflate(VILLAGE_RADIUS),
                v -> v.isAlive() && !v.isBaby());
        if (local.stream().anyMatch(WhipmasterVillage::isWhipmaster)
                || local.stream().noneMatch(v -> v.getVillagerData().getProfession() == VillagerProfession.SHEPHERD)
                || local.stream().noneMatch(v -> v.getVillagerData().getProfession() == VillagerProfession.LEATHERWORKER)) return false;
        PoiManager manager = level.getPoiManager();
        List<BlockPos> beds = manager.findAllClosestFirstWithType(p -> p.is(PoiTypes.HOME),
                p -> level.hasChunkAt(p) && level.isVillage(p), anchor.blockPosition(), VILLAGE_RADIUS,
                PoiManager.Occupancy.HAS_SPACE).map(pair -> pair.getSecond()).limit(32).toList();
        for (BlockPos bed : beds) {
            if (!(level.getBlockState(bed).getBlock() instanceof BedBlock)
                    || level.getBlockState(bed).getValue(BedBlock.OCCUPIED)) continue;
            if (local.stream().noneMatch(v -> v.getVillagerData().getProfession() == VillagerProfession.SHEPHERD && v.blockPosition().closerThan(bed, VILLAGE_RADIUS))
                    || local.stream().noneMatch(v -> v.getVillagerData().getProfession() == VillagerProfession.LEATHERWORKER && v.blockPosition().closerThan(bed, VILLAGE_RADIUS))) continue;
            Villager v = EntityType.VILLAGER.create(level);
            if (v == null) return false;
            BlockPos spawn = null;
            for (BlockPos p : List.of(bed.north(), bed.south(), bed.east(), bed.west())) {
                if (!level.hasChunkAt(p) || !level.getBlockState(p.below()).isFaceSturdy(level, p.below(), net.minecraft.core.Direction.UP)) continue;
                v.moveTo(p.getX()+0.5, p.getY(), p.getZ()+0.5, 0, 0);
                if (level.noCollision(v) && level.getEntities(v, v.getBoundingBox()).isEmpty()
                        && level.getBlockState(p).getFluidState().isEmpty()) { spawn = p; break; }
            }
            if (spawn == null) continue;
            if (manager.take(p -> p.is(PoiTypes.HOME), (p, pos) -> pos.equals(bed), bed, 1).isEmpty()) continue;
            v.setVillagerData(v.getVillagerData().setType(anchor.getVillagerData().getType()).setProfession(ModProfessions.WHIPMASTER.get()));
            v.getBrain().setMemory(MemoryModuleType.HOME, GlobalPos.of(level.dimension(), bed));
            initialize(v);
            v.refreshBrain(level);
            if (level.addFreshEntity(v)) return true;
            manager.release(bed);
        }
        return false;
    }
    public static void onLivingTick(LivingEvent.LivingTickEvent event) {
        if (!(event.getEntity() instanceof Villager v) || !(v.level() instanceof ServerLevel level)) return;
        if (!isWhipmaster(v)) {
            AttributeInstance armor = v.getAttribute(Attributes.ARMOR);
            if (armor != null && armor.getModifier(ARMOR_ID) != null) armor.removeModifier(ARMOR_ID);
            CastlevaniaWhipCombat.stopNpc(v);
            return;
        }
        if (v.isBaby() || !v.isAlive()) return;
        var data = v.getPersistentData();
        if (!data.getBoolean(PREFIX + "initialized")) initialize(v);
        long now = level.getGameTime();
        if (v.tickCount % 40 == 0 && !v.isTrading()) {
            syncOffers(v);
            long day = level.getDayTime() / 24000L;
            if (!data.contains(PREFIX + "restock") || day > data.getLong(PREFIX + "restock")) {
                for (MerchantOffer offer : v.getOffers()) offer.resetUses();
                if (data.contains(PREFIX + "morningOffer")) data.getCompound(PREFIX + "morningOffer").putInt("uses", 0);
                if (data.contains(PREFIX + "flameOffer")) data.getCompound(PREFIX + "flameOffer").putInt("uses", 0);
                data.putLong(PREFIX + "restock", day);
            }
        }
        // Clear obsolete delayed-hit state without replaying it.
        data.remove(PREFIX+"target");data.remove(PREFIX+"hit");data.remove(PREFIX+"next");data.remove(PREFIX+"drawUntil");
        // Once the swing starts, changing targets, LOS, panic, or a trade cannot cancel it.
        if(CastlevaniaWhipCombat.npcActive(v)) {
            CastlevaniaWhipCombat.maintainNpcAttack(v);
            return;
        }
        if (v.isSleeping() || v.isTrading()) {
            stow(v);return;
        }
        LivingEntity retaliation = retaliationTarget(v);
        if(!v.getMainHandItem().is(ModItems.CASTLEVANIA_LEATHER.get()) && retaliation == null && v.tickCount%5!=0)return;
        // Scan farther for undead, but keep normal hostile avoidance local.
        List<LivingEntity> threats = level.getEntitiesOfClass(LivingEntity.class, v.getBoundingBox().inflate(16.0),
                t -> valid(v, t) && v.distanceToSqr(t) <= (isUndead(t) ? 256.0 : 36.0));
        LivingEntity nearest = threats.stream().min(Comparator.comparingDouble(v::distanceToSqr)).orElse(null);
        LivingEntity target = retaliation != null ? retaliation : nearest;
        // A closer hostile inside the safety radius takes precedence over a distant attacker.
        if (nearest != null && v.distanceToSqr(nearest) <= 16.0
                && (target == null || v.distanceToSqr(nearest) < v.distanceToSqr(target))) target = nearest;
        if(CastlevaniaWhipCombat.npcRetreating(v)) {
            CastlevaniaWhipCombat.planNpcMovement(v, nearest != null && (target == null || v.distanceToSqr(nearest) < v.distanceToSqr(target)) ? nearest : target, false);
            return;
        }
        if(target==null){stow(v);return;}
        if(!v.getMainHandItem().is(ModItems.CASTLEVANIA_LEATHER.get())) {
            v.setItemSlot(EquipmentSlot.MAINHAND,new ItemStack(ModItems.CASTLEVANIA_LEATHER.get()));
            v.setDropChance(EquipmentSlot.MAINHAND,0.0F);
        }
        CastlevaniaWhipCombat.holdNpc(v);
        double distance = v.distanceToSqr(target);
        boolean visible = v.hasLineOfSight(target);
        if(distance <= 16.0 && visible) {
            // After fighting undead, try to regain the four-block buffer first.
            // If pinned for a full second, defend rather than remain helpless.
            if (isUndead(target) && CastlevaniaWhipCombat.npcNeedsSpace(v)) {
                CastlevaniaWhipCombat.planNpcMovement(v, target, false);
            } else CastlevaniaWhipCombat.startNpc(v,target);
        } else if(isUndead(target) && (nearest == null || isUndead(nearest))) {
            v.getBrain().eraseMemory(MemoryModuleType.NEAREST_HOSTILE);
            CastlevaniaWhipCombat.planNpcMovement(v,target,true);
        } else {
            v.getBrain().setMemoryWithExpiry(MemoryModuleType.NEAREST_HOSTILE,target,20L);
            CastlevaniaWhipCombat.planNpcMovement(v,target,false);
        }
    }
    private static boolean isUndead(LivingEntity t) { return t.getMobType() == MobType.UNDEAD; }
    private static LivingEntity retaliationTarget(Villager v) {
        CompoundTag data = v.getPersistentData();
        String key = PREFIX + "attacker";
        if (!(v.level() instanceof ServerLevel level) || !data.hasUUID(key)) return null;
        Entity e = level.getEntity(data.getUUID(key));
        if (level.getGameTime() >= data.getLong(PREFIX + "attackerUntil") || !(e instanceof LivingEntity t)
                || !t.isAlive() || t.isSpectator() || v.distanceToSqr(t) > 24.0 * 24.0) {
            data.remove(key); return null;
        }
        return (LivingEntity)e;
    }
    public static boolean isRetaliationTarget(Villager v, Entity target) {
        LivingEntity attacker = retaliationTarget(v);
        return attacker != null && attacker == WhipEntityTargeting.logicalParent(target);
    }
    public static void onHurt(LivingHurtEvent event) {
        if (event.getEntity() instanceof Villager v && v.level() instanceof ServerLevel level && isWhipmaster(v)
                && event.getAmount() > 0 && event.getSource().getEntity() instanceof LivingEntity attacker
                && attacker != v && attacker.isAlive() && !attacker.isSpectator()) {
            v.getPersistentData().putUUID(PREFIX + "attacker", attacker.getUUID());
            v.getPersistentData().putLong(PREFIX + "attackerUntil", level.getGameTime() + 600L);
            if (v.isSleeping()) v.stopSleeping();
            if (v.getTradingPlayer() instanceof ServerPlayer player) player.closeContainer();
        }
    }
    public static void onInteract(PlayerInteractEvent.EntityInteract event) {
        if (event.getTarget() instanceof Villager v && !v.level().isClientSide() && isWhipmaster(v)) {
            if(CastlevaniaWhipCombat.npcActive(v)) {event.setCanceled(true);return;}
            syncOffers(v);
        }
    }
    private static void stow(Villager v) {
        CastlevaniaWhipCombat.stopNpc(v);
        if(v.getMainHandItem().is(ModItems.CASTLEVANIA_LEATHER.get()))v.setItemSlot(EquipmentSlot.MAINHAND,ItemStack.EMPTY);
    }

    private static boolean valid(Villager v, LivingEntity target) {
        return target != v && WhipEntityTargeting.isHostileType(target) && target.isAlive() && !target.isSpectator()
                && !target.isAlliedTo(v) && !v.isAlliedTo(target) && v.hasLineOfSight(target);
    }
}
