package dev.afterglow.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.afterglow.client.PlanetPass;
import dev.devce.rocketnautics.content.orbit.universe.CubePlanet;
import dev.devce.rocketnautics.shaded.hipparchus.geometry.euclidean.threed.Vector3D;
import dev.devce.rocketnautics.shaded.orekit.time.AbsoluteDate;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import dev.devce.rocketnautics.shaded.orekit.frames.Frame;
import net.minecraft.client.Camera;
import org.joml.Quaternionf;

@Pseudo
@Mixin(targets = "dev.devce.rocketnautics.client.DeepSpaceHandler", remap = false)
abstract class PlanetMixin {
    @Inject(method = "renderUniverse", at = @At("TAIL"))
    private static void afterglow$home(CubePlanet excluded, PoseStack pose, Quaternionf rotation,
            float delta, float partial, AbsoluteDate date, Vector3D eye, Frame frame, Camera camera, CallbackInfo ci) {
        // On the ground, 'excluded' is the body that the camera is flying above.
        // The upstream stack already maps its rotating frame onto the local horizon.
        if (excluded != null && frame == excluded.orekitFrame())
            PlanetPass.localHorizon(excluded, eye, pose, date, camera.getPosition().y);
    }

    @Inject(method = "renderPlanet", at = @At("HEAD"), cancellable = true)
    private static void afterglow$planet(CubePlanet planet, Vector3D eye, PoseStack pose,
              AbsoluteDate date, float day, float partial, CallbackInfoReturnable<Boolean> ci) {
        // False means this pass does not need a server-side biome texture request.
        if (PlanetPass.draw(planet, eye, pose, date)) ci.setReturnValue(false);
    }
}
