package dev.afterglow;

import dev.afterglow.flight.OrbitSync;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.AddReloadListenerEvent;

@Mod("afterglow")
public final class Afterglow {
    public Afterglow(IEventBus modBus, Dist dist) {
        modBus.addListener(CloudSea::register);
        if (ModList.get().isLoaded("rocketnautics")) modBus.addListener(dev.afterglow.flight.BeaconAssist::register);
        if (dist == Dist.DEDICATED_SERVER && ModList.get().isLoaded("rocketnautics")) new OrbitSync();
        var bus = NeoForge.EVENT_BUS;
        bus.addListener((AddReloadListenerEvent e) -> e.addListener(new BossCatalog()));
        bus.register(new Encounters());
        if(dist==Dist.DEDICATED_SERVER && ModList.get().isLoaded("vss"))bus.register(new TerrainWarmup());
    }
}
