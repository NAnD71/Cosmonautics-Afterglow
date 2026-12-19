package dev.afterglow.flight;

import com.mojang.logging.LogUtils;
import dev.devce.rocketnautics.api.orbit.DeepSpaceHelper;
import dev.devce.rocketnautics.content.RocketDimensions;
import dev.devce.rocketnautics.content.orbit.DeepSpaceInstance;
import dev.devce.rocketnautics.content.orbit.universe.CubePlanet;
import dev.devce.rocketnautics.content.orbit.universe.DeepSpacePosition;
import dev.devce.rocketnautics.content.orbit.universe.UniverseLoader;
import java.util.ArrayDeque;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ChunkPos;
import org.slf4j.Logger;

/** Optional server hook. Only a transformed Cosmonautics instance calls this class. */
public final class ApproachPreloader {
    private static final Logger LOG = LogUtils.getLogger();
    private static final int TTL = 90;
    private static final TicketType<Long> APPROACH =
            TicketType.create("afterglow_approach", Long::compare, TTL);
    private static final Map<MinecraftServer, Budget> BUDGETS = new WeakHashMap<>();

    private ApproachPreloader() {}

    public static void observe(MinecraftServer server, Object source) {
        if (!server.isSameThread()) return;
        Budget budget = BUDGETS.computeIfAbsent(server, ignored -> new Budget());
        if (budget.disabled) return;
        try {
            inspect(server, (DeepSpaceInstance) source, budget);
        } catch (LinkageError incompatible) {
            budget.disabled = true;
            LOG.warn("Afterglow prefetch disabled for this server: incompatible flight API", incompatible);
        } catch (RuntimeException badOrbit) {
            // Forecasting an invalid future orbit must never cancel the real flight.
            if (!budget.warned) {
                budget.warned = true;
                LOG.warn("Skipped a Cosmonautics landing forecast", badOrbit);
            }
        }
    }

    private static void inspect(MinecraftServer server, DeepSpaceInstance instance, Budget budget) {
        int tick = server.getTickCount();
        if (((tick + instance.getId()) & 3L) != 0) return;
        ServerLevel space = server.getLevel(RocketDimensions.DEEP_SPACE);
        if (space == null) return;
        var passenger = space.players().stream().filter(p -> instance.boundingBox().contains(p.position()))
                .findFirst().orElse(null);
        if (passenger == null) return;
        DeepSpacePosition orbit = instance.getPosition();
        var universe = UniverseLoader.INSTANCE.getLoaded();
        var id = universe.getIDByFrameName(orbit.getFrame().getName());
        if (id.isEmpty()) return;
        CubePlanet planet = universe.getPlanetById(id.getAsInt());
        if (planet == null || planet.orekitFrame() != orbit.getFrame()) return;
        var link = planet.linkedDimension();
        if (link == null || !link.allowedTransfer().allowToDimension()) return;
        boolean sphere = DeepSpaceHelper.isSphereShape();
        if (!ApproachTrajectory.mayIntersect(orbit, planet, sphere)) return;
        ServerLevel target = server.getLevel(link.key());
        if (target == null || target == space || !budget.mayPredict(tick)) return;

        int step = ApproachTrajectory.predict(orbit, planet, sphere);
        if (step < 0) return;
        var arrival = DeepSpaceHelper.getDateByTicks(
                orbit.getLocalUniverseTicks() + (long) step * orbit.getTimescale());
        var destination = DeepSpaceHelper.globalPositionToLocalPositionAndRotation(
                orbit.getPVCoords(arrival), planet, target);
        RegionRoute.apply(instance,target,destination.left(),false);
        // SpaceTransitionHandler adds the rotated offset of each passenger to the
        // instance origin. Center the single bounded request on an actual passenger.
        var offset = passenger.position().subtract(instance.boundingBox().getCenter());
        var rotated = destination.right().transform(offset.toVector3f());
        var projected = destination.left().add(rotated.x(), 0, rotated.z());
        if (!Double.isFinite(projected.x) || !Double.isFinite(projected.z)
                || !target.getWorldBorder().isWithinBounds(projected.x, projected.z)) return;
        var center = new ChunkPos(Mth.floor(projected.x) >> 4, Mth.floor(projected.z) >> 4);
        if (!budget.reserve(tick, instance.getId(), center)) return;
        LOG.debug("Approach to {} at {} in {} ticks", link.key().location(), center, step + 1);
        // Distance zero requests FULL only. Let vanilla schedule generation and expire
        // the tickets. Never block on a chunk future or force entity ticking.
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                var chunk = new ChunkPos(center.x + dx, center.z + dz);
                if (target.getWorldBorder().isWithinBounds(chunk))
                    target.getChunkSource().addRegionTicket(APPROACH, chunk, 0, chunk.toLong());
            }
        }
    }

    private record Request(int tick, long instance, ChunkPos center) {}

    /** No level/server references in values. At most four 3x3 requests per ticket lifetime. */
    private static final class Budget {
        private final ArrayDeque<Request> recent = new ArrayDeque<>();
        private int tick, predictions;
        private boolean disabled, warned;

        boolean mayPredict(int now) {
            if (tick != now) {
                tick = now;
                predictions = 0;
            }
            while (!recent.isEmpty() && now - recent.getFirst().tick() > TTL) recent.removeFirst();
            return recent.size() < 4 && ++predictions <= 3;
        }

        boolean reserve(int now, long id, ChunkPos center) {
            for (Request previous : recent) {
                if (previous.instance() == id && (previous.center().equals(center)
                        || now - previous.tick() < 16)) return false;
            }
            recent.addLast(new Request(now, id, center));
            return true;
        }
    }
}
