package com.betterwhips.client;

import com.betterwhips.item.WhipHandUtil;
import com.betterwhips.network.TerrariaWhipNetwork;
import com.betterwhips.terraria.TerrariaWhipGeometryAnchor;
import com.betterwhips.terraria.TerrariaWhipItem;
import com.betterwhips.terraria.TerrariaWhipMotion;
import com.betterwhips.terraria.TerrariaWhipTiming;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.particle.Particle;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.client.event.RenderArmEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.TickEvent;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import net.minecraft.client.Camera;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.HashMap;

public final class TerrariaWhipClient {
    private record Visual(int entityId,InteractionHand hand,TerrariaWhipMotion.Attack motion,long started,int durationTicks){}
    private record Context(LivingEntity owner,HumanoidArm arm,boolean firstPerson){}
    private record PalmKey(int entityId,InteractionHand hand){}
    private record PalmSample(Vec3 world,long tick){}
    private static final class TipTrail {
        final double[] through;
        final double[] remainder;
        final Vec3[] last;
        final int[] emitted;
        TipTrail(int count){
            through=new double[count];
            remainder=new double[count];
            last=new Vec3[count];
            emitted=new int[count];
        }
    }

    private static final List<Visual> ACTIVE=new ArrayList<>();
    private static final long[] NEXT_REQUEST_TICK={Long.MIN_VALUE,Long.MIN_VALUE};
    private static final net.minecraft.world.level.Level[] LAST_REQUEST_LEVEL={null,null};
    private static final ThreadLocal<ArrayDeque<Context>> CONTEXT=ThreadLocal.withInitial(ArrayDeque::new);
    private static final Map<PalmKey,PalmSample> RENDERED_PALMS=new HashMap<>();
    private static final Map<Visual,TipTrail> TIP_TRAILS=new HashMap<>();
    private static final Map<Visual,Long> POSSESSION_EMISSION_TICKS=new HashMap<>();
    private static final double DARK_SPARK_SPACING=0.72D;
    // Suppress the loose, near-handle sparks at the opening and closing ends.
    // The full motion and server hit sweep are deliberately unchanged.
    // Keep trail particles outside the player's body (including its head/feet),
    // not just outside the hand or the first whip segment.
    private static final double OWNER_PARTICLE_CLEARANCE_XZ=1.0D;
    private static final double OWNER_PARTICLE_CLEARANCE_Y=1.0D;
    private static final double PARTICLE_SAMPLE_STEP=0.16D;
    private static final int MAX_TRAIL_PARTICLES_PER_VISUAL_TICK=240; // ordinary sparks; one extra glyph per five sparks

    private TerrariaWhipClient(){}

    public static void pushContext(LivingEntity player,HumanoidArm arm,boolean firstPerson){
        CONTEXT.get().push(new Context(player,arm,firstPerson));
    }

    public static void popContext(){
        ArrayDeque<Context> list=CONTEXT.get();
        if(!list.isEmpty())list.pop();
        if(list.isEmpty())CONTEXT.remove();
    }

    public static void captureArmEnd(LivingEntity holder,HumanoidArm arm,PoseStack stack){
        if(!(holder instanceof Player player)||player.level()==null||ShaderCompat.isIrisShadowPass())return;
        InteractionHand hand=arm==player.getMainArm()?InteractionHand.MAIN_HAND:InteractionHand.OFF_HAND;
        if(!TerrariaWhipItem.usesMotion(player.getItemInHand(hand),TerrariaWhipMotion.Kind.DARK_HARVEST))return;
        // ItemInHandLayer has just called translateToHand: the local origin is the shoulder
        // pivot and +10 model pixels along the arm reaches its hand end.
        Vector3f local=new Vector3f(0.0F,10.0F/16.0F,0.0F);
        stack.last().pose().transformPosition(local);
        Camera camera=Minecraft.getInstance().gameRenderer.getMainCamera();
        WhipWorldRenderSpace.Capture view=WhipWorldRenderSpace.capture(player,camera,false);
        if(view==null)return;
        Vec3 world=view.toWorld(new Vec3(local.x,local.y,local.z));
        if(!Double.isFinite(world.x)||!Double.isFinite(world.y)||!Double.isFinite(world.z)
                ||world.distanceToSqr(player.getEyePosition())>4.0D)return;
        RENDERED_PALMS.put(new PalmKey(player.getId(),hand),new PalmSample(world,player.level().getGameTime()));
    }

    private static Vec3 renderedPalm(LivingEntity holder,InteractionHand hand,Vec3 fallback){
        PalmSample captured=RENDERED_PALMS.get(new PalmKey(holder.getId(),hand));
        if(captured==null||holder.level().getGameTime()-captured.tick>1L)return fallback;
        return captured.world;
    }

