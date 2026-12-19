package dev.afterglow.mixin;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.logging.LogUtils;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** VSS 0.3.8 exports the entire biome registry, including unused dimensions. */
@Pseudo
@Mixin(targets="dev.xantha.vss.client.prediction.RustWorldgenDocument", remap=false)
abstract class VssSnapshotMixin {
    @Inject(method="create(Lcom/google/gson/JsonObject;Lcom/google/gson/JsonObject;Ldev/xantha/vss/client/prediction/ClientTerrainSampler;Ldev/xantha/vss/client/prediction/RustWorldgenDocument$SharedInputs;)Lcom/google/gson/JsonObject;", at=@At("RETURN"), cancellable=true, require=0, remap=false)
    private static void afterglow$biomes(CallbackInfoReturnable<JsonObject> ci) {
        JsonObject doc=ci.getReturnValue();
        if(doc==null || !doc.has("biomes")) return;
        JsonElement dimension=doc.get("vss_java_surface_dimension");
        LogUtils.getLogger().debug("VSS snapshot dimension {}", dimension);
        if(dimension==null || !dimension.isJsonPrimitive() || !"minecraft:overworld".equals(dimension.getAsString())) return;
        JsonElement biomes=doc.get("biomes").deepCopy();
        int changed=afterglow$normalize(biomes);
        if(changed==0) {
            LogUtils.getLogger().debug("VSS snapshot biome container {}",biomes.getClass().getSimpleName());
            return;
        }
        JsonObject copy=new JsonObject();
        doc.entrySet().forEach(e->copy.add(e.getKey(),e.getValue()));
        copy.add("biomes",biomes);
        ci.setReturnValue(copy);
        LogUtils.getLogger().info("Afterglow VSS native snapshot: default grass tint for {} Twilight biomes",changed);
    }

    private static int afterglow$normalize(JsonElement node) {
        int count=0;
        if(node.isJsonArray()) {
            for(JsonElement item:node.getAsJsonArray()) count+=afterglow$normalize(item);
        } else if(node.isJsonObject()) {
            JsonObject obj=node.getAsJsonObject();
            JsonElement tint=obj.get("grass_color_modifier");
            if(tint!=null && tint.isJsonPrimitive() && tint.getAsString().startsWith("twilightforest:")) {
                obj.remove("grass_color_modifier");
                count++;
            }
            for(var entry:obj.entrySet()) count+=afterglow$normalize(entry.getValue());
        }
        return count;
    }
}
