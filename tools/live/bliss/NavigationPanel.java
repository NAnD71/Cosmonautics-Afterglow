package dev.afterglowbliss;

import com.mojang.logging.LogUtils;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Arrays;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent;

/** Optional ApricityUI binding. All calls stay on the client thread, and the
 * same document is retained while the pilot changes dimension. */
@EventBusSubscriber(modid="afterglow_bliss",value=Dist.CLIENT)
public final class NavigationPanel {
    /** The phase line. Java picks the #mode class from this, never from the displayed text. */
    enum Mode {
        NORMAL("normal"),APPROACH("approach");
        private final String css;
        Mode(String css){this.css=css;}
        String text(){return NavText.tr("mode."+css);}
    }
    private static final String PATH="afterglow/flight.html";
    private static final String[] IDS={"mode","world","x","z","bearing","target","delta","telemetry"};
    private static final Object[] nodes=new Object[IDS.length];
    private static final String[] last=new String[IDS.length];
    /** The panel's box in GUI pixels from the last committed layout. Empty while hidden. */
    static final int[] box=new int[4];
    private static Method create,find,active,refreshed,text,css,dirty,remove,persist,bounds,viewport,scale;
    private static Field rx,ry,rw,rh;
    private static Object document,panel,details;
    private static Mode shownMode;
    private static boolean disabled,visible,marked,persistent;
    private static long next,exitAt,pausedAt,generation;
    private static void bind() throws ReflectiveOperationException {
        Class<?> doc=Class.forName("com.sighs.apricityui.init.Document");
        Class<?> el=Class.forName("com.sighs.apricityui.init.Element");
        active=doc.getMethod("isActive");
        refreshed=doc.getMethod("getRefreshGeneration");
        create=doc.getMethod("create",String.class);
        remove=doc.getMethod("remove");
        persist=doc.getMethod("setReloadPersistent",boolean.class);
        find=doc.getMethod("getElementById",String.class);
        viewport=doc.getMethod("getViewport");
        scale=viewport.getReturnType().getMethod("renderScale");
        text=el.getMethod("setTextContent",String.class);
        css=el.getMethod("setClassName",String.class);
        bounds=el.getMethod("getBoundingClientRect");
        Class<?> rect=bounds.getReturnType();
        rx=rect.getField("x");ry=rect.getField("y");rw=rect.getField("width");rh=rect.getField("height");
        dirty=doc.getMethod("markDirty",int.class);
    }
    private static Object node(String id) throws ReflectiveOperationException {
        var obj=find.invoke(document,id);
        if(obj==null)throw new IllegalStateException("Missing navigation element "+id);
        return obj;
    }
    /** (Re)read the nodes. AUI's reload rebuilds the DOM from the template, so the panel starts hidden. */
    private static void attach() throws ReflectiveOperationException {
        panel=node("flight");details=node("lock");
        for(int i=0;i<IDS.length;i++)nodes[i]=i==7?find.invoke(document,IDS[i]):node(IDS[i]);
        Arrays.fill(last,null);Arrays.fill(box,0);shownMode=null;visible=marked=false;exitAt=next=0;
        generation=(long)refreshed.invoke(document);
    }
    private static void close(){
        if(document!=null)try{remove.invoke(document);}catch(ReflectiveOperationException|RuntimeException ignored){}
        exitAt=pausedAt=0;document=panel=details=null;shownMode=null;visible=marked=persistent=false;
        Arrays.fill(nodes,null);Arrays.fill(last,null);Arrays.fill(box,0);next=0;
    }
    private static void disable(Throwable problem){
        close();disabled=true;
        LogUtils.getLogger().warn("Afterglow using native navigation panel",problem);
    }
    /** GUI-pixel box of the panel. Reads the layout AUI already committed for the last frame. */
    private static void measure() throws ReflectiveOperationException {
        Object r=bounds.invoke(panel);
        float k=(float)scale.invoke(viewport.invoke(document));
        double x=rx.getDouble(r),y=ry.getDouble(r);
        box[0]=(int)Math.floor(x*k);box[1]=(int)Math.floor(y*k);
        box[2]=(int)Math.ceil((x+rw.getDouble(r))*k);box[3]=(int)Math.ceil((y+rh.getDouble(r))*k);
    }
    static void dismiss(){
        if(!visible)return;
        long now=System.nanoTime();
        if(exitAt!=0){if(now>=exitAt)off();return;}
        try{
            css.invoke(panel,"flight leaving");
            dirty.invoke(document,7);
            exitAt=now+300_000_000L;
        }catch(ReflectiveOperationException|RuntimeException|LinkageError e){disable(e);}
    }
    /** A screen, F1, F3 or the hud toggle hides the panel. Resuming within 3 s of the last hide skips the intro. */
    static void hide(){
        if(visible || pausedAt!=0)pausedAt=System.nanoTime();
        off();
    }
    private static void off(){
        exitAt=0;
        if(!visible)return;
        try{css.invoke(panel,"flight off");dirty.invoke(document,7);visible=false;next=0;Arrays.fill(box,0);}
        catch(ReflectiveOperationException|RuntimeException|LinkageError e){disable(e);}
    }
    // F3+T: drop both pages. They are created again from AUI's templates on the next frame.
    @SubscribeEvent public static void reload(RegisterClientReloadListenersEvent e){
        e.registerReloadListener((ResourceManagerReloadListener)resources->{close();AtlasType.close();});
    }
    @SubscribeEvent public static void leave(ClientPlayerNetworkEvent.LoggingOut event){close();disabled=false;}
    @SubscribeEvent public static void tick(ClientTickEvent.Post e){
        var mc=Minecraft.getInstance();
        if(mc.level==null || (mc.screen!=null && !(mc.screen instanceof ChatScreen)) || mc.options.hideGui
                || mc.getDebugOverlay().showDebugScreen())hide();
    }
    static boolean show(Mode mode,String world,String x,String z,String bearing,String target,String delta,String instruments){
        if(disabled || !ModList.get().isLoaded("apricityui"))return false;
        long now=System.nanoTime();
        if(exitAt!=0){visible=false;exitAt=0;}
        try{
            // AUI draws only persistent overlays over a vanilla screen. Chat is the one screen that keeps the panel.
            boolean chat=Minecraft.getInstance().screen instanceof ChatScreen;
            if(document!=null && persistent!=chat){persist.invoke(document,chat);persistent=chat;}
            if(now<next && visible)return true;
            if(create==null)bind();
            if(document==null || !Boolean.TRUE.equals(active.invoke(document))){
                close();
                document=create.invoke(null,PATH);
                if(document==null)throw new IllegalStateException("AUI flight template unavailable");
                attach();
                LogUtils.getLogger().info("Afterglow ApricityUI navigation ready");
            }else if((long)refreshed.invoke(document)!=generation)attach();
            if(visible)measure();
            boolean changed=!visible;
            if(!visible){css.invoke(panel,pausedAt!=0 && now-pausedAt<3_000_000_000L?"flight":"flight open");visible=true;pausedAt=0;}
            boolean hasTarget=!target.isEmpty();
            if(marked!=hasTarget){
                css.invoke(details,hasTarget?"lock":"lock off");
                marked=hasTarget;changed=true;
            }
            if(mode!=shownMode){css.invoke(nodes[0],mode.css);shownMode=mode;changed=true;}
            String[] values={mode.text(),world,x,z,bearing,target,delta,instruments};
            for(int i=0;i<values.length;i++)if(nodes[i]!=null && !values[i].equals(last[i])){
                text.invoke(nodes[i],values[i]);last[i]=values[i];changed=true;
            }
            if(changed)dirty.invoke(document,7);
            next=now+90_000_000L;
            return true;
        }catch(ReflectiveOperationException|RuntimeException|LinkageError e){
            disable(e);return false;
        }
    }
}