    private static double motionFrame(Visual visual, double elapsedTicks){
        return TerrariaWhipTiming.frame(visual.motion.kind,visual.durationTicks,elapsedTicks);
    }

    private static boolean activeAt(Visual visual,double elapsedTicks){
        return TerrariaWhipTiming.active(visual.motion.kind,visual.durationTicks,elapsedTicks);
    }

    private static Visual currentVisual(Player player,InteractionHand hand,TerrariaWhipMotion.Kind kind,float partialTick){
        if(player==null||player.level()==null)return null;
        double now=player.level().getGameTime()+Mth.clamp(partialTick,0.0F,1.0F);
        Visual current=null;
        for(Visual visual:ACTIVE){
            if(visual.entityId!=player.getId()||visual.hand!=hand||visual.motion.kind!=kind)continue;
            double elapsed=now-visual.started;
            if(activeAt(visual,elapsed)&&(current==null||visual.started>=current.started))current=visual;
        }
        return current;
    }

    private static double activeProgress(Player player,InteractionHand hand,TerrariaWhipMotion.Kind kind,float partialTick){
        Visual current=currentVisual(player,hand,kind,partialTick);
        if(current==null)return -1.0D;
        double now=player.level().getGameTime()+Mth.clamp(partialTick,0.0F,1.0F);
        return motionFrame(current,now-current.started)/TerrariaWhipTiming.totalFrames(kind);
    }

    public static boolean isDarkHarvestActive(Player player,InteractionHand hand){
        return activeProgress(player,hand,TerrariaWhipMotion.Kind.DARK_HARVEST,0.0F)>=0.0;
    }

    static boolean renderShadowHeld(TerrariaWhipMotion.Kind kind,net.minecraft.world.item.ItemDisplayContext display,
                                    PoseStack stack,MultiBufferSource buffers,int light,int overlay){
        Context c=CONTEXT.get().peek();if(c==null||!(c.owner instanceof Player p)||!WhipShadowPass.active(display,p))return false;
        InteractionHand hand=c.arm==p.getMainArm()?InteractionHand.MAIN_HAND:InteractionHand.OFF_HAND;
        float partial=WhipShadowPass.partial();double now=p.level().getGameTime()+partial;
        var geometry=TerrariaWhipGeometry.renderModel(kind);boolean active=false;
        for(Visual visual:ACTIVE){
            if(visual.entityId!=p.getId()||visual.hand!=hand||visual.motion.kind!=kind||!activeAt(visual,now-visual.started))continue;
            double t=motionFrame(visual,now-visual.started);active=true;
            for(int lash=0;lash<visual.motion.count();lash++){
                var dark=kind==TerrariaWhipMotion.Kind.DARK_HARVEST?TerrariaWhipGeometryAnchor.sampleDarkRenderPose(visual.motion,t,p,hand,partial):null;
                Vec3[] points=dark!=null?dark.points():TerrariaWhipGeometryAnchor.sampleAttached(visual.motion,lash,t,p,hand,partial);
                if(points==null||points.length<2)continue;
                Vec3 grip=points[0],axis=Vec3.ZERO;
                if(dark!=null){axis=dark.forward().normalize();grip=renderedPalm(p,hand,dark.palm()).subtract(axis.scale(.125));
                    Vec3 delta=grip.subtract(dark.palm());for(int i=0;i<points.length;i++)points[i]=points[i].add(delta);}
                final Vec3 g=grip,a=axis;final int variant=visual.motion.variant(lash);
                WhipShadowPass.worldPose(stack,()->{
                    Vec3 origin=WhipShadowPass.origin();
                    if(dark!=null)geometry.renderWorldDarkHandle(g,a,stack,buffers,origin,light,overlay);
                    geometry.renderShadowLash(kind,variant,points,visual.motion.aim,stack,buffers,origin,light,overlay);
                });
            }
        }
        if(geometry!=TerrariaWhipGeometry.INSTANCE){
            if(!active||kind==TerrariaWhipMotion.Kind.POSSESSION)geometry.renderBlockHand(kind,stack,buffers,light,overlay,!active,false);
            return true;
        }
        return active; // leave the original idle icon fallback alone
    }

    public static boolean isHeldWhipAttacking(TerrariaWhipMotion.Kind kind){
        ArrayDeque<Context> contexts=CONTEXT.get();
        if(contexts.isEmpty()||!(contexts.peek().owner instanceof Player player))return false;
        InteractionHand hand=contexts.peek().arm==player.getMainArm()
                ?InteractionHand.MAIN_HAND:InteractionHand.OFF_HAND;
        if(!(player.getItemInHand(hand).getItem() instanceof TerrariaWhipItem item)||item.kind()!=kind)return false;
        return activeProgress(player,hand,kind,0.0F)>=0.0;
    }

