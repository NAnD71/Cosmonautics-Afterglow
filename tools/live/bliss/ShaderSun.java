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

/** The Bliss sky pass tests both vanilla depth and vxDepthTexOpaque. The extra
 * surface sprites drawn by Cosmonautics at AFTER_SKY do not. Keep orbital bodies intact. */
@Mixin(value=DeepSpaceHandler.class,remap=false)
abstract class ShaderSun {
    @Inject(method="renderUniverse",at=@At("HEAD"),cancellable=true)
    private static void afterglow$localOrbit(org.spongepowered.asm.mixin.injection.callback.CallbackInfo ci){
        if(dev.afterglowbliss.Vault.coversEarthOrbit())ci.cancel();
    }

    // Cosmonautics registers every atlas again on receipt of the orbit snapshot.
    // Reuse the same resource-manager texture after its asynchronous preload.
    @org.spongepowered.asm.mixin.injection.Redirect(method="lambda$receiveRenderData$4",
        at=@At(value="INVOKE",target="Lnet/minecraft/client/renderer/texture/TextureManager;register("+
                "Lnet/minecraft/resources/ResourceLocation;Lnet/minecraft/client/renderer/texture/AbstractTexture;)V"),require=0)
    private static void afterglow$reuse(net.minecraft.client.renderer.texture.TextureManager manager,
            net.minecraft.resources.ResourceLocation id,net.minecraft.client.renderer.texture.AbstractTexture fresh){
        if("afterglow".equals(id.getNamespace()) && id.getPath().startsWith("textures/planet/")
                && dev.afterglowbliss.BlissBridge.horizon() && dev.afterglowbliss.BlissBridge.active()
                && manager.getTexture(id,null) instanceof net.minecraft.client.renderer.texture.SimpleTexture) return;
        manager.register(id,fresh);
    }

    @Unique private static boolean afterglow$logged, afterglow$lunar;
    @Inject(method="renderPlanet",at=@At("HEAD"),cancellable=true)
    private static void afterglow$shaderSun(CubePlanet body,Vector3D eye,PoseStack pose,
            AbsoluteDate date,float partial,float opacity,CallbackInfoReturnable<Boolean> callback){
        if ("moon".equals(body.frame().getName()) && dev.afterglowbliss.BlissBridge.horizon()
                && dev.afterglowbliss.BlissBridge.active() && Minecraft.getInstance().level!=null
                && Minecraft.getInstance().level.dimension()==Level.OVERWORLD) {
            if(!afterglow$lunar)LogUtils.getLogger().info("AFSKY using Bliss moon with Voxy terrain depth");
            afterglow$lunar=true;
            callback.setReturnValue(false);
            return;
        }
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
