package io.github.izakyl.folkways.core.command.combat.net;

import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.combat.api.Commands;
import io.github.izakyl.folkways.core.combat.api.Targets;
import io.github.izakyl.folkways.core.combat.api.Vehicles;
import io.github.izakyl.folkways.core.front.api.Books;
import io.github.izakyl.folkways.core.front.api.ui.Pages;
import io.github.izakyl.folkways.core.colony.charter.Charters;
import io.github.izakyl.folkways.core.colony.charter.CurrentColony;
import io.github.izakyl.folkways.core.resident.api.Bodies;
import io.github.izakyl.folkways.core.resident.api.Body;
import io.github.izakyl.folkways.core.command.combat.control.CombatSelectionOwnership;
import io.github.izakyl.folkways.core.command.combat.group.UnitGroup;
import io.github.izakyl.folkways.core.command.combat.group.UnitGroups;
import io.github.izakyl.folkways.core.world.api.Footing;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import io.github.izakyl.folkways.core.world.api.WorldSpaces;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;

/** Authoritative selection commands; clients submit intent, never navigation or membership edits. */
public final class SelectionOrders {
    private SelectionOrders() {
    }

    public static Optional<Colony> authorized(ServerPlayer player, UUID expected) {
        if (!player.getServer().isSameThread() || player.isSpectator() || !player.isAlive()) {
            return Optional.empty();
        }
        return Pages.colonyOf(player)
            .filter(colony -> colony.id().equals(expected))
            .filter(colony -> Books.actingFor(player, expected).isPresent());
    }

    /** Continuing an accepted task asks only that the player still keeps the colony and acts for it. */
    public static Optional<Colony> continuing(ServerPlayer player, UUID expected) {
        if (!player.getServer().isSameThread()
            || player.isRemoved()
            || player.isSpectator()
            || !player.isAlive()
            || !Books.keeps(player, expected)) {
            return Optional.empty();
        }
        // Use the player's chosen colony, not an unrelated panel temporarily open on screen.
        return CurrentColony.of(player).filter(colony -> colony.id().equals(expected));
    }

    /** Whether a player's standing order has lost its authority. Death, absence and distance do not end it. */
    public static boolean forfeited(MinecraftServer server, Colony colony, UUID commander) {
        if (!Charters.member(server, colony, commander)) {
            return true;
        }
        ServerPlayer player = server.getPlayerList().getPlayer(commander);
        return player != null && player.isAlive()
            && CurrentColony.of(player).filter(current -> current.id().equals(colony.id())).isEmpty();
    }

    public static boolean validCycle(int count, int cycleStart) {
        return cycleStart == -1 ? count == 1 : cycleStart >= 0 && cycleStart < count - 1;
    }

    public static boolean submit(
        ServerPlayer player,
        UUID colonyId,
        List<UUID> residents,
        List<WorldPos> points,
        int cycleStart,
        boolean attackMove) {
        try {
            Colony colony =
                authorized(player, colonyId).orElseThrow(() -> new IllegalArgumentException("unauthorized"));
            if (residents.isEmpty()
                || residents.size() > CombatPackets.MAX_MEMBERS
                || points.isEmpty()
                || points.size() > CombatPackets.MAX_POINTS
                || !validCycle(points.size(), cycleStart)) {
                return false;
            }
            List<Body> people = selectedGround(player, colony, residents);
            points.forEach(point -> validPoint(player, point));
            boolean accepted = UnitGroups.of(colony).commandSelectionPoints(people, points, cycleStart, attackMove);
            if (accepted) {
                trackGroup(player, colony, people);
            }
            return accepted;
        } catch (IllegalArgumentException | IllegalStateException rejected) {
            return false;
        }
    }

    /** Each click commits one waypoint without restarting any already accepted part of the route. */
    public static boolean append(
        ServerPlayer player, UUID colonyId, List<UUID> residents, WorldPos point, boolean attackMove) {
        try {
            Colony colony =
                authorized(player, colonyId).orElseThrow(() -> new IllegalArgumentException("unauthorized"));
            if (residents.isEmpty() || residents.size() > CombatPackets.MAX_MEMBERS) {
                return false;
            }
            List<Body> people = selectedGround(player, colony, residents);
            validPoint(player, point);
            boolean accepted = UnitGroups.of(colony).appendSelectionPoint(people, point, attackMove);
            if (accepted) {
                trackGroup(player, colony, people);
            }
            return accepted;
        } catch (IllegalArgumentException | IllegalStateException rejected) {
            return false;
        }
    }

    /** A route reply requires the full squad or all of its ground members to be selected. */
    static Optional<UnitGroup> route(ServerPlayer player, UUID colonyId, List<UUID> residents) {
        if (residents.isEmpty() || residents.size() > CombatPackets.MAX_MEMBERS) {
            return Optional.empty();
        }
        return continuing(player, colonyId)
            .flatMap(
            colony -> {
                Set<UUID> members = new LinkedHashSet<>(residents);
                if (members.stream()
                    .anyMatch(
                    id ->
                        body(player, colony, id)
                            .filter(
                            person ->
                                CombatSelectionOwnership.of(colony)
                                    .selected(player, person))
                            .isEmpty())) {
                    return Optional.empty();
                }
                return UnitGroups.of(colony)
                    .ofResident(residents.getFirst())
                    .filter(group -> group.members().equals(members)
                        || group.groundMembers(player.serverLevel()).equals(members));
            });
    }