    public static boolean applyDarkHarvestArm(Player player,HumanoidArm arm,ModelPart armPart,ModelPart sleeve,float partialTick){
        InteractionHand hand=arm==player.getMainArm()?InteractionHand.MAIN_HAND:InteractionHand.OFF_HAND;
        if(!TerrariaWhipItem.usesMotion(player.getItemInHand(hand),TerrariaWhipMotion.Kind.DARK_HARVEST))return false;
        Visual active=currentVisual(player,hand,TerrariaWhipMotion.Kind.DARK_HARVEST,partialTick);
        if(active==null)return false;
        Vec3 aim=active.motion.aim;
        double elapsed=motionFrame(active,
                player.level().getGameTime()+Mth.clamp(partialTick,0.0F,1.0F)-active.started);
        float pitch=TerrariaWhipGeometryAnchor.darkArmPitch(active.motion,elapsed);
        float aimedYaw=(float)Math.toDegrees(Math.atan2(-aim.x,aim.z));
        float yaw=Mth.wrapDegrees(aimedYaw-player.yBodyRot)*Mth.DEG_TO_RAD;
        armPart.xRot=pitch;
        armPart.yRot=Mth.clamp(yaw,-1.45F,1.45F);
        armPart.zRot=0.0F;
        sleeve.copyFrom(armPart);
        return true;
    }

    public static boolean applyDarkHarvestFirstPersonPose(Player player,InteractionHand hand,float partialTick,PoseStack pose){
        if(player==null||!TerrariaWhipItem.usesMotion(player.getItemInHand(hand),TerrariaWhipMotion.Kind.DARK_HARVEST))return false;
        Visual active=currentVisual(player,hand,TerrariaWhipMotion.Kind.DARK_HARVEST,partialTick);
        if(active==null)return false;
        Vec3 aim=active.motion.aim;
        double elapsed=motionFrame(active,
                player.level().getGameTime()+Mth.clamp(partialTick,0.0F,1.0F)-active.started);
        float pitch=TerrariaWhipGeometryAnchor.darkArmPitch(active.motion,elapsed);
        float side=(hand==InteractionHand.MAIN_HAND?player.getMainArm():player.getMainArm().getOpposite())
                ==HumanoidArm.RIGHT?1.0F:-1.0F;
        Vec3 view=player.getViewVector(partialTick).normalize();
        float initialYaw=(float)Math.toDegrees(Math.atan2(-aim.x,aim.z));
        float currentYaw=(float)Math.toDegrees(Math.atan2(-view.x,view.z));
        float yawDelta=Mth.wrapDegrees(initialYaw-currentYaw)*Mth.DEG_TO_RAD;
        float initialPitch=(float)Math.atan2(-aim.y,Math.sqrt(aim.x*aim.x+aim.z*aim.z));
        float currentPitch=(float)Math.atan2(-view.y,Math.sqrt(view.x*view.x+view.z*view.z));
        float rotation=(pitch+0.42F)*0.83F+(initialPitch-currentPitch);
        pose.translate(side*0.44F,-0.35F,-0.70F);
        pose.mulPose(Axis.YP.rotation(yawDelta));
        pose.mulPose(Axis.XP.rotation(rotation));
        pose.translate(-side*0.44F,0.35F,0.70F);
        return true;
    }

    public static boolean isPossessionActive(Player player,InteractionHand hand){
        if(player==null||player.level()==null)return false;
        long now=player.level().getGameTime();
        for(Visual visual:ACTIVE){
            if(visual.entityId==player.getId()&&visual.hand==hand&&visual.motion.kind==TerrariaWhipMotion.Kind.POSSESSION){
                long age=now-visual.started;
                if(activeAt(visual,age))return true;
            }
        }
        return false;
    }

    public static void applyPossessionArm(Player player,HumanoidArm arm,ModelPart armPart,ModelPart sleeve){
        InteractionHand hand=arm==player.getMainArm()?InteractionHand.MAIN_HAND:InteractionHand.OFF_HAND;
        if(!TerrariaWhipItem.usesMotion(player.getItemInHand(hand),TerrariaWhipMotion.Kind.POSSESSION)||!isPossessionActive(player,hand))return;
        float pitch=player.getXRot()*(float)(Math.PI/180.0);
        float yaw=Mth.wrapDegrees(player.getYHeadRot()-player.yBodyRot)*(float)(Math.PI/180.0);
        armPart.xRot=-(float)Math.PI*0.5F+pitch;
        armPart.yRot=Mth.clamp(yaw,-1.35F,1.35F);
        armPart.zRot=0.0F;
        sleeve.copyFrom(armPart);
    }

