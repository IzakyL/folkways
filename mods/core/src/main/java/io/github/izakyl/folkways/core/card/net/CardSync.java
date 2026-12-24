package io.github.izakyl.folkways.core.card.net;

import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.facility.api.Operations;
import io.github.izakyl.folkways.core.colony.charter.CurrentColony;
import io.netty.buffer.Unpooled;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Function;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Tells each player the live status of the cards they look at, every {@link #PERIOD} ticks and only when it changed:
 * the cards whose windows they hold open, and whatever else a module says they look at (the facilities selected in the
 * command view). Nobody else hears a facility's readings.
 */
@EventBusSubscriber(modid = FolkwaysCoreMod.CORE_ID)
public final class CardSync {
    public static final int PERIOD = 10;
    private static final int POINT_PERIOD = 2;
    private static final Map<ServerPlayer, Map<UUID, Sample>> POINTS = new WeakHashMap<>();
    private static final int MOST_WATCHED = 16;
    private static final Map<ServerPlayer, Set<UUID>> WATCHED = new WeakHashMap<>();
    private static final Map<ServerPlayer, Map<UUID, byte[]>> SENT = new WeakHashMap<>();
    private static final List<Function<ServerPlayer, List<UUID>>> LOOKING = new CopyOnWriteArrayList<>();

    private record Sample(UUID colony, Map<String, Vec3> points, boolean moving) {
    }

    private CardSync() {
    }

    /** Adds what else a player looks at, such as the facilities selected in the command view. */
    public static void looking(Function<ServerPlayer, List<UUID>> source) {
        LOOKING.add(source);
    }

    static void watch(ServerPlayer player, CardWatch watch) {
        if (CurrentColony.of(player).filter(colony -> colony.id().equals(watch.colony())).isEmpty()) {
            return;
        }
        Set<UUID> watched = WATCHED.computeIfAbsent(player, ignored -> new LinkedHashSet<>());
        if (!watch.open()) {
            watched.remove(watch.facility());
        } else if (watched.size() < MOST_WATCHED) {
            watched.add(watch.facility());
        }
        if (SENT.containsKey(player)) {
            SENT.get(player).remove(watch.facility());
        }
    }

    @SubscribeEvent
    public static void tick(ServerTickEvent.Post event) {
        int tick = event.getServer().getTickCount();
        if (tick % POINT_PERIOD != 0) {
            return;
        }
        for (ServerPlayer player : event.getServer().getPlayerList().getPlayers()) {
            Colony colony = CurrentColony.of(player).orElse(null);
            Set<UUID> looked = looked(player, colony);
            if (tick % PERIOD == 0 && colony != null) {
                due(player, colony, looked).forEach(status -> PacketDistributor.sendToPlayer(player, status));
            }
            syncPoints(player, colony, looked);
        }
    }

    @SubscribeEvent
    public static void loggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        POINTS.remove(event.getEntity());
        WATCHED.remove(event.getEntity());
        SENT.remove(event.getEntity());
    }

    /** What this player is owed now: each card they look at whose status changed since they were last told. */
    public static List<CardStatus> due(ServerPlayer player) {
        Colony colony = CurrentColony.of(player).orElse(null);
        Set<UUID> looked = looked(player, colony);
        return colony == null ? List.of() : due(player, colony, looked);
    }

    private static Set<UUID> looked(ServerPlayer player, Colony colony) {
        if (colony == null) {
            SENT.remove(player);
            WATCHED.remove(player);
            return Set.of();
        }
        Set<UUID> looked = new LinkedHashSet<>(WATCHED.getOrDefault(player, Set.of()));
        LOOKING.forEach(source -> looked.addAll(source.apply(player)));
        return looked;
    }

    private static void syncPoints(ServerPlayer player, Colony colony, Set<UUID> looked) {
        Map<UUID, Sample> sent = POINTS.computeIfAbsent(player, ignored -> new HashMap<>());
        long tick = player.serverLevel().getGameTime();
        sent.entrySet().removeIf(entry -> {
            Sample last = entry.getValue();
            if (colony != null && last.colony().equals(colony.id()) && looked.contains(entry.getKey())) {
                return false;
            }
            PacketDistributor.sendToPlayer(player, new CardPoints(last.colony(), entry.getKey(), tick, Map.of()));
            return true;
        });
        for (UUID facility : looked) {
            Map<String, Vec3> points = Operations.find(colony, facility)
                .map(operating -> CardPoints.sample(player.getServer(), operating)).orElse(Map.of());
            Sample last = sent.get(facility);
            if (points.isEmpty() && last == null) {
                continue;
            }
            // Repeat the final position once to tell the predictor that velocity is now zero.
            boolean moving = last != null && !points.equals(last.points());
            if (last == null || moving || last.moving()) {
                PacketDistributor.sendToPlayer(player, new CardPoints(colony.id(), facility, tick, points));
                if (points.isEmpty()) {
                    sent.remove(facility);
                } else {
                    sent.put(facility, new Sample(colony.id(), points, moving));
                }
            }
        }
    }

    private static List<CardStatus> due(ServerPlayer player, Colony colony, Set<UUID> looked) {
        Map<UUID, byte[]> sent = SENT.computeIfAbsent(player, ignored -> new HashMap<>());
        sent.keySet().retainAll(looked);
        List<CardStatus> due = new ArrayList<>();
        for (UUID facility : looked) {
            Operations.find(colony, facility).ifPresent(operating -> {
                CardStatus status = CardStatus.of(player.getServer(), colony, operating);
                byte[] signature = signature(player, status);
                if (!Arrays.equals(signature, sent.get(facility))) {
                    sent.put(facility, signature);
                    due.add(status);
                }
            });
        }
        return due;
    }

    // Rows carry item stacks, which have no value equality, so a status is compared as it would travel.
    private static byte[] signature(ServerPlayer player, CardStatus status) {
        var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), player.registryAccess());
        try {
            CardStatus.STREAM_CODEC.encode(buffer, status);
            byte[] bytes = new byte[buffer.readableBytes()];
            buffer.readBytes(bytes);
            return bytes;
        } finally {
            buffer.release();
        }
    }
}
