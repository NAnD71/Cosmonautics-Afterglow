package dev.afterglowbliss;

import com.mojang.logging.LogUtils;
import java.lang.reflect.Method;
import java.util.Arrays;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/** Optional ApricityUI binding. All calls stay on the client thread, and the
 * same document is retained while the pilot changes dimension. */
@EventBusSubscriber(modid="afterglow_bliss",value=Dist.CLIENT)
public final class NavigationPanel {
    private static final String PATH="afterglow/flight.html";
    private static final String[] IDS={"mode","world","x","z","bearing","target","delta"};
    private static final Object[] nodes=new Object[IDS.length];
    private static final String[] last=new String[IDS.length];
    private static Method create,find,active,text,css,dirty,remove;
    private static Object document,panel,details;
    private static boolean disabled,visible,marked;
    private static long next,exitAt;
    private static void bind() throws ReflectiveOperationException {
        Class<?> doc=Class.forName("com.sighs.apricityui.init.Document");
        Class<?> el=Class.forName("com.sighs.apricityui.init.Element");
        active=doc.getMethod("isActive");
        create=doc.getMethod("create",String.class);
        remove=doc.getMethod("remove");
        find=doc.getMethod("getElementById",String.class);
        text=el.getMethod("setTextContent",String.class);
        css=el.getMethod("setClassName",String.class);
        dirty=doc.getMethod("markDirty",int.class);
    }
    private static Object node(String id) throws ReflectiveOperationException {
        var obj=find.invoke(document,id);
        if(obj==null)throw new IllegalStateException("Missing navigation element "+id);
        return obj;
    }
    private static void close(){
        if(document!=null)try{remove.invoke(document);}catch(ReflectiveOperationException|RuntimeException ignored){}
        exitAt=0;document=panel=details=null;visible=marked=false;
        Arrays.fill(nodes,null);Arrays.fill(last,null);next=0;
    }
    private static void disable(Throwable problem){
        close();disabled=true;
        LogUtils.getLogger().warn("Afterglow using native navigation panel",problem);
    }
    static void dismiss(){
        if(!visible)return;
        long now=System.nanoTime();
        if(exitAt!=0){if(now>=exitAt)hide();return;}
        try{
            css.invoke(panel,"flight leaving");
            dirty.invoke(document,7);
            exitAt=now+300_000_000L;
        }catch(ReflectiveOperationException|RuntimeException|LinkageError e){disable(e);}
    }
    static void hide(){
        exitAt=0;
        if(!visible)return;
        try{css.invoke(panel,"flight off");dirty.invoke(document,7);visible=false;next=0;}
        catch(ReflectiveOperationException|RuntimeException|LinkageError e){disable(e);}
    }
    @SubscribeEvent public static void leave(ClientPlayerNetworkEvent.LoggingOut event){close();disabled=false;}
    @SubscribeEvent public static void tick(ClientTickEvent.Post e){
        var mc=Minecraft.getInstance();
        if(mc.level==null || mc.screen!=null || mc.options.hideGui || mc.getDebugOverlay().showDebugScreen())hide();
    }
    static boolean show(String mode,String world,String x,String z,String bearing,String target,String delta){
        if(disabled || !ModList.get().isLoaded("apricityui"))return false;
        long now=System.nanoTime();
        if(exitAt!=0){visible=false;exitAt=0;}
        if(now<next && visible)return true;
        try{
            if(create==null)bind();
            if(document==null || !Boolean.TRUE.equals(active.invoke(document))){
                close();
                document=create.invoke(null,PATH);
                if(document==null)throw new IllegalStateException("AUI flight template unavailable");
                panel=node("flight");details=node("lock");
                for(int i=0;i<IDS.length;i++)nodes[i]=node(IDS[i]);
                LogUtils.getLogger().info("Afterglow ApricityUI navigation ready");
            }
            boolean changed=!visible;
            if(!visible){css.invoke(panel,"flight open");visible=true;}
            boolean hasTarget=!target.isEmpty();
            if(marked!=hasTarget){
                css.invoke(details,hasTarget?"lock":"lock off");
                marked=hasTarget;changed=true;
            }
            String[] values={mode,world,x,z,bearing,target,delta};
            for(int i=0;i<values.length;i++)if(!values[i].equals(last[i])){
                if(i==0)css.invoke(nodes[i],switch(mode){
                    case "预计再入" -> "approach";
                    case "等待同步" -> "waiting";
                    default -> "normal";
                });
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
