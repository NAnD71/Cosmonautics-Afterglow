package dev.afterglowbliss;

import com.mojang.logging.LogUtils;
import net.irisshaders.iris.uniforms.SystemTimeUniforms;
import org.joml.Matrix4fc;
import org.lwjgl.opengl.GL20C;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.UUID;

/** Render-thread adapter for Sable Ship Lights 1.0.2. No second lighting simulation. */
final class CharacterProbes {
    private static final int[] data=new int[512];
    private static MethodHandle get;
    private static boolean resolved,valid;
    private static int frame=-1;
    private static UUID vessel;
    private static float ox,oy,oz;
    private static final int[] axis={1,-1,24,-24,576,-576};
    private CharacterProbes(){}

    private static Matrix4fc field(int i) throws Throwable {
        return (Matrix4fc)get.invokeExact(i);
    }
    // A high byte records enclosure. Do not let the external, camera-relative
    // fill shine through a closed hull. RGB bytes are the original irradiance.
    private static int enclosure(int id,int[] solid){
        int hits=0;
        for(int step:axis){
            for(int n=1;n<=5;n++){
                int at=id+n*step;
                if((solid[at>>>5]&(1<<(at&31)))!=0){hits++;break;}
            }
        }
        return Math.min(127,hits*31);
    }
    private static boolean load(float x,float y,float z,float[] rot,int[] mask) throws Throwable {
        if(!resolved){
            resolved=true;
            var type=Class.forName("dev.shiplight.ShipLight",false,CharacterProbes.class.getClassLoader());
            if(type.getField("SLOTS").getInt(null)!=53)return false;
            get=MethodHandles.publicLookup().findStatic(type,"get",MethodType.methodType(Matrix4fc.class,int.class));
        }
        if(get==null)return false;
        Matrix4fc m=field(0);
        if(m.m33()<.5f)return false;
        for(int i=0;i<9;i++)if(Math.abs(m.get(i/3,i%3)-rot[i])>.001f)return false;
        // 8^3 cells occupy 4..11 in the ship's 16^3 mask. Match their integer
        // centres against the independently anchored 24^3 NPR shadow mask.
        ox=m.m30()-4.5f;oy=m.m31()-4.5f;oz=m.m32()-4.5f;
        float dx=x-ox-.5f,dy=y-oy-.5f,dz=z-oz-.5f;
        int a=Math.round(dx),b=Math.round(dy),c=Math.round(dz);
        if(Math.abs(dx-a)+Math.abs(dy-b)+Math.abs(dz-c)>.015f ||
           a<5||a>11||b<5||b>11||c<5||c>11)return false;
        int base=a+24*b+576*c;
        for(int row=0;row<32;row++){
            var tile=field(21+row);
            for(int j=0;j<16;j++){
                int i=row*16+j;
                int rgb=(int)tile.get(j/4,j%4);
                int at=base+(i&7)+24*(i>>3&7)+576*(i>>6);
                data[i]=rgb<0?-1:rgb|(enclosure(at,mask)<<24);
            }
        }
        return true;
    }
    static void bind(int program,int loc,UUID ship,float x,float y,float z,float[] rot,int[] mask,float transition){
        if(loc<0||transition<=0)return;
        int now=SystemTimeUniforms.COUNTER.getAsInt();
        if(now!=frame || !ship.equals(vessel)){
            frame=now;
            vessel=ship;
            valid=false;
            try{
                valid=load(x,y,z,rot,mask);
            }catch(ClassNotFoundException|NoSuchFieldException absent){
                // Lighting and shadows must still work without the optional mod.
            }catch(Throwable ex){
                if(ex instanceof Error e && !(e instanceof LinkageError))throw e;
                get=null;
                LogUtils.getLogger().warn("AFNPR unavailable cabin probes, using native fill",ex);
            }
        }
        if(!valid)return;
        int slot=GL20C.glGetUniformLocation(program,"agProbeRGB[0]");
        if(slot<0)return;
        GL20C.glUniform4iv(slot,data);
        GL20C.glUniform4f(loc,ox,oy,oz,transition);
    }

    static final String GLSL="""
        uniform ivec4 agProbeRGB[128];
        uniform vec4 agProbeOrigin;
        vec4 agCabin(vec3 normal) {
            if(agProbeOrigin.w<=0.0)return vec4(0.0);
            vec3 s=agProbeOrigin.xyz+agToPlot*(ViewToPlayer*(viewPos+normal*0.10));
            vec3 b=min(s+1.0,8.0-s);
            float w=agProbeOrigin.w*smoothstep(0.0,1.25,min(b.x,min(b.y,b.z)));
            if(w<=0.0)return vec4(0.0);
            s=clamp(s,vec3(0.0),vec3(6.9999));
            ivec3 cell=ivec3(floor(s));
            vec3 f=fract(s);
            vec4 total=vec4(0.0);
            float support=0.0;
            for(int k=0;k<8;k++){
                ivec3 d=ivec3(k&1,(k>>1)&1,k>>2);
                ivec3 p=cell+d;
                int i=p.x+8*p.y+64*p.z;
                int code=agProbeRGB[i>>2][i&3];
                if(code<0)continue;
                vec3 v=mix(1.0-f,f,vec3(d));
                float t=v.x*v.y*v.z;
                vec3 rgb=vec3(code&255,(code>>8)&255,(code>>16)&255)/255.0;
                total+=vec4(rgb*rgb,float(code>>24)/127.0)*t;
                support+=t;
            }
            return total*(w/max(support,0.25));
        }
        vec3 agTransfer(vec3 light,vec4 probe,float shadow,float ao) {
            if(probe.a<=0.0 && dot(probe.rgb,probe.rgb)==0.0)return light;
            // Split the virtual sky from the stellar key. Combine the probe in
            // linear energy before NPR grades pigments, cloth, outlines and eyes.
            vec3 retained=light*(1.0-0.36*probe.a*(1.0-shadow));
            return sqrt(retained*retained+probe.rgb*(ao*mix(1.0,0.32,shadow)));
        }
        """;
}
