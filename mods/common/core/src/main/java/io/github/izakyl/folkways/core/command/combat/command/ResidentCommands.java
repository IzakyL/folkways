package io.github.izakyl.folkways.core.command.combat.command;

import io.github.izakyl.folkways.core.base.PlatformIds;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.combat.api.Combatant;
import io.github.izakyl.folkways.core.combat.api.Commands;
import io.github.izakyl.folkways.core.combat.api.DefenseControl;
import io.github.izakyl.folkways.core.combat.api.Supplies;
import io.github.izakyl.folkways.core.combat.api.Targets;
import io.github.izakyl.folkways.core.combat.api.Vehicles;
import io.github.izakyl.folkways.core.equipment.api.EquipmentProfiles;
import io.github.izakyl.folkways.core.resident.api.Bodies;
import io.github.izakyl.folkways.core.resident.api.Body;
import io.github.izakyl.folkways.core.resident.api.RefusalKind;
import io.github.izakyl.folkways.core.command.combat.net.SelectionOrders;
import io.github.izakyl.folkways.core.work.api.Ending;
import io.github.izakyl.folkways.core.work.api.Node;
import io.github.izakyl.folkways.core.world.api.Stances;
import io.github.izakyl.folkways.core.work.api.Disposition;
import io.github.izakyl.folkways.core.work.api.Urge;
import io.github.izakyl.folkways.core.work.api.Worker;
import io.github.izakyl.folkways.core.work.support.WorkStances;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import io.github.izakyl.folkways.core.world.api.WorldSpaces;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** Server-side orders executed exclusively by Core's existing labour runner. */
public final class ResidentCommands {

    public enum Mode {
        MOVE,
        HOLD,
        RETREAT,
        GUARD,
        ATTACK
    }

    public enum Status {
        MOVING,
        HOLDING,
        ARRIVED,
        RELEASED,
        FAILED
    }

    public enum AttackEnd {
        NONE,
        TARGET_DEFEATED,
        TARGET_LOST,
        OUT_OF_RANGE,
        TIMED_OUT,
        AUTHORITY_LOST,
        REPLACED,
        CANCELLED,
        FAILED
    }

    public record Target(Body body, WorldPos destination, Mode mode, Optional<Vec3> facing) {
    }

    /** A handle can release only its own order, including after a replacement was issued. */
    public final class Order implements AutoCloseable, DefenseControl.Order {
        private final UUID id = UUID.randomUUID();
        private final UUID resident;
        private final ResourceKey<Level> dimension;
        // The entity last seen for the resident. A reload replaces it without ending the order.
        private Body body;
        private final WorldPos destination;
        private final Mode mode;
        private final Optional<Vec3> facing;
        private UUID target;
        private Optional<UUID> commander = Optional.empty();
        private UUID step = UUID.randomUUID();
        private WorldPos approached;
        private long retargetAt;
        private double attackRange = 4.5;
        private long movingSince = server.overworld().getGameTime();
        private long engagedUntil = Long.MIN_VALUE;
        private boolean yielded;
        private boolean deliberateGuard;
        private boolean dangerRetreat;
        private boolean hurried;
        private volatile AttackEnd attackEnd = AttackEnd.NONE;
        private volatile Status status = Status.MOVING;
        private volatile RefusalKind failure;

        private Order(Body body, WorldPos destination, Mode mode, Optional<Vec3> facing) {
            this.body = body;
            resident = body.id();
            dimension = body.mob().level().dimension();
            this.destination = destination;
            this.mode = mode;
            this.facing = facing;
        }

        public UUID id() {
            return id;
        }

        public UUID resident() {
            return resident;
        }

        public WorldPos destination() {
            return destination;
        }

        public Optional<UUID> targetId() {
            return Optional.ofNullable(target);
        }

        public Mode mode() {
            return mode;
        }

        public boolean guarding() {
            return mode == Mode.GUARD;
        }

        @Override
        public boolean squadOrder() {
            return !guarding() || deliberateGuard;
        }

        @Override
        public boolean mayResupply() {
            return (mode == Mode.HOLD || guarding()) && !engaged() && !yieldingToDanger()
                && !Combatant.get().engaged(body) && !Combatant.get().fleeing(body);
        }

        UUID step() {
            return step;
        }

