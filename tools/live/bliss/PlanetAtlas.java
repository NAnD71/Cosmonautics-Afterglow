package dev.afterglowbliss;

import dev.devce.rocketnautics.client.DeepSpaceHandler;
import dev.devce.rocketnautics.content.orbit.universe.CubePlanet;
import dev.devce.rocketnautics.shaded.hipparchus.geometry.euclidean.threed.Vector3D;
import java.util.*;
import com.google.gson.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.Screen;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import static java.lang.Math.*;

@EventBusSubscriber(modid="afterglow_bliss",value=Dist.CLIENT)
public final class PlanetAtlas extends Screen {
    private static final KeyMapping MAP=new KeyMapping("key.afterglow_bliss.atlas",78,"Afterglow");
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

    private static final int GOLD=0xfffcea00, WHITE=0xffedf0ef, GRAY=0xffa2adb1,
        INK=0xff171719, LINE=0xff40474d, MINT=0xff78dfb2;
    private record Node(CubePlanet body,String name,double distance,double phase,int color){
        boolean land(){return body.linkedDimension()!=null && body.linkedDimension().allowedTransfer().allowToDimension();}
        String dimension(){return body.linkedDimension()==null?"--":body.linkedDimension().key().location().toString();}
    }
    private final List<Node> nodes=new ArrayList<>();
    private long opened=System.nanoTime();
    private int index,first,count,left,right,top,bottom,hover=-1;
    private boolean dossier,spread,trade;
    private int resourceRow,resourceTop,resourceGap;
    private final Map<String,Boolean> textures=new HashMap<>();
    private java.lang.reflect.Method feed,openTrade;
    private JsonObject chart=new JsonObject(),market;
    private boolean linked;
    private int until;
    private static String value(JsonObject o,String key,String fallback){
        return o!=null&&o.has(key)&&o.get(key).isJsonPrimitive()?o.get(key).getAsString():fallback;
    }
    private void sync(){
        if(!linked){
            linked=true;
            try{
                var bridge=Class.forName("dev.afterglow.ui.AtlasLink");
                feed=bridge.getMethod("snapshot");openTrade=bridge.getMethod("open",String.class);
            }catch(ReflectiveOperationException|LinkageError ignored){feed=null;}
        }
        if(feed==null)return;
        try{
            var view=(JsonObject)feed.invoke(null);
            chart=view.getAsJsonObject("chart");market=view.getAsJsonObject("market");
        }catch(ReflectiveOperationException|LinkageError failure){feed=null;market=null;}
    }
    private String key(Node n){return n.body.linkedDimension()==null?n.body.frame().getName():n.dimension();}
    private JsonObject spec(Node n){
        return chart.has("map")?chart.getAsJsonObject("map").getAsJsonObject(key(n)):null;
    }
    private String name(Node n){return value(spec(n),"name",n.name);}
    private int accent(Node n){
        String a=value(spec(n),"accent","");
        return a.matches("#[0-9A-Fa-f]{6}")?0xff000000|Integer.parseInt(a.substring(1),16):n.color;
    }
    private JsonArray goods(Node n){
        var meta=spec(n);return meta!=null&&meta.has("resources")?meta.getAsJsonArray("resources"):new JsonArray();
    }
    private void market(Node n){
        if(market==null||openTrade==null||goods(n).isEmpty())return;
        try{openTrade.invoke(null,value(goods(n).get(resourceRow).getAsJsonObject(),"item",""));}
        catch(ReflectiveOperationException error){com.mojang.logging.LogUtils.getLogger().warn("Cannot open market",error);}
    }
    private boolean image(GuiGraphics g,Node n,String prop,int x,int y,int w,int h){
        String path=value(spec(n),prop,"");if(path.isBlank())return false;
        var id=ResourceLocation.tryParse(path);
        if(id==null||!path.endsWith(".png")||!textures.computeIfAbsent(path,k->minecraft.getResourceManager().getResource(id).isPresent()))return false;
        com.mojang.blaze3d.systems.RenderSystem.enableBlend();
        g.blit(id,x,y,0,0,w,h,w,h);
        com.mojang.blaze3d.systems.RenderSystem.disableBlend();return true;
    }
    private long change;
    private net.minecraft.client.renderer.texture.DynamicTexture rings;
    private net.minecraft.resources.ResourceLocation ringId;
    private int ringSelection=-1;
    private int ringRadius=-1;
    // Tile sweep: 7·17 + 4·13 ms of stagger plus 128 ms per tile stays within 300 ms. The radar opens in 400 ms.
    private static final int SWEEP=300,OPEN=400;
    private static double elapsed(long start){return (System.nanoTime()-start)/1e6;}
    private static double unit(double t){return max(0,min(1,t));}

