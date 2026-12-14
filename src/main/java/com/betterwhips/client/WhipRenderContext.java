package com.betterwhips.client;

import net.minecraft.client.Minecraft;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import java.util.ArrayDeque;

public final class WhipRenderContext {
    private WhipRenderContext() {}
    private record Holder(LivingEntity entity, HumanoidArm arm, boolean firstPerson) {}
    private record ItemCall(LivingEntity entity, ItemStack stack, ItemDisplayContext display) {}
    private static final ThreadLocal<ArrayDeque<Holder>> HOLDERS = new ThreadLocal<>();
    private static final ThreadLocal<ArrayDeque<ItemCall>> ITEMS = new ThreadLocal<>();
    private static final ThreadLocal<ArrayDeque<Boolean>> HAND_PASSES = new ThreadLocal<>();
    public interface Scope extends AutoCloseable { @Override void close(); }
    private static final Scope NONE = () -> {};

    private static boolean held(ItemDisplayContext display) {
        return display.firstPerson() || display == ItemDisplayContext.THIRD_PERSON_LEFT_HAND
                || display == ItemDisplayContext.THIRD_PERSON_RIGHT_HAND;
    }
    private static HumanoidArm arm(ItemDisplayContext display) {
        return display == ItemDisplayContext.FIRST_PERSON_LEFT_HAND || display == ItemDisplayContext.THIRD_PERSON_LEFT_HAND
                ? HumanoidArm.LEFT : HumanoidArm.RIGHT;
    }
    private static boolean matches(LivingEntity entity, HumanoidArm arm, ItemStack rendered) {
        if (entity == null || rendered.isEmpty()) return false;
        ItemStack actual = entity.getItemInHand(arm == entity.getMainArm() ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND);
        return actual == rendered || ItemStack.isSameItemSameTags(actual, rendered);
    }
    private static <T> T peek(ThreadLocal<ArrayDeque<T>> local) {
        var queue = local.get(); return queue == null ? null : queue.peek();
    }
    private static <T> Scope enter(ThreadLocal<ArrayDeque<T>> local, T value) {
        var queue = local.get();
        if (queue == null) { queue = new ArrayDeque<>(); local.set(queue); }
        queue.push(value);
        return () -> {
            var current = local.get();
            if (current != null) { current.pop(); if (current.isEmpty()) local.remove(); }
        };
    }

    public static Scope itemCall(LivingEntity entity, ItemStack stack, ItemDisplayContext display) {
        return enter(ITEMS, new ItemCall(entity, stack, display));
    }

    public static Scope hand(LivingEntity entity, HumanoidArm arm, boolean firstPerson) {
        return activate(new Holder(entity, arm, firstPerson));
    }

    public static Scope handPass() { return enter(HAND_PASSES, Boolean.TRUE); }

    private static boolean localCamera(LivingEntity entity) {
        Minecraft mc = Minecraft.getInstance();
        return entity != null && entity == mc.player && mc.level != null
                && mc.options.getCameraType().isFirstPerson()
                && mc.gameRenderer.getMainCamera().getEntity() == mc.player;
    }
    private static boolean sameCall(ItemCall call, ItemStack stack, ItemDisplayContext display) {
        return call != null && call.display == display && (call.stack == stack || ItemStack.isSameItemSameTags(call.stack, stack));
    }
    static Player currentPlayer(){Holder h=peek(HOLDERS);return h!=null&&h.entity instanceof Player p?p:null;}
    static ItemDisplayContext effectiveDisplay(ItemStack stack, ItemDisplayContext display) {
        if(display.firstPerson()&&ShaderCompat.isIrisShadowPass())return arm(display)==HumanoidArm.LEFT
                ?ItemDisplayContext.THIRD_PERSON_LEFT_HAND:ItemDisplayContext.THIRD_PERSON_RIGHT_HAND;
        if (!held(display) || display.firstPerson() || peek(HAND_PASSES) == null
                || WhipWorldRenderSpace.currentHolder() != null || WhipShadowPass.currentHolder() != null) return display;
        Minecraft mc = Minecraft.getInstance();
        ItemCall call = peek(ITEMS);
        Holder outer = peek(HOLDERS);
        if (sameCall(call, stack, display) && call.entity != null && call.entity != mc.player) return display;
        if (outer != null && outer.entity != null && outer.entity != mc.player) return display;
        if (!localCamera(mc.player) || !matches(mc.player, arm(display), stack)) return display;
        return arm(display) == HumanoidArm.LEFT ? ItemDisplayContext.FIRST_PERSON_LEFT_HAND : ItemDisplayContext.FIRST_PERSON_RIGHT_HAND;
    }

