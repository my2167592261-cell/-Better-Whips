package com.betterwhips.client;

import com.betterwhips.physics.WhipBlockCollision;
import com.betterwhips.relay.RelayPlunge.Mark;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import java.util.HashMap;

final class RelaySurface {
    private record Key(Vec3 hit,Mark mark){}
    private static final HashMap<Key,Boolean> results=new HashMap<>();
    private static long tick;
    private static int world;
    static boolean fits(Vec3 hit,Mark mark){
        Level level=Minecraft.getInstance().level;
        if(level==null)return false;
        if(world!=System.identityHashCode(level)||tick!=level.getGameTime()||results.size()>64){
            world=System.identityHashCode(level);
            tick=level.getGameTime();
            results.clear();
        }
        return results.computeIfAbsent(new Key(hit,mark),k->{
            var cache=new WhipBlockCollision.TickCache();
            var pos=new BlockPos.MutableBlockPos();
            return fits(hit,mark,(x,y,z)->cache.collisionBoxes(level,pos.set(x,y,z)));
        });
    }
    static boolean fits(Vec3 hit,Mark mark,RelayBlocks.Shapes field){
        Vec3 n=mark.normal();
        int rows=(int)Math.ceil(mark.length()*5),cols=2*(int)Math.ceil(mark.halfWidth()*5);
        for(int i=0;i<=rows;i++){
            Vec3 center=hit.subtract(mark.forward().scale(.025+(mark.length()-.05)*i/rows));
            for(int j=0;j<=cols;j++){
                Vec3 point=center.add(mark.right().scale((mark.halfWidth()-.025)*(2.*j/cols-1)));
                if(!solid(field,point.subtract(n.scale(.012)))||solid(field,point.add(n.scale(.012))))return false;
            }
        }
        return true;
    }
    private static boolean solid(RelayBlocks.Shapes field,Vec3 p){
        int x=(int)Math.floor(p.x),y=(int)Math.floor(p.y),z=(int)Math.floor(p.z);
        for(int i=y;i>=y-1;i--)
            for(var box:field.at(x,i,z))if(box.contains(p))return true;
        return false;
    }
}
