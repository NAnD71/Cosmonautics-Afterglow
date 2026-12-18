package dev.afterglowbliss;

import dev.afterglow.flight.BeaconAssist;
import dev.afterglow.flight.BeaconCourse;
import com.mojang.logging.LogUtils;
import dev.afterglowbliss.EntryGeometry.Point;
import dev.devce.rocketnautics.api.orbit.DeepSpaceHelper;
import dev.devce.rocketnautics.client.DeepSpaceHandler;
import dev.devce.rocketnautics.content.orbit.universe.CubePlanet;
import dev.devce.rocketnautics.shaded.hipparchus.geometry.euclidean.threed.Vector3D;
import dev.devce.rocketnautics.shaded.orekit.time.AbsoluteDate;
import dev.devce.rocketnautics.shaded.orekit.utils.TimeStampedPVCoordinates;
import net.minecraft.client.Minecraft;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.*;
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
    private static long stamp;
    private static void disarm(){assist=false;seat=null;}
    private static boolean manual(Minecraft mc){
        var keys=mc.options;
        return keys.keyUp.isDown() || keys.keyDown.isDown() || keys.keyLeft.isDown()
                || keys.keyRight.isDown() || keys.keyJump.isDown() || keys.keyShift.isDown()
                || keys.keySprint.isDown() || keys.keyAttack.isDown() || keys.keyUse.isDown();
    }
    private static int toggle(){
        if(assist){disarm();return reply("信标辅助关闭");}
        var mc=Minecraft.getInstance();
        if(mark==null)return reply("请先设置地表信标");
        if(!DeepSpaceHelper.isDeepSpace() || mc.player==null || !mc.player.isPassenger())
            return reply("请在深空驾驶座启用辅助");
        if(mc.getConnection()==null || !mc.getConnection().hasChannel(BeaconAssist.TYPE))
            return reply("服务器未安装信标辅助补丁");
        seat=mc.player.getVehicle().getUUID();
        hidden=false;assist=true;
        return reply("信标辅助待命 · 同星球偏差 2048 格内修正 · 移动键接管");
    }
    @SubscribeEvent public static void key(InputEvent.Key e){
        if(!assist || e.getAction()!=1 || Minecraft.getInstance().screen!=null)return;
        var keys=Minecraft.getInstance().options;
        int key=e.getKey(),scan=e.getScanCode();
        if(keys.keyUp.matches(key,scan) || keys.keyDown.matches(key,scan)
                || keys.keyLeft.matches(key,scan) || keys.keyRight.matches(key,scan)
                || keys.keyJump.matches(key,scan) || keys.keyShift.matches(key,scan)
                || keys.keySprint.matches(key,scan) || (key>=262 && key<=265)){
            disarm();reply("手动接管");
        }
    }
    @SubscribeEvent public static void pilot(ClientTickEvent.Post e){
        PlanetAtlas.pollMap();
        if(!assist)return;
        var mc=Minecraft.getInstance();
        var p=mc.player;
        if(p==null || !p.isAlive() || !p.isPassenger() || !seat.equals(p.getVehicle().getUUID())
                || mark==null || hidden || !DeepSpaceHelper.isDeepSpace() || !mc.isWindowActive()
                || manual(mc) || !DeepSpaceHandler.hasReceivedPosition()){
            disarm();return;
        }
        if(mc.screen!=null || p.tickCount%2!=0 || !mark.world.equals(vicinity) || estimate==null
                || !estimate.world.equals(mark.world) || System.nanoTime()-stamp>300_000_000L
                || !BeaconCourse.captures(mark.x-estimate.x,mark.z-estimate.z))return;
        net.neoforged.neoforge.network.PacketDistributor.sendToServer(new BeaconAssist(mark.world,mark.x,mark.z));
    }
    private record Fix(ResourceLocation world,int x,int z){
        String label(){return world.getPath()+"   X "+x+"   Z "+z;}
    }
    private static Fix mark,estimate;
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
            .then(Commands.literal("names").executes(c->{names=!names;return reply(names?"星球名称开启":"星球名称关闭");}))
            .then(Commands.literal("here").executes(c->{
                var p=location();
                return p==null?reply("等待轨道同步或进入有地表的维度"):set(p);
            }))
            .then(Commands.literal("clear").executes(c->{disarm();mark=null;return reply("信标已清除");}))
            .then(Commands.literal("hud").executes(c->{disarm();hidden=!hidden;return reply(hidden?"导航已关闭":"导航已开启");}))
            .then(Commands.literal("survey").then(Commands.argument("radius",integer(32,2000000))
                .executes(c->survey(getInteger(c,"radius")))))
            .then(Commands.argument("dimension",id()).then(Commands.argument("x",integer(-29999984,29999984))
                .then(Commands.argument("z",integer(-29999984,29999984)).executes(c->
                    set(new Fix(getId(c,"dimension"),getInteger(c,"x"),getInteger(c,"z"))))))));
    }
    private static int reply(String message){
        var p=Minecraft.getInstance().player;
        if(p!=null)p.displayClientMessage(Component.literal("✦ "+message),false);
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
        return EntryGeometry.target((f.x+.5-border.getCenterX())*k,(f.z+.5-border.getCenterZ())*k,
                p.radius(),p.linkedDimension().transitionHeight(),DeepSpaceHelper.isSphereShape(),eye);
    }
    private static int set(Fix f){
        var p=body(f.world);
        if(p==null)return reply("没有可再入的星球  "+f.world);
        if(inverse(f,p,new Point(0,0,1))==null)return reply("该坐标超出可再入范围");
        disarm();mark=f;hidden=false;
        return reply("地表信标  "+mark.label());
    }
    private static int survey(int radius){
        var f=location();
        if(f==null)return reply("等待有效轨道投影");
        var p=body(f.world);
        if(p==null)return reply("该维度不可再入");
        for(int i=0;i<32;i++){
            double a=Math.random()*2*Math.PI,r=radius*Math.sqrt(.0625+.9375*Math.random());
            var offset=new Fix(f.world,f.x+(int)(Math.cos(a)*r),f.z+(int)(Math.sin(a)*r));
            if(inverse(offset,p,new Point(0,0,1))!=null)return set(offset);
        }
        return reply("没有可用坐标，请减小探索半径");
    }
    private static Point fixed(CubePlanet p,AbsoluteDate date,Vector3D pos){
        var v=p.getRotationAtTime(date).applyInverseTo(pos);
        return new Point(v.getX(),v.getY(),v.getZ());
    }
    private static Vector3D global(CubePlanet p,AbsoluteDate date,Point pos){
        return p.getRotationAtTime(date).applyTo(new Vector3D(pos.x(),pos.y(),pos.z()));
    }
    private static void forecast(AbsoluteDate now){
        estimate=null;
        var previous=vicinity;vicinity=null;
        var orbit=DeepSpaceHandler.getReceivedPosition();
        for(var p:DeepSpaceHandler.getUniverse().getPlanets()){
            var link=p.linkedDimension();
            if(link==null || !link.allowedTransfer().allowToDimension() || p.orekitFrame()!=orbit.getFrame())continue;
            double h=link.transitionHeight(),r=p.radius(),step=orbit.getTimescale()*.05;
            boolean sphere=DeepSpaceHelper.isSphereShape();
            int tick=EntryGeometry.forecast(orbit.getTimescale(),i->{
                var date=now.shiftedBy(i*step);
                return EntryGeometry.height(fixed(p,date,orbit.getPosition(date)),r,sphere)-h;
            });
            near=tick>=0;
            double clearance=EntryGeometry.height(fixed(p,now,orbit.getPosition(now)),r,sphere)-h;
            if(BeaconCourse.inRange(clearance,r,link.key().location().equals(previous)))
                vicinity=link.key().location();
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
            if(planet==null){state="未同步";return;}
            var orbit=DeepSpaceHandler.getReceivedPosition();
            var eye=orbit.getFrame().getStaticTransformTo(planet.orekitFrame(),date).transformPosition(orbit.getPosition(date));
            Point local=fixed(planet,date,eye);
            var target=inverse(mark,planet,local);
            if(target==null){state="超界";return;}
            boolean sphere=DeepSpaceHelper.isSphereShape();
            double radius=planet.radius();
            var ground=target.times(radius/(sphere?target.norm():target.major()));
            if(!EntryGeometry.visible(ground,local,radius,sphere)){state="地平线下";return;}
            var ray=global(planet,date,ground).subtract(eye).normalize();
            var v=new Vector4f((float)ray.getX(),(float)ray.getY(),(float)ray.getZ(),0);
            v.rotate(new Quaternionf(e.getCamera().rotation()).conjugate());
            e.getProjectionMatrix().transform(v);
            if(v.w<=0){state="身后";return;}
            sx=v.x/v.w;sy=v.y/v.w;
            if(Math.abs(sx)>.94f || Math.abs(sy)>.88f){
                state=Math.abs(sx)>Math.abs(sy)?(sx>0?"右方":"左方"):(sy>0?"上方":"下方");
            }else state=PlanetNames.clear(sx,sy)?"可见":"被遮挡";
        }catch(RuntimeException|LinkageError problem){
            PlanetNames.reset();state="等待同步";vicinity=null;estimate=null;
            if(!warned)LogUtils.getLogger().warn("Afterglow beacon awaiting orbital data",problem);
            warned=true;
        }
    }
    static String planetName(ResourceLocation id){
        return switch(id.toString()){
            case "minecraft:overworld" -> "主世界";
            case "afterglow:verdigris" -> "铜锈庭";
            case "afterglow:cinnabar" -> "朱砂";
            case "twilightforest:twilight_forest" -> "暮林星";
            case "rocketnautics:moon" -> "月球";
            default -> id.getPath();
        };
    }
    private static String signed(int n){return n>0?"+"+n:Integer.toString(n);}
    @SubscribeEvent public static void hud(RenderGuiEvent.Post e){try{drawHud(e);}finally{AtlasType.paint(e.getGuiGraphics());}}
    private static void drawHud(RenderGuiEvent.Post e){
        var mc=Minecraft.getInstance();
        if(hidden || mc.options.hideGui || mc.player==null || mc.screen!=null || mc.getDebugOverlay().showDebugScreen()){NavigationPanel.hide();return;}
        boolean space=DeepSpaceHelper.isDeepSpace();
        var g=e.getGuiGraphics();
        boolean active=space && vicinity!=null && estimate!=null && System.nanoTime()-stamp<=300_000_000L;
        if(space && names)PlanetNames.draw(g,active);
        if(!active){NavigationPanel.dismiss();return;}
        var f=estimate;
        boolean follow=mark!=null && mark.world.equals(f.world);

        var font=mc.font;
        String miss=follow?"水平偏差 "+Math.round(Math.hypot(mark.x-f.x,mark.z-f.z))+" 格":"";
        String prefix=assist?"辅助待命":"信标";
        if(assist && follow && BeaconCourse.captures(mark.x-f.x,mark.z-f.z))prefix="辅助范围内";
        String mode=near?"预计再入":"径向投影";
        String one=mode+"  "+f.label();
        String two=mark==null?"":prefix+"  "+mark.label()+"   "+state;
        String three=follow?"偏差   ΔX "+(mark.x-f.x)+"   ΔZ "+(mark.z-f.z):"";
        String destination=mark==null?"":"X "+mark.x+"    Z "+mark.z;
        String offset=follow?"偏差    ΔX "+signed(mark.x-f.x)+"     ΔZ "+signed(mark.z-f.z):
                mark==null?"":"目标星球   "+planetName(mark.world);
        boolean web=NavigationPanel.show(mode,planetName(f.world),Integer.toString(f.x),Integer.toString(f.z),
                prefix+"  "+state,destination,offset);
        if(!web){
            int w=Math.max(font.width(one),Math.max(font.width(two),font.width(three)))+14;
            g.fill(7,7,w+7,23+(two.isEmpty()?0:12)+(follow?12:0),0xe3191b20);
            g.fill(7,7,9,23,SIGNAL);
            g.drawString(font,one,14,11,0xffeefaff);
            if(!two.isEmpty())g.drawString(font,two,14,23,SIGNAL);
            if(follow)g.drawString(font,three,14,35,0xfffafbf8);
        }
        if(mark==null || !"可见".equals(state))return;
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
        String label=follow?miss:planetName(mark.world)+"  X "+mark.x+"  Z "+mark.z;
        int width=g.guiWidth();
        if(width<32 || g.guiHeight()<46)return;
        if(font.width(label)>width-12)label=font.plainSubstrByWidth(label,width-12);
        int pad=(font.width(label)+1)/2+4;
        int cx=Math.clamp(x,pad,width-pad),ty=below?y+18:y-30;
        if(!PlanetNames.room(g,cx,ty+6,pad))return;
        g.fill(cx-pad,ty,cx+pad,ty+13,0xe614161a);
        g.fill(cx-pad,ty,cx-pad+2,ty+13,SIGNAL);
        AtlasType.center(label,cx,ty+3,0xfffafbf8);
    }
}
