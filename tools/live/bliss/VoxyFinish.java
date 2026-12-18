package dev.afterglowbliss.mixin;

import dev.afterglowbliss.VoxyDepth;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Optional client bridge. No Voxy link is required on a machine without the renderer. */
@Pseudo
@Mixin(targets="me.cortex.voxy.client.iris.IrisVoxyRenderPipeline",remap=false)
abstract class VoxyFinish {
    @Inject(method="finish",at=@At("RETURN"),require=0)
    private void afterglow$terrain(CallbackInfo ci) {
        VoxyDepth.capture(this);
    }
}
