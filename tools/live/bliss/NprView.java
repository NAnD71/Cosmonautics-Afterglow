package dev.afterglowbliss.mixin;

import org.joml.Matrix3f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.gen.Accessor;

/** NprRenderer includes camera roll and the current vehicle orientation. */
@Pseudo
@Mixin(targets="com.ysmnpr.endfield.NprRenderer",remap=false)
public interface NprView {
    @Accessor("WORLD_TO_VIEW")
    static Matrix3f afterglow$getWorldToView(){throw new AssertionError();}
}
