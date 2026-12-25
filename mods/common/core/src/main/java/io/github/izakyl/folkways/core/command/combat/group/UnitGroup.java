package io.github.izakyl.folkways.core.command.combat.group;

import io.github.izakyl.folkways.core.combat.api.FormationTerrain;
import io.github.izakyl.folkways.core.combat.api.Vehicles;
import io.github.izakyl.folkways.core.combat.api.WeaponRules;
import io.github.izakyl.folkways.core.resident.api.Body;
import io.github.izakyl.folkways.core.command.combat.command.ResidentCommands;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import javax.annotation.Nullable;
import net.minecraft.world.level.Level;

public final class UnitGroup {
    public enum Phase {
        IDLE,
        LINE,
        HOLDING,
        ENGAGING,
        WAITING,
        EVADING
    }

    public enum CommandKind {
        NONE,
        DEPLOYMENT,
        DIRECT,
        ATTACK_MOVE,
        ATTACK,
        STOP,
        FOLLOW
    }

    public enum EndReason {
        NONE,
        TARGET_DEFEATED,
        TARGET_LOST,
        OUT_OF_RANGE,
        TIMED_OUT,
        AUTHORITY_LOST,
        REPLACED,
        CANCELLED,
        FAILED,
        PARTIAL_FAILURE,
        NO_SURVIVORS,
        NO_SAFE_ANCHOR,
        STOPPED,
        ROUTE_NO_PATH,
        ROUTE_MEMBER_BLOCKED,
        ROUTE_TIMED_OUT,
        PACKS_FULL
    }

    private final UnitGroups owner;
    private final UUID id;
    final Set<UUID> members = new LinkedHashSet<>();
    UUID aboard;
    final Map<UUID, UUID> pods = new LinkedHashMap<>();
    Deployment.Formation formation = new Deployment.Formation(2);
    private GroupCommand command;

    UnitGroup(UnitGroups owner, UUID id) {
        this.owner = owner;
        this.id = id;
        command = new GroupCommand(this, owner);
    }

    public UUID id() {
        return id;
    }

    public Map<String, WeaponRules.Rule> weaponRules() {
        var rules = new LinkedHashMap<String, WeaponRules.Rule>();
        members.forEach(member -> owner.weaponRules(member).forEach((weapon, rule) ->
            rules.merge(weapon, rule, (left, right) -> {
                var mode = left.mode().ordinal() >= right.mode().ordinal() ? left.mode() : right.mode();
                double range = left.range() == 0 ? right.range()
                    : right.range() == 0 ? left.range() : Math.min(left.range(), right.range());
                return new WeaponRules.Rule(mode, range, left.indirect() && right.indirect());
            })));
        return Map.copyOf(rules);
    }

    public void weaponRule(String weapon, WeaponRules.Rule rule) {
        owner.requireGroup(this);
        if (weapon.isBlank() || weapon.length() > 256 || weaponRules().size() >= 256 && !weaponRules().containsKey(weapon)) {
            throw new IllegalArgumentException("invalid weapon rule category");
        }
        members.forEach(member -> owner.weaponRule(member, weapon, rule));
        owner.save();
    }

    public Set<UUID> members() {
        return Set.copyOf(members);
    }

    /** Ground orders keep the original squad while other members ride in pods. */
    public Set<UUID> groundMembers() {
        if (aboard != null) return Set.of();
        var ground = new LinkedHashSet<>(members);
        ground.removeIf(id -> pods.containsKey(id) || owner.loaded(id).filter(Vehicles::carried).isPresent());
        return ground;
    }

    /** The ground members an order given in this level reaches. The others stay in the squad and hold where they are. */
    public Set<UUID> groundMembers(Level level) {
        var ground = new LinkedHashSet<>(groundMembers());
        ground.removeIf(id -> owner.elsewhere(id, level));
        return ground;
    }

    public Optional<UUID> aboard() {
        return aboard != null ? Optional.of(aboard) : pods.values().stream().findFirst();
    }

    public Set<UUID> vehicles() {
        return aboard != null ? Set.of(aboard) : Set.copyOf(pods.values());
    }

    public Deployment.Formation formation() {
        return formation;
    }

    void embark(UUID vehicle) {
        release();
        aboard = vehicle;
    }

