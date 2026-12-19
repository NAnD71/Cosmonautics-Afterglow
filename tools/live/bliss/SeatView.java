package dev.afterglowbliss;

import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import com.mojang.logging.LogUtils;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;
import java.util.UUID;

/** Only the old cockpit frame, before the HUD, bridges the client vehicle respawn. */
@EventBusSubscriber(modid="afterglow_bliss", value=Dist.CLIENT)
public final class SeatView {
    private static final ResourceLocation SPACE=ResourceLocation.parse("rocketnautics:deep_space");
    private static TextureTarget last;
    private static ResourceLocation source;
    private static UUID seat;
    private static float yaw,pitch;
    private static boolean restored;
    private static long saved, switched, ready;
    private static boolean armed;
    // Only the integrated server reads this flag. Never query Iris from its thread.
    static volatile boolean usingBliss;
    public static boolean restoringSameSeat(){
        if(!armed || seat==null)return false;
        var player=Minecraft.getInstance().player;
        return player!=null && player.getVehicle()!=null && seat.equals(player.getVehicle().getUUID());
    }
    private static long crossingAt;
    private static java.lang.ref.WeakReference<Object> connection=new java.lang.ref.WeakReference<>(null);
    public static boolean crossing(Object current){
        return current!=null && connection.get()==current && Util.getMillis()-crossingAt<900;
    }
    public static void begin(){
        if(!RenderSystem.isOnRenderThread() || last==null || !BlissBridge.active())return;
        var mc=Minecraft.getInstance();
        if(mc.player==null || mc.level==null || !source.equals(mc.level.dimension().location()) ||
                Util.getMillis()-saved>200 || (mc.player.getVehicle()!=null &&
                !mc.player.getVehicle().getUUID().equals(seat)))return;
        restored=false;
        armed=true;
        crossingAt=Util.getMillis();
        connection=new java.lang.ref.WeakReference<>(mc.getConnection());
        switched=ready=0;
        LogUtils.getLogger().info("SEATVIEW armed {} from {}",seat,source);
    }

