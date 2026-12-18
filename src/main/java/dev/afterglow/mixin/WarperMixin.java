package dev.afterglow.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.afterglow.flight.PlotTransfer;
import dev.ryanhcode.sable.sublevel.plot.ServerLevelPlot;
import net.minecraft.core.BlockPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

@Pseudo
@Mixin(targets = "dev.egg.SubLevelWarper", remap = false)
abstract class WarperMixin {
    // The offset handed to specialized BE adapters, scheduled ticks and attached
    // entities must match the storage section translation applied in TemplateMixin.
    @WrapOperation(method = "WarpSubLevels", require = 0, at = @At(value = "INVOKE", target =
            "Ldev/ryanhcode/sable/sublevel/plot/ServerLevelPlot;getCenterBlock()Lnet/minecraft/core/BlockPos;"))
    private static BlockPos afterglow$align(ServerLevelPlot plot, Operation<BlockPos> original) {
        var level = plot.getSubLevel().getLevel();
        return PlotTransfer.sectionAnchor(original.call(plot), level.getSectionsCount());
    }
}
