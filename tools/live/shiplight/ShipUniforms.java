package dev.shiplight.mixin;

import dev.shiplight.ShipLight;
import net.irisshaders.iris.gl.uniform.UniformHolder;
import net.irisshaders.iris.gl.uniform.UniformUpdateFrequency;
import net.irisshaders.iris.shaderpack.properties.PackDirectives;
import net.irisshaders.iris.uniforms.FrameUpdateNotifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(targets="net.irisshaders.iris.uniforms.CommonUniforms",remap=false)
abstract class ShipUniforms {
    @Inject(method="generalCommonUniforms",at=@At("HEAD"),require=0)
    private static void shiplight$bind(UniformHolder u,FrameUpdateNotifier frame,PackDirectives p,CallbackInfo ci){
        for(int i=0;i<ShipLight.SLOTS;i++){
            final int slot=i;
            u.uniformMatrix(UniformUpdateFrequency.PER_FRAME,"shipLight"+i,()->ShipLight.get(slot));
        }
    }
}
