package com.betterwhips.terraria;

import net.minecraft.world.phys.Vec3;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Random;

public final class TerrariaWhipMotion {
    public static final int CONTROL_POINTS = 31;
    public static final double DARK_HARVEST_REACH = 13.5D;
    public static final double POSSESSION_REACH = 15.0D;
    public static final int POSSESSION_LASHES = 4;
    public static final int[] POSSESSION_STARTS = {0, 0, 10, 20};
    public static final int REAPER_DURATION = 27;
    public static final int POSSESSION_DURATION = 50;
    private static final double[][][] REAPER = readReaper();
    private static final Template[] TEMPLATES = readPossession();

    public enum Kind {
        DARK_HARVEST(0), POSSESSION(1);
        private final int networkId;
        Kind(int networkId) { this.networkId = networkId; }
        public int networkId() { return networkId; }
        public static Kind fromNetworkId(int id) {
            for (Kind kind : values()) if (kind.networkId == id) return kind;
            return null;
        }
    }

    private record Template(int mode, double[][][] frames, double[] arcs) {}
    private record Shape(int first, int second, double blend, double angle, double warp,
                         double[] bend, double roll, boolean down, int variant,
                         double centerAngle, double maxRadius, double flip) {}

    public static final class Attack {
        public final Kind kind;
        public final Vec3 aim;
        public final long seed;
        private final Shape[] shapes;
        private Attack(Kind kind, Vec3 aim, long seed, Shape[] shapes) {
            this.kind = kind;
            this.aim = aim;
            this.seed = seed;
            this.shapes = shapes;
        }
        public int count() { return shapes.length; }
        public int variant(int lash) { return shapes[lash].variant; }
        public Vec3[] sample(int lash, double terrariaTick, Vec3 anchor) {
            if (lash < 0 || lash >= shapes.length) return new Vec3[0];
            double local = terrariaTick - (kind == Kind.POSSESSION ? POSSESSION_STARTS[lash] : 0);
            if (local < 0 || local >= (kind == Kind.POSSESSION ? 30 : REAPER_DURATION)) return new Vec3[0];
            Shape shape = shapes[lash];
            double[][] frame = kind == Kind.DARK_HARVEST ? interpolate(REAPER, Math.min(26,local)) : possessionFrame(shape,local);
            Vec3 forward = aim;
            Vec3 up = new Vec3(0, 1, 0).subtract(forward.scale(forward.y));
            if (up.lengthSqr() < 1.0E-8) up = new Vec3(0, 0, 1);
            up = up.normalize();
            Vec3 right = up.cross(forward).normalize();
            up = up.scale(Math.cos(shape.roll)).add(right.scale(Math.sin(shape.roll)));
            double c = Math.cos(shape.centerAngle), s = Math.sin(shape.centerAngle);
            double reach = kind == Kind.DARK_HARVEST ? DARK_HARVEST_REACH : POSSESSION_REACH;
            double radius = Math.max(shape.maxRadius, 1.0E-6);
            Vec3[] points = new Vec3[CONTROL_POINTS];
            for (int j = 0; j < points.length; j++) {
                double x = (frame[j][0]*c + frame[j][1]*s) / radius;
                double y = (frame[j][1]*c - frame[j][0]*s) * shape.flip / radius;
                points[j] = anchor.add(forward.scale(x * reach)).add(up.scale(y * reach));
            }
            points[0] = anchor;
            return points;
        }
    }

