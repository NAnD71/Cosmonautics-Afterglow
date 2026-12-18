package dev.afterglow.checks;

import dev.afterglow.flight.PlotTransfer;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.ticks.SavedTick;
import net.minecraft.world.ticks.TickPriority;
import net.neoforged.neoforge.common.world.LevelChunkAuxiliaryLightManager;

/** Exercises the production converter with the real Minecraft and NeoForge readers. */
public final class PlotCheck {
    private static final String LIGHTS = "neoforge:aux_lights";

    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }

    private static ListTag ticks(String id, BlockPos pos) {
        var list = new ListTag();
        list.add(new SavedTick<>(id, pos, 37, TickPriority.HIGH).save(Function.identity()));
        return list;
    }

    private static List<SavedTick<String>> load(CompoundTag chunk, String key, BlockPos pos) {
        var output = new ArrayList<SavedTick<String>>();
        SavedTick.loadTickList(chunk.getList(key, Tag.TAG_COMPOUND), Optional::of, new ChunkPos(pos), output::add);
        return output;
    }

    private static CompoundTag mockPlot(BlockPos pos) {
        var plot = new CompoundTag();
        var root = new CompoundTag();
        var chunk = new CompoundTag();
        root.putBoolean("isLightOn", true);
        var entry = new CompoundTag();
        entry.putLong("pos", pos.asLong());
        entry.putByte("level", (byte) 13);
        var lights = new ListTag();
        lights.add(entry);
        root.put(LIGHTS, lights);

        PlotTransfer.moveLightData(root, chunk);
        check(root.isEmpty() && chunk.getBoolean("isLightOn"), "Root light settings not transferred");
        chunk.put("block_ticks", ticks("minecraft:redstone_lamp", pos));
        chunk.put("fluid_ticks", ticks("minecraft:water", pos));
        var opaque = new CompoundTag();
        opaque.putInt("x", 11);
        opaque.putLong("pos", 9000);
        opaque.putString("label", "opaque");
        chunk.put("neoforge:attachments", opaque);
        chunk.put("sections", opaque.copy());
        plot.put("0", chunk);

        // Next chunk has no lights. The previous light must not follow it.
        root.putBoolean("isLightOn", false);
        var dark = new CompoundTag();
        PlotTransfer.moveLightData(root, dark);
        check(!dark.contains(LIGHTS) && !dark.getBoolean("isLightOn"), "Cross-chunk light contamination");
        plot.put("1", dark);
        return plot;
    }

    private static void verify(BlockPos pos, Vec3i offset) {
        var original = mockPlot(pos);
        var snapshot = original.copy();
        var target = pos.offset(offset);
        var converted = PlotTransfer.shiftedChunks(original, offset);
        var chunk = converted.getCompound("0");
        for (String key : List.of("block_ticks", "fluid_ticks")) {
            List<SavedTick<String>> ticks = load(chunk, key, target);
            check(ticks.size() == 1, key + " rejected by the destination ChunkPos filter");
            var tick = ticks.getFirst();
            String id = key.equals("fluid_ticks") ? "minecraft:water" : "minecraft:redstone_lamp";
            check(tick.type().equals(id) && tick.pos().equals(target) && tick.delay() == 37
                    && tick.priority() == TickPriority.HIGH, "Changed tick " + tick);
            if (!new ChunkPos(pos).equals(new ChunkPos(target)))
                check(load(chunk, key, pos).isEmpty(), "Stale source tick after relocation");
        }

        // Deserialization only touches the light map. No LevelChunk or live registry is needed.
        var lighting = new LevelChunkAuxiliaryLightManager(null);
        lighting.deserializeNBT(null, chunk.getList(LIGHTS, Tag.TAG_COMPOUND));
        check(lighting.getLightAt(target) == 13, "Wrong light at destination");
        if (!pos.equals(target)) check(lighting.getLightAt(pos) == 0, "Stale source light");
        for (String key : List.of("neoforge:attachments", "sections"))
            check(chunk.get(key).equals(snapshot.getCompound("0").get(key)), "Changed opaque field " + key);
        check(original.equals(snapshot), "Input template mutated");
        check(original.get("1").equals(converted.get("1")), "Unrelated chunk modified");
        var reverse = new Vec3i(-offset.getX(), -offset.getY(), -offset.getZ());
        check(PlotTransfer.shiftedChunks(converted, reverse).equals(snapshot), "Round trip changed NBT");
    }

    public static void main(String[] args) {
        verify(new BlockPos(-345, 88, 506), new Vec3i(2048, -64, -8192));
        verify(new BlockPos(16, -64, -1), new Vec3i(-4096, 64, 4096));
        verify(new BlockPos(0, 0, 0), new Vec3i(0, 64, 0));
        verify(new BlockPos(-1, 319, -16), Vec3i.ZERO);
        System.out.println("PLOT_OK 4 offsets, 2 chunks, block/fluid SavedTick, auxiliary lights, "
                + "opaque attachments, immutable input and lossless reverse mapping");
    }
}

