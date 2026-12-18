package dev.afterglowbliss.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.afterglowbliss.OrbitalLight;
import net.irisshaders.iris.shadows.ShadowMatrices;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value=ShadowMatrices.class,remap=false)
abstract class OrbitalShadow {
    @Inject(method="createBaselineModelViewMatrix",at=@At("TAIL"))
    private static void afterglow$align(PoseStack stack,float a,float tilt,float near,float far,CallbackInfo ci){
        var s=OrbitalLight.sun();
        if(s.w<=0)return;
        // Change orientation before Iris snaps the shadow camera to its texel grid.
        boolean polar=Math.abs(s.y)>.98;
        var m=stack.last().pose().setLookAt(0,0,0,-s.x,-s.y,-s.z,0,polar?0:1,polar?1:0);
        stack.last().normal().set(m);
    }
}