    public static Attack begin(Kind kind, Vec3 direction, long seed) {
        Vec3 aim = direction == null || direction.lengthSqr() < 1.0E-6 ? new Vec3(0,0,-1) : direction.normalize();
        Random random = new Random(seed);
        if (kind == Kind.DARK_HARVEST) {
            double[] tip = REAPER[18][30];
            Shape shape = new Shape(0,0,0,0,0,new double[6],0.0,
                    true,0,Math.atan2(tip[1],tip[0]),Math.hypot(tip[0],tip[1]),1);
            return new Attack(kind,aim,seed,new Shape[]{shape});
        }
        int[] variants = {0,1,2};
        for(int i=2;i>0;i--){int j=random.nextInt(i+1);int tmp=variants[i];variants[i]=variants[j];variants[j]=tmp;}
        Shape[] shapes = new Shape[4];
        for(int lash=0;lash<4;lash++) {
            boolean backwards = random.nextInt(3) == 0;
            double strength = 0.6 + 0.4*random.nextDouble();
            List<Integer> pool = new ArrayList<>();
            for(int i=0;i<TEMPLATES.length;i++) if(TEMPLATES[i].mode==(backwards?1:0))pool.add(i);
            int first = pool.get(random.nextInt(pool.size()));
            if(lash==1 && first==shapes[0].first && pool.size()>1){int index=pool.indexOf(first);first=pool.get((index+1+random.nextInt(pool.size()-1))%pool.size());}
            final int base = first;
            List<Integer> near = new ArrayList<>(pool);
            near.remove(Integer.valueOf(first));
            near.sort(Comparator.comparingDouble(i->shapeDistance(TEMPLATES[base],TEMPLATES[i])));
            int second = near.isEmpty()?first:near.get(random.nextInt(Math.min(3,near.size())));
            double[] bends = new double[6];
            for(int k=0;k<6;k++) bends[k] = clamp(random.nextGaussian()*.007,-.017,.017);
            double angle=clamp(random.nextGaussian()*.017+(strength-.8)*.12,-.055,.055);
            double warp=clamp(random.nextGaussian()*.006,-.015,.015);
            double blend=.055+.22*random.nextDouble();
            boolean down=random.nextBoolean();
            double roll=(random.nextDouble()*2-1)*Math.PI*.495;
            int variant = lash == 3 ? random.nextInt(3) : variants[lash];
            Shape temp = new Shape(first, second, blend, angle, warp, bends,roll,down,variant,0,1,1);
            double peak=1.0E-4, center=0, best=20;
            for(int i=0;i<=116;i++) {
                double t=i/4.0;
                if(t>=30)break;
                double[] p=possessionFrame(temp,t)[30];
                double radius=Math.hypot(p[0],p[1]);
                if(radius>peak){peak=radius;center=Math.atan2(p[1],p[0]);best=t;}
            }
            double[] preceding=possessionFrame(temp,Math.max(8,best-6))[30];
            double by=preceding[1]*Math.cos(center)-preceding[0]*Math.sin(center);
            double flip=(by>=0?1:-1)*(down?1:-1);
            shapes[lash] = new Shape(first,second,blend,angle,warp,bends,roll,down,variant,center,peak,flip);
        }
        return new Attack(kind,aim,seed,shapes);
    }

    private static double[][] possessionFrame(Shape shape, double local) {
        Template a=TEMPLATES[shape.first],b=TEMPLATES[shape.second];
        double q=clamp(local/29,0,1);
        double t=clamp((q+shape.warp*Math.sin(Math.PI*q))*29,0,29);
        double[][] left=interpolate(a.frames,t),right=interpolate(b.frames,t);
        double env=Math.pow(Math.sin(Math.PI*q),1.4);
        double sin=Math.sin(shape.angle),cos=Math.cos(shape.angle);
        double[][] out=new double[31][2];
        for(int j=1;j<31;j++) {
            double s=j/30.0;
            double tip=Math.pow(s,1.5),arch=s*Math.sin(Math.PI*s),curve=s*Math.sin(2*Math.PI*s);
            double dx=env*(shape.bend[0]*tip+shape.bend[1]*arch+shape.bend[2]*curve);
            double dy=env*(shape.bend[3]*tip+shape.bend[4]*arch+shape.bend[5]*curve);
            double x=(1-shape.blend)*left[j][0]+shape.blend*right[j][0]+dx;
            double y=(1-shape.blend)*left[j][1]+shape.blend*right[j][1]+dy;
            out[j][0]=x*cos-y*sin;
            out[j][1]=x*sin+y*cos;
        }
        double arc=0;
        for(int j=1;j<31;j++)arc+=Math.hypot(out[j][0]-out[j-1][0],out[j][1]-out[j-1][1]);
        int i=(int)Math.floor(t),j=Math.min(i+1,29);double f=t-i;
        double target=(1-shape.blend)*((1-f)*a.arcs[i]+f*a.arcs[j]) +shape.blend*((1-f)*b.arcs[i]+f*b.arcs[j]);
        double correction=clamp(arc>1.0E-9?target/arc:1,.25,4);
        for(double[] p:out){p[0]*=correction;p[1]*=correction;}
        return out;
    }

