package dev.shiplight;

import com.mojang.logging.LogUtils;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.joml.Vector4f;
import java.lang.reflect.Method;
import java.util.Arrays;

/** Single diffuse reflection from illuminated block faces, evaluated in ship space.
 * Fixed gather paths avoid random speckle. Only the first hit can return light. */
final class CabinBounce {
    private static final int RAYS=64;
    private static final int[][] PATHS=new int[RAYS][];
    private static final int[] DX={1,-1,0,0,0,0},DY={0,0,1,-1,0,0},DZ={0,0,0,0,1,-1};
    // Paths begin at cell centres 4..11. Offsets up to 4 cells cannot wrap
    // across an edge of the 16^3 solid mask. Pack face normal in the low bits.
    static {
        for(int i=0;i<RAYS;i++){
            double y=(i+0.5)*2/RAYS-1, h=Math.sqrt(1-y*y);
            double x=h*Math.cos(i*2.39996323+0.31),z=h*Math.sin(i*2.39996323+0.31);
            double sx=1/Math.abs(x),sy=1/Math.abs(y),sz=1/Math.abs(z);
            double a=sx*.5,b=sy*.5,c=sz*.5;
            int[] path=new int[12];
            int n=0,off=0;
            while(Math.min(a,Math.min(b,c))<4.49){
                int f;
                if(a<b&&a<c){a+=sx;f=x>0?1:0;}
                else if(b<c){b+=sy;f=y>0?3:2;}
                else {c+=sz;f=z>0?5:4;}
                off-=DX[f]+16*DY[f]+256*DZ[f];
                path[n++]=(off<<3)|f;
            }
            PATHS[i]=Arrays.copyOf(path,n);
        }
    }
    private final int[] paint=new int[4096];
    private final int[] stamp=new int[6*4096];
    private final float[] radiance=new float[3*6*4096];
    private int pass,frames;
    private final Vector3f sun=new Vector3f(),power=new Vector3f();
    private Method direction,stellar;
    private boolean lookedUp;
    private Matrix4f[] lamps;
    void reset(){Arrays.fill(paint,-1);}
    void block(int x,int y,int z,int rgb){paint[x+16*y+256*z]=rgb&0xffffff;}

    // This client may also be running without the space addon. Never create a
    // second clock or assume the vanilla sun and the orbital sun are aligned.
    private boolean lighting(Quaternionf inverse){
        try{
            if(!lookedUp){
                lookedUp=true;
                var c=Class.forName("dev.afterglowbliss.OrbitalLight",false,getClass().getClassLoader());
                direction=c.getMethod("sun");
                stellar=c.getMethod("key");
            }
            if(direction==null || stellar==null)return false;
            var d=(Vector4f)direction.invoke(null);
            if(!(d.w>0))return false;
            var k=(Vector4f)stellar.invoke(null);
            inverse.transform(sun.set(d.x,d.y,d.z)).normalize();
            power.set(k.x*k.x,k.y*k.y,k.z*k.z);
            return sun.isFinite() && power.isFinite();
        }catch(ClassNotFoundException absent){return false;}
        catch(ReflectiveOperationException|LinkageError|RuntimeException e){
            direction=null;
            LogUtils.getLogger().warn("SHIPLIGHT orbital diffuse reflection unavailable",e);
            return false;
        }
    }

