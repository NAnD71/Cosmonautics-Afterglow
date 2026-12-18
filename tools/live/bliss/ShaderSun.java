package dev.afterglowbliss.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.logging.LogUtils;
import dev.devce.rocketnautics.client.DeepSpaceHandler;
import dev.devce.rocketnautics.content.orbit.universe.CubePlanet;
import dev.devce.rocketnautics.shaded.hipparchus.geometry.euclidean.threed.Vector3D;
import dev.devce.rocketnautics.shaded.orekit.time.AbsoluteDate;
import net.irisshaders.iris.api.v0.IrisApi;
import net.minecraft.client.Minecraft;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Suppress only the extra stellar disc. The universe, its light source, holograms,
 * the moon and other bodies still use their normal simulation and render paths. */
@Mixin(value=DeepSpaceHandler.class,remap=false)
abstract class ShaderSun {
    @Unique private static boolean afterglow$logged;
    @Inject(method="renderPlanet",at=@At("HEAD"),cancellable=true)
    private static void afterglow$shaderSun(CubePlanet body,Vector3D eye,PoseStack pose,
            AbsoluteDate date,float partial,float opacity,CallbackInfoReturnable<Boolean> callback){
        if(!body.extras().star() || !"sol".equals(body.frame().getName()))return;
        var level=Minecraft.getInstance().level;
        // Read Iris at draw time so switching shaders in-game takes effect immediately.
        if(level==null || level.dimension()!=Level.OVERWORLD || !IrisApi.getInstance().isShaderPackInUse()){
            afterglow$logged=false;
            return;
        }
        if(!afterglow$logged){
            LogUtils.getLogger().info("AFSKY overworld sol disc omitted while Iris shader pack is active");
            afterglow$logged=true;
        }
        // False also means there is no outstanding texture request in Cosmonautics 26.12.310.
        callback.setReturnValue(false);
    }
}