    private static double[][] interpolate(double[][][] data, double time) {
        int i=(int)Math.floor(time),j=Math.min(i+1,data.length-1);
        double f=time-i;
        double[][] result=new double[31][2];
        for(int k=0;k<31;k++){
            result[k][0]=data[i][k][0]*(1-f)+data[j][k][0]*f;
            result[k][1]=data[i][k][1]*(1-f)+data[j][k][1]*f;
        }
        return result;
    }
    private static double shapeDistance(Template a,Template b) {
        double d=0;int n=0;
        for(int t=4;t<=27;t+=2)for(int j=4;j<31;j+=3){double dx=a.frames[t][j][0]-b.frames[t][j][0],dy=a.frames[t][j][1]-b.frames[t][j][1];d+=dx*dx+dy*dy;n++;}
        return d/n;
    }
    private static ByteBuffer resource(String name) throws IOException {
        try(InputStream in=TerrariaWhipMotion.class.getResourceAsStream("/assets/better_whips/whip_motion/"+name)) {
            if(in==null)throw new IOException(name);
            return ByteBuffer.wrap(in.readAllBytes()).order(ByteOrder.LITTLE_ENDIAN);
        }
    }
    private static void magic(ByteBuffer buffer,String expected) throws IOException {
        for(int i=0;i<4;i++)if(buffer.get()!=(byte)expected.charAt(i))throw new IOException(expected);
    }
    private static double[][][] readReaper() {
        try {
            ByteBuffer b=resource("dark_harvest.rwp");magic(b,"RWP1");
            if(b.getInt()!=1 || b.getInt()!=27 || b.getInt()!=31)throw new IOException("reaper header");
            double[][][] frames=new double[27][31][2];
            for(int i=0;i<27;i++)for(int j=0;j<31;j++){frames[i][j][0]=b.getFloat();frames[i][j][1]=b.getFloat();}
            return frames;
        }catch(IOException ex){throw new IllegalStateException("Unable to load dark harvest motion",ex);}
    }
    private static Template[] readPossession() {
        try {
            ByteBuffer b=resource("possession_stochastic.pwg").order(ByteOrder.BIG_ENDIAN);magic(b,"PWG1");
            if(b.getInt()!=1 || b.getInt()!=30 || b.getInt()!=31 || b.getInt()!=20)throw new IOException("possession header");
            b.getFloat();
            Template[] result=new Template[20];
            for(int n=0;n<20;n++) {
                b.getInt();b.getInt();int mode=b.getInt();
                double[][][] frames=new double[30][31][2];double[] arcs=new double[30];
                for(int t=0;t<30;t++)for(int j=0;j<31;j++){
                    frames[t][j][0]=b.getFloat();frames[t][j][1]=b.getFloat();
                    if(j>0)arcs[t]+=Math.hypot(frames[t][j][0]-frames[t][j-1][0],frames[t][j][1]-frames[t][j-1][1]);
                }
                result[n]=new Template(mode,frames,arcs);
            }
            return result;
        }catch(IOException ex){throw new IllegalStateException("Unable to load possession motion",ex);}
    }
    private static double clamp(double value,double min,double max){return Math.max(min,Math.min(max,value));}
    private TerrariaWhipMotion() {}
}
