package dev.afterglowbliss;

import com.mojang.logging.LogUtils;
import dev.devce.rocketnautics.content.RocketDimensions;
import dev.devce.rocketnautics.content.orbit.DeepSpaceData;
import java.lang.ref.WeakReference;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/** Ask Cosmonautics to include the real orbit in its next ordinary sync, once per arrival.
 * Before boarding is complete the player may be outside the target instance's bounds. */
@EventBusSubscriber(modid="afterglow_bliss",value=Dist.CLIENT)
public final class FirstOrbit {
    private static WeakReference<ServerPlayer> sent=new WeakReference<>(null);

    @SubscribeEvent
    public static void afterTick(ServerTickEvent.Post event){
        var server=event.getServer();
        if(!server.isSingleplayer() || !BlissBridge.ENABLED)return;
        for(ServerPlayer p:server.getPlayerList().getPlayers()){
            if(!server.isSingleplayerOwner(p.getGameProfile()))continue;
            if(p.level().dimension()!=RocketDimensions.DEEP_SPACE){
                sent.clear();
                return;
            }
            if(!SeatView.usingBliss || sent.get()==p || !p.isPassenger())return;
            var instance=DeepSpaceData.getInstance(server).getInstanceForPos(p.getBlockX(),p.getBlockZ());
            if(instance==null || instance.isCorrupted() || !instance.boundingBox().contains(p.position()))return;
            instance.forceClientSync();
            sent=new WeakReference<>(p);
            LogUtils.getLogger().info("AFSKY requested initial orbit sync for {}",instance.getId());
            return;
        }
    }
}
