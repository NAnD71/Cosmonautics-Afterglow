package dev.afterglowbliss;

import com.mojang.logging.LogUtils;
import java.lang.reflect.Field;
import net.irisshaders.iris.Iris;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.level.Level;
import dev.devce.rocketnautics.content.RocketDimensions;

/** Only one overworld renderer, on the render thread, across a vacuum excursion.
 * Never attach an old world to a new connection, engine or shader pipeline. */
public final class OrbitLod {
    private static Object parked, pipeline, connection;
    private static Field slot;
    private OrbitLod(){}
    public static void leaving(Object owner, ClientLevel previous, ClientLevel next) {
        if(next==null || (next.dimension()!=RocketDimensions.DEEP_SPACE && next.dimension()!=Level.OVERWORLD)){
            release();
            return;
        }
        if(previous==null || previous.dimension()!=Level.OVERWORLD || next.dimension()!=RocketDimensions.DEEP_SPACE
                || parked!=null || !BlissBridge.ENABLED || !BlissBridge.horizon() || !BlissBridge.active())return;
        try {
            Object iris=Iris.getPipelineManager().getPipelineNullable();
            if(iris==null)return;
            for(Field f:owner.getClass().getDeclaredFields()){
                if(!f.getType().getName().equals("me.cortex.voxy.client.core.VoxyRenderSystem") || !f.trySetAccessible())continue;
                Object renderer=f.get(owner);
                if(renderer==null)return;
                f.set(owner,null);
                slot=f;
                parked=renderer;
                pipeline=iris;
                connection=Minecraft.getInstance().getConnection();
                VoxyDepth.reset();
                LogUtils.getLogger().info("AFLOD parked overworld renderer");
                return;
            }
        }catch(ReflectiveOperationException|RuntimeException|LinkageError err){
            LogUtils.getLogger().warn("AFLOD keeping stock Voxy lifecycle",err);
        }
    }
    public static boolean pending(){return parked!=null;}
    public static boolean restore(Minecraft mc) {
        if(parked==null)return false;
        try {
            if(mc.getConnection()!=connection || mc.level.dimension()!=Level.OVERWORLD
                    || Iris.getPipelineManager().getPipelineNullable()!=pipeline || slot.get(mc.levelRenderer)!=null)return false;
            Object engine=Class.forName("me.cortex.voxy.commonImpl.WorldIdentifier")
                    .getMethod("ofEngine",Level.class).invoke(null,mc.level);
            Class<?> type=parked.getClass();
            if(engine==null || type.getMethod("getEngine").invoke(parked)!=engine)return false;
            Object bounds=type.getField("chunkBoundRenderer").get(parked);
            bounds.getClass().getMethod("reset").invoke(bounds);
            type.getMethod("syncVanillaSectionsFromSodium").invoke(parked);
            slot.set(mc.levelRenderer,parked);
            parked=pipeline=connection=null;
            LogUtils.getLogger().info("AFLOD restored overworld renderer");
            return true;
        }catch(ReflectiveOperationException|RuntimeException|LinkageError err){
            LogUtils.getLogger().warn("AFLOD falling back to Voxy rebuild",err);
            return false;
        }finally{release();}
    }
    public static void release(){
        Object old=parked;
        parked=pipeline=connection=null;
        if(old!=null)try{
            old.getClass().getMethod("shutdown").invoke(old);
            LogUtils.getLogger().info("AFLOD released incompatible renderer");
        }catch(ReflectiveOperationException|RuntimeException|LinkageError err){
            LogUtils.getLogger().warn("AFLOD renderer cleanup failed",err);
        }
    }
}
