package dev.afterglowbliss.mixin;

import dev.afterglowbliss.SeatView;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(targets="dev.devce.rocketnautics.RocketNauticsClient",remap=false)
abstract class CrossingHook {
    @Inject(method="startSeamlessTransition",at=@At("HEAD"))
    private static void afterglow$begin(CallbackInfo ci){SeatView.begin();}
}
