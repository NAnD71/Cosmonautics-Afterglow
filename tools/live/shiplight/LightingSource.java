package dev.shiplight.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import dev.shiplight.ShipLight;
import java.nio.file.Path;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(targets="net.irisshaders.iris.shaderpack.include.IncludeGraph",remap=false)
abstract class LightingSource {
    @ModifyExpressionValue(method="readFile",at=@At(value="INVOKE",target="Ljava/nio/file/Files;readString(Ljava/nio/file/Path;)Ljava/lang/String;"),require=0)
    private static String shiplight$include(String s,@Local(argsOnly=true) Path path){
        return path.endsWith("lib/lighting/mainLighting.glsl")?ShipLight.install(s):s;
    }
}
