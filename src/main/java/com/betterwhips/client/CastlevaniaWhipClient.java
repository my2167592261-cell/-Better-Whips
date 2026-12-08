package com.betterwhips.client;

import com.betterwhips.castlevania.*;
import com.betterwhips.item.WhipHandUtil;
import com.betterwhips.network.CastlevaniaWhipNetwork;
import com.betterwhips.network.ForgePacketBridge;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Camera;
import net.minecraftforge.client.event.RenderGuiEvent;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.renderer.GameRenderer;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import net.minecraftforge.client.event.RenderArmEvent;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.npc.Villager;
import com.betterwhips.village.WhipmasterVillage;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.event.TickEvent;
import java.util.*;

public final class CastlevaniaWhipClient {
    private record Attack(CastlevaniaWhipKind kind,InteractionHand hand,Vec3 aim,long started) {}
    private record Held(InteractionHand hand,CastlevaniaWhipMotion.State motion) {}
    private record Context(LivingEntity owner,HumanoidArm arm,boolean firstPerson) {}
    private record Socket(InteractionHand hand,CastlevaniaWhipKind kind,Vec3 root,Vec3 axis) {}
    private static final Map<Integer,Socket> SOCKETS=new HashMap<>();
    private static final double SOCKET_Y=4.5/16.0;
    private static final Map<Integer,Attack> ACTIVE=new HashMap<>();
    // NPCs play complete server-committed swings on a monotonic local tick clock.
    // Equipment metadata is not an animation start/stop signal.
    private record NpcVisual(long serverTick,long started,Vec3 aim) {}
    private static final Map<Integer,NpcVisual> NPC_VISUAL=new HashMap<>();
    private static final Map<Integer,Long> NPC_LAST_START=new HashMap<>();
    private static final Map<Integer,ArrayDeque<NpcVisual>> NPC_PENDING=new HashMap<>();
    private static long npcClock;
    private static void clearNpcVisuals(){NPC_VISUAL.clear();NPC_LAST_START.clear();NPC_PENDING.clear();npcClock=0;}
    private static boolean npcVisualActive(NpcVisual a){return a!=null&&npcClock>=a.started&&npcClock-a.started<CastlevaniaWhipMotion.DURATION;}
    private static final Map<Integer,Held> STATES=new HashMap<>();
    private static final ThreadLocal<ArrayDeque<Context>> CONTEXT=ThreadLocal.withInitial(ArrayDeque::new);
    private static net.minecraft.client.multiplayer.ClientLevel level;
    private static long next;
    private static InteractionHand pressedHand;
    private static long pressedAt;
    private static boolean wasDown;
    private static CastlevaniaFreeInput freeInput;
    private record TrailPoint(double x,double y,long time) {}
    private record TrailSection(float x,float y,float nx,float ny,float width,int alpha) {}
    private static final ArrayDeque<TrailPoint> TRAIL=new ArrayDeque<>();
    private static final long TRAIL_NANOS=320_000_000L;
    private static double cursorX,cursorY;
    private static void clearTrail(){TRAIL.clear();cursorX=cursorY=0;}
    private static boolean freeControlsValid(Minecraft mc){
        return freeInput!=null&&mc.player!=null&&mc.screen==null&&!mc.isPaused()&&mc.isWindowActive()&&pressedHand!=null&&mc.player.isAlive()&&!mc.player.isSpectator()&&!mc.player.isUsingItem()&&hand(mc.player)==pressedHand&&WhipInput.held(mc,pressedHand);
    }
    private static void updateDirection(Minecraft mc){
        if(!freeControlsValid(mc))return;
        freeInput.orient(Vec3.directionFromRotation(0,mc.player.getYRot()));
    }
    private static void pruneTrail(long now){
        while(!TRAIL.isEmpty()&&now-TRAIL.peekFirst().time>TRAIL_NANOS)TRAIL.removeFirst();
    }
    private static void recordTrail(double oldX,double oldY){
        if(Math.hypot(cursorX-oldX,cursorY-oldY)<.01)return;
        long now=System.nanoTime();pruneTrail(now);
        TrailPoint last=TRAIL.peekLast();
        if(last==null||Math.hypot(last.x-oldX,last.y-oldY)>.5){TRAIL.clear();TRAIL.add(new TrailPoint(oldX,oldY,now));}
        int count=Math.max(1,Math.min(24,(int)Math.ceil(Math.hypot(cursorX-oldX,cursorY-oldY)/5)));
        long start=TRAIL.peekLast().time;
        for(int i=1;i<=count;i++){
            double t=i/(double)count;
            TRAIL.add(new TrailPoint(oldX+(cursorX-oldX)*t,oldY+(cursorY-oldY)*t,start+(long)((now-start)*t)));
        }
        while(TRAIL.size()>192)TRAIL.removeFirst();
    }
    public static void onRenderTick(TickEvent.RenderTickEvent event){
        if(event.phase==TickEvent.Phase.START)updateDirection(Minecraft.getInstance());
    }
    private static void trailVertex(BufferBuilder b,Matrix4f matrix,TrailSection p,float side,int alpha){
        b.vertex(matrix,p.x+p.nx*p.width*side,p.y+p.ny*p.width*side,0).color(255,255,255,alpha).endVertex();
    }
    private static void trailBand(BufferBuilder b,Matrix4f m,TrailSection a,TrailSection c,float lo,float hi,boolean left){
        trailVertex(b,m,a,lo,left?0:a.alpha);trailVertex(b,m,a,hi,left?a.alpha:0);
        trailVertex(b,m,c,hi,left?c.alpha:0);trailVertex(b,m,c,lo,left?0:c.alpha);
    }
    public static void onRenderGui(RenderGuiEvent.Post event){
        Minecraft mc=Minecraft.getInstance();
        if(mc.options.hideGui||!freeControlsValid(mc))return;
        long now=System.nanoTime();pruneTrail(now);
        var gui=event.getGuiGraphics();float cx=gui.guiWidth()*.5F,cy=gui.guiHeight()*.5F;
        if(TRAIL.size()>1){
            var samples=new ArrayList<>(TRAIL);var sections=new ArrayList<TrailSection>();
            for(int i=0;i<samples.size();i++){
                TrailPoint p=samples.get(i),a=samples.get(Math.max(0,i-1)),c=samples.get(Math.min(samples.size()-1,i+1));
                double dx=c.x-a.x,dy=c.y-a.y,len=Math.hypot(dx,dy);
                if(len<1e-6){dx=p.x-a.x;dy=p.y-a.y;len=Math.hypot(dx,dy);}
                if(len<1e-6){dx=c.x-p.x;dy=c.y-p.y;len=Math.hypot(dx,dy);}
                if(len<1e-6)continue;
                double fade=Mth.clamp(1-(now-p.time)/(double)TRAIL_NANOS,0,1);
                double ageWidth=Math.sqrt(fade)*Math.min(1,i/2.0);
                double speed=len/Math.max(1,(c.time-a.time)/1_000_000.0);
                float width=(float)((2.8+Math.min(2.2,speed*.8))*ageWidth);
                if(i==samples.size()-1)width*=.75F;
                sections.add(new TrailSection(cx+(float)p.x,cy+(float)p.y,(float)(-dy/len),(float)(dx/len),width,(int)(104*fade)));
            }
            if(sections.size()>1){
                gui.flush();RenderSystem.enableBlend();RenderSystem.defaultBlendFunc();RenderSystem.disableDepthTest();RenderSystem.disableCull();
                RenderSystem.setShaderColor(1,1,1,1);RenderSystem.setShader(GameRenderer::getPositionColorShader);
                Matrix4f matrix=gui.pose().last().pose();
                BufferBuilder buffer=Tesselator.getInstance().getBuilder();buffer.begin(VertexFormat.Mode.QUADS,DefaultVertexFormat.POSITION_COLOR);
                try{
                    for(int i=1;i<sections.size();i++){
                        TrailSection a=sections.get(i-1),c=sections.get(i);
                        trailBand(buffer,matrix,a,c,-1,0,true);trailBand(buffer,matrix,a,c,0,1,false);
                    }
                    BufferUploader.drawWithShader(buffer.end());
                }finally{RenderSystem.enableCull();RenderSystem.enableDepthTest();RenderSystem.disableBlend();}
            }
        }
        int x=(int)Math.round(Mth.clamp(cx+cursorX,1,gui.guiWidth()-2)),y=(int)Math.round(Mth.clamp(cy+cursorY,1,gui.guiHeight()-2));
        gui.fill(x-1,y-1,x+2,y+2,0x60FFFFFF);
    }

