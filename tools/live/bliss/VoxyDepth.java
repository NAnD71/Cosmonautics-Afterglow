package dev.afterglowbliss;

import com.mojang.logging.LogUtils;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import net.minecraft.client.Minecraft;
import net.minecraft.world.level.Level;
import net.neoforged.fml.ModList;

/** Borrow the Voxy depth attachment only between its finish and Iris's final pass.
 * The texture belongs to Voxy and can be reallocated on every viewport change. */
public final class VoxyDepth {
    private static Field framebuffer, textureId;
    private static Method depth, distance, predictionActive, predictionChunks;
    private static Field settings;
    private static int predicted;
    private static boolean checked;
    private static int texture, range;
    private static Level owner;
    private static boolean failed, announced;

    // Voxy exposes no dimension argument in its config query. Restrict the veto
    // to the renderer factory call site. Iris must still see the real setting
    // while assembling a pipeline shared with the next terrain dimension.
    private static final StackWalker STACK=StackWalker.getInstance();
    public static boolean allocatingRenderer() {
        return STACK.walk(frames->frames.limit(5).anyMatch(f->
                f.getClassName().equals("net.minecraft.client.renderer.LevelRenderer")
                        && f.getMethodName().equals("createRenderer")));
    }
    public static void reset() { owner=null; texture=0; }

    public static void capture(Object pipeline) {
        if(failed || !BlissBridge.horizon() || !BlissBridge.active())return;
        var level=Minecraft.getInstance().level;
        if(level==null || level.dimension()!=Level.OVERWORLD)return;
        try {
            if(framebuffer==null) {
                framebuffer=pipeline.getClass().getField("fbTranslucent");
                depth=framebuffer.getType().getMethod("getDepthTex");
                textureId=depth.getReturnType().getField("id");
                if(ModList.get().isLoaded("vss")) {
                    try {
                        distance=Class.forName("dev.xantha.vss.networking.client.VSSClientNetworking")
                                .getMethod("getEffectiveLodDistanceChunks");
                    } catch(ReflectiveOperationException | LinkageError ignored) { distance=null; }
                }
            }
            var attachment=depth.invoke(framebuffer.get(pipeline));
            if(attachment==null)return;
            texture=textureId.getInt(attachment);
            owner=level;
            range=distance==null?0:(int)distance.invoke(null);
            if(distance!=null && !checked){
                checked=true;
                try {
                    var config=Class.forName("dev.xantha.vss.config.VSSClientConfig");
                    settings=config.getField("CONFIG");
                    predictionChunks=config.getMethod("getPredictionDistanceChunks");
                    predictionActive=distance.getDeclaringClass().getMethod("isPredictionActive");
                } catch(ReflectiveOperationException | LinkageError ignored){predictionActive=null;}
            }
            int next=0;
            if(predictionActive!=null)try{
                if(Boolean.TRUE.equals(predictionActive.invoke(null)))
                    next=(int)predictionChunks.invoke(settings.get(null));
            }catch(ReflectiveOperationException | RuntimeException | LinkageError ignored){predictionActive=null;}
            if(next!=predicted){
                predicted=next;
                LogUtils.getLogger().info("AFSKY prediction radius={} chunks, authoritative={} chunks",predicted,range);
            }
            if(!announced && texture>0 && range>0) {
                LogUtils.getLogger().info("AFSKY Voxy depth={} VSS={} chunks",texture,range);
                announced=true;
            }
        } catch(ReflectiveOperationException | LinkageError | RuntimeException incompatible) {
            reset();
            failed=true;
            LogUtils.getLogger().warn("AFSKY Voxy depth unavailable, using standard orbit transition",incompatible);
        }
    }
    static int texture(Level world) { return owner==world?texture:0; }
    static float radius() { return 16f*Math.clamp(Math.max(predicted,range>0?range:40),12,2048); }
}
