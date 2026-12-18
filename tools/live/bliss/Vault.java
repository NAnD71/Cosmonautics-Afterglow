package dev.afterglowbliss;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import com.mojang.logging.LogUtils;
import dev.devce.rocketnautics.api.orbit.DeepSpaceHelper;
import dev.devce.rocketnautics.client.DeepSpaceHandler;
import dev.devce.rocketnautics.content.orbit.universe.CubePlanet;
import dev.devce.rocketnautics.shaded.hipparchus.geometry.euclidean.threed.Vector3D;
import dev.devce.rocketnautics.shaded.orekit.time.AbsoluteDate;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.GsonHelper;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;

/** Composite the original Afterglow ray shader into unoccupied pixels of the real world target. */
@EventBusSubscriber(modid="afterglow_bliss",value=Dist.CLIENT)
public final class Vault {
    private record Skin(ResourceLocation texture,Vector3f halo,Vector4f ring,Vector3f color,int relief){}
    private record Disc(CubePlanet body,Vector3D eye,Skin skin){}
    private static final ResourceLocation SKY=ResourceLocation.parse("afterglow:textures/sky/rift.png");
    private static final Matrix4f inverse=new Matrix4f();
    private static final Matrix4f project=new Matrix4f();
    private static ShaderInstance program;
    private static Map<String,Skin> skins;
    private static float partial,visibility,cloudWeight;
    private static dev.afterglow.CloudSea cloudSea;
    static boolean available() { return program != null && !failed; }
    private static net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level> viewedDimension;
    private static boolean surface;
    private static final Skin EARTH=new Skin(ResourceLocation.parse("afterglow:textures/planet/verdigris.png"),
            new Vector3f(.18f,.73f,1),new Vector4f(0,0,0,0),new Vector3f(1),0);
    // Stars are luminous and do not require a planet atlas or a separate light source.
    private static final Skin STAR=new Skin(SKY,new Vector3f(),new Vector4f(),new Vector3f(1),0);
    private static boolean valid,reported,failed;
    @SubscribeEvent
    public static void shaders(RegisterShadersEvent e){
        program=null;skins=null;reported=failed=false;
        if(!BlissBridge.ENABLED)return;
        try{
            e.registerShader(new ShaderInstance(e.getResourceProvider(),ResourceLocation.parse("afterglow_bliss:vault"),
                    DefaultVertexFormat.POSITION_TEX),s->program=s);
        }catch(Exception ex){LogUtils.getLogger().warn("AFSKY missing shader, using original sky",ex);}
    }
    private static Vector3f color(String hex){
        if(!hex.matches("#[0-9a-fA-F]{6}"))throw new IllegalArgumentException(hex);
        int v=Integer.parseInt(hex.substring(1),16);
        return new Vector3f(v>>16,(v>>8)&255,v&255).div(255);
    }
    private static Map<String,Skin> profiles(){
        var rm=Minecraft.getInstance().getResourceManager();
        var out=new HashMap<String,Skin>();
        rm.listResources("afterglow_sky",r->r.getPath().endsWith(".json")).forEach((id,file)->{
            try(var in=file.openAsReader()){
                var json=GsonHelper.parse(in);
                var tex=ResourceLocation.parse(GsonHelper.getAsString(json,"texture"));
                if(rm.getResource(tex).isEmpty())return;
                Vector4f belt=new Vector4f(0,0,0,0);
                Vector3f dust=new Vector3f(1);
                if(json.has("ring")){
                    var r=json.getAsJsonObject("ring");
                    belt.set(GsonHelper.getAsFloat(r,"inner"),GsonHelper.getAsFloat(r,"outer"),
                            (float)Math.toRadians(GsonHelper.getAsFloat(r,"tilt")),GsonHelper.getAsFloat(r,"pitch",0));
                    if(!belt.isFinite() || belt.x<=1 || belt.y<=belt.x || belt.y>8)return;
                    dust=color(GsonHelper.getAsString(r,"color"));
                }
                String name=id.getPath().substring("afterglow_sky/".length(),id.getPath().length()-5);
                out.put(name,new Skin(tex,color(GsonHelper.getAsString(json,"atmosphere")),belt,dust,dev.afterglow.client.OrbitStyle.read(json)));
            }catch(Exception ex){LogUtils.getLogger().warn("AFSKY skipping sky profile {}",id,ex);}
        });
        return out;
    }
    @SubscribeEvent
    public static void view(RenderLevelStageEvent e){
        if(e.getStage()!=RenderLevelStageEvent.Stage.AFTER_ENTITIES || !BlissBridge.active())return;
        valid=false;
        var world=Minecraft.getInstance().level;
        if(world==null)return;
        viewedDimension=world.dimension();
        surface=viewedDimension!=dev.devce.rocketnautics.content.RocketDimensions.DEEP_SPACE;
        // Keep the original Overworld ascent. Match PlanetPass.localHorizon on alien worlds.
        boolean earth=viewedDimension==net.minecraft.world.level.Level.OVERWORLD;
        double height=e.getCamera().getPosition().y;
        float u=surface?BlissBridge.orbitProgress(earth,height):1f;
        cloudSea = surface ? BlissBridge.profile(world) : null;
        cloudWeight = cloudSea != null && cloudSea.enabled() && cloudSea.coverage()>0
                && BlissBridge.useBlissClouds() ? cloudSea.blend(height) : 0;
        if(u==0 && cloudWeight==0)return;
        visibility=u*u*(3-2*u);
        partial=e.getPartialTick().getGameTimeDeltaPartialTick(false);
        inverse.rotation(e.getCamera().rotation()).mul(new Matrix4f(e.getProjectionMatrix()).invert());
        project.set(inverse).invert();
        valid=inverse.isFinite() && project.isFinite();
    }
    public static void render(net.irisshaders.iris.targets.RenderTargets targets){
        if(!valid || program==null || failed || !BlissBridge.active())return;
        valid=false;
        try{
            if(!surface && !DeepSpaceHandler.hasReceivedPosition())return;
            var universe=DeepSpaceHandler.getUniverse();
            if(universe==null)return;
            if(skins==null)skins=profiles();
            var world=Minecraft.getInstance().level;
            var earth=universe.getPlanetByDimension(net.minecraft.world.level.Level.OVERWORLD);
            if(world==null || earth==null || world.dimension()!=viewedDimension)return;
            AbsoluteDate date;
            Vector3D point;
            dev.devce.rocketnautics.shaded.orekit.frames.Frame frame;
            if(surface){
                var home=universe.getPlanetByDimension(world.dimension());
                if(home==null || home.linkedDimension()==null)return;
                // A planet can opt out of the orbital sky while still having a local cloud deck.
                if(visibility==0 || (home.id()!=earth.id() && (!home.linkedDimension().renderUniverseInDimension()
                        || !skins.containsKey(home.frame().getName())))) {
                    if (cloudWeight>0) compose(List.of(),null,targets.getDepthTextureNoTranslucents().getTextureId());
                    return;
                }
                date=DeepSpaceHandler.getPredictedUniverseDate(partial);
                if(date==null)date=DeepSpaceHelper.EPOCH.shiftedBy((world.getDayTime()+partial)*.05);
                var eye=Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
                var local=DeepSpaceHelper.localPositionToGlobalPositionAndRotation(
                    new org.joml.Vector3d(eye.x,eye.y,eye.z),null,world,home,date);
                point=local.first().getPosition();
                frame=home.orekitFrame();
                var rotation=DeepSpaceHelper.adapt(local.second());
                inverse.mulLocal(new Matrix4f().rotation(new org.joml.Quaternionf(rotation)));
            }else{
                var orbital=DeepSpaceHandler.getReceivedPosition();
                date=DeepSpaceHandler.getRenderDate(partial);
                point=orbital.getPosition(date);
                frame=orbital.getFrame();
            }
            var list=new ArrayList<Disc>();
            double nearest=Double.POSITIVE_INFINITY;
            boolean covered=false;
            for(var b:universe.getPlanets()){
                if(b.radius()<=0)continue;
                var eye=frame.getStaticTransformTo(b.orekitFrame(),date).transformPosition(point);
                var skin=skins.get(b.frame().getName());
                if(b.extras().star())skin=STAR;
                if(skin==null && b.id()==earth.id())skin=EARTH;
                double distance=eye.getNorm()/b.radius();
                if(distance<nearest){nearest=distance;covered=skin!=null;}
                if(skin!=null && distance<4000)list.add(new Disc(b,eye,skin));
            }
            // Do not erase the native disc when the angularly dominant body has no profile.
            if(list.isEmpty() || !covered)return;
            list.sort(Comparator.comparingDouble((Disc d)->d.eye.getNormSq()).reversed());
            int depth=targets.getDepthTextureNoTranslucents().getTextureId();
            compose(list,date,depth);
            if(!reported){
                LogUtils.getLogger().info("AFSKY post-Iris universe {} profiles={} nearest={}R paneFaces={} opaqueDepth={}",
                        frame.getName(),skins.keySet(),nearest,HullPass.windowFaces(),depth);
                reported=true;
            }
        }catch(RuntimeException|LinkageError ex){
            failed=true;
            LogUtils.getLogger().warn("AFSKY original renderer retained",ex);
        }
    }
    private static void compose(List<Disc> list,AbsoluteDate date,int opaqueDepth){
        int fb=GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
        int test=GL11.glGetInteger(GL11.GL_DEPTH_FUNC);
        boolean write=GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK);
        boolean depth=GL11.glIsEnabled(GL11.GL_DEPTH_TEST),cull=GL11.glIsEnabled(GL11.GL_CULL_FACE),blend=GL11.glIsEnabled(GL11.GL_BLEND);
        var shader=RenderSystem.getShader();
        int tex=RenderSystem.getShaderTexture(0);
        int priorDepth=RenderSystem.getShaderTexture(1),priorAtlas=RenderSystem.getShaderTexture(2);
        try{
            var target=Minecraft.getInstance().getMainRenderTarget();
            GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER,target.frameBufferId);
            RenderSystem.enableDepthTest();RenderSystem.depthFunc(GL11.GL_LEQUAL);RenderSystem.depthMask(false);
            RenderSystem.enableCull();RenderSystem.enableBlend();RenderSystem.defaultBlendFunc();
            RenderSystem.setShader(()->program);
            RenderSystem.setShaderTexture(1,opaqueDepth);
            RenderSystem.setShaderTexture(2,net.minecraft.client.renderer.texture.TextureAtlas.LOCATION_BLOCKS);
            program.safeGetUniform("View").set(inverse);
            program.safeGetUniform("Project").set(project);
            if (cloudWeight>0 && (list.isEmpty() || visibility<1))
                clouds(list.isEmpty() ? cloudWeight : cloudWeight*(1-visibility));
            if(list.isEmpty())return;
            program.safeGetUniform("Alpha").set(visibility);
            draw(0,SKY);
            for(var d:list)planet(d,date);
        }finally{
            RenderSystem.setShaderTexture(0,tex);RenderSystem.setShader(()->shader);
            RenderSystem.setShaderTexture(1,priorDepth);RenderSystem.setShaderTexture(2,priorAtlas);
            if(!cull)RenderSystem.disableCull();
            if(!blend)RenderSystem.disableBlend();
            RenderSystem.depthMask(write);RenderSystem.depthFunc(test);
            if(!depth)RenderSystem.disableDepthTest();
            GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER,fb);
        }
    }
    private static Vector3f vec(Vector3D v){return new Vector3f((float)v.getX(),(float)v.getY(),(float)v.getZ());}
    private static void planet(Disc d,AbsoluteDate date){
        var body=d.body;
        if(d.skin==STAR){
            double distance=d.eye.getNorm();
            if(!(distance>body.radius()))return;
            // Afterglow replaces the daylight sky entirely only near orbit. Hand
            // over the solar disc as the pack sun fades out, never on the ground.
            if(surface && visibility<=.80f)return;
            float solarAlpha=surface?Math.clamp((visibility-.80f)*5f,0f,1f):1f;
            program.safeGetUniform("Sun").set(vec(d.eye.normalize().negate()));
            program.safeGetUniform("Surface").set((float)(body.radius()/distance));
            program.safeGetUniform("Alpha").set(solarAlpha*solarAlpha*(3-2*solarAlpha));
            draw(4,SKY);
            program.safeGetUniform("Alpha").set(visibility);
            return;
        }
        var frame=DeepSpaceHandler.getUniverse().getFrameByID(body.extras().shadowLightSourceID());
        if(frame.isEmpty())return;
        var light=frame.get().getStaticTransformTo(body.orekitFrame(),date).transformPosition(Vector3D.ZERO);
        if(light.getNormSq()<1e-8)return;
        var r=body.getRotationAtTime(date);
        var q=DeepSpaceHelper.adapt(r).conjugate();
        program.safeGetUniform("Origin").set(vec(r.applyInverseTo(d.eye).scalarMultiply(1/body.radius())));
        program.safeGetUniform("Sun").set(vec(r.applyInverseTo(light.normalize())));
        program.safeGetUniform("Spin").set((float)q.x,(float)q.y,(float)q.z,(float)q.w);
        program.safeGetUniform("Box").set(DeepSpaceHelper.isSphereShape()?0:1);
        program.safeGetUniform("Belt").set(d.skin.ring);
        program.safeGetUniform("BeltColor").set(d.skin.color);
        program.safeGetUniform("Halo").set(d.skin.halo);
        program.safeGetUniform("Relief").set(d.skin.relief);
        program.safeGetUniform("Surface").set(1f);
        draw(d.skin==EARTH?3:1,d.skin.texture);
    }
    private static Vector3f rgb(int color) {
        return new Vector3f(color>>16,(color>>8)&255,color&255).div(255f);
    }
    private static void clouds(float opacity) {
        var mc=Minecraft.getInstance();
        var eye=mc.gameRenderer.getMainCamera().getPosition();
        double wind=(mc.level.getGameTime()+partial)*.05*cloudSea.wind();
        double scale=cloudSea.scale();
        float angle=mc.level.getSunAngle(partial);
        program.safeGetUniform("Origin").set((float)((eye.x+wind)/scale),
                (float)((eye.y-cloudSea.height())/scale),(float)((eye.z+.28*wind)/scale));
        program.safeGetUniform("Sun").set(-(float)Math.sin(angle), (float)Math.cos(angle), .23f);
        program.safeGetUniform("Halo").set(rgb(cloudSea.shade()));
        program.safeGetUniform("BeltColor").set(rgb(cloudSea.lit()));
        program.safeGetUniform("Surface").set(cloudSea.coverage());
        program.safeGetUniform("Alpha").set(opacity);
        draw(5,SKY);
    }
    private static void draw(int mode,ResourceLocation tex){
        RenderSystem.setShaderTexture(0,tex);
        program.safeGetUniform("Mode").set(mode);
        var buf=Tesselator.getInstance().begin(VertexFormat.Mode.QUADS,DefaultVertexFormat.POSITION_TEX);
        buf.addVertex(-1,-1,0).setUv(-1,-1);buf.addVertex(1,-1,0).setUv(-1,-1);
        buf.addVertex(1,1,0).setUv(-1,-1);buf.addVertex(-1,1,0).setUv(-1,-1);
        HullPass.emitWindows(buf);
        BufferUploader.drawWithShader(buf.buildOrThrow());
    }
}
