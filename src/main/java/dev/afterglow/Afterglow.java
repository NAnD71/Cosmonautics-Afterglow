package dev.afterglow;

import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.AddReloadListenerEvent;

@Mod("afterglow")
public final class Afterglow {
    public Afterglow() {
        var bus = NeoForge.EVENT_BUS;
        bus.addListener((AddReloadListenerEvent e) -> e.addListener(new BossCatalog()));
        bus.register(new Encounters());
    }
}
