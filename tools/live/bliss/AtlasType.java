package dev.afterglowbliss;

import java.lang.reflect.Method;
import java.util.ArrayList;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.neoforged.fml.ModList;

/** Manually paint an HTML document above the planet pass but below the transition tiles.
 * Keep Apricity optional and reuse clean DOM nodes while ship coordinates change. */
final class AtlasType {
    private static final String ROOT="com.sighs.apricityui.";
    private static final int COUNT=64;
    private static final Object[] elements=new Object[COUNT];
    private static final String[] labels=new String[COUNT],styles=new String[COUNT];
    private static Object doc;
    private static Method remove,active,apply,viewport,scale,scissor,push,pop,draw,style,text,dirty;
    private static boolean disabled;
    private record Line(String label,int x,int y,int color,boolean centered){}
    private static final ArrayList<Line> lines=new ArrayList<>();
    static void add(String label,int x,int y,int color){lines.add(new Line(label,x,y,color,false));}
    static void center(String label,int x,int y,int color){lines.add(new Line(label,x,y,color,true));}
    static void close(){
        if(doc!=null)try{remove.invoke(doc);}catch(ReflectiveOperationException ignored){}
        doc=null;lines.clear();disabled=false;
        java.util.Arrays.fill(elements,null);java.util.Arrays.fill(labels,null);java.util.Arrays.fill(styles,null);
    }
    private static void bind() throws ReflectiveOperationException {
        Class<?> d=Class.forName(ROOT+"init.Document"),el=Class.forName(ROOT+"init.Element"),
                mask=Class.forName(ROOT+"render.Mask");
        remove=d.getMethod("remove");active=d.getMethod("isActive");
        dirty=d.getMethod("markDirty",int.class);
        apply=d.getMethod("applyViewport",boolean.class);
        viewport=d.getMethod("getViewport");
        scale=viewport.getReturnType().getMethod("renderScale");
        scissor=viewport.getReturnType().getMethod("scissorScale");
        push=mask.getMethod("pushScissorScale",double.class,PoseStack.class);
        pop=mask.getMethod("popScissorScale");
        draw=Class.forName(ROOT+"render.Base").getMethod("drawScreenDocument",PoseStack.class,d);
        style=el.getMethod("setInlineStyleCssText",String.class);
        text=el.getMethod("setTextContent",String.class);
        doc=d.getMethod("create",String.class).invoke(null,"afterglow/atlas.html");
        if(doc==null)throw new IllegalStateException("Could not load atlas.html");
        d.getMethod("setManuallyRendered",boolean.class).invoke(doc,true);
        Method find=d.getMethod("getElementById",String.class);
        for(int j=0;j<COUNT;j++){
            elements[j]=java.util.Objects.requireNonNull(find.invoke(doc,"line"+j));
            styles[j]="display:none;";
        }
        com.mojang.logging.LogUtils.getLogger().info("Afterglow Atlas HTML typography ready");
    }
    private static void render(GuiGraphics g) throws ReflectiveOperationException {
        if(doc!=null && !(boolean)active.invoke(doc)){
            var pending=new ArrayList<>(lines);close();lines.addAll(pending);
        }
        if(doc==null)bind();
        apply.invoke(doc,false);
        Object vp=viewport.invoke(doc);
        float k=(float)scale.invoke(vp);
        boolean changed=false;
        for(int j=0;j<COUNT;j++){
            String css="display:none;";
            if(j<lines.size()){
                Line l=lines.get(j);
                int w=Minecraft.getInstance().font.width(l.label)+6;
                int x=l.centered?l.x-w/2:l.x;
                css="display:block;left:"+Math.round(x/k)+"px;top:"+Math.round((l.y-1)/k)
                    +"px;font-size:"+Math.round(9.4f/k)+"px;line-height:"+Math.round(11/k)
                    +"px;color:#"+Integer.toHexString(l.color|0xff000000).substring(2)+";"
                    +(l.centered?"width:"+Math.round(w/k)+"px;text-align:center;":"");
                if(!l.label.equals(labels[j])){
                    text.invoke(elements[j],l.label);labels[j]=l.label;changed=true;
                }
            }
            if(!css.equals(styles[j])){style.invoke(elements[j],css);styles[j]=css;changed=true;}
        }
        if(changed)dirty.invoke(doc,7);
        g.flush();
        var pose=g.pose();
        pose.pushPose();
        try{
            pose.scale(k,k,1);
            push.invoke(null,scissor.invoke(vp),pose);
            try{draw.invoke(null,pose,doc);}finally{pop.invoke(null);}
        }finally{pose.popPose();}
    }
    static void paint(GuiGraphics g){
        if(lines.isEmpty())return;
        if(!disabled && lines.size()<=COUNT && ModList.get().isLoaded("apricityui")){
            try{render(g);lines.clear();return;}
            catch(ReflectiveOperationException|RuntimeException|LinkageError problem){
                disabled=true;
                com.mojang.logging.LogUtils.getLogger().warn("Afterglow Atlas HTML fallback",problem);
            }
        }
        var font=Minecraft.getInstance().font;
        for(Line l:lines)g.drawString(font,l.label,l.centered?l.x-font.width(l.label)/2:l.x,l.y,l.color,false);
        lines.clear();
    }
}