    public static void onRenderArm(RenderArmEvent event){
        Player player=event.getPlayer();
        HumanoidArm arm=event.getArm();
        InteractionHand hand=arm==player.getMainArm()?InteractionHand.MAIN_HAND:InteractionHand.OFF_HAND;
        if(!TerrariaWhipItem.usesMotion(player.getItemInHand(hand),TerrariaWhipMotion.Kind.POSSESSION)||!isPossessionActive(player,hand))return;
        PoseStack stack=event.getPoseStack();
        float side=arm==HumanoidArm.RIGHT?1.0F:-1.0F;
        WhipFirstPersonFov.applyToViewModel(stack);
        stack.translate(side*0.015F,-0.025F,-0.16F);
        stack.mulPose(Axis.XP.rotationDegrees(-72.0F));
        stack.mulPose(Axis.YP.rotationDegrees(side*3.0F));
    }


    public static void accept(TerrariaWhipNetwork.AttackStarted packet){
        TerrariaWhipMotion.Kind kind=TerrariaWhipMotion.Kind.fromNetworkId(packet.kind());
        if(kind==null)return;
        InteractionHand hand=packet.offhand()?InteractionHand.OFF_HAND:InteractionHand.MAIN_HAND;
        // A local swing begins on input instead of waiting for a server round trip.
        // Merge the authoritative reply into that predicted swing, so it cannot
        // restart the 27-frame track or create a duplicate whip.
        Visual predicted=null;
        for(Visual v:ACTIVE){
            if(v.entityId==packet.entityId()&&v.hand==hand&&v.motion.kind==kind
                    &&v.motion.seed==packet.seed()){
                predicted=v;break;
            }
        }
        if(kind==TerrariaWhipMotion.Kind.DARK_HARVEST){
            for(Visual visual:ACTIVE){
                if(visual.entityId==packet.entityId() && visual.hand==hand
                        && visual.motion.kind==kind && visual.started>packet.started()
                        && visual.motion.seed!=packet.seed())return;
            }
        }
        int duration=Math.max(1,Math.min(100,packet.durationTicks()));
        if(predicted!=null){
            // Keep already-rendered local time rather than jumping backwards on ACK.
            if(predicted.durationTicks==duration)return;
            ACTIVE.remove(predicted);
            Visual reconciled=new Visual(packet.entityId(),hand,predicted.motion,predicted.started,duration);
            ACTIVE.add(reconciled);
            // An ACK must not zero the running particle cursor: preserving the
            // distance already emitted is essential during uninterrupted fire.
            TipTrail cursor=TIP_TRAILS.remove(predicted);
            if(cursor!=null)TIP_TRAILS.put(reconciled,cursor);
            Long possessionTick=POSSESSION_EMISSION_TICKS.remove(predicted);
            if(possessionTick!=null)POSSESSION_EMISSION_TICKS.put(reconciled,possessionTick);
            return;
        }
        TerrariaWhipMotion.Attack motion=TerrariaWhipMotion.begin(kind,
                new Vec3(packet.x(),packet.y(),packet.z()),packet.seed());
        if(kind==TerrariaWhipMotion.Kind.DARK_HARVEST){
            ClientLevel currentLevel=Minecraft.getInstance().level;
            if(currentLevel!=null)emitTipParticles(currentLevel,currentLevel.getGameTime());
            ACTIVE.removeIf(v->v.entityId==packet.entityId() && v.hand==hand
                    && v.motion.kind==kind);
            TIP_TRAILS.keySet().retainAll(ACTIVE);
        }else{
            ACTIVE.removeIf(v->v.entityId==packet.entityId()&&v.hand==hand&&v.motion.seed==packet.seed());
        }
        ACTIVE.add(new Visual(packet.entityId(),hand,motion,packet.started(),duration));
    }

    private static InteractionHand terrariaHand(Player player){
        for(InteractionHand hand:InteractionHand.values()) {
            if(player.getItemInHand(hand).getItem() instanceof TerrariaWhipItem item
                    &&WhipHandUtil.usableHand(player,item)==hand)return hand;
        }
        return null;
    }

    private static boolean readyForNextRequest(Player player,InteractionHand hand){
        int index=hand==InteractionHand.MAIN_HAND?0:1;
        return LAST_REQUEST_LEVEL[index]!=player.level() || player.level().getGameTime()>=NEXT_REQUEST_TICK[index];
    }

