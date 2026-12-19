package dev.afterglowbliss.mixin;

import dev.afterglowbliss.OrbitLod;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value=LevelRenderer.class,priority=1400)
abstract class OrbitLodHook {
    @Shadow private ClientLevel level;
    @Inject(method="setLevel",at=@At("HEAD"),order=800)
    private void afterglow$leave(ClientLevel next,CallbackInfo ci){OrbitLod.leaving(this,level,next);}
    @Inject(method="close",at=@At("HEAD"))
    private void afterglow$close(CallbackInfo ci){OrbitLod.release();}
}
