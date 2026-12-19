package dev.afterglowbliss.mixin;

import dev.afterglowbliss.BlissBridge;
import net.irisshaders.iris.gl.uniform.UniformHolder;
import net.irisshaders.iris.gl.uniform.UniformUpdateFrequency;
import net.irisshaders.iris.shaderpack.properties.PackDirectives;
import net.irisshaders.iris.uniforms.FrameUpdateNotifier;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(targets="net.irisshaders.iris.uniforms.CommonUniforms",remap=false)
abstract class CloudUniform {
    @Inject(method="generalCommonUniforms",at=@At("HEAD"))
    private static void afterglow$uniform(UniformHolder uniforms,FrameUpdateNotifier frame,PackDirectives directives,CallbackInfo ci){
        if(BlissBridge.ENABLED)uniforms.uniform1f(UniformUpdateFrequency.PER_FRAME,"afterglowCloudOpacity",
            (net.irisshaders.iris.gl.uniform.FloatSupplier)BlissBridge::cloudOpacity);
        if(BlissBridge.supported(BlissBridge.UNSTABLE))
            uniforms.uniform1f(UniformUpdateFrequency.PER_FRAME,"afterglowAscent",
                (net.irisshaders.iris.gl.uniform.FloatSupplier)BlissBridge::ascent);
        if(BlissBridge.supported(BlissBridge.UNBOUND)){
            uniforms.uniform4f(UniformUpdateFrequency.PER_FRAME,"afterglowSun",dev.afterglowbliss.OrbitalLight::sun);
            uniforms.uniform4f(UniformUpdateFrequency.PER_FRAME,"afterglowBounce",dev.afterglowbliss.OrbitalLight::bounce);
            uniforms.uniform4f(UniformUpdateFrequency.PER_FRAME,"afterglowKey",dev.afterglowbliss.OrbitalLight::key);
            uniforms.uniform4f(UniformUpdateFrequency.PER_FRAME,"afterglowTint",dev.afterglowbliss.OrbitalLight::tint);
        }
    }
}
