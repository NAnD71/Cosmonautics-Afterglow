package dev.afterglowcombat;

import com.copycatsplus.copycats.foundation.copycat.ICopycatBlockEntity;
import dev.egg.SubLevelWarper;
import dev.devce.rocketnautics.content.orbit.universe.UniverseLoader;
import dev.devce.rocketnautics.content.orbit.DeepSpaceData;
import dev.devce.rocketnautics.api.orbit.DeepSpaceHelper;
import dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.Pose3d;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import java.util.Objects;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.joml.Vector3d;

@GameTestHolder("afterglow")
@PrefixGameTestTemplate(false)
public final class Ship {
    private static final String LABEL="Afterglow Cargo 656";
    private static void check(boolean condition,String message) {
        if(!condition) throw new IllegalStateException(message);
    }
    private static ServerLevel dimension(ServerLevel origin,String name) {
        return Objects.requireNonNull(origin.getServer().getLevel(ResourceKey.create(Registries.DIMENSION,ResourceLocation.parse(name))));
    }
    private static ServerSubLevel hull(ServerLevel level) {
        var c=SubLevelContainer.getContainer(level);
        var pose=new Pose3d();
        pose.position().set(150,158,150);
        var vessel=(ServerSubLevel)c.allocateNewSubLevel(pose);
        vessel.setName(LABEL);
        var plot=vessel.getPlot();
        var center=plot.getCenterBlock();
        if (plot.getChunk(plot.toLocal(new ChunkPos(center)))==null) plot.newEmptyChunk(new ChunkPos(center));
        System.out.println("SHIP_TEST allocated "+center);
        for(int i=-2;i<=2;i++) for(int k=-1;k<=1;k++)
            check(level.setBlock(center.offset(i,-1,k),Blocks.IRON_BLOCK.defaultBlockState(),3),"hull placement failed");
        var copycat=BuiltInRegistries.BLOCK.getOptional(ResourceLocation.parse("copycats:copycat_block")).orElseThrow();
        check(level.setBlock(center,copycat.defaultBlockState(),3),"copycat placement");
        var plate=(ICopycatBlockEntity)Objects.requireNonNull(level.getBlockEntity(center),"copycat entity");
        plate.setMaterial(Blocks.GOLD_BLOCK.defaultBlockState());
        plate.setConsumedItem(new ItemStack(Items.GOLD_BLOCK));
        plate.setCTEnabled(false);
        check(level.setBlock(center.east(),Blocks.CHEST.defaultBlockState(),3),"chest placement");
        var chest=(ChestBlockEntity)level.getBlockEntity(center.east());
        var item=new ItemStack(Items.DIAMOND,17);
        item.set(DataComponents.CUSTOM_NAME, Component.literal("meridian-656"));
        chest.setItem(11,item);
        chest.getPersistentData().putString("afterglow:freight","manifest-0042");
        chest.setChanged();
        var tag=new CompoundTag();
        tag.putString("callSign","N-656");
        vessel.setUserDataTag(tag);
        plot.updateBoundingBox();
        vessel.updateMergedMassData(1);
        vessel.updateBoundingBox();
        return vessel;
    }
    private static boolean verify(ServerSubLevel ship) {
        var level=ship.getLevel();
        BlockPos p=ship.getPlot().getCenterBlock();
        var chunk=ship.getPlot().getChunk(ship.getPlot().toLocal(new ChunkPos(p)));
        System.out.println("SHIP_TEST at "+level.dimension().location()+" "+p+" removed="+ship.isRemoved()+" plot="+(chunk==null?"absent":chunk.getBlockEntitiesPos())+" level="+level.getBlockState(p));
        check(level.getBlockState(p.below()).is(Blocks.IRON_BLOCK),"deck lost "+p);
        var plate=(ICopycatBlockEntity)Objects.requireNonNull(level.getBlockEntity(p),"lost copycat");
        check(plate.getMaterial().is(Blocks.GOLD_BLOCK),"material lost "+plate.getMaterial());
        check(plate.getConsumedItem().is(Items.GOLD_BLOCK),"consumed material lost");
        check(!plate.isCTEnabled(),"CT setting changed");
        var chest=(ChestBlockEntity)Objects.requireNonNull(level.getBlockEntity(p.east()),"chest lost");
        ItemStack item=chest.getItem(11);
        check(item.is(Items.DIAMOND)&&item.getCount()==17&&item.getHoverName().getString().equals("meridian-656"),"cargo changed");
        check(chest.getPersistentData().getString("afterglow:freight").equals("manifest-0042"),"chest data lost");
        boolean retained=ship.getUserDataTag()!=null && "N-656".equals(ship.getUserDataTag().getString("callSign"));
        System.out.println("SHIP_TEST "+level.dimension().location()+" copycat material, CT, item, chest and cargo OK; user_data="+retained);
        return retained;
    }
    private static ServerSubLevel transfer(ServerSubLevel source,ServerLevel to) {
        var from=source.getLevel();
        UUID before=source.getUniqueId();
        check(SubLevelWarper.WarpSubLevel(source,to,new Vector3d(150,158,150))==1,"unexpected chain length");
        check(SubLevelContainer.getContainer(from).getSubLevel(before)==null,"duplicate hull");
        var found=SubLevelContainer.getContainer(to).getAllSubLevels().stream().filter(s->LABEL.equals(s.getName())).toList();
        check(found.size()==1,"missing or duplicate target");
        return found.getFirst();
    }

