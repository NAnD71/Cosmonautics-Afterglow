package dev.afterglowbliss.mixin;

import dev.afterglowbliss.HullShadow;
import net.minecraft.client.renderer.ShaderInstance;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value=ShaderInstance.class,priority=950,remap=false)
abstract class HullShadowUniforms {
    @Shadow public abstract String getName();
    @Shadow public abstract int getId();
    @Inject(method="apply",at=@At("RETURN"))
    private void afterglow$bind(CallbackInfo ci){
        if("endfield_npr:npr_character".equals(getName()) || "endfield_npr:npr_outline".equals(getName()))
            HullShadow.bind(getId());
    }
}
