package dev.afterglowbliss.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import dev.afterglowbliss.ShipEmitters;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Append plot lights before NPR budgets block-light energy and adds its optional
 * virtual fill. Keep the native cap, tints, occlusion test and world candidates. */
@Pseudo
@Mixin(targets="com.ysmnpr.endfield.LocalLights",remap=false)
abstract class NprShipLights {
    @Shadow @Final private static float[] POS;
    @Shadow @Final private static float[] TINT;
    @Shadow @Final private static Vector3f EYE;
    @Shadow private static int bestLevel;
    @Shadow private static void tint(Block block,int offset){throw new AssertionError();}
    @Shadow private static boolean visible(ClientLevel level,double x,double y,double z,int bx,int by,int bz){throw new AssertionError();}

    @Inject(method="lights(Lnet/minecraft/client/multiplayer/ClientLevel;Lcom/ysmnpr/endfield/CharacterCapture$Captured;I)I",
        at=@At("TAIL"),cancellable=true,require=0)
    private static void afterglow$shipLights(CallbackInfoReturnable<Integer> ci,
            @Local(argsOnly=true) ClientLevel level,@Local(argsOnly=true) int limit,
            @Local(index=5) Vec3 cam,@Local(index=16) int radius){
        var container=SubLevelContainer.getContainer(level);
        if(container==null || limit<1 || limit>4 || radius<1 || radius>15)return;
        int count=ci.getReturnValueI();
        boolean changed=false;
        Vec3 worldEye=cam.add(EYE.x,EYE.y,EYE.z);
        for(var sub:container.getAllSubLevels()){
            if(!(sub instanceof ClientSubLevel ship) || ship.isRemoved()
                    || !ship.boundingBox().toMojang().inflate(radius+1).contains(worldEye))continue;
            var pose=ship.renderPose();
            // Large plot coordinates must remain doubles until after removing the camera.
            Vec3 eye=pose.transformPositionInverse(worldEye);
            BlockPos at=BlockPos.containing(eye);
            for(var pos:ShipEmitters.near(level,ship,eye,radius)){
                if(Math.abs(pos.getX()-at.getX())>radius || Math.abs(pos.getY()-at.getY())>radius ||
                        Math.abs(pos.getZ()-at.getZ())>radius)continue;
                var state=level.getBlockState(pos);
                int emission=state.getLightEmission(level,pos);
                if(emission<=0)continue;
                Vec3 center=Vec3.atCenterOf(pos);
                float weight=emission-(float)(Math.abs(center.x-eye.x)+Math.abs(center.y-eye.y)+Math.abs(center.z-eye.z));
                if(weight<=0)continue;
                int slot=count;
                if(count>=limit){
                    slot=0;
                    for(int i=1;i<limit;i++)if(TINT[i*4+3]<TINT[slot*4+3])slot=i;
                    if(TINT[slot*4+3]>=weight)continue;
                }
                if(!visible(level,eye.x,eye.y,eye.z,pos.getX(),pos.getY(),pos.getZ()))continue;
                var delta=pose.transformPosition(center).subtract(cam);
                var view=NprView.afterglow$getWorldToView().transform(
                        (float)delta.x,(float)delta.y,(float)delta.z,new Vector3f());
                int offset=slot*4;
                POS[offset]=view.x;POS[offset+1]=view.y;POS[offset+2]=view.z;POS[offset+3]=emission;
                tint(state.getBlock(),offset);
                TINT[offset+3]=weight;
                bestLevel=Math.max(bestLevel,emission-pos.distManhattan(at));
                if(count<limit)count++;
                changed=true;
            }
        }
        if(changed)ci.setReturnValue(count);
    }
}
