package dev.afterglowbliss;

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

/** Local navigation only. No network commands, world edits, tickets or changes to ship velocity. */
@EventBusSubscriber(modid="afterglow_bliss",value=Dist.CLIENT)
public final class EntryBeacon {
    private record Fix(ResourceLocation world,int x,int z){
        String label(){return world.getPath()+"   X "+x+"   Z "+z;}
    }
    private static Fix mark,estimate;
    private static boolean hidden,near,warned;
    private static long refresh;
    private static String state="";
    private static float sx,sy;
    private static final int CYAN=0xff74efff;
    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut e){
        mark=estimate=null; hidden=near=warned=false;refresh=0;state="";
    }
    @SubscribeEvent public static void commands(RegisterClientCommandsEvent e){
        e.getDispatcher().register(Commands.literal("agmark")
            .then(Commands.literal("here").executes(c->{
                var p=location();
                return p==null?reply("等待轨道同步或进入有地表的维度"):set(p);
            }))
            .then(Commands.literal("clear").executes(c->{mark=null;return reply("信标已清除");}))
            .then(Commands.literal("hud").executes(c->{hidden=!hidden;return reply(hidden?"导航已关闭":"导航已开启");}))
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
        mark=f;hidden=false;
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
        if(hidden){estimate=null;refresh=0;return;}
        var mc=Minecraft.getInstance();
        state="";
        if(mc.level==null || !DeepSpaceHelper.isDeepSpace() || !DeepSpaceHandler.hasReceivedPosition()
                || DeepSpaceHandler.getUniverse()==null){estimate=null;refresh=0;return;}
        try{
            var date=DeepSpaceHandler.getRenderDate(e.getPartialTick().getGameTimeDeltaPartialTick(false));
            long time=System.nanoTime();
            if(time>=refresh){refresh=time+100_000_000;forecast(date);}
            if(mark==null)return;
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
            }else state="可见";
        }catch(RuntimeException|LinkageError problem){
            state="等待同步";estimate=null;
            if(!warned)LogUtils.getLogger().warn("Afterglow beacon awaiting orbital data",problem);
            warned=true;
        }
    }
    private static String planetName(ResourceLocation id){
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
    @SubscribeEvent public static void hud(RenderGuiEvent.Post e){
        var mc=Minecraft.getInstance();
        if(hidden || mc.options.hideGui || mc.player==null || mc.screen!=null || mc.getDebugOverlay().showDebugScreen()){NavigationPanel.hide();return;}
        boolean space=DeepSpaceHelper.isDeepSpace();
        var f=space?estimate:location();
        boolean follow=mark!=null && f!=null && mark.world.equals(f.world);
        if(!space && !follow || space && f==null && mark==null){NavigationPanel.hide();return;}
        var g=e.getGuiGraphics();
        var font=mc.font;
        String one=f==null?"轨道同步中":(space?(near?"预计再入  ":"径向投影  "):"当前位置  ")+f.label();
        String two=mark==null?"":"信标  "+mark.label()+(space?"   "+state:"");
        String three=follow?"偏差   ΔX "+(mark.x-f.x)+"   ΔZ "+(mark.z-f.z):"";
        String destination=mark==null?"":"X "+mark.x+"    Z "+mark.z;
        String offset=follow?"偏差    ΔX "+signed(mark.x-f.x)+"     ΔZ "+signed(mark.z-f.z):
                mark==null?"":"目标星球   "+planetName(mark.world);
        boolean web=NavigationPanel.show(f==null?"等待同步":!space?"地表位置":near?"预计再入":"径向投影",
                f==null?"深空":planetName(f.world),f==null?"—":Integer.toString(f.x),f==null?"—":Integer.toString(f.z),
                "信标  "+(space?state:""),destination,offset);
        if(!web){
            int w=Math.max(font.width(one),Math.max(font.width(two),font.width(three)))+14;
            g.fill(7,7,w+7,23+(two.isEmpty()?0:12)+(follow?12:0),0xa9081526);
            g.fill(7,7,9,23,CYAN);
            g.drawString(font,one,14,11,0xffeefaff);
            if(!two.isEmpty())g.drawString(font,two,14,23,CYAN);
            if(follow)g.drawString(font,three,14,35,0xfff9d390);
        }
        if(!space || mark==null || !"可见".equals(state))return;
        int x=Math.round((sx+1)*g.guiWidth()/2),y=Math.round((1-sy)*g.guiHeight()/2);
        g.fill(x-1,y-20,x+2,y-3,0x8d36dbfb);
        g.fill(x,y-20,x+1,y-3,0xfffbffff);
        for(int i=-4;i<=4;i++){
            int a=4-Math.abs(i);
            g.fill(x-a-1,y+i,x-a+1,y+i+1,CYAN);
            g.fill(x+a,y+i,x+a+2,y+i+1,CYAN);
        }
        String label="X "+mark.x+"  Z "+mark.z;
        int pad=font.width(label)/2+3;
        g.drawCenteredString(font,label,Math.clamp(x,pad,g.guiWidth()-pad),Math.max(2,y-31),CYAN);
    }
}
