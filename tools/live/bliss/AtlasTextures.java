package dev.afterglowbliss.mixin;

import dev.devce.rocketnautics.client.DeepSpaceHandler;
import dev.devce.rocketnautics.client.PreparedTexture;
import it.unimi.dsi.fastutil.ints.Int2ObjectAVLTreeMap;
import it.unimi.dsi.fastutil.ints.IntObjectPair;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Use the planet texture already synchronized by Cosmonautics, including biome palettes. */
@Mixin(value=DeepSpaceHandler.class,remap=false)
public interface AtlasTextures {
    @Accessor("KNOWN_RENDER_DATA")
    static Int2ObjectAVLTreeMap<IntObjectPair<PreparedTexture>> afterglow$getTextures(){
        throw new AssertionError();
    }
}
