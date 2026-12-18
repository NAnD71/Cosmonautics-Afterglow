package dev.afterglowbliss.mixin;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.logging.LogUtils;
import dev.afterglowbliss.BlissBridge;
import dev.devce.rocketnautics.api.orbit.ColorPalette;
import dev.devce.rocketnautics.client.DeepSpaceTexture;
import dev.devce.rocketnautics.client.SkyHandler;
import java.util.concurrent.CompletableFuture;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Keep the original texture ID and eviction policy while the detailed disc is being composed. */
@Mixin(value=DeepSpaceTexture.class, remap=false)
abstract class OrbitMapUpload {
    @Inject(method="construct", at=@At("HEAD"), cancellable=true)
    private static void afterglow$preview(int id, ColorPalette data, CallbackInfoReturnable<DeepSpaceTexture> ci) {
        if (!RenderSystem.isOnRenderThread() || !BlissBridge.active()) return;
        var mc = Minecraft.getInstance();
        // The original 1024px texture uses a 256x256 virtual grid. Show the server colors
        // immediately, without the weighted 7x7 coastline filter on the render thread.
        int width = data.width(), height = data.height();
        if (width <= 0 || height <= 0) return;
        var preview = new NativeImage(1024, 1024, false);
        for (int y=0; y<256; y++) {
            for (int x=0; x<256; x++) {
                int color = data.getColor(x*width/256, y*height/256);
                preview.fillRect(x*4, y*4, 4, 4, color);
            }
        }
        var texture = new DynamicTexture(preview);
        var key = mc.getTextureManager().register("rocketnautics_deep_space_planet_" + id, texture);
        texture.setFilter(true, false);
        CompletableFuture.supplyAsync(() -> SkyHandler.composePlanetTexture(data), Util.backgroundExecutor())
                .whenCompleteAsync((image, failure) -> {
                    // A retired DynamicTexture has null pixels. Never revive an evicted texture
                    // or replace a newer map for this ID after a reconnect or resource reload.
                    try (image) {
                        if (texture.getPixels() != preview) return;
                        if (failure != null) {
                            LogUtils.getLogger().warn("Afterglow kept preview for planet {}", id, failure);
                            return;
                        }
                        texture.setPixels(image);
                        texture.upload();
                        texture.setFilter(true, false);
                    } catch (RuntimeException ex) {
                        LogUtils.getLogger().warn("Afterglow orbit map upload failed for planet {}", id, ex);
                    }
                }, mc);
        ci.setReturnValue(new DeepSpaceTexture(texture, key));
    }
}
