package dev.afterglow.client;

import com.google.gson.JsonObject;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraft.util.GsonHelper;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.lwjgl.opengl.GL11;

@EventBusSubscriber(modid="afterglow", value=Dist.CLIENT)
public final class OrbitalRenderer {
    record Appearance(ResourceLocation texture, Vector3f halo, Vector4f ring, Vector3f color, int relief) {}
    private static final ResourceLocation SKY = ResourceLocation.parse("afterglow:textures/sky/rift.png");
    private static final Matrix4f IDENTITY = new Matrix4f();
    static Map<String, Appearance> bodies = Map.of();
    static ShaderInstance shader;
    public static float horizonWeight;

    @SubscribeEvent
    public static void shaders(RegisterShadersEvent event) {
        shader = null;
        try {
            event.registerShader(new ShaderInstance(event.getResourceProvider(),
                    ResourceLocation.parse("afterglow:orbit"), DefaultVertexFormat.POSITION), s -> shader=s);
        } catch (IOException | RuntimeException failure) {
            LogUtils.getLogger().warn("Afterglow shaders unavailable. Keeping native skies.", failure);
        }
    }

    @SubscribeEvent
    public static void profiles(RegisterClientReloadListenersEvent event) {
        event.registerReloadListener((ResourceManagerReloadListener)OrbitalRenderer::reload);
    }

    private static Vector3f rgb(JsonObject object, String key) {
        String value=GsonHelper.getAsString(object,key);
        if (!value.matches("#[a-fA-F0-9]{6}")) throw new IllegalArgumentException("Expected #RRGGBB");
        int rgb=Integer.parseInt(value.substring(1),16);
        return new Vector3f(rgb>>16, rgb>>8&255, rgb&255).div(255f);
    }

    private static void reload(ResourceManager rm) {
        Map<String,Appearance> out=new HashMap<>();
        rm.listResources("afterglow_sky", loc -> loc.getPath().endsWith(".json")).forEach((id,res) -> {
            try (var reader=res.openAsReader()) {
                JsonObject json=GsonHelper.parse(reader);
                ResourceLocation tex=ResourceLocation.parse(GsonHelper.getAsString(json,"texture"));
                if (rm.getResource(tex).isEmpty()) throw new IOException("Missing " + tex);
                Vector4f ring=new Vector4f(0,0,0,0);
                Vector3f color=new Vector3f(1);
                if (json.has("ring")) {
                    var r=json.getAsJsonObject("ring");
                    ring.set(GsonHelper.getAsFloat(r,"inner"),GsonHelper.getAsFloat(r,"outer"),
                            (float)Math.toRadians(GsonHelper.getAsFloat(r,"tilt")),GsonHelper.getAsFloat(r,"pitch",0));
                    if (!ring.isFinite() || ring.x<=1 || ring.y<=ring.x || ring.y>8)
                        throw new IllegalArgumentException("Expected 1 < inner < outer <= 8");
                    color=rgb(r,"color");
                }
                String name = id.getPath().substring("afterglow_sky/".length(),id.getPath().length()-5);
                out.put(name,new Appearance(tex,rgb(json,"atmosphere"),ring,color,OrbitStyle.read(json)));
            } catch (Exception invalid) {
                LogUtils.getLogger().warn("Invalid sky profile {}", id, invalid);
            }
        });
        bodies=Map.copyOf(out);
    }

    public static boolean sky(PoseStack pose,float visibility) {
        horizonWeight=0;
        if (shader == null || !ShaderCompat.allowEffects()) return false;
        Crossing.skyReady();
        if (visibility>0) draw(pose,0,Math.min(1,visibility),SKY,-1);
        return true;
    }

    static void draw(PoseStack pose, int mode, float alpha, ResourceLocation tex, int handle) {
        var previous = RenderSystem.getShader();
        int oldTexture=RenderSystem.getShaderTexture(0);
        boolean depth=GL11.glIsEnabled(GL11.GL_DEPTH_TEST);
        boolean writes=GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK);
        boolean cull=GL11.glIsEnabled(GL11.GL_CULL_FACE);
        boolean blend=GL11.glIsEnabled(GL11.GL_BLEND);
        try {
            RenderSystem.disableDepthTest();
            RenderSystem.depthMask(false);
            RenderSystem.disableCull();
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            shader.safeGetUniform("Mode").set(mode);
            shader.safeGetUniform("Alpha").set(alpha);
            shader.safeGetUniform("View").set(pose==null ? IDENTITY : pose.last().pose());
            RenderSystem.setShader(()->shader);
            if (tex == null) RenderSystem.setShaderTexture(0,handle);
            else RenderSystem.setShaderTexture(0,tex);
            var buf=Tesselator.getInstance().begin(VertexFormat.Mode.QUADS,DefaultVertexFormat.POSITION);
            if (mode==2) {
                buf.addVertex(-1,-1,0); buf.addVertex(-1,1,0); buf.addVertex(1,1,0); buf.addVertex(1,-1,0);
            } else {
                // Constant directional cube. The shader intersects a planet only along visible rays.
                for (int side=-1; side<=1; side+=2) {
                    buf.addVertex(side,-1,-1); buf.addVertex(side,1,-1); buf.addVertex(side,1,1); buf.addVertex(side,-1,1);
                    buf.addVertex(-1,side,-1); buf.addVertex(1,side,-1); buf.addVertex(1,side,1); buf.addVertex(-1,side,1);
                    buf.addVertex(-1,-1,side); buf.addVertex(1,-1,side); buf.addVertex(1,1,side); buf.addVertex(-1,1,side);
                }
            }
            BufferUploader.drawWithShader(buf.buildOrThrow());
        } finally {
            RenderSystem.setShaderTexture(0,oldTexture);
            RenderSystem.setShader(()->previous);
            if (depth) RenderSystem.enableDepthTest();
            RenderSystem.depthMask(writes);
            if (cull) RenderSystem.enableCull();
            if (!blend) RenderSystem.disableBlend();
        }
    }
}
