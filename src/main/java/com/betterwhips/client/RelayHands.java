package com.betterwhips.client;

import com.betterwhips.relay.*;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RenderHandEvent;
import net.minecraftforge.eventbus.api.*;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import static com.betterwhips.relay.RelayNet.*;

public final class RelayHands {
    private static final ResourceLocation TEXTURE=new ResourceLocation("better_whips","textures/relay/armor.png");
    static RelayRig rig;
    private static RelayGPU gpu;
    private static RelayBufferedMesh bufferedMesh;
    private static final RelayBufferedMesh[] meshes=new RelayBufferedMesh[3];
    private static final boolean[] unavailable=new boolean[3];
    private static boolean failed,renderingArm;
    private static final float RAD=(float)Math.PI/180;
    private static final class Pose {
        final Matrix4f basis=new Matrix4f();
        final int side;
        final boolean camera;
        final Player owner;
        int clip,attack=-1;
        float clearance;
        float frame,time;
        double clock,guard;
        float layer;
        String edgeSystem;
        float edgeAge,shieldAge,shieldPower,consume;
        RelayMotion motion;
        RelayFlex flex;
        float flexWeight;
        RelayEffects.Recovery recovery;
        Pose(Player p,float partial,boolean first){this(p,partial,first,null);}
        Pose(Player p,float partial,boolean first,Vec3 socket){
            owner=p;camera=first;
            side=p.getMainArm()==HumanoidArm.RIGHT?1:-1;
            double now=p.level().getGameTime()+(double)partial;
            RelayClient.State s=RelayClient.of(p);
            clock=now;
            guard=s==null?0:s.guard(now);
            Frame action=null;
            double blend=3.5;
            float yaw=0,viewPitch=0;
            boolean alt=s!=null&&s.inside(now);
            int offset=alt?6:0;
            clip=offset;
            frame=(float)((now*3)%254);
            boolean switching=false;
            if(s!=null){
                if(s.barrier!=null){
                    double age=now-s.barrier.start();
                    shieldAge=(float)age*.05f;
                    shieldPower=(float)(RelayMotion.ease(age/3.)*RelayMotion.ease((s.barrier.duration()-age)/6.));
                }else if(s.release!=null&&s.release.action()==HEAL){
                    double progress=(now-s.release.start())/s.release.duration();
                    consume=(float)(1-RelayMotion.ease(progress));
                    shieldAge=(float)(1-progress);
                    shieldPower=consume;
                }
                if(s.realm!=null&&now-s.realm.start()<43){
                    edgeSystem="R_Form_Swap_1";edgeAge=(float)(now-s.realm.start())*.05f;
                    clip=12;frame=(float)Math.max(0,(now-s.realm.start())*3);switching=true;
                    if(first&&now-s.realm.start()<1.5){

                        clip=0;frame=(float)((now*3)%254);edgeSystem=null;
                    }
                }else if(s.exit!=null&&now-s.exit.start()<43){
                    clip=13;frame=(float)Math.max(0,(now-s.exit.start())*3);switching=true;
                }else if(s.barrier!=null&&now-s.barrier.start()<44){
                    clip=offset+1;frame=(float)Math.max(0,(now-s.barrier.start())*3);
                    layer=(float)(RelayMotion.ease(frame/13)*RelayMotion.ease((132-frame)/18));
                }
                if(s.swinging(now)){
                    Frame f=s.stroke;
                    boolean slam=f.action()==Q;
                    float u=(float)RelayMotion.clock(now-f.start(),f.duration(),slam);
                    action=f;
                    motion=slam?RelayMotion.plunge(u,side,first,alt,s.stopAngle):new RelayMotion(u,false,f.action()==BACK,side,first,alt);
                    blend=Math.max(.8,f.duration()*(slam?.105:.185));
                    float wind=(float)motion.drive;
                    if(slam&&!alt){edgeSystem="Q_Mace_Charge";edgeAge=(float)(now-f.start())*.05f;}
                    if(slam){
                        yaw=Mth.wrapDegrees((float)Math.toDegrees(Math.atan2(-f.dir().x,f.dir().z))-p.getViewYRot(partial))*wind;
                        viewPitch=((float)-Math.toDegrees(Math.asin(Mth.clamp((f.target()==-2?RelayPlunge.groundAim(p,f.dir()):f.dir()).y,-1,1)))-p.getViewXRot(partial))*wind;
                    }
                    attack=offset+(slam?4:3);
                    time=(float)(2*RelayRules.clipFrame(slam?1:0,u));
                    if(!switching){
                        clip=attack;frame=time;attack=-1;
                        layer=(float)(RelayMotion.ease(u/.17)*RelayMotion.ease((1-u)/.23));
                    }
                }
            }
            if(s!=null&&motion==null){
                if(s.mark!=null){
                    double age=now-s.mark.start();action=s.mark;blend=2.4;
                    motion=RelayMotion.cast(age,side,first,alt);
                }
                else if(alt&&now-s.realm.start()<20){
                    action=s.realm;blend=1.35;
                    double castTime=10+Math.max(0,now-s.realm.start());
                    motion=RelayMotion.cast(castTime,side,first,true);

                }
                else if(s.release!=null){
                    action=s.release;blend=2;
                    motion=RelayMotion.exit((now-s.release.start())/s.release.duration(),s.release.action()==HEAL,side,first,alt);
                }
                else if(s.park!=null){
                    action=s.park;
                    motion=new RelayMotion(1,false,s.park.action()==BACK,side,first,alt);
                }
                else if(s.barrier!=null){
                    action=s.barrier;blend=4;
                    double stride=p.walkAnimation.position(partial)*.106;
                    motion=RelayMotion.shield(now-s.barrier.start(),side,first,alt,!first&&p.onGround()&&!p.getAbilities().flying&&p.walkAnimation.speed(partial)>.12?stride-Math.floor(stride):-1);
                }
            }
            var lag=RelayInertia.sample(p,partial,now);
            boolean holding=motion==null||s!=null&&action!=null&&action==s.park&&!s.swinging(now);
            if(holding){
                double settle=action==null||action.duration()==0?1:(now-action.start()-action.duration())/5.;
                motion=RelayMotion.locomotion(now,lag.stride,lag.move,lag.run,guard,
                    side,first,alt,motion,settle);
            }
            float breathe=holding&&action==null?0:(float)Math.sin((now%85)*Math.PI*2/85)*.011f;
            motion=lag.transition(s,motion,action,first,now,blend);
            RelayMotion stance=motion;
            float x=(float)stance.x,y=(float)stance.y+breathe,z=(float)-stance.z;
            float az=(float)stance.yaw(0,first),el=(float)stance.pitch(0,first),twist=(float)stance.bank;
            recovery=RelayEffects.recovery(p,s,now,partial);
            if(recovery!=null){
                float[] path=recovery.transform();
                float gain=recovery.weight()*(first?.82f:1);
                az+=side*gain*path[12]*.145f;
                el+=gain*path[13]*.168f;
                twist+=side*gain*path[14]*.17f;
            }
            if(first&&s!=null){

                if(motion.slam){
                    clearance=(float)(motion.drive*RelayMotion.ease((el-.37)/.83));
                    x+=side*clearance*.30f;
                    z-=clearance*.15f;
                }else if(motion.casting){
                    clearance=(float)motion.drive;
                    x-=side*clearance*.065f;
                    y-=clearance*.022f;
                }
            }
            float weight=RelayInertia.weight(motion,first);
            if(!first){
                flex=lag.links;flexWeight=weight;

                yaw+=lag.heading*weight*.22f;
                viewPitch+=lag.tilt*weight*.28f;
                flex.track(now,p.getEyePosition(partial),p.getViewYRot(partial)+yaw,p.getViewXRot(partial)+viewPitch,motion,
                    motion.attack||motion.slam||motion.casting||action!=null&&s!=null&&action==s.park&&now-action.start()<action.duration()+1);
            }else{
                yaw+=lag.heading*weight;
                viewPitch+=lag.tilt*weight;
            }
            x+=lag.side*weight;y+=lag.rise*weight;z-=lag.advance*weight;
            twist+=lag.roll*weight;
            if(first)flex=lag.cameraLinks;
            var blocks=flex.blocks;
            if(motion.attack||motion.slam||s!=null&&s.swinging(now)){
                blocks.clear();
            }else{

                double unit=first?1:.9375;
                double heading=p.getViewYRot(partial),tilt=p.getViewXRot(partial);
                var axes=first?RelayBlocks.Basis.view(heading,tilt).offset(yaw,viewPitch):
                    RelayBlocks.Basis.view(heading+yaw,tilt+viewPitch);
                Vec3 origin=first?p.getEyePosition(partial):p.getPosition(partial).add(0,1.376*unit-(p.isCrouching()?.125:0),0);
                Vec3 grip=origin.add(axes.vector(x,y,-z).scale(unit));
                if(socket!=null){

                     origin=socket;
                    grip=socket.subtract(axes.direction(az,el).scale(motion.socketFor(side)*unit*stance.scale));
                }
                blocks.update(p.level(),now,axes,origin,grip,motion,flex,flexWeight,unit*stance.scale,az,el,twist);
                if(blocks.active){
                    Vec3 off=blocks.nodes[0].subtract(origin).scale(1/unit);
                    x=(float)off.dot(axes.right());y=(float)off.dot(axes.up());z=(float)-off.dot(axes.forward());
                    az=(float)blocks.yaw[0];el=(float)blocks.pitch[0];
                }
            }
            if(socket!=null){

                x=y=z=0;
                yaw+=p.getViewYRot(partial);
                viewPitch+=p.getViewXRot(partial);
            }else if(!first){
                float body=Mth.rotLerp(partial,p.yBodyRotO,p.yBodyRot);
                yaw+=Mth.wrapDegrees(p.getViewYRot(partial)-body);
                viewPitch+=p.getViewXRot(partial);
                basis.translate(0,2f/16,0).rotateZ((float)Math.PI);
            }

            float cameraTilt=first&&motion.slam?p.getViewXRot(partial)*RAD:0;
            basis.rotateX(cameraTilt).rotateY(-yaw*RAD).rotateX(-viewPitch*RAD-cameraTilt).translate(x,y,z)
                .rotateY(-az).rotateX(el-(float)Math.PI/2).rotateY(twist).scale((float)stance.scale);
            if(motion.hand<0)basis.scale(-1,1,1);
        }
        Vector3f grip(int hand){
            float h=motion.socketFor(hand);
            if(camera&&motion.casting&&hand!=side)h=-.102f;
            Vector3f held=basis.transformPosition(0,h,0,new Vector3f());

            float gap=Math.abs(h-motion.socketFor(-hand))/(camera?.137f:.078f);
            if(gap<1&&!motion.casting)held.x+=(camera?1:-1)*hand*.099f*(1-gap*gap);
            float weight=(float)motion.release(hand);
            if(weight<=0)return held;
            float dx=(float)motion.palm(hand,0),dy=(float)motion.palm(hand,1),dz=(float)motion.palm(hand,2);
            float reach=(float)motion.castReach;
            Vector3f free;
            if(camera){

                free=new Vector3f(hand*.57f+.235f*dx,-.48f+.32f*dy,-.63f-.29f*dz);
                if(motion.casting&&hand==side){
                    free.set(hand*(.60f-.39f*reach),-.435f+reach*.355f+.093f*dy,-.63f-.48f*reach);
                }
            }else{
                free=new Vector3f(-hand*.3125f-.55f*dx,.125f-.55f*dy,-.55f*dz);
                if(motion.casting&&hand==side){
                    free.lerp(new Vector3f(-hand*.105f,.036f,-.73f),reach*.83f);
                }
            }
            return held.lerp(free,weight);
        }
    }
    public static void arms(Player p,PlayerModel<?> model,float partial){
        if(renderingArm){
            model.leftArm.resetPose();model.rightArm.resetPose();
            model.leftSleeve.copyFrom(model.leftArm);model.rightSleeve.copyFrom(model.rightArm);
            return;
        }

        Pose pose=new Pose(p,Minecraft.getInstance().getFrameTime(),false);

        float turn=(float)pose.motion.torso;
        model.body.yRot=turn;
        model.body.xRot=(model.crouching?.5f:0)+(float)pose.motion.lean;
        model.body.zRot=0;
        model.jacket.copyFrom(model.body);
        float reach=5f;
        model.rightArm.x=-(float)Math.cos(turn)*reach;
        model.leftArm.x=-model.rightArm.x;
        model.rightArm.z=(float)Math.sin(turn)*reach;
        model.leftArm.z=-model.rightArm.z;
        arm(model.rightArm,model.rightSleeve,pose.grip(1),1,(float)pose.motion.release(1));
        arm(model.leftArm,model.leftSleeve,pose.grip(-1),-1,(float)pose.motion.release(-1));
    }
    private static void arm(ModelPart arm,ModelPart sleeve,Vector3f end,int hand,float free){
        float dx=end.x-arm.x/16+hand*.054f,dy=end.y-arm.y/16,dz=end.z-arm.z/16;

        float front=Math.max(.135f-.10f*free,-dz);
        arm.yRot=Mth.clamp((float)Math.atan2(-dx,front),-1.05f,1.05f);
        arm.xRot=Mth.clamp(-(float)Math.atan2(Math.hypot(dx,front),dy),-2.33f,-.52f+.42f*free);
        if(free>0&&dz>0){
            float w=free*Mth.clamp(dz*4,0,1);
            arm.yRot*=1-w;
            arm.xRot=Mth.lerp(w,arm.xRot,Mth.clamp((float)Math.atan2(dz,Math.max(dy,.21f)),0,.91f));
        }
        arm.zRot=0;
        sleeve.copyFrom(arm);
    }
    @SubscribeEvent(priority=EventPriority.HIGHEST)
    public static void hand(RenderHandEvent e){
        Minecraft mc=Minecraft.getInstance();var p=mc.player;
        if(p==null||p.isSpectator()||!RelayItem.held(p))return;
        if(e.getHand()!=InteractionHand.MAIN_HAND){e.setCanceled(true);return;}
        if(renderHands(p,e.getPartialTick(),e.getPoseStack(),e.getMultiBufferSource(),e.getPackedLight(),e.getEquipProgress()))e.setCanceled(true);
    }

