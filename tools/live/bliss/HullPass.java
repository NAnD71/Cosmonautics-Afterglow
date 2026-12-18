package dev.afterglowbliss;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.devce.rocketnautics.SkyDataHandler;
import dev.devce.rocketnautics.client.DeepSpaceHandler;
import dev.devce.rocketnautics.content.RocketDimensions;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.model.data.ModelData;
import org.joml.Quaternionf;

/** Submit nearby opaque hull models with the moving block entities, after the custom sky. */
@EventBusSubscriber(modid="afterglow_bliss",value=Dist.CLIENT)
public final class HullPass {
    private record PaneVertex(float x,float y,float z,float u,float v){}
    private static final java.util.ArrayList<PaneVertex> windows=new java.util.ArrayList<>();
    private static final net.minecraft.core.Direction[] faces=net.minecraft.core.Direction.values();
    static int windowFaces(){return windows.size()/4;}
    static void emitWindows(com.mojang.blaze3d.vertex.BufferBuilder buf){
        for(var v:windows)buf.addVertex(v.x,v.y,v.z).setUv(v.u,v.v);
    }
    // Keep actual glass UVs, including the border pixels. The vertex format of the
    // baked quads is BLOCK, independent of the format used by the active Iris pipeline.
    private static void recordGlass(org.joml.Matrix4f transform,
            java.util.List<net.minecraft.client.renderer.block.model.BakedQuad> quads){
        for(var quad:quads){
            int[] raw=quad.getVertices();
            int stride=raw.length/4;
            if(stride<6)continue;
            for(int i=0;i<4;i++){
                int j=i*stride;
                var xyz=transform.transformPosition(Float.intBitsToFloat(raw[j]),Float.intBitsToFloat(raw[j+1]),
                        Float.intBitsToFloat(raw[j+2]),new org.joml.Vector3f());
                windows.add(new PaneVertex(xyz.x,xyz.y,xyz.z,Float.intBitsToFloat(raw[j+4]),Float.intBitsToFloat(raw[j+5])));
            }
        }
    }
    private static boolean needsHullPass(Level world, double cameraY) {
        var dimension=world.dimension();
        if(dimension==RocketDimensions.DEEP_SPACE)return true;
        if(BlissBridge.surface(dimension.location()) && cameraY>=650.)return true;

        // SkyHandler draws its map and scrolling clouds even when the dimension
        // keeps its own sky (e.g. Twilight Forest). Match its height and binding
        // checks without switching that dimension to the Overworld Iris pipeline.
        return cameraY+SkyDataHandler.getHeightOffsetForLevel(dimension)>1000.
                && DeepSpaceHandler.shouldRenderPlanetBeneath(world);
    }

