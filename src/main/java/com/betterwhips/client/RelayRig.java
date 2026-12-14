package com.betterwhips.client;

import java.io.*;
import com.betterwhips.relay.RelayMotion;
import java.nio.*;
import java.util.*;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

public final class RelayRig {
    public static final int IDLE=0,OVERDRIVE=1,LEFT=2,RIGHT=3,CRUSH=4,BRACED=5,IN=12,OUT=13;
    public final int count;
    final int[] parents,groups,counts;
    final Matrix4f[] world;
    final String[] bone;
    final Vector3f[] bind;
    final float[][] rest,current;
    final Clip[] clips;
    final FloatBuffer palette;

    private final byte[] luminous;
    final float[] pulse;
    float sweep;
    ByteBuffer vertices,indices;
    private final Quaternionf quaternion=new Quaternionf();
    private record Track(int node,int path,boolean step,int size,float[] data){}
    private record Clip(String name,float frames,Track[] tracks){}
    private static ByteBuffer block(DataInputStream d,int n)throws IOException{
        ByteBuffer b=ByteBuffer.allocateDirect(n).order(ByteOrder.nativeOrder());
        byte[] data=new byte[65536];
        while(b.hasRemaining()){int len=Math.min(data.length,b.remaining());d.readFully(data,0,len);b.put(data,0,len);}
        return b.flip();
    }
    static InputStream asset(String path)throws IOException{
        var in=RelayRig.class.getResourceAsStream("/assets/better_whips/"+path);
        if(in==null)throw new FileNotFoundException(path);
        return in;
    }
    public RelayRig() throws IOException{
        try(var d=new DataInputStream(new BufferedInputStream(asset("relay/relay.rig"),65536))){
            if(d.readInt()!=0x43523332)throw new IOException("Invalid relay skin");
            count=d.readInt();
            luminous=new byte[count];pulse=new float[count];
            parents=new int[count];world=new Matrix4f[count];rest=new float[count][10];current=new float[count][10];
            bind=new Vector3f[count];bone=new String[count];
            palette=ByteBuffer.allocateDirect(count*64).order(ByteOrder.nativeOrder()).asFloatBuffer();
            for(int i=0;i<count;i++){
                bone[i]=d.readUTF();
                String name=bone[i];
                if(name.startsWith("R_")||name.startsWith("U_")){
                    int bank=name.startsWith("R_")?1:-1;
                    if(name.startsWith("Pulse_",2))luminous[i]=(byte)bank;
                    if(name.startsWith("Flash_",2))luminous[i]=(byte)(bank*2);
                }
                parents[i]=d.readInt();world[i]=new Matrix4f();
                for(int j=0;j<6;j++)rest[i][j<3?j:j+4]=d.readFloat();
                rest[i][6]=1;bind[i]=new Vector3f(d.readFloat(),d.readFloat(),d.readFloat());
            }
            clips=new Clip[d.readInt()];
            for(int i=0;i<clips.length;i++){
                String name=d.readUTF();float duration=d.readFloat();var tracks=new Track[d.readInt()];
                for(int k=0;k<tracks.length;k++){
                    int id=d.readUnsignedShort(),path=d.readUnsignedByte();boolean step=d.readBoolean();
                    int size=d.readUnsignedShort();float[] data=new float[size*(path==1?4:3)];
                    for(int j=0;j<data.length;j++)data[j]=d.readFloat();
                    tracks[k]=new Track(id,path,step,size,data);
                }
                clips[i]=new Clip(name,duration,tracks);
            }
            int nv=d.readInt(),ni=d.readInt();groups=new int[d.readInt()];counts=new int[groups.length];
            for(int i=0;i<groups.length;i++){groups[i]=d.readInt();counts[i]=d.readInt();}
            vertices=block(d,nv*32);indices=block(d,ni*4);
        }
    }
    public float duration(int clip){return clips[clip].frames;}
    private void apply(int clip,float sample,boolean spineOnly){
        for(Track t:clips[clip].tracks){
            if(spineOnly&&t.node>=24)continue;
            int w=t.path==1?4:3,o=t.path==0?0:t.path==1?3:7;
            float f=Math.min(t.size-1,Math.max(0,sample));int a=(int)f,b=Math.min(a+1,t.size-1);
            float s=t.step?0:f-a;
            for(int i=0;i<w;i++)current[t.node][o+i]=t.data[a*w+i]+s*(t.data[b*w+i]-t.data[a*w+i]);
        }
    }