    /** Players are deliberately outside this command's PvP scope; only a loaded nonfriendly Mob is accepted. */
    public static boolean attack(ServerPlayer player, UUID colonyId, List<UUID> residents, UUID targetId) {
        try {
            Colony colony =
                authorized(player, colonyId).orElseThrow(() -> new IllegalArgumentException("unauthorized"));
            if (residents.isEmpty()
                || residents.size() > CombatPackets.MAX_MEMBERS
                || player.serverLevel().getEntity(targetId) == null) {
                return false;
            }
            Entity target = player.serverLevel().getEntity(targetId);
            List<Body> people = selectedGround(player, colony, residents);
            if (people.stream().anyMatch(body -> !Targets.explicitlyAttackable(target, body.mob(), player))) {
                return false;
            }
            UnitGroup group = UnitGroups.of(colony).attackSelection(people, target, player);
            CombatSelectionOwnership.of(colony).trackGroup(player, group);
            FocusMark.attack(player, colony, target, people.getFirst().mob());
            return true;
        } catch (IllegalArgumentException | IllegalStateException rejected) {
            return false;
        }
    }

    /** Stop retains selection and squad ownership. */
    public static boolean stop(ServerPlayer player, UUID colonyId, List<UUID> residents) {
        try {
            Colony colony =
                authorized(player, colonyId).orElseThrow(() -> new IllegalArgumentException("unauthorized"));
            if (residents.isEmpty() || residents.size() > CombatPackets.MAX_MEMBERS) {
                return false;
            }
            List<Body> people = selectedGround(player, colony, residents);
            UnitGroup group = UnitGroups.of(colony).stopSelection(people);
            CombatSelectionOwnership.of(colony).trackGroup(player, group);
            return true;
        } catch (IllegalArgumentException | IllegalStateException rejected) {
            return false;
        }
    }

    /** Follow the named entity, or the player giving the order when none is named. */
    public static boolean follow(ServerPlayer player, UUID colonyId, List<UUID> residents, Optional<UUID> target) {
        try {
            Colony colony =
                authorized(player, colonyId).orElseThrow(() -> new IllegalArgumentException("unauthorized"));
            if (residents.isEmpty() || residents.size() > CombatPackets.MAX_MEMBERS) {
                return false;
            }
            List<Body> people = selectedGround(player, colony, residents);
            Entity anchor = target.<Entity>map(id -> followed(player, colony, residents, id)).orElse(player);
            UnitGroups.of(colony).followSelection(people, anchor, player);
            trackGroup(player, colony, people);
            return true;
        } catch (IllegalArgumentException | IllegalStateException rejected) {
            return false;
        }
    }

    /** Another keeper, a resident of the colony or a vehicle it may use, near enough to be seen here. */
    private static Entity followed(ServerPlayer player, Colony colony, List<UUID> residents, UUID id) {
        Entity entity = player.serverLevel().getEntity(id);
        boolean friendly = entity instanceof ServerPlayer other
            ? !other.isSpectator() && Books.keeps(other, colony.id())
            : entity != null && (Vehicles.availableTo(player, colony.id(), entity)
                || Bodies.of(entity).flatMap(Body::colonyId).filter(colony.id()::equals).isPresent());
        if (!friendly || !entity.isAlive() || residents.contains(id)
            || !WorldSpaces.at(entity).sameRealm(WorldSpaces.at(player))) {
            throw new IllegalArgumentException("nobody to follow");
        }
        return entity;
    }

    private static void trackGroup(ServerPlayer player, Colony colony, List<Body> people) {
        UnitGroup group = UnitGroups.of(colony).ofResident(people.getFirst().id()).orElseThrow();
        CombatSelectionOwnership.of(colony).trackGroup(player, group);
    }

    static Set<UUID> roster(ServerPlayer player, Colony colony) {
        Set<UUID> result = new LinkedHashSet<>();
        for (var resident : colony.residents()) {
            body(player, colony, resident.id())
                .filter(body -> CombatSelectionOwnership.of(colony).canSelect(player, body))
                .ifPresent(body -> result.add(body.id()));
        }
        return Set.copyOf(result);
    }

    /** Validate the whole request, including riders, then issue on-foot orders only to ground members. */
    static List<Body> selectedGround(ServerPlayer player, Colony colony, List<UUID> residents) {
        var people = residents.stream().distinct().map(id -> selectedBody(player, colony, id))
            .filter(body -> !Vehicles.carried(body)).toList();
        if (people.isEmpty()) throw new IllegalArgumentException("no ground members selected");
        return people;
    }

    private static Body selectedBody(ServerPlayer player, Colony colony, UUID id) {
        return body(player, colony, id)
            .filter(body -> CombatSelectionOwnership.of(colony).selected(player, body))
            .orElseThrow(() -> new IllegalArgumentException("resident is not selected by this player"));
    }

    private static Optional<Body> body(ServerPlayer player, Colony colony, UUID id) {
        return Optional.ofNullable(player.serverLevel().getEntity(id))
            .flatMap(Bodies::of)
            .filter(
            body ->
                Commands.commandable(body)
                    && body.colonyId().filter(colony.id()::equals).isPresent()
                    && colony.claimOf(id).isPresent()
                    && WorldSpaces.at(body.mob()).sameRealm(WorldSpaces.at(player)));
    }

    private static void validPoint(ServerPlayer player, WorldPos point) {
        var level = player.serverLevel();
        if (!point.sameRealm(WorldSpaces.at(player)) || !point.in(level)) {
            throw new IllegalArgumentException("wrong realm");
        }
        BlockPos feet = point.block(level);
        if (!level.hasChunksAt(feet.offset(-1, -1, -1), feet.offset(1, 2, 1))
            || !Footing.withFeetAt(level, feet)
            || !level.getFluidState(feet).isEmpty()
            || !level.getFluidState(feet.above()).isEmpty()) {
            throw new IllegalArgumentException("unsafe destination");
        }
    }
}