    @SubscribeEvent
    public static void draw(RenderLevelStageEvent e){
        if(e.getStage()!=RenderLevelStageEvent.Stage.AFTER_ENTITIES || !BlissBridge.active())return;
        windows.clear();
        var mc=Minecraft.getInstance();
        if(mc.player==null || mc.level==null)return;
        var world=mc.level;
        if(!needsHullPass(world,e.getCamera().getPosition().y))return;
        var container=SubLevelContainer.getContainer(world);
        if(container==null)return;
        for(var sub:container.getAllSubLevels()){
            if(!sub.isRemoved() && sub instanceof ClientSubLevel ship)drawHull(mc,e,ship);
        }
    }
    private static void drawHull(Minecraft mc, RenderLevelStageEvent e, ClientSubLevel ship){
        var world=mc.level;
        var pose=ship.renderPose();
        var box=ship.getPlot().getBoundingBox();
        var cam=e.getCamera().getPosition();
        if(box.minX()>box.maxX() || box.minY()>box.maxY() || box.minZ()>box.maxZ())return;
        if(!ship.boundingBox().toMojang().inflate(32).contains(cam))return;
        var local=pose.transformPositionInverse(cam);
        var seat=BlockPos.containing(Math.clamp(local.x,box.minX(),box.maxX()),
            Math.clamp(local.y,box.minY(),box.maxY()),Math.clamp(local.z,box.minZ(),box.maxZ()));
        var origin=pose.transformPosition(Vec3.atLowerCornerOf(seat)).subtract(cam);
        if(origin.lengthSqr()>64*64)return;
        var renderer=mc.getBlockRenderer();
        var buffers=mc.renderBuffers().bufferSource();
        var sheet=Sheets.cutoutBlockSheet();
        float orbital=OrbitalLight.sun().w;
        var stack=new PoseStack();
        var random=net.minecraft.util.RandomSource.create(0);
        // Bias along the view ray without enlarging the silhouette. Avoid a tie with
        // the coplanar terrain depth left by Sable's original opaque submission.
        stack.scale(.998f,.998f,.998f);
        stack.translate(origin.x,origin.y,origin.z);
        stack.mulPose(new Quaternionf(pose.orientation()));
        for(var p:BlockPos.betweenClosed(Math.max(box.minX(),seat.getX()-10),Math.max(box.minY(),seat.getY()-7),Math.max(box.minZ(),seat.getZ()-10),
                Math.min(box.maxX(),seat.getX()+10),Math.min(box.maxY(),seat.getY()+7),Math.min(box.maxZ(),seat.getZ()+10))){
            var state=world.getBlockState(p);
            if(state.isAir()||state.getRenderShape()!=RenderShape.MODEL)continue;
            var be=world.getBlockEntity(p);
            if(be instanceof com.copycatsplus.copycats.foundation.copycat.ICopycatBlockEntity cc &&
                    net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString().equals("copycats:copycat_block")
                    && (cc.getMaterial().canOcclude()
                        || cc.getMaterial().getBlock() instanceof net.minecraft.world.level.block.StainedGlassBlock
                        || cc.getMaterial().is(net.minecraft.world.level.block.Blocks.GLASS)
                        || cc.getMaterial().is(net.minecraft.world.level.block.Blocks.TINTED_GLASS))){
                state=cc.getMaterial();
                be=null;
            }
            var model=renderer.getBlockModel(state);
            var data=model.getModelData(world,p,state,be==null?ModelData.EMPTY:be.getModelData());
            random.setSeed(state.getSeed(p));
            var types=model.getRenderTypes(state,random,data);
            var translucent=net.minecraft.client.renderer.RenderType.translucent();
            if(types.contains(translucent) && (state.getBlock() instanceof net.minecraft.world.level.block.StainedGlassBlock
                    || state.getBlock() instanceof net.minecraft.world.level.block.StainedGlassPaneBlock
                    || be instanceof com.copycatsplus.copycats.foundation.copycat.ICopycatBlockEntity)){
                var transform=new org.joml.Matrix4f(stack.last().pose())
                        .translate(p.getX()-seat.getX(),p.getY()-seat.getY(),p.getZ()-seat.getZ());
                for(var side:faces){
                    if(!net.minecraft.world.level.block.Block.shouldRenderFace(state,world,p,side,p.relative(side)))continue;
                    random.setSeed(state.getSeed(p));
                    recordGlass(transform,model.getQuads(state,side,random,data,translucent));
                }
                random.setSeed(state.getSeed(p));
                recordGlass(transform,model.getQuads(state,null,random,data,translucent));
            }
            if(!types.contains(net.minecraft.client.renderer.RenderType.solid()) &&
                    !types.contains(net.minecraft.client.renderer.RenderType.cutoutMipped()) &&
                    !types.contains(net.minecraft.client.renderer.RenderType.cutout()))continue;
            var logical=pose.transformPosition(Vec3.atCenterOf(p));
            int light=LevelRenderer.getLightColor(world,BlockPos.containing(logical));
            int localLight=LevelRenderer.getLightColor(world,p);
            int sky=Math.max((light>>20)&15,Math.clamp(ship.getLatestSkyLightScale(),0,15));
            // Deep-space sections and the world above the build limit may have no light arrays.
            // Keep ambient fill when both lighting queries return darkness.
            int blockLight=Math.max((light>>4)&15,(localLight>>4)&15);
            // Do not simulate a warm block emitter on every face when the orbital
            // shader provides indirect light. Keep actual lamps and luminous blocks.
            light=net.minecraft.client.renderer.LightTexture.pack(
                    Math.max(Math.round(8*(1-orbital)),blockLight),Math.max(12,sky));
            stack.pushPose();
            stack.translate(p.getX()-seat.getX(),p.getY()-seat.getY(),p.getZ()-seat.getZ());
            renderer.renderSingleBlock(state,stack,buffers,light,OverlayTexture.NO_OVERLAY,data,sheet);
            stack.popPose();
        }
        buffers.endBatch(sheet);
    }
}
