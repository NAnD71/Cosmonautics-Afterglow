package dev.afterglowbliss.mixin;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.logging.LogUtils;
import dev.afterglowbliss.BlissBridge;
import dev.devce.rocketnautics.api.orbit.ColorPalette;
import dev.devce.rocketnautics.api.orbit.CompoundPaletteAccess;
import dev.devce.rocketnautics.client.PlanetRenderInfo;
import dev.devce.rocketnautics.client.SkyHandler;
import java.util.concurrent.CompletableFuture;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Compose the server palette off the client thread. Publish a complete back buffer in one frame. */
@Mixin(value=SkyHandler.class, remap=false)
abstract class PlanetMapUpload {
    @Shadow private static PlanetRenderInfo PLANET_TEXTURE_OBJ_LAST;
    @Shadow private static PlanetRenderInfo PLANET_TEXTURE_OBJ;
    @Shadow private static float texFade;
    @Shadow private static boolean awaitUpdate;
    @Unique private static long afterglow$mapGeneration;

    // Leave the original debug rebuild cache intact. Intercept before the first buffer swap.
    @Inject(method="updatePlanetTexture", cancellable=true, at=@At(value="FIELD", ordinal=0,
            target="Ldev/devce/rocketnautics/client/SkyHandler;PLANET_TEXTURE_OBJ_LAST:Ldev/devce/rocketnautics/client/PlanetRenderInfo;"))
    private static void afterglow$compose(int scale, int x, int z, ColorPalette pp, ColorPalette pn,
                                           ColorPalette np, ColorPalette nn, CallbackInfo ci) {
        if (!RenderSystem.isOnRenderThread()) return;
        long generation = ++afterglow$mapGeneration;
        var mc = Minecraft.getInstance();
        var level = mc.level;
        var back = PLANET_TEXTURE_OBJ_LAST;
        if (level == null || back == null || pp == null || !BlissBridge.active()) return;

        // These decoded payloads are read-only. No Level, texture or GL calls on the worker.
        var palette = new CompoundPaletteAccess(pp, pn, np, nn);
        awaitUpdate = true;
        CompletableFuture.supplyAsync(() -> SkyHandler.composePlanetTexture(palette), Util.backgroundExecutor())
                .whenCompleteAsync((image, failure) -> {
                    boolean installed = false;
                    try {
                        if (generation != afterglow$mapGeneration || mc.level != level
                                || back != PLANET_TEXTURE_OBJ_LAST) return;
                        if (failure != null) {
                            LogUtils.getLogger().warn("Afterglow planet map composition failed", failure);
                            return;
                        }
                        var texture = back.getTexture();
                        texture.setPixels(image);
                        installed = true; // DynamicTexture releases its previous image on replacement.
                        texture.upload();
                        texture.setFilter(true, false);
                        back.setPowerSize(scale);
                        back.setCenterX(x);
                        back.setCenterZ(z);
                        PLANET_TEXTURE_OBJ_LAST = PLANET_TEXTURE_OBJ;
                        PLANET_TEXTURE_OBJ = back;
                        texFade = 1;
                    } catch (RuntimeException ex) {
                        LogUtils.getLogger().warn("Afterglow planet map upload failed", ex);
                    } finally {
                        if (!installed && image != null) image.close();
                        if (generation == afterglow$mapGeneration) awaitUpdate = false;
                    }
                }, mc);
        ci.cancel();
    }
}
