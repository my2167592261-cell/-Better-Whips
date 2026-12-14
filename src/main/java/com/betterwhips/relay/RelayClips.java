package com.betterwhips.relay;

import java.io.*;

final class RelayClips {
    static final int LEFT=0,RIGHT=1,SLAM=2,CAST=3,OPEN=4,SHIELD=5,HEAL=6,BREAK=7,SLAM_RETURN=8,CAST_RETURN=9,WALK=10;
    static final int REST=11,ALERT=12,MARCH=13,HOME=14,SPRINT=15,START=16,READY_STEP=17,RELAX=18,READY_IN=19;
    private static final int WIDTH=19,COUNT=20;
    private static final float[][] tracks=new float[2*COUNT][];
    static {
        try(var in=RelayClips.class.getResourceAsStream("/assets/better_whips/relay/movement.bin")){
            if(in==null)throw new IOException("Missing movement.bin");
            try(var d=new DataInputStream(new BufferedInputStream(in))){
                if(d.readInt()!=0x4d4f5632)throw new IOException("Motion format");
                for(int i=0;i<tracks.length;i++){
                    int count=d.readInt();
                    if(count<2||count>2000)throw new IOException("Motion length");
                    float[] data=tracks[i]=new float[WIDTH*count];
                    for(int j=0;j<data.length;j++)data[j]=d.readFloat();
                }
                if(d.read()!=-1)throw new IOException("Unexpected motion data");
            }
        }catch(IOException e){throw new ExceptionInInitializerError(e);}
    }
    final float[] keys;
    final int a,b;
    final double weight;
    RelayClips(int clip,boolean ultimate,double t){
        keys=tracks[clip+(ultimate?COUNT:0)];
        double f=Math.max(0,Math.min(1,t))*(keys.length/WIDTH-1);
        a=(int)f*WIDTH;b=Math.min(keys.length-WIDTH,a+WIDTH);weight=f-(int)f;
    }
    double yawAt(double t){return at(t,0);}
    double at(double t,int column){
        double f=Math.max(0,Math.min(1,t))*(keys.length/WIDTH-1);
        int i=(int)f*WIDTH,j=Math.min(keys.length-WIDTH,i+WIDTH);
        return keys[i+column]+(f-(int)f)*(keys[j+column]-keys[i+column]);
    }
    double get(int column){return keys[a+column]+weight*(keys[b+column]-keys[a+column]);}
}
