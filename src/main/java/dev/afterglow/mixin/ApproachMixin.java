package dev.afterglow.mixin;

import dev.afterglow.flight.ApproachPreloader;
import net.minecraft.server.MinecraftServer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Cosmonautics 26.12.310 has applied this tick's thrust by this point. */
@Pseudo
@Mixin(targets = "dev.devce.rocketnautics.content.orbit.DeepSpaceInstance", remap = false)
abstract class ApproachMixin {
    @Inject(method = "tick(Lnet/minecraft/server/MinecraftServer;)V", require = 0,
            at = @At(value = "INVOKE", target =
                    "Ldev/devce/rocketnautics/content/orbit/universe/DeepSpacePosition;propagate(" +
                    "Ldev/devce/rocketnautics/content/orbit/universe/UniverseDefinition;)" +
                    "Ldev/devce/rocketnautics/content/orbit/universe/DeepSpacePosition;"))
    private void afterglow$beforeOrbitStep(MinecraftServer server, CallbackInfo ci) {
        ApproachPreloader.observe(server, this);
    }
}