    private void blend(int clip,double sample,double weight,boolean overlay){
        if(weight<=0)return;
        for(Track t:clips[clip].tracks){
            if(t.node<24||overlay&&t.step)continue;
            int w=t.path==1?4:3,o=t.path==0?0:t.path==1?3:7;
            double f=Math.min(t.size-1,Math.max(0,sample));
            int a=(int)f,b=Math.min(a+1,t.size-1);
            double frac=t.step?0:f-a;
            float[] row=current[t.node];
            float sign=1;
            if(w==4){
                double dot=0;
                for(int j=0;j<4;j++)dot+=row[o+j]*(t.data[a*w+j]*(1-frac)+t.data[b*w+j]*frac);
                if(dot<0)sign=-1;
            }
            for(int j=0;j<w;j++){
                double v=sign*(t.data[a*w+j]*(1-frac)+t.data[b*w+j]*frac);
                row[o+j]+=(float)((v-row[o+j])*weight);
            }
        }
    }
    private final Quaternionf previous=new Quaternionf(),next=new Quaternionf();
    private void link(Quaternionf q,RelayMotion a,int i,RelayFlex flex,float weight){
        double yaw=a.linkYaw(i),pitch=a.linkPitch(i);
        if(flex!=null&&flex.blocks.active){
            q.rotationY(-(float)flex.blocks.yaw[i]).rotateX((float)(flex.blocks.pitch[i]-Math.PI*.5))
                .rotateY((float)flex.blocks.bank);
            return;
        }
        if(flex!=null&&weight>0){
            yaw+=weight*flex.yaw[i];pitch+=weight*flex.pitch[i];
        }
        q.rotationY(-(float)yaw).rotateX((float)(pitch-Math.PI*.5)).rotateY((float)a.bank);
    }

    private void poseChain(RelayMotion a,RelayFlex flex,float weight){
        link(previous,a,0,flex,weight);
        for(int i=0;i<RelayMotion.links();i++){
            System.arraycopy(rest[i],0,current[i],0,10);
            if(i==0)continue;
            link(next,a,i,flex,weight);
            previous.difference(next,quaternion);
            current[i][3]=quaternion.x;current[i][4]=(float)a.hand*quaternion.y;
            current[i][5]=(float)a.hand*quaternion.z;current[i][6]=quaternion.w;
            previous.set(next);
        }
    }
    public void evaluate(int clip,float sample,int motion,float swing){
        evaluate(clip,sample,motion,swing,null,false);
    }
    public void evaluate(int clip,float sample,int motion,float swing,RelayMotion drive,boolean first){
        evaluate(clip,sample,motion,swing,drive,first,Double.NaN,0,0);
    }
    void evaluate(int clip,float sample,int motion,float swing,RelayMotion drive,boolean first,double clock,double guard,float layer){
        evaluate(clip,sample,motion,swing,drive,first,clock,guard,layer,null,0);
    }
    void evaluate(int clip,float sample,int motion,float swing,RelayMotion drive,boolean first,double clock,double guard,float layer,RelayFlex flex,float weight){
        for(int i=0;i<count;i++)System.arraycopy(rest[i],0,current[i],0,10);
        if(Double.isNaN(clock))apply(clip,sample,false);
        else if(clip>=IN){
            apply(clip,sample,false);

            double w=1-RelayMotion.ease(Math.min(sample,128-sample)/14.);
            int bank=(clip==IN)==(sample<64)?0:6;
            if(w>0){
                blend(bank,clock*3%254,w,false);
                blend(bank+BRACED,clock*3%260,guard*w,false);
            }
        }
        else{
            int bank=clip>=6?6:0;
            apply(bank,(float)(clock*3%254),false);
            blend(bank+BRACED,clock*3%260,guard,false);
            if(clip!=bank)blend(clip,sample,layer,true);
        }
        sweep=(float)((Double.isNaN(clock)?sample/3.:clock)%50)*.084f-.15f;
        if(drive!=null)poseChain(drive,flex,weight);
        else if(motion>=0)apply(motion,swing,true);
        for(int i=0;i<count;i++){
            float[] a=current[i];
            quaternion.set(a[3],a[4],a[5],a[6]).normalize();
            Matrix4f m=world[i].translationRotateScale(a[0],a[1],a[2],quaternion.x,quaternion.y,quaternion.z,quaternion.w,a[7],a[8],a[9]);
            if(parents[i]>=0)world[parents[i]].mulAffine(m,m);
        }
        for(int i=0;i<count;i++){
            world[i].translate(bind[i]).get(16*i,palette);
            palette.put(16*i+7,sweep);
            int type=luminous[i];
            if(type==0)continue;

            float x=Math.abs(type)==1?(current[i][9]-1f)/.46f:(current[i][7]-.40f)/.80f;
            x=Math.max(0,Math.min(1,x));
            pulse[i]=Math.copySign(.10f+.90f*x*x*(3-2*x),type);

            palette.put(16*i+3,pulse[i]);
        }
    }
    public int joint(String name){for(int i=0;i<bone.length;i++)if(bone[i].equals(name))return i;throw new IllegalArgumentException(name);}
}
