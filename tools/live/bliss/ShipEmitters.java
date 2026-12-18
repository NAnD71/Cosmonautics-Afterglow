package dev.afterglowbliss;

import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import java.util.ArrayList;
import java.util.List;
import java.util.WeakHashMap;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

/** Positions are plot-grid integers. Cache neither world coordinates nor a reference
 * to a vessel in a value. Movement, camera and line of sight are evaluated each draw. */
public final class ShipEmitters {
    private ShipEmitters(){}
    private record Entry(BlockPos origin,int radius,long tick,List<BlockPos> sources){}
    private static final WeakHashMap<ClientSubLevel,Entry> cache=new WeakHashMap<>();

    public static List<BlockPos> near(ClientLevel level,ClientSubLevel ship,Vec3 eye,int radius){
        var center=BlockPos.containing(eye);
        long tick=level.getGameTime();
        var entry=cache.get(ship);
        if(entry!=null && entry.radius==radius && tick>=entry.tick && tick-entry.tick<4
                && entry.origin.distManhattan(center)<=1)return entry.sources;
        var box=ship.getPlot().getBoundingBox();
        int r=radius+1;
        int x0=Math.max(box.minX(),center.getX()-r),x1=Math.min(box.maxX(),center.getX()+r);
        int y0=Math.max(box.minY(),center.getY()-r),y1=Math.min(box.maxY(),center.getY()+r);
        int z0=Math.max(box.minZ(),center.getZ()-r),z1=Math.min(box.maxZ(),center.getZ()+r);
        if(x0>x1||y0>y1||z0>z1)return List.of();
        var found=new ArrayList<BlockPos>();
        for(var pos:BlockPos.betweenClosed(x0,y0,z0,x1,y1,z1)){
            var state=level.getBlockState(pos);
            if(!state.isAir() && state.getLightEmission(level,pos)>0)found.add(pos.immutable());
        }
        cache.put(ship,new Entry(center,radius,tick,found));
        return found;
    }
}
