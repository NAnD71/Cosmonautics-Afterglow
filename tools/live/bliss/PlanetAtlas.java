package dev.afterglowbliss;

import dev.devce.rocketnautics.client.DeepSpaceHandler;
import dev.devce.rocketnautics.content.orbit.universe.CubePlanet;
import dev.devce.rocketnautics.shaded.hipparchus.geometry.euclidean.threed.Vector3D;
import java.util.*;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import static java.lang.Math.*;

@EventBusSubscriber(modid="afterglow_bliss",value=Dist.CLIENT)
public final class PlanetAtlas extends Screen {
    private static final KeyMapping MAP=new KeyMapping("行星导航地图",78,"Afterglow");
    private static boolean requested;
    @SubscribeEvent public static void keys(RegisterKeyMappingsEvent e){e.register(MAP);}
    static void request(){requested=true;}
    static void pollMap(){
        var mc=Minecraft.getInstance();
        while(MAP.consumeClick())requested=true;
        if(!requested)return;
        requested=false;
        if(mc.player!=null && mc.screen==null)mc.setScreen(new PlanetAtlas());
    }

    private static final int GOLD=0xfff6ed3b, WHITE=0xffedf0ef, GRAY=0xffa2adb1,
        INK=0xff14171a, LINE=0xff40474d, MINT=0xff7ce2d2;
    private record Node(CubePlanet body,String name,double distance,double phase,int color){
        boolean land(){return body.linkedDimension()!=null && body.linkedDimension().allowedTransfer().allowToDimension();}
        String dimension(){return body.linkedDimension()==null?"--":body.linkedDimension().key().location().toString();}
    }
    private final List<Node> nodes=new ArrayList<>();
    private final long opened=System.nanoTime();
    private int index,first,count,left,right,top,bottom,hover=-1;
    private boolean dossier,spread;
    private long change;
    private static double elapsed(long start){return (System.nanoTime()-start)/1e6;}
    private static double unit(double t){return max(0,min(1,t));}
    private static String number(double n){return String.format(Locale.ROOT,"%,.1f",n);}

