package dev.afterglowprobe;

import java.lang.reflect.Method;
import java.nio.file.Path;
import java.util.IntSummaryStatistics;
import java.util.Arrays;
import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.ReloadableServerResources;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.datafix.DataFixers;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;
import net.minecraft.world.level.storage.LevelStorageSource;
import net.minecraft.world.level.storage.loot.LootTable;
import net.neoforged.fml.ModList;

/** Verification mod, loaded only by the offline probe. No dependency on the upstream flight mod. */
final class ExampleChecks {
    private static final long SEED = 656L;
    private static ResourceLocation id(String name) {
        return ResourceLocation.fromNamespaceAndPath("afterglow", name);
    }

    private static void require(boolean valid, String message) {
        if (!valid) throw new IllegalStateException(message);
    }

    private static Method method(Class<?> type, String name, Class<?>... args) throws ReflectiveOperationException {
        Method method = type.getDeclaredMethod(name, args);
        method.setAccessible(true);
        return method;
    }

    static String run(ResourceManager manager, ReloadableServerResources resources, RegistryAccess registry) throws Exception {
        var report = new StringBuilder();
        if (ModList.get().isLoaded("rocketnautics")) checkFlight(report);
        var field = Class.forName("dev.afterglow.BossCatalog").getDeclaredField("rules");
        field.setAccessible(true);
        var bosses = (Map<?, ?>) field.get(null);
        var boss = bosses.get(id("zenith_warden"));
        require(boss != null, "Reload failed to register zenith_warden");
        var altar = (Block) method(boss.getClass(), "altar").invoke(boss);
        var reward = (ResourceLocation) method(boss.getClass(), "loot").invoke(boss);
        var location = (ResourceLocation) method(boss.getClass(), "structure").invoke(boss);
        var dimension = (ResourceLocation) method(boss.getClass(), "dimension").invoke(boss);
        require(id("verdigris").equals(dimension), "Encounter has the wrong dimension");
        var table = resources.fullRegistries().getLootTable(ResourceKey.create(Registries.LOOT_TABLE, reward));
        require(table != LootTable.EMPTY, "Missing or invalid loot table " + reward);
        report.append("\nBoss catalog ").append(bosses.keySet()).append(", loot table ").append(reward);
        checkLedger(registry);
        report.append("\nArena ledger: busy, aborted, retry, stale UUID, completed and reloaded states verified");

        for (var key : new ResourceLocation[]{dimension, id("cinnabar")}) {
            var stem = registry.registryOrThrow(Registries.LEVEL_STEM).getOptional(key).orElseThrow();
            var type = stem.type().value();
            var heights = LevelHeightAccessor.create(type.minY(), type.height());
            var gen = (NoiseBasedChunkGenerator) stem.generator();
            var random = RandomState.create(gen.generatorSettings().value(),
                    registry.registryOrThrow(Registries.NOISE).asLookup(), SEED);
            var samples = new IntSummaryStatistics();
            for (int x = -4; x <= 4; x++) {
                for (int z = -4; z <= 4; z++) {
                    samples.accept(gen.getFirstOccupiedHeight(x * 48, z * 48, Heightmap.Types.OCEAN_FLOOR_WG, heights, random));
                }
            }
            require(samples.getMax() > samples.getMin(), "Flat or missing terrain in " + key);
            require(samples.getMin() >= type.minY() && samples.getMax() < type.minY() + type.height(), "Out of range terrain " + key);
            report.append("\n").append(key).append(" 81 solid-column heights at seed ").append(SEED)
                .append(": ").append(samples.getMin()).append("..").append(samples.getMax());
            if (!key.equals(dimension)) continue;

            try (var access = LevelStorageSource.createDefault(Path.of("sandbox")).createAccess("test-world")) {
                var templates = new StructureTemplateManager(manager, access, DataFixers.getDataFixer(),
                        BuiltInRegistries.BLOCK.asLookup());
                var template = templates.get(location).orElseThrow();
                var found = template.filterBlocks(BlockPos.ZERO, new StructurePlaceSettings(), altar);
                require(found.size() == 1, "Expected exactly one altar, found " + found.size());
                var structure = registry.registryOrThrow(Registries.STRUCTURE).getOptional(location).orElseThrow();
                var spread = registry.registryOrThrow(Registries.STRUCTURE_SET).getOptional(location).orElseThrow();
                require(spread.structures().stream().anyMatch(e -> e.structure().value() == structure), "Structure set is not linked");
                var placement = (RandomSpreadStructurePlacement) spread.placement();
                var chunk = placement.getPotentialStructureChunk(SEED, 0, 0);
                var start = structure.generate(registry, gen, gen.getBiomeSource(), random, templates,
                        SEED, chunk, 0, heights, structure.biomes()::contains);
                require(start.isValid() && !start.getPieces().isEmpty(), "Cannot generate the observatory in " + chunk);
                report.append("\n").append(location).append(" start ").append(chunk).append(", ")
                    .append(start.getPieces().size()).append(" piece(s), template ").append(template.getSize())
                    .append(", altar ").append(found.getFirst().pos());
            }
        }
        return report.toString();
    }

    private static Object property(Object receiver, String name) throws ReflectiveOperationException {
        return receiver.getClass().getMethod(name).invoke(receiver);
    }

