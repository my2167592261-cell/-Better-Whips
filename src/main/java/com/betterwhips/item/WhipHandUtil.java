package com.betterwhips.item;

import com.betterwhips.castlevania.CastlevaniaWhipItem;

import com.betterwhips.config.WhipDamageConfig;
import com.betterwhips.registry.ModItems;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.level.Level;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;

public final class WhipHandUtil {
    private static final Map<Class<?>, Boolean> MELEE_INPUT = new ConcurrentHashMap<>();
    private static final Map<Class<?>, Boolean> USE_INPUT = new ConcurrentHashMap<>();
    private static final Map<Player, Long> MAINHAND_LAST_ATTACK_TICK =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<Player, Long> OFFHAND_LAST_ATTACK_TICK =
            Collections.synchronizedMap(new WeakHashMap<>());

    private static final Map<Player, Long> CLIENT_MAINHAND_LAST_ATTACK_TICK =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<Player, Long> CLIENT_OFFHAND_LAST_ATTACK_TICK =
            Collections.synchronizedMap(new WeakHashMap<>());

    private static Map<Player, Long> cooldowns(Player player, InteractionHand hand) {
        if (player.level().isClientSide) return hand == InteractionHand.MAIN_HAND
                ? CLIENT_MAINHAND_LAST_ATTACK_TICK : CLIENT_OFFHAND_LAST_ATTACK_TICK;
        return hand == InteractionHand.MAIN_HAND ? MAINHAND_LAST_ATTACK_TICK : OFFHAND_LAST_ATTACK_TICK;
    }

    private WhipHandUtil() {
    }