    @GameTest(template="meridian_observatory",timeoutTicks=220)
    public static void copycatTransfer(GameTestHelper h) {
        ServerLevel home=h.getLevel();
        var space=dimension(home,"rocketnautics:deep_space");
        var planet=dimension(home,"afterglow:verdigris");
        boolean twilight=net.neoforged.fml.ModList.get().isLoaded("twilightforest");
        var forest=twilight ? dimension(home,"twilightforest:twilight_forest") : null;
        if(twilight) {
            var body=Objects.requireNonNull(UniverseLoader.INSTANCE.getLoaded().getPlanetByDimension(forest.dimension()));
            var data=body.linkedDimension();
            check(data.allowedTransfer().allowToDimension() && data.allowedTransfer().allowToSpace(),"routes");
            check(!data.controlsDimensionDayTime() && !data.renderUniverseInDimension() && !data.applyGravityCorrectionToEntities(),"forest sky");
            check(forest.getMinBuildHeight()==-32 && forest.getHeight()==288,"wrong twilight height");
            System.out.println("SHIP_TEST twilight route "+body.frame().getName()+" min=-32 height=288, both directions, native sky");
        }
        var legs = twilight? new ServerLevel[]{space,planet,space,forest,space,home} : new ServerLevel[]{space,planet,space,home};
        for(var level:legs) {
            level.setChunkForced(9,9,true);
            level.getChunk(9,9);
        }
        var ship=hull(home);
        check(verify(ship),"bad fixture");
        var current = new ServerSubLevel[]{ship};
        var sequence = h.startSequence();
        for (var to: legs) {
            sequence.thenExecuteAfter(4, () -> {
                check(verify(current[0]),"source metadata lost");
                current[0]=transfer(current[0],to);
                check(verify(current[0]),"Lost custom Sable user_data");
            });
        }
        sequence.thenExecuteAfter(4, () -> {
            check(verify(current[0]),"return cargo lost");
            System.out.println("AFTERGLOW_SHIP_OK "+legs.length+" physical transfers overworld/deep_space/verdigris/deep_space/"+(twilight?"twilight_forest/deep_space/":"")+"overworld, Copycats+ gold material, consumed item, CT=false, named 17 diamonds, chest data, user_data");
        });
        if(twilight) {
            sequence.thenExecuteAfter(2, () -> {
                var body=DeepSpaceData.getInstance(home.getServer()).getUniverse().getPlanetByDimension(home.dimension());
                double altitude=body.linkedDimension().transitionHeight()+40;
                var data=DeepSpaceData.getInstance(home.getServer());
                int size=(int)(current[0].boundingBox().size().length()/8+2);
                var reservation=data.claimNewInstance(size);
                var center=reservation.getCenter();
                data.retireInstance(reservation.getId());
                // No client follows the test vessel. Keep its landing chunks resident.
                for(int dx=-1;dx<=0;dx++) for(int dz=-1;dz<=0;dz++){
                    int x=(int)center.x()/16+dx,z=(int)center.z()/16+dz;
                    space.setChunkForced(x,z,true);
                    space.getChunk(x,z);
                }
                System.out.println("SHIP_TEST expected slot "+center+" size="+size+" paused="+SubLevelPhysicsSystem.get(home).getPaused());
                System.out.println("SHIP_TEST staging launch altitude="+altitude);
                SubLevelPhysicsSystem.get(home).getPipeline().teleport(current[0],new Vector3d(150,altitude,150),current[0].logicalPose().orientation());
            }).thenExecuteAfter(2, () -> {
                var ships=SubLevelContainer.getContainer(space).getAllSubLevels().stream().filter(s->LABEL.equals(s.getName())).toList();
                check(ships.size()==1,"automatic launch missing, removed="+current[0].isRemoved()+" old pose "+current[0].logicalPose().position());
                current[0]=ships.getFirst();
                check(verify(current[0]),"automatic launch NBT");
                var pose=current[0].logicalPose().position();
                var data=DeepSpaceData.getInstance(home.getServer());
                var instance=Objects.requireNonNull(data.getInstanceForPos((int)Math.floor(pose.x),(int)Math.floor(pose.z)),"no instance for ship");
                var target=data.getUniverse().getPlanetByDimension(forest.dimension());
                double boundary=target.linkedDimension().transitionHeight();
                var entry=DeepSpaceHelper.localPositionToGlobalPositionAndRotation(new Vector3d(150,boundary-2,150),
                        new Vector3d(0,-150,0),forest,target,instance.getPosition().getLocalUniverseTime());
                instance.getPosition().init(data.getUniverse(),target.orekitFrame(),entry.first());
                System.out.println("SHIP_TEST staged approach "+instance.getPosition().getFrame().getName());
            }).thenExecuteAfter(2, () -> {
                var ships=SubLevelContainer.getContainer(forest).getAllSubLevels().stream().filter(s->LABEL.equals(s.getName())).toList();
                check(ships.size()==1,"automatic reentry missing");
                var landed=ships.getFirst();
                check(verify(landed),"automatic reentry NBT");
                check(Math.abs(landed.logicalPose().position().y-2200)<4,"unexpected reentry altitude");
                System.out.println("AFTERGLOW_AUTO_OK staged above launch boundary, automatic physics launch to space, staged gloam orbit, automatic reentry to Twilight, verified altitude + NBT");
            });
        }
        sequence.thenSucceed();
    }
}
