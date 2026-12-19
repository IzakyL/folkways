package io.github.izakyl.folkways.core.front.engine.colony;

import io.github.izakyl.folkways.core.front.engine.net.DebugStatePacket;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.plan.internal.Claim;
import io.github.izakyl.folkways.core.plan.internal.Resource;
import io.github.izakyl.folkways.core.runtime.LaborSnapshot;
import io.github.izakyl.folkways.core.work.api.ReservedInput;
import io.github.izakyl.folkways.core.work.internal.LaborIncident;
import io.github.izakyl.folkways.core.front.api.ui.Pages;
import io.github.izakyl.folkways.core.colony.charter.Charters;
import java.util.Optional;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import io.github.izakyl.folkways.core.forge.net.PacketDistributor;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.event.TickEvent.ServerTickEvent;

// A session subscription belonging to the reader, not a colony setting shared with its other keepers.
public final class LaborDebug {
    private static final int INTERVAL = 200;
    private static final Map<UUID, Watch> WATCHING = new HashMap<>();

    private static final class Watch {
        final UUID colony;
        long next;
        final IncidentFeed incidents = new IncidentFeed();

        Watch(UUID colony) {
            this.colony = colony;
        }
    }

    private LaborDebug() {
    }

    public static void install() {
        MinecraftForge.EVENT_BUS.addListener(LaborDebug::tick);
        MinecraftForge.EVENT_BUS.addListener(LaborDebug::incident);
        MinecraftForge.EVENT_BUS.addListener(
            (PlayerEvent.PlayerLoggedOutEvent event) -> forget(event.getEntity().getUUID()));
        MinecraftForge.EVENT_BUS.addListener((ServerStoppedEvent event) -> {
            WATCHING.clear();
            LaborIncident.subscriptions(Set.of());
        });
    }

    public static boolean enabled(Player player) {
        Watch watch = WATCHING.get(player.getUUID());
        return watch != null && Pages.colonyOf(player).map(colony -> watch.colony.equals(colony.id())).orElse(false);
    }

    public static void set(Player player, boolean on) {
        if (!(player instanceof ServerPlayer reader)) {
            return;
        }
        if (!on) {
            debugState(reader, Optional.empty());
            if (WATCHING.remove(reader.getUUID()) != null) {
                subscriptions();
                reader.sendSystemMessage(Component.translatable("folkways.debug.disabled"));
            }
            return;
        }
        Pages.colonyOf(reader).ifPresent(colony -> {
            debugState(reader, Optional.of(colony.id()));
            Watch before = WATCHING.get(reader.getUUID());
            if (before == null || !before.colony.equals(colony.id())) {
                WATCHING.put(reader.getUUID(), new Watch(colony.id()));
                subscriptions();
                reader.sendSystemMessage(Component.translatable("folkways.debug.enabled"));
            }
        });
    }

    private static void forget(UUID player) {
        var server = net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer();
        ServerPlayer reader = server == null ? null : server.getPlayerList().getPlayer(player);
        if (reader != null) {
            debugState(reader, Optional.empty());
        }
        if (WATCHING.remove(player) != null) {
            subscriptions();
        }
    }

    private static void debugState(ServerPlayer reader, Optional<UUID> colony) {
        PacketDistributor.sendToPlayer(reader,
            new DebugStatePacket(colony));
    }

    private static void subscriptions() {
        LaborIncident.subscriptions(WATCHING.values().stream().map(watch -> watch.colony).collect(Collectors.toSet()));
    }

    private static void tick(ServerTickEvent event) { if (event.phase != net.minecraftforge.event.TickEvent.Phase.END) return;
        if (WATCHING.isEmpty()) {
            return;
        }
        var server = event.getServer();
        long now = server.getTickCount();
        if (WATCHING.entrySet().removeIf(entry -> {
            ServerPlayer reader = server.getPlayerList().getPlayer(entry.getKey());
            Colony colony = ColonyGround.of(server, entry.getValue().colony).orElse(null);
            if (reader == null || colony == null || !enabled(reader)
                    || !Charters.member(server, colony, reader.getUUID())) {
                if (reader != null) {
                    debugState(reader, Optional.empty());
                }
                return true;
            }
            Watch watch = entry.getValue();
            watch.incidents.flush(now, (message, count) -> sendIncident(reader, message, count));
            if (now < watch.next) {
                return false;
            }
            watch.next = now + INTERVAL;
            LaborSnapshot.of(reader.serverLevel(), colony.id()).ifPresentOrElse(snapshot -> report(reader, snapshot),
                () -> reader.sendSystemMessage(Component.translatable("folkways.debug.waiting",
                    reader.serverLevel().dimension().location().toString())));
            return false;
        })) {
            subscriptions();
        }
    }

    private static void incident(LaborIncident event) {
        // Engine reports reach here on the server thread; validate membership at delivery, not just at toggle-on.
        boolean logged = false;
        for (var entry : WATCHING.entrySet()) {
            Watch watch = entry.getValue();
            if (!watch.colony.equals(event.colony())) {
                continue;
            }
            var server = net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer();
            if (server == null) {
                return;
            }
            ServerPlayer reader = server.getPlayerList().getPlayer(entry.getKey());
            Colony colony = ColonyGround.of(server, watch.colony).orElse(null);
            if (reader == null || colony == null || !Charters.member(server, colony, reader.getUUID())) {
                continue;
            }
            if (!logged) {
                org.slf4j.LoggerFactory.getLogger("folkways-debug").info("incident colony={} key={} {}",
                    event.colony(), event.key(), event.message().getString());
                logged = true;
            }
            watch.incidents.offer(event.key(), event.message(), server.getTickCount(),
                (message, count) -> sendIncident(reader, message, count));
        }
    }

