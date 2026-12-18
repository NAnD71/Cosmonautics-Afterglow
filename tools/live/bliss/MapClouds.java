package dev.afterglowbliss.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.afterglowbliss.BlissBridge;
import dev.devce.rocketnautics.client.SkyHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** The projected map has its own moving cloud sheet AND shadow. Gate both together. */
@Mixin(value=SkyHandler.class, remap=false)
abstract class MapClouds {
    @ModifyExpressionValue(method="renderPlanet", at=@At(value="INVOKE",
            target="Ldev/devce/rocketnautics/content/orbit/universe/PlanetExtras;clouds()Z"))
    private static boolean afterglow$drawMapClouds(boolean hasClouds) {
        return hasClouds && !BlissBridge.replaceMapClouds();
    }
}