    private static void checkFlight(StringBuilder report) throws ReflectiveOperationException {
        String root = "dev.devce.rocketnautics.";
        var loader = Class.forName(root + "content.orbit.universe.UniverseLoader");
        var universe = property(loader.getField("INSTANCE").get(null), "getLoaded");
        var planets = (Collection<?>) property(universe, "getPlanets");
        report.append("\nCosmonautics: ").append(planets.size()).append(" bodies");
        Object decoded;
        var buf = new FriendlyByteBuf(Unpooled.buffer());
        try {
            universe.getClass().getMethod("write", FriendlyByteBuf.class).invoke(universe, buf);
            decoded = universe.getClass().getMethod("read", FriendlyByteBuf.class).invoke(null, buf);
            require(!buf.isReadable(), "Universe synchronization left unread bytes");
            require(((Collection<?>) property(decoded, "getPlanets")).size() == planets.size(), "Body count changed after sync");
        } finally {
            buf.release();
        }
        var physics = Class.forName("dev.ryanhcode.sable.physics.config.dimension_physics.DimensionPhysicsData")
                .getDeclaredField("DIMENSION_PHYSICS_DATA");
        physics.setAccessible(true);
        for (String name : new String[]{"verdigris", "cinnabar"}) {
            var key = ResourceKey.create(Registries.DIMENSION, id(name));
            var data = ((Map<?, ?>) physics.get(null)).get(key);
            require(data != null, "Sable physics missing for " + key);
            report.append("\n").append(key.location()).append(" Sable gravity ")
                    .append(((Optional<?>) property(data, "baseGravity")).orElseThrow());
            for (var world : new Object[]{universe, decoded}) {
                var body = world.getClass().getMethod("getPlanetByDimension", ResourceKey.class).invoke(world, key);
                require(body != null, "Missing orbital body for " + key);
                var dimension = property(body, "linkedDimension");
                var directions = property(dimension, "allowedTransfer");
                require((boolean) property(directions, "allowToSpace") && (boolean) property(directions, "allowToDimension"),
                        "Expected two-way travel for " + key);
                require(name.equals(property(property(body, "orekitFrame"), "getName")), "Wrong frame for " + key);
                if (world == decoded) report.append(", round-trip codec verified, transfer altitude ")
                        .append(property(dimension, "transitionHeight"));
            }
        }
        // Request class transformation without initializing any GL state.
        for (String name : new String[]{"content.orbit.DeepSpaceInstance", "client.DeepSpaceHandler",
                "client.SkyHandler", "RocketNauticsClient", "content.physics.SpaceTransitionHandler",
                "dev.egg.SubLevelTemplate", "dev.egg.SubLevelWarper"}) {
            var target = Class.forName(name.startsWith("dev.") ? name : root + name, false, ExampleChecks.class.getClassLoader());
            long hooks = Arrays.stream(target.getDeclaredMethods()).filter(m -> m.getName().contains("afterglow$")).count();
            require(hooks > 0, "No Afterglow callbacks merged into " + name);
            report.append("\nTransformed ").append(name).append(" with ").append(hooks).append(" Afterglow callbacks");
        }
    }

    private static void checkLedger(HolderLookup.Provider registries) throws ReflectiveOperationException {
        var type = Class.forName("dev.afterglow.ArenaLedger");
        var constructor = type.getDeclaredConstructor();
        constructor.setAccessible(true);
        var occupied = method(type, "occupied", String.class);
        var owns = method(type, "owns", String.class, UUID.class);
        var begin = method(type, "tryStart", String.class, UUID.class);
        var finish = method(type, "finish", String.class, UUID.class, boolean.class);
        var save = method(type, "save", CompoundTag.class, HolderLookup.Provider.class);
        var load = method(type, "load", CompoundTag.class, HolderLookup.Provider.class);
        var room = "afterglow:zenith_warden@1";
        var a = new UUID(1, 2);
        var b = new UUID(3, 4);
        Object ledger = constructor.newInstance();
        require((boolean) begin.invoke(ledger, room, a), "First encounter should be allowed");
        require(!(boolean) begin.invoke(ledger, room, b), "Duplicate encounter was allowed");
        require((boolean) owns.invoke(ledger, room, a), "Duplicate encounter replaced the original");
        require(!(boolean) finish.invoke(ledger, room, b, true), "Foreign UUID gave a reward");
        require((boolean) finish.invoke(ledger, room, a, false), "Abort failed");
        require((boolean) begin.invoke(ledger, room, b), "Retry after abort failed");
        var active = save.invoke(ledger, new CompoundTag(), registries);
        ledger = load.invoke(null, active, registries);
        require((boolean) owns.invoke(ledger, room, b), "Active UUID did not survive NBT round trip");
        require((boolean) finish.invoke(ledger, room, b, true), "Victory could not be recorded");
        var complete = save.invoke(ledger, new CompoundTag(), registries);
        ledger = load.invoke(null, complete, registries);
        require((boolean) occupied.invoke(ledger, room), "Completed slot was lost");
        require(!(boolean) finish.invoke(ledger, room, b, true), "Duplicate reward allowed");
        require(!(boolean) begin.invoke(ledger, room, a), "Completed arena can be farmed");
        require((boolean) begin.invoke(ledger, room + "0", a), "Distinct arenas were conflated");
    }
}
