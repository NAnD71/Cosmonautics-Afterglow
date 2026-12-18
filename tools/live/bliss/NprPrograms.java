package dev.afterglowbliss.mixin;

import com.mojang.logging.LogUtils;
import java.util.ArrayList;
import java.util.Collection;
import net.minecraft.client.renderer.ShaderInstance;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * Endfield's two passes share npr_character.fsh. They own both render targets
 * (fragColor and fragReceiver) and the binding points for NprDrawBlock and
 * NprRainBlock. Keep their linked programs and resource reloads intact.
 * Veil's optional vanilla dynamic-buffer rewrite cannot round-trip this GLSL.
 */
@Mixin(targets="foundry.veil.impl.client.render.dynamicbuffer.VanillaShaderCompiler",remap=false)
abstract class NprPrograms {
    @ModifyVariable(method="reload",at=@At("HEAD"),argsOnly=true)
    private Collection<ShaderInstance> afterglow$preserveNpr(Collection<ShaderInstance> shaders){
        ArrayList<ShaderInstance> queue=new ArrayList<>(shaders);
        queue.removeIf(shader -> "endfield_npr:npr_character".equals(shader.getName())
                              || "endfield_npr:npr_outline".equals(shader.getName()));
        if(queue.size()==shaders.size())return shaders;
        LogUtils.getLogger().info("AFNPR kept {} native NPR programs, {} shaders in Veil recompile queue",
                shaders.size()-queue.size(),queue.size());
        return queue;
    }
}
