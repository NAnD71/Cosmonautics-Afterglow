package dev.afterglow.mixin;

import java.net.InetSocketAddress;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

/** VSS 0.3.8. Only pipeline cached reads on a local dedicated server.
 * The server's per-ring, bandwidth and generation budgets remain authoritative.
 */
@Pseudo
@Mixin(targets="dev.xantha.vss.networking.client.LodRequestManager", remap=false)
abstract class VssLocalCacheMixin {
    @ModifyConstant(method="createRequestWindow()Ldev/xantha/vss/networking/client/RequestWindow;",
        constant=@Constant(intValue=32), require=0, remap=false)
    private int afterglow$localWindow(int original) {
        Minecraft mc=Minecraft.getInstance();
        var listener=mc.getConnection();
        if(listener==null || mc.hasSingleplayerServer()) return original;
        var remote=listener.getConnection().getRemoteAddress();
        if(remote instanceof InetSocketAddress ip && !ip.isUnresolved() && ip.getAddress().isLoopbackAddress())
            return 96;
        return original;
    }
}
