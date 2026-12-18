package dev.afterglow.mixin;

import dev.afterglow.flight.LandingGuard;
import dev.devce.rocketnautics.content.orbit.DeepSpaceInstance;
import dev.devce.rocketnautics.content.orbit.universe.CubePlanet;
import net.minecraft.server.MinecraftServer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "dev.devce.rocketnautics.content.orbit.DeepSpaceInstance", remap = false)
abstract class LandingMixin {
    @Shadow private CubePlanet lastOrbiting;

    // Cancel the caller, before exitDeepSpace can move anyone and before the
    // following assignment marks this instance as awaiting retirement.
    @Inject(method = "tick(Lnet/minecraft/server/MinecraftServer;)V", cancellable = true, require = 0,
            at = @At(value = "INVOKE", target =
                    "Ldev/devce/rocketnautics/content/physics/SpaceTransitionHandler;exitDeepSpace(" +
                    "Lnet/minecraft/server/MinecraftServer;Ldev/devce/rocketnautics/content/orbit/universe/CubePlanet;" +
                    "Ldev/devce/rocketnautics/shaded/orekit/utils/TimeStampedPVCoordinates;" +
                    "Ldev/devce/rocketnautics/content/orbit/DeepSpaceInstance;Ljava/lang/Runnable;)V"))
    private void afterglow$checkLanding(MinecraftServer server, CallbackInfo ci) {
        if (!LandingGuard.mayLand(server, (DeepSpaceInstance) (Object) this, lastOrbiting)) ci.cancel();
    }
}
