package dev.afterglowbliss;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Objects;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.neoforged.fml.ModList;

/** Manually paint an HTML document above the planet pass but below the transition tiles.
 * Keep Apricity optional. A line keeps its slot while its text and alignment persist, and a
 * slot only rewrites the text or style values that actually changed. */
final class AtlasType {
    private static final String ROOT="com.sighs.apricityui.";
    // render.Drawer.REPAINT. Text and inline style writes already mark their own layout.
    private static final int COUNT=64,REPAINT=1;
    private static final Object[] elements=new Object[COUNT];
    private static final String[] labels=new String[COUNT];
    private static final int[] repeats=new int[COUNT],lefts=new int[COUNT],tops=new int[COUNT],colors=new int[COUNT],
        widths=new int[COUNT],spans=new int[COUNT],lineRepeat=new int[COUNT],lineSlot=new int[COUNT];
    private static final int[] sizes=new int[COUNT];
    private static final boolean[] shown=new boolean[COUNT],centers=new boolean[COUNT],clips=new boolean[COUNT],taken=new boolean[COUNT];
    private static Object doc,body;
    private static long generation;
    private static float scale;
    private static Method remove,active,refreshed,apply,viewport,scaleOf,scissor,push,pop,draw,style,text,dirty,find;
    private static Field root;
    private static boolean disabled;
    /** max>0 caps the text at that many GUI pixels: an ellipsis in HTML, a plain cut in the vanilla font. */
    private record Line(String label,int x,int y,int color,int max,boolean centered,int size){}
    static void headline(String label,int x,int y,int color,int max){lines.add(new Line(label,x,y,color,max,false,18));}
    private static final ArrayList<Line> lines=new ArrayList<>();
    static void add(String label,int x,int y,int color){lines.add(new Line(label,x,y,color,0,false,0));}
    static void add(String label,int x,int y,int color,int max){lines.add(new Line(label,x,y,color,Math.max(1,max),false,0));}
    static void center(String label,int x,int y,int color){lines.add(new Line(label,x,y,color,0,true,0));}
    static void center(String label,int x,int y,int color,int max){lines.add(new Line(label,x,y,color,Math.max(1,max),true,0));}
    private static void drop(){
        if(doc!=null)try{remove.invoke(doc);}catch(ReflectiveOperationException|RuntimeException ignored){}
        doc=body=null;Arrays.fill(elements,null);Arrays.fill(labels,null);Arrays.fill(shown,false);
    }
    static void close(){drop();lines.clear();disabled=false;}
    private static void bind() throws ReflectiveOperationException {
        Class<?> d=Class.forName(ROOT+"init.Document"),el=Class.forName(ROOT+"init.Element"),
                mask=Class.forName(ROOT+"render.Mask");
        remove=d.getMethod("remove");active=d.getMethod("isActive");
        refreshed=d.getMethod("getRefreshGeneration");
        dirty=d.getMethod("markDirty",int.class);
        apply=d.getMethod("applyViewport",boolean.class);
        viewport=d.getMethod("getViewport");
        scaleOf=viewport.getReturnType().getMethod("renderScale");
        scissor=viewport.getReturnType().getMethod("scissorScale");
        push=mask.getMethod("pushScissorScale",double.class,PoseStack.class);
        pop=mask.getMethod("popScissorScale");
        draw=Class.forName(ROOT+"render.Base").getMethod("drawScreenDocument",PoseStack.class,d);
        style=el.getMethod("setInlineStyleCssText",String.class);
        text=el.getMethod("setTextContent",String.class);
        find=d.getMethod("getElementById",String.class);
        root=d.getField("body");
        doc=d.getMethod("create",String.class).invoke(null,"afterglow/atlas.html");
        if(doc==null)throw new IllegalStateException("Could not load atlas.html");
        d.getMethod("setManuallyRendered",boolean.class).invoke(doc,true);
        attach();
        com.mojang.logging.LogUtils.getLogger().info("Afterglow Atlas HTML typography ready");
    }
    /** (Re)read the nodes. A refresh rebuilds the DOM from the template, with every line hidden. */
    private static void attach() throws ReflectiveOperationException {
        for(int j=0;j<COUNT;j++)elements[j]=Objects.requireNonNull(find.invoke(doc,"line"+j));
        body=Objects.requireNonNull(root.get(doc));
        Arrays.fill(labels,null);Arrays.fill(shown,false);
        scale=0;generation=(long)refreshed.invoke(doc);
    }
    private static int span(int j){
        if(spans[j]<0)spans[j]=Minecraft.getInstance().font.width(labels[j])+6;
        return spans[j];
    }
    private static void render(GuiGraphics g) throws ReflectiveOperationException {
        if(doc!=null && !(boolean)active.invoke(doc))drop();
        if(doc==null)bind();
        else if((long)refreshed.invoke(doc)!=generation)attach();
        apply.invoke(doc,false);
        Object vp=viewport.invoke(doc);
        float k=(float)scaleOf.invoke(vp);
        boolean changed=false;
        if(k!=scale){
            style.invoke(body,"font-size:"+Math.round(9.4f/k)+"px;line-height:"+Math.round(11/k)+"px;");
            scale=k;changed=true;
        }
        int n=Math.min(lines.size(),COUNT);
        Arrays.fill(taken,false);
        // Keep each line in the slot that showed the same text last frame. Repeats are numbered in queue order.
        for(int i=0;i<n;i++){
            Line l=lines.get(i);
            int rep=0;
            for(int p=0;p<i;p++){Line o=lines.get(p);if(o.centered==l.centered && o.label.equals(l.label))rep++;}
            lineRepeat[i]=rep;lineSlot[i]=-1;
            for(int j=0;j<COUNT;j++)if(shown[j] && !taken[j] && centers[j]==l.centered && repeats[j]==rep && l.label.equals(labels[j])){
                lineSlot[i]=j;taken[j]=true;break;
            }
        }
        // Unmatched text prefers a released slot on the same row, then any released slot,
        // then a hidden slot that still holds this text, then any hidden slot.
        for(int i=0;i<n;i++)if(lineSlot[i]<0){
            Line l=lines.get(i);
            int top=Math.round((l.y-1)/k),best=-1,score=-1;
            for(int j=0;j<COUNT && score<3;j++){
                if(taken[j])continue;
                int s=!shown[j]?(l.label.equals(labels[j])?1:0):centers[j]==l.centered && tops[j]==top?3:2;
                if(s>score){score=s;best=j;}
            }
            lineSlot[i]=best;taken[best]=true;
        }
        for(int i=0;i<n;i++){
            Line l=lines.get(i);
            int j=lineSlot[i];
            if(!l.label.equals(labels[j])){text.invoke(elements[j],l.label);labels[j]=l.label;spans[j]=-1;changed=true;}
            repeats[j]=lineRepeat[i];
            // Centered text hugs its vanilla width and clips only past max. Capped left text always clips at max.
            boolean clip=l.max>0 && (!l.centered || span(j)-6>l.max);
            int w=l.centered?(clip?l.max+6:span(j)):clip?l.max:0;
            int left=Math.round((l.centered?l.x-w/2:l.x)/k),top=Math.round((l.y-1)/k),width=Math.round(w/k);
            if(shown[j] && lefts[j]==left && tops[j]==top && colors[j]==l.color && widths[j]==width
                    && centers[j]==l.centered && clips[j]==clip && sizes[j]==l.size)continue;
            sizes[j]=l.size;
            // An ellipsis needs a clipping box. Its 2px padding keeps tall glyphs inside.
            style.invoke(elements[j],"display:block;left:"+left+"px;top:"+(clip?top-2:top)+"px;color:#"
                +Integer.toHexString(l.color|0xff000000).substring(2)+";"
                +(l.size>0?"font-weight:bold;font-size:"+Math.round(l.size/k)+"px;line-height:"+Math.round((l.size+3)/k)+"px;":"")
                +(w>0?"width:"+width+"px;":"")+(l.centered?"text-align:center;":"")
                +(clip?"padding:2px 0;overflow:hidden;text-overflow:ellipsis;":""));
            shown[j]=true;lefts[j]=left;tops[j]=top;colors[j]=l.color;widths[j]=width;centers[j]=l.centered;clips[j]=clip;changed=true;
        }
        for(int j=0;j<COUNT;j++)if(shown[j] && !taken[j]){style.invoke(elements[j],"display:none;");shown[j]=false;changed=true;}
        if(changed)dirty.invoke(doc,REPAINT);
        g.flush();
        var pose=g.pose();
        pose.pushPose();
        try{
            pose.scale(k,k,1);
            push.invoke(null,scissor.invoke(vp),pose);
            try{draw.invoke(null,pose,doc);}finally{pop.invoke(null);}
        }finally{pose.popPose();}
    }
    /** Draw the queued lines. The first 64 use the HTML document; any further lines use the vanilla font. */
    static void paint(GuiGraphics g){
        if(lines.isEmpty())return;
        int from=0;
        if(!disabled && ModList.get().isLoaded("apricityui")){
            try{render(g);from=Math.min(lines.size(),COUNT);}
            catch(ReflectiveOperationException|RuntimeException|LinkageError problem){
                disabled=true;
                com.mojang.logging.LogUtils.getLogger().warn("Afterglow Atlas HTML fallback",problem);
            }
        }
        var font=Minecraft.getInstance().font;
        for(int i=from;i<lines.size();i++){
            Line l=lines.get(i);
            String s=l.max>0 && font.width(l.label)>l.max?font.plainSubstrByWidth(l.label,l.max):l.label;
            g.drawString(font,s,l.centered?l.x-font.width(s)/2:l.x,l.y,l.color,false);
        }
        lines.clear();
    }
}
