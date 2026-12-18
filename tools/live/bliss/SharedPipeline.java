package dev.afterglowbliss.mixin;

import dev.afterglowbliss.BlissBridge;
import net.irisshaders.iris.Iris;
import net.irisshaders.iris.shaderpack.DimensionId;
import net.irisshaders.iris.shaderpack.materialmap.NamespacedId;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Iris 1.8.14-beta.1 compares its dimension keys by reference on level change.
 * All three verified packs map these dimensions to world0. Only reuse the render key,
 * never change the Minecraft world or physical dimension ID.
 */
@Mixin(value=Iris.class,remap=false)
abstract class SharedPipeline {
    @Inject(method="getCurrentDimension()Lnet/irisshaders/iris/shaderpack/materialmap/NamespacedId;",
            at=@At("RETURN"),cancellable=true,require=1)
    private static void afterglow$reuse(CallbackInfoReturnable<NamespacedId> ci) {
        if (!BlissBridge.ENABLED || !BlissBridge.supported(Iris.getCurrentPackName()) || Iris.getCurrentPack().isEmpty()) return;
        var mc=Minecraft.getInstance();
        if(mc==null || mc.level==null) return;
        ResourceLocation id=mc.level.dimension().location();
        if (BlissBridge.surface(id)
                || id.getNamespace().equals("rocketnautics") && id.getPath().equals("deep_space"))
            ci.setReturnValue(DimensionId.OVERWORLD);
    }
}