    void update(Matrix4f[] fields,Quaternionf inverse){
        if(!lighting(inverse))return;
        long start=System.nanoTime();
        lamps=fields;
        if(++pass==0){Arrays.fill(stamp,0);pass=1;}
        int peak=0;
        for(int i=0;i<512;i++){
            int cell=4+(i&7)+16*(4+(i>>3&7))+256*(4+(i>>6));
            int packed=-1; // skip solid neighbours when interpolating near corners
            if(paint[cell]<0){
                float r=0,g=0,b=0;
                for(int[] path:PATHS){
                    for(int step:path){
                        int hit=cell+(step>>3);
                        if(paint[hit]<0)continue;
                        int f=step&7,idx=6*hit+f;
                        if(stamp[idx]!=pass){
                            shade(hit,f,3*idx);
                            stamp[idx]=pass;
                        }
                        r+=radiance[3*idx];g+=radiance[3*idx+1];b+=radiance[3*idx+2];
                        break;
                    }
                }
                // sqrt encoding gives dim surfaces enough precision in RGB8.
                int red=encode(r),green=encode(g),blue=encode(b);
                peak=Math.max(peak,Math.max(red,Math.max(green,blue)));
                packed=red|(green<<8)|(blue<<16);
            }
            fields[21+(i>>4)].set(i>>2&3,i&3,(float)packed);
        }
        if(Boolean.getBoolean("afterglow.live") && ++frames%10==1)
            LogUtils.getLogger().info("SHIPLIGHT diffuse peak={} cpu_us={}",peak,(System.nanoTime()-start)/1000);
    }
    private static int encode(float v){
        return Math.min(255,Math.round(255*(float)Math.sqrt(.85f*v/RAYS)));
    }
    private static float reflectance(int v){
        float t=(v&255)/255f;
        return .07f+.56f*t*t;
    }
    private void shade(int cell,int f,int out){
        int nx=DX[f],ny=DY[f],nz=DZ[f];
        float x=(cell&15)+.5f+nx*.51f, y=(cell>>4&15)+.5f+ny*.51f, z=(cell>>8)+.5f+nz*.51f;
        float cos=nx*sun.x+ny*sun.y+nz*sun.z;
        float lit=0;
        if(cos>0){
            // Four sub-face sky tests soften partially covered deck tiles.
            for(int j=0;j<4;j++){
                float a=(j%2==0?-.25f:.25f),b=(j<2?-.25f:.25f);
                if(clear(x+(nx==0?a:0),y+(nx!=0?a:ny==0?b:0),z+(nz==0?b:0),
                         sun.x,sun.y,sun.z,-1))lit+=.25f*cos;
            }
        }
        float r=power.x*lit,g=power.y*lit,b=power.z*lit;
        for(int i=0;i<8;i++){
            var l=lamps[1+i/4];int k=i&3;
            float w=l.get(k,3);if(w<=0)break;
            float dx=l.get(k,0)-x,dy=l.get(k,1)-y,dz=l.get(k,2)-z;
            float proj=dx*nx+dy*ny+dz*nz,rr=dx*dx+dy*dy+dz*dz;
            if(proj<=0 || rr>=49*w*w)continue;
            int target=(int)l.get(k,0)+16*(int)l.get(k,1)+256*(int)l.get(k,2);
            if(!clear(x,y,z,dx,dy,dz,target))continue;
            float fade=1-rr/(49*w*w);
            float energy=w*w*proj/(float)Math.sqrt(rr)*fade*fade*1.65f/(1+.65f*rr);
            var tint=lamps[3+i/4];
            r+=tint.get(k,0)*energy;g+=tint.get(k,1)*energy;b+=tint.get(k,2)*energy;
        }
        int c=paint[cell];
        radiance[out]=r*reflectance(c>>16);
        radiance[out+1]=g*reflectance(c>>8);
        radiance[out+2]=b*reflectance(c);
    }
    private boolean clear(float x,float y,float z,float dx,float dy,float dz,int dest){
        int i=(int)Math.floor(x),j=(int)Math.floor(y),k=(int)Math.floor(z);
        float sx=1/Math.max(Math.abs(dx),1e-7f),sy=1/Math.max(Math.abs(dy),1e-7f),sz=1/Math.max(Math.abs(dz),1e-7f);
        float a=dx==0?Float.MAX_VALUE:(dx>0?i+1-x:x-i)*sx;
        float b=dy==0?Float.MAX_VALUE:(dy>0?j+1-y:y-j)*sy;
        float c=dz==0?Float.MAX_VALUE:(dz>0?k+1-z:z-k)*sz;
        while((i|j|k)>=0 && i<16 && j<16 && k<16){
            int cell=i+16*j+256*k;
            if(cell==dest)return true;
            if(paint[cell]>=0)return false;
            if(a<b&&a<c){a+=sx;i+=dx>0?1:-1;}
            else if(b<c){b+=sy;j+=dy>0?1:-1;}
            else {c+=sz;k+=dz>0?1:-1;}
        }
        return dest<0;
    }
}
