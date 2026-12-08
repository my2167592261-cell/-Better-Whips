package com.betterwhips.client;

/** Surface-only world-axis pixels. Each sample keeps its own interpolated depth;
 * no volume cubes, camera-aligned sprites, or extended triangle proxies. */
final class WorldFlamePixels {
    static final float BASE=1f/16f, MIN=1f/128f;
    static final int MAX_SAMPLES=16;
    private WorldFlamePixels(){}
    // Output: world-grid x/y/z of center, side length, alpha, axis.
    static int sample(float[] p,int a,int b,int c,int axis,int aa,int ab,int ac,float[] out){
        int u=(axis+1)%3,v=(axis+2)%3;
        double au=p[a+u],av=p[a+v],bu=p[b+u]-au,bv=p[b+v]-av,cu=p[c+u]-au,cv=p[c+v]-av;
        double det=bu*cv-bv*cu;
        if(!Double.isFinite(det)||Math.abs(det)<1e-10)return 0;
        double loU=Math.min(au,Math.min(p[b+u],p[c+u])),hiU=Math.max(au,Math.max(p[b+u],p[c+u]));
        double loV=Math.min(av,Math.min(p[b+v],p[c+v])),hiV=Math.max(av,Math.max(p[b+v],p[c+v]));
        for(float cell=BASE;cell>=MIN;cell*=.5f){
            int x0=(int)Math.floor(loU/cell),x1=(int)Math.floor(hiU/cell),y0=(int)Math.floor(loV/cell),y1=(int)Math.floor(hiV/cell);
            long box=(long)(x1-x0+1)*(y1-y0+1);
            if(box>64)break;
            int n=0;
            cells: for(int y=y0;y<=y1;y++)for(int x=x0;x<=x1;x++){
                double pu=(x+.5)*cell,pv=(y+.5)*cell;
                double s=((pu-au)*cv-(pv-av)*cu)/det,t=(bu*(pv-av)-bv*(pu-au))/det,r=1-s-t;
                if(s< -1e-6||t< -1e-6||r< -1e-6)continue;
                if(n==MAX_SAMPLES)break cells;
                put(out,n++,axis,pu,pv,r*p[a+axis]+s*p[b+axis]+t*p[c+axis],cell,r*aa+s*ab+t*ac);
            }
            if(n>0){
                // Keep projected brightness proportional to the actual face.
                // A tiny triangle must not become a full-strength large pixel.
                float coverage=(float)Math.min(1,Math.abs(det)*.5/(n*cell*cell));
                for(int k=0;k<n;k++)out[k*6+4]*=coverage;
                return n;
            }
        }
        // A very thin face can miss every sample center. Retain its energy in
        // one fine axis-aligned pixel rather than reverting to an angled face.
        double uCenter=(p[a+u]+p[b+u]+p[c+u])/3.0,vCenter=(p[a+v]+p[b+v]+p[c+v])/3.0;
        double coverage=Math.min(1,Math.abs(det)*.5/(MIN*MIN));
        put(out,0,axis,(Math.floor(uCenter/MIN)+.5)*MIN,(Math.floor(vCenter/MIN)+.5)*MIN,
            (p[a+axis]+p[b+axis]+p[c+axis])/3.0,MIN,(aa+ab+ac)/3.0*coverage);
        return 1;
    }
    /** Same surface sampling as flame, but allows broader combat VFX faces.
     * Bounded grid scan, no projection outside the original depth range. */
    static int sampleEffect(float[] p,int a,int b,int c,int axis,int aa,int ab,int ac,float[] out,int limit){
        int u=(axis+1)%3,v=(axis+2)%3;
        double au=p[a+u],av=p[a+v],bu=p[b+u]-au,bv=p[b+v]-av,cu=p[c+u]-au,cv=p[c+v]-av;
        double det=bu*cv-bv*cu;
        if(!Double.isFinite(det)||Math.abs(det)<1e-10)return 0;
        double loU=Math.min(au,Math.min(p[b+u],p[c+u])),hiU=Math.max(au,Math.max(p[b+u],p[c+u]));
        double loV=Math.min(av,Math.min(p[b+v],p[c+v])),hiV=Math.max(av,Math.max(p[b+v],p[c+v]));
        float cell=BASE;
        while(cell<16 && ((hiU-loU)/cell+2)*((hiV-loV)/cell+2)>limit*2)cell*=2;
        float initial=cell;
        for(;cell>=MIN;cell*=.5f){
            int x0=(int)Math.floor(loU/cell),x1=(int)Math.floor(hiU/cell),y0=(int)Math.floor(loV/cell),y1=(int)Math.floor(hiV/cell);
            long box=(long)(x1-x0+1)*(y1-y0+1);
            if(box>limit*4L)break;
            int n=0;
            cells:for(int y=y0;y<=y1;y++)for(int x=x0;x<=x1;x++){
                double pu=(x+.5)*cell,pv=(y+.5)*cell;
                double s=((pu-au)*cv-(pv-av)*cu)/det,t=(bu*(pv-av)-bv*(pu-au))/det,r=1-s-t;
                if(s< -1e-6||t< -1e-6||r< -1e-6)continue;
                if(n==limit)break cells;
                put(out,n++,axis,pu,pv,r*p[a+axis]+s*p[b+axis]+t*p[c+axis],cell,r*aa+s*ab+t*ac);
            }
            if(n>0){
                float coverage=(float)Math.min(1,Math.abs(det)*.5/(n*cell*cell));
                for(int k=0;k<n;k++)out[k*6+4]*=coverage;
                return n;
            }
        }
        // A long thin face may miss every grid center. Sample along its
        // longest edge, with the third vertex contributing to actual depth.
        double abLen=Math.hypot(bu,bv),acLen=Math.hypot(cu,cv),bcLen=Math.hypot(bu-cu,bv-cv);
        int e0=a,e1=b,other=c,alpha0=aa,alpha1=ab,alpha2=ac;double len=abLen;
        if(acLen>len){e1=c;other=b;alpha1=ac;alpha2=ab;len=acLen;}
        if(bcLen>len){e0=b;e1=c;other=a;alpha0=ab;alpha1=ac;alpha2=aa;len=bcLen;}
        float fine=Math.max(MIN,Math.min(initial,BASE));
        while(len/fine>limit&&fine<16)fine*=2;
        int count=Math.max(1,Math.min(limit,(int)Math.ceil(len/fine)));
        double coverage=Math.min(1,Math.abs(det)*.5/(count*fine*fine));
        for(int k=0;k<count;k++){
            double t=(k+.5)/count,s0=(1-t)*.92,s1=t*.92,s2=.08;
            double pu=p[e0+u]*s0+p[e1+u]*s1+p[other+u]*s2,pv=p[e0+v]*s0+p[e1+v]*s1+p[other+v]*s2;
            put(out,k,axis,(Math.floor(pu/fine)+.5)*fine,(Math.floor(pv/fine)+.5)*fine,p[e0+axis]*s0+p[e1+axis]*s1+p[other+axis]*s2,fine,(alpha0*s0+alpha1*s1+alpha2*s2)*coverage);
        }
        return count;
    }
    private static void put(float[] out,int n,int axis,double u,double v,double depth,float cell,double alpha){
        int i=n*6;out[i+(axis+1)%3]=(float)u;out[i+(axis+2)%3]=(float)v;out[i+axis]=(float)depth;
        out[i+3]=cell;out[i+4]=(float)Math.max(0,Math.min(255,alpha));out[i+5]=axis;
    }
}
