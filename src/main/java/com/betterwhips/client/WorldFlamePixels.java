package com.betterwhips.client;

final class WorldFlamePixels {
    static final float BASE=1f/16f, MIN=1f/128f;
    static final int MAX_SAMPLES=16;
    private WorldFlamePixels(){}

    static int sample(float[] p,int a,int b,int c,int axis,int aa,int ab,int ac,float[] out){
        int u=(axis+1)%3,v=(axis+2)%3;
        double au=p[a+u],av=p[a+v],bu=p[b+u]-au,bv=p[b+v]-av,cu=p[c+u]-au,cv=p[c+v]-av;
        double det=bu*cv-bv*cu;
        if(!Double.isFinite(det)||Math.abs(det)<1e-10)return 0;
        double loU=Math.min(au,Math.min(p[b+u],p[c+u])),hiU=Math.max(au,Math.max(p[b+u],p[c+u]));
        double loV=Math.min(av,Math.min(p[b+v],p[c+v])),hiV=Math.max(av,Math.max(p[b+v],p[c+v]));
        for(float cell=BASE,grid=1f/BASE;cell>=MIN;cell*=.5f,grid*=2){
            int x0=(int)Math.floor(loU*grid),x1=(int)Math.floor(hiU*grid),y0=(int)Math.floor(loV*grid),y1=(int)Math.floor(hiV*grid);
            long box=(long)(x1-x0+1)*(y1-y0+1);
            if(box>64)break;
            int n=scan(p,a,b,c,axis,aa,ab,ac,out,MAX_SAMPLES,cell,x0,x1,y0,y1,au,av,bu,bv,cu,cv,det,loU,hiU,loV,hiV,null);
            if(n>0){

                float coverage=(float)Math.min(1,Math.abs(det)*.5/(n*cell*cell));
                for(int k=0;k<n;k++)out[k*6+4]*=coverage;
                return n;
            }
        }

        double uCenter=(p[a+u]+p[b+u]+p[c+u])/3.0,vCenter=(p[a+v]+p[b+v]+p[c+v])/3.0;
        double coverage=Math.min(1,Math.abs(det)*.5/(MIN*MIN));
        put(out,0,axis,(Math.floor(uCenter/MIN)+.5)*MIN,(Math.floor(vCenter/MIN)+.5)*MIN,
            (p[a+axis]+p[b+axis]+p[c+axis])/3.0,MIN,(aa+ab+ac)/3.0*coverage);
        return 1;
    }

    static int sampleEffect(float[] p,int a,int b,int c,int axis,int aa,int ab,int ac,float[] out,int limit){
        return sampleEffect(p,a,b,c,axis,aa,ab,ac,out,limit,null);
    }
    static int sampleEffect(float[] p,int a,int b,int c,int axis,int aa,int ab,int ac,float[] out,int limit,double[] weights){
        int u=(axis+1)%3,v=(axis+2)%3;
        double au=p[a+u],av=p[a+v],bu=p[b+u]-au,bv=p[b+v]-av,cu=p[c+u]-au,cv=p[c+v]-av;
        double det=bu*cv-bv*cu;
        if(!Double.isFinite(det)||Math.abs(det)<1e-10)return 0;
        double loU=Math.min(au,Math.min(p[b+u],p[c+u])),hiU=Math.max(au,Math.max(p[b+u],p[c+u]));
        double loV=Math.min(av,Math.min(p[b+v],p[c+v])),hiV=Math.max(av,Math.max(p[b+v],p[c+v]));
        float cell=BASE;
        while(cell<16 && ((hiU-loU)/cell+2)*((hiV-loV)/cell+2)>limit*2)cell*=2;
        float initial=cell;
        for(float grid=1f/initial;cell>=MIN;cell*=.5f,grid*=2){
            int x0=(int)Math.floor(loU*grid),x1=(int)Math.floor(hiU*grid),y0=(int)Math.floor(loV*grid),y1=(int)Math.floor(hiV*grid);
            long box=(long)(x1-x0+1)*(y1-y0+1);
            if(box>limit*4L)break;
            int n=scan(p,a,b,c,axis,aa,ab,ac,out,limit,cell,x0,x1,y0,y1,au,av,bu,bv,cu,cv,det,loU,hiU,loV,hiV,weights);
            if(n>0){
                float coverage=(float)Math.min(1,Math.abs(det)*.5/(n*cell*cell));
                for(int k=0;k<n;k++)out[k*6+4]*=coverage;
                return n;
            }
        }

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

        if(weights!=null)for(int k=0;k<count;k++)weights[2*k]=Double.NaN;
        return count;
    }

