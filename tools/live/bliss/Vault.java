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
    private static final ResourceLocation[] SURFACES=java.util.stream.Stream.of("terra","verdigris","cinnabar","gloam")
            .map(x->ResourceLocation.parse("afterglow_bliss:textures/surface/"+x+".png")).toArray(ResourceLocation[]::new);
    private static final Matrix4f inverse=new Matrix4f();
    private static final Matrix4f project=new Matrix4f();
    private static final Matrix4f localView=new Matrix4f();
    private static boolean terrain;
    private static float altitude;
    private static int warmed;
    private static final ResourceLocation[] WARM={
        SKY,ResourceLocation.parse("afterglow:textures/planet/verdigris.png"),ResourceLocation.parse("afterglow:textures/planet/cinnabar.png"),
        ResourceLocation.parse("afterglow:textures/planet/gloam.png"),SURFACES[0],SURFACES[1],SURFACES[2],SURFACES[3]};
    @SubscribeEvent public static void warm(net.neoforged.neoforge.client.event.ClientTickEvent.Post event){
        var mc=Minecraft.getInstance();
        if(warmed>=WARM.length || mc.level==null || mc.player==null || mc.player.tickCount%8!=0
                || !BlissBridge.active() || !BlissBridge.horizon())return;
        var id=WARM[warmed++];
        if(mc.getResourceManager().getResource(id).isPresent())
            mc.getTextureManager().preload(id,net.minecraft.Util.backgroundExecutor());
    }
    /** In the immediate Earth neighbourhood our full-screen disc and sky cover the
     * native sky completely. Avoid a second cloud texture and duplicate sphere meshes.
     * Keep native rendering for other frames and if the fallback renderer is needed. */
    public static boolean coversEarthOrbit(){
        if(!available() || skins==null || !BlissBridge.horizon() || !BlissBridge.deepPass()
                || !DeepSpaceHandler.hasReceivedPosition())return false;
        var u=DeepSpaceHandler.getUniverse();
        var p=u==null?null:u.getPlanetByDimension(net.minecraft.world.level.Level.OVERWORLD);
        var orbit=DeepSpaceHandler.getReceivedPosition();
        return p!=null && p.orekitFrame()==orbit.getFrame()
                && orbit.getCurrentPosition().getNorm()<p.radius()*1.08;
    }
    public static boolean replacingMap(){
        return terrain && available() && viewedDimension==net.minecraft.world.level.Level.OVERWORLD
                && Minecraft.getInstance().level!=null && Minecraft.getInstance().level.dimension()==viewedDimension
                && BlissBridge.horizon() && BlissBridge.active();
    }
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
    private static final Skin LUNAR_SKETCH=new Skin(SKY,new Vector3f(.07f,.08f,.1f),new Vector4f(),new Vector3f(1),0);
    static boolean sketch(CubePlanet body){
        return "rocketnautics:moon".equals(body.linkedDimension()==null?"":body.linkedDimension().key().location().toString()) &&
            dev.afterglowbliss.mixin.AtlasTextures.afterglow$getTextures().get(body.id())==null;
    }
    private static final Skin STAR=new Skin(SKY,new Vector3f(),new Vector4f(),new Vector3f(1),0);
    private static boolean valid,reported,failed;
    @SubscribeEvent
    public static void shaders(RegisterShadersEvent e){
        program=null;skins=null;warmed=0;reported=failed=false;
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
        altitude=(float)height;
        terrain=earth && BlissBridge.horizon();
        float u=surface?BlissBridge.orbitProgress(earth,height):1f;
        cloudSea = surface ? BlissBridge.profile(world) : null;
        cloudWeight = cloudSea != null && cloudSea.enabled() && cloudSea.coverage()>0
                && BlissBridge.useBlissClouds() ? cloudSea.blend(height) : 0;
        if(u==0 && cloudWeight==0 && (!terrain || height<95))return;
        visibility=u*u*(3-2*u);
        partial=e.getPartialTick().getGameTimeDeltaPartialTick(false);
        inverse.rotation(e.getCamera().rotation()).mul(new Matrix4f(e.getProjectionMatrix()).invert());
        localView.set(inverse);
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
                terrain=terrain && VoxyDepth.texture(world)>0;
                if(terrain) {
                    // Follow negotiated VSS coverage; by the time the LOD projection becomes
                    // sub-pixel the same Earth shader as in deep space owns the full ground.
                    float reach=VoxyDepth.radius();
                    float start=Math.clamp(reach*1.35f,780f,3200f);
                    float u=Math.clamp((altitude-start)/(Math.max(4500f,start*3.1f)-start),0f,1f);
                    visibility=u*u*(3-2*u);
                }
                var home=universe.getPlanetByDimension(world.dimension());
                if(home==null || home.linkedDimension()==null)return;
                // A planet can opt out of the orbital sky while still having a local cloud deck.
                if(visibility==0 || (home.id()!=earth.id() && (!home.linkedDimension().renderUniverseInDimension()
                        || !skins.containsKey(home.frame().getName())))) {
                    if (cloudWeight>0 || terrain) compose(List.of(),null,targets.getDepthTextureNoTranslucents().getTextureId());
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
        int priorLod=RenderSystem.getShaderTexture(3),priorSurface=RenderSystem.getShaderTexture(4);
        try{
            var target=Minecraft.getInstance().getMainRenderTarget();
            GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER,target.frameBufferId);
            RenderSystem.enableDepthTest();RenderSystem.depthFunc(GL11.GL_LEQUAL);RenderSystem.depthMask(false);
            RenderSystem.enableCull();RenderSystem.enableBlend();RenderSystem.defaultBlendFunc();
            RenderSystem.setShader(()->program);
            RenderSystem.setShaderTexture(1,opaqueDepth);
            RenderSystem.setShaderTexture(2,net.minecraft.client.renderer.texture.TextureAtlas.LOCATION_BLOCKS);
            int lod=terrain?VoxyDepth.texture(Minecraft.getInstance().level):0;
            RenderSystem.setShaderTexture(4,SURFACES[0]);
            RenderSystem.setShaderTexture(3,lod>0?lod:opaqueDepth);
            program.safeGetUniform("View").set(localView);
            program.safeGetUniform("Horizon").set(lod>0 ? altitude : 0f, VoxyDepth.radius(), visibility);
            if(lod>0 && altitude>=95 && visibility<1) {
                var camera=Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
                program.safeGetUniform("Origin").set((float)(camera.x%131072),altitude,(float)(camera.z%131072));
                program.safeGetUniform("Sun").set((float)Math.cos(Minecraft.getInstance().level.getSunAngle(partial)),0f,0f);
                program.safeGetUniform("Alpha").set(1-visibility);
                program.safeGetUniform("Project").set(project);
                draw(6,SKY);
            }
            program.safeGetUniform("Project").set(project);
            if (cloudWeight>0 && (list.isEmpty() || visibility<1))
                clouds(list.isEmpty() ? cloudWeight : cloudWeight*(1-visibility));
            if(list.isEmpty())return;
            program.safeGetUniform("View").set(inverse);
            program.safeGetUniform("Alpha").set(visibility);
            draw(0,SKY);
            for(var d:list)planet(d,date,false);
        }finally{
            RenderSystem.setShaderTexture(4,priorSurface);
            RenderSystem.setShaderTexture(3,priorLod);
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
    /** Draw the same celestial pass in a square viewport. Never sample hull depth or emit glass here. */
    static boolean portrait(CubePlanet body,int cx,int cy,int radius){
        if(!available() || radius<=0)return false;
        var mc=Minecraft.getInstance();
        var universe=DeepSpaceHandler.getUniverse();
        if(universe==null || mc.level==null)return false;
        if(skins==null)skins=profiles();
        Skin skin=skins.get(body.frame().getName());
        if(body.extras().star())skin=STAR;
        if(skin==null && body==universe.getPlanetByDimension(net.minecraft.world.level.Level.OVERWORLD))skin=EARTH;
        if(skin==null && body.textureDefinition() instanceof dev.devce.rocketnautics.content.orbit.universe.DeepSpaceTextureDefinition.ResourceLocationDriven fixed)
            skin=new Skin(fixed.texture(),new Vector3f(),new Vector4f(),new Vector3f(1),0);
        if(skin==null){
            var data=dev.afterglowbliss.mixin.AtlasTextures.afterglow$getTextures().get(body.id());
            if(data==null && !sketch(body))return false;
            skin=data==null?LUNAR_SKETCH:new Skin(data.right().getId(),new Vector3f(),new Vector4f(),new Vector3f(1),0);
        }
        var date=DeepSpaceHandler.getPredictedUniverseDate(0);
        if(date==null)date=DeepSpaceHelper.EPOCH.shiftedBy(mc.level.getDayTime()*.05);
        var back=new Vector3f(0,0,1);
        if(skin!=STAR){
            var frame=universe.getFrameByID(body.extras().shadowLightSourceID());
            if(frame.isEmpty())return false;
            var sun=vec(frame.get().getStaticTransformTo(body.orekitFrame(),date).transformPosition(Vector3D.ZERO));
            if(sun.lengthSquared()<1e-8)return false;
            sun.normalize();
            var side=new Vector3f(sun).cross(Math.abs(sun.y)>.97f?new Vector3f(1,0,0):new Vector3f(0,1,0)).normalize();
            back.set(sun).add(side.mul(1.32f)).normalize();
        }
        var up=Math.abs(back.y)>.97f?new Vector3f(1,0,0):new Vector3f(0,1,0);
        float extent=Math.max(1.18f,skin.ring.y*1.1f);
        double distance=4*extent;
        var eye=new Vector3D(back.x,back.y,back.z).scalarMultiply(body.radius()*distance);
        var rays=new Matrix4f().perspective(.52f,1,.01f,100f)
            .lookAt(new Vector3f(),new Vector3f(back).negate(),up).invert();
        var win=mc.getWindow();
        double scale=win.getGuiScale();
        int size=(int)Math.round(radius*2*scale);
        int[] vp=new int[4];
        GL11.glGetIntegerv(GL11.GL_VIEWPORT,vp);
        boolean depth=GL11.glIsEnabled(GL11.GL_DEPTH_TEST),cull=GL11.glIsEnabled(GL11.GL_CULL_FACE);
        boolean blend=GL11.glIsEnabled(GL11.GL_BLEND),write=GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK);
        var previous=RenderSystem.getShader();
        int tex=RenderSystem.getShaderTexture(0),detail=RenderSystem.getShaderTexture(4);
        try{
            RenderSystem.viewport((int)Math.round((cx-radius)*scale),win.getHeight()-(int)Math.round((cy+radius)*scale),size,size);
            RenderSystem.disableDepthTest();RenderSystem.depthMask(false);RenderSystem.disableCull();
            RenderSystem.enableBlend();RenderSystem.defaultBlendFunc();
            RenderSystem.setShader(()->program);
            program.safeGetUniform("View").set(rays);
            program.safeGetUniform("Alpha").set(1f);
            if(skin==STAR){
                program.safeGetUniform("Sun").set(0f,0f,-1f);
                program.safeGetUniform("Surface").set(.146f);
                draw(7,SKY,true);
            }else planet(new Disc(body,eye,skin),date,true);
            return true;
        }finally{
            RenderSystem.viewport(vp[0],vp[1],vp[2],vp[3]);
            RenderSystem.setShaderTexture(0,tex);RenderSystem.setShaderTexture(4,detail);
            RenderSystem.setShader(()->previous);
            RenderSystem.depthMask(write);
            if(depth)RenderSystem.enableDepthTest();
            if(cull)RenderSystem.enableCull();
            if(!blend)RenderSystem.disableBlend();
        }
    }
    private static void planet(Disc d,AbsoluteDate date,boolean preview){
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
        program.safeGetUniform("Box").set(preview || DeepSpaceHelper.isSphereShape()?0:1);
        program.safeGetUniform("Belt").set(d.skin.ring);
        program.safeGetUniform("BeltColor").set(d.skin.color);
        program.safeGetUniform("Halo").set(d.skin.halo);
        program.safeGetUniform("Relief").set(d.skin.relief);
        program.safeGetUniform("Surface").set(1f);
        RenderSystem.setShaderTexture(4,SURFACES[d.skin.relief]);
        draw(d.skin==EARTH?3:d.skin==LUNAR_SKETCH?8:1,d.skin.texture,preview);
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
    private static void draw(int mode,ResourceLocation tex){draw(mode,tex,false);}
    private static void draw(int mode,ResourceLocation tex,boolean preview){
        RenderSystem.setShaderTexture(0,tex);
        program.safeGetUniform("Mode").set(mode);
        var buf=Tesselator.getInstance().begin(VertexFormat.Mode.QUADS,DefaultVertexFormat.POSITION_TEX);
        buf.addVertex(-1,-1,0).setUv(-1,-1);buf.addVertex(1,-1,0).setUv(-1,-1);
        buf.addVertex(1,1,0).setUv(-1,-1);buf.addVertex(-1,1,0).setUv(-1,-1);
        if(!preview)HullPass.emitWindows(buf);
        BufferUploader.drawWithShader(buf.buildOrThrow());
    }
}