    private PlanetAtlas(){
        super(NavText.message("atlas.title"));
        sync();load();
    }
    /** Build the body list. Retried every tick while the system data has not arrived. */
    private void load(){
        var u=DeepSpaceHandler.getUniverse();
        if(u==null)return;
        var sun=u.getPlanets().stream().filter(p->p.extras().star()).findFirst().orElse(null);
        var date=DeepSpaceHandler.getPredictedUniverseDate(0);
        for(var p:u.getPlanets()){
            if(!(p.radius()>0))continue;
            double dist=nodes.size()+1,angle=dist*2.4;
            if(sun!=null && date!=null){
                var pos=p.orekitFrame().getStaticTransformTo(sun.orekitFrame(),date).transformPosition(Vector3D.ZERO);
                dist=pos.getNorm();angle=atan2(pos.getZ(),pos.getX());
            }
            nodes.add(new Node(p,NavText.name(p),dist,angle,NavText.color(p)));
        }
        nodes.sort(Comparator.comparingDouble(Node::distance));
        double ax=0,ay=0;int total=0;
        for(Node n:nodes)if(n.distance>0){ax+=cos(n.phase);ay+=sin(n.phase);total++;}
        spread=total>2 && hypot(ax,ay)>0.8*total;
        for(int i=0;i<nodes.size();i++)if(nodes.get(i).dimension().equals("minecraft:overworld"))index=i;
        String focus=PlanetNames.focus();
        if(focus!=null && dev.devce.rocketnautics.api.orbit.DeepSpaceHelper.isDeepSpace())
            for(int i=0;i<nodes.size();i++)if(nodes.get(i).body.frame().getName().equals(focus))index=i;
        opened=System.nanoTime();ringRadius=-1;
    }
    @Override public void tick(){if(nodes.isEmpty())load();if(++until%10==0)sync();}
    @Override public boolean isPauseScreen(){return false;}
    private void text(GuiGraphics g,String s,int x,int y,int c){AtlasType.add(s,x,y,c);}
    private void text(GuiGraphics g,String s,int x,int y,int c,int max){AtlasType.add(s,x,y,c,max);}
    private void dot(GuiGraphics g,int x,int y,int r,int c){g.fill(x-r,y-r,x+r+1,y+r+1,c);}
    private void select(int i){resourceRow=0;if(!nodes.isEmpty())index=Math.floorMod(i,nodes.size());}
    private void flip(){trade=false;resourceRow=0;dossier=!dossier;change=System.nanoTime();}
    private void action(){
        if(nodes.isEmpty())return;
        if(!dossier){flip();return;}
        Node n=nodes.get(index);
        if(trade){market(n);return;}
        if(!n.land())return;
        // Prefill the current position or entry estimate when it is on that world.
        String at=EntryBeacon.here(n.body.linkedDimension().key().location());
        minecraft.setScreen(new ChatScreen("/agmark "+n.dimension()+" "+(at==null?"":at)));
    }
    @Override public boolean keyPressed(int key,int scan,int mods){
        if(dossier&&key==258&&!nodes.isEmpty()&&!goods(nodes.get(index)).isEmpty()){trade=!trade;change=System.nanoTime();return true;}
        if(dossier&&trade&&(key==264||key==265)&&!nodes.isEmpty()&&!goods(nodes.get(index)).isEmpty()){
            resourceRow=Math.floorMod(resourceRow+(key==264?1:-1),goods(nodes.get(index)).size());return true;
        }
        if(key==32 && !dossier){spread=!spread;return true;}
        if(key==256 && dossier){flip();return true;}
        if(key==257 || key==335){action();return true;}
        if(key>=262 && key<=265){select(index+(key==262 || key==264?1:-1));return true;}
        if(MAP.matches(key,scan)){onClose();return true;}
        return super.keyPressed(key,scan,mods);
    }
    @Override public boolean mouseScrolled(double x,double y,double dx,double dy){
        if(dy!=0){if(trade)keyPressed(dy<0?264:265,0,0);else select(index+(dy<0?1:-1));}return true;
    }
    @Override public boolean mouseClicked(double x,double y,int b){
        if(b!=0)return false;
        if(dossier&&!nodes.isEmpty()&&x>=left&&x<right){
            if(y>=top+29&&y<top+49&&!goods(nodes.get(index)).isEmpty()){trade=x>=(left+right)/2;change=System.nanoTime();return true;}
            if(trade&&resourceGap>0&&y>=resourceTop&&y<resourceTop+goods(nodes.get(index)).size()*resourceGap){
                resourceRow=(int)(y-resourceTop)/resourceGap;return true;
            }
        }
        if(x>=right-52 && x<right && y>=top-28 && y<top){if(dossier)flip();else onClose();return true;}
        if(x>=left && x<right && y>=bottom-22 && y<=bottom){action();return true;}
        if(!dossier && hover>=0){if(index==hover)flip();else select(hover);return true;}
        return false;
    }
    @Override public void render(GuiGraphics g,int mx,int my,float partial){
        right=width-16; left=right-min(227,width*2/5);top=height<265?35:43;bottom=height-27;
        hover=-1;
        g.fillGradient(0,0,width,height,0xff10131a,0xff090b10);
        if(!nodes.isEmpty()){
            Node target=nodes.get(index);
            if(image(g,target,"background",0,0,width,height))g.fill(0,0,width,height,0xd6090b11);
            g.fillGradient(0,0,left,height,0x23000000|(accent(target)&0xffffff),0x00101218);
        }
        for(int x=16;x<left-7;x+=35)g.fill(x,top,x+1,bottom,0x0effffff);
        for(int y=top;y<bottom;y+=35)g.fill(16,y,left-7,y+1,0x0effffff);
        double sec=elapsed(opened)*.001;
        for(int i=1;i<=89;i++){
            int x=16+(int)((i*1013.43+sec*(1+i%5)*.55)%max(1,left-25));
            int y=top+(int)(i*i*17.31%max(1,bottom-top));
            g.fill(x,y,x+1,y+1,((int)(72+44*sin(sec*.83+i))<<24)|0xd5e3f9);
        }
        g.fill(left-6,top-2,right+5,bottom+4,0xeb15161a);
        g.fill(0,0,width,35,0xff151519);
        g.fill(0,bottom+8,width,height,0xed17171a);
        g.fill(16,14,47,30,GOLD);
        text(g,dossier?" 02":" 01",21,18,INK);
        text(g,NavText.tr(dossier?"atlas.header_file":"atlas.header"),56,18,WHITE);
        boolean shut=mx>=right-52 && mx<right && my>=top-28 && my<top;
        if(shut)g.fill(right-52,14,right,30,LINE);
        text(g,NavText.tr(dossier?"atlas.back":"atlas.close"),right-42,18,shut?WHITE:GRAY);
        g.fill(16,35,right,36,LINE);
        if(nodes.isEmpty()){text(g,NavText.tr("atlas.empty"),20,top,WHITE,width-40);AtlasType.paint(g);return;}
        Node n=nodes.get(index);
        if(dossier)details(g,n);else radar(g,n,mx,my);
        boolean enabled=!dossier||(trade?market!=null:n.land());
        boolean hot=mx>=left && mx<right && my>=bottom-22 && my<bottom;
        g.fill(left,bottom-22,right,bottom,enabled?(hot?WHITE:GOLD):LINE);
        text(g,trade?(market==null?"市场未连接":"查看挂单    /    ENTER"):NavText.tr(!dossier?"atlas.open_file":enabled?"atlas.set_beacon":"atlas.no_entry"),left+9,bottom-15,
            enabled?INK:GRAY,right-left-18);
        String key=MAP.getTranslatedKeyMessage().getString();
        text(g,trade?"↑ ↓   选择资源      /      TAB   星球资料      /      ← →   切换天体":dossier&&!goods(n).isEmpty()?"TAB   资源行情      /      ← →   切换天体      /      ESC   星图":NavText.tr(dossier?"atlas.footer_file":"atlas.footer_map",key),16,height-17,GRAY,width-32);
        AtlasType.paint(g);if(change!=0 && elapsed(change)<SWEEP)matrix(g);
    }
    private void radar(GuiGraphics g,Node n,int mx,int my){
        double lift=1-pow(1-unit(elapsed(opened)/OPEN),3);
        int cx=(left+8)/2,cy=(top+bottom)/2+6;
        int r=min(cx-30,(int)((bottom-top-42)*0.85));
        double tilt=0.96-0.49*lift;
        r=(int)(r*(0.48+lift*0.52));
        text(g,NavText.tr(spread?"atlas.orbit_spread":"atlas.orbit"),18,top+2,GRAY);
        g.fill(18,cy,left-10,cy+1,0xff283239);
        g.fill(cx,top+16,cx+1,bottom-12,0xff283239);
        int sx=cx,sy=cy;
        drawRings(g,cx,cy,r,tilt);
        for(int i=0;i<nodes.size();i++){
            Node a=nodes.get(i);
            double radius=a.distance==0?0:r*(0.21+0.79*i/max(1.,nodes.size()-1));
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
        text(g,name(n),tag+5,sy-16,INK,62);
        for(int k=-1;k<=1;k+=2)for(int j=-1;j<=1;j+=2){
            g.fill(sx+k*9,sy+j*9,sx+k*9+1,sy+j*5,GOLD);
            g.fill(sx+k*9,sy+j*9,sx+k*5,sy+j*9+1,GOLD);
        }
        text(g,NavText.tr(spread?"atlas.space_restore":"atlas.space_spread"),18,bottom-11,GRAY);
        text(g,NavText.tr("atlas.index",index+1,nodes.size()),left,top+2,GRAY);
        count=max(1,(bottom-top-43)/20);
        first=max(0,min(max(first,index-count+1),min(index,nodes.size()-count)));
        for(int i=first;i<min(nodes.size(),first+count);i++){
            Node a=nodes.get(i);
            int y=top+16+(i-first)*20;
            if(mx>=left && mx<right && my>=y && my<y+19)hover=i;
            g.fill(left,y,right,y+18,i==index?0xfff5f5f2:i==hover?LINE:0xff1d2429);
            if(i==index)g.fill(left,y,left+2,y+18,GOLD);
            if(!image(g,a,"icon",left+4,y+3,12,12))dot(g,left+10,y+9,2,accent(a));
            text(g,name(a),left+19,y+5,i==index?INK:WHITE,right-left-64);
            text(g,NavText.tr(a.land()?"atlas.row_entry":"kind.observe"),right-31,y+5,i==index?INK:a.land()?MINT:GRAY);
        }
        // Scroll track beside a list that does not fit.
        if(nodes.size()>count){
            int y0=top+16,h=count*20-2;
            g.fill(right+3,y0,right+5,y0+h,LINE);
            int t0=y0+h*first/nodes.size(),t1=y0+h*(first+count)/nodes.size();
            g.fill(right+3,t0,right+5,max(t1,t0+4),GRAY);
        }
    }
    // Rasterize once at device resolution. The opening motion scales the cached texture.
    private void drawRings(GuiGraphics g,int cx,int cy,int r,double tilt){
        if(r<1)return;
        int size=min(1536,max(256,(int)(2*(cx-27)*minecraft.getWindow().getGuiScale())));
        if(rings==null || ringRadius!=size || ringSelection!=index){
            if(rings==null || ringRadius!=size){
                releaseRings();
                rings=new net.minecraft.client.renderer.texture.DynamicTexture(size,size,true);
                ringId=minecraft.getTextureManager().register("afterglow_orbits",rings);
                ringRadius=size;
            }
            ringSelection=index;
            var image=new java.awt.image.BufferedImage(size,size,java.awt.image.BufferedImage.TYPE_INT_ARGB);
            var pen=image.createGraphics();
            try{
                pen.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING,java.awt.RenderingHints.VALUE_ANTIALIAS_ON);
                pen.setRenderingHint(java.awt.RenderingHints.KEY_STROKE_CONTROL,java.awt.RenderingHints.VALUE_STROKE_PURE);
                pen.translate(size*.5,size*.5);
                pen.scale(1,1/.47);
                for(int i=0;i<nodes.size();i++){
                    if(nodes.get(i).distance==0)continue;
                    double radius=(size*.5-3)*(.21+.79*i/max(1.,nodes.size()-1));
                    pen.setStroke(new java.awt.BasicStroke(i==index?1.65f:1.1f));
                    pen.setColor(new java.awt.Color(i==index?0xffc2b652:0xb36a818d,true));
                    pen.draw(new java.awt.geom.Ellipse2D.Double(-radius,-radius*.47,2*radius,2*radius*.47));
                }
            }finally{pen.dispose();}
            int[] pixels=((java.awt.image.DataBufferInt)image.getRaster().getDataBuffer()).getData();
            var nativeImage=rings.getPixels();
            for(int k=0;k<pixels.length;k++){
                int c=pixels[k];
                nativeImage.setPixelRGBA(k%size,k/size,(c&0xff00ff00)|((c>>>16)&255)|((c&255)<<16));
            }
            rings.upload();rings.setFilter(true,false);
        }
        int w=(int)round(r*size/(size-6.)),h=(int)round(w*tilt);
        com.mojang.blaze3d.systems.RenderSystem.enableBlend();
        g.blit(ringId,cx-w,cy-h,0,0,2*w,2*h,2*w,2*h);
        com.mojang.blaze3d.systems.RenderSystem.disableBlend();
    }
    private void releaseRings(){
        if(ringId!=null)minecraft.getTextureManager().release(ringId);
        rings=null;ringId=null;
    }
    @Override public void removed(){releaseRings();super.removed();}
    private void details(GuiGraphics g,Node n){
        int cx=(left+10)/2,cy=(top+bottom)/2,r=max(14,min(cx-32,(bottom-top-40)/2));
        g.flush();
        if(!Vault.portrait(n.body,cx,cy,r))text(g,NavText.tr("atlas.no_image"),cx-30,cy,GRAY);
        else if(Vault.sketch(n.body))text(g,"月面示意  /  地形待同步",18,top+14,GRAY,left-26);
        text(g,NavText.tr("atlas.figure",index+1,n.body.frame().getName()),18,top,GRAY,left-26);
        int color=accent(n),w=right-left;
        g.fill(left,top+1,left+3,top+22,color);
        AtlasType.headline(name(n),left+10,top+1,WHITE,w-13);
        var meta=spec(n);
        var items=goods(n);
        if(items.isEmpty())trade=false;
        if(!items.isEmpty()){
            int mid=(left+right)/2;
            g.fill(left,top+30,mid-1,top+47,trade?LINE:GOLD);
            g.fill(mid,top+30,right,top+47,trade?GOLD:LINE);
            text(g,"星球资料",left+6,top+34,trade?WHITE:INK,w/2-7);
            text(g,"资源行情",mid+6,top+34,trade?INK:WHITE,w/2-7);
        }else text(g,"//   OBSERVATION",left,top+33,GRAY,w);
        if(trade){rates(g,n,items);return;}
        int available=bottom-top-77;
        int step=max(13,min(32,available/6));
        String[] labels={"类型","半径","再入高度","环境","资源","探索"};
        var goods=new StringJoiner("  ·  ");for(var row:items)goods.add(value(row.getAsJsonObject(),"name",""));
        boolean visit=chart.has("visited")&&chart.getAsJsonArray("visited").contains(new JsonPrimitive(key(n)));
        String[] values={NavText.tr(n.body.extras().star()?"kind.star":n.land()?"atlas.kind_enterable":"atlas.kind_observed"),
            NavText.km(n.body.radius()),n.land()?NavText.blocks(n.body.linkedDimension().transitionHeight()):"—",
            value(meta,"environment","未登记")+(value(meta,"region","").isBlank()?"":" · "+value(meta,"region","")),items.isEmpty()?"未登记":goods.toString(),
            !n.land()?"仅观测":meta==null?"未登记":visit?"已到访":"未到访"};
        for(int j=0;j<labels.length;j++){
            int y=top+52+j*step;
            if(y+12>bottom-24)break;
            g.fill(left,y,right,y+1,0xff33353a);
            text(g,labels[j],left+2,y+max(2,(step-9)/2),GRAY,43);
            text(g,values[j],left+46,y+max(2,(step-9)/2),j==5&&visit?MINT:WHITE,w-47);
        }
        text(g,key(n),18,bottom-12,GRAY,left-28);
        if(chart.has("map")&&chart.has("visited")){
            int all=0,done=0;
            for(var body:nodes)if(body.land()&&spec(body)!=null){
                all++;if(chart.getAsJsonArray("visited").contains(new JsonPrimitive(key(body))))done++;
            }
            if(all>0&&left>220){
                int x=left-114;
                text(g,"到访   "+done+" / "+all,x,bottom-12,WHITE,60);
                g.fill(x+57,bottom-9,left-12,bottom-6,LINE);
                g.fill(x+57,bottom-9,x+57+45*done/all,bottom-6,color);
            }
        }
    }
    private void rates(GuiGraphics g,Node n,JsonArray items){
        int w=right-left;
        resourceRow=min(resourceRow,items.size()-1);
        resourceTop=top+54;
        resourceGap=max(12,min(22,(bottom-top-123)/items.size()));
        int y=resourceTop;
        for(int i=0;i<items.size();i++){
            var row=items.get(i).getAsJsonObject();
            String key=value(row,"item","");
            boolean on=i==resourceRow;
            g.fill(left,y,right,y+resourceGap-1,on?WHITE:0xff24262a);
            text(g,value(row,"name",key),left+5,y+(resourceGap-9)/2,on?INK:WHITE,w-75);
            text(g,"参考 "+value(chart.getAsJsonObject("prices"),key,"—"),right-67,y+(resourceGap-9)/2,on?INK:GRAY,66);
            y+=resourceGap;
        }
        if(market==null){text(g,"行情未连接",left,y+6,GRAY,w);return;}
        String id=value(items.get(resourceRow).getAsJsonObject(),"item","");
        var supply=new TreeMap<String,Integer>();
        var prices=new TreeMap<String,Double>();
        int count=0,blocked=0;double low=Double.MAX_VALUE;String source="";
        for(var el:market.getAsJsonArray("quotes")){
            var q=el.getAsJsonObject();if(!id.equals(value(q,"item","")))continue;
            if(!value(q,"blocked","").isBlank()){blocked++;continue;}
            count+=q.get("count").getAsInt();
            double price=q.get("price").getAsDouble()/q.get("count").getAsDouble();
            String node=value(q,"node","—");
            supply.merge(node,q.get("count").getAsInt(),Integer::sum);
            prices.merge(node,price,Math::min);
            if(price<low){low=price;source=value(q,"node","");}
        }
        int j=max(11,min(18,(bottom-24-y)/3));
        text(g,count==0?"暂无可领取挂单":String.format(Locale.ROOT,"最低 %.2f / 件   ·   %s",low,source),left,y+2,count==0?GRAY:GOLD,w);
        text(g,"在售 "+count+"    /    本季成交 "+value(market.getAsJsonObject("sold"),id,"0"),left,y+2+j,WHITE,w);
        text(g,blocked>0?"本服不兼容   "+blocked+" 单":"计价单位   /   跨服协议积分",left,y+2+2*j,blocked>0?0xffffac69:GRAY,w);
        int line=y+3*j+8;
        for(var seller:prices.entrySet()){
            if(line+12>bottom-24)break;
            String node=seller.getKey();
            g.fill(left,line-3,right,line-2,LINE);
            text(g,node,left+3,line,GRAY,w-94);
            text(g,String.format(Locale.ROOT,"%d 件   %.2f / 件",supply.get(node),seller.getValue()),right-90,line,WHITE,90);
            line+=17;
        }
    }
    private void matrix(GuiGraphics g){
        double t=elapsed(change);
        for(int x=0;x<8;x++)for(int y=0;y<5;y++){
            double k=1-unit((t-x*17-y*13)/128);
            if(k<=0)continue;
            int x0=16+(right-16)*x/8,y0=top+(bottom-top)*y/5;
            int x1=16+(right-16)*(x+1)/8,y1=top+(bottom-top)*(y+1)/5;
            g.fill(x0,y0,x0+(int)ceil((x1-x0)*k),y0+(int)ceil((y1-y0)*k),
                k<0.32 && (x+y)%4==0?GOLD:(x+y)%2==0?INK:0xff222a2f);
        }
    }
}
