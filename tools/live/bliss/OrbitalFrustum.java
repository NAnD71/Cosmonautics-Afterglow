package dev.afterglowbliss.mixin;

import dev.afterglowbliss.OrbitalLight;
import net.irisshaders.iris.uniforms.CelestialUniforms;
import org.joml.Vector4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Iris also uses the world-space direction to decide which shadow casters to retain. */
@Mixin(value=CelestialUniforms.class,remap=false)
abstract class OrbitalFrustum {
    @Inject(method="getShadowLightPositionInWorldSpace",at=@At("RETURN"),cancellable=true)
    private void afterglow$casters(CallbackInfoReturnable<Vector4f> ci){
        var s=OrbitalLight.sun();
        if(s.w>0)ci.setReturnValue(new Vector4f(s.x*100,s.y*100,s.z*100,0));
    }
}
