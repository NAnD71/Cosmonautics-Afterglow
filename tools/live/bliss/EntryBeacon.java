package dev.afterglowbliss;

import dev.afterglow.flight.BeaconAssist;
import dev.afterglow.flight.SurfaceRegion;
import dev.afterglow.flight.BeaconCourse;
import com.mojang.logging.LogUtils;
import dev.afterglowbliss.EntryGeometry.Point;
import dev.devce.rocketnautics.api.orbit.DeepSpaceHelper;
import dev.devce.rocketnautics.client.DeepSpaceHandler;
import dev.devce.rocketnautics.content.orbit.universe.CubePlanet;
import dev.devce.rocketnautics.shaded.hipparchus.geometry.euclidean.threed.Vector3D;
import dev.devce.rocketnautics.shaded.orekit.time.AbsoluteDate;
import dev.devce.rocketnautics.shaded.orekit.utils.TimeStampedPVCoordinates;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.*;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import org.joml.Quaternionf;
import org.joml.Vector4f;

import static com.mojang.brigadier.arguments.IntegerArgumentType.*;
import static net.minecraft.commands.arguments.ResourceLocationArgument.*;

/** Display-only unless the seated player explicitly arms beacon guidance. */
@EventBusSubscriber(modid="afterglow_bliss",value=Dist.CLIENT)
public final class EntryBeacon {
    private static boolean assist,names=true;
    private static ResourceLocation vicinity;
    private static java.util.UUID seat;
    private static long stamp,lastApproach;
    private static void disarm(){assist=false;seat=null;}
    private static boolean manual(Minecraft mc){
        var keys=mc.options;
        return keys.keyUp.isDown() || keys.keyDown.isDown() || keys.keyLeft.isDown()
                || keys.keyRight.isDown() || keys.keyJump.isDown() || keys.keyShift.isDown()
                || keys.keySprint.isDown() || keys.keyAttack.isDown() || keys.keyUse.isDown();
    }
    private static int toggle(){
        if(assist){disarm();return notice("msg.assist_off");}
        var mc=Minecraft.getInstance();
        if(mark==null)return reply("msg.need_beacon");
        if(!DeepSpaceHelper.isDeepSpace() || mc.player==null || !mc.player.isPassenger())
            return reply("msg.need_seat");
        if(mc.getConnection()==null || !mc.getConnection().hasChannel(BeaconAssist.TYPE))
            return reply("msg.no_server");
        seat=mc.player.getVehicle().getUUID();
        hidden=false;assist=true;lastApproach=0;BeaconAssist.ended=null;
        return notice("msg.assist_on");
    }
    @SubscribeEvent public static void key(InputEvent.Key e){
        if(!assist || e.getAction()!=1 || Minecraft.getInstance().screen!=null)return;
        var keys=Minecraft.getInstance().options;
        int key=e.getKey(),scan=e.getScanCode();
        if(keys.keyUp.matches(key,scan) || keys.keyDown.matches(key,scan)
                || keys.keyLeft.matches(key,scan) || keys.keyRight.matches(key,scan)
                || keys.keyJump.matches(key,scan) || keys.keyShift.matches(key,scan)
                || keys.keySprint.matches(key,scan) || (key>=262 && key<=265)){
            disarm();notice("msg.manual");
        }
    }
    @SubscribeEvent public static void pilot(ClientTickEvent.Post e){
        PlanetAtlas.pollMap();
        if(!assist)return;
        var mc=Minecraft.getInstance();
        var p=mc.player;
        if(seat.equals(BeaconAssist.ended) || manual(mc) || !mc.isWindowActive()){disarm();return;}
        long now=System.nanoTime();
        if(lastApproach!=0 && now-lastApproach<5_000_000_000L && mark!=null){
            if(p==null || !p.isPassenger())return;
            if(p.level().dimension().location().equals(mark.world) && !DeepSpaceHelper.isDeepSpace()
                    && seat.equals(p.getVehicle().getUUID()) && p.isAlive()){
                lastApproach=now;
                net.neoforged.neoforge.network.PacketDistributor.sendToServer(new BeaconAssist(mark.world,mark.x,mark.z));
                return;
            }
        }
        if(p==null || !p.isAlive() || !p.isPassenger() || !seat.equals(p.getVehicle().getUUID())
                || mark==null || hidden || !DeepSpaceHelper.isDeepSpace() || !mc.isWindowActive()
                || manual(mc) || !DeepSpaceHandler.hasReceivedPosition()){
            disarm();return;
        }
        if(mc.screen!=null || p.tickCount%2!=0 || !mark.world.equals(vicinity) || estimate==null
                || !estimate.world.equals(mark.world) || System.nanoTime()-stamp>300_000_000L
                || !BeaconCourse.captures(mark.x-estimate.x,mark.z-estimate.z))return;
        if(near)lastApproach=now;
        net.neoforged.neoforge.network.PacketDistributor.sendToServer(new BeaconAssist(mark.world,mark.x,mark.z));
    }
    private record Fix(ResourceLocation world,int x,int z){
        String label(){return world.getPath()+" "+SurfaceRegion.label(x,z)+"  X "+x+"   Z "+z;}
    }
    private static Fix mark,estimate;
    private static double rawX,rawZ;
    private static boolean hidden,near,warned;
    private static long refresh;
    private static String state="";
    private static float sx,sy;
    private static final int SIGNAL=0xfff5ed36;
    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut e){
        AtlasType.close();disarm();names=true;vicinity=null;PlanetNames.reset();mark=estimate=null; hidden=near=warned=false;refresh=0;state="";
    }
    @SubscribeEvent public static void commands(RegisterClientCommandsEvent e){
        e.getDispatcher().register(Commands.literal("agmark")
            .then(Commands.literal("map").executes(c->{PlanetAtlas.request();return 1;}))
            .then(Commands.literal("assist").executes(c->toggle()))
            .then(Commands.literal("names").executes(c->{names=!names;return notice(names?"msg.names_on":"msg.names_off");}))
            .then(Commands.literal("here").executes(c->{
                var p=location();
                return p==null?reply("msg.here_waiting"):set(p);
            }))
            .then(Commands.literal("clear").executes(c->{disarm();mark=null;return reply("msg.cleared");}))
            .then(Commands.literal("hud").executes(c->{disarm();hidden=!hidden;return notice(hidden?"msg.hud_off":"msg.hud_on");}))
            .then(Commands.literal("survey").then(Commands.argument("radius",integer(32,2000000))
                .executes(c->survey(getInteger(c,"radius")))))
            .then(Commands.argument("dimension",id()).then(Commands.argument("x",integer(-29999984,29999984))
                .then(Commands.argument("z",integer(-29999984,29999984)).executes(c->
                    set(new Fix(getId(c,"dimension"),getInteger(c,"x"),getInteger(c,"z"))))))));
    }
    /** Results stay in chat. Toggles are transient states and go to the action bar. */
    private static int reply(String key,Object... args){return say(false,key,args);}
    private static int notice(String key,Object... args){return say(true,key,args);}
    private static int say(boolean bar,String key,Object... args){
        var p=Minecraft.getInstance().player;
        if(p!=null)p.displayClientMessage(Component.literal("✦ ").append(NavText.message(key,args)),bar);
        return 1;
    }
    private static Fix location(){
        var p=Minecraft.getInstance().player;
        if(p==null)return null;
        if(DeepSpaceHelper.isDeepSpace())return estimate;
        return new Fix(p.level().dimension().location(),p.getBlockX(),p.getBlockZ());
    }
    private static CubePlanet body(ResourceLocation id){
        var universe=DeepSpaceHandler.getUniverse();
        if(universe!=null)for(var p:universe.getPlanets())
            if(p.linkedDimension()!=null && p.linkedDimension().key().location().equals(id)
                    && p.linkedDimension().allowedTransfer().allowToDimension() && p.radius()>0)return p;
        return null;
    }
    private static Point inverse(Fix f,CubePlanet p,Point eye){
        var border=Minecraft.getInstance().level.getWorldBorder();
        if(!border.isWithinBounds(f.x+.5,f.z+.5))return null;
        double k=2*p.radius()/border.getSize();
        double x=f.x+.5,z=f.z+.5;
        if(assist && f.equals(mark) && DeepSpaceHelper.isDeepSpace()){
            x=SurfaceRegion.project(x,(int)Math.floor(rawX));
            z=SurfaceRegion.project(z,(int)Math.floor(rawZ));
        }
        return EntryGeometry.target((x-border.getCenterX())*k,(z-border.getCenterZ())*k,
                p.radius(),p.linkedDimension().transitionHeight(),DeepSpaceHelper.isSphereShape(),eye);
    }
    private static int set(Fix f){
        var p=body(f.world);
        if(p==null)return reply("msg.no_planet",f.world.toString());
        if(inverse(f,p,new Point(0,0,1))==null)return reply("msg.out_of_range");
        disarm();mark=f;hidden=false;
        return reply("msg.beacon",mark.label());
    }
    private static int survey(int radius){
        var f=location();
        if(f==null)return reply("msg.survey_waiting");
        var p=body(f.world);
        if(p==null)return reply("msg.survey_no_entry");
        for(int i=0;i<32;i++){
            double a=Math.random()*2*Math.PI,r=radius*Math.sqrt(.0625+.9375*Math.random());
            var offset=new Fix(f.world,f.x+(int)(Math.cos(a)*r),f.z+(int)(Math.sin(a)*r));
            if(inverse(offset,p,new Point(0,0,1))!=null)return set(offset);
        }
        return reply("msg.survey_none");
    }
    private static Point fixed(CubePlanet p,AbsoluteDate date,Vector3D pos){
        var v=p.getRotationAtTime(date).applyInverseTo(pos);
        return new Point(v.getX(),v.getY(),v.getZ());
    }
    private static Vector3D global(CubePlanet p,AbsoluteDate date,Point pos){
        return p.getRotationAtTime(date).applyTo(new Vector3D(pos.x(),pos.y(),pos.z()));
    }
    private static String instruments="";
    private static void forecast(AbsoluteDate now){
        estimate=null;
        var previous=vicinity;vicinity=null;
        var orbit=DeepSpaceHandler.getReceivedPosition();
        for(var p:DeepSpaceHandler.getUniverse().getPlanets()){
            var link=p.linkedDimension();
            if(link==null || !link.allowedTransfer().allowToDimension() || p.orekitFrame()!=orbit.getFrame())continue;
            double h=link.transitionHeight(),r=p.radius(),step=orbit.getTimescale()*.05;
            boolean sphere=DeepSpaceHelper.isSphereShape();
            int tick=EntryGeometry.forecast(orbit.getTimescale(),assist && mark!=null && mark.world.equals(link.key().location()),i->{
                var date=now.shiftedBy(i*step);
                return EntryGeometry.height(fixed(p,date,orbit.getPosition(date)),r,sphere)-h;
            });
            near=tick>=0;
            double clearance=EntryGeometry.height(fixed(p,now,orbit.getPosition(now)),r,sphere)-h;
            if(BeaconCourse.inRange(clearance,r,link.key().location().equals(previous)))
            {
                vicinity=link.key().location();
                var start=fixed(p,now,orbit.getPosition(now));
                var next=now.shiftedBy(.25);
                var end=fixed(p,next,orbit.getPosition(next));
                double speed=4*Math.hypot(Math.hypot(end.x()-start.x(),end.z()-start.z()),end.y()-start.y());
                int yaw=Math.floorMod(Math.round(net.minecraft.client.Minecraft.getInstance().player.getYRot())+180,360);
                instruments=String.format(java.util.Locale.ROOT,"H %.1f km   V %.0f m/s   视向 %03d°",(clearance+h)/1000,speed,yaw)
                    +(near?String.format(java.util.Locale.ROOT,"   T−%.1fs",tick/20.0):"");
            }
            stamp=System.nanoTime();
            var date=near?now.shiftedBy(tick*step):now;
            var pv=orbit.getPVCoords(date);
            if(!near){
                var foot=EntryGeometry.footprint(fixed(p,date,pv.getPosition()),r,h,sphere);
                pv=new TimeStampedPVCoordinates(date,global(p,date,foot),Vector3D.ZERO);
            }
            // The client knows the synchronized vanilla world border. Servers with
            // independent dimension borders can produce a different projection.
            var level=Minecraft.getInstance().level;
            var dest=DeepSpaceHelper.globalPositionToLocalPositionAndRotation(pv,p,level).left();
            rawX=dest.x;rawZ=dest.z;
            if(assist && mark!=null && mark.world.equals(link.key().location())){
                double x=SurfaceRegion.project(dest.x,mark.x),z=SurfaceRegion.project(dest.z,mark.z);
                if(BeaconCourse.captures(mark.x+.5-x,mark.z+.5-z)){dest.x=x;dest.z=z;}
            }
            if(Double.isFinite(dest.x) && Double.isFinite(dest.z) && level.getWorldBorder().isWithinBounds(dest.x,dest.z))
                estimate=new Fix(link.key().location(),(int)Math.floor(dest.x),(int)Math.floor(dest.z));
            return;
        }
    }
    @SubscribeEvent public static void track(RenderLevelStageEvent e){
        if(e.getStage()!=RenderLevelStageEvent.Stage.AFTER_ENTITIES)return;
        PlanetNames.reset();
        if(hidden){vicinity=null;estimate=null;refresh=0;return;}
        var mc=Minecraft.getInstance();
        state="";
        if(mc.level==null || !DeepSpaceHelper.isDeepSpace() || !DeepSpaceHandler.hasReceivedPosition()
                || DeepSpaceHandler.getUniverse()==null){vicinity=null;estimate=null;refresh=0;return;}
        try{
            var date=DeepSpaceHandler.getRenderDate(e.getPartialTick().getGameTimeDeltaPartialTick(false));
            long time=System.nanoTime();
            if(time>=refresh){refresh=time+100_000_000;forecast(date);}
            PlanetNames.project(e,date,names);
            if(mark==null || vicinity==null)return;
            var planet=body(mark.world);
            if(planet==null){state="unsynced";return;}
            var orbit=DeepSpaceHandler.getReceivedPosition();
            var eye=orbit.getFrame().getStaticTransformTo(planet.orekitFrame(),date).transformPosition(orbit.getPosition(date));
            Point local=fixed(planet,date,eye);
            var target=inverse(mark,planet,local);
            if(target==null){state="out_of_bounds";return;}
            boolean sphere=DeepSpaceHelper.isSphereShape();
            double radius=planet.radius();
            var ground=target.times(radius/(sphere?target.norm():target.major()));
            if(!EntryGeometry.visible(ground,local,radius,sphere)){state="below_horizon";return;}
            var ray=global(planet,date,ground).subtract(eye).normalize();
            var v=new Vector4f((float)ray.getX(),(float)ray.getY(),(float)ray.getZ(),0);
            v.rotate(new Quaternionf(e.getCamera().rotation()).conjugate());
            e.getProjectionMatrix().transform(v);
            if(v.w<=0){state="behind";return;}
            sx=v.x/v.w;sy=v.y/v.w;
            if(Math.abs(sx)>.94f || Math.abs(sy)>.88f){
                state=Math.abs(sx)>Math.abs(sy)?(sx>0?"right":"left"):(sy>0?"up":"down");
            }else{
                var seen=PlanetNames.BEACON;
                state=(seen.due()?seen.feed(PlanetNames.clear(sx,sy)):seen.shown())?"visible":"blocked";
            }
        }catch(RuntimeException|LinkageError problem){
            PlanetNames.reset();state="waiting";vicinity=null;estimate=null;
            if(!warned)LogUtils.getLogger().warn("Afterglow beacon awaiting orbital data",problem);
            warned=true;
        }
    }
    /** "X Z" of the position /agmark here would mark, when it lies in world. */
    static String here(ResourceLocation world){
        var f=location();
        return f!=null && f.world.equals(world)?f.x+" "+f.z:null;
    }
    private static final int[] fallback=new int[4];
    // Below the action bar, titles and chat, so those stay readable over the labels.
    @SubscribeEvent public static void layers(RegisterGuiLayersEvent e){
        e.registerBelow(VanillaGuiLayers.OVERLAY_MESSAGE,ResourceLocation.fromNamespaceAndPath("afterglow_bliss","navigation"),EntryBeacon::hud);
    }
    private static void hud(GuiGraphics g,DeltaTracker delta){try{drawHud(g);}finally{AtlasType.paint(g);}}
    private static void drawHud(GuiGraphics g){
        var mc=Minecraft.getInstance();
        // Chat keeps the navigation in view. Other screens, F1 and F3 hide it.
        if(hidden || mc.options.hideGui || mc.player==null || (mc.screen!=null && !(mc.screen instanceof ChatScreen))
                || mc.getDebugOverlay().showDebugScreen()){NavigationPanel.hide();return;}
        boolean space=DeepSpaceHelper.isDeepSpace();
        boolean active=space && vicinity!=null && estimate!=null && System.nanoTime()-stamp<=300_000_000L;
        if(!active){
            NavigationPanel.dismiss();
            if(space && names)PlanetNames.draw(g,null);
            return;
        }
        var f=estimate;
        boolean follow=mark!=null && mark.world.equals(f.world);

        var font=mc.font;
        String miss=follow?NavText.tr("hud.miss",NavText.blocks(Math.round(Math.hypot(mark.x-f.x,mark.z-f.z)))):"";
        String prefix=NavText.tr(assist?"hud.assist":"hud.beacon");
        if(assist && follow && BeaconCourse.captures(mark.x-f.x,mark.z-f.z))prefix=NavText.tr("hud.capture");
        var mode=near?NavigationPanel.Mode.APPROACH:NavigationPanel.Mode.NORMAL;
        String where=state.isEmpty()?"":NavText.tr("state."+state);
        String one=mode.text()+"  "+f.label();
        String two=mark==null?"":prefix+"  "+mark.label()+"   "+where;
        String three=follow?NavText.tr("hud.offset_compact",NavText.signed(mark.x-f.x),NavText.signed(mark.z-f.z)):"";
        String destination=mark==null?"":SurfaceRegion.label(mark.x,mark.z)+" X "+mark.x+"    Z "+mark.z;
        String offset=follow?NavText.tr("hud.offset",NavText.signed(mark.x-f.x),NavText.signed(mark.z-f.z)):
                mark==null?"":NavText.tr("hud.target",NavText.name(mark.world));
        boolean web=NavigationPanel.show(mode,NavText.name(f.world)+" "+SurfaceRegion.label(f.x,f.z),Integer.toString(f.x),Integer.toString(f.z),
                prefix+"  "+where,destination,offset,instruments);
        int w=web?0:Math.max(font.width(one),Math.max(font.width(two),font.width(three)))+14;
        int bottom=23+(two.isEmpty()?0:12)+(follow?12:0);
        int panelX=Math.max(4,g.guiWidth()-w-Math.max(7,g.guiWidth()/50));
        int panelY=Math.max(26,Math.round(g.guiHeight()*.14f));
        if(!web){fallback[0]=panelX;fallback[1]=panelY;fallback[2]=panelX+w;fallback[3]=panelY+bottom-7;}
        if(names)PlanetNames.draw(g,web?NavigationPanel.box:fallback);
        if(!web){
            g.fill(panelX,panelY,panelX+w,panelY+bottom-7,0xe3191b20);
            g.fill(panelX,panelY,panelX+2,panelY+16,SIGNAL);
            g.drawString(font,one,panelX+7,panelY+4,0xffeefaff);
            if(!two.isEmpty())g.drawString(font,two,panelX+7,panelY+16,SIGNAL);
            if(follow)g.drawString(font,three,panelX+7,panelY+28,0xfffafbf8);
        }
        if(mark==null || !"visible".equals(state))return;
        int x=Math.round((sx+1)*g.guiWidth()/2),y=Math.round((1-sy)*g.guiHeight()/2);

        // Flip the leader at the top edge. Keep the label clear of the diamond.
        boolean below=y<31;
        int top=below?y+5:y-18;
        g.fill(x-1,top,x+2,top+14,0xc0111316);
        g.fill(x,top,x+1,top+14,SIGNAL);
        for(int i=-5;i<=5;i++){
            int a=5-Math.abs(i);
            g.fill(x-a-1,y+i,x+a+2,y+i+1,0xd0111316);
        }
        for(int i=-4;i<=4;i++){
            int a=4-Math.abs(i);
            g.fill(x-a-1,y+i,x-a+1,y+i+1,SIGNAL);
            g.fill(x+a,y+i,x+a+2,y+i+1,SIGNAL);
        }
        String label=follow?miss:NavText.name(mark.world)+"  X "+mark.x+"  Z "+mark.z;
        int width=g.guiWidth();
        if(width<32 || g.guiHeight()<46)return;
        int pad=(Math.min(font.width(label),width-12)+1)/2+4;
        int cx=Math.clamp(x,pad,width-pad),ty=below?y+18:y-30;
        var tag=PlanetNames.BEACON_TAG;
        if(!(tag.due()?tag.feed(PlanetNames.room(g,cx,ty+6,pad,5)):tag.shown()))return;
        g.fill(cx-pad,ty,cx+pad,ty+13,0xe614161a);
        g.fill(cx-pad,ty,cx-pad+2,ty+13,SIGNAL);
        AtlasType.center(label,cx,ty+3,0xfffafbf8,width-12);
    }
}