    private record Free(InteractionHand hand,Vec3 axis,Vec3 force,long tick) {}
    private static final Map<Integer,Free> FREE=new HashMap<>();
    private record Returning(InteractionHand hand,long tick) {}
    private static final Map<Integer,Returning> RETURNING=new HashMap<>();
    private static void markReturning(int entity,InteractionHand hand,long tick){RETURNING.put(entity,new Returning(hand,tick));}
    private static double freeWeight(Player player,InteractionHand hand,float partial){
        if(freeFor(player,hand))return 1;
        Returning r=RETURNING.get(player.getId());if(r==null||r.hand!=hand||ACTIVE.containsKey(player.getId()))return 0;
        double t=Mth.clamp((player.level().getGameTime()-r.tick+partial)/3.0,0,1);return 1-t*t*(3-2*t);
    }
    private static final long HOLD_NANOS=180_000_000L;

    private static CastlevaniaWhipNetwork.FreeInput inputPacket(InteractionHand hand,boolean active,Vec3 axis,Vec3 force){
        return new CastlevaniaWhipNetwork.FreeInput(hand==InteractionHand.OFF_HAND,active,axis.x,axis.y,axis.z,force.x,force.y,force.z);
    }
    private static void stopFree(Minecraft mc){
        if(freeInput!=null&&pressedHand!=null&&mc.player!=null&&mc.getConnection()!=null){
            ForgePacketBridge.sendToServer(inputPacket(pressedHand,false,Vec3.ZERO,Vec3.ZERO));
            FREE.remove(mc.player.getId());markReturning(mc.player.getId(),pressedHand,mc.player.level().getGameTime());
        }
        freeInput=null;clearTrail();
    }
    public static boolean consumeMouse(double dx,double dy){
        Minecraft mc=Minecraft.getInstance();
        if(!freeControlsValid(mc)){return false;}
        if(!Double.isFinite(dx)||!Double.isFinite(dy))return true;
        double sensitivity=mc.options.sensitivity().get()*.6+.2;
        double scale=sensitivity*sensitivity*sensitivity*8;
        updateDirection(mc);
        double pixels=Math.max(1,mc.getWindow().getGuiScale());
        double limitX=Math.max(1,mc.getWindow().getGuiScaledWidth()*.5-2),limitY=Math.max(1,mc.getWindow().getGuiScaledHeight()*.5-2);
        double oldX=Mth.clamp(cursorX,-limitX,limitX),oldY=Mth.clamp(cursorY,-limitY,limitY);
        cursorX=Mth.clamp(oldX+dx/pixels,-limitX,limitX);cursorY=Mth.clamp(oldY+dy/pixels,-limitY,limitY);
        double usedX=(cursorX-oldX)*pixels,usedY=(cursorY-oldY)*pixels;
        double extraX=dx-usedX,extraY=dy-usedY;
        double invert=mc.options.invertYMouse().get()?-1:1;
        recordTrail(oldX,oldY);
        freeInput.move(usedX*scale,-usedY*scale*invert);
        if(Math.abs(extraX)>1e-5||Math.abs(extraY)>1e-5)mc.player.turn(extraX*scale,extraY*scale*invert);
        return true;
    }
    private static boolean freeFor(Player player,InteractionHand hand){Free f=FREE.get(player.getId());return f!=null&&f.hand==hand;}
    private static void controls(Minecraft mc,InteractionHand hand,long now){
        boolean allowed=hand!=null&&mc.screen==null&&mc.isWindowActive()&&mc.player.isAlive()&&!mc.player.isSpectator()&&!mc.player.isUsingItem();
        boolean down=allowed&&WhipInput.held(mc,hand);
        if(!down||pressedHand!=hand){stopFree(mc);pressedHand=null;}
        if(down&&!wasDown){pressedHand=hand;pressedAt=System.nanoTime();start(mc.player,hand);}
        if(down&&pressedHand==hand&&System.nanoTime()-pressedAt>=HOLD_NANOS){
            if(freeInput==null){
                freeInput=new CastlevaniaFreeInput(Vec3.directionFromRotation(0,mc.player.getYRot()));
                ACTIVE.remove(mc.player.getId());clearTrail();
            }
            updateDirection(mc);
            Vec3 axis=freeInput.axis(),force=freeInput.takeForce();
            FREE.put(mc.player.getId(),new Free(hand,axis,force,now));
            ForgePacketBridge.sendToServer(inputPacket(hand,true,axis,force));
        }
        wasDown=down;
    }

