package dev.afterglow.flight;

import com.mojang.logging.LogUtils;
import dev.devce.rocketnautics.content.RocketDimensions;
import dev.devce.rocketnautics.content.orbit.DeepSpaceData;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;

/** Hint only. Do not reserve a slot, mutate the allocator or wait for chunk futures. */
final class LaunchPreloader {
    private static final int TTL = 85;
    private static final TicketType<Long> LAUNCH = TicketType.create("afterglow_launch", Long::compare, TTL);
    private final Map<Long,Integer> requested = new HashMap<>();
    private boolean disabled;

    void observe(ServerPlayer player, int tick) {
        if (disabled || !player.isPassenger() || (tick & 3) != 0) return;
        try {
            inspect(player, tick);
        } catch (RuntimeException | LinkageError ex) {
            disabled = true;
            LogUtils.getLogger().warn("Skipping launch preloading on this server", ex);
        }
    }

    private void inspect(ServerPlayer player, int tick) {
        var level = player.serverLevel();
        var plots = SubLevelContainer.getContainer(level);
        var seat = player.getVehicle().chunkPosition();
        if (plots == null || !plots.inBounds(seat)) return;
        var plot = plots.getPlot(seat);
        if (plot == null || !(plot.getSubLevel() instanceof ServerSubLevel ship) || ship.isRemoved()) return;
        double climb = ship.latestLinearVelocity.y;
        if (!(climb > 1)) return;
        var server = level.getServer();
        var data = DeepSpaceData.getInstance(server);
        var home = data.getUniverse().getPlanetByDimension(level.dimension());
        if (home == null || home.linkedDimension() == null ||
                !home.linkedDimension().allowedTransfer().allowToSpace()) return;
        double remaining = home.linkedDimension().transitionHeight() - ship.logicalPose().position().y;
        if (remaining <= 0 || remaining > Math.min(1500, climb*2.5)) return;
        var space = server.getLevel(RocketDimensions.DEEP_SPACE);
        if (space == null) return;
        requested.values().removeIf(t -> tick < t || tick - t >= TTL);
        if (requested.size() >= 4) return;

        // Cosmonautics 26.12.310 allocates the first free ID within a hull size class.
        // A race with another launch is harmless: only the original allocator owns the slot.
        int size = (int)(ship.boundingBox().size().length()/8 + 2);
        if (size < 2 || size > 256) return;
        int power = (int)Math.ceil(Math.log(size*4)/Math.log(2))-1;
        int id = 0;
        while (id < 64 && data.getInstance(power, id) != null) id++;
        if (id == 64) return;
        var corner = DeepSpaceData.getMinCornerForParameters(power, id);
        int half = 1 << power;
        var center = new ChunkPos(corner.x + half, corner.z + half);
        if (requested.putIfAbsent(center.toLong(),tick) != null) return;
        for (int x=-1; x<=1; x++) for (int z=-1; z<=1; z++) {
            var chunk = new ChunkPos(center.x+x, center.z+z);
            if (space.getWorldBorder().isWithinBounds(chunk))
                space.getChunkSource().addRegionTicket(LAUNCH,chunk,0,chunk.toLong());
        }
        LogUtils.getLogger().debug("Launch approach to {} in {} blocks", center, remaining);
    }
}