        // A replacement has its own urge identity: it safely interrupts even a trip already in
        // progress.
        ResourceLocation intent() {
            return PlatformIds.of("folkways_core", "command/" + (mode == Mode.ATTACK ? step : id));
        }

        public boolean carriedOutBy(ResourceLocation urge) {
            return intent().equals(urge);
        }

        public Status status() {
            return status;
        }

        public AttackEnd attackEnd() {
            return attackEnd;
        }

        /** Formation commands can lend the same runner to wounded fear and bounded retaliation. */
        public Order allowDangerRetreat() {
            requireServerThread();
            if (active.get(resident()) != this) {
                throw new IllegalStateException("only a current order can yield to danger");
            }
            dangerRetreat = true;
            return this;
        }

        public boolean defensiveOnly() {
            return dangerRetreat && mode == Mode.HOLD;
        }

        public boolean yieldingToDanger() {
            if (active.get(resident()) != this) {
                return false;
            }
            return (dangerRetreat || mode == Mode.GUARD && deliberateGuard) && woundedDanger(this)
                || defensiveOnly()
                && (engaged()
                || retaliating(this)
                || Combatant.get().engaged(body));
        }

        /** A short, renewed combat lease; never survives a cancelled or replaced order. */
        public boolean engaged() {
            return (mode == Mode.GUARD || defensiveOnly())
                && active.get(resident()) == this
                && server.overworld().getGameTime() < engagedUntil;
        }

        /** Patrol renews this only while offering a valid enemy inside the guard's leash. */
        public void engaging() {
            requireServerThread();
            if ((mode == Mode.GUARD || defensiveOnly()) && active.get(resident()) == this) {
                engagedUntil = server.overworld().getGameTime() + 20;
            }
        }

        /** Player-authored patrol stops keep control between battles; legacy guards keep their ordinary priority. */
        public Order deliberateGuard() {
            requireServerThread();
            if (mode != Mode.GUARD || active.get(resident()) != this) {
                throw new IllegalStateException("only an active guard can be made deliberate");
            }
            deliberateGuard = true;
            return this;
        }

        /** Travel at a run, to catch up with a squad that has moved on. */
        public Order hurry() {
            requireServerThread();
            hurried = true;
            return this;
        }

        boolean hurried() {
            return hurried || mode == Mode.RETREAT;
        }

        public Optional<RefusalKind> failure() {
            return Optional.ofNullable(failure);
        }

        public void close() {
            release(this);
        }
    }

    private static final int ATTACK_TICKS = 600;

    private final Colony colony;
    private final MinecraftServer server;
    private final Map<UUID, Order> active = new HashMap<>();

    ResidentCommands(Colony colony, MinecraftServer server) {
        this.colony = colony;
        this.server = server;
    }

    public static ResidentCommands of(Colony colony) {
        return colony.service(CommandContent.ID, ResidentCommands.class).orElseThrow();
    }

    public Order move(Body body, WorldPos destination) {
        return issue(body, destination, Mode.MOVE, Optional.empty());
    }

    public Order hold(Body body, WorldPos destination) {
        return issue(body, destination, Mode.HOLD, Optional.empty());
    }

    public Order hold(Body body, WorldPos destination, Vec3 facing) {
        if (!Double.isFinite(facing.lengthSqr()) || facing.horizontalDistanceSqr() < .01) {
            throw new IllegalArgumentException("hold facing must have a finite horizontal direction");
        }
        return issue(body, destination, Mode.HOLD, Optional.of(facing.normalize()));
    }

    public Order retreat(Body body, WorldPos destination) {
        return issue(body, destination, Mode.RETREAT, Optional.empty());
    }

    /** One explicit mob target, bound to this commander's continuing book authority and each actual body. */
    public List<Order> attack(List<Body> bodies, Entity target, ServerPlayer commander) {
        return attack(bodies, target, Optional.of(commander));
    }

