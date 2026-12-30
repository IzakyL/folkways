package io.github.izakyl.folkways.core.command.api;

import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.colony.charter.Charters;
import io.github.izakyl.folkways.core.combat.api.Vehicles;
import io.github.izakyl.folkways.core.command.combat.control.CombatSelectionOwnership;
import io.github.izakyl.folkways.core.command.combat.group.UnitGroup;
import io.github.izakyl.folkways.core.command.combat.group.UnitGroups;
import io.github.izakyl.folkways.core.resident.api.Bodies;
import io.github.izakyl.folkways.core.resident.api.Body;
import io.github.izakyl.folkways.core.world.api.Footing;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import io.github.izakyl.folkways.core.world.api.WorldSpaces;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

/**
 * Orders an add-on gives on the server thread, including in a colony with no players. Never use these calls to
 * accept player input: a player's orders require the player's own authority and selection.
 *
 * <p>Give distinct, loaded, commandable ground residents of this colony in one realm, free of player selections
 * and shortcuts. An invalid roster, route or target throws {@link IllegalArgumentException}. An order on part of
 * a squad forms a new squad with those members. Membership is saved; orders end on replacement or server restart.
 */
public final class SquadOrders {
    private SquadOrders() {
    }

    /** A handle to just this order. A later order, even one on exactly the same squad, is independent. */
    public static final class Order {
        private final UnitGroups groups;
        private final UUID squad;
        private final UnitGroup.Observation observation;

        private Order(UnitGroups groups, UnitGroup group) {
            this.groups = groups;
            squad = group.id();
            observation = group.observe();
        }

        public UUID squad() {
            return squad;
        }

        /** The order ID changes on every replacement. The squad ID survives a server restart. */
        public UUID id() {
            return observation.id();
        }

        /**
         * As on the squad card, route completion includes failed members. Check failedMembers and reason too.
         * An order can remain active after reaching its destination or finishing a fight. A closed order keeps
         * its final reason, even when a later order has already started.
         */
        public UnitGroup.Status status() {
            return observation.status();
        }

        private Optional<UnitGroup> current() {
            return groups.group(squad).filter(group -> group.observation().orElse(null) == observation);
        }

        /** Whether the squad still has this order, including when holding at its destination. */
        public boolean active() {
            return current().isPresent();
        }

        /** Release the order and leave the squad together. Safe to repeat after replacement or disbanding. */
        public void cancel() {
            current().ifPresent(UnitGroup::release);
        }
    }

    /** Recover a live add-on order. A replacement or a player order never matches. */
    public static Optional<Order> find(Colony colony, UUID squad, UUID order) {
        var groups = UnitGroups.of(colony);
        return groups.group(squad)
            .filter(group -> group.observation().filter(observation -> observation.id().equals(order)).isPresent())
            .map(group -> new Order(groups, group));
    }

    /** Saved membership includes unloaded members. A disbanded or unknown squad has no members. */
    public static Set<UUID> members(Colony colony, UUID squad) {
        return UnitGroups.of(colony).group(squad).map(UnitGroup::members).orElse(Set.of());
    }

    /**
     * Get the entire squad for a fresh order, for example after a restart. Empty if anyone is unloaded,
     * engaged, selected or otherwise unavailable. Check membership against the intended roster before reissuing.
     */
    public static Optional<List<Body>> idleRoster(Colony colony, UUID squad) {
        return UnitGroups.of(colony).group(squad).flatMap(UnitGroup::idleRoster)
            .filter(bodies -> availableRoster(colony, bodies));
    }

    /** Establish membership without giving an order. An exact existing squad keeps its order. */
    public static UUID form(Colony colony, List<Body> residents) {
        return available(colony, residents).form(residents).id();
    }

    /** Move to one point. With attackMove, members stop to engage on the way. */
    public static Order move(Colony colony, List<Body> residents, WorldPos destination, boolean attackMove) {
        return route(colony, residents, List.of(destination), -1, attackMove);
    }