    public void add(Body body) {
        owner.add(this, body);
    }

    public void remove(UUID member) {
        owner.remove(this, member);
    }

    /** Install only after validation. Rejected orders leave the old execution intact. */
    private void replace(Consumer<GroupCommand> start) {
        owner.requireGroup(this);
        GroupCommand previous = command;
        command = new GroupCommand(this, owner);
        try {
            start.accept(command);
        } catch (RuntimeException rejected) {
            command = previous;
            throw rejected;
        }
        previous.close();
    }

    void endCommand(EndReason reason) {
        GroupCommand ended = command;
        ended.close();
        command = new GroupCommand(this, owner);
        command.endReason = reason;
        command.failedMembers.addAll(ended.failedMembers());
    }

    public void release() {
        owner.requireGroup(this);
        if (command.commandId().isPresent()) {
            endCommand(EndReason.CANCELLED);
        }
    }

    void startLoot(AreaLoot task, List<Body> bodies) {
        replace(next -> next.startLoot(task, bodies));
    }

    void suspend(UUID member) {
        command.suspend(member);
    }

    void arrived(Body body, @Nullable WorldPos landing) {
        command.arrived(body, landing);
    }

    public Phase phase() {
        return command.phase();
    }

    public List<Deployment> patrolRoute() {
        return command.patrolRoute();
    }

    public int patrolStop() {
        return command.patrolStop();
    }

    public List<WorldPos> pointRoute() {
        return command.pointRoute();
    }

    public boolean routeComplete() {
        return command.routeComplete();
    }

    public Optional<UUID> pointCommandId() {
        return command.pointCommandId();
    }

    public Optional<UUID> commandId() {
        return command.commandId();
    }

    public CommandKind commandKind() {
        return command.commandKind();
    }

    public EndReason endReason() {
        return command.endReason();
    }

    public Set<UUID> failedMembers() {
        return command.failedMembers();
    }

    public int waitingMembers() {
        return command.waitingMembers();
    }

    public boolean attackMove() {
        return command.attackMove();
    }

    public int cycleStart() {
        return command.cycleStart();
    }

    public boolean pointQueueOpen() {
        return command.pointQueueOpen();
    }

    public Optional<WorldPos> captain() {
        return command.captain();
    }

    public Set<UUID> missing() {
        return command.missing();
    }

    public Map<UUID, WorldPos> destinations() {
        return command.destinations();
    }

    public void move(Deployment intent) {
        replace(next -> next.move(intent));
        remember(intent.formation());
    }

    public void hold(Deployment intent) {
        replace(next -> next.hold(intent));
        remember(intent.formation());
    }

    public void guard(Deployment intent) {
        replace(next -> next.guard(intent));
        remember(intent.formation());
    }

    public void patrol(List<Deployment> route) {
        replace(next -> next.patrol(route));
        remember(route.get(0).formation());
    }

    void startAttack(List<Body> bodies, List<ResidentCommands.Order> attacks) {
        replace(next -> next.startAttack(bodies, attacks));
    }

    void stop(List<Body> bodies) {
        replace(next -> next.stop(bodies));
    }

    void startPoints(PointRoute route) {
        replace(next -> next.startPoints(route));
    }

    void startFollow(SquadAnchor anchor, List<Body> bodies) {
        replace(next -> next.startFollow(anchor, bodies));
    }

    /** The entity the squad is following, if that is its order. */
    public Optional<UUID> following() {
        return command.anchor().map(SquadAnchor::target);
    }

    boolean escorts(UUID player) {
        return command.anchor().filter(anchor -> anchor.target().equals(player) && anchor.commander().equals(player))
            .isPresent();
    }

    boolean hasPointQueue() {
        return command.hasPointQueue();
    }

    void appendPoint(List<Body> bodies, WorldPos point) {
        command.appendPoint(bodies, point);
    }

    void removeMember(UUID member) {
        members.remove(member);
        pods.remove(member);
        command.removeMember(member);
    }

    void tick() {
        command.tick();
    }

    void validateSelection(List<Body> bodies, List<Deployment> route) {
        command.validateSelection(bodies, route);
    }

    private void remember(Deployment.Formation next) {
        if (!formation.equals(next)) {
            formation = next;
            owner.save();
        }
    }
}
