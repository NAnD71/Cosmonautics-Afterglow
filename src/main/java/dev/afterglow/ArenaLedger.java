package dev.afterglow;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

/** One slot per dimension, structure start, and boss. A completed slot survives replacing the altar. */
final class ArenaLedger extends SavedData {
    private final Map<String,UUID> slots = new HashMap<>();
    private static final UUID WON = new UUID(0, 0);

    static ArenaLedger get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(new Factory<>(ArenaLedger::new, ArenaLedger::load), "afterglow_arenas");
    }

    boolean occupied(String slot) { return slots.containsKey(slot); }
    boolean owns(String slot, UUID id) { return id.equals(slots.get(slot)); }

    boolean tryStart(String slot, UUID id) {
        if (slots.putIfAbsent(slot, id) != null) return false;
        setDirty();
        return true;
    }

    boolean finish(String slot, UUID id, boolean won) {
        if (!slots.remove(slot, id)) return false;
        if (won) slots.put(slot, WON);
        setDirty();
        return true;
    }

    private static ArenaLedger load(CompoundTag tag, HolderLookup.Provider registries) {
        ArenaLedger ledger = new ArenaLedger();
        for (String k : tag.getAllKeys()) if (tag.hasUUID(k)) ledger.slots.put(k, tag.getUUID(k));
        return ledger;
    }

    @Override public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        slots.forEach(tag::putUUID);
        return tag;
    }
}
