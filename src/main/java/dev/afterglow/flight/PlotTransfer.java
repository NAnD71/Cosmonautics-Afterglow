package dev.afterglow.flight;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;

/** Coordinate conversions for the plot's storage grid, independent of ship pose. */
public final class PlotTransfer {
    private static final String LIGHTS = "neoforge:aux_lights";

    private PlotTransfer() {}

    /** Upstream adds minY after this call. Anchor both blocks and entities to
     * the start of the plot's middle section, even for odd section counts. */
    public static BlockPos sectionAnchor(BlockPos center, int sectionCount) {
        return center.atY(16 * (sectionCount / 2));
    }

    public static void moveLightData(CompoundTag root, CompoundTag chunk) {
        if (root == chunk) return;
        move(root, chunk, "isLightOn");
        move(root, chunk, LIGHTS);
    }

    private static void move(CompoundTag root, CompoundTag chunk, String key) {
        Tag value = root.get(key);
        if (value == null) return;
        chunk.put(key, value);
        root.remove(key);
    }

    public static CompoundTag shiftedChunks(CompoundTag source, Vec3i offset) {
        return shiftedChunks(source, offset, 0);
    }

    public static CompoundTag shiftedChunks(CompoundTag source, Vec3i offset, int sectionDelta) {
        if (Vec3i.ZERO.equals(offset) && sectionDelta == 0) return source;
        CompoundTag out = new CompoundTag();
        for (String key : source.getAllKeys()) {
            Tag value = source.get(key);
            if (value instanceof CompoundTag chunk) {
                // Avoid copying the block palette, BE data, or opaque mod attachments.
                CompoundTag copy = new CompoundTag();
                for (String field : chunk.getAllKeys()) copy.put(field, chunk.get(field));
                if (sectionDelta != 0) {
                    var sections = chunk.getCompound("sections");
                    var moved = new CompoundTag();
                    for (var index : sections.getAllKeys())
                        moved.put(Integer.toString(Integer.parseInt(index) + sectionDelta), sections.get(index));
                    copy.put("sections", moved);
                    // Heightmaps encode offsets relative to the old dimension floor.
                    // Omitting them invokes vanilla Heightmap.primeHeightmaps on load.
                    copy.remove("heightmaps");
                }
                shiftList(copy, "block_ticks", offset);
                shiftList(copy, "fluid_ticks", offset);
                shiftList(copy, LIGHTS, offset);
                out.put(key, copy);
            } else {
                out.put(key, value);
            }
        }
        return out;
    }

    private static void shiftList(CompoundTag chunk, String key, Vec3i offset) {
        var list = chunk.getList(key, Tag.TAG_COMPOUND);
        if (list.isEmpty()) return;
        var moved = list.copy();
        for (int i = 0; i < moved.size(); i++) {
            CompoundTag entry = moved.getCompound(i);
            if (LIGHTS.equals(key)) {
                if (entry.contains("pos", Tag.TAG_LONG))
                    entry.putLong("pos", BlockPos.of(entry.getLong("pos")).offset(offset).asLong());
            } else if (entry.contains("x", Tag.TAG_INT) && entry.contains("y", Tag.TAG_INT)
                    && entry.contains("z", Tag.TAG_INT)) {
                entry.putInt("x", entry.getInt("x") + offset.getX());
                entry.putInt("y", entry.getInt("y") + offset.getY());
                entry.putInt("z", entry.getInt("z") + offset.getZ());
            }
        }
        chunk.put(key, moved);
    }
}