    @SubscribeEvent
    public static void draw(RenderGuiEvent.Pre e){
        if(!BlissBridge.ENABLED)return;
        var mc=Minecraft.getInstance();
        usingBliss=mc.level!=null && mc.player!=null && BlissBridge.active();
        if(!usingBliss || mc.screen!=null || mc.getOverlay()!=null){
            reset(); return;
        }
        var dim=mc.level.dimension().location();
        boolean deep=SPACE.equals(dim);
        if(!deep && !BlissBridge.surface(dim)
                && !dev.devce.rocketnautics.client.DeepSpaceHandler.shouldRenderPlanetBeneath(mc.level)){
            reset(); return;
        }
        long now=Util.getMillis();
        var vehicle=mc.player.getVehicle();
        var target=mc.getMainRenderTarget();
        if(last!=null && (last.width!=target.viewWidth || last.height!=target.viewHeight))reset();
        // The destination position may be applied before startSeamlessTransition.
        // Keep that interpolated camera out of the saved cockpit frame as well.
        if(!armed && !deep && last!=null && now-saved<240 && dim.equals(source)
                && Math.abs(mc.gameRenderer.getMainCamera().getPosition().y-mc.player.getY())>=24){
            display(mc,1);return;
        }
        if(armed){
            if(dim.equals(source)){
                // A position packet can precede the dimension swap by a frame.
                // Never present the destination coordinates in the departing world.
                if(now-saved<400){display(mc,1);return;}
                reset(); return;
            }
            if(switched==0)switched=now;
            if(!restored && ready==0 && vehicle!=null && seat.equals(vehicle.getUUID())){
                // Sable converts local look angles on dismount. Both ends have the same seat,
                // so keep the old *local* aim, never the orientation of the old planet.
                LogUtils.getLogger().info("SEATVIEW local look {},{} -> {},{}",mc.player.getYRot(),mc.player.getXRot(),yaw,pitch);
                mc.player.setYRot(yaw); mc.player.yRotO=yaw; mc.player.setYHeadRot(yaw);
                mc.player.setXRot(pitch); mc.player.xRotO=pitch;
                restored=true;
            }
            boolean skyReady=!deep || dev.devce.rocketnautics.client.DeepSpaceHandler.hasReceivedPosition();
            if(ready==0 && (skyReady || now-switched>=350) && vehicle!=null && seat.equals(vehicle.getUUID()) &&
                    Math.abs(mc.gameRenderer.getMainCamera().getPosition().y-mc.player.getY())<24 &&
                    mc.level.hasChunkAt(mc.player.blockPosition())){
                ready=now;
                LogUtils.getLogger().info("SEATVIEW restored {} in {} ms skyReady={}",seat,now-switched,skyReady);
            }
            if(ready==0 && now-switched>600){
                ready=now;
                LogUtils.getLogger().warn("SEATVIEW timed out, returning control to live view");
            }
            // The first ready frame still covers the pose correction. Fade as soon as it is drawn.
            float motion=Math.max(Math.abs(net.minecraft.util.Mth.wrapDegrees(mc.player.getYRot()-yaw)),Math.abs(mc.player.getXRot()-pitch));
            float t=ready==0?0:Math.max(Math.clamp((now-ready)/520f,0f,1f),Math.clamp(motion/6f,0f,1f));
            if(t<1){
                display(mc,1-t*t*(3-2*t));
                return;
            }
            armed=false;
        }
        if(vehicle==null || (!deep && mc.player.getY()<1000)){
            if(last!=null && now-saved>500)reset();
            return;
        }
        if(now-saved<16 && dim.equals(source))return;
        int read=GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
        int draw=GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
        try{
            int w=target.viewWidth,h=target.viewHeight;
            if(w<=0||h<=0)return;
            if(last==null){
                last=new TextureTarget(w,h,false,Minecraft.ON_OSX);
                // The Iris final pass only promises RGB. Never use its alpha as opacity.
                int prev=GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
                GL11.glBindTexture(GL11.GL_TEXTURE_2D,last.getColorTextureId());
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D,org.lwjgl.opengl.GL33.GL_TEXTURE_SWIZZLE_A,GL11.GL_ONE);
                GL11.glBindTexture(GL11.GL_TEXTURE_2D,prev);
            }
            GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER,target.frameBufferId);
            GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER,last.frameBufferId);
            GL30.glBlitFramebuffer(0,0,w,h,0,0,w,h,GL11.GL_COLOR_BUFFER_BIT,GL11.GL_NEAREST);
            source=dim; seat=vehicle.getUUID(); saved=now;
            yaw=mc.player.getYRot(); pitch=mc.player.getXRot();
        }finally{
            GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER,read);
            GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER,draw);
        }
    }

    private static void display(Minecraft mc,float alpha){
        if(alpha>=1){
            int read=GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
            int draw=GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
            try {
                GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER,last.frameBufferId);
                GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER,mc.getMainRenderTarget().frameBufferId);
                GL30.glBlitFramebuffer(0,0,last.width,last.height,0,0,last.width,last.height,GL11.GL_COLOR_BUFFER_BIT,GL11.GL_NEAREST);
            } finally {
                GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER,read);
                GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER,draw);
            }
            return;
        }
        boolean cull=GL11.glIsEnabled(GL11.GL_CULL_FACE);
        boolean depth=GL11.glIsEnabled(GL11.GL_DEPTH_TEST),blend=GL11.glIsEnabled(GL11.GL_BLEND);
        boolean mask=GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK);
        int tex=RenderSystem.getShaderTexture(0);
        var shader=RenderSystem.getShader();
        float[] color=RenderSystem.getShaderColor().clone();
        try {
            RenderSystem.disableCull();
            RenderSystem.disableDepthTest();
            RenderSystem.depthMask(false);
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            RenderSystem.setShader(GameRenderer::getPositionTexShader);
            RenderSystem.setShaderTexture(0,last.getColorTextureId());
            RenderSystem.setShaderColor(1,1,1,alpha);
            int w=mc.getWindow().getGuiScaledWidth(),h=mc.getWindow().getGuiScaledHeight();
            var b=Tesselator.getInstance().begin(VertexFormat.Mode.QUADS,DefaultVertexFormat.POSITION_TEX);
            b.addVertex(0,0,0).setUv(0,1); b.addVertex(0,h,0).setUv(0,0);
            b.addVertex(w,h,0).setUv(1,0); b.addVertex(w,0,0).setUv(1,1);
            BufferUploader.drawWithShader(b.buildOrThrow());
        }finally{
            RenderSystem.setShaderTexture(0,tex);
            RenderSystem.setShader(()->shader);
            RenderSystem.setShaderColor(color[0],color[1],color[2],color[3]);
            if(cull)RenderSystem.enableCull();
            if(depth)RenderSystem.enableDepthTest();
            RenderSystem.depthMask(mask);
            if(!blend)RenderSystem.disableBlend();
        }
    }
    private static void reset(){
        if(last!=null)last.destroyBuffers();
        last=null; armed=false; seat=null;source=null;switched=ready=saved=0;
    }
    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut e){usingBliss=false;reset();}
}
