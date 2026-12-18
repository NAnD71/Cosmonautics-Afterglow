package dev.afterglowbliss.mixin;

import dev.afterglowbliss.BlissBridge;
import dev.devce.rocketnautics.client.DeepSpaceHandler;
import net.irisshaders.iris.Iris;
import net.irisshaders.iris.shaderpack.DimensionId;
import net.irisshaders.iris.shaderpack.materialmap.NamespacedId;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Iris 1.8.14-beta.1 compares its dimension keys by reference on level change.
 * Only share the Iris key when the pack selects the same program directory.
 * The physical dimension and sky selection stay independent.
 */
@Mixin(value=Iris.class,remap=false)
abstract class SharedPipeline {
    @Unique private static final NamespacedId afterglow$wildcard = new NamespacedId("*", "*");

    @Inject(method="getCurrentDimension()Lnet/irisshaders/iris/shaderpack/materialmap/NamespacedId;",
            at=@At("RETURN"),cancellable=true,require=1)
    private static void afterglow$reuse(CallbackInfoReturnable<NamespacedId> ci) {
        if (!BlissBridge.ENABLED || !BlissBridge.supported(Iris.getCurrentPackName())) return;
        var mc=Minecraft.getInstance();
        var pack=Iris.getCurrentPack().orElse(null);
        if (mc==null || mc.level==null || pack==null) return;
        ResourceLocation id=mc.level.dimension().location();
        var chosen=ci.getReturnValue();
        if (chosen==null || DimensionId.END.equals(chosen) || DimensionId.NETHER.equals(chosen)) return;
        if (!BlissBridge.surface(id)
                && mc.level.dimension()!=dev.devce.rocketnautics.content.RocketDimensions.DEEP_SPACE
                && !DeepSpaceHandler.shouldRenderPlanetBeneath(mc.level)) return;

        // Iris uses *:* as the base when no explicit dimension override exists.
        // Consult the parsed map instead of loading (and compiling) a second ProgramSet.
        var dirs=pack.getDimensionMap();
        var fallback=dirs.get(afterglow$wildcard);
        var overworld=dirs.getOrDefault(DimensionId.OVERWORLD, fallback);
        if (overworld!=null && !overworld.isBlank() && overworld.equals(dirs.getOrDefault(chosen, fallback)))
            ci.setReturnValue(DimensionId.OVERWORLD);
    }
}