    private PlanetAtlas(){
        super(Component.literal("行星导航地图"));
        var u=DeepSpaceHandler.getUniverse();
        if(u==null)return;
        var sun=u.getPlanets().stream().filter(p->p.extras().star()).findFirst().orElse(null);
        var date=DeepSpaceHandler.getPredictedUniverseDate(0);
        for(var p:u.getPlanets()){
            if(!(p.radius()>0))continue;
            String id=p.frame().getName();
            String name=p.linkedDimension()!=null?EntryBeacon.planetName(p.linkedDimension().key().location()):
                switch(id){case "sol"->"太阳";case "mars"->"火星";case "gas_giant"->"气态巨星";case "ice_world"->"冰封星";default->id;};
            int color=switch(name){
                case "太阳"->0xffffcd75;case "朱砂","火星"->0xffff865f;case "铜锈庭"->MINT;
                case "暮林星"->0xffbc9ffa;case "主世界"->0xff72c8fa;default->0xffcfd6d9;
            };
            double dist=nodes.size()+1,angle=dist*2.4;
            if(sun!=null && date!=null){
                var pos=p.orekitFrame().getStaticTransformTo(sun.orekitFrame(),date).transformPosition(Vector3D.ZERO);
                dist=pos.getNorm();angle=atan2(pos.getZ(),pos.getX());
            }
            nodes.add(new Node(p,name,dist,angle,color));
        }
        nodes.sort(Comparator.comparingDouble(Node::distance));
        double ax=0,ay=0;int total=0;
        for(Node n:nodes)if(n.distance>0){ax+=cos(n.phase);ay+=sin(n.phase);total++;}
        spread=total>2 && hypot(ax,ay)>0.8*total;
        for(int i=0;i<nodes.size();i++)if(nodes.get(i).name.equals("主世界"))index=i;
        String focus=PlanetNames.focus();
        if(focus!=null && dev.devce.rocketnautics.api.orbit.DeepSpaceHelper.isDeepSpace())
            for(int i=0;i<nodes.size();i++)if(nodes.get(i).body.frame().getName().equals(focus))index=i;
    }
    @Override public boolean isPauseScreen(){return false;}
    private void text(GuiGraphics g,String s,int x,int y,int c){AtlasType.add(s,x,y,c);}
    private void dot(GuiGraphics g,int x,int y,int r,int c){g.fill(x-r,y-r,x+r+1,y+r+1,c);}
    private void select(int i){if(!nodes.isEmpty())index=Math.floorMod(i,nodes.size());}
    private void flip(){dossier=!dossier;change=System.nanoTime();}
    private void action(){
        if(nodes.isEmpty())return;
        if(!dossier){flip();return;}
        Node n=nodes.get(index);
        if(n.land())minecraft.setScreen(new ChatScreen("/agmark "+n.dimension()+" "));
    }
    @Override public boolean keyPressed(int key,int scan,int mods){
        if(key==32 && !dossier){spread=!spread;return true;}
        if(key==256 && dossier){flip();return true;}
        if(key==257 || key==335){action();return true;}
        if(key>=262 && key<=265){select(index+(key==262 || key==264?1:-1));return true;}
        if(MAP.matches(key,scan)){onClose();return true;}
        return super.keyPressed(key,scan,mods);
    }
    @Override public boolean mouseScrolled(double x,double y,double dx,double dy){
        if(dy!=0)select(index+(dy<0?1:-1));return true;
    }
    @Override public boolean mouseClicked(double x,double y,int b){
        if(b!=0)return false;
        if(x>=right-52 && x<right && y>=top-28 && y<top){if(dossier)flip();else onClose();return true;}
        if(x>=left && x<right && y>=bottom-22 && y<=bottom){action();return true;}
        if(!dossier && hover>=0){if(index==hover)flip();else select(hover);return true;}
        return false;
    }
    @Override public void render(GuiGraphics g,int mx,int my,float partial){
        right=width-16; left=right-min(190,width*2/5);top=43;bottom=height-27;
        hover=-1;
        g.fill(0,0,width,height,0xec0b1015);
        g.fill(16,14,47,30,GOLD);
        text(g,dossier?" 02":" 01",21,18,INK);
        text(g,dossier?"星球资料  /  ARCHIVE":"行星导航  /  ATLAS",56,18,WHITE);
        text(g,dossier?"< 返回":"关闭  X",right-42,18,GRAY);
        g.fill(16,35,right,36,LINE);
        if(nodes.isEmpty()){text(g,"星系数据尚未同步，请稍后重新打开",20,top,WHITE);AtlasType.paint(g);return;}
        Node n=nodes.get(index);
        if(dossier)details(g,n);else radar(g,n,mx,my);
        boolean enabled=!dossier || n.land();
        boolean hot=mx>=left && mx<right && my>=bottom-22 && my<bottom;
        g.fill(left,bottom-22,right,bottom,enabled?(hot?WHITE:GOLD):LINE);
        text(g,!dossier?"ENTER   /   星球资料   >":enabled?"设置信标   /   输入 X Z":"不可再入",left+9,bottom-15,enabled?INK:GRAY);
        text(g,"↑ ↓  切换天体     ESC  "+(dossier?"返回星图":"退出"),16,height-17,GRAY);
        AtlasType.paint(g);if(change!=0 && elapsed(change)<840)matrix(g);
    }
    private void radar(GuiGraphics g,Node n,int mx,int my){
        double lift=1-pow(1-unit(elapsed(opened)/1120),3);
        int cx=(left+8)/2,cy=(top+bottom)/2+6;
        int r=min(cx-30,(int)((bottom-top-42)*0.85));
        double tilt=0.96-0.49*lift;
        r=(int)(r*(0.48+lift*0.52));
        text(g,spread?"ORBIT   /   展开示意":"ORBIT   /   轨道示意",18,top+2,GRAY);
        g.fill(18,cy,left-10,cy+1,0xff283239);
        g.fill(cx,top+16,cx+1,bottom-12,0xff283239);
        int sx=cx,sy=cy;
        for(int i=0;i<nodes.size();i++){
            Node a=nodes.get(i);
            double radius=a.distance==0?0:r*(0.21+0.79*i/max(1.,nodes.size()-1));
            int samples=(int)(radius*2.6);
            for(int j=0;j<samples;j++){
                double phi=2*PI*j/samples;
                dot(g,cx+(int)round(radius*cos(phi)),cy+(int)round(radius*tilt*sin(phi)),0,i==index?0xffb1a74d:LINE);
            }
            // Fan out nearly coincident bearings in schematic mode.
            double theta=(spread ? -1.2+i*2.4 : a.phase)+(1-lift)*0.7;
            int x=cx+(int)(radius*cos(theta)),base=cy+(int)(radius*tilt*sin(theta));
            int y=max(top+27,base-(int)(lift*(i==index?20:7)));
            g.fill(x,y,x+1,base+1,i==index?GOLD:GRAY);
            dot(g,x,base,1,GRAY);
            if(abs(mx-x)<9 && abs(my-y)<9)hover=i;
            int size=a.body.extras().star()?6:3;
            dot(g,x,y,size+2,0x30000000|(a.color&0xffffff));
            dot(g,x,y,size,a.color);
            if(i==index){sx=x;sy=y;}
        }
        int tag=max(18,min(sx+12,left-85));
        g.fill(tag,sy-19,tag+72,sy-5,GOLD);
        text(g,font.plainSubstrByWidth(n.name,62),tag+5,sy-16,INK);
        for(int k:new int[]{-1,1})for(int j:new int[]{-1,1}){
            g.fill(sx+k*9,sy+j*9,sx+k*9+1,sy+j*5,GOLD);
            g.fill(sx+k*9,sy+j*9,sx+k*5,sy+j*9+1,GOLD);
        }
        text(g,"SPACE   /   "+(spread?"还原方位":"展开轨道"),18,bottom-11,GRAY);
        text(g,"目标索引    "+(index+1)+" / "+nodes.size(),left,top+2,GRAY);
        count=max(1,(bottom-top-43)/20);
        first=max(0,min(max(first,index-count+1),min(index,nodes.size()-count)));
        for(int i=first;i<min(nodes.size(),first+count);i++){
            Node a=nodes.get(i);
            int y=top+16+(i-first)*20;
            if(mx>=left && mx<right && my>=y && my<y+19)hover=i;
            g.fill(left,y,right,y+18,i==index?0xff424645:i==hover?LINE:0xff1d2429);
            if(i==index)g.fill(left,y,left+2,y+18,GOLD);
            dot(g,left+10,y+9,2,a.color);
            text(g,font.plainSubstrByWidth(a.name,right-left-64),left+19,y+5,i==index?GOLD:WHITE);
            text(g,a.land()?"再入":"观测",right-31,y+5,a.land()?MINT:GRAY);
        }
    }
    private void details(GuiGraphics g,Node n){
        int cx=(left+10)/2,cy=(top+bottom)/2,r=min(cx-34,(bottom-top-29)/2);
        g.flush();
        if(!Vault.portrait(n.body,cx,cy,r))text(g,"暂无轨道影像",cx-30,cy,GRAY);
        text(g,"FIG. "+(index+1)+"   /   "+font.plainSubstrByWidth(n.body.frame().getName(),left-95),18,top,GRAY);
        text(g,font.plainSubstrByWidth(n.name,right-left),left,top,GOLD);
        var link=n.body.linkedDimension();
        String[] fields={"天体类型","半径","再入高度","关联维度"};
        String[] values={n.body.extras().star()?"恒星":n.land()?"可再入天体":"观测天体",
            number(n.body.radius()/1000)+" km",n.land()?number(link.transitionHeight())+" m":"--",n.dimension()};
        int gap=min(36,(bottom-top-40)/4);
        for(int j=0;j<4;j++){
            int y=top+17+gap*j;
            g.fill(left,y,right,y+1,LINE);
            text(g,fields[j],left,y+3,GRAY);
            text(g,font.plainSubstrByWidth(values[j],right-left),left,y+14,WHITE);
        }
    }
    private void matrix(GuiGraphics g){
        double t=elapsed(change);
        for(int x=0;x<8;x++)for(int y=0;y<5;y++){
            double k=1-unit((t-x*48-y*36)/360);
            if(k<=0)continue;
            int x0=16+(right-16)*x/8,y0=top+(bottom-top)*y/5;
            int x1=16+(right-16)*(x+1)/8,y1=top+(bottom-top)*(y+1)/5;
            g.fill(x0,y0,x0+(int)ceil((x1-x0)*k),y0+(int)ceil((y1-y0)*k),
                k<0.32 && (x+y)%4==0?GOLD:(x+y)%2==0?INK:0xff222a2f);
        }
    }
}