    public static boolean takeOver(Player player,float partial,PoseStack stack,MultiBufferSource.BufferSource buffers,int light){
        if(!RelayItem.held(player)||player.isSpectator()||!net.minecraftforge.fml.ModList.get().isLoaded("punchy"))return false;
        if(!(player instanceof AbstractClientPlayer client))return false;
        if(!renderHands(client,partial,stack,buffers,light,0))return false;
        buffers.endBatch();
        return true;
    }
    private static boolean renderHands(AbstractClientPlayer p,float partial,PoseStack stack,MultiBufferSource buffers,int light,float equip){
        var mc=Minecraft.getInstance();
        Pose pose=new Pose(p,partial,true);
        stack.pushPose();
        try{
            stack.translate(0,-.25f*equip,0);
            if(!render(pose,stack,buffers,true))return false;
            if(!p.isInvisible()&&mc.getEntityRenderDispatcher().getRenderer(p) instanceof PlayerRenderer renderer){
                for(int h:new int[]{1,-1}){
                    Vector3f grip=pose.grip(h).add(h*.033f,-.028f,0);
                    float shoulder=h==pose.side?h*.78f:h*(.50f-(pose.motion.casting?0:.41f)*pose.clearance);
                    Vector3f delta=grip.sub(shoulder,-.60f-.11f*pose.clearance,-.35f,new Vector3f());
                    float length=delta.length();delta.normalize();
                    stack.pushPose();
                    stack.translate(grip.x,grip.y,grip.z);
                    stack.mulPose(new Quaternionf().rotationTo(0,1,0,delta.x,delta.y,delta.z));
                    stack.scale(.74f,Mth.clamp(length/.77f,.86f,1.52f),.74f);
                    stack.translate(h*.373f,-.673f,0);
                    renderingArm=true;
                    if(h>0)renderer.renderRightHand(stack,buffers,light,p);
                    else renderer.renderLeftHand(stack,buffers,light,p);

                    stack.popPose();
                }
            }
            return true;
        }finally{renderingArm=false;stack.popPose();}
    }
    public static boolean layer(LivingEntity entity,HumanoidArm arm,PoseStack stack,MultiBufferSource buffers){
        if(!(entity instanceof Player p)||!RelayItem.held(p))return false;
        if(arm!=p.getMainArm())return true;
        if(skipMesh())return true;
        return render(new Pose(p,Minecraft.getInstance().getFrameTime(),false),stack,buffers,false);
    }

