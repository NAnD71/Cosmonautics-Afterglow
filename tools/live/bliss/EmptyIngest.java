package dev.afterglowbliss.mixin;

import dev.afterglowbliss.BlissBridge;
import dev.devce.rocketnautics.content.RocketDimensions;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Deep space has no terrain to ingest. Don't open a RocksDB store on the first ship frame. */
@Pseudo
@Mixin(targets="me.cortex.voxy.common.world.service.VoxelIngestService",remap=false)
abstract class EmptyIngest {
    @Inject(method="tryAutoIngestChunk",at=@At("HEAD"),cancellable=true,require=0)
    private static void afterglow$skip(LevelChunk chunk,CallbackInfoReturnable<Boolean> ci){
        if(chunk!=null && chunk.getLevel().isClientSide() && chunk.getLevel().dimension()==RocketDimensions.DEEP_SPACE
                && BlissBridge.horizon())ci.setReturnValue(false);
    }
}
