package com.betterwhips.item;

import com.betterwhips.summon.SummonFramework;
import com.betterwhips.registry.ModDamageTypes;
import com.betterwhips.registry.ModItems;
import com.betterwhips.registry.ModSounds;
import com.betterwhips.network.WitherWhipNetwork;
import com.betterwhips.physics.WhipBlockCollision;
import com.betterwhips.physics.WhipMomentumContinuity;
import com.betterwhips.physics.SpinePrecisionGuide;
import com.betterwhips.physics.WitherIdlePose;
import com.betterwhips.physics.WitherBlueAttackGuide;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.item.Items;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.projectile.WitherSkull;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public final class WitherWhipCombat {
    private static final int SEGMENTS = 50;
    private static final int POINTS = SEGMENTS + 1;

    private static final int MIN_SUBSTEPS = 10;
    private static final int MAX_SUBSTEPS = 28;
    private static final int SOLVER_ITERATIONS = 7;
    private static final int RIGHT_CHARGE_TICKS = WitherWhipItem.RIGHT_CHARGE_TICKS;
    private static final int RIGHT_SLAM_TICKS = 14;
    private static final int PRECISION_WINDUP_TICKS = 3;
    private static final int PRECISION_STROKE_TICKS = 4;
    private static final double PRECISION_RELEASE_RAW = 0.30D;

    private static final int LEFT_DAMAGE_WINDOW_TICKS = 10;
    private static final int LINGER_AFTER_COOLDOWN_TICKS = 12;
    private static final double RIGHT_SPIN_TURNS_AT_FULL_CHARGE = 4.0D;

    private static final double CHARGE_SPIN_SIGN = 1.0D;
    private static final double CHARGE_CENTRIFUGAL_SCALE = 0.12D;
    private static final double CHARGE_MAX_RADIAL_ACCEL = 150.0D;
    private static final double CHARGE_MAX_TANGENTIAL_ACCEL = 90.0D;
    private static final double RELEASE_FORCE_STIFFNESS = 150.0D;
    private static final double RELEASE_MAX_ACCEL = 240.0D;
    private static final double RIGHT_TIP_MAX_SCALE = 10.0D;
    private static final double WHIP_RIPPLE_RADIUS = 80.0D;
    private static final double WHIP_RIPPLE_TICKS_PER_BLOCK = 0.30D;
    private static final double WHIP_RIPPLE_HEIGHT = 0.75D;
    private static final double WHIP_RIPPLE_WIDTH_TICKS = 4.0D;

    private static final double TICK_SECONDS = 1.0D / 20.0D;

    private static final double MAX_SEGMENT_STRETCH = 1.0015D;
    private static final double LENGTH_COMPLIANCE = 8.0E-9D;
    private static final double BEND_COMPLIANCE = 1.75E-7D;
    private static final double TICK_VELOCITY_RETENTION = 0.986D;
    // Wither whip is weightless on both logical sides.
    private static final double GRAVITY = 0.0D;
    private static final double COLLISION_RADIUS = 0.055D;

    private static final int DEPENETRATION_PASSES = 8;
    private static final double DEPENETRATION_EPSILON = 1.0E-4D;
    private static final double SELF_COLLISION_DISTANCE = 0.105D;

    private static final double HANDLE_ROOT_MAX_ANGLE = Math.toRadians(9.0D);
    private static final double SNAPSHOT_ROOT_MAX_DISTANCE_SQR = 4.5D * 4.5D;
    private static final double SNAPSHOT_SEGMENT_STRETCH_LIMIT = 1.12D;
    private static final double SNAPSHOT_REACH_SLACK = 1.25D;

    private static final int HANDLE_BEND_SEGMENTS = 6;

    private static final double HANDLE_BEND_STIFFNESS_MULTIPLIER = 1.6D;

    private static final double SURFACE_TANGENT_RETENTION_PER_TICK = 0.880D;
    private static final double PRECISION_GUIDE_END = 1.00D;

    private static final double PRECISION_GUIDE_POSITION_GAIN = 0.255D;
    private static final double PRECISION_GUIDE_VELOCITY_TURN = 0.50D;
    private static final int ATTACK_SPEED_STACK_DURATION_TICKS = 20;

    private static final int ATTACK_SPEED_MAX_STACKS = 5;
    private static final double ATTACK_SPEED_PER_STACK = 0.10D;
    private static final java.util.UUID WHIP_ATTACK_SPEED_STACK_ID = java.util.UUID.nameUUIDFromBytes("better_whips:wither_whip_attack_speed_stack".getBytes(java.nio.charset.StandardCharsets.UTF_8));

    private static final double[] SEGMENT_COLLIDER_RADIUS = {
            0.164062D, 0.195312D, 0.195312D, 0.156250D, 0.156250D, 0.140625D, 0.140625D, 0.117188D, 0.109375D, 0.109375D, 0.101562D, 0.101562D, 0.093750D, 0.093750D, 0.093750D, 0.093750D, 0.093750D, 0.093750D, 0.093750D, 0.093750D, 0.093750D, 0.093750D, 0.093750D, 0.093750D, 0.093750D, 0.093750D, 0.093750D, 0.093750D, 0.093750D, 0.093750D, 0.093750D, 0.093750D, 0.093750D, 0.093750D, 0.093750D, 0.093750D, 0.093750D, 0.093750D, 0.093750D, 0.093750D, 0.093750D, 0.093750D, 0.093750D, 0.093750D, 0.093750D, 0.093750D, 0.093750D, 0.093750D, 0.093750D, 0.093750D
    };
    private static final double MAX_SEGMENT_COLLIDER_RADIUS = 0.195312D;
    // Authored head cube: [-2.5,5,-156]..[2.5,10,-151], tip pivot z=-150.
    // Model units are sixteenths of a block. Head collision is a swept 5/16 cube,
    // matching the usual axis-aligned entity hitbox rather than the last bone capsule.
    private static final double HEAD_HALF_SIZE = 2.5D / 16.0D;
    private static final double HEAD_CENTER_FROM_LAST_JOINT = 6.5D / 16.0D;

    private static final double ENTITY_QUERY_CACHE_MARGIN = 0.85D;

    private static final double[] AUTHORED_PIVOT_Z = {
            0.0D, -3.0D, -6.0D, -9.0D, -12.0D, -15.0D, -18.0D, -21.0D, -24.0D, -27.0D, -30.0D, -33.0D, -36.0D, -39.0D, -42.0D, -45.0D, -48.0D, -51.0D, -54.0D, -57.0D, -60.0D, -63.0D, -66.0D, -69.0D, -72.0D, -75.0D, -78.0D, -81.0D, -84.0D, -87.0D, -90.0D, -93.0D, -96.0D, -99.0D, -102.0D, -105.0D, -108.0D, -111.0D, -114.0D, -117.0D, -120.0D, -123.0D, -126.0D, -129.0D, -132.0D, -135.0D, -138.0D, -141.0D, -144.0D, -147.0D, -150.0D
    };
    private static final double[] REST_LENGTHS = buildRestLengths();
    private static final Map<UUID, ServerLashState> ACTIVE = new HashMap<>();

    private static final int MAX_PENDING_PRECISION_INPUTS = 32;
    private static final Map<UUID, ArrayDeque<PendingPrecisionRequest>> PENDING_PRECISION =
            new HashMap<>();

    private static final Map<UUID, Long> NEXT_PRECISION_TICK = new HashMap<>();
    private static final List<WhipShockwavePulse> ACTIVE_SHOCKWAVES = new ArrayList<>();


    private static final Map<UUID, AttackSpeedStackState> ATTACK_SPEED_STACKS = new HashMap<>();

    private WitherWhipCombat() {}



    public static void begin(ServerLevel level, Player player, InteractionHand hand) {
        beginChargedSlam(level, player, hand);
    }

    public static void beginChargedSlam(ServerLevel level, Player player, InteractionHand hand) {
        if (WhipHandUtil.usableHand(player, ModItems.WITHER_WHIP.get()) != hand) {
            return;
        }
        HumanoidArm arm = WhipHandUtil.arm(player, hand);
        startOrRetarget(level, player, hand, arm, LashMode.CHARGED_SLAM, 0);
    }

    public static void cancelChargedSlam(Player player) {
        if (player == null) return;
        ServerLashState state = ACTIVE.get(player.getUUID());
        if (state != null && state.mode == LashMode.CHARGED_SLAM
                && state.ageTicks < RIGHT_CHARGE_TICKS) {
            state.finishWear();
            state.enterIdle();
        }
    }

    public record PrecisionPoseSnapshot(Vec3[] points, Vec3[] previous,
                                        double substepSeconds, Vec3 handleAxis,
                                        Vec3 attackDirection) {}

    public static void tryBeginPrecision(ServerPlayer player) {
        tryBeginPrecision(player, null);
    }

    public static void tryBeginPrecision(ServerPlayer player, PrecisionPoseSnapshot snapshot) {
        if (player == null) {
            return;
        }
        UUID playerId = player.getUUID();
        if (!canStartPrecision(player)) {
            PENDING_PRECISION.remove(playerId);
            NEXT_PRECISION_TICK.remove(playerId);
            return;
        }

        ArrayDeque<PendingPrecisionRequest> queue = PENDING_PRECISION.computeIfAbsent(
                playerId, ignored -> new ArrayDeque<>());

        if (queue.size() < MAX_PENDING_PRECISION_INPUTS) {
            queue.addLast(new PendingPrecisionRequest(snapshot));
        }

        long now = player.serverLevel().getGameTime();
        long nextAllowed = NEXT_PRECISION_TICK.getOrDefault(playerId, Long.MIN_VALUE);
        if (now >= nextAllowed && !queue.isEmpty()) {
            PendingPrecisionRequest next = queue.removeFirst();
            if (queue.isEmpty()) {
                PENDING_PRECISION.remove(playerId);
            }
            beginPrecisionNow(player, next.snapshot);
        }
    }

    private static boolean canStartPrecision(ServerPlayer player) {
        return player.isAlive()
                && !player.isSpectator()
                && WhipHandUtil.usableHand(player, ModItems.WITHER_WHIP.get()) != null;
    }

    private static void beginPrecisionNow(ServerPlayer player, PrecisionPoseSnapshot snapshot) {
        InteractionHand hand = WhipHandUtil.usableHand(player, ModItems.WITHER_WHIP.get());
        if (hand == null) {
            return;
        }
        WhipHandUtil.resetAttackStrengthTicker(player, hand);
        int period = Math.max(1, WitherWhipItem.attackPeriodTicks(player));
        NEXT_PRECISION_TICK.put(player.getUUID(), player.serverLevel().getGameTime() + period);
        startOrRetarget(player.serverLevel(), player, hand, WhipHandUtil.arm(player, hand),
                LashMode.PRECISION, LEFT_DAMAGE_WINDOW_TICKS, snapshot);
    }

    private static void tickPendingPrecisionAttacks(TickEvent.ServerTickEvent event) {
        Iterator<Map.Entry<UUID, ArrayDeque<PendingPrecisionRequest>>> iterator =
                PENDING_PRECISION.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<UUID, ArrayDeque<PendingPrecisionRequest>> entry = iterator.next();
            ServerPlayer player = event.getServer().getPlayerList().getPlayer(entry.getKey());
            ArrayDeque<PendingPrecisionRequest> queue = entry.getValue();
            if (player == null || !canStartPrecision(player) || queue.isEmpty()) {
                NEXT_PRECISION_TICK.remove(entry.getKey());
                iterator.remove();
                continue;
            }
            long now = player.serverLevel().getGameTime();
            long nextAllowed = NEXT_PRECISION_TICK.getOrDefault(entry.getKey(), Long.MIN_VALUE);
            if (now >= nextAllowed) {
                PendingPrecisionRequest pending = queue.removeFirst();
                if (queue.isEmpty()) {
                    iterator.remove();
                }
                beginPrecisionNow(player, pending.snapshot);
            }
        }
    }

    private static final class PendingPrecisionRequest {
        private final PrecisionPoseSnapshot snapshot;

        private PendingPrecisionRequest(PrecisionPoseSnapshot snapshot) {
            this.snapshot = snapshot;
        }
    }

    private static void startOrRetarget(ServerLevel level, Player player, InteractionHand hand,
                                        HumanoidArm arm, LashMode mode, int cooldownTicks) {
        startOrRetarget(level, player, hand, arm, mode, cooldownTicks, null);
    }

    private static void startOrRetarget(ServerLevel level, Player player, InteractionHand hand,
                                        HumanoidArm arm, LashMode mode, int cooldownTicks,
                                        PrecisionPoseSnapshot snapshot) {
        ServerLashState state = ACTIVE.get(player.getUUID());
        if (state != null) state.finishWear();
        if (!player.getItemInHand(hand).is(ModItems.WITHER_WHIP.get())) {
            ACTIVE.remove(player.getUUID());
            return;
        }
        if (state == null || !state.matches(level, hand, arm)) {
            state = new ServerLashState(level, player, hand, arm);
            ACTIVE.put(player.getUUID(), state);
        }
        if (mode == LashMode.PRECISION) {
            if (snapshot != null) {
                state.importPrecisionPose(player, snapshot);
            } else {
                state.clearSyncedPrecisionPose();
            }
        }
        state.startAttack(player, mode, cooldownTicks);
    }

    private static final UUID HELD_ARMOR_ID=UUID.fromString("8e925a45-12c4-4c25-9c41-53fd7244c819");
    private static void updateHeldArmor(ServerPlayer player){
        var armor=player.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.ARMOR);
        if(armor==null)return;
        boolean held=player.isAlive()&&!player.isSpectator()&&(player.getMainHandItem().is(ModItems.WITHER_WHIP.get())||player.getOffhandItem().is(ModItems.WITHER_WHIP.get()));
        if(held&&armor.getModifier(HELD_ARMOR_ID)==null)armor.addTransientModifier(new net.minecraft.world.entity.ai.attributes.AttributeModifier(HELD_ARMOR_ID,"Wither whip held armor",4,net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.ADDITION));
        else if(!held&&armor.getModifier(HELD_ARMOR_ID)!=null)armor.removeModifier(HELD_ARMOR_ID);
    }

    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;

        for (ServerPlayer player : event.getServer().getPlayerList().getPlayers()) {
            updateHeldArmor(player);
            if (player.isAlive() && !player.isSpectator()
                    && (player.getMainHandItem().is(ModItems.WITHER_WHIP.get())
                    || player.getOffhandItem().is(ModItems.WITHER_WHIP.get()))
                    && player.getRandom().nextInt(100) == 0) {
                player.serverLevel().playSound(null, player.getX(), player.getY(), player.getZ(),
                        SoundEvents.WITHER_AMBIENT, SoundSource.PLAYERS, 0.55F,
                        0.9F + player.getRandom().nextFloat() * 0.2F);
            }
        }
        tickAttackSpeedStacks(event);

        tickPendingPrecisionAttacks(event);

        // Preserve an authoritative physical pose even when no attack is running.
        // No wear or damage is generated by the IDLE state.
        for (ServerPlayer player : event.getServer().getPlayerList().getPlayers()) {
            if (!player.isAlive() || player.isSpectator()) continue;
            InteractionHand hand = WhipHandUtil.usableHand(player, ModItems.WITHER_WHIP.get());
            if (hand == null) continue;
            ServerLashState current = ACTIVE.get(player.getUUID());
            HumanoidArm arm = WhipHandUtil.arm(player, hand);
            if (current == null || !current.matches(player.serverLevel(), hand, arm)) {
                if (current != null) current.finishWear();
                ACTIVE.put(player.getUUID(), new ServerLashState(player.serverLevel(), player, hand, arm));
            }
        }

        Iterator<Map.Entry<UUID, ServerLashState>> iterator = ACTIVE.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<UUID, ServerLashState> entry = iterator.next();
            ServerPlayer player = event.getServer().getPlayerList().getPlayer(entry.getKey());
            if (player == null) {
                entry.getValue().finishWear();
                iterator.remove();
            } else if (entry.getValue().tick(player)) {
                entry.getValue().finishWear();
                iterator.remove();
            }
        }

        tickWhipShockwaves();

    }

    private enum LashMode { IDLE, CHARGED_SLAM, PRECISION }

    private static boolean finite(Vec3 value) {
        return value != null && Double.isFinite(value.x)
                && Double.isFinite(value.y) && Double.isFinite(value.z);
    }

    private static double particleMass(int particle) {
        if (particle <= 0) {
            return Double.POSITIVE_INFINITY;
        }
        double taper = (particle - 1.0D) / Math.max(1.0D, POINTS - 2.0D);
        double remaining = 1.0D - Mth.clamp(taper, 0.0D, 1.0D);
        return 0.45D + 0.55D * remaining * remaining;
    }

    private static double inverseMass(int particle) {
        return particle <= 0 ? 0.0D : 1.0D / particleMass(particle);
    }

    private static double maximumVerletStep(int particle, double substepSeconds) {
        double taper = particle / (double) (POINTS - 1);
        double maximumSpeed = 82.0D + 108.0D * Math.pow(taper, 1.65D);
        return maximumSpeed * substepSeconds;
    }

    private static double[] buildRestLengths() {
        double[] result = new double[SEGMENTS];
        for (int i = 0; i < SEGMENTS; ++i) {
            result[i] = Math.abs(AUTHORED_PIVOT_Z[i + 1] - AUTHORED_PIVOT_Z[i]) / 16.0D;
        }
        return result;
    }

    private static Vec3 basisForward(Player player) {
        Vec3 forward = player.getViewVector(1.0F);
        forward = new Vec3(forward.x, 0.0D, forward.z);
        if (forward.lengthSqr() < 1.0E-10D) {
            forward = Vec3.directionFromRotation(0.0F, player.yBodyRot);
        }
        return new Vec3(forward.x, 0.0D, forward.z).normalize();
    }

    private static Vec3 aimDirection(Player player) {
        Vec3 aim = player.getViewVector(1.0F);
        if (aim.lengthSqr() < 1.0E-10D) {
            aim = Vec3.directionFromRotation(player.getXRot(), player.getYRot());
        }
        return aim.normalize();
    }

    private static double smoothstep(double value) {
        double t = Mth.clamp(value, 0.0D, 1.0D);
        return t * t * (3.0D - 2.0D * t);
    }

    private static double rightChargeProgress(double chargeTicks) {
        return Mth.clamp(chargeTicks / RIGHT_CHARGE_TICKS, 0.0D, 1.0D);
    }

    private static double rightSpinTurns(double chargeTicks) {
        double ticks = Math.max(0.0D, chargeTicks);
        if (ticks <= RIGHT_CHARGE_TICKS) {
            double t = ticks / RIGHT_CHARGE_TICKS;
            return RIGHT_SPIN_TURNS_AT_FULL_CHARGE * t * t;
        }
        double turnsPerTickAtFull = 2.0D * RIGHT_SPIN_TURNS_AT_FULL_CHARGE
                / RIGHT_CHARGE_TICKS;
        return RIGHT_SPIN_TURNS_AT_FULL_CHARGE
                + (ticks - RIGHT_CHARGE_TICKS) * turnsPerTickAtFull;
    }

    private static double rightSpinOmega(double chargeTicks) {
        double ticks = Math.max(0.0D, chargeTicks);
        double turnsPerTick;
        if (ticks < RIGHT_CHARGE_TICKS) {
            turnsPerTick = 2.0D * RIGHT_SPIN_TURNS_AT_FULL_CHARGE * ticks
                    / (RIGHT_CHARGE_TICKS * RIGHT_CHARGE_TICKS);
        } else {
            turnsPerTick = 2.0D * RIGHT_SPIN_TURNS_AT_FULL_CHARGE / RIGHT_CHARGE_TICKS;
        }
        return turnsPerTick * 20.0D * Math.PI * 2.0D;
    }

    private static double chargedTipScaleForCharge(double chargeTicks) {
        double charge = rightChargeProgress(chargeTicks);
        return 1.0D + (RIGHT_TIP_MAX_SCALE - 1.0D) * charge;
    }

    private static double chargedTipScaleAfterRelease(double releaseTicks) {
        if (releaseTicks <= RIGHT_SLAM_TICKS) {
            return RIGHT_TIP_MAX_SCALE;
        }
        double shrink = Mth.clamp((releaseTicks - RIGHT_SLAM_TICKS) / 6.0D, 0.0D, 1.0D);
        return Mth.lerp(shrink, RIGHT_TIP_MAX_SCALE, 1.0D);
    }

    private static Vec3 handBase(Player player, HumanoidArm arm, Vec3 attackDirection) {
        Vec3 horizontal = new Vec3(attackDirection.x, 0.0D, attackDirection.z);
        if (horizontal.lengthSqr() < 1.0E-10D) {
            horizontal = basisForward(player);
        } else {
            horizontal = horizontal.normalize();
        }

        Vec3 right = new Vec3(-horizontal.z, 0.0D, horizontal.x);
        double side = arm == HumanoidArm.RIGHT ? 1.0D : -1.0D;
        return player.position()
                .add(0.0D, player.getEyeHeight() - 0.58D, 0.0D)
                .add(right.scale(side * 0.34D))
                .add(horizontal.scale(0.10D));
    }

    private static Vec3 restHandAnchor(Player player, HumanoidArm arm) {
        return handBase(player, arm, basisForward(player));
    }

    private static Vec3 chargedSpinCenter(Player player, HumanoidArm arm, Vec3 attackDirection) {
        Vec3 forward = new Vec3(attackDirection.x, 0.0D, attackDirection.z);
        if (forward.lengthSqr() < 1.0E-10D) {
            forward = basisForward(player);
        } else {
            forward = forward.normalize();
        }
        return handBase(player, arm, forward)
                .add(forward.scale(0.32D))
                .add(0.0D, 0.68D, 0.0D);
    }

    private static Vec3 chargedSpinHandAnchor(Player player, HumanoidArm arm,
                                              Vec3 attackDirection, double chargeTicks) {
        Vec3 forward = new Vec3(attackDirection.x, 0.0D, attackDirection.z);
        if (forward.lengthSqr() < 1.0E-10D) {
            forward = basisForward(player);
        } else {
            forward = forward.normalize();
        }
        Vec3 right = new Vec3(-forward.z, 0.0D, forward.x);
        double side = arm == HumanoidArm.RIGHT ? 1.0D : -1.0D;
        double charge = rightChargeProgress(chargeTicks);
        double lift = smoothstep(Math.min(1.0D, charge / 0.12D));
        double theta = CHARGE_SPIN_SIGN * rightSpinTurns(chargeTicks) * Math.PI * 2.0D;
        double radius = 0.18D * smoothstep(Math.min(1.0D, charge / 0.18D));
        Vec3 center = chargedSpinCenter(player, arm, forward);

        Vec3 raisedOrbit = center
                .add(forward.scale(Math.cos(theta) * radius))
                .add(right.scale(Math.sin(theta) * radius * side));
        return restHandAnchor(player, arm).lerp(raisedOrbit, lift);
    }

    private static Vec3 chargedReleaseHandAnchor(Player player, HumanoidArm arm,
                                                 Vec3 attackDirection, double releaseProgress) {
        Vec3 forward = new Vec3(attackDirection.x, 0.0D, attackDirection.z);
        if (forward.lengthSqr() < 1.0E-10D) {
            forward = basisForward(player);
        } else {
            forward = forward.normalize();
        }
        Vec3 base = handBase(player, arm, forward);
        double t = smoothstep(releaseProgress);
        double theta = Mth.lerp(t, Math.PI * 0.5D, -0.36D);
        double radius = 0.72D;
        Vec3 center = base.add(forward.scale(0.34D)).add(0.0D, 0.05D, 0.0D);
        return center
                .add(forward.scale(Math.cos(theta) * radius))
                .add(0.0D, Math.sin(theta) * radius, 0.0D);
    }

    private static Vec3 precisionHandAnchor(Player player, HumanoidArm arm,
                                            Vec3 attackDirection, double rawProgress) {
        return precisionHandAnchor(player, arm, attackDirection, rawProgress, 1.0D);
    }

    private static Vec3 precisionHandAnchor(Player player, HumanoidArm arm,
                                            Vec3 attackDirection, double rawProgress,
                                            double swingSign) {
        Vec3 aim = attackDirection.lengthSqr() < 1.0E-10D
                ? aimDirection(player) : attackDirection.normalize();
        Vec3 horizontal = new Vec3(aim.x, 0.0D, aim.z);
        if (horizontal.lengthSqr() < 1.0E-10D) {
            horizontal = basisForward(player);
        } else {
            horizontal = horizontal.normalize();
        }
        Vec3 right = new Vec3(-horizontal.z, 0.0D, horizontal.x);
        double side = arm == HumanoidArm.RIGHT ? 1.0D : -1.0D;
        double sign = swingSign >= 0.0D ? 1.0D : -1.0D;
        Vec3 base = handBase(player, arm, aim);
        double raw = Mth.clamp(rawProgress, 0.0D, 1.0D);
        double forwardOffset;
        double verticalOffset;
        double lateralOffset;
        if (raw < 0.30D) {
            double t = smoothstep(raw / 0.30D);
            forwardOffset = Mth.lerp(t, 0.0D, 0.08D);
            verticalOffset = Mth.lerp(t, 0.0D, 0.68D);
            lateralOffset = Mth.lerp(t, 0.0D, side * sign * 0.16D);
        } else if (raw < 0.72D) {
            double t = (raw - 0.30D) / 0.42D;
            double accelerated = Math.pow(Mth.clamp(t, 0.0D, 1.0D), 1.55D);
            forwardOffset = Mth.lerp(accelerated, 0.08D, 0.86D);
            verticalOffset = Mth.lerp(accelerated, 0.68D, -0.08D);
            lateralOffset = Mth.lerp(accelerated, side * sign * 0.16D,
                    -side * sign * 0.10D);
        } else {
            double t = smoothstep((raw - 0.72D) / 0.28D);
            forwardOffset = Mth.lerp(t, 0.86D, 0.20D);
            verticalOffset = Mth.lerp(t, -0.08D, 0.0D);
            lateralOffset = Mth.lerp(t, -side * sign * 0.10D, 0.0D);
        }
        return base.add(aim.scale(forwardOffset))
                .add(0.0D, verticalOffset, 0.0D)
                .add(right.scale(lateralOffset));
    }

    private static Vec3 drivenHandAnchor(Player player, HumanoidArm arm, LashMode mode,
                                         Vec3 attackDirection, double rawProgress) {
        return mode == LashMode.CHARGED_SLAM
                ? chargedSpinHandAnchor(player, arm, attackDirection, rawProgress * RIGHT_CHARGE_TICKS)
                : precisionHandAnchor(player, arm, attackDirection, rawProgress);
    }

    private static final class TickEntityQueryCache {
        private AABB livingBounds;
        private List<Entity> living = List.of();

        List<Entity> living(ServerLevel level, Player owner, AABB requested) {
            if (!containsBounds(livingBounds, requested)) {
                livingBounds = refreshBounds(livingBounds, requested);
                living = WhipEntityTargeting.query(level, owner, livingBounds);
            }
            return living;
        }

        private static AABB refreshBounds(AABB current, AABB requested) {
            AABB combined = current == null ? requested : current.minmax(requested);
            return combined.inflate(ENTITY_QUERY_CACHE_MARGIN);
        }

        private static boolean containsBounds(AABB outer, AABB inner) {
            return outer != null
                    && inner.minX >= outer.minX && inner.maxX <= outer.maxX
                    && inner.minY >= outer.minY && inner.maxY <= outer.maxY
                    && inner.minZ >= outer.minZ && inner.maxZ <= outer.maxZ;
        }
    }

    private static final class ServerLashState {
        private WhipDurability.Use wear;

        private void finishWear() {
            if (wear != null) {
                wear.finish();
                wear = null;
            }
        }

        private final ServerLevel originalLevel;
        private final InteractionHand hand;
        private final HumanoidArm arm;
        private final int ownerEntityId;
        private final Vec3[] points = new Vec3[POINTS];
        private final Vec3[] previous = new Vec3[POINTS];
        private final double[] lengthLambda = new double[SEGMENTS];
        private final double[] bendLambda = new double[SEGMENTS - 1];

        private LashMode mode = LashMode.IDLE;
        private final WitherIdlePose livingPose = new WitherIdlePose();
        private double livingStrength;
        private long lastAttackMotionTick;
        private Vec3 attackDirection = new Vec3(0.0D, 0.0D, 1.0D);

        private double precisionSwingSign = 1.0D;

        private boolean precisionMomentumCarry;
        private final WitherBlueAttackGuide blueGuide = new WitherBlueAttackGuide();
        private boolean blueAttack;
        private final SpinePrecisionGuide.State trainerStylePrecision =
                new SpinePrecisionGuide.State(POINTS);
        private Vec3 driveOffset = Vec3.ZERO;

        private Vec3 syncedHandleAxis = Vec3.ZERO;

        private Vec3 syncedPrecisionDirection = Vec3.ZERO;
        private int ageTicks;

        private int precisionWindupTicks = PRECISION_WINDUP_TICKS;

        private int precisionStrokeTicks = PRECISION_STROKE_TICKS;
        private int attackWindowTicks = 20;
        private int lifetimeTicks = 32;
        private int rightCooldownTicks;
        private boolean rightCooldownApplied;

        private boolean rightReleased;
        private int rightReleaseTicks = -1;
        private boolean shockwaveTriggered;
        private boolean crackPlayed;
        private boolean blockVibrationSent;

        private boolean alternateSwingSound;

        private double substepSeconds = TICK_SECONDS / MIN_SUBSTEPS;
        private double substepSecondsSqr = substepSeconds * substepSeconds;
        private double substepVelocityRetention = Math.pow(TICK_VELOCITY_RETENTION, 1.0D / 8.0D);
        private double surfaceTangentRetention = Math.pow(SURFACE_TANGENT_RETENTION_PER_TICK, 1.0D / 8.0D);

        private final Set<UUID> contactedTargets = new HashSet<>();
        private final Map<UUID, Long> lastBodyHitTick = new HashMap<>();

        ServerLashState(ServerLevel level, Player player, InteractionHand hand, HumanoidArm arm) {
            this.originalLevel = level;
            this.hand = hand;
            this.arm = arm;
            this.ownerEntityId = player.getId();
            initialize(restHandAnchor(player, arm), player);
            lastAttackMotionTick = level.getGameTime();
        }

        boolean matches(ServerLevel level, InteractionHand hand, HumanoidArm arm) {
            return originalLevel == level && this.hand == hand && this.arm == arm;
        }


        void clearSyncedPrecisionPose() {
            syncedHandleAxis = Vec3.ZERO;
            syncedPrecisionDirection = Vec3.ZERO;
        }

        void importPrecisionPose(Player player, PrecisionPoseSnapshot snapshot) {
            clearSyncedPrecisionPose();
            if (snapshot == null || snapshot.points() == null || snapshot.previous() == null
                    || snapshot.points().length != POINTS || snapshot.previous().length != POINTS) {
                return;
            }
            double dt = snapshot.substepSeconds();
            if (!Double.isFinite(dt)
                    || dt < TICK_SECONDS / MAX_SUBSTEPS - 1.0E-6D
                    || dt > TICK_SECONDS / MIN_SUBSTEPS + 1.0E-6D) {
                return;
            }
            Vec3[] incoming = snapshot.points();
            Vec3[] incomingPrevious = snapshot.previous();
            for (int i = 0; i < POINTS; ++i) {
                if (!finite(incoming[i]) || !finite(incomingPrevious[i])) {
                    return;
                }
            }
            if (incoming[0].distanceToSqr(player.getEyePosition()) > SNAPSHOT_ROOT_MAX_DISTANCE_SQR) {
                return;
            }

            double cumulative = 0.0D;
            Vec3 root = incoming[0];
            for (int i = 0; i < SEGMENTS; ++i) {
                double segmentLength = incoming[i].distanceTo(incoming[i + 1]);
                if (segmentLength > REST_LENGTHS[i] * SNAPSHOT_SEGMENT_STRETCH_LIMIT + 0.015D) {
                    return;
                }
                cumulative += REST_LENGTHS[i];
                if (incoming[i + 1].distanceTo(root) > cumulative + SNAPSHOT_REACH_SLACK) {
                    return;
                }
            }
            for (int i = 1; i < POINTS; ++i) {
                double storedStep = incoming[i].distanceTo(incomingPrevious[i]);
                double maxStoredStep = maximumVerletStep(i, dt) * 1.35D + 0.08D;
                if (storedStep > maxStoredStep) {
                    return;
                }
            }

            for (int i = 0; i < POINTS; ++i) {
                points[i] = incoming[i];
                previous[i] = incomingPrevious[i];
            }
            substepSeconds = dt;
            substepSecondsSqr = dt * dt;
            int steps = Mth.clamp((int)Math.round(TICK_SECONDS / dt), MIN_SUBSTEPS, MAX_SUBSTEPS);
            substepVelocityRetention = Math.pow(TICK_VELOCITY_RETENTION, 1.0D / steps);
            surfaceTangentRetention = Math.pow(
                    SURFACE_TANGENT_RETENTION_PER_TICK, 1.0D / steps);

            Vec3 axis = snapshot.handleAxis();
            syncedHandleAxis = finite(axis) && axis.lengthSqr() > 1.0E-10D
                    ? axis.normalize() : Vec3.ZERO;
            Vec3 direction = snapshot.attackDirection();
            syncedPrecisionDirection = finite(direction) && direction.lengthSqr() > 1.0E-8D
                    ? direction.normalize() : Vec3.ZERO;
        }

        void startAttack(Player player, LashMode mode, int cooldownTicks) {
            wear = mode == LashMode.PRECISION ? WhipDurability.begin(player, hand) : null;
            boolean wasLiving = livingStrength > 0.0D;
            livingStrength = 0.0D;
            livingPose.stop();
            lastAttackMotionTick = originalLevel.getGameTime();
            this.mode = mode;
            this.attackDirection = mode == LashMode.PRECISION
                    ? (syncedPrecisionDirection.lengthSqr() > 1.0E-10D
                            ? syncedPrecisionDirection : aimDirection(player))
                    : basisForward(player);
            WhipMomentumContinuity.Continuation continuation = !wasLiving && mode == LashMode.PRECISION
                    && syncedPrecisionDirection.lengthSqr() > 1.0E-10D
                    ? WhipMomentumContinuity.analyze(
                            points, previous, substepSeconds, attackDirection, arm)
                    : WhipMomentumContinuity.Continuation.NONE;
            this.precisionSwingSign = continuation.swingSign();
            this.precisionMomentumCarry = continuation.active();
            this.ageTicks = 0;
            this.blueAttack = mode == LashMode.PRECISION && WitherWhipItem.blueForm(player);
            if (blueAttack) blueGuide.begin(player, points, attackDirection);
            if (mode == LashMode.PRECISION) {
                int attackPeriod = WitherWhipItem.attackPeriodTicks(player);
                if (blueAttack) {
                    this.precisionWindupTicks = 5;
                    this.precisionStrokeTicks = 5;
                } else {
                this.precisionWindupTicks = Mth.clamp(
                        Math.min(PRECISION_WINDUP_TICKS, Math.max(1, attackPeriod - 2)),
                        1, PRECISION_WINDUP_TICKS);
                int availableStrokeTicks = Math.max(1, attackPeriod - this.precisionWindupTicks - 1);
                this.precisionStrokeTicks = Mth.clamp(
                        availableStrokeTicks, 1, PRECISION_STROKE_TICKS);
                }
            } else {
                this.precisionWindupTicks = PRECISION_WINDUP_TICKS;
                this.precisionStrokeTicks = PRECISION_STROKE_TICKS;
            }
            this.attackWindowTicks = mode == LashMode.PRECISION ? LEFT_DAMAGE_WINDOW_TICKS : 0;
            this.rightCooldownTicks = 0;
            this.rightCooldownApplied = false;
            this.rightReleased = false;
            this.rightReleaseTicks = -1;
            this.shockwaveTriggered = false;
            this.lifetimeTicks = mode == LashMode.PRECISION
                    ? this.precisionWindupTicks + this.attackWindowTicks + LINGER_AFTER_COOLDOWN_TICKS
                    : Integer.MAX_VALUE;
            this.crackPlayed = false;
            this.blockVibrationSent = false;
            this.alternateSwingSound = originalLevel.random.nextFloat() < 0.25F;
            this.contactedTargets.clear();
            Vec3 canonicalStart = blueAttack ? handBase(player, arm, attackDirection) : mode == LashMode.CHARGED_SLAM
                    ? chargedSpinHandAnchor(player, arm, attackDirection, 0.0D)
                    : precisionHandAnchor(player, arm, attackDirection, 0.0D, precisionSwingSign);
            this.driveOffset = points[0].subtract(canonicalStart);
        }

        private void enterIdle() {
            mode = LashMode.IDLE;
            rightReleased = false;
            rightCooldownApplied = false;
            contactedTargets.clear();
            clearSyncedPrecisionPose();
        }

        boolean tick(ServerPlayer player) {
            if (wear != null && !wear.matches(player)) return true;
            if (player.serverLevel() != originalLevel || !player.isAlive() || player.isSpectator()) {
                return true;
            }
            if (!player.getItemInHand(hand).is(ModItems.WITHER_WHIP.get())
                    || WhipHandUtil.usableHand(player, ModItems.WITHER_WHIP.get()) != hand) {
                return true;
            }

            boolean chargingRight = false;
            if (mode == LashMode.CHARGED_SLAM && !rightReleased) {
                boolean stillUsing = player.isUsingItem()
                        && player.getUsedItemHand() == hand
                        && player.getUseItem().is(ModItems.WITHER_WHIP.get());
                if (!stillUsing) {
                    if (ageTicks < RIGHT_CHARGE_TICKS) {
                        finishWear();
                        enterIdle();
                        lastAttackMotionTick = originalLevel.getGameTime();
                        return false;
                    }

                    rightReleased = true;
                    rightReleaseTicks = 0;
                    attackDirection = basisForward(player);
                    Vec3 releaseStart = chargedReleaseHandAnchor(
                            player, arm, attackDirection, 0.0D);
                    driveOffset = points[0].subtract(releaseStart);
                    rightCooldownApplied = true;
                    rightCooldownTicks = WitherWhipItem.attackPeriodTicks(player);
                    player.getCooldowns().addCooldown(
                            ModItems.WITHER_WHIP.get(), rightCooldownTicks);
                    WhipHandUtil.resetAttackStrengthTicker(player, hand);
                    wear = WhipDurability.begin(player, hand);
                    lifetimeTicks = Math.max(RIGHT_SLAM_TICKS, rightCooldownTicks)
                            + LINGER_AFTER_COOLDOWN_TICKS;
                    contactedTargets.clear();
                } else {
                    ++ageTicks;
                    chargingRight = true;

                    attackDirection = basisForward(player);
                }
            } else if (mode == LashMode.PRECISION) {
                ++ageTicks;
            }

            if (mode == LashMode.CHARGED_SLAM && rightReleased) {
                ++rightReleaseTicks;
            }

            boolean chargeDrive = mode == LashMode.CHARGED_SLAM && chargingRight;
            boolean releaseDrive = mode == LashMode.CHARGED_SLAM && rightReleased
                    && rightReleaseTicks <= RIGHT_SLAM_TICKS;
            boolean precisionMotion = mode == LashMode.PRECISION
                    && ageTicks <= precisionWindupTicks + precisionStrokeTicks;
            boolean precisionDrive = mode == LashMode.PRECISION
                    && (blueAttack || ageTicks > precisionWindupTicks)
                    && ageTicks <= precisionWindupTicks + precisionStrokeTicks;
            boolean driveActive = chargeDrive || releaseDrive || precisionMotion;
            if (driveActive) lastAttackMotionTick = originalLevel.getGameTime();
            boolean livingIdle = mode == LashMode.IDLE
                    && originalLevel.getGameTime() - lastAttackMotionTick >= WitherIdlePose.DELAY_TICKS;
            livingStrength = WitherIdlePose.ramp(livingStrength, livingIdle);

            double previousPrecision;
            double currentPrecision;
            if (mode == LashMode.PRECISION && ageTicks <= precisionWindupTicks) {
                previousPrecision = PRECISION_RELEASE_RAW * Mth.clamp(
                        (ageTicks - 1.0D) / precisionWindupTicks, 0.0D, 1.0D);
                currentPrecision = PRECISION_RELEASE_RAW * Mth.clamp(
                        ageTicks / (double)precisionWindupTicks, 0.0D, 1.0D);
            } else {
                double previousLash = Mth.clamp(
                        (ageTicks - precisionWindupTicks - 1.0D) / precisionStrokeTicks,
                        0.0D, 1.0D);
                double currentLash = Mth.clamp(
                        (ageTicks - precisionWindupTicks) / (double)precisionStrokeTicks,
                        0.0D, 1.0D);
                previousPrecision = Mth.lerp(previousLash, PRECISION_RELEASE_RAW, 1.0D);
                currentPrecision = Mth.lerp(currentLash, PRECISION_RELEASE_RAW, 1.0D);
            }
            double chargeFromTicks = Math.max(0.0D, ageTicks - 1.0D);
            double chargeToTicks = Math.max(0.0D, ageTicks);
            double releaseFrom = Mth.clamp(
                    (rightReleaseTicks - 1.0D) / RIGHT_SLAM_TICKS, 0.0D, 1.0D);
            double releaseTo = Mth.clamp(
                    rightReleaseTicks / (double)RIGHT_SLAM_TICKS, 0.0D, 1.0D);

            Vec3 targetRoot;
            if (chargeDrive) {
                targetRoot = chargedSpinHandAnchor(
                        player, arm, attackDirection, chargeToTicks).add(driveOffset);
            } else if (releaseDrive) {
                targetRoot = chargedReleaseHandAnchor(
                        player, arm, attackDirection, releaseTo).add(driveOffset);
            } else if (precisionMotion) {
                targetRoot = (blueAttack ? handBase(player, arm, attackDirection) : precisionHandAnchor(
                        player, arm, attackDirection, currentPrecision, precisionSwingSign))
                        .add(driveOffset);
            } else {
                targetRoot = restHandAnchor(player, arm);
            }

            if (livingIdle) {
                livingPose.update(originalLevel, player, arm, targetRoot, Vec3.ZERO,
                        points[POINTS - 1], originalLevel.getGameTime(),
                        WitherWhipItem.hasHead(player.getItemInHand(hand), originalLevel.getGameTime()),
                        REST_LENGTHS[0]);
            }
            Vec3 startRoot = points[0];
            Vec3 rootDelta = targetRoot.subtract(startRoot);
            if (rootDelta.lengthSqr() > 9.0D) {
                for (int i = 0; i < POINTS; ++i) {
                    points[i] = points[i].add(rootDelta);
                    previous[i] = previous[i].add(rootDelta);
                }
                startRoot = targetRoot;
            }

            boolean damageActive = mode == LashMode.PRECISION
                    ? (blueAttack || ageTicks > precisionWindupTicks)
                            && ageTicks <= precisionWindupTicks + attackWindowTicks
                    : mode == LashMode.CHARGED_SLAM && rightReleased && rightCooldownApplied
                            && rightReleaseTicks <= rightCooldownTicks;
            lastBodyHitTick.entrySet().removeIf(entry -> originalLevel.getGameTime() - entry.getValue() >= 10L);
            WhipBlockCollision.TickCache blockTickCache = new WhipBlockCollision.TickCache();
            TickEntityQueryCache entityQueries = new TickEntityQueryCache();
            depenetrateFromBlocks(originalLevel, points, previous, blockTickCache);

            int substeps = chooseAdaptiveSubsteps(chargeDrive, releaseDrive, precisionMotion);
            configureAdaptiveTimestep(substeps);

            for (int substep = 0; substep < substeps; ++substep) {
                Vec3[] before = points.clone();
                double alpha = (substep + 1.0D) / substeps;
                double precisionProgress = 1.0D;
                double chargeTicks = chargeToTicks;
                double releaseProgress = releaseTo;
                Vec3 substepRoot;
                if (chargeDrive) {
                    chargeTicks = Mth.lerp(alpha, chargeFromTicks, chargeToTicks);
                    substepRoot = chargedSpinHandAnchor(
                            player, arm, attackDirection, chargeTicks).add(driveOffset);
                } else if (releaseDrive) {
                    releaseProgress = Mth.lerp(alpha, releaseFrom, releaseTo);
                    substepRoot = chargedReleaseHandAnchor(
                            player, arm, attackDirection, releaseProgress).add(driveOffset);
                } else if (precisionMotion) {
                    precisionProgress = Mth.lerp(alpha, previousPrecision, currentPrecision);
                    substepRoot = (blueAttack ? handBase(player, arm, attackDirection) : precisionHandAnchor(
                            player, arm, attackDirection, precisionProgress, precisionSwingSign))
                            .add(driveOffset);
                } else {
                    substepRoot = startRoot.lerp(targetRoot, alpha);
                }

                predict(substepRoot);
                if (livingStrength > 0.0D) {
                    livingPose.guide(points, previous, substepRoot, player, livingStrength, substepSeconds);
                }
                if (chargeDrive) {
                    applyChargeForces(player, attackDirection, chargeTicks);
                } else if (releaseDrive) {
                    applyReleaseForces(player, attackDirection, releaseProgress);
                } else if (precisionDrive
                        && (blueAttack || precisionProgress >= PRECISION_RELEASE_RAW)
                        ) {
                    applyPrecisionGuidance(player, substepRoot, precisionProgress,
                            precisionMomentumCarry);
                }

                // The blue skull has its own outgoing-thrust window, not the lingering body damage window.
                boolean blueHead = WitherWhipItem.blueForm(player);
                boolean blueHeadActive = blueHead && blueAttack && precisionDrive
                        && precisionProgress <= PRECISION_RELEASE_RAW && blueGuide.thrustActive();
                double tipScale = 1.0D;
                if (mode == LashMode.CHARGED_SLAM) {
                    tipScale = rightReleased
                            ? chargedTipScaleAfterRelease(rightReleaseTicks - 1.0D + alpha)
                            : chargedTipScaleForCharge(chargeTicks);
                }

                WhipBlockCollision.SegmentEnvironment[] blockBroadphase =
                        WhipBlockCollision.buildBroadphase(originalLevel, before, points,
                                SEGMENT_COLLIDER_RADIUS, tipScale, blockTickCache);

                Arrays.fill(lengthLambda, 0.0D);
                Arrays.fill(bendLambda, 0.0D);
                WhipBlockCollision.SegmentContact tipBlockContact = null;
                Vec3 tipBeforeBlockSolve = points[POINTS - 1];
                Vec3[] beforeBlockSolve = null;
                for (int iteration = 0; iteration < SOLVER_ITERATIONS; ++iteration) {
                    points[0] = substepRoot;
                    for (int i = 0; i < SEGMENTS; ++i) {
                        solveDistance(i, i + 1, REST_LENGTHS[i],
                                LENGTH_COMPLIANCE, lengthLambda, i, false);
                    }
                    if (!precisionDrive) {
                        enforceHandleAxis(substepRoot);
                        enforceHandleBendZone();
                        enforceHandleContinuity();
                    }
                    enforceAntiFold();
                    enforceMaximumStretch();
                    if (iteration == 1) {
                        tipBeforeBlockSolve = points[POINTS - 1];
                        if (damageActive && blueHeadActive) beforeBlockSolve = points.clone();
                        WhipBlockCollision.SegmentContact contact = solveBlockCapsuleContacts(
                                blockBroadphase, before, tipScale, false);
                        if (contact != null) tipBlockContact = contact;
                    }
                }
                points[0] = substepRoot;
                solveSelfCollision();
                WhipBlockCollision.SegmentContact finalTipContact = solveBlockCapsuleContacts(
                        blockBroadphase, before, tipScale, true);
                if (finalTipContact != null) {
                    tipBlockContact = finalTipContact;
                }
                Vec3 tipMotionBeforeCollision = tipBeforeBlockSolve.subtract(before[POINTS - 1]);
                ProjectileContact enlargedTipLivingHit = mode == LashMode.CHARGED_SLAM && rightReleased
                        ? findTipLivingImpact(originalLevel, player,
                                before[POINTS - 2], before[POINTS - 1],
                                points[POINTS - 2], points[POINTS - 1], tipScale, entityQueries)
                        : null;
                double currentTipSpeed = tipMotionBeforeCollision.length() / substepSeconds;

                if (damageActive && mode != LashMode.CHARGED_SLAM && !blockVibrationSent
                        && tipBlockContact != null && currentTipSpeed >= 20.0D) {
                    blockVibrationSent = true;
                    originalLevel.gameEvent(player, GameEvent.HIT_GROUND, tipBlockContact.surfacePoint());
                }
                if (mode == LashMode.CHARGED_SLAM
                        && rightReleased
                        && rightReleaseTicks <= RIGHT_SLAM_TICKS
                        && !shockwaveTriggered
                        && (tipBlockContact != null || enlargedTipLivingHit != null)) {
                    shockwaveTriggered = true;
                    float impactDamage = WitherWhipItem.damageForSpeed(currentTipSpeed, player);
                    Vec3 impact;
                    if (tipBlockContact != null
                            && (enlargedTipLivingHit == null
                            || tipBlockContact.toi() <= enlargedTipLivingHit.score())) {
                        impact = tipBlockContact.surfacePoint();
                    } else {
                        impact = enlargedTipLivingHit.contact();
                    }
                    startWhipShockwave(originalLevel, player, impact, impactDamage);
                }

                if (damageActive && !crackPlayed) {
                    crackPlayed = true;
                    originalLevel.gameEvent(player, GameEvent.ITEM_INTERACT_FINISH, player.getEyePosition());
                    originalLevel.playSound(null, player.blockPosition(),
                            (alternateSwingSound ? ModSounds.SPINE_WHIP_HIT : ModSounds.SPINE_WHIP_SWING).get(),
                            SoundSource.PLAYERS, 1.0F, 1.0F);
                }
                if (damageActive) {
                    ItemStack headWeapon = player.getItemInHand(hand);
                    long gameTime = originalLevel.getGameTime();
                    // Independent from the per-swing body hit set: a bone can hit first,
                    // and the real head may still strike later in the same swing.
                    HeadImpact headImpact = (!blueHead || blueHeadActive)
                            && WitherWhipItem.hasHead(headWeapon, gameTime)
                            ? findHeadImpact(originalLevel, player, before, points, tipScale, entityQueries)
                            : null;
                    if (blueHeadActive && WitherWhipItem.hasHead(headWeapon, gameTime)) {
                        HeadImpact block = findHeadBlockImpact(originalLevel, before, points, tipScale, blockTickCache);
                        if (beforeBlockSolve != null) {
                            HeadImpact predictedBlock = findHeadBlockImpact(originalLevel, before, beforeBlockSolve, tipScale, blockTickCache);
                            if (block == null || (predictedBlock != null && predictedBlock.time() < block.time())) block = predictedBlock;
                        }
                        if (block != null && (headImpact == null || block.time() <= headImpact.time())) headImpact = block;
                    }
                    ProjectileBatch projectileBatch = buildProjectileBatch(before, points, tipScale);
                    for (Strike strike : findProjectileContacts(
                            originalLevel, player, projectileBatch, contactedTargets, entityQueries)) {

                        double sectionSpeed = projectileBatch.colliders()[strike.segmentIndex()]
                                .averageMaterialSpeed(substepSeconds);
                        float contactDamage = WhipMultiHitDamage.scale(
                                WitherWhipItem.damageForSpeed(sectionSpeed, player), contactedTargets.size());
                        UUID targetId = WhipEntityTargeting.contactKey(strike.target);

                        if (contactDamage > 0.0F) {
                            contactedTargets.add(targetId);
                        }
                        if (damage(originalLevel, player, strike.target, strike.contact, contactDamage)) {
                            lastBodyHitTick.put(targetId, gameTime);
                            spawnWitherHitParticles(originalLevel, strike.contact);
                            contactedTargets.add(targetId);
                        }
                    }
                    if (headImpact != null && WitherWhipItem.hasHead(headWeapon, gameTime)) {
                        // Consume BEFORE invoking vanilla effects (damage events may re-enter).
                        WitherWhipItem.consumeHead(headWeapon, gameTime);
                        LivingEntity parent = headImpact.target() == null ? null : WhipEntityTargeting.livingParent(headImpact.target());
                        Long bodyTick = headImpact.target() == null ? null : lastBodyHitTick.get(WhipEntityTargeting.contactKey(headImpact.target()));
                        // Ensure the additional skull strike is not swallowed by the whip's
                        // own recent hit cooldown. Keep ordinary explosion immunity rules.
                        int previousImmunity = parent == null ? 0 : parent.invulnerableTime;
                        float healthBefore = parent == null ? 0.0F : parent.getHealth() + parent.getAbsorptionAmount();
                        boolean clearOwnImmunity = parent != null && bodyTick != null
                                && gameTime - bodyTick < 10L && previousImmunity > 10;
                        if (clearOwnImmunity) parent.invulnerableTime = 0;
                        try {
                            new WhipSkullImpact(originalLevel, player, blueHead).impact(headImpact);
                            spawnWitherHitParticles(originalLevel, headImpact.position());
                        } finally {
                            if (clearOwnImmunity) parent.invulnerableTime = Math.max(previousImmunity, parent.invulnerableTime);
                        }
                        if (parent != null && parent.isAlive()
                                && parent.getHealth() + parent.getAbsorptionAmount() < healthBefore) {
                            applyWither(player, parent);
                        }
                    }
                }


            }
            if (mode == LashMode.CHARGED_SLAM) {
                if (!rightReleased) {
                    return false;
                }
                if (rightReleaseTicks >= lifetimeTicks) { finishWear(); enterIdle(); }
            } else if (mode == LashMode.PRECISION && ageTicks >= lifetimeTicks) {
                finishWear();
                enterIdle();
            }
            return false;
        }

        private int chooseAdaptiveSubsteps(boolean chargeDrive, boolean releaseDrive,
                                           boolean precisionDrive) {
            double maxSpeed = 0.0D;
            double previousDt = Math.max(1.0E-6D, substepSeconds);
            for (int i = 1; i < POINTS; ++i) {
                maxSpeed = Math.max(maxSpeed,
                        points[i].subtract(previous[i]).length() / previousDt);
            }
            int steps;
            if (maxSpeed < 28.0D) steps = 6;
            else if (maxSpeed < 58.0D) steps = 8;
            else if (maxSpeed < 105.0D) steps = 12;
            else if (maxSpeed < 165.0D) steps = 18;
            else steps = 32;

            if (releaseDrive) steps = Math.max(steps, 18);
            else if (chargeDrive || precisionDrive) steps = Math.max(steps, 18);
            return Mth.clamp(steps, MIN_SUBSTEPS, MAX_SUBSTEPS);
        }

        private void configureAdaptiveTimestep(int substeps) {
            double newDt = TICK_SECONDS / substeps;
            if (Math.abs(newDt - substepSeconds) > 1.0E-12D) {
                double ratio = newDt / substepSeconds;
                for (int i = 1; i < POINTS; ++i) {
                    Vec3 velocityStep = points[i].subtract(previous[i]).scale(ratio);
                    previous[i] = points[i].subtract(velocityStep);
                }
            }
            substepSeconds = newDt;
            substepSecondsSqr = newDt * newDt;
            substepVelocityRetention = Math.pow(TICK_VELOCITY_RETENTION, 1.0D / substeps);
            surfaceTangentRetention = Math.pow(
                    SURFACE_TANGENT_RETENTION_PER_TICK, 1.0D / substeps);
        }

        private WhipBlockCollision.SegmentContact solveBlockCapsuleContacts(
                WhipBlockCollision.SegmentEnvironment[] broadphase,
                Vec3[] before, double tipScale, boolean updateVelocity) {
            WhipBlockCollision.SegmentContact tipContact = null;
            for (int i = 0; i < SEGMENTS; ++i) {
                double radius = SEGMENT_COLLIDER_RADIUS[i]
                        * (i == SEGMENTS - 1 ? Math.max(1.0D, tipScale) : 1.0D);
                WhipBlockCollision.SegmentContact contact = WhipBlockCollision.findContact(
                        broadphase[i], before[i], before[i + 1], points[i], points[i + 1],
                        radius, updateVelocity ? surfaceTangentRetention : 1.0D);
                if (contact == null || contact.correction().lengthSqr() < 1.0E-16D) {
                    continue;
                }

                double u = Mth.clamp(contact.sample(), 0.0D, 1.0D);
                double gradientA = 1.0D - u;
                double gradientB = u;
                double invA = inverseMass(i);
                double invB = inverseMass(i + 1);
                double denominator = gradientA * gradientA * invA
                        + gradientB * gradientB * invB;
                if (denominator <= 1.0E-12D) {
                    continue;
                }
                if (invA > 0.0D) {
                    points[i] = points[i].add(contact.correction()
                            .scale(gradientA * invA / denominator));
                }
                if (invB > 0.0D) {
                    points[i + 1] = points[i + 1].add(contact.correction()
                            .scale(gradientB * invB / denominator));
                }

                if (updateVelocity) {
                    dampInwardVelocity(i, contact.normal());
                    dampInwardVelocity(i + 1, contact.normal());
                }
                if (i == SEGMENTS - 1
                        && (tipContact == null || contact.toi() < tipContact.toi())) {
                    tipContact = contact;
                }
            }
            return tipContact;
        }

        private void dampInwardVelocity(int index, Vec3 normal) {
            if (index <= 0) return;
            Vec3 velocity = points[index].subtract(previous[index]);
            double inward = velocity.dot(normal);
            if (inward < 0.0D) {
                velocity = velocity.subtract(normal.scale(inward));
            }
            velocity = velocity.scale(surfaceTangentRetention);
            previous[index] = points[index].subtract(velocity);
        }

        private void initialize(Vec3 root, Player player) {
            Vec3 forward = basisForward(player);
            points[0] = root;
            previous[0] = root;
            Vec3 cursor = root;
            for (int i = 0; i < SEGMENTS; ++i) {
                cursor = cursor.add(forward.scale(REST_LENGTHS[i]));
                points[i + 1] = cursor;
                previous[i + 1] = cursor;
            }
        }

        private void applyChargeForces(Player player, Vec3 forwardInput, double chargeTicks) {
            Vec3 forward = new Vec3(forwardInput.x, 0.0D, forwardInput.z);
            if (forward.lengthSqr() < 1.0E-10D) {
                forward = basisForward(player);
            } else {
                forward = forward.normalize();
            }
            Vec3 right = new Vec3(-forward.z, 0.0D, forward.x);
            double side = arm == HumanoidArm.RIGHT ? 1.0D : -1.0D;
            Vec3 center = chargedSpinCenter(player, arm, forward).add(driveOffset);
            double charge = rightChargeProgress(chargeTicks);
            double omega = rightSpinOmega(chargeTicks);
            double envelope = smoothstep(charge);

            for (int i = 1; i < POINTS; ++i) {
                Vec3 radial = points[i].subtract(center);
                radial = new Vec3(radial.x, 0.0D, radial.z);
                double radius = radial.length();
                if (radius < 1.0E-5D) {
                    continue;
                }
                Vec3 radialDir = radial.scale(1.0D / radius);
                double forwardPart = radialDir.dot(forward);
                double rightPart = radialDir.dot(right);
                Vec3 tangentDir = forward.scale(-rightPart)
                        .add(right.scale(forwardPart))
                        .scale(CHARGE_SPIN_SIGN * side);
                if (tangentDir.lengthSqr() > 1.0E-10D) {
                    tangentDir = tangentDir.normalize();
                }

                double taper = i / (double)(POINTS - 1);
                double weight = Math.pow(taper, 1.30D) * envelope;
                double radialAccel = Math.min(CHARGE_MAX_RADIAL_ACCEL,
                        omega * omega * radius * CHARGE_CENTRIFUGAL_SCALE) * weight;

                Vec3 velocity = points[i].subtract(previous[i]);
                double tangentSpeed = velocity.dot(tangentDir) / substepSeconds;
                double desiredTangentSpeed = omega * radius;
                double tangentAccel = Mth.clamp(
                        (desiredTangentSpeed - tangentSpeed) * 8.0D,
                        -CHARGE_MAX_TANGENTIAL_ACCEL, CHARGE_MAX_TANGENTIAL_ACCEL) * weight;

                Vec3 acceleration = radialDir.scale(radialAccel)
                        .add(tangentDir.scale(tangentAccel));
                points[i] = points[i].add(acceleration.scale(substepSecondsSqr));
            }
        }

        private void applyReleaseForces(Player player, Vec3 forwardInput, double releaseProgress) {
            Vec3 forward = new Vec3(forwardInput.x, 0.0D, forwardInput.z);
            if (forward.lengthSqr() < 1.0E-10D) {
                forward = basisForward(player);
            } else {
                forward = forward.normalize();
            }
            Vec3 up = new Vec3(0.0D, 1.0D, 0.0D);
            Vec3 right = new Vec3(-forward.z, 0.0D, forward.x);
            double release = smoothstep(releaseProgress);

            double planeBlend = smoothstep(Mth.clamp(releaseProgress / 0.30D, 0.0D, 1.0D));

            Vec3 center = chargedSpinCenter(player, arm, forward).add(driveOffset);

            double pendulumAngle = release * Math.PI * 0.82D;
            Vec3 verticalRadialDir = up.scale(Math.cos(pendulumAngle))
                    .add(forward.scale(Math.sin(pendulumAngle))).normalize();
            Vec3 verticalTangentDir = forward.scale(Math.cos(pendulumAngle))
                    .add(up.scale(-Math.sin(pendulumAngle))).normalize();

            double accumulatedLength = 0.0D;
            for (int i = 1; i < POINTS; ++i) {
                accumulatedLength += REST_LENGTHS[i - 1];
                double taper = i / (double)(POINTS - 1);
                double weight = Math.pow(taper, 1.22D);

                Vec3 relative = points[i].subtract(center);
                double worldRadius = relative.length();
                if (worldRadius < 1.0E-6D) {
                    continue;
                }
                Vec3 currentRadialDir = relative.scale(1.0D / worldRadius);
                Vec3 radialDir = currentRadialDir.lerp(verticalRadialDir, planeBlend);
                if (radialDir.lengthSqr() < 1.0E-10D) {
                    radialDir = verticalRadialDir;
                } else {
                    radialDir = radialDir.normalize();
                }

                double targetRadius = Mth.clamp(worldRadius,
                        accumulatedLength * 0.72D, accumulatedLength);
                Vec3 targetPoint = center.add(radialDir.scale(targetRadius));
                Vec3 pathError = targetPoint.subtract(points[i]);
                double lateralOffset = relative.dot(right);

                Vec3 stepVelocity = points[i].subtract(previous[i]);
                double stepSpeed = stepVelocity.length();
                double speedPerSecond = stepSpeed / Math.max(1.0E-6D, substepSeconds);
                Vec3 tangentDir = verticalTangentDir;
                if (stepSpeed > 1.0E-8D) {
                    Vec3 currentVelocityDir = stepVelocity.scale(1.0D / stepSpeed);
                    tangentDir = currentVelocityDir.lerp(verticalTangentDir, planeBlend);
                    if (tangentDir.lengthSqr() < 1.0E-10D) {
                        tangentDir = verticalTangentDir;
                    } else {
                        tangentDir = tangentDir.normalize();
                    }
                    double steer = Mth.clamp((0.52D * planeBlend) * weight
                            + 0.10D * taper * planeBlend, 0.0D, 0.78D);
                    Vec3 guided = stepVelocity.lerp(tangentDir.scale(stepSpeed), steer);
                    double guidedLength = guided.length();
                    if (guidedLength > 1.0E-8D) {
                        guided = guided.scale(stepSpeed / guidedLength);
                        previous[i] = points[i].subtract(guided);
                    }
                }

                double centripetalAccel = Math.min(1450.0D,
                        speedPerSecond * speedPerSecond / Math.max(0.25D, targetRadius));
                Vec3 acceleration = radialDir.scale(-centripetalAccel * weight)
                        .add(tangentDir.scale((80.0D + 560.0D * release)
                                * weight * planeBlend))
                        .add(pathError.scale(360.0D * weight * planeBlend))
                        .add(right.scale(-lateralOffset * 980.0D * weight * planeBlend))
                        .add(up.scale(-GRAVITY * weight * planeBlend));

                double accelLength = acceleration.length();
                if (accelLength > 1800.0D) {
                    acceleration = acceleration.scale(1800.0D / accelLength);
                }
                points[i] = points[i].add(acceleration.scale(substepSecondsSqr));
            }
        }

        private void predict(Vec3 root) {
            points[0] = root;
            previous[0] = root;
            for (int i = 1; i < POINTS; ++i) {
                Vec3 current = points[i];
                Vec3 velocity = current.subtract(previous[i])
                        .scale(substepVelocityRetention);
                double speed = velocity.length();
                double maximumStep = maximumVerletStep(i, substepSeconds);
                if (speed > maximumStep) {
                    velocity = velocity.scale(maximumStep / speed);
                }
                previous[i] = current;
                points[i] = current.add(velocity)
                        .add(0.0D, GRAVITY * substepSecondsSqr, 0.0D);
            }
        }

        private void applyPrecisionGuidance(Player player, Vec3 root, double rawProgress,
                                            boolean momentumCarry) {
            if (blueAttack) {
                blueGuide.apply(player, points, previous, attackDirection, rawProgress, substepSeconds);
                return;
            }
            SpinePrecisionGuide.apply(
                    trainerStylePrecision, player, points, previous, attackDirection, rawProgress,
                    precisionSwingSign, momentumCarry, substepSeconds, substepSecondsSqr,
                    REST_LENGTHS, 1.0D);
        }

        private void solveDistance(int a, int b, double rest, double compliance,
                                   double[] lambdas, int lambdaIndex, boolean minimumOnly) {
            Vec3 delta = points[b].subtract(points[a]);
            double distance = delta.length();
            if (distance < 1.0E-9D || (minimumOnly && distance >= rest)) {
                if (minimumOnly) {
                    lambdas[lambdaIndex] = 0.0D;
                }
                return;
            }
            double weightA = inverseMass(a);
            double weightB = inverseMass(b);
            double alpha = compliance / substepSecondsSqr;
            double constraint = distance - rest;
            double deltaLambda = (-constraint - alpha * lambdas[lambdaIndex])
                    / (weightA + weightB + alpha);
            lambdas[lambdaIndex] += deltaLambda;
            Vec3 direction = delta.scale(1.0D / distance);
            if (weightA > 0.0D) {
                points[a] = points[a].add(direction.scale(-weightA * deltaLambda));
            }
            if (weightB > 0.0D) {
                points[b] = points[b].add(direction.scale(weightB * deltaLambda));
            }
        }

        private void enforceHandleAxis(Vec3 root) {
            if (syncedHandleAxis.lengthSqr() < 1.0E-10D) {
                return;
            }
            Vec3 segment = points[1].subtract(root);
            double length = segment.length();
            if (length < 1.0E-9D) {
                return;
            }
            Vec3 axis = syncedHandleAxis.normalize();
            Vec3 direction = segment.scale(1.0D / length);
            double dot = Mth.clamp(direction.dot(axis), -1.0D, 1.0D);
            double minimumDot = Math.cos(HANDLE_ROOT_MAX_ANGLE);
            if (dot >= minimumDot) {
                return;
            }
            Vec3 tangent = direction.subtract(axis.scale(dot));
            if (tangent.lengthSqr() < 1.0E-10D) {
                tangent = Math.abs(axis.y) < 0.95D
                        ? axis.cross(new Vec3(0.0D, 1.0D, 0.0D))
                        : axis.cross(new Vec3(1.0D, 0.0D, 0.0D));
            }
            tangent = tangent.normalize();
            Vec3 clampedDirection = axis.scale(minimumDot)
                    .add(tangent.scale(Math.sin(HANDLE_ROOT_MAX_ANGLE)))
                    .normalize();
            points[1] = root.add(clampedDirection.scale(length));
        }

        private void enforceAntiFold() {
            for (int i = 1; i < SEGMENTS; ++i) {
                double adjacent = REST_LENGTHS[i - 1] + REST_LENGTHS[i];
                double taper = (i - 1.0D) / Math.max(1.0D, SEGMENTS - 2.0D);
                double minimumRatio = 0.9887D + 0.0088D * (1.0D - taper);
                minimumRatio = Mth.lerp(blueAttack && mode == LashMode.PRECISION && ageTicks <= precisionWindupTicks + precisionStrokeTicks ? 1.0D : livingStrength, minimumRatio, 0.925D);
                solveDistance(i - 1, i + 1, adjacent * minimumRatio,
                        BEND_COMPLIANCE, bendLambda, i - 1, true);
                resistJointFold(i, substepSecondsSqr);
            }
        }

        private void resistJointFold(int i, double dtSquared) {
            Vec3 left = points[i].subtract(points[i - 1]);
            Vec3 right = points[i + 1].subtract(points[i]);
            double a = left.length(), b = right.length();
            if (a < 1.0E-8D || b < 1.0E-8D) return;
            Vec3 u = left.scale(1.0D / a), v = right.scale(1.0D / b);
            double dot = Mth.clamp(u.dot(v), -1.0D, 1.0D);
            double angle = Math.acos(dot);
            double threshold = Math.toRadians(Mth.lerp(blueAttack && mode == LashMode.PRECISION && ageTicks <= precisionWindupTicks + precisionStrokeTicks ? 1.0D : livingStrength, 20.0D, 49.0D));
            if (angle <= threshold) return;
            double sin = Math.sqrt(Math.max(0.0D, 1.0D - dot * dot));
            Vec3 ga, gc;
            if (sin > 1.0E-5D) {
                ga = v.subtract(u.scale(dot)).scale(1.0D / (a * sin));
                gc = u.subtract(v.scale(dot)).scale(-1.0D / (b * sin));
            } else {
                Vec3 ref = Math.abs(u.y) < 0.9D ? new Vec3(0, 1, 0) : new Vec3(1, 0, 0);
                Vec3 tangent = ref.subtract(u.scale(ref.dot(u))).normalize();
                ga = tangent.scale(1.0D / a);
                gc = tangent.scale(-1.0D / b);
            }
            Vec3 gb = ga.add(gc).scale(-1.0D);
            double wa = inverseMass(i - 1), wb = inverseMass(i), wc = inverseMass(i + 1);
            double excess = angle - threshold;
            double ramp = Math.min(1.0D, excess / Math.toRadians(35.0D));
            double compliance = 0.002D / (1.0D + 63.0D * ramp * ramp);
            double denom = wa * ga.lengthSqr() + wb * gb.lengthSqr() + wc * gc.lengthSqr()
                    + compliance / Math.max(dtSquared, 1.0E-12D);
            if (denom < 1.0E-12D) return;
            double impulse = -excess / denom;
            double maxMove = Math.min(a, b) * 0.035D;
            double maxGradient = Math.max(wa * ga.length(), Math.max(wb * gb.length(), wc * gc.length()));
            if (maxGradient > 1.0E-12D) impulse = Math.max(impulse, -maxMove / maxGradient);
            points[i - 1] = points[i - 1].add(ga.scale(wa * impulse));
            points[i] = points[i].add(gb.scale(wb * impulse));
            points[i + 1] = points[i + 1].add(gc.scale(wc * impulse));
        }

        private void enforceHandleBendZone() {
            int reinforced = Math.min(HANDLE_BEND_SEGMENTS, SEGMENTS - 1);
            for (int i = 1; i <= reinforced; ++i) {
                double adjacent = REST_LENGTHS[i - 1] + REST_LENGTHS[i];
                double t = (i - 1.0D) / Math.max(1.0D, reinforced - 1.0D);
                double baseMinimumRatio = Mth.lerp(t, 0.99875D, 0.99125D);

                double minimumRatio = 1.0D
                        - (1.0D - baseMinimumRatio) / HANDLE_BEND_STIFFNESS_MULTIPLIER;
                enforceMinimumSpan(i - 1, i + 1, adjacent * minimumRatio);
            }
        }

        private void enforceHandleContinuity() {

            int[] checkpoints = {3, 4, 6, 8, 12, 16};
            double[] ratios = {0.70D, 0.58D, 0.50D, 0.42D, 0.36D, 0.32D};
            double accumulated = 0.0D;
            int next = 0;
            for (int i = 0; i < Math.min(HANDLE_BEND_SEGMENTS, SEGMENTS); ++i) {
                accumulated += REST_LENGTHS[i];
                int count = i + 1;
                if (next < checkpoints.length && count == checkpoints[next]) {
                    enforceMinimumSpan(0, count, accumulated * ratios[next]);
                    ++next;
                }
            }
        }

        private void enforceMinimumSpan(int a, int b, double minimumSpan) {
            Vec3 delta = points[b].subtract(points[a]);
            double distance = delta.length();
            if (distance >= minimumSpan) {
                return;
            }
            Vec3 direction;
            if (distance < 1.0E-8D) {
                direction = b > 1 ? points[b - 1].subtract(points[a]) : new Vec3(0.0D, -1.0D, 0.0D);
                if (direction.lengthSqr() < 1.0E-10D) {
                    direction = new Vec3(0.0D, -1.0D, 0.0D);
                }
                direction = direction.normalize();
            } else {
                direction = delta.scale(1.0D / distance);
            }
            double weightA = inverseMass(a);
            double weightB = inverseMass(b);
            double totalWeight = weightA + weightB;
            if (totalWeight <= 0.0D) {
                return;
            }
            Vec3 correction = direction.scale(minimumSpan - distance);
            if (weightA > 0.0D) {
                points[a] = points[a].add(correction.scale(-weightA / totalWeight));
            }
            if (weightB > 0.0D) {
                points[b] = points[b].add(correction.scale(weightB / totalWeight));
            }
        }

        private void enforceMaximumStretch() {

            for (int i = 0; i < SEGMENTS; ++i) {
                Vec3 delta = points[i + 1].subtract(points[i]);
                double distance = delta.length();
                double maximum = REST_LENGTHS[i] * MAX_SEGMENT_STRETCH;
                if (distance <= maximum || distance < 1.0E-9D) {
                    continue;
                }
                double weightA = inverseMass(i);
                double weightB = inverseMass(i + 1);
                double totalWeight = weightA + weightB;
                Vec3 correction = delta.scale((distance - maximum) / distance);
                if (weightA > 0.0D) {
                    points[i] = points[i].add(correction.scale(weightA / totalWeight));
                }
                if (weightB > 0.0D) {
                    points[i + 1] = points[i + 1]
                            .subtract(correction.scale(weightB / totalWeight));
                }
            }
        }

        private void solveSelfCollision() {
            double minimum = SELF_COLLISION_DISTANCE;
            double minimumSqr = minimum * minimum;
            for (int i = 1; i < POINTS; ++i) {
                Vec3 a = points[i];
                for (int j = i + 3; j < POINTS; ++j) {
                    Vec3 b = points[j];

                    double dx = b.x - a.x;
                    if (Math.abs(dx) >= minimum) continue;
                    double dy = b.y - a.y;
                    if (Math.abs(dy) >= minimum) continue;
                    double dz = b.z - a.z;
                    if (Math.abs(dz) >= minimum) continue;
                    double distanceSqr = dx * dx + dy * dy + dz * dz;
                    if (distanceSqr >= minimumSqr || distanceSqr < 1.0E-12D) {
                        continue;
                    }
                    double distance = Math.sqrt(distanceSqr);
                    double weightA = inverseMass(i);
                    double weightB = inverseMass(j);
                    double totalWeight = weightA + weightB;
                    if (totalWeight <= 0.0D) {
                        continue;
                    }
                    double scale = (minimum - distance) / distance;
                    Vec3 correction = new Vec3(dx * scale, dy * scale, dz * scale);
                    points[i] = points[i].add(correction.scale(-weightA / totalWeight));
                    points[j] = points[j].add(correction.scale(weightB / totalWeight));
                    a = points[i];
                }
            }
        }
    }

    private static void depenetrateFromBlocks(ServerLevel level, Vec3[] points, Vec3[] previous,
                                              WhipBlockCollision.TickCache blockTickCache) {
        for (int i = 1; i < POINTS; ++i) {
            for (int pass = 0; pass < DEPENETRATION_PASSES; ++pass) {
                Vec3 push = nearestDepenetration(
                        level, points[i], COLLISION_RADIUS, blockTickCache);
                if (push == null || push.lengthSqr() < 1.0E-14D) {
                    break;
                }

                Vec3 oldPoint = points[i];
                Vec3 corrected = oldPoint.add(push);
                Vec3 velocity = oldPoint.subtract(previous[i]);
                Vec3 normal = push.normalize();
                double normalVelocity = velocity.dot(normal);

                if (normalVelocity < 0.0D) {
                    velocity = velocity.subtract(normal.scale(normalVelocity));
                }
                points[i] = corrected;
                previous[i] = corrected.subtract(velocity);
            }
        }
    }

    private static Vec3 nearestDepenetration(ServerLevel level, Vec3 point, double radius,
                                              WhipBlockCollision.TickCache blockTickCache) {
        int minX = Mth.floor(point.x - radius);
        int minY = Mth.floor(point.y - radius);
        int minZ = Mth.floor(point.z - radius);
        int maxX = Mth.floor(point.x + radius);
        int maxY = Mth.floor(point.y + radius);
        int maxZ = Mth.floor(point.z + radius);

        List<AABB> solids = new ArrayList<>();
        for (BlockPos pos : BlockPos.betweenClosed(minX, minY, minZ, maxX, maxY, maxZ)) {
            for (AABB world : blockTickCache.collisionBoxes(level, pos)) {
                solids.add(world.inflate(radius));
            }
        }

        List<Vec3> candidates = new ArrayList<>();
        for (AABB box : solids) {
            if (!box.contains(point)) {
                continue;
            }
            candidates.add(new Vec3(box.minX - point.x - DEPENETRATION_EPSILON, 0.0D, 0.0D));
            candidates.add(new Vec3(box.maxX - point.x + DEPENETRATION_EPSILON, 0.0D, 0.0D));
            candidates.add(new Vec3(0.0D, box.minY - point.y - DEPENETRATION_EPSILON, 0.0D));
            candidates.add(new Vec3(0.0D, box.maxY - point.y + DEPENETRATION_EPSILON, 0.0D));
            candidates.add(new Vec3(0.0D, 0.0D, box.minZ - point.z - DEPENETRATION_EPSILON));
            candidates.add(new Vec3(0.0D, 0.0D, box.maxZ - point.z + DEPENETRATION_EPSILON));
        }
        if (candidates.isEmpty()) {
            return null;
        }

        Vec3 best = null;
        int bestOverlapCount = Integer.MAX_VALUE;
        double bestDistanceSqr = Double.MAX_VALUE;
        for (Vec3 candidate : candidates) {
            Vec3 moved = point.add(candidate);
            int overlaps = 0;
            for (AABB box : solids) {
                if (box.contains(moved)) {
                    overlaps++;
                }
            }
            double distanceSqr = candidate.lengthSqr();
            if (overlaps < bestOverlapCount
                    || (overlaps == bestOverlapCount && distanceSqr < bestDistanceSqr)) {
                bestOverlapCount = overlaps;
                bestDistanceSqr = distanceSqr;
                best = candidate;
            }
        }
        return best;
    }

    private record HeadImpact(Entity target, Vec3 position, double time, BlockHitResult block) {}

    private static Vec3 headCenter(Vec3[] pose, double scale) {
        Vec3 joint = pose[POINTS - 2];
        Vec3 direction = pose[POINTS - 1].subtract(joint).normalize();
        return joint.add(direction.scale(HEAD_CENTER_FROM_LAST_JOINT * scale));
    }

    private static HeadImpact findHeadImpact(ServerLevel level, Player owner,
                                             Vec3[] before, Vec3[] after, double tipScale,
                                             TickEntityQueryCache queries) {
        Vec3 from = headCenter(before, tipScale);
        Vec3 to = headCenter(after, tipScale);
        if (!finite(from) || !finite(to)) return null;
        double radius = HEAD_HALF_SIZE * tipScale;
        AABB swept = new AABB(from, to).inflate(radius + 0.006D);
        HeadImpact best = null;
        for (Entity target : queries.living(level, owner, swept)) {
            if (!WhipEntityTargeting.canContact(owner, target)
                    || SummonFramework.isFriendly(owner, target)) continue;
            LivingEntity parent = WhipEntityTargeting.livingParent(target);
            if (parent != null && WhipFriendlySupport.classify(level, owner, parent).friendly()) continue;
            if (!overlapsInclusive(swept, target.getBoundingBox())) continue;
            double time = segmentAabbEntry(from, to, target.getBoundingBox().inflate(radius));
            if (!Double.isFinite(time)) continue;
            Vec3 contact = from.lerp(to, time);
            // Same 15-degree crosshair gate as ordinary whip attacks for non-hostiles.
            if (!WhipEntityTargeting.mayDamageAtContact(owner, target, contact)) continue;
            if (best == null || time < best.time()) best = new HeadImpact(target, contact, time, null);
        }
        return best;
    }

    /** Continuous swept skull-volume contact against actual block collision shapes. */
    private static HeadImpact findHeadBlockImpact(ServerLevel level, Vec3[] before, Vec3[] after,
                                                  double scale, WhipBlockCollision.TickCache cache) {
        Vec3 from = headCenter(before, scale), to = headCenter(after, scale);
        if (!finite(from) || !finite(to)) return null;
        double radius = HEAD_HALF_SIZE * scale;
        AABB swept = new AABB(from, to).inflate(radius + 0.001D);
        int minX = Mth.floor(swept.minX), minY = Mth.floor(swept.minY), minZ = Mth.floor(swept.minZ);
        int maxX = Mth.floor(swept.maxX), maxY = Mth.floor(swept.maxY), maxZ = Mth.floor(swept.maxZ);
        if ((long)(maxX - minX + 1) * (maxY - minY + 1) * (maxZ - minZ + 1) > 4096L) return null;
        HeadImpact best = null;
        for (BlockPos pos : BlockPos.betweenClosed(minX, minY, minZ, maxX, maxY, maxZ)) {
            for (AABB box : cache.collisionBoxes(level, pos)) {
                double time = segmentAabbEntry(from, to, box.inflate(radius));
                if (!Double.isFinite(time) || (best != null && time >= best.time())) continue;
                Vec3 center = from.lerp(to, time);
                Vec3 surface = new Vec3(Mth.clamp(center.x, box.minX, box.maxX),
                        Mth.clamp(center.y, box.minY, box.maxY), Mth.clamp(center.z, box.minZ, box.maxZ));
                Vec3 normal = center.subtract(surface);
                if (normal.lengthSqr() < 1.0E-10D) normal = from.subtract(to);
                Direction face = Direction.getNearest((float)normal.x, (float)normal.y, (float)normal.z);
                best = new HeadImpact(null, center, time, new BlockHitResult(surface, face, pos.immutable(), false));
            }
        }
        return best;
    }

    /** Invoke the vanilla skull impact directly; never spawn a second flying projectile. */
    private static final class WhipSkullImpact extends WitherSkull {
        WhipSkullImpact(ServerLevel level, Player owner, boolean dangerous) {
            super(level, owner, 0.0D, 0.0D, 0.0D);
            setDangerous(dangerous);
        }

        void impact(HeadImpact hit) {
            setPos(hit.position().x, hit.position().y, hit.position().z);
            // Vanilla handles the damage source, kill healing, difficulty-based Wither II,
            // explosion power, sound/particles, block interaction and removal.
            if (hit.block() != null) super.onHit(hit.block());
            else super.onHit(new EntityHitResult(hit.target(), hit.position()));
        }
    }

    private static ProjectileContact findTipLivingImpact(ServerLevel level, Player player,
                                             Vec3 beforeStart, Vec3 beforeTip,
                                             Vec3 afterStart, Vec3 afterTip,
                                             double tipScale,
                                             TickEntityQueryCache entityQueries) {
        double radius = SEGMENT_COLLIDER_RADIUS[SEGMENTS - 1] * Math.max(1.0D, tipScale);
        AABB search = new AABB(beforeStart, beforeTip).minmax(new AABB(afterStart, afterTip))
                .inflate(radius + 0.25D);
        SegmentProjectileCollider tipProjectile = new SegmentProjectileCollider(
                SEGMENTS - 1, beforeStart, beforeTip, afterStart, afterTip, radius);
        ProjectileContact best = null;
        for (Entity living : entityQueries.living(level, player, search)) {
            if (!WhipEntityTargeting.canContact(player, living)) {
                continue;
            }
            AABB targetBox = living.getBoundingBox();
            if (!targetBox.intersects(search)) {
                continue;
            }
            ProjectileContact contact = tipProjectile.findContact(targetBox);
            if (contact != null
                    && WhipEntityTargeting.mayDamageAtContact(player, living, contact.contact())
                    && (best == null || contact.score < best.score)) {
                best = contact;
            }
        }
        return best;
    }

    private static ProjectileBatch buildProjectileBatch(Vec3[] before, Vec3[] after,
                                                         double tipScale) {
        SegmentProjectileCollider[] colliders = new SegmentProjectileCollider[SEGMENTS];
        AABB[] segmentSweeps = new AABB[SEGMENTS];
        double maxRadius = Math.max(MAX_SEGMENT_COLLIDER_RADIUS,
                SEGMENT_COLLIDER_RADIUS[SEGMENTS - 1] * tipScale);
        for (int i = 0; i < SEGMENTS; ++i) {
            double radius = SEGMENT_COLLIDER_RADIUS[i]
                    * (i == SEGMENTS - 1 ? tipScale : 1.0D);
            colliders[i] = new SegmentProjectileCollider(
                    i, before[i], before[i + 1], after[i], after[i + 1], radius);
            segmentSweeps[i] = new AABB(before[i], before[i + 1])
                    .minmax(new AABB(after[i], after[i + 1]))
                    .inflate(radius + 0.006D);
        }
        AABB core = sweptBounds(before, after);
        return new ProjectileBatch(colliders, segmentSweeps, core.inflate(maxRadius));
    }

    private static List<Strike> findProjectileContacts(ServerLevel level, Player player,
                                                       ProjectileBatch batch,
                                                       Set<UUID> alreadyContacted,
                                                       TickEntityQueryCache entityQueries) {
        AABB search = batch.livingSearch();
        List<Strike> strikes = new ArrayList<>();
        for (Entity candidate : entityQueries.living(level, player, search)) {
            if (!WhipEntityTargeting.canContact(player, candidate)
                    || alreadyContacted.contains(WhipEntityTargeting.contactKey(candidate))) {
                continue;
            }
            AABB targetBox = candidate.getBoundingBox();
            if (!targetBox.intersects(search)) {
                continue;
            }
            ProjectileContact best = null;
            int bestSegment = -1;
            for (int i = 0; i < SEGMENTS; ++i) {

                if (!overlapsInclusive(batch.segmentSweeps()[i], targetBox)) {
                    continue;
                }
                ProjectileContact contact = batch.colliders()[i].findContact(targetBox);
                if (contact == null) {
                    continue;
                }
                if (best == null || contact.score < best.score) {
                    best = contact;
                    bestSegment = i;
                    if (best.score <= 0.0D) {
                        break;
                    }
                }
            }
            if (best != null && WhipEntityTargeting.mayDamageAtContact(player, candidate, best.contact())) {
                strikes.add(new Strike(candidate, best.contact, bestSegment, best.score));
            }
        }

        strikes.sort(java.util.Comparator.comparingDouble(Strike::score));
        Set<UUID> uniqueContactTargets = new HashSet<>();
        strikes.removeIf(strike -> !uniqueContactTargets.add(WhipEntityTargeting.contactKey(strike.target())));
        return strikes;
    }

    private record ProjectileBatch(SegmentProjectileCollider[] colliders,
                                   AABB[] segmentSweeps,
                                   AABB livingSearch) {}

    private record SegmentProjectileCollider(int segmentIndex,
                                             Vec3 beforeStart, Vec3 beforeEnd,
                                             Vec3 afterStart, Vec3 afterEnd,
                                             double radius) {
        private static final double[] MATERIAL_SAMPLES = {
                0.0D, 0.125D, 0.25D, 0.375D, 0.50D,
                0.625D, 0.75D, 0.875D, 1.0D
        };

        double averageMaterialSpeed(double dtSeconds) {
            double dt = Math.max(1.0E-6D, dtSeconds);
            double startSpeed = beforeStart.distanceTo(afterStart) / dt;
            double endSpeed = beforeEnd.distanceTo(afterEnd) / dt;
            return (startSpeed + endSpeed) * 0.5D;
        }

        ProjectileContact findContact(AABB target) {
            AABB swept = new AABB(beforeStart, beforeEnd)
                    .minmax(new AABB(afterStart, afterEnd))
                    .inflate(radius + 0.006D);
            if (!overlapsInclusive(swept, target)) {
                return null;
            }
            AABB expanded = target.inflate(radius + 0.006D);
            ProjectileContact best = null;

            double beforeEntry = segmentAabbEntry(beforeStart, beforeEnd, expanded);
            if (Double.isFinite(beforeEntry)) {
                Vec3 contact = beforeStart.lerp(beforeEnd, beforeEntry);
                return new ProjectileContact(beforeStart, contact, 0.0D);
            }
            double currentEntry = segmentAabbEntry(afterStart, afterEnd, expanded);
            if (Double.isFinite(currentEntry)) {
                Vec3 contact = afterStart.lerp(afterEnd, currentEntry);
                ProjectileContact current = new ProjectileContact(afterStart, contact, 1.0D);
                if (best == null || current.score < best.score) {
                    best = current;
                }
            }

            for (double sample : MATERIAL_SAMPLES) {
                Vec3 from = beforeStart.lerp(beforeEnd, sample);
                Vec3 to = afterStart.lerp(afterEnd, sample);
                double entry = segmentAabbEntry(from, to, expanded);
                if (!Double.isFinite(entry)) {
                    continue;
                }
                Vec3 contact = from.lerp(to, entry);
                if (entry <= 0.0D) {
                    return new ProjectileContact(from, contact, 0.0D);
                }
                if (best == null || entry < best.score) {
                    best = new ProjectileContact(from, contact, entry);
                }
            }

            double endpointTravel = Math.max(
                    beforeStart.distanceTo(afterStart), beforeEnd.distanceTo(afterEnd));
            double sliceSpacing = Math.max(0.035D, radius * 0.85D);
            int temporalSlices = Mth.clamp((int)Math.ceil(endpointTravel / sliceSpacing), 1, 10);
            for (int slice = 1; slice < temporalSlices; ++slice) {
                double t = slice / (double)temporalSlices;
                if (best != null && best.score <= t) {
                    break;
                }
                Vec3 start = beforeStart.lerp(afterStart, t);
                Vec3 end = beforeEnd.lerp(afterEnd, t);
                double entry = segmentAabbEntry(start, end, expanded);
                if (!Double.isFinite(entry)) {
                    continue;
                }
                Vec3 contact = start.lerp(end, entry);
                if (best == null || t < best.score) {
                    best = new ProjectileContact(start, contact, t);
                }
            }
            return best;
        }
    }

    private record ProjectileContact(Vec3 traceStart, Vec3 contact, double score) {}

    private static AABB sweptBounds(Vec3[] before, Vec3[] after) {
        double minX = Double.POSITIVE_INFINITY;
        double minY = Double.POSITIVE_INFINITY;
        double minZ = Double.POSITIVE_INFINITY;
        double maxX = Double.NEGATIVE_INFINITY;
        double maxY = Double.NEGATIVE_INFINITY;
        double maxZ = Double.NEGATIVE_INFINITY;
        for (int i = 0; i < POINTS; ++i) {
            minX = Math.min(minX, Math.min(before[i].x, after[i].x));
            minY = Math.min(minY, Math.min(before[i].y, after[i].y));
            minZ = Math.min(minZ, Math.min(before[i].z, after[i].z));
            maxX = Math.max(maxX, Math.max(before[i].x, after[i].x));
            maxY = Math.max(maxY, Math.max(before[i].y, after[i].y));
            maxZ = Math.max(maxZ, Math.max(before[i].z, after[i].z));
        }
        return new AABB(minX, minY, minZ, maxX, maxY, maxZ);
    }

    private static boolean overlapsInclusive(AABB a, AABB b) {
        return a.maxX >= b.minX && a.minX <= b.maxX
                && a.maxY >= b.minY && a.minY <= b.maxY
                && a.maxZ >= b.minZ && a.minZ <= b.maxZ;
    }

    private static double segmentAabbEntry(Vec3 start, Vec3 end, AABB box) {
        double[] range = {0.0D, 1.0D};
        Vec3 delta = end.subtract(start);
        if (!clipAxis(start.x, delta.x, box.minX, box.maxX, range)
                || !clipAxis(start.y, delta.y, box.minY, box.maxY, range)
                || !clipAxis(start.z, delta.z, box.minZ, box.maxZ, range)) {
            return Double.NaN;
        }
        return range[0];
    }

    private static boolean clipAxis(double start, double delta, double minimum, double maximum,
                                    double[] range) {
        if (Math.abs(delta) < 1.0E-10D) {
            return start >= minimum && start <= maximum;
        }
        double first = (minimum - start) / delta;
        double second = (maximum - start) / delta;
        if (first > second) {
            double swap = first;
            first = second;
            second = swap;
        }
        range[0] = Math.max(range[0], first);
        range[1] = Math.min(range[1], second);
        return range[0] <= range[1];
    }

    private static Vec3 resolveShockwaveOrigin(ServerLevel level, Vec3 impact) {
        double surface = findWhipRippleSurfaceY(level, Mth.floor(impact.x), Mth.floor(impact.z),
                impact.y, false);
        if (Double.isNaN(surface)) {
            int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                    Mth.floor(impact.x), Mth.floor(impact.z));
            if (top > level.getMinBuildHeight() && top < level.getMaxBuildHeight()) {
                surface = top;
            }
        }
        return Double.isNaN(surface) ? impact : new Vec3(impact.x, surface, impact.z);
    }

    private static void startWhipShockwave(ServerLevel level, Player owner,
                                           Vec3 impact, float impactDamage) {

        Vec3 origin = resolveShockwaveOrigin(level, impact);
        long seed = owner.getUUID().getMostSignificantBits()
                ^ Long.rotateLeft(owner.getUUID().getLeastSignificantBits(), 19)
                ^ level.getGameTime() * 0x9E3779B97F4A7C15L;
        int surfaceY = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                Mth.floor(origin.x), Mth.floor(origin.z));
        BlockPos skyProbe = BlockPos.containing(origin.x, origin.y + 1.0D, origin.z);
        boolean preferHeightmap = level.canSeeSky(skyProbe)
                || Math.abs(surfaceY - origin.y) <= 3.0D;
        ACTIVE_SHOCKWAVES.add(new WhipShockwavePulse(
                level, owner.getUUID(), level.getGameTime(), origin,
                impactDamage, preferHeightmap));
        WitherWhipNetwork.sendShockwave(level, origin, seed);
        var landingSound = (((level.getGameTime() + owner.getId()) & 1L) == 0L)
                ? ModSounds.LANDING_QUAKE_1.get() : ModSounds.LANDING_QUAKE_2.get();

        level.gameEvent(owner, GameEvent.HIT_GROUND, origin);
        level.playSound(null, origin.x, origin.y, origin.z, landingSound,
                SoundSource.PLAYERS, 32.0F, 1.0F);
        level.playSound(null, BlockPos.containing(origin), ModSounds.SHOCKWAVE.get(),
                SoundSource.PLAYERS, 0.75F, 1.12F);
    }

    private static void tickWhipShockwaves() {
        Iterator<WhipShockwavePulse> iterator = ACTIVE_SHOCKWAVES.iterator();
        while (iterator.hasNext()) {
            WhipShockwavePulse pulse = iterator.next();
            ServerLevel level = pulse.level;
            Entity ownerRaw = level.getEntity(pulse.ownerId);
            if (!(ownerRaw instanceof Player owner) || !owner.isAlive()) {
                iterator.remove();
                continue;
            }

            double age = level.getGameTime() - pulse.startGameTime;
            double maxAge = WHIP_RIPPLE_RADIUS * WHIP_RIPPLE_TICKS_PER_BLOCK
                    + WHIP_RIPPLE_WIDTH_TICKS + 1.0D;
            if (age > maxAge) {
                iterator.remove();
                continue;
            }

            double currentOuter = Math.min(WHIP_RIPPLE_RADIUS,
                    Math.max(0.0D, age / WHIP_RIPPLE_TICKS_PER_BLOCK + 0.5D));
            AABB area = new AABB(
                    pulse.impact.x - currentOuter - 2.0D, level.getMinBuildHeight(),
                    pulse.impact.z - currentOuter - 2.0D,
                    pulse.impact.x + currentOuter + 2.0D, level.getMaxBuildHeight(),
                    pulse.impact.z + currentOuter + 2.0D);
            for (LivingEntity victim : level.getEntitiesOfClass(LivingEntity.class, area,
                    living -> living.isAlive() && !isOwnerFriendly(owner, living))) {
                if (pulse.hitEntityIds.contains(victim.getId())) {
                    continue;
                }
                double dx = victim.getX() - pulse.impact.x;
                double dz = victim.getZ() - pulse.impact.z;
                double distance = Math.sqrt(dx * dx + dz * dz);
                if (distance > WHIP_RIPPLE_RADIUS) {
                    continue;
                }
                double startDelay = Math.max(0.0D, distance - 0.5D)
                        * WHIP_RIPPLE_TICKS_PER_BLOCK;
                double endDelay = startDelay + WHIP_RIPPLE_WIDTH_TICKS;
                if (age < startDelay || age - 1.0D > endDelay) {
                    continue;
                }

                double surfaceY = findWhipRippleSurfaceY(
                        level, Mth.floor(victim.getX()), Mth.floor(victim.getZ()),
                        pulse.impact.y, pulse.preferHeightmap);
                if (Double.isNaN(surfaceY)) {
                    continue;
                }
                double feetAboveSurface = victim.getY() - surfaceY;
                if (feetAboveSurface < -0.20D
                        || feetAboveSurface > WHIP_RIPPLE_HEIGHT + 0.03D) {
                    continue;
                }

                pulse.hitEntityIds.add(victim.getId());
                victim.hurt(ModDamageTypes.royalSlimeWhip(owner), pulse.damage);
            }
        }
    }

    private static boolean isOwnerFriendly(Player owner, LivingEntity target) {
        return SummonFramework.isFriendly(owner, target);
    }

    private static double findWhipRippleSurfaceY(ServerLevel level, int x, int z,
                                                  double landingY, boolean preferHeightmap) {
        BlockPos.MutableBlockPos probe = new BlockPos.MutableBlockPos(x, Mth.floor(landingY), z);
        if (!level.hasChunkAt(probe)) {
            return Double.NaN;
        }
        if (preferHeightmap) {
            int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) - 1;
            if (y >= level.getMinBuildHeight() && y < level.getMaxBuildHeight() - 1) {
                probe.set(x, y, z);
                BlockState state = level.getBlockState(probe);
                BlockState above = level.getBlockState(probe.above());
                if (isWhipRippleSurface(state, above)) {
                    return y + 1.0D;
                }
            }
        }

        int centerY = Mth.floor(landingY) - 1;
        int minY = Math.max(level.getMinBuildHeight(), centerY - 14);
        int maxY = Math.min(level.getMaxBuildHeight() - 2, centerY + 5);
        double bestY = Double.NaN;
        double bestDistance = Double.POSITIVE_INFINITY;
        for (int y = minY; y <= maxY; ++y) {
            probe.set(x, y, z);
            BlockState state = level.getBlockState(probe);
            BlockState above = level.getBlockState(probe.above());
            if (!isWhipRippleSurface(state, above)) {
                continue;
            }
            double surfaceY = y + 1.0D;
            double d = Math.abs(surfaceY - landingY);
            if (d < bestDistance) {
                bestDistance = d;
                bestY = surfaceY;
            }
        }
        return bestY;
    }

    private static boolean isWhipRippleSurface(BlockState state, BlockState above) {
        return !state.isAir() && state.canOcclude() && !above.canOcclude();
    }

    private static void grantAttackSpeedStack(Player owner) {
        if (!(owner instanceof ServerPlayer player)
                || WhipHandUtil.usableHand(player, ModItems.WITHER_WHIP.get()) == null) {
            return;
        }
        AttributeInstance attackSpeed = player.getAttribute(Attributes.ATTACK_SPEED);
        if (attackSpeed == null) {
            return;
        }
        AttackSpeedStackState state = ATTACK_SPEED_STACKS.computeIfAbsent(
                player.getUUID(), ignored -> new AttackSpeedStackState());
        state.stacks = Math.min(ATTACK_SPEED_MAX_STACKS, state.stacks + 1);
        state.ticksRemaining = ATTACK_SPEED_STACK_DURATION_TICKS * state.stacks;
        attackSpeed.removeModifier(WHIP_ATTACK_SPEED_STACK_ID);
        attackSpeed.addTransientModifier(new AttributeModifier(WHIP_ATTACK_SPEED_STACK_ID, "better_whips.whip_attack_speed_stack_id", 
                ATTACK_SPEED_PER_STACK * state.stacks,
                AttributeModifier.Operation.MULTIPLY_TOTAL));
        com.betterwhips.network.WitherWhipNetwork.sendAttackSpeedStacks(player, state.stacks);
    }

    private static void tickAttackSpeedStacks(TickEvent.ServerTickEvent event) {
        Iterator<Map.Entry<UUID, AttackSpeedStackState>> iterator =
                ATTACK_SPEED_STACKS.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<UUID, AttackSpeedStackState> entry = iterator.next();
            ServerPlayer player = event.getServer().getPlayerList().getPlayer(entry.getKey());
            if (player == null) {
                iterator.remove();
                continue;
            }
            AttributeInstance attackSpeed = player.getAttribute(Attributes.ATTACK_SPEED);
            AttackSpeedStackState state = entry.getValue();
            if (WhipHandUtil.usableHand(player, ModItems.WITHER_WHIP.get()) == null
                    || --state.ticksRemaining <= 0) {
                if (attackSpeed != null) {
                    attackSpeed.removeModifier(WHIP_ATTACK_SPEED_STACK_ID);
                }
                com.betterwhips.network.WitherWhipNetwork.sendAttackSpeedStacks(player, 0);
                iterator.remove();
            }
        }
    }

    private static final class AttackSpeedStackState {
        private int stacks;
        private int ticksRemaining;
    }

    private static boolean damage(ServerLevel level, Player owner,
                                  Entity target, Vec3 contact, float damageAmount) {
        if (!WhipEntityTargeting.mayDamageAtContact(owner, target, contact)) {
            return false;
        }
        if (target instanceof LivingEntity living) {
            return damage(level, owner, living, contact, damageAmount);
        }
        ItemStack weapon = WhipHandUtil.stackFor(owner, ModItems.WITHER_WHIP.get());
        DamageSource source = new DamageSource(owner.level().registryAccess()
                .registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(DamageTypes.WITHER), owner, owner);
        LivingEntity parent = WhipEntityTargeting.livingParent(target);
        Vec3 motionBefore = parent == null ? Vec3.ZERO : parent.getDeltaMovement();
        boolean damaged = WhipEntityTargeting.hurtNonLiving(
                level, owner, target, source, weapon, damageAmount);
        if (damaged && parent != null) {
            applyWither(owner, parent);
            float knockback = WhipEnchantmentCompat.modifyKnockback(level, weapon, parent, source, 0.40F);
            parent.setDeltaMovement(motionBefore);
            if (knockback > 0.0F) parent.knockback(knockback,
                    owner.getX() - parent.getX(), owner.getZ() - parent.getZ());
            parent.hurtMarked = true;
        }
        return damaged;
    }

    private static void spawnWitherHitParticles(ServerLevel level, Vec3 contact) {
        level.sendParticles(new ItemParticleOption(ParticleTypes.ITEM,
                new ItemStack(Items.WITHER_SKELETON_SKULL)), contact.x, contact.y,
                contact.z, 12, 0.10D, 0.10D, 0.10D, 0.07D);
        // Vanilla entity-effect particles use the velocity fields as RGB when count is zero.
        // Distribute the Wither effect color (0x352A27) over a compact spherical splash.
        for (int i = 0; i < 16; i++) {
            double y = 1.0D - 2.0D * (i + 0.5D) / 16.0D;
            double angle = i * 2.399963229728653D + level.random.nextDouble() * 0.25D;
            double r = Math.sqrt(1.0D - y * y);
            double distance = 0.12D + level.random.nextDouble() * 0.28D;
            double x = contact.x + Math.cos(angle) * r * distance;
            double z = contact.z + Math.sin(angle) * r * distance;
            double py = contact.y + y * distance;
            level.sendParticles(ParticleTypes.ENTITY_EFFECT, x, py, z, 0,
                    53.0D / 255.0D, 42.0D / 255.0D, 39.0D / 255.0D, 1.0D);
        }
    }

    private static void applyWither(Player owner, LivingEntity target) {
        // Amplifier 0 = Wither I; 200 game ticks = 10 seconds at 20 TPS.
        target.addEffect(new MobEffectInstance(MobEffects.WITHER,
                WitherWhipItem.WITHER_EFFECT_TICKS, 0), owner);
    }

    private static boolean damage(ServerLevel level, Player owner,
                                  LivingEntity target, Vec3 contact, float damageAmount) {
        ItemStack weapon = WhipHandUtil.stackFor(owner, ModItems.WITHER_WHIP.get());
        DamageSource source = new DamageSource(owner.level().registryAccess()
                .registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(DamageTypes.WITHER), owner, owner);

        WhipFriendlySupport.Resolution friendly =
                WhipFriendlySupport.classify(level, owner, target);
        if (friendly.friendly()) return false;

        float enchantedDamage = WhipEnchantmentCompat.modifyDamage(
                level, weapon, target, source, damageAmount);
        float knockback = WhipEnchantmentCompat.modifyKnockback(
                level, weapon, target, source, 0.40F);

        float beforeDamage = target.getHealth() + target.getAbsorptionAmount();
        Vec3 motionBefore = target.getDeltaMovement();
        boolean damaged = WhipAttackCompat.hurt(owner, target, weapon, source, enchantedDamage);
        if (!damaged) {
            return false;
        }


        applyWither(owner, target);
        WhipEnchantmentCompat.doPostAttackEffectsWithItemSource(level, target, source, weapon);
        target.setDeltaMovement(motionBefore);
        if (knockback > 0.0F) {
            target.knockback(knockback, owner.getX() - target.getX(), owner.getZ() - target.getZ());
        }
        target.hurtMarked = true;
        WhipDamageDebug.record(owner, Math.max(0.0F, beforeDamage
                - (target.getHealth() + target.getAbsorptionAmount())));
        return true;
    }

    private static final class WhipShockwavePulse {
        final ServerLevel level;
        final UUID ownerId;
        final long startGameTime;
        final Vec3 impact;
        final float damage;
        final boolean preferHeightmap;
        final Set<Integer> hitEntityIds = new HashSet<>();

        WhipShockwavePulse(ServerLevel level, UUID ownerId, long startGameTime,
                           Vec3 impact, float damage, boolean preferHeightmap) {
            this.level = level;
            this.ownerId = ownerId;
            this.startGameTime = startGameTime;
            this.impact = impact;
            this.damage = damage;
            this.preferHeightmap = preferHeightmap;
        }
    }

    private record Strike(Entity target, Vec3 contact, int segmentIndex, double score) {}
}
