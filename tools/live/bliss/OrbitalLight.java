package dev.afterglowbliss;

import com.mojang.logging.LogUtils;
import dev.devce.rocketnautics.client.DeepSpaceHandler;
import dev.devce.rocketnautics.content.RocketDimensions;
import dev.devce.rocketnautics.shaded.hipparchus.geometry.euclidean.threed.Vector3D;
import net.irisshaders.iris.Iris;
import net.irisshaders.iris.uniforms.SystemTimeUniforms;
import net.minecraft.client.Minecraft;
import org.joml.Vector4f;

import dev.devce.rocketnautics.api.orbit.DeepSpaceHelper;
import dev.devce.rocketnautics.shaded.orekit.time.AbsoluteDate;
import dev.devce.rocketnautics.shaded.orekit.frames.Frame;
import net.minecraft.world.level.Level;
import net.irisshaders.iris.uniforms.CelestialUniforms;
import org.joml.Vector3d;
import org.joml.Quaterniond;

/** All vectors are in the current Minecraft world basis. The shadow pass, material
 * entries and NPR must sample the same clock, transfer weight and direction. */
public final class OrbitalLight {
    private OrbitalLight(){}
    private static final Vector4f ZERO=new Vector4f(0,0,0,0);
    private static Vector4f sun=ZERO, bounce=ZERO, key=ZERO, tint=ZERO;
    private static int frame=-1;
    private static boolean warned;
    private static Object lastDimension;
    private static double smooth(double t){
        double u=Math.clamp(t,0.,1.);
        return u*u*(3-2*u);
    }
    private static Vector3d local(Vector3D d,Quaterniond rotation){
        return rotation.transform(new Vector3d(d.getX(),d.getY(),d.getZ())).normalize();
    }
    private static Vector4f vec(Vector3d d,double w){
        return new Vector4f((float)d.x,(float)d.y,(float)d.z,(float)w);
    }
    private static Vector3d slerp(Vector3d start,Vector3d end,double t){
        if(t>=1)return end;
        double cosine=Math.clamp(start.dot(end),-1.0,1.0);
        if(cosine>.99999)return start.lerp(end,t).normalize();
        var ortho=new Vector3d(end).fma(-cosine,start);
        if(ortho.lengthSquared()<1e-10)ortho.set(Math.abs(start.y)>.97?1:0,Math.abs(start.y)>.97?0:1,0).cross(start);
        double angle=Math.acos(cosine)*t;
        return start.mul(Math.cos(angle)).fma(Math.sin(angle),ortho.normalize()).normalize();
    }
    // Area of the limb covering the stellar disc, in the angular tangent plane.
    private static double transmitted(double r,double R,double d){
        if(d>=r+R)return 1;
        if(d<=Math.abs(r-R))return R>=r?0:1-R*R/(r*r);
        double x=(d*d+r*r-R*R)/(2*d);
        double a=r*r*Math.acos(Math.clamp(x/r,-1.,1.))+R*R*Math.acos(Math.clamp((d-x)/R,-1.,1.));
        return Math.clamp(1-(a-d*Math.sqrt(Math.max(0,r*r-x*x)))/(Math.PI*r*r),0.,1.);
    }
    public static Vector4f sun(){
        var mc=Minecraft.getInstance();
        var level=mc.level;
        if(!BlissBridge.ENABLED || level==null || !BlissBridge.UNBOUND.equals(Iris.getCurrentPackName())
                || !BlissBridge.supported(BlissBridge.UNBOUND))return ZERO;
        boolean space=level.dimension()==RocketDimensions.DEEP_SPACE;
        boolean surface=BlissBridge.surface(level.dimension().location());
        if(!space && !surface)return ZERO;
        int current=SystemTimeUniforms.COUNTER.getAsInt();
        if(current==frame && lastDimension==level.dimension())return sun;
        frame=current;lastDimension=level.dimension();
        sun=bounce=key=tint=ZERO;
        var eye=mc.gameRenderer.getMainCamera().getPosition();
        if(surface && eye.y<=1200 || space && !DeepSpaceHandler.hasReceivedPosition())return ZERO;
        try{
            var universe=DeepSpaceHandler.getUniverse();
            if(universe==null)return ZERO;
            float partial=mc.getTimer().getGameTimeDeltaPartialTick(false);
            AbsoluteDate date;
            Vector3D point;
            Frame basis;
            Quaterniond rotation=new Quaterniond();
            double mix=1,turn=1;
            if(surface){
                var body=universe.getPlanetByDimension(level.dimension());
                if(body==null)return ZERO;
                date=DeepSpaceHandler.getPredictedUniverseDate(partial);
                if(date==null)date=DeepSpaceHelper.EPOCH.shiftedBy((level.getDayTime()+partial)*.05);
                var coords=DeepSpaceHelper.localPositionToGlobalPositionAndRotation(
                    new Vector3d(eye.x,eye.y,eye.z),null,level,body,date);
                point=coords.first().getPosition();basis=body.orekitFrame();
                rotation.set(DeepSpaceHelper.adapt(coords.second())).conjugate().normalize();
                turn=smooth((eye.y-1200)/9200);
                mix=smooth((eye.y-1200)/15400);
            }else{
                var orbit=DeepSpaceHandler.getReceivedPosition();
                date=DeepSpaceHandler.getRenderDate(partial);
                point=orbit.getPosition(date);basis=orbit.getFrame();
            }
            double largest=0,starSize=0;
            Vector3D nearest=null,dir=null;
            String name="";
            double starDistance=Double.POSITIVE_INFINITY;
            for(var b:universe.getPlanets()){
                if(b.radius()<=0)continue;
                var delta=basis.getStaticTransformTo(b.orekitFrame(),date).transformPosition(point).negate();
                double distance=delta.getNorm(),size=b.radius()/distance;
                if(!(size>0 && size<1))continue;
                if(b.extras().star()){
                    if(size>starSize){starSize=size;dir=delta.normalize();starDistance=distance;}
                }else if(size>largest){largest=size;nearest=delta.normalize();name=b.frame().getName();}
            }
            if(dir==null)return ZERO;
            double visibility=1;
            for(var b:universe.getPlanets()){
                if(b.extras().star() || b.radius()<=0)continue;
                var delta=basis.getStaticTransformTo(b.orekitFrame(),date).transformPosition(point).negate();
                double distance=delta.getNorm();
                if(distance<=b.radius() || distance>=starDistance)continue;
                visibility=Math.min(visibility,transmitted(Math.asin(starSize),Math.asin(b.radius()/distance),Vector3D.angle(dir,delta)));
            }
            var aim=local(dir,rotation);
            if(turn<1){
                var pipeline=Iris.getPipelineManager().getPipelineNullable();
                if(pipeline==null)return ZERO;
                double tilt=Math.toRadians(pipeline.getSunPathRotation());
                double phase=(CelestialUniforms.getSunAngle()-.25)*2*Math.PI;
                var start=new Vector3d(-Math.sin(phase),Math.cos(phase)*Math.cos(tilt),-Math.cos(phase)*Math.sin(tilt));
                if(!CelestialUniforms.isDay())start.negate();
                aim=slerp(start,aim,turn);
            }
            // Reflected radiance follows projected solid angle and the Lambert phase function.
            if(nearest!=null){
                double phase=Math.acos(Math.clamp(-dir.dotProduct(nearest),-1.,1.));
                double lit=(Math.sin(phase)+(Math.PI-phase)*Math.cos(phase))/Math.PI;
                bounce=vec(local(nearest,rotation),Math.sqrt(Math.max(0,largest*largest*lit)));
            }
            // Per-body colour of reflected light, independent of the pack's horizon and weather.
            tint=switch(name){
                case "verdigris" -> new Vector4f(.21f,.44f,.43f,.14f);
                case "cinnabar" -> new Vector4f(.47f,.23f,.15f,.12f);
                case "overworld" -> new Vector4f(.20f,.34f,.50f,.14f);
                default -> new Vector4f(.31f,.33f,.38f,.13f);
            };
            // Warm daylight to a nearly neutral stellar key. No global exposure override.
            float v=(float)visibility;
            key=new Vector4f(1.04f*v,(.94f+.075f*(float)mix)*v,(.83f+.15f*(float)mix)*v,v);
            if(aim.isFinite())sun=vec(aim,mix);
        }catch(RuntimeException ex){
            if(!warned)LogUtils.getLogger().warn("AFSOLAR unavailable, retaining pack light",ex);
            warned=true;
        }
        return sun;
    }
    public static Vector4f bounce(){return sun().w>0?bounce:ZERO;}
    public static Vector4f tint(){return sun().w>0?tint:ZERO;}
    public static Vector4f key(){return sun().w>0?key:ZERO;}
    public static String patch(String path,String text){
        if(path.endsWith("/lib/util/commonFunctions.glsl")){
            return "uniform vec4 afterglowSun, afterglowBounce, afterglowKey, afterglowTint;\n"+text;
        }
        if(path.endsWith("/lib/lighting/mainLighting.glsl")){
            String base="vec3 sceneLighting = lightColorM * shadowLightMult + ambientColorM * ambientMult;";
            return text.replace(base,base+"""

                if (afterglowSun.w > 0.0) {
                    float planetN = dot(normalM, mat3(gbufferModelView) * afterglowBounce.xyz);
                    float reflected = afterglowBounce.w * (0.16 + 0.84 * max(planetN,0.0));
                    vec3 indirect = afterglowTint.w * vec3(0.80,1.0,1.32) + reflected * afterglowTint.rgb;
                    vec3 direct = afterglowKey.rgb * shadowLightMult;
                    #ifdef SABLE_WINDOW_LIGHT
                        shipWindowLight(playerPos, worldGeoNormal, afterglowSun.xyz, afterglowBounce.xyz,
                            reflected * afterglowTint.rgb, direct, indirect);
                    #endif
                    float f = afterglowSun.w;
                    // The pack squares sceneLighting before adding block and emissive light.
                    vec3 orbitLight = sqrt(indirect*indirect + direct*direct);
                    sceneLighting = sqrt(mix(sceneLighting*sceneLighting, orbitLight*orbitLight, f));
                    directionShade = mix(directionShade,1.0,f);
                }
                """);
        }
        if(path.contains("/program/") && path.endsWith(".glsl") && text.contains("/lib/common.glsl")){
            return text.replace("float SdotU = dot(sunVec, upVec);","float SdotU = mix(dot(sunVec,upVec),0.8,afterglowSun.w);")
                    .replace("vec3 lightVec = sunVec * ((timeAngle","vec3 lightVec = afterglowSun.w>0.0 ? mat3(gbufferModelView)*afterglowSun.xyz : sunVec * ((timeAngle");
        }
        return text;
    }
}
