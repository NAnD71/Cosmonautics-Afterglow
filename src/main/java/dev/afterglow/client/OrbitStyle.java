package dev.afterglow.client;

import com.google.gson.JsonObject;
import net.minecraft.util.GsonHelper;

/** Stable IDs shared by the standard sky and optional post-Iris renderer. */
public final class OrbitStyle {
    private OrbitStyle() {}

    public static int read(JsonObject profile) {
        return switch (GsonHelper.getAsString(profile, "relief", "atlas")) {
            case "ocean" -> 1;
            case "volcanic" -> 2;
            case "forest" -> 3;
            default -> 0; // Keep user atlases unchanged unless they opt in.
        };
    }
}
