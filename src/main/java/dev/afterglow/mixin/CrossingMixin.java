package dev.afterglow.mixin;

import dev.afterglow.client.Crossing;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "dev.devce.rocketnautics.RocketNauticsClient", remap = false)
abstract class CrossingMixin {
    @Inject(method = "startSeamlessTransition", at = @At("HEAD"))
    private static void afterglow$begin(CallbackInfo ci) { Crossing.begin(); }
}
