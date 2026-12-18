package dev.afterglowbliss.mixin;

import com.mojang.blaze3d.shaders.Program;
import dev.afterglowbliss.HullShadow;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

@Mixin(value=Program.class,remap=false)
abstract class HullShadowSource {
    @ModifyArg(method="compileShaderInternal",at=@At(value="INVOKE",target="Lcom/mojang/blaze3d/preprocessor/GlslPreprocessor;process(Ljava/lang/String;)Ljava/util/List;"),index=0,require=0)
    private static String afterglow$hull(String s){
        return HullShadow.extend(s);
    }
}
