package com.betterwhips.client;

import com.betterwhips.relay.*;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import net.minecraft.client.*;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.*;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import org.joml.Matrix4f;
import static com.betterwhips.relay.RelayNet.*;
import static java.lang.Math.*;

public final class RelayVisuals {
    private static final int RED=0xff2840, ICE=0xd58aff;
    private static double fade(double v){return max(0,min(1,v));}
    private static double rand(int k){
        k^=k>>>16;k*=0x7feb352d;k^=k>>>15;k*=0x846ca68b;k^=k>>>16;
        return (k&0x7fffffff)/2147483648.;
    }
    private static int color(int rgb,double a){return (int)(fade(a)*255)<<24|rgb;}
    @SubscribeEvent public static void shake(ViewportEvent.ComputeCameraAngles e){
        Minecraft m=Minecraft.getInstance();if(m.player==null||m.isPaused()||RelayClient.sparks.isEmpty())return;
        double now=RelayClient.now((float)e.getPartialTick()),impulse=0;
        for(Frame f:RelayClient.sparks){
            double age=now-f.start();
            if(age<0||age>6||f.owner()!=m.player.getId())continue;
            double s=switch(f.action()){case SLAM->1.25;case HIT->.42;case PARRY->.28;default->0;};
            impulse+=s*pow(1-age/6,2)*cos(age*1.82);
        }
        float amount=(float)(Mth.clamp(impulse,-1.45,1.45)*m.options.damageTiltStrength().get());
        e.setPitch(e.getPitch()+amount*.66f);e.setRoll(e.getRoll()+amount*.32f);
    }
    private static final Vec3 UP=new Vec3(0,1,0);
    private static final BufferBuilder solid=new BufferBuilder(65536),lit=new BufferBuilder(131072);
    private static Vec3 radial(double t){return new Vec3(cos(t),0,sin(t));}
    private static void draw(BufferBuilder b){
        var batch=b.endOrDiscardIfEmpty();
        if(batch!=null)BufferUploader.drawWithShader(batch);
    }
    @SubscribeEvent public static void render(RenderLevelStageEvent e){
        if(e.getStage()!=RenderLevelStageEvent.Stage.AFTER_PARTICLES||ShaderCompat.isIrisShadowPass())return;
        if(ShaderCompat.isShaderPackInUse()){
            var p=Minecraft.getInstance().player;
            if(WhipRenderDiagnostics.relayEffects()&&p!=null&&RelayItem.held(p))RelayVfx.prepare();
            return;
        }
        drawEffects(e);
    }
    static boolean pendingEffects(float partial){
        if(!WhipRenderDiagnostics.relayEffects())return false;
        var mc=Minecraft.getInstance();
        if(mc.level==null||mc.level!=RelayClient.world||mc.player==null)return false;
        if(!RelayClient.echoes.isEmpty()||!RelayClient.sparks.isEmpty()||RelayClient.duel(mc.player)!=null)return true;
        double now=RelayClient.now(partial);
        for(var s:RelayClient.actors.values())
            if(s.barrier!=null||s.inside(now)||s.plunging(now)||s.darkness!=null)return true;
        return false;
    }
    static void drawEffects(RenderLevelStageEvent e){
        if(!WhipRenderDiagnostics.relayEffects())return;
        long started=WhipRenderDiagnostics.start();
        try{renderScene(e);}finally{WhipRenderDiagnostics.end(WhipRenderDiagnostics.Kind.RELAY_VISUALS,started);}
    }
    private static void renderScene(RenderLevelStageEvent e){
        Minecraft mc=Minecraft.getInstance();
        if(mc.level==null||mc.level!=RelayClient.world||mc.player==null)return;
        if(RelayItem.held(mc.player))RelayVfx.prepare();
        if(RelayClient.actors.isEmpty()&&RelayClient.echoes.isEmpty())return;
        double now=RelayClient.now(e.getPartialTick());
        var duel=RelayClient.duel(mc.player);
        if(duel==null&&RelayClient.echoes.isEmpty()&&RelayClient.sparks.isEmpty()&&RelayClient.actors.values().stream().noneMatch(s->s.barrier!=null||s.inside(now)||s.plunging(now)))return;
        var fx=new Scene(e,now,mc);
        fx.source=!RelayClient.actors.isEmpty()&&RelayVfx.render(e);
        var old=RenderSystem.getShader();
        solid.begin(VertexFormat.Mode.QUADS,DefaultVertexFormat.POSITION_COLOR);
        lit.begin(VertexFormat.Mode.QUADS,DefaultVertexFormat.POSITION_COLOR);
        textBatch.begin(VertexFormat.Mode.QUADS,DefaultVertexFormat.POSITION_TEX_COLOR);
        if(duel==null)for(var echo:RelayClient.echoes.values()){
            var f=echo.frame();
            fx.imprint(f.at(),f.owner(),now-f.start());
            fx.imprint(f.at().add(f.dir()),f.target(),now-f.start());
        }
        for(var s:RelayClient.actors.values()){
            if(!fx.source&&s.plunging(now)&&s.stroke.at().distanceToSqr(fx.eye)<=2401){
                Entity owner=mc.level.getEntity(s.stroke.owner());
                if(owner!=null&&!RelayClient.hidden(owner))
                    fx.sweep(s.stroke,now-s.stroke.start(),owner,s.stroke.value()==1?ICE:RED);
            }
            if(s.inside(now)&&duel==s)fx.streams(s.realm);
            if(s.barrier!=null&&now<s.barrier.start()+s.barrier.duration())fx.barrier(s.barrier);
        }
        for(Frame f:RelayClient.sparks){
            double age=now-f.start();
            if(age<0||age>=f.duration()||f.at().distanceToSqr(fx.eye)>2401)continue;
            Entity owner=mc.level.getEntity(f.owner());
            if(owner!=null&&RelayClient.hidden(owner))continue;
            int accent=owner!=null&&RelayClient.duel(owner)!=null?ICE:RED;
            if(fx.source&&f.action()!=HEAL&&f.action()!=BREAK&&f.action()!=SWING&&f.action()!=BACK)continue;
            switch(f.action()){
                case SWING,BACK -> fx.sweep(f,age,owner,f.value()==1?ICE:RED);
                case HIT,SLAM -> fx.impact(f,age,f.value()<0?ICE:RED);
                case HEAL,BREAK,PARRY -> fx.fragments(f,age,accent);
                case MARK -> fx.mark(f,age);
                case EXIT,DOWN -> {if(age<15&&(mc.player.getId()==f.owner()||mc.player.getId()==f.target()))fx.dissolve(f,age);}
            }
        }
        RenderSystem.enableDepthTest();RenderSystem.depthMask(false);
        RenderSystem.enableBlend();RenderSystem.defaultBlendFunc();RenderSystem.disableCull();
        try{
            RenderSystem.setShader(GameRenderer::getPositionColorShader);
            draw(solid);
            RenderSystem.blendFuncSeparate(GlStateManager.SourceFactor.SRC_ALPHA,GlStateManager.DestFactor.ONE,GlStateManager.SourceFactor.ONE,GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA);
            draw(lit);
            if(duel!=null||!RelayClient.echoes.isEmpty()){
                int tex=RenderSystem.getShaderTexture(0);
                RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
                RenderSystem.setShaderTexture(0,RelayGlyphs.texture());
                try{draw(textBatch);}finally{RenderSystem.setShaderTexture(0,tex);}
            }else textBatch.endOrDiscardIfEmpty();
            if(fx.assets!=null)fx.assets.world.endBatch();
        }finally{
            RenderSystem.depthMask(true);RenderSystem.enableCull();RenderSystem.defaultBlendFunc();RenderSystem.disableBlend();
            RenderSystem.setShader(()->old);
        }
    }
    private static final BufferBuilder textBatch=new BufferBuilder(196608);
    private static final class Scene{
        boolean source;
        final RelayEffects assets=RelayEffects.get();
        final Minecraft mc;
        Matrix4f at(Vec3 p){
            return new Matrix4f(m).translate((float)(p.x-eye.x),(float)(p.y-eye.y),(float)(p.z-eye.z));
        }
        final Matrix4f m;
        final Vec3 eye;
        final float partial;
        final double clock;
        Scene(RenderLevelStageEvent e,double now,Minecraft client){
            m=WhipWorldRenderSpace.pose(e).last().pose();eye=e.getCamera().getPosition();
            partial=e.getPartialTick();clock=now;mc=client;
        }
        void vertex(BufferBuilder b,Vec3 v,int c,double a){
            b.vertex(m,(float)(v.x-eye.x),(float)(v.y-eye.y),(float)(v.z-eye.z))
                .color(c>>16&255,c>>8&255,c&255,(int)(255*fade(a))).endVertex();
        }
        void panel(BufferBuilder b,Vec3 a,Vec3 z,Vec3 c,Vec3 d,int rgb,double opacity,double top){
            vertex(b,a,rgb,opacity);vertex(b,z,rgb,opacity);vertex(b,c,rgb,top);vertex(b,d,rgb,top);
        }
        void line(BufferBuilder b,Vec3 a,Vec3 z,double r,double s,int c,double alpha){
            Vec3 n=z.subtract(a).cross(eye.subtract(a)).normalize();
            Vec3 x=n.scale(r),y=n.scale(s);
            panel(b,a.subtract(x),a.add(x),z.add(y),z.subtract(y),c,alpha,alpha);
        }
        void ray(Vec3 a,Vec3 z,double r,int c,double alpha){
            if(alpha<.01)return;
            line(lit,a,z,r*3.4,r*1.6,c,alpha*.13);
            line(lit,a,z,r,r*.32,c,alpha*.92);
            line(lit,a,z,r*.32,0,0xffeefa,alpha*.95);
        }
        void glyphVertex(Vec3 p,float u,float v,int c,float alpha){
            textBatch.vertex(m,(float)(p.x-eye.x),(float)(p.y-eye.y),(float)(p.z-eye.z))
                .uv(u,v).color(c>>16&255,c>>8&255,c&255,(int)(255*fade(alpha))).endVertex();
        }
        void glyph(Vec3 p,Vec3 side,double size,int ch,int rgb,float alpha){
            Vec3 lo=p.subtract(side),hi=p.add(side);
            float u=(ch%8)*.125f,v=(ch/8)*.125f;
            glyphVertex(lo,u,v+.125f,rgb,alpha);
            glyphVertex(hi,u+.125f,v+.125f,rgb,alpha);
            glyphVertex(hi.add(0,size,0),u+.125f,v,rgb,alpha);
            glyphVertex(lo.add(0,size,0),u,v,rgb,alpha);
        }
        void streams(Frame f){
            double age=clock-f.start();
            if(age<=0)return;
            Vec3 center=f.at();
            double open=fade(age/11),r=f.value();

            for(int i=0;i<163;i++){
                int layer=i%5;
                double a=2*PI*i/163.+.017*rand(i+753);
                double radius=r*(layer==0?.36+.12*rand(i+196):layer<3?.59+.115*rand(i+196):.804+.146*rand(i+196));

                double seed=rand(i+631);
                double size=(.13+.91*seed*seed*seed)*(layer==0?.81:layer<3?.94:1.10);
                double dy=size*1.20,rowOffset=rand(i+874);
                int rows=(int)ceil(35/dy);
                double write=age*(.14+.146*rand(i+129))+rand(i+755)*rows;
                long head=(long)floor(write);
                double sub=write-head;
                Vec3 p=center.add(radial(a).scale(radius));
                double dx=eye.x-p.x,dz=eye.z-p.z,d=hypot(dx,dz);
                if(d<3.8)continue;
                Vec3 half=new Vec3(dz,0,-dx).scale(.5*size/d);
                Vec3 tangent=radial(a+PI/2);
                double alpha=open*fade((d-3.8)/8);
                if(alpha<=.01)continue;
                for(int k=0;k<=16;k++){
                    long serial=head-k;
                    int row=Math.floorMod(serial,rows);
                    double h=-6+(row+rowOffset)*dy;
                    double opacity=k==0?fade(sub*7):k==16?1-RelayMotion.ease(sub):1;
                    double brightness=alpha*opacity*(1-.77*RelayMotion.ease((k+sub)/16.))*fade((h+6)/6)*fade((28-h)/8);
                    if(brightness<.025)continue;
                    Vec3 tip=p.add(0,h,0).add(tangent.scale(i%3==0?sin(h*.34+a*3)*1.31:0));
                    int glyph=(int)(rand(i*6173+(int)serial*131+180)*36);
                    glyph(tip,half,size,glyph,k==0?0xff9981:k==1?0xff4236:0xff0c26,(float)(brightness*(k==0?1:.86)));
                    if(k<5)line(lit,tip,tip.add(0,size,0),size*.38,size*.30,0xff0b24,brightness*.096);
                }
            }

            if(!RelayTerrain.replacesSky())for(int i=0;i<144;i++){
                Vec3 a=center.add(radial(i*PI/72).scale(r)),b=center.add(radial((i+1)*PI/72).scale(r));
                panel(lit,a.add(0,-8,0),b.add(0,-8,0),b,a,0xff0828,0,open*.43);
                panel(lit,a,b,b.add(0,9,0),a.add(0,9,0),0xff0828,open*.43,0);
            }
        }