    private static int scan(float[] p,int a,int b,int c,int axis,int aa,int ab,int ac,float[] out,int limit,
                            float cell,int x0,int x1,int y0,int y1,double au,double av,double bu,double bv,double cu,double cv,double det,
                            double loU,double hiU,double loV,double hiV,double[] weights){

        double spanU=hiU-loU,spanV=hiV-loV;
        double scale=Math.max(spanU,spanV);
        if(scale<32 && Math.abs(det)>scale*scale*1e-5 && Math.abs(au)<65536 && Math.abs(av)<65536){
            double padU=spanU*4e-6+1e-10,padV=spanV*4e-6+1e-10;
            if((x0+.5)*cell<loU-padU)x0++;
            if((x1+.5)*cell>hiU+padU)x1--;
            if(x0>x1)return 0;
            if((y0+.5)*cell<loV-padV)y0++;
            if((y1+.5)*cell>hiV+padV)y1--;
            if(y0>y1)return 0;
        }
        int n=0;
        double sign=det>0?1:-1,abs=Math.abs(det);

        double low=-1.00001e-6*abs,high=(1+1.00001e-6)*abs;

        boolean useB=Math.abs(bv)>=Math.abs(cv);
        double dy=useB?bv:cv,dx=useB?bu:cu;
        boolean clip=x1-x0>=7 && y1-y0>=5 && scale<32 && Math.abs(au)<65536
                && Math.abs(av)<65536 && Math.abs(dy)>cell && abs<.28*spanU*spanV;
        double slope=clip?dx/dy:0,offset=clip?(useB?-det:det)/dy:0;
        double min=au+Math.min(0,offset)-.001*cell,max=au+Math.max(0,offset)+.001*cell;
        for(int y=y0;y<=y1;y++){
            double pv=(y+.5)*cell,dv=pv-av,sc=dv*cu,tc=bu*dv;
            int left=x0,right=x1;
            if(clip){
                double shift=dv*slope;
                left=Math.max(left,(int)Math.floor((min+shift)/cell));
                right=Math.min(right,(int)Math.floor((max+shift)/cell));
            }
            for(int x=left;x<=right;x++){
                double pu=(x+.5)*cell,du=pu-au;
                double sn=du*cv-sc,tn=tc-bv*du;
                double ss=sign*sn,tt=sign*tn;
                if(ss<low||tt<low||ss+tt>high)continue;
                double s=sn/det,t=tn/det,r=1-s-t;
                if(s< -1e-6||t< -1e-6||r< -1e-6)continue;
                if(n==limit)return n;
                if(weights!=null){
                    weights[n*2]=(pu==(float)pu&&pv==(float)pv)?s:Double.NaN;
                    weights[n*2+1]=t;
                }
                put(out,n++,axis,pu,pv,r*p[a+axis]+s*p[b+axis]+t*p[c+axis],cell,r*aa+s*ab+t*ac);
            }
        }
        return n;
    }
    private static void put(float[] out,int n,int axis,double u,double v,double depth,float cell,double alpha){
        int i=n*6;out[i+(axis+1)%3]=(float)u;out[i+(axis+2)%3]=(float)v;out[i+axis]=(float)depth;
        out[i+3]=cell;out[i+4]=(float)Math.max(0,Math.min(255,alpha));out[i+5]=axis;
    }
}