    private CastlevaniaWhipClient(){}

    public static void pushContext(LivingEntity owner,HumanoidArm arm,boolean firstPerson){CONTEXT.get().push(new Context(owner,arm,firstPerson));}
    public static void popContext(){var c=CONTEXT.get();if(!c.isEmpty())c.pop();if(c.isEmpty())CONTEXT.remove();}
    private static void checkLevel(){var current=Minecraft.getInstance().level;if(current!=level){clearTrail();CastlevaniaTipTrail.clear();CastlevaniaFreeWind.clear();ACTIVE.clear();clearNpcVisuals();STATES.clear();SOCKETS.clear();FREE.clear();RETURNING.clear();freeInput=null;pressedHand=null;wasDown=false;next=Long.MIN_VALUE;level=current;}}
    private static boolean valid(LivingEntity owner,Attack a){return owner.isAlive()&&owner.getItemInHand(a.hand).getItem() instanceof CastlevaniaWhipItem item&&item.kind()==a.kind&&owner.level().getGameTime()-a.started<CastlevaniaWhipMotion.DURATION;}
    private static Held held(Player owner,HumanoidArm arm,CastlevaniaWhipKind kind){
        Held h=STATES.get(owner.getId());
        if(h==null||h.motion.kind()!=kind||!h.motion.hasPose())return null;
        InteractionHand hand=arm==owner.getMainArm()?InteractionHand.MAIN_HAND:InteractionHand.OFF_HAND;
        return h.hand==hand&&owner.getItemInHand(hand).getItem() instanceof CastlevaniaWhipItem item&&item.kind()==kind?h:null;
    }
    private static double attackWeight(Player player,InteractionHand hand,float partial){
        double free=freeWeight(player,hand,partial);if(free>0)return free;
        Attack a=ACTIVE.get(player.getId());
        if(a==null||a.hand!=hand||!valid(player,a))return 0;
        double age=player.level().getGameTime()-a.started-1+partial;
        Held h=STATES.get(player.getId());
        double release=h!=null&&h.hand==hand?h.motion.releaseAt():CastlevaniaWhipMotion.RECOIL_TICK;
        double in=Mth.clamp(age/CastlevaniaWhipMotion.WINDUP_TICK,0,1),out=Mth.clamp((age-release)/CastlevaniaWhipMotion.RETURN_TICKS,0,1);
        return in*in*(3-2*in)*(1-out*out*(3-2*out));
    }
    private static Vec3 fromMatrix(Matrix4f matrix,Vec3 point){
        Vector3f v=matrix.transformPosition(point.toVector3f());return new Vec3(v.x,v.y,v.z);
    }
    private static Vec3 toLocal(Vec3 world,WhipWorldRenderSpace.Capture view,Matrix4f inverse){
        return fromMatrix(inverse,view.toVertex(world));
    }
    private static boolean invertible(Matrix4f matrix){float d=matrix.determinant();return Float.isFinite(d)&&Math.abs(d)>1e-8F;}
    private static double rootFade(double t){t=Mth.clamp(t,0,1);return 1-t*t*(3-2*t);}
    private static boolean holding(Player player,InteractionHand hand,float partial){
        Attack a=ACTIVE.get(player.getId());
        if(a==null||a.hand!=hand||!valid(player,a))return false;
        double age=player.level().getGameTime()-a.started-1+partial;
        return age>=CastlevaniaWhipMotion.STRIKE_TICK&&age<CastlevaniaWhipMotion.RECOIL_TICK;
    }
    static Vec3[] corrected(CastlevaniaWhipMotion.Pose pose,Vec3 root,Vec3 axis,CastlevaniaWhipKind kind,boolean holding){
        Vec3[] points=pose.points().clone();Vec3 delta=root.subtract(points[0]);
        Vec3 a=pose.axis().normalize(),b=axis.normalize();double alignment=a.dot(b);
        if(holding&&alignment>.866){
            Vec3 originalRoot=points[0],cross=a.cross(b);
            for(int i=0;i<points.length;i++){
                Vec3 relative=points[i].subtract(originalRoot);
                Vec3 rotated=relative.add(cross.cross(relative)).add(cross.cross(cross.cross(relative)).scale(1/(1+alignment)));
                points[i]=root.add(rotated);
            }
            return points;
        }
        for(int i=0;i<points.length;i++)points[i]=points[i].add(delta.scale(rootFade(i/(double)(points.length-1))));
        points[0]=root;
        CastlevaniaWhipMotion.constrainRoot(points,axis,kind);
        return points;
    }
    private static Vec3 firstPersonOffset(Player player,HumanoidArm arm,float partial){
        InteractionHand hand=arm==player.getMainArm()?InteractionHand.MAIN_HAND:InteractionHand.OFF_HAND;
        if(!(player.getItemInHand(hand).getItem() instanceof CastlevaniaWhipItem item))return Vec3.ZERO;
        Held h=held(player,arm,item.kind());Attack a=ACTIVE.get(player.getId());
        double free=freeWeight(player,hand,partial);
        if(h==null||(free<=0&&(a==null||a.hand!=hand||!valid(player,a))))return Vec3.ZERO;
        var pose=h.motion.sample(partial);
        double side=arm==HumanoidArm.RIGHT?1:-1;
        Vec3 idle=player.getEyePosition(partial).add(pose.right().scale(side*.32)).add(0,-.78,0).add((a==null?player.getLookAngle():a.aim).normalize().scale(.18));
        Vec3 delta=WhipFirstPersonFov.worldVectorToCamera(pose.palm().subtract(idle),Minecraft.getInstance().gameRenderer.getMainCamera());
        return delta.scale(free>0?free:.85);
    }
    public static void applyFirstPersonItemTransform(PoseStack stack,Player player,HumanoidArm arm,float partial,float equip){
        float side=arm==HumanoidArm.RIGHT?1:-1;
        Vec3 offset=firstPersonOffset(player,arm,partial);
        WhipFirstPersonFov.applyToViewModel(stack);
        stack.translate(side*.56,-.52-equip*.60,-.72);
        stack.translate(offset.x,offset.y,offset.z);
        stack.translate(side*.025,.055,-.035);
        stack.mulPose(Axis.YP.rotationDegrees(side*42));
        stack.mulPose(Axis.XP.rotationDegrees(-22));
        stack.mulPose(Axis.ZP.rotationDegrees(-side*8));
    }
    public static void onRenderArm(RenderArmEvent event){
        Player player=event.getPlayer();HumanoidArm arm=event.getArm();
        InteractionHand hand=arm==player.getMainArm()?InteractionHand.MAIN_HAND:InteractionHand.OFF_HAND;
        if(!(player.getItemInHand(hand).getItem() instanceof CastlevaniaWhipItem item))return;
        float partial=Minecraft.getInstance().getFrameTime();Vec3 offset=firstPersonOffset(player,arm,partial);
        PoseStack stack=event.getPoseStack();WhipFirstPersonFov.applyToViewModel(stack);
        stack.translate((arm==HumanoidArm.RIGHT?1:-1)*.025,-.035,0);
        stack.translate(offset.x,offset.y,offset.z);
        Held h=held(player,arm,item.kind());double weight=attackWeight(player,hand,partial);
        if(h!=null&&weight>0){
            Vec3 axis=WhipFirstPersonFov.worldVectorToCamera(h.motion.sample(partial).axis(),Minecraft.getInstance().gameRenderer.getMainCamera());
            stack.mulPose(Axis.XP.rotation((float)(Math.atan2(-axis.z,-axis.y)*weight*.55)));
            if(freeWeight(player,hand,partial)>0)stack.mulPose(Axis.ZP.rotation((float)(Math.atan2(axis.x,Math.hypot(axis.y,axis.z))*weight)));
        }
    }
    static void orientHeld(CastlevaniaWhipKind kind,PoseStack stack){
        Context c=CONTEXT.get().peek();if(c==null||!(c.owner instanceof Player player))return;
        Held h=held(player,c.arm,kind);if(h==null)return;
        float partial=Minecraft.getInstance().getFrameTime();double weight=attackWeight(player,h.hand,partial);if(weight<=0)return;
        var pose=h.motion.sample(partial);Camera camera=Minecraft.getInstance().gameRenderer.getMainCamera();
        Matrix4f matrix=new Matrix4f(stack.last().pose());if(!invertible(matrix))return;
        WhipWorldRenderSpace.Capture view=WhipWorldRenderSpace.capture(player,camera,c.firstPerson);
        if(view==null)return;
        Matrix4f inverse=matrix.invert();
        Vec3 origin=toLocal(pose.palm(),view,inverse);
        Vec3 direction=toLocal(pose.palm().add(pose.axis()),view,inverse).subtract(origin).normalize();
        if(direction.lengthSqr()<1e-9)return;
        Quaternionf rotation=new Quaternionf().rotationTo(0,1,0,(float)direction.x,(float)direction.y,(float)direction.z);
        stack.mulPose(new Quaternionf().slerp(rotation,(float)weight));
    }
    static boolean shadowActive(net.minecraft.world.item.ItemDisplayContext display){
        Context c=CONTEXT.get().peek();return c!=null&&WhipShadowPass.active(display,c.owner);
    }
    static void renderShadow(CastlevaniaWhipKind kind,PoseStack stack,MultiBufferSource buffers,int light,int overlay){
        Context c=CONTEXT.get().peek();if(c==null||!(c.owner instanceof Player player))return;
        var geometry=CastlevaniaWhipGeometry.get(kind);
        var out=buffers.getBuffer(geometry.type);
        geometry.renderHandle(stack,out,light,overlay);
        Held h=STATES.get(player.getId());if(h==null||h.motion.kind()!=kind||WhipHandUtil.arm(player,h.hand)!=c.arm)return;
        var sample=h.motion.sample(WhipShadowPass.partial());if(sample==null)return;
        Vec3 root=WhipShadowPass.world(stack,new Vec3(0,SOCKET_Y,0));
        Vec3[] path=WhipShadowPass.attach(sample.points(),root,0);if(path==null)return;
        WhipShadowPass.worldPose(stack,()->geometry.renderLash(path,sample.right(),stack,out,WhipShadowPass.origin(),light,overlay));
    }
    static void renderHeldLash(CastlevaniaWhipKind kind,PoseStack stack,VertexConsumer out,MultiBufferSource buffers,int light,int overlay){
        Context c=CONTEXT.get().peek();if(c==null||!(c.owner instanceof Player player)||ShaderCompat.isIrisShadowPass())return;
        Held h=held(player,c.arm,kind);if(h==null)return;
        Minecraft mc=Minecraft.getInstance();Camera camera=mc.gameRenderer.getMainCamera();
        var pose=h.motion.sample(mc.getFrameTime());Matrix4f matrix=new Matrix4f(stack.last().pose());
        if(!invertible(matrix))return;
        Vec3 raw=fromMatrix(matrix,new Vec3(0,SOCKET_Y,0));
        WhipWorldRenderSpace.Capture view=WhipWorldRenderSpace.capture(player,camera,c.firstPerson);
        if(view==null)return;
        Vec3 root=view.toWorld(raw);
        Vec3 axis=view.toWorld(fromMatrix(matrix,new Vec3(0,SOCKET_Y+.25,0))).subtract(root).normalize();
        boolean captured=Double.isFinite(root.lengthSqr())&&root.distanceToSqr(player.getEyePosition())<6.25;
        if(!c.firstPerson){
            if(captured)SOCKETS.put(player.getId(),new Socket(h.hand,kind,root,axis));
            return;
        }
        if(!attachedFirstPerson(mc,player,camera))return;
        if(!captured){root=pose.points()[0];axis=pose.axis();}
        Vec3[] world=corrected(pose,root,axis,kind,holding(player,h.hand,mc.getFrameTime())),local=new Vec3[world.length];Matrix4f inverse=matrix.invert();
        for(int i=0;i<world.length;i++)local[i]=toLocal(world[i],view,inverse);
        Vec3 delta=new Vec3(0,SOCKET_Y,0).subtract(local[0]);
        for(int i=0;i<local.length;i++)local[i]=local[i].add(delta.scale(rootFade(i/(double)(local.length-1))));
        CastlevaniaWhipMotion.constrainRoot(local,new Vec3(0,1,0),kind);
        Vec3 right=toLocal(root.add(pose.right()),view,inverse).subtract(toLocal(root,view,inverse)).normalize();
        CastlevaniaWhipGeometry.get(kind).renderHandLash(local,world,right,stack,out,light,overlay,player,camera.getPosition());
        if(kind==CastlevaniaWhipKind.FLAME){
            // Draw opaque weapon depth before the spatial flame. Flush the flame
            // while the first-person projection and framebuffer are still bound.
            if(buffers instanceof MultiBufferSource.BufferSource batch)batch.endBatch(CastlevaniaWhipGeometry.get(kind).type);
            Vec3 base=toLocal(root,view,inverse);
            Vec3 bx=toLocal(root.add(1,0,0),view,inverse).subtract(base);
            Vec3 by=toLocal(root.add(0,1,0),view,inverse).subtract(base);
            Vec3 bz=toLocal(root.add(0,0,1),view,inverse).subtract(base);
            CastlevaniaWhipGeometry.get(kind).renderFlameLash(local,world,right,stack,buffers,camera.getPosition(),player,h.motion,mc.getFrameTime(),bx,by,bz,true);
            if(buffers instanceof MultiBufferSource.BufferSource batch){
                batch.endBatch(CastlevaniaFlameMesh.FALLBACK);
            }
        }
    }
    private static boolean attachedFirstPerson(Minecraft mc,Player player,Camera camera){
        return player==mc.player&&mc.options.getCameraType().isFirstPerson()&&camera.getEntity()==player&&camera.getPosition().distanceToSqr(player.getEyePosition())<=2.25;
    }
    private static InteractionHand hand(Player player){for(InteractionHand h:InteractionHand.values())if(player.getItemInHand(h).getItem() instanceof CastlevaniaWhipItem item&&WhipHandUtil.usableHand(player,item)==h)return h;return null;}
    private static void start(Player player,InteractionHand hand){
        checkLevel();long now=player.level().getGameTime();if(now<next||player.isUsingItem()||!player.isAlive()||player.isSpectator())return;
        if(!(player.getItemInHand(hand).getItem() instanceof CastlevaniaWhipItem item))return;
        next=now+WhipHandUtil.attackPeriodTicks(player,item,CastlevaniaWhipMotion.DURATION);
        ACTIVE.put(player.getId(),new Attack(item.kind(),hand,player.getLookAngle(),now));
        ForgePacketBridge.sendToServer(new CastlevaniaWhipNetwork.Request(hand==InteractionHand.OFF_HAND));
    }
    public static void onInteractionKey(InputEvent.InteractionKeyMappingTriggered event){
        Minecraft mc=Minecraft.getInstance();if(mc.player==null||mc.screen!=null)return;
        InteractionHand hand=hand(mc.player);
        if(freeInput!=null&&(event.isAttack()||event.isUseItem())){event.setCanceled(true);event.setSwingHand(false);return;}
        if(hand!=null&&WhipInput.matches(event,hand)&&!wasDown){
            pressedHand=hand;pressedAt=System.nanoTime();wasDown=true;start(mc.player,hand);
        }
    }
    public static void onClientTick(TickEvent.ClientTickEvent event){
        if(event.phase!=TickEvent.Phase.END)return;checkLevel();Minecraft mc=Minecraft.getInstance();if(level==null||mc.player==null)return;if(mc.isPaused()){CastlevaniaFreeWind.clear();stopFree(mc);pressedHand=null;wasDown=false;return;}
        npcClock++;
        // Expire only after the complete visual interval; never rewind a swing.
        NPC_VISUAL.entrySet().removeIf(e->npcClock-e.getValue().started>=CastlevaniaWhipMotion.DURATION);
        NPC_PENDING.entrySet().removeIf(e->{
            int id=e.getKey();var queue=e.getValue();
            while(!queue.isEmpty()&&npcClock-queue.peekFirst().started>40)queue.removeFirst();
            if(!queue.isEmpty()&&!NPC_VISUAL.containsKey(id)&&level.getEntity(id) instanceof Villager v&&v.isAlive()&&WhipmasterVillage.isWhipmaster(v)) {
                NpcVisual next=queue.removeFirst();
                NPC_VISUAL.put(id,new NpcVisual(next.serverTick,npcClock,next.aim));
            }
            return queue.isEmpty();
        });
        NPC_LAST_START.keySet().removeIf(id->level.getEntity(id)==null&&!NPC_PENDING.containsKey(id)&&!NPC_VISUAL.containsKey(id));
        ACTIVE.entrySet().removeIf(e->{
            if(!(level.getEntity(e.getKey()) instanceof LivingEntity owner))return true;
            Attack a=e.getValue();
            return !valid(owner,a);
        });
        InteractionHand hand=hand(mc.player);
        controls(mc,hand,level.getGameTime());
        FREE.entrySet().removeIf(e->{
            if(level.getGameTime()-e.getValue().tick>6){markReturning(e.getKey(),e.getValue().hand,level.getGameTime());return true;}
            return !(level.getEntity(e.getKey()) instanceof Player owner)||hand(owner)!=e.getValue().hand;
        });
        RETURNING.entrySet().removeIf(e->level.getGameTime()-e.getValue().tick>=3);
        Set<Integer> seen=new HashSet<>();
        long now=level.getGameTime();
        for(Player player:level.players()) {
            InteractionHand h=hand(player);
            if(h==null||!player.isAlive()||player.isSpectator()||!WhipPerformanceTuning.shouldRenderMain(player,mc.player.position()))continue;
            CastlevaniaWhipItem item=(CastlevaniaWhipItem)player.getItemInHand(h).getItem();
            Held state=STATES.get(player.getId());
            if(state==null||state.hand!=h||state.motion.kind()!=item.kind()) {
                state=new Held(h,new CastlevaniaWhipMotion.State(item.kind()));STATES.put(player.getId(),state);
            }
            Attack a=ACTIVE.get(player.getId());
            boolean active=a!=null&&a.hand==h&&a.kind==item.kind()&&valid(player,a);
            Free f=FREE.get(player.getId());if(f!=null&&f.hand!=h)f=null;
            int steps=WhipPerformanceTuning.capRemoteSubsteps(player,active||f!=null?24:7);
            state.motion.tick(level,player,h,active?a.aim:player.getLookAngle(),active?a.started:Long.MIN_VALUE,now,steps,f==null?null:f.axis,f==null||now-f.tick>1?Vec3.ZERO:f.force);
            CastlevaniaTipTrail.update(player.getId(),item.kind(),h,state.motion,now,f!=null,active);
            CastlevaniaFreeWind.update(player.getId(),item.kind(),state.motion,f!=null);
            seen.add(player.getId());
        }
        for(var entity:level.entitiesForRendering()) {
            if(!(entity instanceof Villager v)||!v.isAlive()||!WhipmasterVillage.isWhipmaster(v)||v.distanceToSqr(mc.player)>128*128)continue;
            NpcVisual a=NPC_VISUAL.get(v.getId());
            boolean active=npcVisualActive(a);
            if(!active&&!(v.getMainHandItem().getItem() instanceof CastlevaniaWhipItem item&&item.kind()==CastlevaniaWhipKind.LEATHER))continue;
            Held state=STATES.get(v.getId());
            if(state==null||state.motion.kind()!=CastlevaniaWhipKind.LEATHER){state=new Held(InteractionHand.MAIN_HAND,new CastlevaniaWhipMotion.State(CastlevaniaWhipKind.LEATHER));STATES.put(v.getId(),state);}
            state.motion.tick(level,v,InteractionHand.MAIN_HAND,active?a.aim:Vec3.directionFromRotation(0,v.getYRot()),active?a.started:Long.MIN_VALUE,npcClock,active?24:7);
            seen.add(v.getId());
        }
        STATES.keySet().retainAll(seen);CastlevaniaTipTrail.retain(seen);CastlevaniaFreeWind.retain(seen);
    }
    static CastlevaniaWhipMotion.Pose npcPose(Villager v,float partial){
        Held h=STATES.get(v.getId());
        return h==null?null:h.motion.sample(partial);
    }
    static Vec3 npcAim(Villager v){
        NpcVisual a=NPC_VISUAL.get(v.getId());
        return npcVisualActive(a)?a.aim:null;
    }
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event){clearTrail();CastlevaniaTipTrail.clear();CastlevaniaFreeWind.clear();ACTIVE.clear();clearNpcVisuals();STATES.clear();SOCKETS.clear();FREE.clear();RETURNING.clear();freeInput=null;pressedHand=null;wasDown=false;next=Long.MIN_VALUE;level=null;}
    public static void acceptFree(CastlevaniaWhipNetwork.FreeState packet){
        checkLevel();Minecraft mc=Minecraft.getInstance();if(level==null||mc.player==null||packet.entityId()==mc.player.getId())return;
        var m=packet.input();if(!m.active()){Free old=FREE.remove(packet.entityId());if(old!=null)markReturning(packet.entityId(),old.hand,level.getGameTime());return;}
        InteractionHand hand=m.offhand()?InteractionHand.OFF_HAND:InteractionHand.MAIN_HAND;
        FREE.put(packet.entityId(),new Free(hand,new Vec3(m.ax(),m.ay(),m.az()),new Vec3(m.fx(),m.fy(),m.fz()),level.getGameTime()));
        ACTIVE.remove(packet.entityId());
    }
    public static void acceptNpc(CastlevaniaWhipNetwork.NpcStarted packet){
        checkLevel();if(level==null)return;
        int id=packet.entityId();
        if(packet.tick()<=NPC_LAST_START.getOrDefault(id,Long.MIN_VALUE))return;
        NPC_LAST_START.put(id,packet.tick());
        var queue=NPC_PENDING.computeIfAbsent(id,key->new ArrayDeque<>());
        queue.addLast(new NpcVisual(packet.tick(),npcClock,new Vec3(packet.x(),packet.y(),packet.z())));
    }
    public static void accept(CastlevaniaWhipNetwork.Started packet){
        checkLevel();if(level==null||packet.kind()<0||packet.kind()>=CastlevaniaWhipKind.values().length)return;
        if(FREE.containsKey(packet.entityId()))return;
        Attack old=ACTIVE.get(packet.entityId());CastlevaniaWhipKind kind=CastlevaniaWhipKind.values()[packet.kind()];InteractionHand hand=packet.offhand()?InteractionHand.OFF_HAND:InteractionHand.MAIN_HAND;
        boolean local=Minecraft.getInstance().player!=null&&packet.entityId()==Minecraft.getInstance().player.getId();
        long started=local&&old!=null&&old.kind==kind&&old.hand==hand&&Math.abs(old.started-packet.tick())<=3?old.started:packet.tick();
        ACTIVE.put(packet.entityId(),new Attack(kind,hand,new Vec3(packet.x(),packet.y(),packet.z()),started));
    }
    public static void applyArm(Player player,HumanoidArm arm,ModelPart part,ModelPart sleeve,float partial){
        InteractionHand hand=arm==player.getMainArm()?InteractionHand.MAIN_HAND:InteractionHand.OFF_HAND;
        if(!(player.getItemInHand(hand).getItem() instanceof CastlevaniaWhipItem item))return;
        Held h=held(player,arm,item.kind());double weight=attackWeight(player,hand,partial);
        part.xRot=-.38F;part.yRot=0;part.zRot=0;
        if(h!=null&&weight>0){
            var pose=h.motion.sample(partial);
            float bodyYaw=Mth.rotLerp(partial,player.yBodyRotO,player.yBodyRot);
            Vec3 bodyRight=Vec3.directionFromRotation(0,bodyYaw).cross(new Vec3(0,1,0)).normalize();
            Vec3 shoulder=player.getEyePosition(partial).add(bodyRight.scale((arm==HumanoidArm.RIGHT?1:-1)*.32)).add(0,-.30,0);
            Vec3 d=pose.palm().subtract(shoulder);
            if(freeWeight(player,hand,partial)>0){
                Vec3 forward=Vec3.directionFromRotation(0,bodyYaw);
                double lateral=d.dot(bodyRight),front=d.dot(forward);
                part.xRot=-.38F+(float)(Mth.wrapDegrees((float)Math.toDegrees(Math.atan2(-front,-d.y)+.38))*Mth.DEG_TO_RAD*weight);part.yRot=0;
                part.zRot=(float)(Math.atan2(lateral,Math.hypot(front,d.y))*weight);
                sleeve.copyFrom(part);return;
            }
            Attack a=ACTIVE.get(player.getId());
            Vec3 aim=a==null?player.getLookAngle():a.aim;
            Vec3 forward=new Vec3(aim.x,0,aim.z).normalize();
            if(forward.lengthSqr()<1e-8)forward=Vec3.directionFromRotation(0,bodyYaw);
            float pitch=(float)Math.atan2(-d.dot(forward),-d.y);
            float yaw=Mth.wrapDegrees((float)Math.toDegrees(Math.atan2(-forward.x,forward.z))-bodyYaw)*Mth.DEG_TO_RAD;
            part.xRot=-.38F+Mth.wrapDegrees((pitch+.38F)*Mth.RAD_TO_DEG)*Mth.DEG_TO_RAD*(float)weight;
            part.yRot=yaw*(float)weight;
            double lateral=d.dot(forward.cross(new Vec3(0,1,0)));
            part.zRot=(float)(Mth.clamp(Math.atan2(lateral,Math.max(.05,Math.hypot(d.dot(forward),d.y))),-.65,.65)*weight);
        }
        sleeve.copyFrom(part);
    }
    public static void onRenderLevel(RenderLevelStageEvent event){
        if(event.getStage()!=RenderLevelStageEvent.Stage.AFTER_ENTITIES||ShaderCompat.isIrisShadowPass())return;
        checkLevel();if(level==null||STATES.isEmpty()){SOCKETS.clear();return;}
        Minecraft mc=Minecraft.getInstance();Vec3 camera=event.getCamera().getPosition();var stack=WhipWorldRenderSpace.pose(event);var buffers=mc.renderBuffers().bufferSource();
        Set<CastlevaniaWhipKind> rendered=EnumSet.noneOf(CastlevaniaWhipKind.class);
        for(var entry:STATES.entrySet()){
            if(!(level.getEntity(entry.getKey()) instanceof Player owner))continue;
            Held h=entry.getValue();if(!owner.isAlive()||!WhipPerformanceTuning.shouldRenderMain(owner,camera)||!(owner.getItemInHand(h.hand).getItem() instanceof CastlevaniaWhipItem item)||item.kind()!=h.motion.kind())continue;
            if(attachedFirstPerson(mc,owner,event.getCamera()))continue;
            var pose=h.motion.sample(event.getPartialTick());if(pose==null)continue;
            var geometry=CastlevaniaWhipGeometry.get(item.kind());
            int light=LevelRenderer.getLightColor(level,BlockPos.containing(pose.palm()));
            Socket socket=SOCKETS.get(owner.getId());
            Vec3[] points=socket!=null&&socket.hand==h.hand&&socket.kind==item.kind()?corrected(pose,socket.root,socket.axis,item.kind(),holding(owner,h.hand,event.getPartialTick())):pose.points();
            geometry.renderWorldLash(points,pose.right(),stack,buffers,camera,light,OverlayTexture.NO_OVERLAY,level);
            rendered.add(item.kind());
        }
        for(var kind:rendered)buffers.endBatch(CastlevaniaWhipGeometry.get(kind).type);
        if(rendered.contains(CastlevaniaWhipKind.FLAME)){
            for(var entry:STATES.entrySet()){
                Held h=entry.getValue();
                if(h.motion.kind()!=CastlevaniaWhipKind.FLAME||!(level.getEntity(entry.getKey()) instanceof Player owner)||!owner.isAlive()||!WhipPerformanceTuning.shouldRenderMain(owner,camera)||attachedFirstPerson(mc,owner,event.getCamera())||!(owner.getItemInHand(h.hand).getItem() instanceof CastlevaniaWhipItem item)||item.kind()!=CastlevaniaWhipKind.FLAME)continue;
                var pose=h.motion.sample(event.getPartialTick());if(pose==null)continue;
                Socket socket=SOCKETS.get(owner.getId());
                Vec3[] points=socket!=null&&socket.hand==h.hand&&socket.kind==item.kind()?corrected(pose,socket.root,socket.axis,item.kind(),holding(owner,h.hand,event.getPartialTick())):pose.points();
                CastlevaniaWhipGeometry.get(item.kind()).renderFlameLash(points,null,pose.right(),stack,buffers,camera,owner,h.motion,event.getPartialTick(),null,null,null,false);
            }
            buffers.endBatch(CastlevaniaFlameMesh.FALLBACK);
        }
        SOCKETS.clear();
        CastlevaniaTipTrail.render(stack,buffers,camera,event.getPartialTick(),level.getGameTime());
    }
}