    private static void trigger(Player player,InteractionHand hand){
        if(!(player.getItemInHand(hand).getItem() instanceof TerrariaWhipItem item))return;
        int index=hand==InteractionHand.MAIN_HAND?0:1;
        if(!readyForNextRequest(player,hand))return;
        int period=WhipHandUtil.attackPeriodTicks(player,item,1);
        LAST_REQUEST_LEVEL[index]=player.level();
        NEXT_REQUEST_TICK[index]=player.level().getGameTime()+period;
        long seed=player.getRandom().nextLong();
        TerrariaWhipNetwork.request(hand,seed);
        TerrariaWhipMotion.Attack motion=TerrariaWhipMotion.begin(item.kind(),player.getLookAngle(),seed);
        if(item.kind()==TerrariaWhipMotion.Kind.DARK_HARVEST){
            // Flush pending trail particles before replacing the active swing.
            if(player.level() instanceof ClientLevel clientLevel)
                emitTipParticles(clientLevel,player.level().getGameTime());
            ACTIVE.removeIf(v->v.entityId==player.getId()&&v.hand==hand&&v.motion.kind==item.kind());
            TIP_TRAILS.keySet().retainAll(ACTIVE);
        }
        ACTIVE.add(new Visual(player.getId(),hand,motion,player.level().getGameTime(),
                TerrariaWhipTiming.durationTicks(item.kind(),period)));
        WhipHandUtil.consumeAttackCooldown(player,hand,period);
    }

    public static void onInteractionKey(InputEvent.InteractionKeyMappingTriggered event){
        if(!event.isAttack()&&!event.isUseItem())return;
        Minecraft minecraft=Minecraft.getInstance();
        Player player=minecraft.player;
        if(player==null||minecraft.screen!=null)return;
        InteractionHand hand=terrariaHand(player);
        if(hand==null||!(player.getItemInHand(hand).getItem() instanceof TerrariaWhipItem))return;
        if(!WhipInput.matches(event,hand))return;
        if(readyForNextRequest(player,hand))trigger(player,hand);
        event.setCanceled(true);
        event.setSwingHand(false);
    }

    public static void onClientTick(TickEvent.ClientTickEvent event){
        if(event.phase!=TickEvent.Phase.END)return;
        Minecraft minecraft=Minecraft.getInstance();
        if(minecraft.level==null||minecraft.player==null||minecraft.isPaused())return;
        Player player=minecraft.player;
        long now=minecraft.level.getGameTime();
        RENDERED_PALMS.entrySet().removeIf(e->now-e.getValue().tick>3L);
        // Emit the complete outgoing stroke before starting another attack.
        emitTipParticles(minecraft.level,now);
        ACTIVE.removeIf(a->a.started>now+3 || (now>=a.started && !activeAt(a,now-a.started)));
        TIP_TRAILS.keySet().retainAll(ACTIVE);
        POSSESSION_EMISSION_TICKS.keySet().retainAll(ACTIVE);
        InteractionHand hand=terrariaHand(player);
        if(hand!=null&&minecraft.screen==null&&!player.isUsingItem()&&player.isAlive()
                &&WhipInput.held(minecraft,hand)&&readyForNextRequest(player,hand)){
            trigger(player,hand);
        }
    }

