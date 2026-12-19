package dev.afterglow.flight;

import dev.devce.rocketnautics.content.orbit.DeepSpaceInstance;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import org.joml.Vector3d;

/** Short-lived selection for one incoming vessel, never a planet-wide offset. */
public final class RegionRoute {
    private record Plan(BeaconAssist mark,UUID pilot,UUID seat,int tick) {}
    private static final WeakHashMap<DeepSpaceInstance,Plan> plans=new WeakHashMap<>();
    private RegionRoute(){}
    static void select(DeepSpaceInstance slot,BeaconAssist mark,ServerPlayer p,int tick){
        plans.put(slot,new Plan(mark,p.getUUID(),p.getVehicle().getUUID(),tick));
    }
    public static void apply(DeepSpaceInstance slot,ServerLevel level,Vector3d origin,boolean commit){
        var plan=commit?plans.remove(slot):plans.get(slot);
        if(plan==null || !level.dimension().location().equals(plan.mark.dimension()))return;
        var server=level.getServer();
        var p=server.getPlayerList().getPlayer(plan.pilot);
        if(server.getTickCount()-plan.tick>8 || p==null || !p.isAlive() || !p.isPassenger()
                || !plan.seat.equals(p.getVehicle().getUUID()) || !slot.boundingBox().contains(p.position()))return;
        double x=SurfaceRegion.project(origin.x,plan.mark.x());
        double z=SurfaceRegion.project(origin.z,plan.mark.z());
        if(!level.getWorldBorder().isWithinBounds(x,z) || !BeaconCourse.captures(plan.mark.x()+.5-x,plan.mark.z()+.5-z))return;
        if(commit)com.mojang.logging.LogUtils.getLogger().info("Region entry {} {} {} -> {} {} {}",
                SurfaceRegion.label((int)Math.floor(origin.x),(int)Math.floor(origin.z)),origin.x,origin.z,
                SurfaceRegion.label(plan.mark.x(),plan.mark.z()),x,z);
        origin.x=x;
        origin.z=z;
    }
}
