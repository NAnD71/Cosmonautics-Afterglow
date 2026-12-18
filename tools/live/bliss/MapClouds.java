package dev.afterglowbliss.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.afterglowbliss.BlissBridge;
import dev.devce.rocketnautics.client.SkyHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** The projected map has its own moving cloud sheet AND shadow. Gate both together. */
@Mixin(value=SkyHandler.class, remap=false)
abstract class MapClouds {
    // The Voxy-to-orbit path already supplies the intervening map and clouds.
    // Skip only the native ground sheet after its sky and celestial bodies are drawn.
    @org.spongepowered.asm.mixin.injection.ModifyConstant(method="onRenderLevelStage",
            constant=@org.spongepowered.asm.mixin.injection.Constant(doubleValue=1000.0,ordinal=0),require=0)
    private static double afterglow$mapThreshold(double original){
        return dev.afterglowbliss.Vault.replacingMap()?Double.MAX_VALUE:original;
    }

    @ModifyExpressionValue(method="renderPlanet", at=@At(value="INVOKE",
            target="Ldev/devce/rocketnautics/content/orbit/universe/PlanetExtras;clouds()Z"))
    private static boolean afterglow$drawMapClouds(boolean hasClouds) {
        return hasClouds && !BlissBridge.replaceMapClouds();
    }
}