    private static void emitTipParticles(ClientLevel level,long now){
        if(ACTIVE.isEmpty())return;
        Vec3 viewer=Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        for(Visual visual:List.copyOf(ACTIVE)){
            Entity owner=level.getEntity(visual.entityId);
            if(!(owner instanceof LivingEntity living)||!living.isAlive()
                    ||viewer.distanceToSqr(living.position())>64.0D*64.0D)continue;
            TerrariaWhipMotion.Kind kind=visual.motion.kind;
            double tick=motionFrame(visual,now-visual.started);
            double step=motionFrame(visual,1.0D);
            double duration=TerrariaWhipTiming.totalFrames(kind);
            if(tick<0.0D)continue;
            // Late network packets can arrive after the *whole* accelerated lash
            // ended. Back-fill its traveled path once before retiring the visual.
            // Do not apply this to Possession's deliberately overlapping lashes.
            if(kind==TerrariaWhipMotion.Kind.POSSESSION&&tick>duration)continue;

            if(kind==TerrariaWhipMotion.Kind.POSSESSION){
                // Strictly time-based: exactly two glow emissions per active lash per
                // game tick, independent of tip travel distance and FPS.
                Long lastTick=POSSESSION_EMISSION_TICKS.get(visual);
                if(lastTick!=null&&lastTick==now)continue;
                POSSESSION_EMISSION_TICKS.put(visual,now);
                emitPossessionTickParticles(level,visual,living,tick);
                continue;
            }

            // The whole 27-frame swing is replayed at density independent of
            // attack speed or packet latency; this covers the lower/retraction arc.
            TipTrail trail=TIP_TRAILS.computeIfAbsent(visual,v->new TipTrail(v.motion.count()));
            int remaining=MAX_TRAIL_PARTICLES_PER_VISUAL_TICK / 2;
            for(int lash=0;lash<visual.motion.count();lash++){
                double last=TerrariaWhipMotion.REAPER_DURATION-0.001D;
                double end=Math.min(tick,last);
                if(end<0.0D)continue;
                if(trail.last[lash]==null){
                    Vec3 initial=particleTip(visual,living,lash,0.0D,0.0F);
                    if(initial==null)continue;
                    trail.last[lash]=initial;
                    trail.through[lash]=0.0D;
                    trail.remainder[lash]=0.0D;
                }
                double from=trail.through[lash];
                if(end<=from)continue;
                // Sample the complete arc and distribute particles by spatial length.
                int steps=Math.max(1,(int)Math.ceil((end-from)/PARTICLE_SAMPLE_STEP));
                List<Vec3> samples=new ArrayList<>(steps+1);
                samples.add(trail.last[lash]);
                double arcLength=0.0D;
                Vec3 previous=trail.last[lash];
                for(int i=1;i<=steps;i++){
                    double frame=from+(end-from)*i/steps;
                    float partial=(float)Math.max(0.0D,Math.min(1.0D,
                            (frame-(tick-step))/Math.max(step,1.0E-6D)));
                    Vec3 next=particleTip(visual,living,lash,frame,partial);
                    if(next==null)break;
                    double length=next.distanceTo(previous);
                    if(length<=8.0D)arcLength+=length;
                    samples.add(next);
                    previous=next;
                }
                if(samples.size()<2)continue;
                double spacing=Math.max(DARK_SPARK_SPACING,
                        arcLength/Math.max(1,remaining-3));
                double carried=Math.min(trail.remainder[lash],spacing*0.99D);
                for(int i=1;i<samples.size();i++){
                    Vec3 start=samples.get(i-1),finish=samples.get(i);
                    Vec3 delta=finish.subtract(start);
                    double length=delta.length();
                    if(length>8.0D){carried=0.0D;continue;}
                    if(length<1.0E-7D)continue;
                    double distance=spacing-carried;
                    while(distance<=length+1.0E-7D && remaining>0){
                        Vec3 tip=start.add(delta.scale(distance/length));
                        emitDarkHarvestSpark(tip,level,living,spacing,trail,lash);
                        remaining--;
                        distance+=spacing;
                    }
                    // Keep leftover travel for the next segment/tick, even if
                    // emission was capped. No unrendered part of the arc is skipped.
                    carried=(carried+length)%spacing;
                }
                trail.last[lash]=samples.get(samples.size()-1);
                trail.through[lash]=end;
                trail.remainder[lash]=carried;
            }
        }
    }

    private static void emitPossessionTickParticles(ClientLevel level,Visual visual,
                                                    LivingEntity living,double tick){
        for(int lash=0;lash<visual.motion.count();lash++){
            double begin=TerrariaWhipMotion.POSSESSION_STARTS[lash];
            double last=begin+30.0D-0.001D;
            // Sample twice within this tick while the lash is actually active.
            double from=Math.max(begin,tick-3.0D);
            double to=Math.min(last,tick);
            if(to<=from)continue;
            Vec3 first=particleTip(visual,living,lash,from+(to-from)*0.5D,0.5F);
            Vec3 second=particleTip(visual,living,lash,to,1.0F);
            if(first!=null)emitPossessionGlow(first,visual.motion.aim,level,living);
            if(second!=null)emitPossessionGlow(second,visual.motion.aim,level,living);
        }
    }

    private static Vec3 particleTip(Visual visual,LivingEntity living,int lash,double frame,float partial){
        if(visual.motion.kind==TerrariaWhipMotion.Kind.DARK_HARVEST){
            var prepared=TerrariaWhipGeometryAnchor.sampleDarkRenderPose(
                    visual.motion,frame,living,visual.hand,partial);
            if(prepared.points().length<2)return null;
            Vec3 palm=prepared.palm();
            Vec3 handle=prepared.forward().normalize();
            Vec3 grip=renderedPalm(living,visual.hand,palm).subtract(handle.scale(0.125D));
            return prepared.points()[prepared.points().length-1].add(grip.subtract(palm));
        }
        Vec3[] points=TerrariaWhipGeometryAnchor.sampleAttached(
                visual.motion,lash,frame,living,visual.hand,partial);
        if(points.length<2)return null;
        return points[points.length-1];
    }

