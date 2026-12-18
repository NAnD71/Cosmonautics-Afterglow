package dev.afterglow.client;

import com.mojang.logging.LogUtils;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;
import net.neoforged.fml.ModList;

/** Client only. Never change the user's pack, selected shader, or Iris configuration. */
public final class ShaderCompat {
    private static final String MODE = System.getProperty("afterglow.shaders", "split").trim().toLowerCase(Locale.ROOT);
    private static final Set<String> ISOLATED = Arrays.stream(System.getProperty("afterglow.spaceDimensions",
            "rocketnautics:deep_space,afterglow:verdigris,afterglow:cinnabar").split(","))
            .map(String::trim).filter(s -> !s.isBlank()).collect(Collectors.toUnmodifiableSet());

    private ShaderCompat() {}

    // Only called by the factory for a new dimension. Iris owns destruction and
    // recreation of pipelines and restores the chosen pack on the next transition.
    public static Object pipeline(Object dimension) {
        if (!"split".equals(MODE) || dimension == null || !ISOLATED.contains(dimension.toString())) return null;
        try {
            Class<?> pipeline = Class.forName("net.irisshaders.iris.pipeline.VanillaRenderingPipeline",
                    true, dimension.getClass().getClassLoader());
            return pipeline.getConstructor().newInstance();
        } catch (ReflectiveOperationException | LinkageError | RuntimeException incompatible) {
            LogUtils.getLogger().warn("Keeping the Iris pipeline for {}", dimension, incompatible);
            return null;
        }
    }

    private static final class Status {
        static final boolean PRESENT = ModList.get().isLoaded("iris");
        static boolean broken;
        static Method active, shadow;
        static Object api;
        static boolean external() {
            if (!PRESENT) return false;
            if (broken) return true;
            try {
                if (api == null) {
                    Class<?> type = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
                    active = type.getMethod("isShaderPackInUse");
                    shadow = type.getMethod("isRenderingShadowPass");
                    api = type.getMethod("getInstance").invoke(null);
                }
                // Never cache these answers across toggles or dimension changes.
                return Boolean.TRUE.equals(active.invoke(api)) || Boolean.TRUE.equals(shadow.invoke(api));
            } catch (ReflectiveOperationException | RuntimeException | LinkageError incompatible) {
                broken = true;
                LogUtils.getLogger().warn("Iris status unavailable, disabling optional sky and framebuffer effects", incompatible);
                return true;
            }
        }
    }

    public static boolean allowEffects() {
        return !"off".equals(MODE) && !Status.external();
    }
}