    /** An add-on's order has no player whose authority to check, but the same limits on the target apply. */
    public List<Order> attack(List<Body> bodies, Entity target, Optional<ServerPlayer> commander) {
        requireServerThread();
        if (bodies.isEmpty()
            || commander.isPresent() && SelectionOrders.authorized(commander.get(), colony.id()).isEmpty()) {
            throw new IllegalArgumentException("unauthorized attack");
        }
        var seen = new HashSet<UUID>();
        List<Order> next =
            bodies.stream()
            .map(
            body -> {
                validate(body, WorldSpaces.at(target));
                if (!seen.add(body.id()) || !attackable(target, body, commander)) {
                    throw new IllegalArgumentException("friendly or unavailable target");
                }
                Order order =
                    new Order(body, WorldSpaces.at(target), Mode.ATTACK, Optional.empty());
                order.target = target.getUUID();
                order.commander = commander.map(Entity::getUUID);
                order.approached = order.destination;
                return order;
            })
            .toList();
        for (Order order : next) {
            colony.controllerOrder(order.body);
            Combatant.get().disengage(order.body);
            Order previous = active.put(order.resident(), order);
            if (previous != null) {
                replaced(previous);
            }
        }
        return next;
    }

    /** Yield to combat and fear, then return to this same slot through the existing labour runner. */
    public Order guard(Body body, WorldPos destination, Vec3 facing) {
        if (!Double.isFinite(facing.lengthSqr()) || facing.horizontalDistanceSqr() < .01) {
            throw new IllegalArgumentException("guard facing must have a finite horizontal direction");
        }
        return issue(body, destination, Mode.GUARD, Optional.of(facing.normalize()));
    }

    public Optional<Order> current(UUID resident) {
        requireServerThread();
        return Optional.ofNullable(active.get(resident));
    }

    /** Validates a proposed order without interrupting anything; groups validate every member first. */
    public void validate(Body body, WorldPos destination) {
        requireServerThread();
        Objects.requireNonNull(destination);
        if (!valid(body) || !Commands.commandable(body)) {
            throw new IllegalArgumentException("orders require a loaded commandable resident held by this colony");
        }
        ServerLevel level = (ServerLevel) body.mob().level();
        WorldPos from = WorldSpaces.at(body.mob());
        if (!destination.sameRealm(from)
            || !destination.in(level)
            || !level.hasChunkAt(destination.block(level))
            || destination.cell().distSqr(from.cell()) > 128 * 128) {
            throw new IllegalArgumentException(
                "order destination must be loaded, in the same realm and within 128 blocks");
        }
    }

    private Order issue(Body body, WorldPos destination, Mode mode, Optional<Vec3> facing) {
        return replace(List.of(new Target(body, destination, mode, facing))).get(0);
    }

    /** Prepare every replacement before changing any runner-owned handle. */
    public List<Order> replace(List<Target> targets) {
        requireServerThread();
        var seen = new HashSet<UUID>();
        List<Order> next =
            targets.stream()
            .map(
            target -> {
                validate(target.body(), target.destination());
                Objects.requireNonNull(target.mode());
                if (target.mode() == Mode.ATTACK) {
                    throw new IllegalArgumentException("attack requires a live target");
                }
                if (!seen.add(target.body().id())
                    || target.facing()
                    .filter(
                    front ->
                        !Double.isFinite(front.lengthSqr())
                            || front.horizontalDistanceSqr() < .01)
                    .isPresent()) {
                    throw new IllegalArgumentException("invalid batch command");
                }
                return new Order(
                    target.body(),
                    target.destination(),
                    target.mode(),
                    target.facing().map(Vec3::normalize));
            })
            .toList();
        for (Order order : next) {
            colony.controllerOrder(order.body);
            Combatant.get().disengage(order.body);
            Order previous = active.put(order.resident(), order);
            if (previous != null) {
                replaced(previous);
            }
        }
        return next;
    }

    public void release(Order order) {
        requireServerThread();
        if (active.remove(order.resident(), order)) {
            if (order.mode == Mode.ATTACK && order.attackEnd == AttackEnd.NONE) {
                AttackEnd why = attackInvalidation(order);
                order.attackEnd = why == AttackEnd.NONE ? AttackEnd.CANCELLED : why;
            }
            Combatant.get().stand(order.body);
            order.status = Status.RELEASED;
        }
    }

    public void release(UUID resident) {
        requireServerThread();
        Order order = active.get(resident);
        if (order != null) {
            release(order);
        }
    }

    private void replaced(Order previous) {
        if (previous.mode == Mode.ATTACK) {
            previous.attackEnd = AttackEnd.REPLACED;
        }
        previous.status = Status.RELEASED;
    }