    /** Excludes trail particles within the expanded owner collision box. */
    private static boolean safeParticlePoint(Vec3 point,LivingEntity owner){
        if(point==null||!Double.isFinite(point.x)||!Double.isFinite(point.y)||!Double.isFinite(point.z))return false;
        AABB body=owner.getBoundingBox().inflate(OWNER_PARTICLE_CLEARANCE_XZ,OWNER_PARTICLE_CLEARANCE_Y,OWNER_PARTICLE_CLEARANCE_XZ);
        return !body.contains(point);
    }

    /**
     * When the low part of a fast lash clips the terrain, the firework spark
     * would be spawned inside an opaque collision shape and never be visible.
     * For shallow ground intersections move it just above the local collision
     * surface. Do not disable depth testing or expose particles through walls.
     * Deep intersections are ignored rather than teleporting sparks to a roof.
     */
    private static Vec3 visibleGroundPoint(Vec3 point,ClientLevel level){
        BlockPos pos=BlockPos.containing(point);
        VoxelShape shape=level.getBlockState(pos).getCollisionShape(level,pos);
        if(shape.isEmpty())return point;
        double localX=point.x-pos.getX(),localY=point.y-pos.getY(),localZ=point.z-pos.getZ();
        for(AABB box:shape.toAabbs()){
            if(localX>=box.minX && localX<=box.maxX
                    && localY>=box.minY && localY<box.maxY
                    && localZ>=box.minZ && localZ<=box.maxZ){
                double lift=box.maxY-localY;
                if(lift>0.90D)return null;
                Vec3 surfaced=new Vec3(point.x,pos.getY()+box.maxY+0.085D,point.z);
                BlockPos top=BlockPos.containing(surfaced);
                VoxelShape topShape=level.getBlockState(top).getCollisionShape(level,top);
                if(!topShape.isEmpty()){
                    double x=surfaced.x-top.getX(),y=surfaced.y-top.getY(),z=surfaced.z-top.getZ();
                    for(AABB topBox:topShape.toAabbs()){
                        if(x>=topBox.minX&&x<=topBox.maxX&&y>=topBox.minY&&y<topBox.maxY
                                &&z>=topBox.minZ&&z<=topBox.maxZ)return null;
                    }
                }
                return surfaced;
            }
        }
        return point;
    }

    private static void emitDarkHarvestSpark(Vec3 tip,ClientLevel level,LivingEntity owner,
                                              double spacing,TipTrail trail,int lash){
        for(int color=0;color<2;color++){
            Vec3 position=visibleGroundPoint(tip.add(DarkHarvestParticles.randomOffset(level.random,spacing)),level);
            if(!safeParticlePoint(position,owner)||!DarkHarvestParticles.spark(position,color==1))continue;
            // Count actual spark particles, not pairs or ticks. Keep the cursor
            // across the whole swing so low emission rates still get a glyph.
            if(++trail.emitted[lash]%5==0){
                Vec3 extra=visibleGroundPoint(tip.add(DarkHarvestParticles.randomOffset(level.random,spacing)),level);
                if(safeParticlePoint(extra,owner))DarkHarvestParticles.reaping(extra);
            }
        }
    }

    /** Two colored layers; exactly two scheduled emission attempts per active lash and tick. */
    private static void emitPossessionGlow(Vec3 tip,Vec3 direction,ClientLevel level,LivingEntity owner){
        if(!safeParticlePoint(tip,owner))return;
        fireworkSpark(tip,direction,0.02F,1.00F,0.58F,7,level);
        fireworkSpark(tip,direction,0.67F,1.00F,0.91F,4,level);
    }

