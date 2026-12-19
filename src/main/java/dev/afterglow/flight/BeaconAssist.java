package dev.afterglow.flight;

import dev.devce.rocketnautics.api.orbit.DeepSpaceHelper;
import dev.devce.rocketnautics.content.RocketDimensions;
import dev.devce.rocketnautics.content.orbit.DeepSpaceData;
import dev.devce.rocketnautics.content.orbit.DeepSpaceInstance;
import dev.devce.rocketnautics.shaded.hipparchus.geometry.euclidean.threed.Vector3D;
import dev.devce.rocketnautics.shaded.orekit.utils.TimeStampedPVCoordinates;
import java.util.WeakHashMap;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

/** One request is one capped course trim. No persistent server autopilot or client velocity input. */
public record BeaconAssist(ResourceLocation dimension,int x,int z) implements CustomPacketPayload {
    public static final Type<BeaconAssist> TYPE=new Type<>(ResourceLocation.parse("afterglow:beacon_trim"));
    public Type<BeaconAssist> type(){return TYPE;}
    private static final StreamCodec<RegistryFriendlyByteBuf,BeaconAssist> CODEC=StreamCodec.of(
        (b,m)->{b.writeResourceLocation(m.dimension);b.writeInt(m.x);b.writeInt(m.z);},
        b->new BeaconAssist(b.readResourceLocation(),b.readInt(),b.readInt()));
    public record End(java.util.UUID seat) implements CustomPacketPayload {
        static final Type<End> TYPE=new Type<>(ResourceLocation.parse("afterglow:landing_end"));
        public Type<End> type(){return TYPE;}
    }
    public static volatile java.util.UUID ended;
    static void stop(ServerPlayer p,java.util.UUID seat){
        if(p.connection.hasChannel(End.TYPE))
            net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(p,new End(seat));
    }
    public static void register(RegisterPayloadHandlersEvent event){
        event.registrar("1").optional().playToClient(End.TYPE,StreamCodec.of(
                (b,m)->b.writeUUID(m.seat()),b->new End(b.readUUID())),(m,c)->ended=m.seat());
        event.registrar("1").optional().playToServer(TYPE,CODEC,(m,c)->{
            if(c.player() instanceof ServerPlayer p) m.trim(p);
        });
    }
    private static final WeakHashMap<DeepSpaceInstance,Integer> last=new WeakHashMap<>();
    private static final WeakHashMap<ServerPlayer,Integer> notices=new WeakHashMap<>();
    private static void notify(ServerPlayer p,int now,String text){
        if(now-notices.getOrDefault(p,now-40)>=40){
            notices.put(p,now);
            p.displayClientMessage(Component.literal(text),true);
        }
    }
    private static Vector3D footprint(Vector3D v,double r,double h,boolean sphere){
        double lo=0,hi=1;
        for(int i=0;i<35;i++){
            double t=(lo+hi)*.5;
            if(ApproachWindow.altitude(v.getX()*t,v.getY()*t,v.getZ()*t,r,sphere)<h)lo=t;else hi=t;
        }
        return v.scalarMultiply(hi);
    }
    private void trim(ServerPlayer p){
        var server=p.getServer();
        if(server==null || !server.isSameThread()
            || !p.isAlive() || p.isSpectator() || !p.isPassenger() || p.isShiftKeyDown())return;
        if(p.level().dimension()!=RocketDimensions.DEEP_SPACE){
            BeaconLanding.pulse(p,this,server.getTickCount());
            return;
        }
        var data=DeepSpaceData.getInstance(server);
        var slot=data.getInstanceForPos(p.getBlockX(),p.getBlockZ());
        if(slot==null || slot.isCorrupted() || !slot.boundingBox().contains(p.position()))return;
        int now=server.getTickCount();
        if(now-last.getOrDefault(slot,now-2)<2)return;
        int[] crew={0},ships={0};
        slot.collectOnlinePlayers(server,q->crew[0]++);
        slot.collectLoadedSublevels(server,s->{if(!s.isRemoved())ships[0]++;});
        if(ships[0]==0)return;
        if((crew[0]!=1 || ships[0]!=1 || !slot.getUnloadedSublevels().isEmpty() || !slot.getOfflinePlayers().isEmpty())
                && !p.getTags().contains("afterglow_pilot")){
            notify(p,now,"多人或多船航行需要指定领航员 · afterglow_pilot");
            return;
        }
        last.put(slot,now);
        var orbit=slot.getPosition();
        if(orbit.getTimescale()!=1){notify(p,now,"信标辅助仅在 1 倍速工作");return;}
        for(var body:data.getUniverse().getPlanets()){
            var link=body.linkedDimension();
            if(link==null || !link.key().location().equals(dimension) || !link.allowedTransfer().allowToDimension()
                || body.orekitFrame()!=orbit.getFrame() || !(body.radius()>0))continue;
            var world=server.getLevel(link.key());
            if(world==null)return;
            var border=world.getWorldBorder();
            if(!border.isWithinBounds(x+.5,z+.5))return;
            double r=body.radius(),h=link.transitionHeight();
            boolean sphere=DeepSpaceHelper.isSphereShape();
            var start=orbit.getLocalUniverseTime();
            var local=body.getRotationAtTime(start).applyInverseTo(orbit.getCurrentPosition());
            double gap=ApproachWindow.altitude(local.getX(),local.getY(),local.getZ(),r,sphere)-h;
            if(!(gap>0) || !BeaconCourse.inRange(gap,r,true))return;
            var next=start.shiftedBy(.1);
            var ahead=body.getRotationAtTime(next).applyInverseTo(orbit.getPosition(next));
            if(ApproachWindow.altitude(ahead.getX(),ahead.getY(),ahead.getZ(),r,sphere)>=gap+h)return;
            int tick=ApproachTrajectory.predict(orbit,body,sphere,320);
            if(tick==0)return;
            double seconds=tick>0?tick*.05:2;
            var date=start.shiftedBy(tick>0?seconds:0);
            var rot=body.getRotationAtTime(date);
            var pos=orbit.getPosition(date);
            double driftX=0,driftZ=0;
            if(tick<0)pos=rot.applyTo(footprint(local,r,h,sphere));
            var point=rot.applyInverseTo(pos);
            var pv=new TimeStampedPVCoordinates(date,pos,Vector3D.ZERO);
            var dest=DeepSpaceHelper.globalPositionToLocalPositionAndRotation(pv,body,world).left();
            double dx=x+.5-SurfaceRegion.project(dest.x,x),dz=z+.5-SurfaceRegion.project(dest.z,z);
            if(tick>0 && BeaconCourse.captures(dx,dz))RegionRoute.select(slot,this,p,now);
            if(tick<0){
                var future=body.getRotationAtTime(next).applyTo(footprint(ahead,r,h,sphere));
                var later=DeepSpaceHelper.globalPositionToLocalPositionAndRotation(
                    new TimeStampedPVCoordinates(next,future,Vector3D.ZERO),body,world).left();
                driftX=(later.x-dest.x)*10;
                driftZ=(later.z-dest.z)*10;
            }
            var burn=BeaconCourse.steer(point.getX(),point.getY(),point.getZ(),dx,dz,seconds,
                    2*r/border.getSize(),sphere,driftX,driftZ);
            if(tick>0 && BeaconCourse.captures(dx,dz))BeaconLanding.arm(p,this,now);
            if(burn==null)return;
            var dv=rot.applyTo(new Vector3D(burn.x(),burn.y(),burn.z()));
            // A trim is a delta-v for the whole orbit. The pending physics queue
            // averages individual ship contributions by mass, including idle hulls.
            if(!Double.isFinite(dv.getNorm()) || dv.getNorm()>.800001)return;
            var current=orbit.getCurrentPVCoords();
            orbit.init(data.getUniverse(),orbit.getFrame(),new TimeStampedPVCoordinates(
                    current.getDate(),current.getPosition(),current.getVelocity().add(dv)));
            data.setDirty();
            if(now%4<2)slot.forceClientSync();
            notify(p,now,"信标修正中 · 方向键或移动键接管");
            return;
        }
    }
}