        void imprint(Vec3 p,int seed,double age){
            double distance=p.distanceToSqr(eye);
            if(distance>=48*48)return;
            double gain=fade((2304-distance)/1100)*(.32+.09*sin(age*.075+seed));
            Vec3 right=new Vec3(eye.z-p.z,0,p.x-eye.x).normalize();
            for(int i=0;i<5;i++){
                int k=seed*79+i*283;
                double size=.072+.045*rand(k+44);
                double write=age*(.082+.044*rand(k+37))+rand(k)*17;
                int row=(int)floor(write);
                Vec3 base=p.add(radial(i*2.4+seed).scale(.13+.18*rand(k+19)));
                Vec3 half=right.scale(size*.38);
                for(int j=0;j<5;j++){
                    int y=floorMod(row-j,16);
                    double alpha=gain*fade((write-row+j)*2)*fade(5-(write-row+j))*fade((16-y)*.45);
                    Vec3 q=base.add(0,.05+size*1.12*y,0);
                    glyph(q,half,size,(int)(rand(k+131*(row-j))*36),j==0?0xff9380:0xff1639,(float)alpha);
                    if(j==1&&rand(k+row)>.75){
                        line(lit,q.subtract(right.scale(.08)),q.add(right.scale(.21)),.011,.002,RED,alpha);
                    }
                }
            }
            for(int i=0;i<9;i++){
                double angle=i*2*PI/9+.04*sin(age*.043+seed);
                Vec3 a=p.add(radial(angle).scale(.35)).add(0,.046,0);
                Vec3 b=p.add(radial(angle+.28).scale(.35)).add(0,.046,0);
                line(lit,a,b,.014,.004,RED,gain*.68);
            }
        }
        void dissolve(Frame f,double age){
            double t=age/15;
            for(int i=0;i<70;i++){
                Vec3 p=f.at().add(radial(i*.52).scale(f.value()*(1-t*.42))).add(0,rand(i+5)*6+t*2,0);
                ray(p,p.add(0,.4+rand(i)*2,0),.068,i%5==0?RED:ICE,1-t);
            }
        }
        void mark(Frame f,double age){
            Entity a=mc.level.getEntity(f.owner()),b=mc.level.getEntity(f.target());
            if(a==null||b==null)return;
            Vec3 target=b.getPosition(partial).add(0,b.getBbHeight()*.61,0);
            double t=fade(age/10);
            if(assets!=null){
                Vec3 o=b.getPosition(partial).add(0,b.getBbHeight()+.43-.2*t,0);
                assets.crest(at(o).rotateY((float)atan2(eye.x-o.x,eye.z-o.z)).scale((float)(1.28+.41*t)),1,(float)fade(t*4));
            }
            for(int i=0;i<7;i++){
                Vec3 off=radial(i*2*PI/7+t*.55).scale((1-t)*.69+.33);
                Vec3 p=target.add(off);
                ray(p.add(0,.28,0),p.add(0,1.47,0),.055,ICE,t);
                ray(p,p.add(0,-.92,0),.044,RED,t);
            }
            Vec3 hand=a.getPosition(partial).add(0,1.13,0);
            ray(hand,hand.lerp(target,fade(t*2)),.045,RED,1);
            ray(target.add(0,2.15-t*.8,0),target.add(0,.79,0),.12,ICE,1);
        }
        void barrier(Frame f){
            Entity p=mc.level.getEntity(f.owner());
            if(p==null||RelayClient.hidden(p)||p.distanceToSqr(eye)>1600)return;
            Vec3 center=p.getPosition(partial);
            boolean inner=mc.player==p&&mc.options.getCameraType().isFirstPerson();
            int c=RelayClient.duel(p)==null?RED:ICE;
            double age=clock-f.start(),open=fade(age/6)*fade((f.duration()-age)/8);
            if(assets!=null&&!inner&&p instanceof LivingEntity living){
                float yaw=(float)toRadians(-p.getViewYRot(partial));
                Matrix4f transform=at(center).rotateY(yaw).scale(1.39f,.92f,1.46f).translate(0,-.14f,0);
                assets.shield(transform,c==ICE?1:0,living,partial,clock,age,(float)fade(age/5));
            }
            if(source)return;
            for(int i=0;i<10;i++){
                double a=2*PI*i/10+clock*.023;
                Vec3 o=center.add(radial(a).scale(.65+.18*open)).add(0,.79+.054*sin(clock*.08+i*.62),0);
                Vec3 side=radial(a+PI/2).scale(.222*open);
                Vec3 l=o.subtract(side),r=o.add(side),top=o.add(0,.69*open,0),bottom=o.add(0,-.65*open,0);
                Vec3 tipL=l.add(0,.46*open,0),tipR=r.add(0,.46*open,0);
                double alpha=inner?.11:.72;
                panel(solid,l,r,tipR,tipL,0x241831,.60*alpha,.51*alpha);
                panel(solid,tipL,tipR,top,top,0x35233c,.62*alpha,.92*alpha);
                panel(solid,bottom,bottom,r,l,0x120f19,.68*alpha,.58*alpha);
                for(Vec3 j:new Vec3[]{l,r}){
                    Vec3 k=j.add(0,.46*open,0);
                    line(lit,k,top,.016,.016,c,open*alpha);
                    line(lit,j,k,.009,.009,c,open*alpha);
                    ray(j,bottom,.014,c,open*alpha);
                    ray(j.add(0,.29*open,0),o.add(0,.03,0),.026,c,open*alpha);
                }
            }
        }
        void fragments(Frame f,double age,int col){
            double t=age/f.duration();boolean heal=f.action()==HEAL;
            Entity owner=mc.level.getEntity(f.owner());
            boolean expired=f.action()==BREAK&&f.value()==0;
            Vec3 mid=owner!=null&&(heal||expired)?owner.getPosition(partial).add(0,.80,0):f.at().add(0,-.82,0);
            if(assets!=null&&owner!=null&&f.action()!=PARRY&&!(owner==mc.player&&mc.options.getCameraType().isFirstPerson())){
                Matrix4f transform=at(owner.getPosition(partial)).rotateY((float)toRadians(-owner.getViewYRot(partial)))
                    .scale(1.39f,.92f,1.46f).translate(0,-.14f,0);
                assets.shieldExit(transform,col==ICE?1:0,f,t);
            }
            if(source)return;
            for(int i=0;i<21;i++){
                if(expired){
                    Vec3 start=mid.add(radial(i*2.4).scale(.76-.19*t)).add(0,rand(i+143)*1.35-.60+t*.83,0);
                    ray(start,start.add(0,.06+.14*rand(i),0),.015,col,1-t);
                    continue;
                }
                Vec3 dir=radial(i*2.4);
                Vec3 p=mid.add(dir.scale(heal?.9-t*.8:.52+t*rand(i)*1.4)).add(0,rand(i+143)*1.37-.75+(heal?t*.73:-t*t*.72),0);
                Vec3 to=p.add(dir.scale(heal?-.16:.23)).add(0,.29-t*.31,0);
                ray(p,to,.035,heal?0xffc4e8:col,1-t);
            }
        }
        void impact(Frame f,double age,int col){
            Vec3 p=f.at();double t=age/f.duration(),alpha=1-t;
            boolean slam=f.action()==SLAM;
            double force=abs(f.value()),scale=(.76+force*.23)*RelayRules.SIZE;
            int seed=f.owner()*827+f.target()*37+(int)f.start();
            Vec3 normal=slam&&f.target()<=-2?Vec3.atLowerCornerOf(net.minecraft.core.Direction.from3DDataValue(-2-f.target()).getNormal()):UP;
            var mark=slam?RelayPlunge.mark(f.dir(),normal,f.dir()):null;
            if(slam){
                Vec3 forward=mark.forward(),right=mark.right();
                boolean flat=RelaySurface.fits(p,mark);
                p=p.add(normal.scale(.044));
                if(flat)for(int i=0;i<18;i++){
                    double reach=.72+rand(i+71)*1.64;
                    Vec3 delta=mark.radial(i*2.4).scale(reach*fade(t*6));
                    Vec3 bend=p.add(delta.scale(.48)).add(mark.radial(i*3.2).scale(.21));
                    Vec3 z=p.add(delta);
                    line(solid,p,bend,.12*alpha,.068*alpha,0x1b0a19,alpha);
                    line(solid,bend,z,.068*alpha,0,0x1b0a19,alpha);
                    ray(p,bend,.056*alpha,col,alpha);ray(bend,z,.038*alpha,col,alpha);
                }
                double distance=mark.length();
                for(int j=0;j<12;j++){
                    Vec3 b=p.subtract(forward.scale(j*distance/12)).add(right.scale((.5-rand(seed+j))*mark.halfWidth()));
                    double height=(.45+rand(j*21+5)*1.74)*sin(PI*fade(t*1.46))*(1-.052*j);
                    Vec3 tip=b.add(normal.scale(height)).add(forward.scale(height*.23));
                    line(solid,b,tip,.172*alpha,0,0x250d1d,.93*alpha);
                    ray(b.add(right.scale(.095)),tip,.056,col,alpha);
                }
            }else{
                Vec3 norm=eye.subtract(p).normalize(),right=norm.cross(UP).normalize();
                Vec3 vertical=right.cross(norm);
                double burst=fade(1-t*2.66);
                for(int i=0;i<8;i++){
                    double a=i*PI/4+.46;
                    Vec3 z=right.scale(cos(a)).add(vertical.scale(sin(a)));
                    double len=(i%4==0?1.13:i%2==0?.56:.36)*scale;
                    ray(p,p.add(z.scale(len*(.69+t))),.083*burst,col,burst);
                }
                if(force>1.8){
                    for(int s:new int[]{-1,1}){
                        Vec3 b=p.add(right.scale(s*(.23+t*.41)));
                        ray(b,b.add(right.scale(s*.44)).add(0,1.18*alpha,0),.072*alpha,col,alpha);
                    }
                }
            }
            int count=slam?44:force>1.7?33:18;
            for(int i=0;i<count;i++){
                int k=seed+i*47;
                Vec3 speed=(slam?mark.radial(2*PI*rand(k)):radial(2*PI*rand(k))).scale((.035+.177*rand(k+1))*scale)
                    .add(normal.scale(slam?.09+.28*rand(k+2):-.12+.38*rand(k+2)));
                double time=min(age+.18,16),btime=max(0,time-(.65+rand(k+3)*1.77));
                Vec3 a=p.add(speed.scale(btime)).add(0,-btime*btime*.016,0),z=p.add(speed.scale(time)).add(0,-time*time*.016,0);
                if(slam&&z.subtract(p).dot(normal)<0)continue;
                if(i%4==0)line(solid,a,z,.046*alpha,.017*alpha,0x2b1829,alpha);
                ray(z,a,(.016+rand(k+5)*.026)*alpha,i%5==0?0xffdeb6:col,alpha);
            }
        }
        void sweep(Frame f,double age,Entity owner,int col){
            if(owner==null)return;
            boolean vertical=f.action()==Q;
            double u=RelayMotion.clock(age,f.duration(),vertical);
            Vec3 dir=vertical?(f.target()==-2?RelayPlunge.groundAim(owner,f.dir()):f.dir()):RelayPlunge.view(owner,partial);
            Vec3 cross=dir.cross(UP).normalize();
            if(cross.lengthSqr()<.1)cross=new Vec3(1,0,0);
            Vec3 origin=owner.getEyePosition(partial).add(0,-.16,0);
            var floor=vertical?RelayClient.of(owner).preview(owner,dir,f.start()+age):null;
            if(floor!=null&&floor.getType()==net.minecraft.world.phys.HitResult.Type.BLOCK){
                Vec3 normal=Vec3.atLowerCornerOf(floor.getDirection().getNormal());
                var mark=RelayPlunge.mark(floor.getLocation().subtract(RelayPlunge.pivot(owner)),normal,dir);
                Vec3 tip=floor.getLocation().add(normal.scale(.04)),h=mark.forward();
                Vec3 p=mark.origin(floor.getLocation(),.04);
                Vec3 edge=mark.right();
                if(RelaySurface.fits(floor.getLocation(),mark))for(int s:new int[]{-1,1}){
                    Vec3 start=p.add(edge.scale(s*.57*mark.halfWidth())),end=tip.add(edge.scale(s*mark.halfWidth()));
                    line(lit,start,end,.017,.032,col,u*1.65);
                    for(int j=1;j<6;j++){
                        Vec3 a=start.lerp(end,j/6.);
                        ray(a,a.add(h.scale(.28)).add(edge.scale(s*-.24)),.022,col,u*1.56);
                    }
                }
            }
            double anchor=vertical?.5:.60;
            if(u<anchor-.135||u>anchor+.241)return;
            int hand=owner instanceof net.minecraft.world.entity.LivingEntity living&&living.getMainArm()==net.minecraft.world.entity.HumanoidArm.LEFT?-1:1;
            double alpha=fade((u-anchor+.135)*10)*fade((anchor+.241-u)*7)*(source?.57:1);
            Vec3 prev=null,inside=null;
            for(int i=0;i<=21;i++){
                double k=i/21.,delay=(1-k)*(vertical?.091:.058);
                RelayMotion sweep=vertical?RelayMotion.plunge(u-delay,hand,false,f.value()==1,RelayClient.of(owner).stopAngle)
                    :new RelayMotion(u-delay,false,f.action()==BACK,hand,false,f.value()==1);
                Vec3 tip=sweep.point(owner.getEyePosition(partial),dir,4.08);
                Vec3 base=sweep.point(owner.getEyePosition(partial),dir,source?3.88-.42*k:3.87-1.17*k);
                if(prev!=null){
                    panel(lit,prev,tip,base,inside,col,alpha*k*.39,0);
                    line(lit,prev,tip,.035*k,.035*k,col,alpha*.88*k);
                    line(lit,prev,tip,.008*k,.008*k,0xffe7e7,alpha*k);
                    line(lit,inside,base,.009*k,.009*k,col,alpha*.58*k);
                }
                prev=tip;inside=base;
            }
        }
    }
}