    public static boolean customItem(net.minecraft.world.item.ItemStack item,net.minecraft.world.item.ItemDisplayContext display,
            PoseStack stack,MultiBufferSource buffers){
        var effective=WhipRenderContext.effectiveDisplay(item,display);
        if(effective!=net.minecraft.world.item.ItemDisplayContext.THIRD_PERSON_LEFT_HAND
                &&effective!=net.minecraft.world.item.ItemDisplayContext.THIRD_PERSON_RIGHT_HAND)return false;
        try(var scope=WhipRenderContext.forItem(item,display,effective)){
            Player player=WhipRenderContext.currentPlayer();
            if(player==null||!RelayItem.held(player)||player.isSpectator())return false;
            if((player.getMainArm()==HumanoidArm.LEFT)!=(effective==net.minecraft.world.item.ItemDisplayContext.THIRD_PERSON_LEFT_HAND))return true;
            if(skipMesh())return true;
            var mc=Minecraft.getInstance();
            Matrix4f hand=stack.last().pose();
            if(!hand.isFinite()||Math.abs(hand.determinant())<1e-9)return false;
            Vec3 point=new Vec3(hand.m30(),hand.m31(),hand.m32());
            float partial=mc.getFrameTime();
            var view=WhipWorldRenderSpace.capture(player,mc.gameRenderer.getMainCamera(),false);
            Matrix4f frame=new Matrix4f();
            Vec3 socket;
            if(view!=null){
                socket=view.toWorld(point);
                RelayView.axes(frame,view,socket,point);
            }else if(WhipShadowPass.currentHolder()==player){
                partial=WhipShadowPass.partial();
                socket=WhipShadowPass.world(stack,Vec3.ZERO);
                WhipShadowPass.worldPose(stack,()->frame.set(stack.last().pose()).rotateY((float)Math.PI));
            }else{

                Pose local=new Pose(player,partial,false);
                local.basis.setTranslation(0,0,0).translate(0,-local.motion.socketFor(local.side),0);
                return render(local,stack,buffers,false);
            }
            if(!frame.isFinite()||!Double.isFinite(socket.lengthSqr()))return false;
            Pose pose=new Pose(player,partial,false,socket);
            frame.setTranslation((float)point.x,(float)point.y,(float)point.z);
            pose.basis.translate(0,-pose.motion.socketFor(pose.side),0);
            PoseStack anchored=new PoseStack();
            anchored.last().pose().set(frame).scale(.9375f);
            return render(pose,anchored,buffers,false);
        }
    }

