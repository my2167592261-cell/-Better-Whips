package com.betterwhips.physics;

import com.betterwhips.summon.SummonFramework;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** Passive world-space head stabilizer shared by the render and combat simulations.
 * This class never attacks, moves an entity, or independently rotates the skull. */
public final class WitherIdlePose {
    public static final int DELAY_TICKS = 40;
    private static final double RANGE = 40.0;
    private static final Vec3 UP = new Vec3(0, 1, 0);
    private LivingEntity target;
    private long nextSearch = Long.MIN_VALUE;
    // Only the skull endpoint and a short articulated neck have positional goals.
    // The remaining links are simulated by the existing Verlet chain.
    private Vec3 facing = Vec3.ZERO;
    private Vec3 anchor;
    private Vec3 gaze = Vec3.ZERO;
    private Vec3 previousRoot;
    private Vec3 previousGoal;
    private double phase;
    private double reach = 4.0;
    private double near = .65;
    private double linkLength = 3.0/16.0;
    private double side = 1;

    public void stop() {
        target = null;
        nextSearch = Long.MIN_VALUE;
        anchor = null;
        previousRoot = null;
        previousGoal = null;
        gaze = Vec3.ZERO;
        facing = Vec3.ZERO;
    }

    public static double ramp(double current, boolean enabled) {
        return enabled ? Math.min(1.0, current + 0.065) : 0.0;
    }

