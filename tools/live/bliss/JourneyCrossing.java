package dev.afterglowbliss.mixin;

import dev.afterglowbliss.SeatView;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Keep existing global JourneyMap preferences on a same-connection seat transfer.
 * Dimension, waypoint, tile and chunk monitors still follow JourneyMap.reset().
 */
@Pseudo
@Mixin(targets="journeymap.client.JourneymapClient",remap=false)
abstract class JourneyCrossing {
    @Inject(method="loadConfigProperties()V",at=@At("HEAD"),require=0,cancellable=true)
    private void afterglow$keepPreferences(CallbackInfo ci){
        var mc=Minecraft.getInstance();
        if(mc.level!=null && mc.getConnection()!=null && SeatView.crossing(mc.getConnection())){
            com.mojang.logging.LogUtils.getLogger().info("Afterglow retained JourneyMap preferences during seat transfer");
            ci.cancel();
        }
    }
}