    public static boolean isWhip(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return false;
        }
        Item item = stack.getItem();
        return item instanceof CastlevaniaWhipItem
                || item instanceof com.betterwhips.relay.RelayItem
                || item instanceof com.betterwhips.terraria.TerrariaWhipItem
                || item == ModItems.LEATHER_WHIP.get()
                || item == ModItems.LIGHTNING_WHIP.get()
                || item == ModItems.CHAIN_WHIP.get()
                || item == ModItems.SPINE_WHIP.get()
                || item == ModItems.SCULK_WHIP.get()
                || item == ModItems.WITHER_WHIP.get()
                || item == ModItems.GOLDEN_HEAVY_WHIP.get()
                || item == ModItems.DIAMOND_BLADE_WHIP.get()
                || item == ModItems.EMERALD_WHIP.get()
                || item == ModItems.AMETHYST_WHIP.get()
                || item == ModItems.TRAINER_WHIP.get()
                || item == ModItems.UNTAMED_SEA_WHIP.get()
                || item == ModItems.DESTRUCTION_WHIP.get()
                || item == ModItems.WINDWHISPERER_WHIP.get();
    }

    public static boolean hasWhipInBothHands(Player player) {
        return player != null
                && isWhip(player.getMainHandItem())
                && isWhip(player.getOffhandItem());
    }

    public static InteractionHand usableHand(Player player, Item whip) {
        if (whip instanceof com.betterwhips.relay.RelayItem) return com.betterwhips.relay.RelayItem.held(player) ? InteractionHand.MAIN_HAND : null;
        if (com.betterwhips.relay.RelayItem.held(player)) return null;
        if (player == null || whip == null || whip == ModItems.ROYAL_SLIME_WHIP.get() || hasWhipInBothHands(player)) {
            return null;
        }
        if (player.getMainHandItem().is(whip)) {
            if (!WhipDamageConfig.allowMixedUse() && !player.getOffhandItem().isEmpty()) {
                return null;
            }
            return InteractionHand.MAIN_HAND;
        }
        if (player.getOffhandItem().is(whip)) {
            if (!WhipDamageConfig.allowOffhandWhips()) {
                return null;
            }
            if (!WhipDamageConfig.allowMixedUse() && !player.getMainHandItem().isEmpty()) {
                return null;
            }
            return InteractionHand.OFF_HAND;
        }
        return null;
    }

    public static boolean reservesMainHandMelee(ItemStack stack) {
        if (stack == null || stack.isEmpty() || isWhip(stack)) {
            return false;
        }
        boolean attributeMelee = !stack.getAttributeModifiers(EquipmentSlot.MAINHAND).get(Attributes.ATTACK_DAMAGE).isEmpty()
                || !stack.getAttributeModifiers(EquipmentSlot.MAINHAND).get(Attributes.ATTACK_SPEED).isEmpty();
        if (attributeMelee) {
            return true;
        }
        Item item = stack.getItem();
        return MELEE_INPUT.computeIfAbsent(item.getClass(), type ->
                overrides(type, "hurtEnemy", ItemStack.class, LivingEntity.class, LivingEntity.class));
    }

    public static boolean reservesRightClick(Player player, ItemStack stack) {
        if (stack == null || stack.isEmpty() || isWhip(stack)) {
            return false;
        }
        Item item = stack.getItem();
        boolean classUsesRight = USE_INPUT.computeIfAbsent(item.getClass(), type ->
                overrides(type, "use", Level.class, Player.class, InteractionHand.class)
                        || overrides(type, "getUseAnimation", ItemStack.class)
                        || overrides(type, "getUseDuration", ItemStack.class));
        if (classUsesRight) {
            return true;
        }
        try {
            if (item.getUseAnimation(stack) != UseAnim.NONE) {
                return true;
            }
            return player != null && item.getUseDuration(stack) > 0;
        } catch (RuntimeException ignored) {
            return true;
        }
    }

    public static boolean attackReady(Player player, InteractionHand hand) {
        if (player == null || hand == null) {
            return false;
        }
        ItemStack stack = player.getItemInHand(hand);
        if (!isWhip(stack) || usableHand(player, stack.getItem()) != hand) {
            return false;
        }
        int period = attackPeriodTicks(player, stack.getItem(), 1);
        long now = player.level().getGameTime();
        Map<Player, Long> cooldowns = cooldowns(player, hand);
        synchronized (cooldowns) {
            Long last = cooldowns.get(player);
            return last == null || now - last >= period;
        }
    }

    public static void consumeAttackCooldown(Player player, InteractionHand hand, int periodTicks) {
        if (player == null || hand == null) {
            return;
        }
        if (hand == InteractionHand.MAIN_HAND) {
            player.resetAttackStrengthTicker();
        }
        recordUse(player, hand);
        Map<Player, Long> cooldowns = cooldowns(player, hand);
        synchronized (cooldowns) {
            cooldowns.put(player, player.level().getGameTime());
        }
    }

    public static void resetAttackStrengthTicker(Player player, InteractionHand hand) {
        if (player != null && hand != null) {
            if (hand == InteractionHand.MAIN_HAND) player.resetAttackStrengthTicker();
            recordUse(player, hand);
        }
    }

    public static void recordUse(Player player, InteractionHand hand) {
        if (!player.level().isClientSide && isWhip(player.getItemInHand(hand))) {
            player.awardStat(net.minecraft.stats.Stats.ITEM_USED.get(player.getItemInHand(hand).getItem()));
        }
    }

    public static int attackPeriodTicks(Player player, Item whip, int minimumTicks) {
        int minimum = Math.max(1, minimumTicks);
        if (player == null || whip == null) {
            return minimum;
        }
        InteractionHand hand = usableHand(player, whip);
        if (hand == null) {
            return minimum;
        }
        double speed = effectiveAttackSpeed(player, player.getItemInHand(hand));
        return attackPeriodForSpeed(speed,minimum);
    }

    public static int attackPeriodForSpeed(double speed,int minimumTicks) {
        int minimum=Math.max(1,minimumTicks);
        if (!Double.isFinite(speed) || speed <= 1.0E-6D) return minimum;
        return Math.max(minimum, (int)Math.ceil(20.0D / speed));
    }

    public static ItemStack stack(Player player, InteractionHand hand) {
        return player == null || hand == null ? ItemStack.EMPTY : player.getItemInHand(hand);
    }

    public static ItemStack stackFor(Player player, Item whip) {
        return stack(player, usableHand(player, whip));
    }

    public static HumanoidArm arm(Player player, InteractionHand hand) {
        if (player == null || hand == null) {
            return HumanoidArm.RIGHT;
        }
        return hand == InteractionHand.MAIN_HAND
                ? player.getMainArm()
                : player.getMainArm().getOpposite();
    }

    private static double effectiveAttackSpeed(Player player, ItemStack whipStack) {
        AttributeInstance instance = player.getAttribute(Attributes.ATTACK_SPEED);
        if (instance == null || whipStack == null || whipStack.isEmpty()) {
            return 4.0D;
        }

        Set<java.util.UUID> mainHandIds = new HashSet<>();
        for (AttributeModifier modifier : player.getMainHandItem().getAttributeModifiers(EquipmentSlot.MAINHAND).get(Attributes.ATTACK_SPEED)) {
            mainHandIds.add(modifier.getId());
        }

        Map<java.util.UUID, AttributeModifier> modifiers = new LinkedHashMap<>();
        for (AttributeModifier modifier : instance.getModifiers()) {
            if (!mainHandIds.contains(modifier.getId())) {
                modifiers.put(modifier.getId(), modifier);
            }
        }
        for (AttributeModifier modifier : whipStack.getAttributeModifiers(EquipmentSlot.MAINHAND).get(Attributes.ATTACK_SPEED)) {
            modifiers.put(modifier.getId(), modifier);
        }

        return calculateAttributeValue(instance.getBaseValue(), new ArrayList<>(modifiers.values()));
    }

    public static double externalCombatAttribute(Player player, ItemStack stack,
            net.minecraft.world.entity.ai.attributes.Attribute attribute, double customBase, double vanillaBase) {
        AttributeInstance instance = player.getAttribute(attribute);
        if (instance == null || stack.isEmpty()) return customBase;
        Set<java.util.UUID> mainHandIds = new HashSet<>();
        for (AttributeModifier modifier : player.getMainHandItem().getAttributeModifiers(EquipmentSlot.MAINHAND).get(attribute)) {
            mainHandIds.add(modifier.getId());
        }
        Map<java.util.UUID, AttributeModifier> modifiers = new LinkedHashMap<>();
        for (AttributeModifier modifier : instance.getModifiers()) {
            if (!mainHandIds.contains(modifier.getId())) modifiers.put(modifier.getId(), modifier);
        }
        Map<java.util.UUID, AttributeModifier> intrinsic = new LinkedHashMap<>();
        for (AttributeModifier modifier : stack.getItem().getDefaultAttributeModifiers(EquipmentSlot.MAINHAND).get(attribute)) {
            intrinsic.put(modifier.getId(), modifier);
        }
        for (AttributeModifier modifier : stack.getAttributeModifiers(EquipmentSlot.MAINHAND).get(attribute)) {
            AttributeModifier original = intrinsic.get(modifier.getId());
            double amount = modifier.getAmount();
            if (original != null && original.getOperation() == modifier.getOperation()) {
                if (modifier.getOperation() == AttributeModifier.Operation.MULTIPLY_TOTAL) {
                    double divisor = 1.0D + original.getAmount();
                    if (Math.abs(divisor) > 1.0E-8D) amount = (1.0D + amount) / divisor - 1.0D;
                } else amount -= original.getAmount();
            }
            if (amount != 0.0D) modifiers.put(modifier.getId(), new AttributeModifier(modifier.getId(),
                    modifier.getName(), amount, modifier.getOperation()));
        }
        double result = calculateAttributeValue(customBase + instance.getBaseValue() - vanillaBase,
                new ArrayList<>(modifiers.values()));
        return Double.isFinite(result) ? Math.max(0.0D, result) : customBase;
    }

    private static double calculateAttributeValue(double baseValue, List<AttributeModifier> modifiers) {
        double value = baseValue;
        for (AttributeModifier modifier : modifiers) {
            if (modifier.getOperation() == AttributeModifier.Operation.ADDITION) {
                value += modifier.getAmount();
            }
        }
        double afterAddition = value;
        for (AttributeModifier modifier : modifiers) {
            if (modifier.getOperation() == AttributeModifier.Operation.MULTIPLY_BASE) {
                value += afterAddition * modifier.getAmount();
            }
        }
        for (AttributeModifier modifier : modifiers) {
            if (modifier.getOperation() == AttributeModifier.Operation.MULTIPLY_TOTAL) {
                value *= 1.0D + modifier.getAmount();
            }
        }
        return value;
    }

    private static boolean overrides(Class<?> type, String methodName, Class<?>... parameterTypes) {
        String runtimeName = switch (methodName) {
            case "hurtEnemy" -> "m_7579_";
            case "use" -> "m_7203_";
            case "getUseAnimation" -> "m_6164_";
            case "getUseDuration" -> "m_8105_";
            default -> methodName;
        };
        for (String name : new String[] { methodName, runtimeName }) {
            try {
                Method method = type.getMethod(name, parameterTypes);
                return method.getDeclaringClass() != Item.class;
            } catch (NoSuchMethodException ignored) {
            }
        }
        return false;
    }
}
