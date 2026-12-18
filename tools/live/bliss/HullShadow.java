package dev.afterglowbliss;

import com.copycatsplus.copycats.foundation.copycat.ICopycatBlockEntity;
import com.mojang.logging.LogUtils;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3f;
import org.joml.Quaternionf;
import org.lwjgl.opengl.GL11C;
import org.lwjgl.opengl.GL20C;

/** Supplement the pack shadow map at its near-contact rejection distance.
 * Rays start at each character fragment. No per-character guess about the roof height. */
public final class HullShadow {
    private HullShadow(){}
    private static final int SIDE=24;
    private static final int[] mask=new int[SIDE*SIDE*SIDE/32];
    private static final float[] matrix=new float[9];
    private static BlockPos origin;
    private static long stamp;
    private static java.util.UUID previous;
    private static boolean checked;
    private static final String SOURCE="""
        uniform vec4 agHullOrigin;
        uniform mat3 agToPlot;
        uniform ivec4 agHullBits[108];
        uniform vec4 agSkyFill;
        float agHullLight() {
            if (agHullOrigin.w < 0.5) return 1.0;
            vec3 ray = agToPlot * (ViewToPlayer * LightDirView);
            vec3 p = agHullOrigin.xyz + agToPlot * (ViewToPlayer * viewPos) + 0.007 * ray;
            ivec3 cell = ivec3(floor(p));
            if (any(lessThan(cell,ivec3(0))) || any(greaterThanEqual(cell,ivec3(24)))) return 1.0;
            vec3 advance = 1.0 / max(abs(ray),vec3(0.0000001));
            ivec3 stepDir = ivec3(sign(ray));
            vec3 times = mix(fract(p),1.0-fract(p),greaterThan(ray,vec3(0.0))) * advance;
            for(int i=0; i<72; ++i) {
                if(times.x < min(times.y,times.z)){cell.x+=stepDir.x;times.x+=advance.x;}
                else if(times.y < times.z){cell.y+=stepDir.y;times.y+=advance.y;}
                else {cell.z+=stepDir.z;times.z+=advance.z;}
                if (any(lessThan(cell,ivec3(0))) || any(greaterThanEqual(cell,ivec3(24)))) break;
                int id = cell.x+24*(cell.y+24*cell.z);
                int bits = agHullBits[id >> 7][(id >> 5) & 3];
                if (((bits >> (id & 31)) & 1) != 0) return 0.0;
            }
            return 1.0;
        }
        vec3 agIndirect(vec3 base) {
            // Retain the local block-light component. Open surfaces receive a cool sky tint.
            return mix(base,base*agSkyFill.rgb,agSkyFill.a);
        }
        """;

