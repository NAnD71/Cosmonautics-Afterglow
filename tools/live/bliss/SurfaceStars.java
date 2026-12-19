package dev.afterglowbliss.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.logging.LogUtils;
import dev.devce.rocketnautics.SkyDataHandler;
import dev.devce.rocketnautics.client.DeepSpaceHandler;
import dev.devce.rocketnautics.client.SkyHandler;
import net.irisshaders.iris.api.v0.IrisApi;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(value=DeepSpaceHandler.class,remap=false)
abstract class SurfaceStars {
    @Unique private static boolean afterglow$surfaceLogged;

    // Match renderUniverse's 1000..1500 transition without its nighttime brightness floor.
    @Unique
    private static float afterglow$skyWeight(Camera camera, float original) {
        var level = Minecraft.getInstance().level;
        if (level == null || level.dimension() != Level.OVERWORLD ||
                !IrisApi.getInstance().isShaderPackInUse()) return original;
        double y = camera.getPosition().y + SkyDataHandler.getHeightOffsetForLevel(level.dimension());
        return Math.min(original, (float)Math.clamp((y - 1000.0) / 500.0, 0.0, 1.0));
    }

    @Redirect(method="renderUniverse",at=@At(value="INVOKE",
        target="Ldev/devce/rocketnautics/client/SkyHandler;renderSpaceStars(Lcom/mojang/blaze3d/vertex/PoseStack;FLnet/minecraft/client/Camera;F)V"))
    private static void afterglow$stars(PoseStack poses, float brightness, Camera camera, float time) {
        float weight = afterglow$skyWeight(camera, brightness);
        if (weight > 0) SkyHandler.renderSpaceStars(poses, weight, camera, time);
        else if (brightness > 0 && !afterglow$surfaceLogged) {
            afterglow$surfaceLogged = true;
            LogUtils.getLogger().info("AFSKY skipped overworld star overlay under Iris at y={}", camera.getPosition().y);
        }
    }

    @Redirect(method="renderUniverse",at=@At(value="INVOKE",
        target="Ldev/devce/rocketnautics/client/SkyHandler;renderCosmicNebula(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/Camera;FF)V"))
    private static void afterglow$nebula(PoseStack poses, Camera camera, float time, float brightness) {
        float weight = afterglow$skyWeight(camera, brightness);
        if (weight > 0) SkyHandler.renderCosmicNebula(poses, camera, time, weight);
    }
}
