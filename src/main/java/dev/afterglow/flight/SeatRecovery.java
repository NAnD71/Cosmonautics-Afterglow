package dev.afterglow.flight;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/** Wait briefly for the original UUID, never select another seat or create a duplicate. */
@EventBusSubscriber(modid="afterglow")
public final class SeatRecovery {
    private record Pending(ResourceKey<Level> level, UUID vehicle, int until) {}
    private static final Map<MinecraftServer, Map<UUID, Pending>> QUEUES=new WeakHashMap<>();

    private SeatRecovery() {}

    public static void defer(ServerLevel target, ServerPlayer rider, UUID vehicle) {
        var server=target.getServer();
        QUEUES.computeIfAbsent(server, s->new HashMap<>()).put(rider.getUUID(),
                new Pending(target.dimension(),vehicle,server.getTickCount()+20));
    }

    @SubscribeEvent
    public static void retry(ServerTickEvent.Post event) {
        var server=event.getServer();
        var queue=QUEUES.get(server);
        if(queue==null || queue.isEmpty()) return;
        for(var entry:Map.copyOf(queue).entrySet()) {
            var rider=server.getPlayerList().getPlayer(entry.getKey());
            var pending=entry.getValue();
            if (rider!=null && rider.isAlive() && !rider.isPassenger() && !rider.isShiftKeyDown()
                    && rider.level().dimension().equals(pending.level()) && server.getTickCount()<=pending.until()) {
                var seat=rider.serverLevel().getEntity(pending.vehicle());
                if(seat==null) continue;
                if(seat.isAlive() && rider.distanceToSqr(seat)<144) rider.startRiding(seat,true);
            }
            queue.remove(entry.getKey(),pending);
        }
    }
}