    void targetLeft(UUID target) {
        targetLeft(target, false);
    }

    void targetLeft(UUID target, boolean defeated) {
        requireServerThread();
        for (Order order : List.copyOf(active.values())) {
            if (target.equals(order.target)) {
                order.attackEnd = defeated ? AttackEnd.TARGET_DEFEATED : AttackEnd.TARGET_LOST;
                release(order);
            }
        }
    }

    List<Urge> urges(Worker who) {
        Order order = active.get(who.resident().id());
        if (order == null || !active(order) || Vehicles.carried(order.body)) {
            return List.of();
        }
        // The planner borrows an ordinary guard's runner for its supply route.
        if (order.guarding() && (Supplies.of(colony).underway(order.resident()) || supplying(who))) {
            return List.of();
        }
        if (order.mode == Mode.ATTACK) {
            order.attackRange = Combatant.get().range(who);
        }
        double weight = order.mode == Mode.GUARD ? Urge.DIRE - .5 : Urge.DIRE + (order.mode == Mode.RETREAT ? 2 : 1);
        if (order.yieldingToDanger()) {
            weight = Math.min(weight, Urge.DIRE - .5);
        }
        return List.of(
            new Urge(
            order.intent(),
            weight,
            true,
            () ->
                order.mode == Mode.ATTACK
                    ? new AttackNode(this, order, who)
                    : new CommandNode(this, order),
            priority(order)).withPreemption(Disposition.END));
    }

    private boolean supplying(Worker who) {
        return colony.service(EquipmentProfiles.ID, EquipmentProfiles.class).filter(profiles ->
            profiles.supplying(who.resident().id(), who.route().stream().map(Node::id).toList())).isPresent();
    }

    Urge.Priority priority(Order order) {
        if (order.yieldingToDanger()) {
            return Urge.Priority.ORDINARY;
        }
        if (order.mode != Mode.GUARD) {
            return Urge.Priority.CONTROL;
        }
        if (!order.deliberateGuard
            || order.engaged()
            // A native attack may outlive the short detection lease. Let its actual drawn weapon
            // finish;
            // repeatedly cancelling a long draw at the lease boundary would prevent every shot.
            || Combatant.get().engaged(order.body)) {
            return Urge.Priority.ORDINARY;
        }
        if (woundedDanger(order)) {
            return Urge.Priority.ORDINARY;
        }
        return Urge.Priority.CONTROL;
    }

    private boolean woundedDanger(Order order) {
        var body = order.body.mob();
        if (Combatant.get().fleeing(order.body)) {
            return true;
        }
        if (body.getHealth() > body.getMaxHealth() * .35F) {
            return false;
        }
        var attacker = body.getLastHurtByMob();
        // LivingEntity expires this source after forty game ticks; old fire cannot hold a squad
        // forever.
        var hurt = body.getLastDamageSource();
        return attacker instanceof Mob foe
            && foe.getTarget() == body
            && Combatant.get().hostile(foe, body)
            && body.distanceToSqr(foe) <= 16 * 16
            || hurt != null && (CommandContent.causesPanic(hurt) || hurt.is(DamageTypeTags.IS_FIRE));
    }

    private boolean retaliating(Order order) {
        var body = order.body.mob();
        return body.getLastHurtByMob() instanceof Mob foe
            && body.tickCount - body.getLastHurtByMobTimestamp() <= 100
            && Combatant.get().hostile(foe, body)
            && body.distanceToSqr(foe) <= 12 * 12
            && body.hasLineOfSight(foe)
            && WorldSpaces.world(body.level(), order.destination)
            .filter(at -> at.distanceToSqr(foe.position()) <= 12 * 12)
            .isPresent();
    }

    boolean active(Order order) {
        boolean activeNow =
            active.get(order.resident()) == order
            && valid(order)
            && (order.mode != Mode.ATTACK || attackTarget(order).isPresent());
        if (activeNow
            && order.status == Status.HOLDING
            && !WorkStances.standingIn(order.body.mob(), Stances.at(order.destination))) {
            order.status = Status.MOVING;
            order.movingSince = server.overworld().getGameTime();
        }
        return activeNow;
    }

