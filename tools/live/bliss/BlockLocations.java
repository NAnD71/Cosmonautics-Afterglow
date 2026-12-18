package dev.afterglowbliss.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.mojang.blaze3d.shaders.Uniform;
import com.mojang.logging.LogUtils;
import dev.afterglowbliss.BlockUniformView;
import java.util.Map;
import net.minecraft.client.renderer.ShaderInstance;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;

/** Veil's extra uniform discovery runs inside updateLocations, including on relink. */
@Mixin(value=ShaderInstance.class,remap=false)
abstract class BlockLocations {
    @Shadow @Final @Mutable private Map<String,Uniform> uniformMap;
    @Shadow public abstract String getName();
    @Shadow public abstract int getId();

    @WrapMethod(method="updateLocations")
    private void afterglow$blockLocations(Operation<Void> original){
        String name=getName();
        int program=getId();
        boolean irisHand=program>0 && name!=null && name.startsWith("hand_")
                && (Object)this instanceof net.irisshaders.iris.pipeline.programs.ExtendedShader;
        if(!irisHand && !BlockUniformView.applies(name,program)){
            original.call();
            return;
        }
        Map<String,Uniform> saved=uniformMap;
        BlockUniformView view=new BlockUniformView(saved,program,irisHand);
        uniformMap=view;
        try {
            original.call();
        } finally {
            uniformMap=saved;
        }
        if(view.blockMembers()>0)
            LogUtils.getLogger().info("AFNPR {} kept {} active members in GPU uniform blocks",name,view.blockMembers());
        if(view.irisOwned())
            LogUtils.getLogger().info("AFNPR {} uses Iris per-frame isRightHanded",name);
    }
}
