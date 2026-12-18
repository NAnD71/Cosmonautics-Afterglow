package dev.afterglow;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.Registry;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.registries.DataPackRegistryEvent;

/** Optional dimension-keyed weather profiles. Synced by NeoForge with the world registries. */
public record CloudSea(boolean enabled, float height, float start, float end, float coverage,
                       float scale, float wind, int lit, int shade) {
    public static final ResourceKey<Registry<CloudSea>> KEY =
            ResourceKey.createRegistryKey(ResourceLocation.fromNamespaceAndPath("afterglow","cloud_seas"));
    public static final CloudSea DEFAULT = new CloudSea(true, 340, 1000, 1750, .55f,
            1600, 2, 0xECF5FF, 0x526888);
    public static final CloudSea CLEAR = new CloudSea(false, 340, 1000, 1750, 0, 1600, 0, 0, 0);
    private static final Codec<Integer> RGB = Codec.STRING.comapFlatMap(
            text -> text.matches("#[A-Fa-f0-9]{6}") ? DataResult.success(Integer.parseInt(text.substring(1),16))
                    : DataResult.error(() -> "Cloud colors must use #RRGGBB"),
            value -> String.format("#%06X",value));
    private static final Codec<Float> ALTITUDE = Codec.floatRange(-1024, 1000000);
    private static final Codec<CloudSea> CODEC = RecordCodecBuilder.<CloudSea>create(b -> b.group(
            Codec.BOOL.optionalFieldOf("enabled",true).forGetter(CloudSea::enabled),
            ALTITUDE.optionalFieldOf("height",DEFAULT.height).forGetter(CloudSea::height),
            ALTITUDE.optionalFieldOf("fade_start",DEFAULT.start).forGetter(CloudSea::start),
            ALTITUDE.optionalFieldOf("fade_end",DEFAULT.end).forGetter(CloudSea::end),
            Codec.floatRange(0,1).optionalFieldOf("coverage",DEFAULT.coverage).forGetter(CloudSea::coverage),
            Codec.floatRange(200,20000).optionalFieldOf("scale",DEFAULT.scale).forGetter(CloudSea::scale),
            Codec.floatRange(-100,100).optionalFieldOf("wind",DEFAULT.wind).forGetter(CloudSea::wind),
            RGB.optionalFieldOf("lit",DEFAULT.lit).forGetter(CloudSea::lit),
            RGB.optionalFieldOf("shade",DEFAULT.shade).forGetter(CloudSea::shade)
    ).apply(b,CloudSea::new)).validate(s -> s.height < s.start && s.start < s.end
            ? DataResult.success(s) : DataResult.error(() -> "Expected height < fade_start < fade_end"));

    static void register(DataPackRegistryEvent.NewRegistry event) {
        event.dataPackRegistry(KEY, CODEC, CODEC);
    }

    public static CloudSea lookup(Level world) {
        var registry = world.registryAccess().registry(KEY).orElse(null);
        return registry == null ? null : registry.get(world.dimension().location());
    }

    public float blend(double y) {
        float t = (float)Math.clamp((y - start)/(end - start), 0., 1.);
        return t*t*(3-2*t);
    }
}
