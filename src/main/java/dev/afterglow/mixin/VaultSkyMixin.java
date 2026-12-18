package dev.afterglow.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.afterglow.client.OrbitalRenderer;
import dev.afterglow.client.ShaderCompat;
import net.minecraft.client.Camera;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "dev.devce.rocketnautics.client.SkyHandler", remap = false)
abstract class VaultSkyMixin {
    @ModifyVariable(method = "renderPlanet", argsOnly = true, ordinal = 0, at = @At("HEAD"))
    private static float afterglow$terrainOpacity(float visibility) {
        return ShaderCompat.allowEffects() ? visibility * (1 - OrbitalRenderer.horizonWeight) : visibility;
    }

    @Inject(method = "renderCosmicNebula", at = @At("HEAD"), cancellable = true)
    private static void afterglow$sky(PoseStack pose, Camera camera, float day, float visibility, CallbackInfo ci) {
        if (OrbitalRenderer.sky(pose, visibility)) ci.cancel();
    }
}
