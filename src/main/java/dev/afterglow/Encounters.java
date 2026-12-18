package dev.afterglow;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.BossEvent;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.EntityTravelToDimensionEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import static dev.afterglow.BossCatalog.Boss;

public final class Encounters {
    private static final String KEY = "afterglow:guardian";
    private final Map<UUID, ServerBossEvent> bars = new HashMap<>();

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void interact(PlayerInteractEvent.RightClickBlock e) {
        if (e.getHand() != InteractionHand.MAIN_HAND || !(e.getEntity() instanceof ServerPlayer player)
                || player.isSpectator() || !player.mayBuild()) return;
        var level = player.serverLevel();
        BlockPos pos = e.getPos();
        var block = level.getBlockState(pos).getBlock();
        for (var b : BossCatalog.rules.values()) {
            if (block != b.altar() || !level.dimension().location().equals(b.dimension())) continue;
            var structure = level.registryAccess().registryOrThrow(Registries.STRUCTURE).get(b.structure());
            if (structure == null) continue;
            var start = level.structureManager().getStructureWithPieceAt(pos, structure);
            if (!start.isValid() || !level.mayInteract(player, pos)) continue;
            String slot = b.id() + "@" + start.getChunkPos().toLong();
            e.setCanceled(true);
            e.setCancellationResult(InteractionResult.SUCCESS);
            String message = spawn(level, player, pos, slot, b);
            if (message != null) player.displayClientMessage(Component.translatable("afterglow." + message), true);
            return;
        }
    }

    static String spawn(ServerLevel level, ServerPlayer player, BlockPos pos, String slot, Boss b) {
        var ledger = ArenaLedger.get(level);
        if (ledger.occupied(slot)) return "spent";
        if (level.getDifficulty() == Difficulty.PEACEFUL) return "peaceful";
        var lootKey = ResourceKey.create(Registries.LOOT_TABLE, b.loot());
        if (level.getServer().reloadableRegistries().getLootTable(lootKey) == LootTable.EMPTY) return "loot_missing";
        if (!(BuiltInRegistries.ENTITY_TYPE.get(b.entity()).create(level) instanceof Mob mob)) return "invalid_entity";
        mob.moveTo(pos.getX()+0.5, pos.getY()+1.01, pos.getZ()+0.5, player.getYRot()+180, 0);
        mob.setPersistenceRequired();
        mob.setCustomName(Component.literal(b.name()));
        mob.setCustomNameVisible(true);
        mob.setCanPickUpLoot(false);
        base(mob, Attributes.MAX_HEALTH, b.health());
        base(mob, Attributes.ATTACK_DAMAGE, b.damage());
        base(mob, Attributes.ARMOR, b.armor());
        base(mob, Attributes.SCALE, b.scale());
        base(mob, Attributes.KNOCKBACK_RESISTANCE, .8);
        mob.setHealth(mob.getMaxHealth());
        b.equipment().forEach((s,item) -> {
            mob.setItemSlot(s, new ItemStack(item));
            mob.setDropChance(s, 0);
        });
        mob.refreshDimensions();
        if (!level.noCollision(mob, mob.getBoundingBox())) return "blocked";
        // Snapshot the fight so configuration reloads cannot change rewards halfway through.
        var data = new CompoundTag();
        data.putString("slot", slot);
        data.putLong("pos", pos.asLong());
        data.putString("altar", BuiltInRegistries.BLOCK.getKey(b.altar()).toString());
        data.putString("container", BuiltInRegistries.BLOCK.getKey(b.reward()).toString());
        data.putString("loot", b.loot().toString());
        data.putInt("interval", b.pulse().interval());
        data.putInt("left", b.pulse().interval());
        data.putFloat("radius", b.pulse().radius());
        data.putFloat("damage", b.pulse().damage());
        data.putFloat("enrage", b.pulse().enrage());
        mob.getPersistentData().put(KEY, data);
        mob.restrictTo(pos, 16);
        if (!player.isCreative()) mob.setTarget(player);
        if (!ledger.tryStart(slot, mob.getUUID())) return "spent";
        if (!level.addFreshEntity(mob)) {
            ledger.finish(slot, mob.getUUID(), false);
            return "blocked";
        }
        if (!level.setBlockAndUpdate(pos, Blocks.CRYING_OBSIDIAN.defaultBlockState())) {
            mob.discard();
            return "blocked";
        }
        level.playSound(null, pos, SoundEvents.BEACON_ACTIVATE, SoundSource.HOSTILE, 1.5f, 0.7f);
        return null;
    }

    private static void base(Mob mob, Holder<Attribute> key, double value) {
        var attr = mob.getAttribute(key);
        if (attr != null) attr.setBaseValue(value);
    }

    @SubscribeEvent
    public void stay(EntityTravelToDimensionEvent e) {
        if (e.getEntity() instanceof Mob m && m.getPersistentData().contains(KEY)) e.setCanceled(true);
    }

