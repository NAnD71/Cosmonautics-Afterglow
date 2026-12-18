package dev.afterglow.mixin;

import dev.afterglow.flight.SeatRecovery;
import java.util.UUID;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "dev.devce.rocketnautics.content.physics.SpaceTransitionHandler", remap = false)
abstract class SeatMixin {
    @Inject(method={"lambda$init$1","lambda$exitDeepSpace$4"}, at=@At("HEAD"), cancellable=true, require=0)
    private static void afterglow$missingSeat(ServerLevel target, ServerPlayer rider, UUID vehicle, CallbackInfo ci) {
        if (target.getEntity(vehicle) != null) return;
        ci.cancel();
        SeatRecovery.defer(target, rider, vehicle);
    }
}
