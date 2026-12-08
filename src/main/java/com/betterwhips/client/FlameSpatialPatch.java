package com.betterwhips.client;

/** A pixel mask on an actual deformed 3-D surface. No screen-space sampling,
 * no solid cells. The rectangle is just a conservative rasterization proxy;
 * the shader tests the original triangle at the center of each local cell. */
final class FlameSpatialPatch {
    static final float BASE_CELL=1f/16f;
    private FlameSpatialPatch(){}
    private static double area(float[] xyz,int a,int b,int c,int u,int v){
        return (double)(xyz[b+u]-xyz[a+u])*(xyz[c+v]-xyz[a+v])-(double)(xyz[b+v]-xyz[a+v])*(xyz[c+u]-xyz[a+u]);
    }
    static int axis(float[] xyz,int a,int b,int c,int d){
        int best=0;double magnitude=-1;
        for(int k=0;k<3;k++){
            int u=(k+1)%3,v=(k+2)%3;
            double score=Math.abs(area(xyz,a,b,c,u,v))+Math.abs(area(xyz,a,c,d,u,v));
            if(score>magnitude){magnitude=score;best=k;}
        }
        return best;
    }
    static int triangleAxis(float[] xyz,int a,int b,int c){return axis(xyz,a,b,c,c);}
    private static double altitude(float[] xyz,int a,int b,int c,int u,int v){
        double ab=Math.hypot(xyz[b+u]-xyz[a+u],xyz[b+v]-xyz[a+v]);
        double bc=Math.hypot(xyz[c+u]-xyz[b+u],xyz[c+v]-xyz[b+v]);
        double ca=Math.hypot(xyz[a+u]-xyz[c+u],xyz[a+v]-xyz[c+v]);
        return Math.abs(area(xyz,a,b,c,u,v))/Math.max(1e-9,Math.max(ab,Math.max(bc,ca)));
    }
    static float cell(float[] xyz,int a,int b,int c,int d,int axis){
        int u=(axis+1)%3,v=(axis+2)%3;
        double h1=altitude(xyz,a,b,c,u,v),h2=altitude(xyz,a,c,d,u,v);
        // Refine only thin details, not based on the camera or screen size.
        double h=h2<1e-7?h1:h1<1e-7?h2:Math.min(h1,h2);
        float cell=BASE_CELL;
        while(cell>1f/128f && h<cell*1.45)cell*=.5f;
        return cell;
    }
    // Bounds for conservative proxies. No unstable projection or unbounded
    // plane extrapolation is ever submitted to the rasterizer.
    static final float BASIS_SCALE=1024f;
    static final double MAX_PROXY_RATIO=12.0;
    static boolean build(float[] xyz,int a,int b,int c,int axis,float cell,float[] out,int[] data){
        int u=(axis+1)%3,v=(axis+2)%3;
        double au=xyz[a+u],av=xyz[a+v],bu=xyz[b+u]-au,bv=xyz[b+v]-av,cu=xyz[c+u]-au,cv=xyz[c+v]-av;
        double det=bu*cv-bv*cu;
        if(!Double.isFinite(det)||Math.abs(det)<1e-10)return false;
        double da=xyz[b+axis]-xyz[a+axis],dc=xyz[c+axis]-xyz[a+axis];
        double slopeU=(da*cv-dc*bv)/det,slopeV=(bu*dc-cu*da)/det;
        // For the dominant projection both slopes are <= 1. Allow a little
        // slack for the cached shared-quad axis, but never a near-edge-on plane.
        if(Math.abs(slopeU)>1.35||Math.abs(slopeV)>1.35)return false;
        double invCell=1.0/cell;
        double phaseU=au*invCell-Math.floor(au*invCell),phaseV=av*invCell-Math.floor(av*invCell);
        int phaseX=(int)Math.round(phaseU*255),phaseY=(int)Math.round(phaseV*255);
        phaseU=phaseX/255.0;phaseV=phaseY/255.0;
        double guB=bu*invCell,gvB=bv*invCell,guC=cu*invCell,gvC=cv*invCell;
        // Store the inverse-map inputs in existing signed-short UV attributes.
        // Check before conversion to avoid integer/short overflow.
        if(Math.max(Math.max(Math.abs(guB),Math.abs(gvB)),Math.max(Math.abs(guC),Math.abs(gvC)))*BASIS_SCALE>32760)return false;
        int bx=(int)Math.round(guB*BASIS_SCALE),by=(int)Math.round(gvB*BASIS_SCALE),cx=(int)Math.round(guC*BASIS_SCALE),cy=(int)Math.round(gvC*BASIS_SCALE);
        double exact=det*invCell*invCell,encoded=((double)bx*cy-(double)by*cx)/(BASIS_SCALE*BASIS_SCALE);
        if(Math.abs(encoded-exact)>Math.abs(exact)*.035||Math.abs(encoded)<1e-7)return false;
        // Bound the covered area. A thin diagonal must not turn into a large
        // screen-filling rectangle. Try a finer grid or the original triangle.
        double u0=Math.floor(Math.min(0,Math.min(guB,guC))+phaseU)-phaseU;
        double u1=Math.ceil(Math.max(0,Math.max(guB,guC))+phaseU)-phaseU;
        double v0=Math.floor(Math.min(0,Math.min(gvB,gvC))+phaseV)-phaseV;
        double v1=Math.ceil(Math.max(0,Math.max(gvB,gvC))+phaseV)-phaseV;
        double area=(u1-u0)*(v1-v0);
        // Tiny original faces still get at most a 2x2 cell proxy, preserving
        // small flame details without allowing pathological area amplification.
        if(!(area>0)||area>Math.max(4.0,MAX_PROXY_RATIO*Math.abs(exact)*.5))return false;
        double minDepth=Math.min(0,Math.min(da,dc)),maxDepth=Math.max(0,Math.max(da,dc));
        double margin=2.0*cell;
        for(int i=0;i<4;i++){
            double gu=i==0||i==3?u0:u1,gv=i<2?v0:v1;
            double du=gu*cell,dv=gv*cell,depth=slopeU*du+slopeV*dv;
            // Reject the entire rectangle if any corner would extrapolate
            // more than two cells beyond the original surface depth bounds.
            if(!Double.isFinite(depth)||depth<minDepth-margin||depth>maxDepth+margin)return false;
            int j=i*5;
            out[j+u]=(float)(au+du);out[j+v]=(float)(av+dv);out[j+axis]=(float)(xyz[a+axis]+depth);
            out[j+3]=(float)gu;out[j+4]=(float)gv;
        }
        data[0]=bx;data[1]=by;data[2]=cx;data[3]=cy;data[4]=phaseX;data[5]=phaseY;
        return true;
    }
}
