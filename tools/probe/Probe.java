package dev.afterglowprobe;

import java.nio.file.Files;
import java.nio.file.Path;
import net.minecraft.Util;
import net.minecraft.commands.Commands;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.WorldLoader;
import net.minecraft.server.packs.repository.ServerPacksSource;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.level.validation.DirectoryValidator;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.data.event.GatherDataEvent;
import net.neoforged.neoforge.registries.RegistryManager;

@Mod("afterglow_probe")
public final class Probe {
    public Probe(IEventBus bus) {
        bus.addListener(this::verify);
    }

    private void verify(GatherDataEvent event) {
        // DataGen normally leaves the game event bus paused. Start it for the
        // real AddReloadListenerEvent listeners registered by the tested mod.
        RegistryManager.initDataMaps();
        NeoForge.EVENT_BUS.start();
        var packs = ServerPacksSource.createPackRepository(Path.of("datapacks"), new DirectoryValidator(path -> false));
        var config = new WorldLoader.InitConfig(
            new WorldLoader.PackConfig(packs, WorldDataConfiguration.DEFAULT, false, true),
            Commands.CommandSelection.DEDICATED, 4);
        var result = WorldLoader.<String, String>load(config, context -> {
            var dimensions = WorldPresets.createNormalWorldDimensions(context.datapackWorldgen())
                .bake(context.datapackDimensions().registryOrThrow(Registries.LEVEL_STEM));
            return new WorldLoader.DataLoadOutput<>("Packs " + packs.getSelectedIds(), dimensions.dimensionsRegistryAccess());
        }, (manager, resources, layers, info) -> {
            try (manager) {
                var registry = layers.compositeAccess();
                var report = info + "\nDimensions " + registry.registryOrThrow(Registries.LEVEL_STEM).keySet();
                if (Files.isRegularFile(Path.of("datapacks/example.zip"))) {
                    if (!packs.getSelectedIds().contains("file/example.zip")) {
                        throw new IllegalStateException("The example datapack was not selected");
                    }
                    report += ExampleChecks.run(manager, resources, registry);
                }
                return report;
            } catch (Exception ex) {
                throw new IllegalStateException("World validation failed", ex);
            }
        }, Util.backgroundExecutor(), Runnable::run).join();
        try {
            Files.writeString(Path.of("world-checks.txt"), result + "\n");
        } catch (java.io.IOException ex) {
            throw new java.io.UncheckedIOException(ex);
        }
    }
}