    private static final class Late {
        final Matrix4f mvp=new Matrix4f();
        final float[] bones=new float[rig.count*16];
        int id,clip;
        boolean first;
        String effect;
        float age,shield,power,consume;
        void capture(Pose a,Matrix4f pose,boolean hand){
            id=a.owner.getId();first=hand;clip=a.clip;effect=a.edgeSystem;age=a.edgeAge;
            shield=a.shieldAge;power=a.shieldPower;consume=a.consume;
            mvp.set(RenderSystem.getProjectionMatrix()).mul(RenderSystem.getModelViewMatrix()).mul(pose);
            rig.palette.get(0,bones);
        }
        void draw() throws java.io.IOException{
            rig.palette.put(0,bones);
            if(gpu==null)gpu=new RelayGPU(rig);
            gpu.draw(mvp,clip,false,effect,age,shield,power,consume);
        }
    }
    private static final java.util.ArrayList<Late> pool=new java.util.ArrayList<>();
    private static int queued;
    private static boolean finished,lateFailed;
    private static boolean isolated(){
        return !failed&&!lateFailed&&WhipRenderDiagnostics.relayMode()==WhipRenderDiagnostics.RelayMode.GPU;
    }
    static void beginFrame(){
        if(queued!=0&&!finished)lateFailed=true;
        queued=0;finished=false;
    }
    private static void submit(Pose a,Matrix4f pose,boolean first){
        int i=0;
        for(;i<queued;i++)if(pool.get(i).id==a.owner.getId()&&pool.get(i).first==first)break;
        if(i==pool.size())pool.add(new Late());
        pool.get(i).capture(a,pose,first);
        if(i==queued)queued++;
    }
    static void finishWorld(){
        if(ShaderCompat.isIrisShadowPass())return;
        finished=true;
        int n=queued;queued=0;
        if(n==0||!isolated())return;
        try{

            if(org.lwjgl.opengl.GL30.glGetInteger(org.lwjgl.opengl.GL30.GL_DRAW_FRAMEBUFFER_BINDING)
                    !=Minecraft.getInstance().getMainRenderTarget().frameBufferId)
                throw new IllegalStateException("World target is not ready");
            for(int pass=0;pass<2;pass++)for(int i=0;i<n;i++){
                Late cmd=pool.get(i);
                if(cmd.first==(pass==1))cmd.draw();
            }
        }catch(Exception ex){
            lateFailed=true;
            LogUtils.getLogger().warn("Relay independent rendering unavailable, using detailed entity mesh",ex);
        }
    }
    private static boolean skipMesh(){
        boolean shadow=ShaderCompat.isIrisShadowPass();
        if(shadow&&(isolated()||!com.betterwhips.config.WhipShadowConfig.enabled()||!WhipRenderDiagnostics.relayShadow()))return true;
        return (shadow||ShaderCompat.isShaderPackInUse())&&WhipRenderDiagnostics.relayMode()==WhipRenderDiagnostics.RelayMode.HIDDEN;
    }
    private static boolean render(Pose a,PoseStack stack,MultiBufferSource buffers,boolean first){
        boolean shadow=ShaderCompat.isIrisShadowPass();
        boolean pack=shadow||ShaderCompat.isShaderPackInUse();
        if(shadow&&(isolated()||!com.betterwhips.config.WhipShadowConfig.enabled()||!WhipRenderDiagnostics.relayShadow()))return true;
        if(pack&&WhipRenderDiagnostics.relayMode()==WhipRenderDiagnostics.RelayMode.HIDDEN)return true;
        if(rig==null){
            if(failed)return false;
            try{rig=new RelayRig();}
            catch(Exception ex){failed=true;LogUtils.getLogger().error("Cannot read relay model",ex);return false;}
        }
        long animation=WhipRenderDiagnostics.start();
        rig.evaluate(a.clip,a.frame,a.attack,a.time,a.motion,first,a.clock,a.guard,a.layer,a.flex,a.flexWeight);
        WhipRenderDiagnostics.end(WhipRenderDiagnostics.Kind.RELAY_ANIMATION,animation);
        Matrix4f pose=new Matrix4f(stack.last().pose()).mul(a.basis);
        boolean independent=pack&&isolated()&&WhipRenderDiagnostics.inFrame()
                &&(first||WhipWorldRenderSpace.currentHolder()==a.owner);
        if(independent&&!finished){
            submit(a,pose,first);
            return true;
        }
        if(!failed&&(!pack||independent&&first&&finished)){
            try{
                if(gpu==null)gpu=new RelayGPU(rig);
                Matrix4f mvp=new Matrix4f(RenderSystem.getProjectionMatrix()).mul(RenderSystem.getModelViewMatrix()).mul(pose);
                gpu.draw(mvp,a.clip,!pack&&(first||WhipShadowPass.currentHolder()==null&&Math.abs(pose.m32())<12),a.edgeSystem,a.edgeAge,a.shieldAge,a.shieldPower,a.consume);
                return true;
            }catch(Exception ex){failed=true;LogUtils.getLogger().error("Relay GPU pass unavailable, using item buffers",ex);}
        }
        long draw=WhipRenderDiagnostics.start();
        buffered(a,pose,buffers,pack,shadow);
        WhipRenderDiagnostics.end(shadow?WhipRenderDiagnostics.Kind.RELAY_SHADOW:
                WhipRenderDiagnostics.Kind.RELAY_BUFFERED,draw);
        return true;
    }