    public static Scope forItem(ItemStack stack, ItemDisplayContext originalDisplay, ItemDisplayContext display) {
        Holder outer = peek(HOLDERS);
        if (!held(display)) return outer == null ? NONE : activate(new Holder(null, HumanoidArm.RIGHT, false));
        HumanoidArm arm = arm(display);
        boolean firstPerson = display.firstPerson();
        ItemCall call = peek(ITEMS);
        LivingEntity holder = null;
        if (sameCall(call, stack, originalDisplay) && call.entity != null) {

            if (matches(call.entity, arm, stack)) holder = call.entity;
        } else if (outer != null && outer.arm == arm && outer.firstPerson == firstPerson && matches(outer.entity, arm, stack)) {
            holder = outer.entity;
        } else if (firstPerson) {
            Minecraft mc = Minecraft.getInstance();
            if (localCamera(mc.player) && matches(mc.player, arm, stack)) holder = mc.player;
        } else {

            LivingEntity entity = WhipWorldRenderSpace.currentHolder();
            if (entity == null) entity = WhipShadowPass.currentHolder();
            if (matches(entity, arm, stack)) holder = entity;
        }
        if (firstPerson && !localCamera(holder)) holder = null;
        if (outer != null && outer.entity == holder && outer.arm == arm && outer.firstPerson == firstPerson) return NONE;
        if (holder == null && outer == null) return NONE;
        return activate(new Holder(holder, arm, firstPerson));
    }
    private static Scope activate(Holder context) {
        Scope scope = enter(HOLDERS, context);
        LivingEntity holder = context.entity;
        HumanoidArm arm = context.arm;
        boolean firstPerson = context.firstPerson;
        CastlevaniaWhipClient.pushContext(holder, arm, firstPerson);
        TerrariaWhipClient.pushContext(holder, arm, firstPerson);
        RoyalSlimeWhipPhysics.pushRenderContext(holder, arm, firstPerson);
        LeatherWhipPhysics.pushRenderContext(holder, arm, firstPerson);
        LightningWhipPhysics.pushRenderContext(holder, arm, firstPerson);
        TrainerWhipPhysics.pushRenderContext(holder, arm, firstPerson);
        SeaRippleWhipPhysics.pushRenderContext(holder, arm, firstPerson);
        GoldenHeavyWhipPhysics.pushRenderContext(holder, arm, firstPerson);
        ChainWhipPhysics.pushRenderContext(holder, arm, firstPerson);
        SpineWhipPhysics.pushRenderContext(holder, arm, firstPerson);
        WitherWhipPhysics.pushRenderContext(holder, arm, firstPerson);
        SculkWhipClient.pushContext(holder, arm, firstPerson);
        DiamondBladeWhipPhysics.pushRenderContext(holder, arm, firstPerson);
        EmeraldWhipPhysics.pushRenderContext(holder, arm, firstPerson);
        AmethystWhipPhysics.pushRenderContext(holder, arm, firstPerson);
        DestructionWhipPhysics.pushRenderContext(holder, arm, firstPerson);
        WindwhispererWhipPhysics.pushRenderContext(holder, arm, firstPerson);
        return () -> {
            try { popAll(); } finally { scope.close(); }
        };
    }
    private static void popAll() {
        WindwhispererWhipPhysics.popRenderContext();
        DestructionWhipPhysics.popRenderContext();
        AmethystWhipPhysics.popRenderContext();
        EmeraldWhipPhysics.popRenderContext();
        DiamondBladeWhipPhysics.popRenderContext();
        SculkWhipClient.popContext();
        WitherWhipPhysics.popRenderContext();
        SpineWhipPhysics.popRenderContext();
        ChainWhipPhysics.popRenderContext();
        GoldenHeavyWhipPhysics.popRenderContext();
        SeaRippleWhipPhysics.popRenderContext();
        TrainerWhipPhysics.popRenderContext();
        LightningWhipPhysics.popRenderContext();
        LeatherWhipPhysics.popRenderContext();
        RoyalSlimeWhipPhysics.popRenderContext();
        TerrariaWhipClient.popContext();
        CastlevaniaWhipClient.popContext();
    }
}
