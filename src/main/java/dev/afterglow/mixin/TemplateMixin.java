package dev.afterglow.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import dev.afterglow.flight.PlotTransfer;
import dev.egg.registries.BlockEntityRegistry.MoveInfo;
import dev.ryanhcode.sable.platform.SablePlotPlatform;
import dev.ryanhcode.sable.sublevel.plot.ServerLevelPlot;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Optional hooks for Dimensional Sable 1.0.5 as bundled in Cosmonautics 26.12.310. */
@Pseudo
@Mixin(targets = "dev.egg.SubLevelTemplate", remap = false)
abstract class TemplateMixin {
    @WrapOperation(method = {"save", "load"}, require = 0, at = @At(value = "INVOKE", target =
            "Ldev/ryanhcode/sable/sublevel/plot/ServerLevelPlot;getCenterBlock()Lnet/minecraft/core/BlockPos;"))
    private static BlockPos afterglow$align(ServerLevelPlot plot, Operation<BlockPos> original) {
        var level = plot.getSubLevel().getLevel();
        return PlotTransfer.sectionAnchor(original.call(plot), level.getSectionsCount());
    }

    // Upstream writes per-chunk light metadata to the root immediately before this
    // call. Move it while the correct chunk is still in scope, once per iteration.
    @WrapOperation(method = "save", require = 0, at = @At(value = "INVOKE", target =
            "Ldev/ryanhcode/sable/platform/SablePlotPlatform;writeChunkAttachments(" +
            "Lnet/minecraft/nbt/CompoundTag;Lnet/minecraft/core/RegistryAccess;" +
            "Lnet/minecraft/world/level/chunk/LevelChunk;)V"))
    private static void afterglow$perChunk(SablePlotPlatform platform, CompoundTag root, RegistryAccess registries,
            LevelChunk chunk, Operation<Void> original, @Local(name = "chunkTag") CompoundTag chunkTag) {
        PlotTransfer.moveLightData(root, chunkTag);
        original.call(platform, chunkTag, registries, chunk);
    }

    @Inject(method = "save", at = @At("TAIL"), require = 0)
    private static void afterglow$saveUserData(ServerLevelPlot plot, CallbackInfoReturnable<CompoundTag> result) {
        CompoundTag data = plot.getSubLevel().getUserDataTag();
        if (data != null) result.getReturnValue().put("afterglow:user_data", data.copy());
    }

    @Inject(method = "load", at = @At("HEAD"), require = 0)
    private static void afterglow$loadUserData(ServerLevelPlot plot, CompoundTag root, MoveInfo move, CallbackInfo ci) {
        if (root.contains("afterglow:user_data", Tag.TAG_COMPOUND))
            plot.getSubLevel().setUserDataTag(root.getCompound("afterglow:user_data").copy());
    }

    // Read a remapped view of the chunks before LevelChunkTicks.load filters
    // by destination ChunkPos. This also leaves the template reusable.
    @WrapOperation(method = "load", require = 0, at = @At(value = "INVOKE", ordinal = 0, target =
            "Lnet/minecraft/nbt/CompoundTag;getCompound(Ljava/lang/String;)Lnet/minecraft/nbt/CompoundTag;"))
    private static CompoundTag afterglow$relocate(CompoundTag root, String name, Operation<CompoundTag> original,
            @Local(argsOnly = true) MoveInfo move) {
        CompoundTag chunks = original.call(root, name);
        if (!"chunks".equals(name) || !root.hasUUID("SubLevelID") || move == null) return chunks;
        var mapping = move.oldToNewSubLevelMap().get(root.getUUID("SubLevelID"));
        int shift = move.newDimension().getSectionsCount() / 2 - move.oldDimension().getSectionsCount() / 2;
        return mapping == null ? chunks : PlotTransfer.shiftedChunks(chunks, mapping.second(), shift);
    }
}
