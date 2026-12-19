package dev.afterglow.mixin;

import dev.afterglow.TerrainWarmup;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

/** Allow more small LOD packets on opted-in loopback servers. Keep the
 * 512 KiB limit, bandwidth limiter, tick budget and release callbacks intact. */
@Pseudo
@Mixin(targets="dev.xantha.vss.networking.server.sending.PlayerSendWindow", remap=false)
abstract class VssSendWindowMixin {
    @ModifyConstant(method="hasRoom(I)Z", constant=@Constant(intValue=8), require=0, remap=false)
    private int afterglow$packets(int original) {
        return TerrainWarmup.fastLocalCache ? 24 : original;
    }
}
