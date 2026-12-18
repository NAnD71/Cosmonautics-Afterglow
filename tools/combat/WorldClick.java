package dev.afterglowcombat;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("afterglow")
@PrefixGameTestTemplate(false)
public final class WorldClick {
    private static void require(boolean good, String message) {
        if (!good) throw new IllegalStateException(message);
    }

    private static InteractionResult click(ServerLevel level, BlockPos pos, InteractionHand hand) {
        var actor = FakePlayerFactory.getMinecraft(level);
        actor.moveTo(pos.getX()+3.5, pos.getY(), pos.getZ()+.5, 90, 0);
        var hit = new BlockHitResult(Vec3.atCenterOf(pos).add(0,.5,0), Direction.UP, pos, false);
        return actor.gameMode.useItemOn(actor, level, ItemStack.EMPTY, hand, hit);
    }

    /** GameTest disables automatic structure generation. Index a start produced by the real jigsaw generator. */
    private static BlockPos buildArena(ServerLevel level) {
        var id = ResourceLocation.parse("afterglow:meridian_observatory");
        var registry = level.registryAccess();
        var structure = registry.registryOrThrow(Registries.STRUCTURE).getOptional(id).orElseThrow();
        var set = registry.registryOrThrow(Registries.STRUCTURE_SET).getOptional(id).orElseThrow();
        var placement = (RandomSpreadStructurePlacement)set.placement();
        var gen = level.getChunkSource().getGenerator();
        var origin = placement.getPotentialStructureChunk(level.getSeed(), 0, 0);
        var start = structure.generate(registry, gen, gen.getBiomeSource(), level.getChunkSource().randomState(),
                level.getStructureManager(), level.getSeed(), origin, 0, level, structure.biomes()::contains);
        require(start.isValid(), "Structure did not generate");
        var box = start.getPieces().getFirst().getBoundingBox();
        level.getChunk(origin.x, origin.z).setStartForStructure(structure, start);
        for (int x = box.minX()>>4; x <= (box.maxX()>>4); ++x) {
            for (int z = box.minZ()>>4; z <= (box.maxZ()>>4); ++z) {
                var chunk = new ChunkPos(x, z);
                level.getChunk(x,z).addReferenceForStructure(structure, origin.toLong());
                var bounds = new BoundingBox(chunk.getMinBlockX(),level.getMinBuildHeight(),chunk.getMinBlockZ(),
                    chunk.getMaxBlockX(),level.getMaxBuildHeight()-1,chunk.getMaxBlockZ());
                start.placeInChunk(level, level.structureManager(), gen, level.random, bounds, chunk);
            }
        }
        var pos = new BlockPos(box.minX()+18, box.minY()+4, box.minZ()+18);
        require(level.getBlockState(pos).is(Blocks.WAXED_CHISELED_COPPER), "No real altar at "+pos);
        require(level.structureManager().getStructureWithPieceAt(pos, structure).isValid(), "Missing structure index");
        return pos;
    }

    @GameTest(template = "meridian_observatory", timeoutTicks = 180, skyAccess = true)
    public static void actualRightClick(GameTestHelper helper) {
        var key = ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse("afterglow:verdigris"));
        var level = helper.getLevel().getServer().getLevel(key);
        require(level != null, "Test world lacks Verdigris");
        var altar = buildArena(level);
        var chunk = new ChunkPos(altar);
        level.setChunkForced(chunk.x, chunk.z, true);
        var stray = altar.above(45);
        level.setBlockAndUpdate(stray, Blocks.WAXED_CHISELED_COPPER.defaultBlockState());
        require(click(level, stray, InteractionHand.MAIN_HAND) != InteractionResult.SUCCESS, "Stray altar accepted");
        require(level.getBlockState(stray).is(Blocks.WAXED_CHISELED_COPPER), "Stray altar mutated");
        require(click(level, altar.below(), InteractionHand.MAIN_HAND) != InteractionResult.SUCCESS, "Wrong block accepted");
        require(click(level, altar, InteractionHand.OFF_HAND) != InteractionResult.SUCCESS, "Offhand accepted");
        require(level.getBlockState(altar).is(Blocks.WAXED_CHISELED_COPPER), "Altar changed prematurely");
        require(click(level, altar, InteractionHand.MAIN_HAND) == InteractionResult.SUCCESS, "Right click did not trigger boss");
        require(level.getBlockState(altar).is(Blocks.CRYING_OBSIDIAN), "Altar did not activate");
        var mobs = level.getEntitiesOfClass(Mob.class, new AABB(altar).inflate(12), mob -> mob.getType()==EntityType.HUSK);
        require(mobs.size()==1, "Expected only one husk");
        var mob = mobs.getFirst();
        require(mob.hurt(level.damageSources().genericKill(), Float.MAX_VALUE), "Cannot kill guardian");
        helper.runAfterDelay(50, () -> {
            require(level.getBlockState(altar).is(Blocks.CHEST), "Expected chest after real right-click fight");
            level.setBlockAndUpdate(altar, Blocks.WAXED_CHISELED_COPPER.defaultBlockState());
            click(level, altar, InteractionHand.MAIN_HAND);
            require(level.getBlockState(altar).is(Blocks.WAXED_CHISELED_COPPER), "Could reset by replacing altar");
            require(level.getEntitiesOfClass(Mob.class, new AABB(altar).inflate(12),
                    e -> e.getType()==EntityType.HUSK).isEmpty(), "Second boss spawned");
            level.setChunkForced(chunk.x, chunk.z, false);
            System.out.println("AFTERGLOW_WORLD_CLICK_OK Verdigris jigsaw + indexed start, rejected stray altar, wrong block and offhand, useItemOn, one guardian, chest and anti-reset, altar "+altar);
            helper.succeed();
        });
    }
}