    boolean arrived(Order order) {
        if (!active(order)) {
            return false;
        }
        if (order.mode == Mode.MOVE) {
            order.status = Status.ARRIVED;
            active.remove(order.resident(), order);
            return false;
        }
        order.status = Status.HOLDING;
        order.facing.ifPresent(
            front ->
                order.body
                    .mob()
                    .getLookControl()
                    .setLookAt(
                    order.body.mob().getX() + front.x * 10,
                    order.body.mob().getEyeY(),
                    order.body.mob().getZ() + front.z * 10));
        return true;
    }

    void ended(Order order, Ending how) {
        if (how instanceof Ending.Failed failed && present(order).isPresent()
            && active.remove(order.resident(), order)) {
            order.failure = failed.why();
            if (order.mode == Mode.ATTACK) {
                AttackEnd why = attackInvalidation(order);
                order.attackEnd = why == AttackEnd.NONE ? AttackEnd.FAILED : why;
            }
            order.status = Status.FAILED;
        } else if (active.get(order.resident()) == order && order.mode == Mode.ATTACK) {
            if (how instanceof Ending.Done) {
                order.step = UUID.randomUUID();
            }
        } else if (active.get(order.resident()) == order && order.mode == Mode.GUARD) {
            // Only a command that actually owned the runner can yield it. A never-started order
            // still has its original bounded timeout instead of waiting forever for execution.
            if (order.status == Status.HOLDING) {
                order.status = Status.MOVING;
                order.movingSince = server.overworld().getGameTime();
            }
            order.yielded = true;
        }
    }

    void taking(Order order) {
        active(order);
        order.yielded = false;
    }

    void tick(MinecraftServer ignored) {
        for (Order order : List.copyOf(active.values())) {
            if (present(order).isEmpty() && colony.claimOf(order.resident()).isPresent()) {
                // Unloaded, or between two entities. An attack still runs out; other orders wait.
                if (order.mode != Mode.ATTACK) {
                    order.movingSince++;
                } else if (server.overworld().getGameTime() - order.movingSince >= ATTACK_TICKS) {
                    order.attackEnd = AttackEnd.TIMED_OUT;
                    release(order);
                }
                continue;
            }
            if (Vehicles.carried(order.body) && valid(order)) {
                // Flight and time waiting for launch do not count against a ground order.
                order.movingSince++;
                continue;
            }
            if (!valid(order) || order.mode == Mode.ATTACK && attackTarget(order).isEmpty()) {
                release(order);
            } else if (order.mode == Mode.ATTACK) {
                // A moving target replaces only this runner's short approach step, never starts
                // another navigator.
                Entity target = attackTarget(order).orElseThrow();
                long now = server.overworld().getGameTime();
                WorldPos at = WorldSpaces.at(target);
                if (now >= order.retargetAt
                    && !at.equals(order.approached)
                    && (order.body.mob().distanceTo(target) > order.attackRange
                    || !order.body.mob().hasLineOfSight(target))) {
                    order.step = UUID.randomUUID();
                    order.approached = at;
                    order.retargetAt = now + 10;
                }
            } else if ((order.mode == Mode.GUARD || order.defensiveOnly())
                && (order.engaged() || order.yielded || order.yieldingToDanger() || colony.isSuspended(order.id()))
                && order.status == Status.MOVING) {
                // Combat and fear borrow this same runner. Only time owned by the command is travel
                // time.
                order.movingSince++;
            } else if (order.status == Status.MOVING && server.overworld().getGameTime() - order.movingSince >= 1200) {
                active.remove(order.resident(), order);
                order.status = Status.FAILED;
            }
            if (active.get(order.resident()) == order) {
                active(order);
            }
        }
    }

    void clear() {
        active.values()
            .forEach(
            order -> {
                if (order.mode == Mode.ATTACK) {
                    order.attackEnd = AttackEnd.CANCELLED;
                }
                order.status = Status.RELEASED;
            });
        active.clear();
    }

    /** The entity that is the resident now, looked up again once the one last seen is gone. */
    private Optional<Body> present(Order order) {
        if (!order.body.mob().isRemoved()) {
            return Optional.of(order.body);
        }
        for (ServerLevel level : server.getAllLevels()) {
            Entity entity = level.getEntity(order.resident);
            Optional<Body> found = entity == null || entity.isRemoved() ? Optional.empty() : Bodies.of(entity);
            if (found.isPresent()) {
                order.body = found.get();
                order.step = UUID.randomUUID();
                return found;
            }
        }
        return Optional.empty();
    }

