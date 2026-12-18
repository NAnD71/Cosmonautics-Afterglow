package dev.afterglowbliss.mixin;

import dev.afterglowbliss.BlissBridge;
import net.irisshaders.iris.Iris;
import net.irisshaders.iris.pipeline.IrisRenderingPipeline;
import net.irisshaders.iris.shadows.ShadowRenderer;
import net.minecraft.client.multiplayer.ClientLevel;
import org.joml.Vector3f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The NONE sky fallback uses a camera key. Use the very same light axis as
 * Iris's shadow projection before NPR builds its self-shadow map and face SDF. */
@Pseudo
@Mixin(targets="com.ysmnpr.endfield.NprRenderer",remap=false)
abstract class NprKey {
    @Shadow @Final private static Vector3f LIGHT_COLOR;

    // Only the non-cached return. The renderer may request the same frame's light
    // several times. Reapplying the blend on every request would move the key.
    @Inject(method="frameLight()Lorg/joml/Vector3f;",at=@At(value="RETURN",ordinal=1),require=0)
    private static void afterglow$ascent(CallbackInfoReturnable<Vector3f> ci){
        var s=dev.afterglowbliss.OrbitalLight.sun();
        if(s.w<=0)return;
        var key=dev.afterglowbliss.OrbitalLight.key();
        var actual=NprView.afterglow$getWorldToView().transform(s.x,s.y,s.z,new Vector3f());
        var dir=ci.getReturnValue();
        float t=Math.min(1,s.w*2);
        dir.lerp(actual,t);
        if(dir.lengthSquared()<1e-6f)dir.set(actual);
        dir.normalize();
        LIGHT_COLOR.lerp(new Vector3f(key.x,key.y,key.z).mul(.91f),s.w);
    }
    @Inject(method="dimLight(Lnet/minecraft/client/multiplayer/ClientLevel;FLorg/joml/Vector3f;Lorg/joml/Vector3f;Lorg/joml/Vector3f;)V",
            at=@At("RETURN"),require=0)
    private static void afterglow$spaceKey(ClientLevel level,float strength,Vector3f color,
            Vector3f dir,Vector3f key,CallbackInfo ci){
        if(!BlissBridge.deepPass() || !(Iris.getPipelineManager().getPipelineNullable() instanceof IrisRenderingPipeline pipe)
                || !pipe.hasShadowRenderTargets())return;
        var mv=ShadowRenderer.MODELVIEW;
        if(mv==null)return;
        var light=new Vector3f(mv.m02(),mv.m12(),mv.m22());
        NprView.afterglow$getWorldToView().transform(light);
        if(light.isFinite() && light.lengthSquared()>1e-6f)dir.set(light).normalize();
    }
}
