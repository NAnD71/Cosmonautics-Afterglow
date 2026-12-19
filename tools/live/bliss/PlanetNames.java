package dev.afterglowbliss;

import dev.devce.rocketnautics.client.DeepSpaceHandler;
import dev.devce.rocketnautics.shaded.hipparchus.geometry.euclidean.threed.Vector3D;
import dev.devce.rocketnautics.shaded.orekit.time.AbsoluteDate;
import java.util.ArrayList;
import java.util.Comparator;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.*;
import net.minecraft.world.phys.shapes.*;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
import org.joml.Vector4f;

/** Project from the same orbit and camera as Vault. Never write to a ship or a world render target. */
public final class PlanetNames {
    private record Body(dev.devce.rocketnautics.content.orbit.universe.CubePlanet planet,String name,Vector3D center,double radius,boolean star) {}
    private record Tag(String name,float x,float y,double score) {}
    private static final ArrayList<Tag> tags=new ArrayList<>();
    private static final Matrix4f inverse=new Matrix4f();
    private static Vec3 eye;
    private static Body hit;
    private static String tracking,focused;
    private static long since;
    /** North-up X/Z bearings in the same inertial frame as the sky renderer.
     * Data only: the optional HUD never needs to load Orekit types. */
    public static double[][] radarContacts(){
        if(!DeepSpaceHandler.hasReceivedPosition())return new double[0][];
        var date=DeepSpaceHandler.getRenderDate(0f);
        var orbit=DeepSpaceHandler.getReceivedPosition();
        var origin=orbit.getPosition(date);
        var result=new ArrayList<double[]>();
        for(var p:DeepSpaceHandler.getUniverse().getPlanets()){
            if(!(p.radius()>0))continue;
            var v=orbit.getFrame().getStaticTransformTo(p.orekitFrame(),date).transformPosition(origin).negate();
            if(!(v.getNorm()>p.radius()))continue;
            result.add(new double[]{v.getX(),v.getY(),v.getZ(),p.radius(),p.extras().star()?1:0,
                p.linkedDimension()!=null?1:0,NavText.name(p).equals(focused)?1:0});
        }
        return result.toArray(double[][]::new);
    }
    static String focus(){return focused;}
    static void reset(){tags.clear();eye=null;hit=null;focused=null;}
    static void project(RenderLevelStageEvent event,AbsoluteDate date,boolean names){
        var camera=event.getCamera();
        eye=camera.getPosition();
        var view=new Matrix4f(event.getProjectionMatrix()).rotate(camera.rotation().conjugate(new org.joml.Quaternionf()));
        inverse.set(view).invert();
        if(!names)return;
        var orbit=DeepSpaceHandler.getReceivedPosition();
        var origin=orbit.getPosition(date);
        var bodies=new ArrayList<Body>();
        for(var p:DeepSpaceHandler.getUniverse().getPlanets()){
            if(!(p.radius()>0))continue;
            var center=orbit.getFrame().getStaticTransformTo(p.orekitFrame(),date).transformPosition(origin).negate();
            if(!(center.getNorm()>p.radius()))continue;
            bodies.add(new Body(p,NavText.name(p),center,p.radius(),p.extras().star()));
        }
        // Ray through the reticle. Compare front intersections, not distances to centers.
        var ray=inverse.transform(new Vector4f(0,0,0,1));
        var aim=new Vector3D(ray.x,ray.y,ray.z).normalize();
        double nearest=Double.POSITIVE_INFINITY;
        for(var b:bodies){
            double along=b.center.dotProduct(aim);
            if(along<=0)continue;
            double gap=b.radius*b.radius-(b.center.getNormSq()-along*along);
            if(gap<0)continue;
            double front=along-Math.sqrt(gap);
            if(front<nearest){nearest=front;hit=b;}
        }
        outer:for(var b:bodies){
            double d=b.center.getNorm();
            if(b.star || d/b.radius>=4000)continue;
            var dir=b.center.normalize();
            var v=view.transform(new Vector4f((float)dir.getX(),(float)dir.getY(),(float)dir.getZ(),0));
            if(!(v.w>0))continue;
            float x=v.x/v.w,y=v.y/v.w;
            if(!(Math.abs(x)<.96f && Math.abs(y)<.9f))continue;
            for(var other:bodies){
                if(other==b)continue;
                double along=other.center.dotProduct(dir);
                if(along<=0 || along>=d)continue;
                if(other.center.getNormSq()-along*along<other.radius*other.radius)continue outer;
            }
            tags.add(new Tag(b.name,x,y,x*x+y*y));
        }
        tags.sort(Comparator.comparingDouble(Tag::score));
    }
    // Sable's Level.clip visits moving sublevels. A glass window is an aperture;
    // solid copycats and the deck still block the ray. No depth readback or block render changes.
    static boolean clear(double x,double y){
        var mc=Minecraft.getInstance();
        if(eye==null || mc.player==null || mc.level==null)return false;
        var v=inverse.transform(new Vector4f((float)x,(float)y,0,1));
        if(!v.isFinite())return false;
        Vec3 end=eye.add(new Vec3(v.x,v.y,v.z).normalize().scale(192));
        var query=new ClipContext(eye,end,ClipContext.Block.OUTLINE,ClipContext.Fluid.NONE,mc.player);
        checking.set(true);
        try{return mc.level.clip(query).getType()==HitResult.Type.MISS;}
        finally{checking.remove();}
    }
    private static final ThreadLocal<Boolean> checking=new ThreadLocal<>();
    public static boolean window(BlockState s,BlockGetter world,BlockPos pos){
        if(checking.get()!=Boolean.TRUE)return false;
        if(s.hasBlockEntity() && world.getBlockEntity(pos) instanceof com.copycatsplus.copycats.foundation.copycat.ICopycatBlockEntity cc)
            s=cc.getMaterial();
        return s.is(Blocks.GLASS) || s.is(Blocks.GLASS_PANE) || s.is(Blocks.TINTED_GLASS)
            || s.getBlock() instanceof StainedGlassBlock || s.getBlock() instanceof StainedGlassPaneBlock;
    }
    static boolean visible(GuiGraphics g,int x,int y){
        return clear(2.0*x/g.guiWidth()-1,1-2.0*y/g.guiHeight());
    }
    /** Three diagonal samples cover a label box against full-height mullions and full-width transoms. */
    static boolean room(GuiGraphics g,int x,int y,int padX,int padY){
        return visible(g,x,y)&&visible(g,x-padX,y-padY)&&visible(g,x+padX,y+padY);
    }
    /** One label's occlusion verdict. Raycasts run at most every 100 ms, the shown state flips only
     * after two samples in a row agree, and a label unseen for 0.5 s starts over. */
    static final class Sight {
        private boolean shown,raw;
        private long next,seen;
        boolean due(){
            long now=System.nanoTime();
            if(now-seen>500_000_000L)next=0;
            seen=now;
            return next==0 || now>=next;
        }
        boolean feed(boolean value){
            if(next==0 || value==raw)shown=value;
            raw=value;next=seen+100_000_000L;
            return shown;
        }
        boolean shown(){return shown;}
    }
    static final Sight AIM=new Sight(),BEACON=new Sight(),BEACON_TAG=new Sight();
    private static final java.util.HashMap<String,Sight> cards=new java.util.HashMap<>(),labels=new java.util.HashMap<>();
    private static Sight sight(java.util.HashMap<String,Sight> map,String key){
        if(map.size()>32){long now=System.nanoTime();map.values().removeIf(s->now-s.seen>500_000_000L);}
        return map.computeIfAbsent(key,k->new Sight());
    }
    /** Lowest GUI row a label may reach: clear of the hotbar and the status bars, whose layers draw before ours. */
    private static int floor(GuiGraphics g,int x0,int x1){
        var gui=Minecraft.getInstance().gui;
        int c=g.guiWidth()/2,keep=24;
        if(x0<c+120 && x1>c-120)keep=Math.max(keep,Math.max(x0<c?gui.leftHeight:0,x1>c?gui.rightHeight:0));
        return g.guiHeight()-keep;
    }
    private static final int[] placedX=new int[4],placedY=new int[4],placedPad=new int[4];
    /** avoid is the navigation panel's box in GUI pixels, or null. */
    static void draw(GuiGraphics g,int[] avoid){
        var font=Minecraft.getInstance().font;
        int width=g.guiWidth(),height=g.guiHeight();
        int[] xs=placedX,ys=placedY,pads=placedPad;
        int drawn=0,checked=0;
        String id=hit!=null && (AIM.due()?AIM.feed(clear(0,0)):AIM.shown())?hit.planet.frame().getName():null;
        if(!java.util.Objects.equals(tracking,id)){tracking=id;since=System.nanoTime();}
        if(id!=null && System.nanoTime()-since>=260_000_000L){
            var link=hit.planet.linkedDimension();
            String kind=NavText.tr(hit.star?"kind.star":link!=null && link.allowedTransfer().allowToDimension()?"kind.enterable":"kind.observe");
            String title=hit.name+"   /   "+kind;
            String distance=NavText.tr("card.distance",NavText.km(hit.center.getNorm()));
            int left=width/2+16,top=height/2-32;
            int size=Math.min(width-left-4,Math.max(font.width(title),font.width(distance))+14);
            Sight card=size>48?sight(cards,id):null;
            if(card!=null && (card.due()?card.feed(room(g,left+size/2,top+13,size/2,11)):card.shown())){
                focused=id;
                g.fill(left,top,left+size,top+27,0xd713161b);
                g.fill(left,top,left+2,top+27,0xfff5ed36);
                AtlasType.add(title,left+6,top+4,0xfff5ed36,size-10);
                AtlasType.add(distance,left+6,top+15,0xffeef1ef,size-10);
            }
        }
        outer:for(var t:tags){
            if(focused!=null && (hit.name.equals(t.name) || (Math.abs(t.x)<.53 && Math.abs(t.y)<.32)))continue;
            if(drawn==4 || checked++>=8)break;
            int x=Math.round((1+t.x)*width/2),y=Math.round((1-t.y)*height/2);
            int cap=Math.min(112,width/3);
            int pad=(Math.min(font.width(t.name),cap)+1)/2+5;
            int cy=y<30?y+20:y-20;
            if(x-pad<2 || x+pad>width-2 || cy+7>floor(g,x-pad,x+pad) || cy<8
                    || (avoid!=null && avoid[2]>avoid[0] && x-pad<avoid[2]+4 && x+pad>avoid[0]-4 && cy-7<avoid[3]+4 && cy+6>avoid[1]-4))continue;
            for(int i=0;i<drawn;i++)if(Math.abs(xs[i]-x)<pads[i]+pad+4 && Math.abs(ys[i]-cy)<26)continue outer;
            Sight tag=sight(labels,t.name);
            if(!(tag.due()?tag.feed(visible(g,x,y) && room(g,x,cy,pad,5)):tag.shown()))continue;
            xs[drawn]=x;ys[drawn]=cy;pads[drawn++]=pad;
            g.fill(x-pad,cy-7,x+pad,cy+6,0xd718191e);
            g.fill(x-pad,cy-7,x-pad+2,cy+6,0xfff5ed36);
            AtlasType.center(t.name,x,cy-4,0xfff5f6f2,cap);
            int stem=cy<y?cy+6:y+5;
            g.fill(x,stem,x+1,stem+9,0xbef5ed36);
        }
    }
}