    private static void sendIncident(ServerPlayer reader, Component message, long count) {
        reader.sendSystemMessage(count == 1 ? message
            : Component.translatable("folkways.debug.incident.repeated", message, count));
    }

    static void report(ServerPlayer reader, LaborSnapshot snapshot) {
        var census = snapshot.census();
        int residents = census.standing().values().stream().mapToInt(Integer::intValue).sum();
        int nodes = census.phases().values().stream().mapToInt(Integer::intValue).sum();
        reader.sendSystemMessage(Component.translatable("folkways.debug.status",
            reader.serverLevel().dimension().location().toString(), residents,
            census.standing().getOrDefault("idle", 0), nodes, census.planned(), snapshot.solvingMillis(),
            snapshot.scheduleMillis(), snapshot.limitedSchedules()));
        reader.sendSystemMessage(Component.translatable("folkways.debug.blocked", summary(census.unassigned()),
            summary(snapshot.shortages()), summary(census.missing())));
        if (!snapshot.examples().isEmpty()) {
            reader.sendSystemMessage(Component.translatable("folkways.debug.examples", String.join("; ", snapshot.examples())));
        }
        for (LaborSnapshot.Suspended suspended : snapshot.suspended()) {
            reader.sendSystemMessage(suspendedLine(suspended));
        }
    }

    private static Component suspendedLine(LaborSnapshot.Suspended suspended) {
        var work = suspended.work();
        Component reason = Component.translatable("folkways.debug.suspended.reason."
            + work.reason().name().toLowerCase(Locale.ROOT));
        return Component.translatable("folkways.debug.suspended", work.node().toString(), work.owner().toString(),
            work.lastResident().toString(), work.sinceTick(), reason, reservations(suspended));
    }

    private static Component reservations(LaborSnapshot.Suspended suspended) {
        if (suspended.claims().isEmpty()) {
            return inputs(suspended.inputs());
        }
        var result = Component.empty();
        for (Claim claim : suspended.claims()) {
            if (!result.getSiblings().isEmpty()) {
                result.append(", ");
            }
            Component entry;
            Resource on = claim.on();
            if (on instanceof Resource.Transport transport) {
                entry = Component.translatable("folkways.debug.suspended.claim.transport",
                    transport.resource().toString(), claim.amount(), transport.unit().toString());
            } else if (on instanceof Resource.Transit transit) {
                entry = Component.translatable("folkways.debug.suspended.claim.lot",
                    transit.spec().describe(), claim.amount(), transit.where().toString());
            } else if (on instanceof Resource.Lot lot) {
                entry = Component.translatable("folkways.debug.suspended.claim.lot",
                    lot.spec().describe(), claim.amount(), lot.where().toString());
            } else if (on instanceof Resource.Space space) {
                entry = Component.translatable("folkways.debug.suspended.claim.space",
                    space.spec().describe(), claim.amount(), space.where().toString());
            } else if (on instanceof Resource.Cargo cargo) {
                entry = Component.translatable("folkways.debug.suspended.claim.cargo",
                    cargo.spec().describe(), claim.amount(), cargo.resident().toString());
            } else {
                Resource.Handed handed = (Resource.Handed) on;
                entry = Component.translatable("folkways.debug.suspended.claim.handed",
                    handed.spec().describe(), claim.amount(), handed.by().toString());
            }
            result.append(entry);
        }
        return result;
    }

    private static Component inputs(List<ReservedInput> inputs) {
        if (inputs.isEmpty()) {
            return Component.translatable("folkways.debug.suspended.inputs.none");
        }
        var result = Component.empty();
        for (ReservedInput input : inputs) {
            if (!result.getSiblings().isEmpty()) {
                result.append(", ");
            }
            Component location = input.store()
                .<Component>map(store -> Component.translatable("folkways.debug.suspended.inputs.store", store.toString()))
                .orElseGet(() -> input.resident()
                    .<Component>map(resident -> Component.translatable("folkways.debug.suspended.inputs.resident",
                        resident.toString()))
                    .orElseGet(() -> input.producer()
                        .<Component>map(producer -> Component.translatable("folkways.debug.suspended.inputs.pending",
                            producer.toString()))
                        .orElseGet(() -> Component.translatable("folkways.debug.suspended.inputs.unlocated"))));
            result.append(Component.translatable("folkways.debug.suspended.input", input.goods().describe(),
                input.count(), location));
        }
        return result;
    }

    private static String summary(Map<String, ? extends Number> counts) {
        return counts.entrySet().stream()
            .sorted((a, b) -> {
                int byCount = Long.compare(b.getValue().longValue(), a.getValue().longValue());
                return byCount == 0 ? a.getKey().compareTo(b.getKey()) : byCount;
            })
            .limit(3).map(entry -> entry.getKey() + "=" + entry.getValue()).collect(Collectors.joining(", ", "{", "}"));
    }
}
