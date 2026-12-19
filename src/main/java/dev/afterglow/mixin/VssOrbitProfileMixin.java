package dev.afterglow.mixin;

import dev.afterglow.TerrainWarmup;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets="dev.xantha.vss.networking.server.session.WorldgenProfileHolder",remap=false)
abstract class VssOrbitProfileMixin {
    @Inject(method="payloadFor(Lnet/minecraft/server/MinecraftServer;JLnet/minecraft/resources/ResourceKey;)Ldev/xantha/vss/networking/payloads/WorldgenProfileS2CPayload;",
            at=@At("RETURN"),require=0,remap=false)
    private static void afterglow$prepare(MinecraftServer server,long revision,ResourceKey<Level> key,CallbackInfoReturnable<?> ci){
        if(key==Level.OVERWORLD && ci.getReturnValue()!=null && TerrainWarmup.fastLocalCache)
            TerrainWarmup.pendingRevision=revision;
    }
}
