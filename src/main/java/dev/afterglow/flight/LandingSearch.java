package dev.afterglow.flight;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;

/** Nearest-first search. Only read loaded chunks and bound work per pilot tick. */
final class LandingSearch {
    record Site(int x,int z,int top) {}
    record Footprint(int left,int right,int front,int back) {}
    private record Offset(int x,int z) {
        int squared(){return x*x+z*z;}
    }
    private static final int INVALID=Integer.MIN_VALUE;
    private static final int RADIUS=48;
    private static final ArrayList<Offset> ORDER=new ArrayList<>();
    static {
        for(int x=-RADIUS;x<=RADIUS;x++)for(int z=-RADIUS;z<=RADIUS;z++){
            var offset=new Offset(x,z);
            if(offset.squared()<=RADIUS*RADIUS)ORDER.add(offset);
        }
        ORDER.sort(Comparator.comparingInt(Offset::squared));
    }
    private final HashMap<Long,Integer> samples=new HashMap<>();
    private int cursor,retry;

    private static int surface(ServerLevel world,int x,int z) {
        if(!world.getWorldBorder().isWithinBounds(x+.5,z+.5) || !world.hasChunk(x>>4,z>>4))return INVALID;
        int y=world.getHeight(Heightmap.Types.MOTION_BLOCKING,x,z);
        if(y<=world.getMinBuildHeight())return INVALID;
        var at=new BlockPos(x,y-1,z);
        var state=world.getBlockState(at);
        if(!state.getFluidState().isEmpty() || state.is(BlockTags.LEAVES) || state.is(BlockTags.LOGS)
                || state.is(Blocks.MAGMA_BLOCK) || state.is(Blocks.CACTUS) || state.is(Blocks.POWDER_SNOW)
                || !state.isFaceSturdy(world,at,Direction.UP))return INVALID;
        return y;
    }

    private int inspect(ServerLevel world,Footprint area,int x,int z,boolean cache) {
        int top=INVALID;
        for(int i=x+area.left;i<=x+area.right;i++)for(int j=z+area.front;j<=z+area.back;j++) {
            long key=((long)i<<32) ^ (j&0xffffffffL);
            Integer saved=cache?samples.get(key):null;
            int y=saved==null?surface(world,i,j):saved;
            if(cache && saved==null)samples.put(key,y);
            if(y==INVALID || top!=INVALID && top!=y)return INVALID;
            top=y;
        }
        return top;
    }
    boolean valid(ServerLevel world,Footprint area,Site site) {
        return inspect(world,area,site.x,site.z,false)==site.top;
    }
    Site next(ServerLevel world,Footprint area,BeaconAssist mark,int tick) {
        if(tick<retry)return null;
        int budget=Math.min(160,24000/Math.max(1,(area.right-area.left+1)*(area.back-area.front+1)));
        while(cursor<ORDER.size() && budget-->0) {
            var offset=ORDER.get(cursor++);
            int x=mark.x()+offset.x,z=mark.z()+offset.z;
            int y=inspect(world,area,x,z,true);
            if(y==INVALID)continue;
            var site=new Site(x,z,y);
            if(valid(world,area,site)){
                samples.clear();
                cursor=0;
                return site;
            }
        }
        if(cursor==ORDER.size()){
            retry=tick+40;
            cursor=0;
            samples.clear();
        }
        return null;
    }
}