    private static void fireworkSpark(Vec3 tip,Vec3 drift,float red,float green,float blue,
                                      int lifetime,ClientLevel level){
        Vec3 velocity=drift.lengthSqr()>1.0E-8D?drift.normalize():new Vec3(0.0D,0.0D,1.0D);
        double speed=0.014D+level.random.nextDouble()*0.009D;
        double scatter=0.004D;
        Particle particle=Minecraft.getInstance().particleEngine.createParticle(ParticleTypes.FIREWORK,
                tip.x,tip.y,tip.z,
                velocity.x*speed+(level.random.nextDouble()-0.5D)*scatter,
                velocity.y*speed+(level.random.nextDouble()-0.5D)*scatter,
                velocity.z*speed+(level.random.nextDouble()-0.5D)*scatter);
        if(particle!=null){
            particle.setColor(red,green,blue);
            particle.setLifetime(lifetime);
        }
    }

    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event){
        ACTIVE.clear();
        TIP_TRAILS.clear();
        POSSESSION_EMISSION_TICKS.clear();
        CONTEXT.remove();
        RENDERED_PALMS.clear();
        for(int i=0;i<2;i++){
            NEXT_REQUEST_TICK[i]=Long.MIN_VALUE;
            LAST_REQUEST_LEVEL[i]=null;
        }
    }

    public static void onRenderLevel(RenderLevelStageEvent event){
        if(event.getStage()!=RenderLevelStageEvent.Stage.AFTER_ENTITIES||ShaderCompat.isIrisShadowPass())return;
        Minecraft minecraft=Minecraft.getInstance();
        ClientLevel level=minecraft.level;
        if(level==null||ACTIVE.isEmpty())return;
        double time=level.getGameTime()+event.getPartialTick();
        Vec3 camera=event.getCamera().getPosition();
        PoseStack pose=WhipWorldRenderSpace.pose(event);
        MultiBufferSource.BufferSource buffers=minecraft.renderBuffers().bufferSource();
        boolean usedDark=false,usedPossession=false,usedFirstPersonPossession=false;
        for(Visual visual:List.copyOf(ACTIVE)){
            Entity owner=level.getEntity(visual.entityId);
            if(!(owner instanceof LivingEntity living)||!living.isAlive())continue;
            if(camera.distanceToSqr(living.position())>160.0D*160.0D)continue;
            TerrariaWhipMotion.Kind kind=visual.motion.kind;
            double terrariaTick=motionFrame(visual,time-visual.started);
            double duration=TerrariaWhipTiming.totalFrames(kind);
            if(terrariaTick<0||terrariaTick>=duration)continue;
            for(int lash=0;lash<visual.motion.count();lash++){
                TerrariaWhipGeometryAnchor.DarkRenderPose darkPose=kind==TerrariaWhipMotion.Kind.DARK_HARVEST
                        ?TerrariaWhipGeometryAnchor.sampleDarkRenderPose(visual.motion,terrariaTick,living,
                                visual.hand,event.getPartialTick()):null;
                Vec3[] points=darkPose!=null?darkPose.points():TerrariaWhipGeometryAnchor.sampleAttached(
                        visual.motion,lash,terrariaTick,living,visual.hand,event.getPartialTick());
                if(points.length<2)continue;
                Vec3 grip=points[0];
                Vec3 handleAxis=Vec3.ZERO;
                if(kind==TerrariaWhipMotion.Kind.DARK_HARVEST){
                    Vec3 palm=darkPose.palm();
                    handleAxis=darkPose.forward().normalize();
                    grip=renderedPalm(living,visual.hand,palm).subtract(handleAxis.scale(0.125D));
                    Vec3 translation=grip.subtract(palm);
                    for(int i=0;i<points.length;i++)points[i]=points[i].add(translation);
                }
                int light=LevelRenderer.getLightColor(level,BlockPos.containing(grip));
                TerrariaWhipGeometry geometry = TerrariaWhipGeometry.renderModel(kind);
                if(kind==TerrariaWhipMotion.Kind.DARK_HARVEST){
                    geometry.renderWorldDarkHandle(grip,handleAxis,
                            pose,buffers,camera,light,OverlayTexture.NO_OVERLAY);
                    usedDark=true;
                }
                boolean firstPersonPossession=kind==TerrariaWhipMotion.Kind.POSSESSION
                        &&living==minecraft.player&&minecraft.options.getCameraType().isFirstPerson()
                        &&event.getCamera().getEntity()==living;
                if(firstPersonPossession){
                    geometry.renderLash(kind,visual.motion.variant(lash),points,
                            visual.motion.aim,pose,buffers,camera,light,OverlayTexture.NO_OVERLAY,
                            event.getCamera(),living.getViewVector(event.getPartialTick()));
                    usedFirstPersonPossession=true;
                }else{
                    geometry.renderLash(kind,visual.motion.variant(lash),points,
                            visual.motion.aim,pose,buffers,camera,light,OverlayTexture.NO_OVERLAY);
                    if(kind==TerrariaWhipMotion.Kind.POSSESSION)usedPossession=true;
                }
                if(kind==TerrariaWhipMotion.Kind.DARK_HARVEST)usedDark=true;
            }
        }
        if(usedDark){
            buffers.endBatch(TerrariaWhipGeometry.mainType(TerrariaWhipMotion.Kind.DARK_HARVEST));
            buffers.endBatch(TerrariaWhipGeometry.cordType());
        }
        if(usedPossession){
            buffers.endBatch(TerrariaWhipGeometry.mainType(TerrariaWhipMotion.Kind.POSSESSION));
        }
        if(usedFirstPersonPossession){
            buffers.endBatch(TerrariaWhipGeometry.firstPersonPossessionType());
        }
    }
}