    private static RelayBufferedMesh loadMesh(int slot,String name){
        if(meshes[slot]==null&&!unavailable[slot]){
            try{meshes[slot]=RelayBufferedMesh.load(rig,name);}
            catch(Exception ex){
                unavailable[slot]=true;
                LogUtils.getLogger().warn("Cannot load relay mesh "+name,ex);
            }
        }
        return meshes[slot];
    }
    private static void buffered(Pose state,Matrix4f pose,MultiBufferSource buffers,boolean pack,boolean shadow){
        var mode=WhipRenderDiagnostics.relayMode();
        RelayBufferedMesh mesh=null;
        if(pack&&mode!=WhipRenderDiagnostics.RelayMode.FULL){
            if(mode==WhipRenderDiagnostics.RelayMode.OPTIMIZED){
                if(shadow)mesh=loadMesh(0,"shadow");
                if(mesh==null)mesh=loadMesh(1,"fast");
            }
            if(mesh==null)mesh=loadMesh(2,"shader");
        }
        Matrix4f clip=null;
        if(mesh==null){
            if(bufferedMesh==null)bufferedMesh=new RelayBufferedMesh(rig);
            mesh=bufferedMesh;
        }else if(!shadow&&state.camera&&WhipRenderDiagnostics.relayCull()){
            clip=new Matrix4f(RenderSystem.getProjectionMatrix()).mul(RenderSystem.getModelViewMatrix()).mul(pose);
        }
        VertexConsumer consumer=buffers.getBuffer(RenderType.entityCutoutNoCull(TEXTURE));
        mesh.draw(consumer,pose,state.clip,state.shieldAge,state.shieldPower,state.consume,clip,shadow);
    }
}
