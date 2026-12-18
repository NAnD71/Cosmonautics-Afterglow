package dev.shiplight;

import com.mojang.logging.LogUtils;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import net.irisshaders.iris.uniforms.SystemTimeUniforms;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.common.Mod;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.joml.Quaternionf;
import java.nio.charset.StandardCharsets;
import java.util.*;

@Mod("sable_shiplight")
public final class ShipLight {
    private static final String SUPPORTED="53f8a5b4ef985001c17b3fa014b30eb4bd770e72b489bf521ad04904d28547b5";
    public static final int SLOTS=21+32;
    private static final Matrix4f[] fields=new Matrix4f[SLOTS];
    private static final CabinBounce bounce=new CabinBounce();
    private static final Matrix4f OFF=new Matrix4f().zero();
    private static int frame=-1;
    private static long lastTick;
    private static UUID lastShip;
    private static BlockPos center;
    private static boolean active;
    private static int lastCount=-1;
    static { Arrays.setAll(fields,i->new Matrix4f().zero()); }

    public static String install(String s){
        try(var in=ShipLight.class.getResourceAsStream("/shiplight.glsl")){
            if(in==null)return s;
            var sha=java.security.MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8));
            if(!SUPPORTED.equals(HexFormat.of().formatHex(sha)))return s;
            String marker="blockLighting *= XLIGHT_I;";
            if(!s.contains(marker))return s;
            String program=new String(in.readAllBytes(),StandardCharsets.UTF_8);
            LogUtils.getLogger().info("SHIPLIGHT Unbound cabin lighting installed");
            return program+"\n"+s.replace(marker,
               "blockLighting += shipLightDiffuse(playerPos, worldGeoNormal);\n    "+marker);
        }catch(Exception e){
            LogUtils.getLogger().warn("SHIPLIGHT retaining original shader",e);
            return s;
        }
    }

    public static Matrix4fc get(int slot){
        int index=SystemTimeUniforms.COUNTER.getAsInt();
        if(index!=frame){
            frame=index;
            active=false;
            var mc=Minecraft.getInstance();
            if(mc.level!=null && mc.player!=null)sample(mc);
        }
        return active?fields[slot]:OFF;
    }

    private static void sample(Minecraft mc){
        var level=mc.level;
        var levels=SubLevelContainer.getContainer(level);
        if(levels==null)return;
        var cam=mc.gameRenderer.getMainCamera().getPosition();
        var eye=mc.player.getEyePosition();
        ClientSubLevel selected=null;
        double best=32*32;
        for(var sub:levels.getAllSubLevels()){
            if(!(sub instanceof ClientSubLevel ship) || ship.isRemoved())continue;
            var box=ship.boundingBox().toMojang();
            double d=Math.min(box.distanceToSqr(cam),box.distanceToSqr(eye));
            if(d>=best || box.distanceToSqr(cam)>64*64)continue;
            best=d;
            selected=ship;
        }
        if(selected==null)return;
        var pose=selected.renderPose();
        var eyeLocal=pose.transformPositionInverse(eye);
        var camLocal=pose.transformPositionInverse(cam);
        var b=selected.getPlot().getBoundingBox();
        if(b.minX()>b.maxX() || b.minY()>b.maxY() || b.minZ()>b.maxZ())return;
        var focus=selected.boundingBox().toMojang().inflate(2).contains(eye)?eyeLocal:camLocal;
        var anchor=BlockPos.containing(Math.clamp(focus.x,b.minX(),b.maxX()),Math.clamp(focus.y,b.minY(),b.maxY()),
                                       Math.clamp(focus.z,b.minZ(),b.maxZ()));
        long tick=level.getGameTime();
        if(!selected.getUniqueId().equals(lastShip) || center==null || center.distManhattan(anchor)>1
                || tick<lastTick || tick-lastTick>=2){
            center=anchor;
            scan(level,selected);
            bounce.update(fields,new Quaternionf(pose.orientation()).conjugate());
            lastShip=selected.getUniqueId();
            lastTick=tick;
        }
        // A dark ship still casts shadows on its interior. Empty lamp slots stay zero.
        // Camera delta before float conversion keeps precision even on distant Sable plots.
        var offset=camLocal.subtract(Vec3.atLowerCornerOf(center.offset(-8,-8,-8)));
        fields[0].translationRotate((float)offset.x,(float)offset.y,(float)offset.z,
                                     new Quaternionf(pose.orientation()).conjugate());
        active=true;
    }

    private record Emitter(int x,int y,int z,int level,String type,double score){}
    private static void scan(ClientLevel level,ClientSubLevel ship){
        for(int i=1;i<fields.length;i++)fields[i].zero();
        bounce.reset();
        var b=ship.getPlot().getBoundingBox();
        var base=center.offset(-8,-8,-8);
        int x=base.getX(),y=base.getY(),z=base.getZ();
        var sources=new ArrayList<Emitter>();
        for(var p:BlockPos.betweenClosed(Math.max(x,b.minX()),Math.max(y,b.minY()),Math.max(z,b.minZ()),
                                        Math.min(x+15,b.maxX()),Math.min(y+15,b.maxY()),Math.min(z+15,b.maxZ()))){
            var state=level.getBlockState(p);
            if(state.isAir())continue;
            int i=p.getX()-x,j=p.getY()-y,k=p.getZ()-z;
            int lum=state.getLightEmission(level,p);
            if(lum>0)sources.add(new Emitter(i,j,k,lum,BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath(),
                                        (double)lum/(5+p.distSqr(center))));
            if(!state.isSolidRender(level,p))continue;
            bounce.block(i,j,k,state.getMapColor(level,p).col);
            var slice=fields[k+5];
            int col=j>>2,row=j&3;
            slice.set(col,row,(int)slice.get(col,row) | (1<<i));
        }
        sources.sort(Comparator.comparingDouble(Emitter::score).reversed());
        int count=Math.min(8,sources.size());
        for(int i=0;i<count;i++){
            var e=sources.get(i);
            float r=1,g=.54f,bv=.23f;
            if(e.type.contains("sea_lantern") || e.type.contains("soul_")){r=.34f;g=.83f;bv=1;}
            else if(e.type.contains("end_rod") || e.type.contains("froglight")){r=.89f;g=.95f;bv=1;}
            else if(e.type.contains("redstone_lamp")){r=1;g=.55f;bv=.21f;}
            else if(e.type.contains("redstone_torch")){r=1;g=.09f;bv=.04f;}
            fields[1+i/4].setColumn(i%4,new org.joml.Vector4f(e.x+.5f,e.y+.5f,e.z+.5f,e.level/15f));
            fields[3+i/4].setColumn(i%4,new org.joml.Vector4f(r,g,bv,1));
        }
        if(lastCount!=count && Boolean.getBoolean("afterglow.live"))
            LogUtils.getLogger().info("SHIPLIGHT emitters={} tick={} nearest={}",count,level.getGameTime(),count>0?sources.getFirst().type:"none");
        lastCount=count;
    }
}
