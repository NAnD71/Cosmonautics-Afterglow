package dev.afterglowcombat;

import java.util.Map;
import java.lang.reflect.Method;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.phys.AABB;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Test hook only. GameTest supplies a temporary flat world, not a natural structure start. */
@Mod("afterglow_combat")
@GameTestHolder("afterglow")
@PrefixGameTestTemplate(false)
public final class Combat {
    private static final String SLOT = "afterglow:zenith_warden@fixture";
    private static void require(boolean ok, String message) {
        if (!ok) throw new IllegalStateException(message);
    }

    private static String summon(ServerLevel level, ServerPlayer actor, BlockPos pos) {
        try {
            var field = Class.forName("dev.afterglow.BossCatalog").getDeclaredField("rules");
            field.setAccessible(true);
            var id = ResourceLocation.parse("afterglow:zenith_warden");
            Object rule = ((Map<?,?>)field.get(null)).get(id);
            require(rule != null, "Missing boss rule");
            Method spawn = Class.forName("dev.afterglow.Encounters").getDeclaredMethod(
                "spawn", ServerLevel.class, ServerPlayer.class, BlockPos.class, String.class, rule.getClass());
            spawn.setAccessible(true);
            return (String)spawn.invoke(null, level, actor, pos, SLOT, rule);
        } catch (ReflectiveOperationException ex) {
            throw new IllegalStateException("Could not call spawn", ex);
        }
    }

    private static BlockPos findAltar(GameTestHelper h) {
        for (int y = 3; y <= 6; ++y) {
            var pos = h.absolutePos(new BlockPos(18, y, 18));
            if (h.getLevel().getBlockState(pos).is(Blocks.WAXED_CHISELED_COPPER)) return pos;
        }
        throw new IllegalStateException("Template does not contain the intended altar");
    }

    @GameTest(template = "meridian_observatory", timeoutTicks = 180, skyAccess = true)
    public static void meridianFight(GameTestHelper helper) {
        var level = helper.getLevel();
        var pos = findAltar(helper);
        var actor = FakePlayerFactory.getMinecraft(level);
        actor.moveTo(pos.getX()+3.5, pos.getY(), pos.getZ()+.5, 90, 0);
        String result = summon(level, actor, pos);
        require(result == null, "Spawn failed: "+result);
        require(level.getBlockState(pos).is(Blocks.CRYING_OBSIDIAN), "Altar not active");
        require("spent".equals(summon(level, actor, pos)), "Could spawn twice");
        var local = new AABB(pos).inflate(12);
        var mobs = level.getEntitiesOfClass(Mob.class, local, mob -> mob.getType()==EntityType.HUSK);
        require(mobs.size()==1, "Expected one guardian");
        var mob = mobs.getFirst();
        require(mob.getHealth()==180 && mob.getMaxHealth()==180, "Wrong HP");
        require(Math.abs(mob.getScale()-1.6)<.01, "Incorrect scale");
        require(mob.getMainHandItem().is(Items.TRIDENT), "Missing trident");
        mob.setHealth(60);
        helper.runAfterDelay(50, () -> {
            var state = mob.getPersistentData().getCompound("afterglow:guardian");
            int left = state.getInt("left");
            require(state.getBoolean("enraged") && left >= 86 && left <= 106, "No accelerated pulse, left="+left);
            require(mob.hurt(level.damageSources().genericKill(), Float.MAX_VALUE), "Lethal damage rejected");
        });
        helper.runAfterDelay(82, () -> {
            require(mob.isRemoved(), "Mob has not been removed");
            require(level.getBlockState(pos).is(Blocks.CHEST), "Did not convert altar to a reward chest");
            var chest = (ChestBlockEntity)level.getBlockEntity(pos);
            require(chest != null && chest.getLootTable()!=null &&
                chest.getLootTable().location().equals(ResourceLocation.parse("afterglow:chests/meridian_cache")),
                "Wrong chest table");
            chest.unpackLootTable(null);
            int scopes = 0, other = 0;
            for (int i=0; i<chest.getContainerSize(); ++i) {
                var stack = chest.getItem(i);
                if (stack.isEmpty()) continue;
                if (!stack.is(Items.SPYGLASS)) { ++other; continue; }
                scopes += stack.getCount();
                require(stack.getHoverName().getString().equals("归航镜 · 子午线"), "Wrong relic name");
                var buffs = stack.get(DataComponents.ATTRIBUTE_MODIFIERS).modifiers();
                require(buffs.size()==2 && buffs.stream().allMatch(b -> b.slot()==EquipmentSlotGroup.OFFHAND)
                    && buffs.stream().anyMatch(b -> b.attribute().equals(Attributes.SAFE_FALL_DISTANCE) && b.modifier().amount()==5)
                    && buffs.stream().anyMatch(b -> b.attribute().equals(Attributes.STEP_HEIGHT) && b.modifier().amount()==.5),
                    "Relic offhand bonuses missing");
            }
            require(scopes==1 && other>0, "Wrong loot contents");
            require("spent".equals(summon(level, actor, pos)), "Could reopen a completed fight");
            require(level.getBlockEntity(pos)==chest, "Duplicate attempt changed the reward chest");
            System.out.println("AFTERGLOW_COMBAT_OK template, spawn, active lock, 180 HP, scale, trident, enrage, pulse, lethal damage, chest, loot, relic modifiers, victory lock");
            helper.succeed();
        });
    }
}