    /** Whether the resident is here to carry the order out. Another dimension is out of its reach for good. */
    private boolean valid(Order order) {
        return present(order).filter(body -> body.mob().level().dimension() == order.dimension && valid(body)).isPresent();
    }

    /** An entity leaving its level ends the order only by death: the resident may be back as another entity. */
    void left(Body body) {
        requireServerThread();
        Order order = active.get(body.id());
        if (order == null || order.body.mob() != body.mob()) {
            return;
        }
        if (CommandContent.defeated(body.mob())) {
            release(order);
        } else if (order.status == Status.HOLDING) {
            order.status = Status.MOVING;
            order.movingSince = server.overworld().getGameTime();
        }
    }

    private boolean valid(Body body) {
        return body.mob().level() instanceof ServerLevel level
            && level.getServer() == server
            && body.mob().isAlive()
            && !body.mob().isRemoved()
            && Combatant.get().freeToCommand(body.mob())
            && body.colonyId().filter(colony.id()::equals).isPresent()
            && colony.claimOf(body.id()).isPresent();
    }

    Optional<Entity> attackTarget(Order order) {
        if (order.mode != Mode.ATTACK
            || active.get(order.resident()) != order
            || attackInvalidation(order) != AttackEnd.NONE) {
            return Optional.empty();
        }
        return Optional.ofNullable(((ServerLevel) order.body.mob().level()).getEntity(order.target));
    }

    private boolean attackable(Entity target, Body body, Optional<ServerPlayer> commander) {
        if (commander.isPresent()) {
            return Targets.explicitlyAttackable(target, body.mob(), commander.get());
        }
        // Without a player to judge ownership by, keep all tamed animals safe, including passengers.
        return !(target instanceof ServerPlayer) && Targets.explicitlyAttackable(target, body.mob(), body.mob())
            && !pet(target) && target.getPassengers().stream().noneMatch(this::pet);
    }

    private boolean pet(Entity target) {
        return target instanceof TamableAnimal animal && animal.isTame()
            || Combatant.get().colonyPet(target, colony.id());
    }

    private AttackEnd attackInvalidation(Order order) {
        if (!valid(order)) {
            return AttackEnd.CANCELLED;
        }
        if (server.overworld().getGameTime() - order.movingSince >= ATTACK_TICKS) {
            return AttackEnd.TIMED_OUT;
        }
        Optional<ServerPlayer> commander = order.commander.map(server.getPlayerList()::getPlayer)
            .filter(player -> SelectionOrders.continuing(player, colony.id()).isPresent()
                && player.level() == order.body.mob().level()
                && WorldSpaces.at(player).sameRealm(order.destination));
        if (order.commander.isPresent() && commander.isEmpty()) {
            return AttackEnd.AUTHORITY_LOST;
        }
        ServerLevel level = (ServerLevel) order.body.mob().level();
        Entity target = level.getEntity(order.target);
        if (target == null) {
            return AttackEnd.TARGET_LOST;
        }
        if (!target.isAlive()) {
            return CommandContent.defeated(target) ? AttackEnd.TARGET_DEFEATED : AttackEnd.TARGET_LOST;
        }
        if (!attackable(target, order.body, commander)
            || !level.hasChunkAt(target.blockPosition())) {
            return AttackEnd.TARGET_LOST;
        }
        if (!WorldSpaces.at(target).sameRealm(order.destination)
            || WorldSpaces.at(target).cell().distSqr(order.destination.cell()) > 64 * 64
            || order.body.mob().distanceToSqr(target) > 128 * 128) {
            return AttackEnd.OUT_OF_RANGE;
        }
        return AttackEnd.NONE;
    }

    boolean permitsAttack(Order order, UUID step, Worker worker, Entity target) {
        return order.step.equals(step)
            && worker.body() == order.body.mob()
            && worker.resident().id().equals(order.resident())
            && attackTarget(order).filter(found -> found == target).isPresent();
    }

    private void requireServerThread() {
        if (!server.isSameThread()) {
            throw new IllegalStateException("resident orders belong to the server thread");
        }
    }
}