    /** Visit two to sixteen distinct points, returning to cycleStart after the last. */
    public static Order patrol(Colony colony, List<Body> residents, List<WorldPos> points, int cycleStart,
            boolean attackMove) {
        if (cycleStart < 0) {
            throw new IllegalArgumentException("a patrol requires a cycle");
        }
        return route(colony, residents, points, cycleStart, attackMove);
    }

    private static Order route(Colony colony, List<Body> residents, List<WorldPos> points, int cycleStart,
            boolean attackMove) {
        UnitGroups groups = available(colony, residents);
        groups.commandSelectionPoints(residents, points, cycleStart, attackMove);
        return new Order(groups, groups.ofResident(residents.get(0).id()).orElseThrow());
    }

    /** Hold at the members' current positions. To let them go back to work use {@link Order#cancel} instead. */
    public static Order stop(Colony colony, List<Body> residents) {
        UnitGroups groups = available(colony, residents);
        if (residents.stream().noneMatch(body -> Footing.withFeetAt(body.mob().level(),
                WorldSpaces.at(body.mob()).block(body.mob().level())))) {
            throw new IllegalArgumentException("no squad member has a place to stand");
        }
        return new Order(groups, groups.stopSelection(residents));
    }

    /** Keep around a colony member, another resident or a vehicle owned by this colony. */
    public static Order follow(Colony colony, List<Body> residents, Entity target) {
        UnitGroups groups = available(colony, residents);
        ServerLevel level = requireTarget(residents, target);
        boolean friendly = target instanceof ServerPlayer player
            ? !player.isSpectator() && Charters.member(level.getServer(), colony, player.getUUID())
            : Bodies.of(target).flatMap(Body::colonyId).filter(colony.id()::equals).isPresent()
                || Vehicles.of(target).filter(provider -> !provider.locked(target))
                    .flatMap(provider -> provider.owner(target)).filter(colony.id()::equals).isPresent();
        if (!friendly || residents.stream().anyMatch(body -> body.id().equals(target.getUUID()))) {
            throw new IllegalArgumentException("the squad cannot follow this target");
        }
        return new Order(groups, groups.followSelection(residents, target, Optional.empty()));
    }

    /**
     * Attack an eligible mob, vehicle or resident of another colony. Players, tamed animals, residents of this
     * colony and residents without a colony are protected.
     */
    public static Order attack(Colony colony, List<Body> residents, Entity target) {
        UnitGroups groups = available(colony, residents);
        requireTarget(residents, target);
        return new Order(groups, groups.attackSelection(residents, target, Optional.empty()));
    }

    private static ServerLevel requireTarget(List<Body> residents, Entity target) {
        var first = residents.get(0).mob();
        if (!(first.level() instanceof ServerLevel level) || !target.isAlive()
                || level.getEntity(target.getUUID()) != target
                || !WorldSpaces.at(first).sameRealm(WorldSpaces.at(target))) {
            throw new IllegalArgumentException("expected a live target in the squad's realm");
        }
        return level;
    }

    private static UnitGroups available(Colony colony, List<Body> residents) {
        if (!availableRoster(colony, residents)) {
            throw new IllegalArgumentException("unavailable squad member");
        }
        return UnitGroups.of(colony);
    }

    private static boolean availableRoster(Colony colony, List<Body> residents) {
        if (residents.isEmpty()) return false;
        var ownership = CombatSelectionOwnership.of(colony);
        var seen = new HashSet<UUID>();
        var first = residents.get(0).mob();
        for (Body body : residents) {
            if (!seen.add(body.id()) || ownership.reserved(body.id()) || Vehicles.carried(body)
                    || body.mob().level() != first.level()
                    || !WorldSpaces.at(first).sameRealm(WorldSpaces.at(body.mob()))) {
                return false;
            }
        }
        return true;
    }
}
