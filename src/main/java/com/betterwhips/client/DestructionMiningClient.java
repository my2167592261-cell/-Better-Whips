package com.betterwhips.client;
import com.betterwhips.item.DestructionWhipMining;
import com.betterwhips.network.DestructionMiningNetwork;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraftforge.client.event.RenderHighlightEvent;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.*;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import java.util.*;
public final class DestructionMiningClient {
    private record Visual(Vec3 tip,Vec3 direction,BlockPos block,long tick){}
    private static final Map<Integer,Visual> VISUALS=new HashMap<>();
    private static boolean held, suppressCombat;
    private static long heartbeat;
    private static Object world;
    private DestructionMiningClient(){}
    static boolean suppressCombat(){return suppressCombat;}
    static void tick(Minecraft mc){
        if(world!=mc.level){clear();world=mc.level;}
        if(mc.player==null||mc.level==null)return;
        boolean down=mc.options.keyAttack.isDown();
        boolean mode=DestructionWhipMining.mode(mc.player);
        boolean now=mode&&down&&mc.screen==null&&mc.isWindowActive()&&!mc.isPaused();
        if(mode&&down)suppressCombat=true;
        if(!down)suppressCombat=false;
        long time=mc.level.getGameTime();
        if(now&&!held){DestructionMiningNetwork.input(true,true);heartbeat=time;}
        else if(now&&time-heartbeat>=3){DestructionMiningNetwork.input(true,false);heartbeat=time;}
        else if(!now&&held){DestructionMiningNetwork.input(false,false);VISUALS.remove(mc.player.getId());DestructionDrillAudio.remove(mc.player.getId());}
        held=now;
        VISUALS.entrySet().removeIf(e->time-e.getValue().tick>12||mc.level.getEntity(e.getKey())==null);
        DestructionDrillAudio.retain(VISUALS.keySet());
        DestructionDrillAudio.tick();
    }
    public static void receive(DestructionMiningNetwork.State s){
        Minecraft mc=Minecraft.getInstance();if(mc.level==null)return;
        if(world!=mc.level){clear();world=mc.level;}
        if(!s.active()){VISUALS.remove(s.owner());DestructionDrillAudio.remove(s.owner());return;}
        if(mc.player!=null&&mc.player.getId()==s.owner()&&!held)return;
        Vec3 tip=new Vec3(s.x(),s.y(),s.z());
        VISUALS.put(s.owner(),new Visual(tip,new Vec3(s.dx(),s.dy(),s.dz()),s.target(),mc.level.getGameTime()));
        DestructionDrillAudio.update(s.owner(),tip);
    }
    static Vec3 tip(Player p){Visual v=VISUALS.get(p.getId());return v==null?null:v.tip;}
    static Vec3 direction(Player p){Visual v=VISUALS.get(p.getId());return v==null?p.getViewVector(1):v.direction;}
    static boolean drilling(LivingEntity e){return e instanceof Player p&&tip(p)!=null;}
    static boolean mode(LivingEntity e){return e instanceof Player p&&DestructionWhipMining.mode(p);}
    static void clear(){DestructionDrillAudio.clear();VISUALS.clear();held=false;suppressCombat=false;heartbeat=0;}
    public static void vanillaOutline(RenderHighlightEvent.Block event) {
        if(mode(Minecraft.getInstance().player))event.setCanceled(true);
    }
    public static void outline(RenderLevelStageEvent event){
        if(event.getStage()!=RenderLevelStageEvent.Stage.AFTER_ENTITIES||ShaderCompat.isIrisShadowPass())return;
        Minecraft mc=Minecraft.getInstance();if(mc.level==null||!mode(mc.player))return;
        Vec3 eye=mc.player.getEyePosition(event.getPartialTick());Vec3 end=eye.add(mc.player.getViewVector(event.getPartialTick()).scale(DestructionWhipMining.REACH));
        BlockHitResult hit=DestructionWhipMining.target(mc.level,mc.player,eye,end);
        Visual current=VISUALS.get(mc.player.getId());
        BlockPos pos=current!=null?current.block:(DestructionWhipMining.mineable(mc.level,mc.player,hit)?hit.getBlockPos():null);
        if(pos==null)return;
        var shape=mc.level.getBlockState(pos).getShape(mc.level,pos);if(shape.isEmpty())return;
        var pose=WhipWorldRenderSpace.pose(event);var buf=mc.renderBuffers().bufferSource();var type=RenderType.lines();var c=buf.getBuffer(type);Vec3 cam=event.getCamera().getPosition();
        double phase=(mc.level.getGameTime()+event.getPartialTick())*.12;
        for(AABB box:shape.toAabbs()) drawBox(pose.last(),c,box.move(pos).inflate(.004).move(-cam.x,-cam.y,-cam.z),phase);
        buf.endBatch(type);
    }
    private static final int[][] EDGES={{0,1},{1,3},{3,2},{2,0},{4,5},{5,7},{7,6},{6,4},{0,4},{1,5},{2,6},{3,7}};
    private static void drawBox(PoseStack.Pose pose,VertexConsumer c,AABB box,double phase){
        Vec3[] corners=new Vec3[8];
        for(int i=0;i<8;i++)corners[i]=new Vec3((i&1)==0?box.minX:box.maxX,(i&2)==0?box.minY:box.maxY,(i&4)==0?box.minZ:box.maxZ);
        for(int[] e:EDGES){
            Vec3 a=corners[e[0]], b=corners[e[1]], dir=b.subtract(a).normalize();
            if(dir.lengthSqr()<1e-8)continue;
            for(int j=0;j<4;j++){
                drawVertex(pose,c,a.lerp(b,j/4.0),dir,phase,box);
                drawVertex(pose,c,a.lerp(b,(j+1)/4.0),dir,phase,box);
            }
        }
    }
    private static void drawVertex(PoseStack.Pose pose,VertexConsumer c,Vec3 p,Vec3 dir,double phase,AABB box){
        // The same travelling red/orange energy front is continuous across connected edges.
        double coordinate=(p.x-box.minX)+(p.y-box.minY)+(p.z-box.minZ);
        double f=coordinate-phase; f-=Math.floor(f);
        double w=Math.max(0,1-Math.min(f,1-f)/.22);
        int red=(int)(255-47*w),green=(int)(238-216*w),blue=(int)(72-58*w);
        c.vertex(pose.pose(),(float)p.x,(float)p.y,(float)p.z).color(red,green,blue,235)
                .normal(pose.normal(),(float)dir.x,(float)dir.y,(float)dir.z).endVertex();
    }
}