    @SubscribeEvent
    public void tick(EntityTickEvent.Post e) {
        if (!(e.getEntity() instanceof Mob mob) || !(mob.level() instanceof ServerLevel level)
                || !mob.isAlive() || !mob.getPersistentData().contains(KEY)) return;
        var data = mob.getPersistentData().getCompound(KEY);
        BlockPos pos = BlockPos.of(data.getLong("pos"));
        Vec3 center = Vec3.atBottomCenterOf(pos.above());
        if (mob.distanceToSqr(center) > 24 * 24) {
            mob.teleportTo(center.x, center.y, center.z);
            mob.setDeltaMovement(Vec3.ZERO);
            mob.getNavigation().stop();
        }
        var bar = bars.computeIfAbsent(mob.getUUID(), id -> new ServerBossEvent(mob.getName(),
                BossEvent.BossBarColor.BLUE, BossEvent.BossBarOverlay.NOTCHED_10));
        float health = Math.clamp(mob.getHealth()/mob.getMaxHealth(), 0, 1);
        bar.setProgress(health);
        boolean enraged = health <= data.getFloat("enrage");
        if (mob.tickCount % 10 == 0) {
            for (ServerPlayer p : java.util.List.copyOf(bar.getPlayers()))
                if (p.level() != level || p.distanceToSqr(center) > 48*48) bar.removePlayer(p);
            for (var p : level.players()) if (p.distanceToSqr(center) <= 48*48) bar.addPlayer(p);
        }
        if (enraged && !data.getBoolean("enraged")) {
            data.putBoolean("enraged", true);
            data.putInt("left", Math.min(data.getInt("left"), 45));
            level.playSound(null,pos,SoundEvents.WARDEN_ROAR,SoundSource.HOSTILE,1,1.4f);
        }
        bar.setColor(enraged ? BossEvent.BossBarColor.RED : BossEvent.BossBarColor.BLUE);
        int left = data.getInt("left") - 1;
        float radius = data.getFloat("radius");
        if (left == 30) level.playSound(null,pos,SoundEvents.BEACON_POWER_SELECT,SoundSource.HOSTILE,1.5f,1.4f);
        if (left <= 30 && left % 5 == 0) {
            for (int n=0; n<40; ++n) {
                double a = n * Math.PI / 20;
                level.sendParticles(enraged ? ParticleTypes.FLAME : ParticleTypes.SOUL_FIRE_FLAME,
                        center.x + radius*Math.cos(a), center.y - .8, center.z + radius*Math.sin(a), 1,0,.05,0,.005);
            }
        }
        if (left <= 0) {
            for (var p : level.players()) {
                Vec3 diff = p.position().subtract(center);
                if (p.isSpectator() || p.isCreative() || diff.horizontalDistanceSqr() > radius*radius || Math.abs(diff.y)>4) continue;
                if (p.hurt(level.damageSources().indirectMagic(mob, mob), data.getFloat("damage"))) {
                    p.push(diff.normalize().x*.6,.35,diff.normalize().z*.6);
                    p.hurtMarked = true;
                }
            }
            level.playSound(null,pos,SoundEvents.RESPAWN_ANCHOR_DEPLETE.value(),SoundSource.HOSTILE,1.2f,.7f);
            level.sendParticles(ParticleTypes.END_ROD, center.x, center.y, center.z, 90, 2,.4,2,.18);
            left = data.getInt("interval");
            if (enraged) left = Math.max(45, left * 2 / 3);
        }
        data.putInt("left", left);
    }

    @SubscribeEvent
    public void leave(EntityLeaveLevelEvent e) {
        if (!(e.getEntity() instanceof Mob mob) || !(e.getLevel() instanceof ServerLevel level)
                || !mob.getPersistentData().contains(KEY)) return;
        var bar = bars.remove(mob.getUUID());
        if (bar != null) bar.removeAllPlayers();
        var why = mob.getRemovalReason();
        if (why != Entity.RemovalReason.KILLED && why != Entity.RemovalReason.DISCARDED) return;
        var data = mob.getPersistentData().getCompound(KEY);
        boolean won = why == Entity.RemovalReason.KILLED;
        if (!ArenaLedger.get(level).finish(data.getString("slot"), mob.getUUID(), won)) return;
        BlockPos pos = BlockPos.of(data.getLong("pos"));
        var state = level.getBlockState(pos);
        if (!won) {
            if (state.is(Blocks.CRYING_OBSIDIAN)) level.setBlockAndUpdate(pos,
                    BuiltInRegistries.BLOCK.get(ResourceLocation.parse(data.getString("altar"))).defaultBlockState());
            return;
        }
        // Do not replace a player's construction if the original altar was mined.
        if (!state.is(Blocks.CRYING_OBSIDIAN) && !state.isAir())
            pos = BlockPos.findClosestMatch(pos, 6, 6, level::isEmptyBlock).orElse(mob.blockPosition());
        var box = BuiltInRegistries.BLOCK.get(ResourceLocation.parse(data.getString("container")));
        var key = ResourceKey.create(Registries.LOOT_TABLE, ResourceLocation.parse(data.getString("loot")));
        if ((level.isEmptyBlock(pos) || level.getBlockState(pos).is(Blocks.CRYING_OBSIDIAN))
                && level.setBlockAndUpdate(pos, box.defaultBlockState())
                && level.getBlockEntity(pos) instanceof RandomizableContainerBlockEntity cache) {
            cache.setLootTable(key);
            cache.setLootTableSeed(level.random.nextLong());
            cache.setChanged();
        } else {
            var stack = new ItemStack(box);
            stack.set(net.minecraft.core.component.DataComponents.CONTAINER_LOOT,
                    new net.minecraft.world.item.component.SeededContainerLoot(key, level.random.nextLong()));
            mob.spawnAtLocation(stack);
        }
        level.playSound(null,pos,SoundEvents.PLAYER_LEVELUP,SoundSource.PLAYERS,1,.75f);
        level.sendParticles(ParticleTypes.TOTEM_OF_UNDYING,pos.getX()+.5,pos.getY()+1.2,pos.getZ()+.5,65,.5,.35,.5,.18);
    }

    @SubscribeEvent
    public void stop(ServerStoppedEvent e) {
        bars.values().forEach(ServerBossEvent::removeAllPlayers);
        bars.clear();
    }
}
