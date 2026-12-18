package dev.afterglow.flight;

import com.mojang.logging.LogUtils;
import dev.devce.rocketnautics.content.RocketDimensions;
import dev.devce.rocketnautics.content.orbit.DeepSpaceData;
import dev.devce.rocketnautics.network.DeepSpacePositionPayload;
import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/** Initial orbit for a seated player. All later updates stay on Cosmonautics' own clock. */
public final class OrbitSync {
    private final LaunchPreloader launches = new LaunchPreloader();
    private final Set<ServerPlayer> sent = Collections.newSetFromMap(new WeakHashMap<>());

    public OrbitSync() {
        NeoForge.EVENT_BUS.addListener(this::afterTick);
    }

    private void afterTick(ServerTickEvent.Post event) {
        var server = event.getServer();
        for (var player : server.getPlayerList().getPlayers()) {
            if (player.level().dimension() != RocketDimensions.DEEP_SPACE) {
                sent.remove(player);
                launches.observe(player, server.getTickCount());
                continue;
            }
            if (sent.contains(player) || !player.isPassenger() || !player.isAlive()) continue;
            var data = DeepSpaceData.getInstance(server);
            var slot = data.getInstanceForPos(player.getBlockX(), player.getBlockZ());
            if (slot == null || slot.isCorrupted() || !slot.boundingBox().contains(player.position())
                    || slot.getPosition().getFrame() == null) continue;

            // Do not wake every other player sharing the slot or introduce a new protocol.
            sent.add(player);
            try {
                PacketDistributor.sendToPlayer(player,
                        DeepSpacePositionPayload.of(slot.getPosition(), data.getUniverse()));
                LogUtils.getLogger().debug("Sent initial orbit for instance {}", slot.getId());
            } catch (RuntimeException ex) {
                LogUtils.getLogger().warn("Initial orbit unavailable, retaining periodic sync", ex);
            }
        }
    }
}
