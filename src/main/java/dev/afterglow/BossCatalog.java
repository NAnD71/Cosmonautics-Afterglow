package dev.afterglow;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.logging.LogUtils;
import java.util.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.util.GsonHelper;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

final class BossCatalog extends SimpleJsonResourceReloadListener {
    record Pulse(int interval, float radius, float damage, float enrage) {}
    record Boss(ResourceLocation id, ResourceLocation dimension, ResourceLocation structure, Block altar,
                ResourceLocation entity, String name, float health, float damage, float armor, float scale,
                Map<EquipmentSlot, Item> equipment, Pulse pulse, Block reward, ResourceLocation loot) {}

    static volatile Map<ResourceLocation, Boss> rules = Map.of();

    BossCatalog() {
        super(new Gson(), "afterglow/bosses");
    }

    private static ResourceLocation key(JsonObject obj, String name) {
        return ResourceLocation.parse(GsonHelper.getAsString(obj, name));
    }

    private static float number(JsonObject obj, String field, float min, float max) {
        float value = GsonHelper.getAsFloat(obj, field);
        if (!Float.isFinite(value) || value < min || value > max)
            throw new IllegalArgumentException(field + " outside [" + min + ", " + max + "]");
        return value;
    }

    static Boss parse(ResourceLocation id, JsonObject json) {
        var altar = BuiltInRegistries.BLOCK.getOptional(key(json, "altar")).orElseThrow();
        // Never let a datapack replace an existing container or a machine.
        if (altar.defaultBlockState().hasBlockEntity() || altar.defaultBlockState().isAir())
            throw new IllegalArgumentException("altar cannot be air or a block entity");
        var entity = key(json, "entity");
        if (!BuiltInRegistries.ENTITY_TYPE.containsKey(entity)) throw new IllegalArgumentException("Unknown entity " + entity);
        var gear = new EnumMap<EquipmentSlot, Item>(EquipmentSlot.class);
        GsonHelper.getAsJsonObject(json, "equipment", new JsonObject()).entrySet().forEach(entry -> {
            var slot = EquipmentSlot.byName(entry.getKey());
            var item = BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse(entry.getValue().getAsString())).orElseThrow();
            gear.put(slot, item);
        });
        var reward = GsonHelper.getAsJsonObject(json, "reward");
        var block = BuiltInRegistries.BLOCK.getOptional(key(reward, "block")).orElseThrow();
        if (block != Blocks.CHEST && block != Blocks.BARREL && block != Blocks.TRAPPED_CHEST)
            throw new IllegalArgumentException("reward.block must be a chest, trapped_chest or barrel");
        var pulse = GsonHelper.getAsJsonObject(json, "pulse");
        float ticks = number(pulse, "interval", 60, 12000);
        if (ticks != (int) ticks) throw new IllegalArgumentException("interval must be an integer");
        return new Boss(id, key(json,"dimension"), key(json,"structure"), altar, entity,
                GsonHelper.getAsString(json,"name"), number(json,"health",1,1024),
                number(json,"damage",0,128), number(json,"armor",0,30), number(json,"scale",0.25f,4),
                Map.copyOf(gear), new Pulse((int) ticks, number(pulse,"radius",1,24),
                number(pulse,"damage",0,100), number(pulse,"enrage_at",0,1)), block, key(reward,"loot_table"));
    }

    @Override
    protected void apply(Map<ResourceLocation, JsonElement> input, ResourceManager manager, ProfilerFiller profiler) {
        // A malformed pack must not silently disable unrelated encounters. Resolve collisions deterministically.
        Map<ResourceLocation,Boss> loaded = new LinkedHashMap<>();
        for (var id : new TreeSet<>(input.keySet())) {
            try {
                Boss b = parse(id, input.get(id).getAsJsonObject());
                for (Boss prev : loaded.values()) {
                    if (prev.dimension.equals(b.dimension) && prev.structure.equals(b.structure) && prev.altar == b.altar)
                        throw new IllegalArgumentException("Same altar and structure as " + prev.id);
                }
                loaded.put(id, b);
            } catch (RuntimeException ex) {
                LogUtils.getLogger().error("Invalid Afterglow boss {}. Skipping this entry.", id, ex);
            }
        }
        rules = Collections.unmodifiableMap(loaded);
        LogUtils.getLogger().info("Afterglow encounters loaded: {}", rules.keySet());
    }
}
