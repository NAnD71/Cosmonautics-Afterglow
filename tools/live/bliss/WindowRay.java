package dev.afterglowbliss.mixin;

import dev.afterglowbliss.PlanetNames;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.shapes.*;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Sable constructs plain ClipContexts for moving sublevels, losing subclass overrides. */
@Mixin(value=ClipContext.class,remap=false)
abstract class WindowRay {
    @Inject(method="getBlockShape",at=@At("HEAD"),cancellable=true)
    private void afterglow$window(BlockState state,BlockGetter world,BlockPos pos,CallbackInfoReturnable<VoxelShape> ci){
        if(!state.isAir() && PlanetNames.window(state,world,pos))ci.setReturnValue(Shapes.empty());
    }
}
