package dev.afterglow.client;

import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.Util;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;

/** GPU-only flight handoff. Never suppress the loading UI for ordinary dimension changes. */
@EventBusSubscriber(modid="afterglow", value=Dist.CLIENT)
public final class Crossing {
    private static final ResourceLocation SPACE = ResourceLocation.parse("rocketnautics:deep_space");
    private static TextureTarget last;
    private static ResourceLocation origin;
    private static long savedAt, began, fadeAt;
    private static boolean drewSky;

    public static void skyReady() { drewSky=true; }

    // Called only by the upstream client payload, before Minecraft changes the level.
    public static void begin() {
        if (last==null || Util.getMillis()-savedAt>350 || !RenderSystem.isOnRenderThread() || !ShaderCompat.allowEffects()) return;
        began=Util.getMillis();
        fadeAt=0;
        drewSky=false;
    }

    @SubscribeEvent
    public static void afterFrame(RenderLevelStageEvent e) {
        if (e.getStage()!=RenderLevelStageEvent.Stage.AFTER_LEVEL) return;
        var mc=Minecraft.getInstance();
        boolean hasSky=drewSky;
        drewSky=false;
        if (mc.level==null || mc.player==null || OrbitalRenderer.shader==null) return;
        if (!ShaderCompat.allowEffects()) {
            if (last != null) clear();
            return;
        }
        long now=Util.getMillis();
        var here=mc.level.dimension().location();
        if (began!=0 && last!=null) {
            // The destination needs both the ephemeris and a real player chunk.
            if (fadeAt==0 && !here.equals(origin) && hasSky && mc.level.hasChunkAt(mc.player.blockPosition()))
                fadeAt=now;
            if (fadeAt==0 && now-began>=1000) fadeAt=began+1000;
            float t=fadeAt==0 ? 0 : Math.clamp((now-fadeAt)/320f,0f,1f);
            if (t<1) {
                OrbitalRenderer.draw(null,2,1-t*t*(3-2*t),null,last.getColorTextureId());
                return;
            }
            began=0;
        }
        if (!hasSky || (!here.equals(SPACE) && mc.player.getY()<1000)) {
            if (last!=null && now-savedAt>3000) clear();
            return;
        }
        if (now-savedAt<40 && here.equals(origin)) return;
        var src=mc.getMainRenderTarget();
        int width=Math.min(1600,src.viewWidth);
        if (width<=0 || src.viewHeight<=0) return;
        int height=Math.max(1,Math.round(src.viewHeight*(width/(float)src.viewWidth)));
        int read=GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
        int draw=GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
        try {
            if (last==null || width!=last.width || height!=last.height) {
                clear();
                last=new TextureTarget(width,height,false,Minecraft.ON_OSX);
                last.setFilterMode(GL11.GL_LINEAR);
            }
            GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, src.frameBufferId);
            GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, last.frameBufferId);
            GL30.glBlitFramebuffer(0,0,src.viewWidth,src.viewHeight,0,0,width,height,
                    GL11.GL_COLOR_BUFFER_BIT,GL11.GL_LINEAR);
            origin=here;
            savedAt=now;
        } finally {
            GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER,read);
            GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER,draw);
        }
    }

    private static void clear() {
        if (last!=null) last.destroyBuffers();
        last=null;
        origin=null;
        began=fadeAt=savedAt=0;
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut e) {
        clear();
        drewSky=false;
    }
}
