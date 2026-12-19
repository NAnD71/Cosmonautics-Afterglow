package dev.afterglow.mixin;

import dev.afterglow.flight.RegionRoute;
import dev.devce.rocketnautics.api.orbit.DeepSpaceHelper;
import dev.devce.rocketnautics.content.orbit.DeepSpaceInstance;
import dev.devce.rocketnautics.content.orbit.universe.CubePlanet;
import dev.devce.rocketnautics.shaded.orekit.utils.TimeStampedPVCoordinates;
import it.unimi.dsi.fastutil.Pair;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import org.joml.Quaterniond;
import org.joml.Vector3d;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Pseudo
@Mixin(targets="dev.devce.rocketnautics.content.physics.SpaceTransitionHandler",remap=false)
abstract class RegionMixin {
    // Resolve before the stock transfer builds tickets, seat offsets or ship templates.
    @Redirect(method="exitDeepSpace",require=1,at=@At(value="INVOKE",target=
            "Ldev/devce/rocketnautics/api/orbit/DeepSpaceHelper;globalPositionToLocalPositionAndRotation("+
            "Ldev/devce/rocketnautics/shaded/orekit/utils/TimeStampedPVCoordinates;"+
            "Ldev/devce/rocketnautics/content/orbit/universe/CubePlanet;Lnet/minecraft/world/level/Level;)Lit/unimi/dsi/fastutil/Pair;"))
    private static Pair<Vector3d,Quaterniond> afterglow$region(TimeStampedPVCoordinates pv,CubePlanet planet,Level world,
            MinecraftServer server,CubePlanet body,TimeStampedPVCoordinates entry,DeepSpaceInstance slot,Runnable callback){
        var result=DeepSpaceHelper.globalPositionToLocalPositionAndRotation(pv,planet,world);
        if(world instanceof ServerLevel target)RegionRoute.apply(slot,target,result.left(),true);
        return result;
    }
}
