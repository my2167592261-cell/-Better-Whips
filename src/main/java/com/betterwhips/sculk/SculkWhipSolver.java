package com.betterwhips.sculk;

import com.betterwhips.physics.DestructionWhipAttackPath;
import com.betterwhips.physics.WhipBlockCollision;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import java.util.Arrays;

/** Material coordinates are indexed from the fixed tip; feed material through the portal.
 * The actual deployed length advances exactly one block per game tick. */
public final class SculkWhipSolver {
    public static final int SEGMENTS=44, POINTS=SEGMENTS+1, SUBSTEPS=8;
    public static final double LENGTH=11, STEP=LENGTH/SEGMENTS, DT=1.0/20/SUBSTEPS;
    private static final int ITERATIONS=7;
    private static final double RETENTION=Math.pow(.992,1.0/SUBSTEPS);
    public final Vec3[] points=new Vec3[POINTS], previous=new Vec3[POINTS];
    private final double[] radii=new double[SEGMENTS];
    private final SculkMuscleStroke muscle=new SculkMuscleStroke();
    private final double[] lengthLambda=new double[SEGMENTS], bendLambda=new double[SEGMENTS];
    private static final double LENGTH_COMPLIANCE=2e-9, BEND_COMPLIANCE=1.6e-7;
    public double length;
    public SculkWhipSolver(Vec3 root){Arrays.fill(radii,.14);reset(root);}
    public void reset(Vec3 root){Arrays.fill(points,root);Arrays.fill(previous,root);length=0;muscle.reset();}
    public void beginAttack(){muscle.reset(); /* Never clear the existing velocity field. */ }
    public void translate(Vec3 delta){
        for(int i=0;i<POINTS;i++){points[i]=points[i].add(delta);previous[i]=previous[i].add(delta);}
    }
    public int first(){return Math.max(0,SEGMENTS-(int)Math.ceil(length/STEP-1e-7));}
    private double rest(int i){return i==first()?Math.max(0,length-(SEGMENTS-i-1)*STEP):STEP;}
    public void step(Level level,Player player,Vec3 root,Vec3 axis,Vec3 aim,double target,double time,boolean driving,int sign,double age,double windup,long seed,WhipBlockCollision.TickCache cache){
        int oldFirst=first();double oldLength=length;
        length+=Math.copySign(Math.min(Math.abs(target-length),1.0/SUBSTEPS),target-length);
        length=Math.max(0,Math.min(LENGTH,length));int first=first();
        if(length<1e-7){reset(root);return;}
        Vec3 right=new Vec3(-axis.z,0,axis.x);if(right.lengthSqr()<1e-8)right=new Vec3(1,0,0);right=right.normalize();
        Vec3 rootMotion=root.subtract(points[oldFirst]);
        if(length<oldLength){
            Vec3[] oldP=points.clone(),oldPrev=previous.clone();
            for(int i=first+1;i<POINTS;i++){
                double d=Math.max(0,length-(SEGMENTS-i)*STEP);
                points[i]=sample(oldP,oldFirst,oldLength,d);previous[i]=sample(oldPrev,oldFirst,oldLength,d);
            }
        }
        if(length>oldLength){
            // The next material link inherits the velocity of the existing proximal link.
            Vec3 inherited=oldFirst<SEGMENTS?points[oldFirst+1].subtract(previous[oldFirst+1]):axis.scale(20*DT);
            for(int i=first+1;i<=oldFirst;i++){
                double d=Math.max(.005,(i-first-1)*STEP+rest(first));
                Vec3 p=root.add(axis.scale(d)).add(right.scale(Math.sin(time*.72+i*.8)*.025));
                points[i]=p;previous[i]=p.subtract(inherited.lerp(rootMotion.add(axis.scale(20*DT)),.35));
            }
        }
        for(int i=0;i<=first;i++){points[i]=root;previous[i]=root;}
        Vec3[] before=points.clone();
        if(driving){
            Vec3[] candidate=muscle.pose(points,first,length,root,axis,player.getEyePosition(),aim,age,windup,sign,seed);
            // Limit whole-pose progress, not individual point displacement: preserve material
            // length and prevent an IK branch change or a blocked pose from teleporting links.
            double maxMove=0;
            Vec3 rootShift=root.subtract(before[first]);
            for(int i=first+1;i<POINTS;i++)maxMove=Math.max(maxMove,candidate[i].distanceTo(before[i].add(rootShift)));
            double blend=Math.min(1,165*DT/Math.max(1e-9,maxMove));
            if(blend<1){
                Vec3[] desired=candidate.clone();
                candidate[first+1]=root.add(axis.scale(rest(first)));
                Vec3 tangent=axis;
                for(int i=first+1;i<SEGMENTS;i++){
                    Vec3 oldDir=before[i+1].subtract(before[i]).normalize();
                    Vec3 newDir=desired[i+1].subtract(desired[i]).normalize();
                    if(oldDir.lengthSqr()<1e-8)oldDir=tangent;
                    Vec3 d=SculkMuscleStroke.mixDirection(oldDir,newDir,blend);
                    d=limitDirection(d,tangent,Math.toRadians(i<first+4?26+12*(i-first-1):i==first+4?38:12));
                    candidate[i+1]=candidate[i].add(d.scale(rest(i)));tangent=d;
                }
            }
            var muscleEnv=WhipBlockCollision.buildBroadphase(level,before,candidate,radii,1,cache);
            boolean blocked=false;
            for(int i=first;i<SEGMENTS;i++)if(WhipBlockCollision.findContact(muscleEnv[i],before[i],before[i+1],candidate[i],candidate[i+1],radii[i],.88)!=null){blocked=true;break;}
            if(!blocked){
                for(int i=0;i<POINTS;i++){previous[i]=before[i];points[i]=candidate[i];}
                return;
            }
            // A wall overrides the authored attack. Use the collision-constrained passive solver
            // for this substep; never force the authored chain through a solid block.
        }
        for(int i=first+1;i<POINTS;i++){
            Vec3 p=points[i],v=p.subtract(previous[i]).scale(RETENTION);
            double max=145*DT;if(v.lengthSqr()>max*max)v=v.normalize().scale(max);
            previous[i]=p;
            double dist=Math.max(0,length-(SEGMENTS-i)*STEP);
            double sway=(driving?1:3)*Math.sin(time*.48-dist*2.1)+1*Math.sin(time*.19+dist*3);
            // Sculk is weightless: no world-down acceleration in any phase.
            Vec3 acc=right.scale(sway);
            if(length>oldLength&&!driving)acc=acc.add(axis.scale(14));
            points[i]=p.add(v).add(acc.scale(DT*DT));
        }
        for(int i=0;i<=first;i++)points[i]=root;
        pinRoot(first,root,axis);
        var env=WhipBlockCollision.buildBroadphase(level,before,points,radii,1,cache);
        // Same compliant distance/anti-fold solver as the golden heavy whip. Only the active
        // material participates. Do not reconstruct the entire chain after each substep.
        Arrays.fill(lengthLambda,0);Arrays.fill(bendLambda,0);
        boolean contacted=false;
        for(int pass=0;pass<ITERATIONS;pass++){
            pinRoot(first,root,axis);
            for(int i=first+1;i<SEGMENTS;i++)solveDistance(i,i+1,rest(i),LENGTH_COMPLIANCE,lengthLambda,i,false,first);
            for(int i=SEGMENTS-1;i>first;i--)solveDistance(i,i+1,rest(i),LENGTH_COMPLIANCE,lengthLambda,i,false,first);
            // Golden anti-fold minimum span: keep a smooth proximal bend, taper toward the tip.
            for(int i=first+1;i<SEGMENTS;i++){
                double u=(i-first-1)/(double)Math.max(1,SEGMENTS-first-2);
                double ratio=.38+.54*Math.pow(1-u,1.55);
                solveDistance(i-1,i+1,(rest(i-1)+rest(i))*ratio,BEND_COMPLIANCE,bendLambda,i-1,true,first);
            }
            // Correct the socket neck direction in physics, not in the renderer.
            enforceNeck(first,axis);
            if(pass==1||pass==4||pass==ITERATIONS-1)for(int i=first;i<SEGMENTS;i++){
                var hit=WhipBlockCollision.findContact(env[i],before[i],before[i+1],points[i],points[i+1],radii[i],.88);
                if(hit!=null){
                    contacted=true;
                    Vec3 c=hit.correction();if(c.lengthSqr()>.09)c=c.normalize().scale(.3);
                    if(i>first+1)points[i]=points[i].add(c.scale(1-hit.sample()));
                    if(i+1>first+1)points[i+1]=points[i+1].add(c.scale(i<=first+1?1:hit.sample()));
                }
            }
        }
        pinRoot(first,root,axis);
        // Keep the authored material length in free space. Translate the Verlet history by
        // the same correction, so normalization does not delete or inject velocity.
        // Never project a collision-constrained curve through a wall.
        if(!contacted){
            Vec3 tangent=axis;
            for(int i=first+1;i<SEGMENTS;i++){
                Vec3 delta=points[i+1].subtract(points[i]);double d=delta.length();
                Vec3 dir=d>1e-8?delta.scale(1/d):tangent;
                if(i<first+4)dir=limitDirection(dir,tangent,Math.toRadians(26+12*(i-first-1)));
                Vec3 corrected=points[i].add(dir.scale(rest(i))),c=corrected.subtract(points[i+1]);
                points[i+1]=corrected;previous[i+1]=previous[i+1].add(c);tangent=dir;
            }
        }
        pinRoot(first,root,axis);
        for(int i=0;i<first;i++)points[i]=root;
    }
    /** Cold draw follows the destruction whip's curved precision path, parameterized by
     * deployed arc length rather than its usual attack duration. No extra forward impulse.
     * The tip and existing material advance 0.125 blocks per substep (20 blocks/s).
     * Return false when solid collision prevents further deployment. */
    public boolean thrustStep(Level level,Player player,Vec3 root,Vec3 axis,Vec3 aim,long seed,WhipBlockCollision.TickCache cache){
        double next=Math.min(LENGTH,length+1.0/SUBSTEPS);
        int first=Math.max(0,SEGMENTS-(int)Math.ceil(next/STEP-1e-7));
        double lead=Math.min(STEP,next);
        Vec3 launch=axis.normalize();if(launch.lengthSqr()<1e-8)launch=aim;
        Vec3 neck=root.add(launch.scale(lead));
        Vec3 endpoint=DestructionWhipAttackPath.crosshairEndpoint(player.getEyePosition(),neck,aim,LENGTH-lead);
        var path=DestructionWhipAttackPath.sample(neck,null,endpoint,false,seed,launch);
        Vec3[] candidate=new Vec3[POINTS];Arrays.fill(candidate,root);
        Vec3 tangent=launch;
        for(int i=first+1;i<POINTS;i++){
            double d=next-(SEGMENTS-i)*STEP;
            double prevD=i==first+1?0:next-(SEGMENTS-i+1)*STEP;
            Vec3 desired=d<=lead?root.add(launch.scale(d)):path.pointAtLength(d-lead);
            Vec3 delta=desired.subtract(candidate[i-1]);
            Vec3 dir=delta.lengthSqr()>1e-12?delta.normalize():tangent;
            if(i==first+1)dir=launch;
            else if(i<=first+4)dir=limitDirection(dir,tangent,Math.toRadians(26+12*(i-first-2)));
            candidate[i]=candidate[i-1].add(dir.scale(d-prevD));tangent=dir;
        }
        var env=WhipBlockCollision.buildBroadphase(level,points,candidate,radii,1,cache);
        for(int i=first;i<SEGMENTS;i++){
            if(WhipBlockCollision.findContact(env[i],points[i],points[i+1],candidate[i],candidate[i+1],radii[i],.88)!=null)return false;
        }
        for(int i=0;i<POINTS;i++){
            // Preserve the last actual material position for a natural transition into free motion.
            previous[i]=points[i];points[i]=candidate[i];
        }
        length=next;return true;
    }
    private void pinRoot(int first,Vec3 root,Vec3 axis){points[first]=root;points[first+1]=root.add(axis.scale(rest(first)));}
    private void enforceNeck(int first,Vec3 axis){
        // Angular continuity, not six rigid links: the permitted bend grows with distance.
        Vec3 tangent=axis;
        for(int i=first+1;i<Math.min(SEGMENTS,first+4);i++){
            Vec3 delta=points[i+1].subtract(points[i]);double len=delta.length();if(len<1e-8)continue;
            Vec3 dir=limitDirection(delta.scale(1/len),tangent,Math.toRadians(26+12*(i-first-1)));
            points[i+1]=points[i].add(dir.scale(len));tangent=dir;
        }
    }
    private double weight(int i,int first){return i<=first+1?0:1;}
    private void solveDistance(int a,int b,double rest,double compliance,double[] lambda,int index,boolean minimumOnly,int first){
        Vec3 delta=points[b].subtract(points[a]);double distance=delta.length();
        if(distance<1e-9||(minimumOnly&&distance>=rest)){if(minimumOnly)lambda[index]=0;return;}
        double wa=weight(a,first),wb=weight(b,first),alpha=compliance/(DT*DT);
        if(wa+wb<=0)return;
        double dl=(-(distance-rest)-alpha*lambda[index])/(wa+wb+alpha);lambda[index]+=dl;
        Vec3 dir=delta.scale(1/distance);
        if(wa>0)points[a]=points[a].add(dir.scale(-wa*dl));if(wb>0)points[b]=points[b].add(dir.scale(wb*dl));
    }
    public static Vec3 limitDirection(Vec3 dir,Vec3 axis,double angle){
        if(dir.lengthSqr()<1e-9)return axis;
        double dot=Math.max(-1,Math.min(1,dir.dot(axis)));if(dot>=Math.cos(angle))return dir;
        Vec3 tangent=dir.subtract(axis.scale(dot));if(tangent.lengthSqr()<1e-9)tangent=axis.cross(Math.abs(axis.y)<.9?new Vec3(0,1,0):new Vec3(1,0,0));
        return axis.scale(Math.cos(angle)).add(tangent.normalize().scale(Math.sin(angle)));
    }
    private static Vec3 sample(Vec3[] nodes,int first,double length,double distance){
        double index=SEGMENTS-(length-distance)/STEP;int i=Math.max(first,Math.min(SEGMENTS-1,(int)Math.floor(index)));
        double lo=i==first?0:length-(SEGMENTS-i)*STEP,hi=length-(SEGMENTS-i-1)*STEP;
        return nodes[i].lerp(nodes[i+1],hi<=lo?0:Math.max(0,Math.min(1,(distance-lo)/(hi-lo))));
    }
}
