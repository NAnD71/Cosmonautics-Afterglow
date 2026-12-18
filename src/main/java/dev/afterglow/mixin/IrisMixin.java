package dev.afterglow.mixin;

import dev.afterglow.client.ShaderCompat;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Optional Iris 1.8 bridge. A different factory signature leaves the original pipeline alone. */
@Pseudo
@Mixin(targets = "net.irisshaders.iris.Iris", remap = false)
abstract class IrisMixin {
    @Inject(method = "createPipeline(Lnet/irisshaders/iris/shaderpack/materialmap/NamespacedId;)" +
            "Lnet/irisshaders/iris/pipeline/WorldRenderingPipeline;", at = @At("HEAD"), cancellable = true, require = 0)
    private static void afterglow$pipeline(@Coerce Object dimension, CallbackInfoReturnable<Object> cir) {
        Object selected = ShaderCompat.pipeline(dimension);
        if (selected != null) cir.setReturnValue(selected);
    }
}
