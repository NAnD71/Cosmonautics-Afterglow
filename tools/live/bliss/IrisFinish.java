package dev.afterglowbliss.mixin;

import dev.afterglowbliss.Vault;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(targets="net.irisshaders.iris.pipeline.IrisRenderingPipeline",remap=false)
abstract class IrisFinish {
    @Inject(method="destroy",at=@At("HEAD"),require=0)
    private void afterglow$release(CallbackInfo ci){dev.afterglowbliss.OrbitLod.release();}
    @org.spongepowered.asm.mixin.Shadow @org.spongepowered.asm.mixin.Final
    private net.irisshaders.iris.targets.RenderTargets renderTargets;
    @Inject(method="beginLevelRendering()V",at=@At("HEAD"))
    private void afterglow$resetTerrain(CallbackInfo ci){dev.afterglowbliss.VoxyDepth.reset();}
    @Inject(method="finalizeLevelRendering()V",at=@At("RETURN"))
    private void afterglow$celestial(CallbackInfo ci){Vault.render(renderTargets);}
}
