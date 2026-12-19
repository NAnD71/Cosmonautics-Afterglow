package dev.afterglowbliss.mixin;

import dev.afterglowbliss.BlissBridge;
import dev.devce.rocketnautics.content.RocketDimensions;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** No terrain in native deep space. Avoid creating a second Voxy geometry pool
 * and linking a second set of terrain shaders. Never change persisted settings. */
@Pseudo
@Mixin(targets="me.cortex.voxy.client.config.VoxyConfig",remap=false)
abstract class VacuumLod {
    @Inject(method="isRenderingEnabled()Z",at=@At("RETURN"),cancellable=true,require=0)
    private void afterglow$empty(CallbackInfoReturnable<Boolean> result) {
        if(!BlissBridge.ENABLED)return;
        var mc=Minecraft.getInstance();
        if(mc!=null && mc.isSameThread() && mc.level!=null &&
                (mc.level.dimension()==RocketDimensions.DEEP_SPACE || dev.afterglowbliss.OrbitLod.pending()) && BlissBridge.horizon()
                && dev.afterglowbliss.VoxyDepth.allocatingRenderer()) {
            if(!result.getReturnValueZ()){
                dev.afterglowbliss.OrbitLod.release();
                return;
            }
            if(mc.level.dimension()==RocketDimensions.DEEP_SPACE || dev.afterglowbliss.OrbitLod.restore(mc))
                result.setReturnValue(false);
        }
    }
}