    private static double clamp(double x, double min, double max) {
        return Math.max(min, Math.min(max, x));
    }
    private static double smooth(double x) {
        x = clamp(x, 0, 1);
        return x*x*(3-2*x);
    }
    private static Vec3 horizontal(Vec3 v, Vec3 fallback) {
        Vec3 h = new Vec3(v.x, 0, v.z);
        return h.lengthSqr() < 1e-8 ? fallback : h.normalize();
    }
    private static Vec3 turn(Vec3 from, Vec3 to, double maxAngle) {
        if (from.lengthSqr() < 1e-8) return to;
        Vec3 a = from.normalize(), b = to.normalize();
        double angle = Math.acos(clamp(a.dot(b), -1, 1));
        if (angle <= maxAngle) return b;
        Vec3 tangent = b.subtract(a.scale(a.dot(b)));
        if (tangent.lengthSqr() < 1e-8) {
            Vec3 axis = Math.abs(a.y) < .95 ? UP : new Vec3(1,0,0);
            tangent = axis.subtract(a.scale(axis.dot(a)));
        }
        return a.scale(Math.cos(maxAngle)).add(tangent.normalize().scale(Math.sin(maxAngle))).normalize();
    }
    private static boolean eligible(Player owner, LivingEntity e) {
        // Vanilla Wither primary target: attackable, living, non-undead entities.
        // Use the mod's universal ownership/team filter in addition to vanilla exclusions.
        return e != owner && e.isAlive() && !e.isRemoved() && !e.isSpectator()
                && e.isAttackable() && e.getMobType() != MobType.UNDEAD
                && (!(e instanceof Player p) || !p.isCreative())
                && !SummonFramework.isFriendly(owner, e)
                && !owner.hasPassenger(e) && owner.getVehicle() != e;
    }
    private static boolean visible(Level level, Player owner, Vec3 eye, LivingEntity e) {
        return level.clip(new ClipContext(eye, e.getEyePosition(), ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, owner)).getType() == HitResult.Type.MISS;
    }
    private void updateTarget(Level level, Player owner, Vec3 eye, long tick, boolean hasHead) {
        if (!hasHead) { target = null; nextSearch = Long.MIN_VALUE; return; }
        if (target != null && (!eligible(owner,target) || target.level() != level
                || target.getEyePosition().distanceToSqr(eye) > RANGE*RANGE)) target = null;
        if (tick < nextSearch) return;
        nextSearch = tick + 5;
        if (target != null && visible(level, owner, eye, target)) return;
        target = null;
        double best = RANGE*RANGE;
        AABB bounds = new AABB(eye, eye).inflate(RANGE);
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, bounds, v -> eligible(owner,v))) {
            double d = e.getEyePosition().distanceToSqr(eye);
            if (d < best && visible(level,owner,eye,e)) { target=e; best=d; }
        }
    }

    private static Vec3 limit(Vec3 v, double max) {
        double len = v.length();
        return len > max && len > 1e-9 ? v.scale(max/len) : v;
    }

    private static Vec3 deadZone(Vec3 v, double radius) {
        double len = v.length();
        return len <= radius ? Vec3.ZERO : v.scale((len-radius)/len);
    }

    public void update(Level level, Player owner, HumanoidArm arm, Vec3 root, Vec3 rootAxis,
                       Vec3 head, long tick, boolean hasHead, double segmentLength) {
        linkLength=segmentLength;
        updateTarget(level, owner, head, tick, hasHead);
        Vec3 forward=horizontal(owner.getViewVector(1.0F), Vec3.directionFromRotation(0.0F,owner.getYRot()));
        Vec3 delta=target==null ? forward.scale(4) : target.position().subtract(root);
        Vec3 wanted=horizontal(delta, forward);
        if(facing.lengthSqr()<1e-8) facing=forward;
        double yawDelta=Math.atan2(facing.x*wanted.z-facing.z*wanted.x,facing.dot(wanted));
        double yawStep=clamp(yawDelta,-.14,.14);
        facing=new Vec3(facing.x*Math.cos(yawStep)-facing.z*Math.sin(yawStep),0,
                facing.x*Math.sin(yawStep)+facing.z*Math.cos(yawStep)).normalize();
        double d=Math.hypot(delta.x,delta.z);
        double n=target==null ? .64 : 1-smooth((d-1.5)/7.0);
        near+=(n-near)*.13;
        side=arm==HumanoidArm.RIGHT ? 1 : -1;
        double wantedReach=target==null ? 2.8 : clamp(d-.9, .8, 5.9);
        reach+=(wantedReach-reach)*.15;
        double total=50*linkLength;
        // Always retain slack for broad body bends, never stretch to maximum reach.
        double maxReach=total*(.73+.08*(1-near));
        double height=Math.max(owner.getEyePosition().y+1.55,
                target==null ? owner.getEyePosition().y+1.75 : target.getBoundingBox().maxY+1.1);
        double rise=clamp(height-root.y,1.0,maxReach*.88);
        double horizontalBudget=Math.sqrt(Math.max(.3,maxReach*maxReach-rise*rise));
        Vec3 right=new Vec3(-facing.z,0,facing.x);
        Vec3 offset=facing.scale(Math.min(reach,horizontalBudget)).add(right.scale(side*(target==null?.95:.22+near*.38))).add(0,rise,0);
        Vec3 goal=root.add(limit(offset,maxReach));
        // World-space lock: hand bob, small steps and rotation do not translate
        // the anchor. Reposition only outside a comfortable dead band.
        boolean teleported=previousRoot!=null && root.subtract(previousRoot).lengthSqr()>9;
        if(anchor==null || teleported) {
            anchor=teleported ? goal : root.add(limit(head.subtract(root),maxReach));
            previousGoal=goal;
            gaze=forward;
            phase=(tick%997)*.031+side;
        }
        Vec3 oldGoal=previousGoal;
        previousRoot=root;
        previousGoal=goal;
        double dead=target==null?.58:.38;
        // Follow intentional target motion but reject small changes in owner pose.
        Vec3 error=deadZone(goal.subtract(anchor),dead);
        Vec3 move=limit(error.scale(.24),.32);
        anchor=anchor.add(move);
        // Hard reach safety is the sole immediate positional correction to the
        // virtual anchor; the actual chain is still guided by bounded forces.
        anchor=root.add(limit(anchor.subtract(root),maxReach));
        double minY=root.y+Math.min(rise,maxReach*.83)-.35;
        if(anchor.y<minY) anchor=anchor.add(0,Math.min(.28,minY-anchor.y),0);
        anchor=root.add(limit(anchor.subtract(root),maxReach));
        // Use the actual endpoint as the gaze origin, not the hand or a fixed S.
        Vec3 desired=forward;
        if(target!=null) {
            Vec3 to=target.getEyePosition().subtract(head);
            Vec3 h=horizontal(to,facing);
            double pitch=clamp(Math.atan2(to.y,Math.max(.20,Math.hypot(to.x,to.z))),-1.23,.95);
            desired=h.scale(Math.cos(pitch)).add(0,Math.sin(pitch),0);
        }
        gaze=turn(gaze,desired,.18);
        // Continuous, non-repeating low-frequency changes seed free body motion.
        phase+=.034+.013*(1-near)+Math.min(.035,goal.subtract(oldGoal).length()*.09);
    }

    /** Apply bounded velocity control after Verlet prediction. No body reference
     * curve, no point resets, and no independent rotation of the skull. */
    public void guide(Vec3[] points, Vec3[] previous, Vec3 root, Player owner,
                      double strength, double dt) {
        if(anchor==null || strength<=0 || dt<=0) return;
        int tip=points.length-1;
        Vec3 head=points[tip];
        Vec3 chord=head.subtract(root);
        Vec3 axis=chord.lengthSqr()>1e-8 ? chord.normalize() : facing;
        Vec3 lateral=horizontal(new Vec3(-axis.z,0,axis.x),new Vec3(-facing.z,0,facing.x));
        Vec3 lift=axis.lengthSqr()>1e-8 ? UP.subtract(axis.scale(UP.dot(axis))).normalize() : UP;
        AABB body=owner.getBoundingBox().inflate(.14);
        // A weak distributed *force*, not a prescribed shape. Seed broad S bends
        // under compression, with variable plane and phase, without pinning links.
        // Hand motion, collisions and inertia remain the dominant body motion.
        int neck= Math.min(9,tip-2);
        int neckStart=tip-neck;
        for(int i=1;i<neckStart;i++) {
            double u=i/(double)neckStart;
            double envelope=Math.sin(Math.PI*u);
            double wave=Math.sin(2*Math.PI*u+.50*Math.sin(phase*.37));
            double twist=Math.sin(phase*.71+u*5.2);
            Vec3 force=lateral.scale(side*wave*(.85+.42*near+.34*Math.sin(phase)))
                    .add(lift.scale(.55*twist)).scale(envelope);
            Vec3 v=points[i].subtract(previous[i]);
            points[i]=points[i].add(v.scale(Math.expm1(-.65*dt*strength)))
                    .add(force.scale(dt*dt*strength));
        }
        // Stabilize the head with a damped, speed-limited velocity servo.
        // The world-space anchor does not follow substep root translation.
        Vec3 tipGoal=root.add(limit(anchor.subtract(root),50*linkLength*(.73+.08*(1-near))));
        servo(points,previous,tip,tipGoal,18,25,6.0,65,strength,dt);
        // The head mesh is rigidly attached to the final bone. Shape a short
        // neck backwards from the *actual* tip to set the final tangent.
        // Relative goals move with the actual tip, avoiding an artificial rod.
        Vec3 bodyDirection=points[neckStart].subtract(points[Math.max(0,neckStart-4)]);
        bodyDirection=bodyDirection.lengthSqr()>1e-8?bodyDirection.normalize():axis;
        Vec3 neckGoal=points[tip];
        Vec3 tangent=gaze;
        for(int j=1;j<=neck;j++) {
            int i=tip-j;
            // Keep the last two links aligned; progressively release the base.
            double w=smooth((j-2.0)/(neck-1.0));
            Vec3 desired=turn(gaze,bodyDirection,Math.PI*w);
            tangent=turn(tangent,desired,.42);
            neckGoal=neckGoal.subtract(tangent.scale(linkLength));
            if(i<=neckStart) break;
            double control=(1-w)*(1-w);
            servo(points,previous,i,neckGoal,15,20,5.0,52,strength*control,dt);
        }
        // Apply owner avoidance as a local correction.
        for(int i=6;i<=tip;i++) if(body.contains(points[i])) {
            Vec3 p=points[i];
            double dx0=p.x-body.minX,dx1=body.maxX-p.x,dz0=p.z-body.minZ,dz1=body.maxZ-p.z;
            double min=Math.min(Math.min(dx0,dx1),Math.min(dz0,dz1));
            Vec3 push=min==dx0?new Vec3(-1,0,0):min==dx1?new Vec3(1,0,0):min==dz0?new Vec3(0,0,-1):new Vec3(0,0,1);
            Vec3 correction=push.scale(Math.min(min+.02,4*dt*strength));
            points[i]=p.add(correction);
            previous[i]=previous[i].add(correction);
        }
    }

    private static void servo(Vec3[] points, Vec3[] previous, int i, Vec3 goal,
                              double gain, double damping, double maxSpeed, double maxAccel,
                              double strength, double dt) {
        Vec3 velocity=points[i].subtract(previous[i]).scale(1/dt);
        Vec3 desired=limit(goal.subtract(points[i]).scale(gain),maxSpeed);
        Vec3 change=limit(desired.subtract(velocity).scale(1-Math.exp(-damping*dt*strength)),maxAccel*dt*strength);
        // Prediction already applied velocity. Correct that same displacement,
        // without applying a second velocity step or overwriting history.
        points[i]=points[i].add(change.scale(dt));
    }
}
