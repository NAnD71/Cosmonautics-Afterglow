package dev.afterglow.flight;

import com.mojang.logging.LogUtils;
import dev.devce.rocketnautics.content.RocketDimensions;
import dev.devce.rocketnautics.content.orbit.DeepSpaceInstance;
import dev.devce.rocketnautics.content.orbit.universe.CubePlanet;
import dev.ryanhcode.sable.api.SubLevelHelper;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.neoforged.fml.ModList;
import org.slf4j.Logger;

/** Validate the entire crossing while every ship still belongs to the source dimension. */
public final class LandingGuard {
    private static final Logger LOG = LogUtils.getLogger();
    private static final Map<DeepSpaceInstance, Integer> NOTICES = new WeakHashMap<>();
    private static final ResourceLocation FOREST = ResourceLocation.fromNamespaceAndPath("twilightforest", "twilight_forest");

    private LandingGuard() {}

    public static boolean mayLand(MinecraftServer server, DeepSpaceInstance instance, CubePlanet body) {
        var link = body.linkedDimension();
        ServerLevel target = server.getLevel(link.key());
        ServerLevel space = server.getLevel(RocketDimensions.DEEP_SPACE);
        if (target == null || space == null) {
            return deny(server, instance, link.key().location(), "目标维度尚未加载", null);
        }
        boolean smaller = target.getSectionsCount() < space.getSectionsCount();
        boolean forest = FOREST.equals(link.key().location()) && ModList.get().isLoaded("twilightforest");
        if (!smaller && !forest) return true;
        try {
            String reason = forest ? portalLock(server, instance) : null;
            if (reason == null && smaller) reason = checkFleet(server, instance, space, target.getSectionsCount());
            if (reason != null) return deny(server, instance, link.key().location(), reason, null);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError unavailable) {
            return deny(server, instance, link.key().location(), "无法核验船体或乘员，请检查服务端日志", unavailable);
        }
        NOTICES.remove(instance);
        return true;
    }

    private static String checkFleet(MinecraftServer server, DeepSpaceInstance instance, ServerLevel space, int height) {
        if (!instance.getUnloadedSublevels().isEmpty()) return "请先加载此深空区域内的全部船体";
        var roots = new ArrayList<SubLevel>();
        instance.collectLoadedSublevels(server, roots::add);
        var visited = new HashSet<UUID>();
        for (var root : roots) {
            if (root.isRemoved() || visited.contains(root.getUniqueId())) continue;
            // WarpSubLevel also moves connected vessels whose centers may lie beyond
            // the instance bounds. Follow exactly the same Sable dependency chain.
            for (var part : SubLevelHelper.getConnectedChain(root)) {
                if (!(part instanceof ServerSubLevel ship) || ship.isRemoved() || ship.getLevel() != space)
                    return "连接的船体暂时无法核验，请先加载全部船体";
                if (!visited.add(ship.getUniqueId())) continue;
                for (var holder : ship.getPlot().getLoadedChunks()) {
                    var sections = holder.getChunk().getSections();
                    for (int i = 0; i < sections.length; i++) {
                        if (!fitsSection(i, space.getSectionsCount(), height) && !sections[i].hasOnlyAir())
                            return "船体超出目标维度的可用高度，请收拢船体或改道";
                    }
                }
            }
        }
        return null;
    }

    public static boolean fitsSection(int index, int sourceCount, int destinationCount) {
        int mapped = index + destinationCount / 2 - sourceCount / 2;
        return mapped >= 0 && mapped < destinationCount;
    }

    /** Mirrors Twilight Forest 4.7.3196's portal advancement check without a hard dependency. */
    private static String portalLock(MinecraftServer server, DeepSpaceInstance instance)
            throws ReflectiveOperationException {
        var crew = new ArrayList<ServerPlayer>();
        instance.collectOnlinePlayers(server, crew::add);
        boolean offline = !instance.getOfflinePlayers().isEmpty();
        if (!offline && crew.stream().allMatch(p -> p.isCreative() || p.isSpectator())) return null;
        // The config helper uses this player only for server-side advancement lookup.
        Player context = crew.isEmpty() ? server.getPlayerList().getPlayers().stream().findFirst().orElse(null)
                : crew.getFirst();
        if (context == null) return "请等待乘员上线后核验暮色森林进度";
        var config = Class.forName("twilightforest.config.TFConfig");
        var required = (ResourceLocation) config.getMethod("getPortalLockingAdvancement", Player.class)
                .invoke(null, context);
        if (required == null) return null;
        if (offline) return "请等待全部乘员上线后核验暮色森林进度";
        var advancement = server.getAdvancements().get(required);
        for (ServerPlayer player : crew) {
            if (player.isCreative() || player.isSpectator()) continue;
            if (advancement == null || !player.getAdvancements().getOrStartProgress(advancement).isDone())
                return "请先让全部乘员达成暮色森林要求的进度 " + required;
        }
        return null;
    }

    private static boolean deny(MinecraftServer server, DeepSpaceInstance instance,
            ResourceLocation destination, String reason, Throwable error) {
        int now = server.getTickCount();
        Integer last = NOTICES.get(instance);
        if (last == null || now - last >= 100) {
            NOTICES.put(instance, now);
            LOG.warn("Landing of instance {} at {} blocked: {}", instance.getId(), destination, reason, error);
            if (server.getLevel(RocketDimensions.DEEP_SPACE) != null) {
                var notice = Component.literal("已暂停降落至 " + destination + "。 " + reason + "。");
                instance.collectOnlinePlayers(server, player -> player.displayClientMessage(notice, true));
            }
        }
        return false;
    }
}