    public static String extend(String s){
        String marker="float sceneShadowRaw(float selfReach) {";
        String gate="mapX = mix(mapX, 1.0, eyeSceneLit);";
        if(!BlissBridge.ENABLED || !s.contains(marker) || !s.contains(gate) ||
                !s.contains("uniform vec3 LightDirView;") || !s.contains("uniform vec4 SceneShadow2;"))return s;
        LogUtils.getLogger().info("AFHULL installing ship-local NPR shadow receiver");
        String local="vec3 localGain = localLightSplit(lightCol, amb, litMask, shadeLit, shadow, skyX, mapX, envAO);";
        String minimal="vec3 colorM = lightM * albedoM * Globals0.x;";
        String added="float ysmFillEdge =";
        boolean probes=s.contains(local)&&s.contains(minimal)&&s.contains(added)
                &&s.contains("vec3 cF = LocalTint[nM - 1].rgb;")
                &&s.contains("vec3 ysmFill = localLights(");
        if(probes)s=s.replace(local,local+"""

                vec4 agBounce=agCabin(N);
                lightCol=agTransfer(lightCol,agBounce,shadow,envAO);
                """)
            .replace(added,"""
                if(localCount()==1 && LocalPos[0].w<0.0)ysmFill*=1.0-0.42*agBounce.a;
                // Leave direct-light direction and the NPR material response intact.
                // Compress only the local highlight that competes with bounced light.
                if(localCount()>0 && LocalPos[0].w>=0.0)
                    ysmFill/=1.0+agBounce.a*max(max3(ysmFill)-0.18,0.0)*1.2;
                """+added)
            .replace(minimal,"""
                vec4 agBounceM=agCabin(Nm);
                lightM=agTransfer(lightM,agBounceM,shadowM,1.0);
                """+minimal)
            .replace("vec3 cF = LocalTint[nM - 1].rgb;","vec3 cF = LocalTint[nM - 1].rgb*(1.0-0.42*agBounceM.a);")
            .replace("vec3 ysmGrade = ysmTint *","""
                // Retain material grade, but let the receiver pick up some of
                // the colour of a nearby lit surface even in the shade.
                float agDye=smoothstep(0.001,0.045,max3(agBounce.rgb))*(1.0-shadow);
                ysmKeep=mix(ysmKeep,max(ysmKeep,mix(0.76,0.48,ysmSkin)),agDye);
                vec3 ysmGrade = ysmTint *""");
        return s.replace(marker,SOURCE+(probes?CharacterProbes.GLSL:"")+"\n"+marker)
            .replace(gate,gate+"\n    if (SceneShadow.x>0.0) mapX=min(mapX,agHullLight());")
            .replace("vec3 amb = lightMapColor.rgb * Globals0.y;","vec3 amb = agIndirect(lightMapColor.rgb * Globals0.y);")
            .replace("vec3 ambM = lightMapColor.rgb * Globals0.y;","vec3 ambM = agIndirect(lightMapColor.rgb * Globals0.y);");
    }
    public static void bind(int program){
        if(!BlissBridge.ENABLED || GL11C.glGetInteger(GL20C.GL_CURRENT_PROGRAM)!=program)return;
        int base=GL20C.glGetUniformLocation(program,"agHullOrigin");
        if(base<0)return;
        GL20C.glUniform4f(base,0,0,0,0);
        int probes=GL20C.glGetUniformLocation(program,"agProbeOrigin");
        if(probes>=0)GL20C.glUniform4f(probes,0,0,0,0);
        var mc=Minecraft.getInstance();
        var level=mc.level;
        int fill=GL20C.glGetUniformLocation(program,"agSkyFill");
        GL20C.glUniform4f(fill,1,1,1,0);
        if(mc.player==null || level==null || !BlissBridge.active())return;
        var s=OrbitalLight.sun();
        if(s.w>0){
            var c=OrbitalLight.tint();
            float b=OrbitalLight.bounce().w;
            GL20C.glUniform4f(fill,.46f+c.x*b,.55f+c.y*b,.69f+c.z*b,s.w);
        }
        var levels=SubLevelContainer.getContainer(level);
        if(levels==null)return;
        var cam=mc.gameRenderer.getMainCamera().getPosition();
        var eye=mc.player.getEyePosition();
        for(var sub:levels.getAllSubLevels()){
            if(!(sub instanceof ClientSubLevel ship) || ship.isRemoved())continue;
            var bb=ship.boundingBox().toMojang().inflate(3);
            if(!bb.contains(eye) && !bb.contains(cam))continue;
            var pose=ship.renderPose();
            var local=pose.transformPositionInverse(bb.contains(eye)?eye:cam);
            var center=BlockPos.containing(local);
            long tick=level.getGameTime();
            if(previous==null || !previous.equals(ship.getUniqueId()) || tick<stamp || tick-stamp>=2 ||
                    center.distManhattan(origin.offset(12,12,12))>2){
                java.util.Arrays.fill(mask,0);
                origin=center.offset(-12,-12,-12);
                var bounds=ship.getPlot().getBoundingBox();
                int x0=Math.max(origin.getX(),bounds.minX()),x1=Math.min(origin.getX()+23,bounds.maxX());
                int y0=Math.max(origin.getY(),bounds.minY()),y1=Math.min(origin.getY()+23,bounds.maxY());
                int z0=Math.max(origin.getZ(),bounds.minZ()),z1=Math.min(origin.getZ()+23,bounds.maxZ());
                if(x0>x1 || y0>y1 || z0>z1){previous=null;continue;}
                for(var p:BlockPos.betweenClosed(x0,y0,z0,x1,y1,z1)){
                    var block=level.getBlockState(p);
                    if(block.isAir())continue;
                    if(block.hasBlockEntity() && level.getBlockEntity(p) instanceof ICopycatBlockEntity plate)
                        block=plate.getMaterial();
                    if(!block.canOcclude() || !block.isSolidRender(level,p))continue;
                    int id=p.getX()-origin.getX()+24*(p.getY()-origin.getY()+24*(p.getZ()-origin.getZ()));
                    mask[id>>>5]|=1<<(id&31);
                }
                previous=ship.getUniqueId();
                stamp=tick;
            }
            // Subtract the integer plot position before narrowing to floats.
            var start=pose.transformPositionInverse(cam).subtract(Vec3.atLowerCornerOf(origin));
            var inv=new Quaternionf(pose.orientation()).conjugate();
            new Matrix3f().rotation(inv).get(matrix);
            GL20C.glUniformMatrix3fv(GL20C.glGetUniformLocation(program,"agToPlot"),false,matrix);
            GL20C.glUniform4iv(GL20C.glGetUniformLocation(program,"agHullBits[0]"),mask);
            GL20C.glUniform4f(base,(float)start.x,(float)start.y,(float)start.z,1);
            CharacterProbes.bind(program,probes,ship.getUniqueId(),(float)start.x,(float)start.y,(float)start.z,
                                 matrix,mask,s.w);
            if(!checked && Boolean.getBoolean("afterglow.live")){
                var v=new float[4];
                GL20C.glGetUniformfv(program,base,v);
                LogUtils.getLogger().info("AFHULL linked program={} origin={} casters={}",program,
                    java.util.Arrays.toString(v),java.util.Arrays.stream(mask).map(Integer::bitCount).sum());
                checked=true;
            }
            break;
        }
    }
}
