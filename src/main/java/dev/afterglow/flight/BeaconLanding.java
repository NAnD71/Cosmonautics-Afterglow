package dev.afterglow.flight;

import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.levelgen.Heightmap;
import org.joml.Vector3d;

/** A surface packet is only valid after a recent, authorized approach in the same seat. */
final class BeaconLanding {
    private static final WeakHashMap<ServerPlayer,BeaconLanding> flights=new WeakHashMap<>();
    private final BeaconAssist target;
    private final UUID seat;
    private int last, started, settled;
    private UUID hull;
    private final LandingSearch search=new LandingSearch();
    private LandingSearch.Site site;

    private BeaconLanding(ServerPlayer p, BeaconAssist target, int tick) {
        this.target=target;
        seat=p.getVehicle().getUUID();
        last=tick;
    }

    static void arm(ServerPlayer p, BeaconAssist target, int tick) {
        flights.put(p,new BeaconLanding(p,target,tick));
    }

    static void pulse(ServerPlayer p, BeaconAssist request, int tick) {
        var f=flights.get(p);
        if(f==null || tick==f.last)return;
        if(!request.equals(f.target) || !request.dimension().equals(p.level().dimension().location())
                || !f.seat.equals(p.getVehicle().getUUID()) || tick-f.last>(f.hull==null?100:20)
                || p.zza!=0 || p.xxa!=0) {
            f.finish(p,"着陆辅助已退出");
            return;
        }
        f.last=tick;
        var plots=SubLevelContainer.getContainer(p.serverLevel());
        var chunk=p.getVehicle().chunkPosition();
        if(plots==null || !plots.inBounds(chunk))return;
        var plot=plots.getPlot(chunk);
        if(plot==null || !(plot.getSubLevel() instanceof ServerSubLevel ship) || ship.isRemoved())return;
        if(f.hull==null) {
            f.hull=ship.getUniqueId();
            f.started=tick;
        }
        if(!ship.getUniqueId().equals(f.hull) || tick-f.started>6000) {
            f.finish(p,"着陆辅助已退出");
            return;
        }
        f.guide(p,ship,tick);
    }

    private void finish(ServerPlayer p,String message) {
        flights.remove(p);
        p.displayClientMessage(Component.literal(message),true);
        BeaconAssist.stop(p,seat);
    }

    private void guide(ServerPlayer p,ServerSubLevel ship,int tick) {
        var level=p.serverLevel();
        var pos=ship.logicalPose().position();
        var box=ship.boundingBox();
        double dx=target.x()+.5-pos.x,dz=target.z()+.5-pos.z;
        double distance=Math.hypot(dx,dz);
        if(!(distance<=64) || !level.getWorldBorder().isWithinBounds(target.x()+.5,target.z()+.5)
                || !(box.maxX()-box.minX()<=64 && box.maxZ()-box.minZ()<=64)) {
            finish(p,"超出着陆范围，请手动接管");
            return;
        }
        var body=SubLevelPhysicsSystem.get(level).getPhysicsHandle(ship);
        if(!body.isValid())return;
        var v=body.getLinearVelocity(new Vector3d());
        var spin=body.getAngularVelocity(new Vector3d());
        if(!v.isFinite() || !spin.isFinite() || !Double.isFinite(box.minY()))return;

        int ceiling=level.getMaxBuildHeight();
        if(box.minY()<ceiling+3600) {
            // The global box can lag a physics step. Use the last pose as its reference.
            var ref=ship.lastPose().position();
            var area=new LandingSearch.Footprint(
                    (int)Math.floor(box.minX()-ref.x()+.35),(int)Math.floor(box.maxX()-ref.x()+.65),
                    (int)Math.floor(box.minZ()-ref.z()+.35),(int)Math.floor(box.maxZ()-ref.z()+.65));
            if(site!=null && (tick%10==0 || box.minY()<site.top()+20) && !search.valid(level,area,site)) {
                site=null;
                settled=0;
            }
            if(site==null && box.minY()>ceiling) {
                site=search.next(level,area,target,tick);
                if(site!=null) {
                    com.mojang.logging.LogUtils.getLogger().info("Landing site beacon=({}, {}) chosen=({}, {}) top={} bounds={}",
                            target.x(),target.z(),site.x(),site.z(),site.top(),area);
                }
            }
        }
        boolean diverted=site!=null && (site.x()!=target.x() || site.z()!=target.z());
        if(site!=null){
            dx=site.x()+.5-pos.x;
            dz=site.z()+.5-pos.z;
            distance=Math.hypot(dx,dz);
        } else if(box.minY()<ceiling) {
            // Climb vertically before planning another lateral leg.
            dx=dz=0;
        }
        boolean safe=site!=null && distance<.15 && Math.hypot(v.x,v.z)<.5;
        int top=safe?site.top():ceiling;
        double gap=box.minY()-top;
        boolean hold=!safe && gap<16;
        double down=Math.min(380,Math.sqrt(100*Math.max(0,gap-10))+4);
        if(gap<10)down=Math.clamp(gap*1.4,.35,4);
        double vertical=hold?Math.clamp((12-gap)*1.5,-3,5)+.35:-down;
        double gain=Math.min(1.6,12/Math.max(.01,distance));
        var delta=new Vector3d(dx*gain,vertical,dz*gain).sub(v);
        if(delta.length()>5)delta.normalize(5);
        if(safe && distance<1 && gap<.3 && Math.abs(v.y)<.18 && Math.hypot(v.x,v.z)<.18) {
            if(++settled>=12){finish(p,(diverted?"改降完成":"信标着陆完成")+" · X "+site.x()+"  Z "+site.z());return;}
        } else settled=0;
        body.addLinearAndAngularVelocity(delta,spin.negate());
        if(tick%20==0){
            String label=diverted?"自动改降  X "+site.x()+"  Z "+site.z():"自动着陆  X "+target.x()+"  Z "+target.z();
            if(site==null && box.minY()<ceiling+3600)label=hold?"未找到安全落点 · 悬停，请接管":"搜索附近落点";
            p.displayClientMessage(Component.literal(label+"   Y "+Math.round(pos.y)+"   ↓ "+Math.round(-v.y)+" 格/秒"),true);
        }
    }
}
