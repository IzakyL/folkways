package io.github.izakyl.folkways.vanilla.warfare;

import com.atsuishio.superbwarfare.data.vehicle.subdata.EngineInfo;
import com.atsuishio.superbwarfare.entity.vehicle.base.VehicleEntity;
import io.github.izakyl.folkways.core.base.PlatformIds;
import io.github.izakyl.folkways.core.colony.api.Colonies;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.combat.api.Commands;
import io.github.izakyl.folkways.core.combat.api.VehicleProfile;
import io.github.izakyl.folkways.core.combat.api.VehicleProfiles;
import io.github.izakyl.folkways.core.combat.api.Vehicles;
import io.github.izakyl.folkways.core.combat.api.WeaponRules;
import io.github.izakyl.folkways.core.command.api.CrewSelection;
import io.github.izakyl.folkways.core.equipment.api.EquipmentProfiles;
import io.github.izakyl.folkways.core.extension.api.Declaring;
import io.github.izakyl.folkways.core.facility.api.Appointment;
import io.github.izakyl.folkways.core.facility.api.Post;
import io.github.izakyl.folkways.core.facility.api.Posts;
import io.github.izakyl.folkways.core.resident.api.Bodies;
import io.github.izakyl.folkways.core.resident.api.Body;
import io.github.izakyl.folkways.core.shell.warfare.VehicleBoarding;
import io.github.izakyl.folkways.core.shell.warfare.VehicleController;
import io.github.izakyl.folkways.core.shell.warfare.VehicleSeats;
import io.github.izakyl.folkways.core.shell.warfare.VehicleTraffic;
import io.github.izakyl.folkways.core.shell.warfare.WarfareVehicles;
import io.github.izakyl.folkways.core.vocation.api.VocationSpec;
import io.github.izakyl.folkways.core.vocation.api.Vocations;
import io.github.izakyl.folkways.core.work.api.Urge;
import io.github.izakyl.folkways.core.work.api.Worker;
import io.github.izakyl.folkways.core.world.api.PersistentTags;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;

public final class WarfareCrew extends WarfareVehicles {
    static final ResourceLocation ID = PlatformIds.of("folkways_vanilla", "vehicle_control");
    static final ResourceLocation CREW = PlatformIds.of("folkways_vanilla", "vehicle_crew");

    private final Map<VehicleController, VehicleTactics> tactics = new HashMap<>();

    private VehicleTactics tactics(VehicleEntity vehicle) {
        VehicleController pilot = VehicleController.of(vehicle);
        return tactics.computeIfAbsent(pilot, key -> new VehicleTactics(vehicle, key));
    }

    @Override
    public ResourceLocation postSource() {
        return ID;
    }

    @Override
    protected void forget(VehicleController pilot) {
        tactics.remove(pilot);
    }

    @Override
    protected void tickCrew(VehicleEntity vehicle, VehicleController pilot) {
        ServerLevel level = (ServerLevel) vehicle.level();
        PICKS.entrySet().removeIf(entry -> entry.getValue().vehicle.equals(vehicle.getUUID())
            && level.getEntity(entry.getKey()) instanceof LivingEntity member && (!member.isAlive()
                || Bodies.of(member).filter(body -> body.colonyId().equals(VehicleSeats.owner(vehicle))).isEmpty()));
        if (vehicle.getPassengers().stream().anyMatch(passenger -> !(passenger instanceof Mob mob)
            || !VehicleSeats.holds(vehicle, mob))) {
            pilot.cancel();
            return;
        }
        tactics(vehicle).tick();
    }

    @Override
    protected List<Vehicles.Firing> firing(VehicleEntity vehicle) {
        return tactics(vehicle).firing();
    }

    @Override
    protected VehicleTraffic traffic(VehicleEntity vehicle) {
        return new ColonyVehicleTraffic(vehicle);
    }

    @Override
    protected double height(VehicleEntity vehicle, boolean fixedWing, double floor) {
        return VehicleTactics.height(Vehicles.altitude(vehicle), fixedWing, floor);
    }

    @Override
    protected double sprintFactor(VehicleEntity vehicle) {
        return vehicle.getEngineInfo() instanceof EngineInfo.Aircraft ? 3
            : vehicle.getEngineInfo() instanceof EngineInfo.AirShip airship ? airship.getSprintMultiply() : 1.3;
    }

    @Override
    protected int nextPoint(Vehicles.Order order, int point, int count) {
        return VehicleTactics.nextPoint(order, point, count);
    }

    /** The profile's seats are the crew; a hull no colony owns yet keeps the default driver and armed seats. */
    @Override
    public Set<Integer> crewSeats(VehicleEntity vehicle) {
        if (!(vehicle.level() instanceof ServerLevel level)) {
            return defaultCrew(vehicle);
        }
        return VehicleSeats.owner(vehicle).flatMap(id -> Colonies.of(level.getServer(), id)).flatMap(colony -> {
            var profiles = new VehicleProfiles(colony, level.registryAccess());
            return profiles.assigned(vehicle)
                .or(() -> profiles.defaultFor(BuiltInRegistries.ENTITY_TYPE.getKey(vehicle.getType())));
        }).map(profile -> Set.copyOf(profile.seats())).orElseGet(() -> defaultCrew(vehicle));
    }

    @Override
    protected Optional<UUID> pending(VehicleEntity vehicle, int seat) {
        return PICKS.entrySet().stream().filter(entry -> entry.getValue().at(vehicle, seat)).map(Map.Entry::getKey)
            .findFirst();
    }

    @Override
    protected void picked(VehicleEntity vehicle, Body body, int seat) {
        PICKS.entrySet().removeIf(entry -> entry.getValue().at(vehicle, seat) && !entry.getKey().equals(body.id()));
        PICKS.put(body.id(), new Pick(vehicle.getUUID(), seat, vehicle.level().getGameTime()));
    }

    @Override
    protected void unpicked(VehicleEntity vehicle, int seat) {
        PICKS.values().removeIf(pick -> pick.vehicle.equals(vehicle.getUUID()) && (seat < 0 || pick.seat == seat));
    }

    static void unpick(UUID resident, VehicleEntity vehicle, int seat) {
        PICKS.computeIfPresent(resident, (id, pick) -> pick.at(vehicle, seat) ? null : pick);
    }

    static void pick(VehicleEntity vehicle, Body body, int seat) {
        ((WarfareCrew) WarfareVehicles.provider()).picked(vehicle, body, seat);
    }

    static Optional<UUID> pickAt(VehicleEntity vehicle, int seat) {
        return ((WarfareCrew) WarfareVehicles.provider()).pending(vehicle, seat);
    }

    static boolean picked(UUID resident) {
        return PICKS.containsKey(resident);
    }

    static void absentSince(UUID resident, long time) {
        Optional.ofNullable(PICKS.get(resident)).ifPresent(pick -> pick.absentSince = time);
    }

    static boolean picks(UUID resident, VehicleEntity vehicle, int seat) {
        return Optional.ofNullable(PICKS.get(resident)).filter(pick -> pick.at(vehicle, seat)).isPresent();
    }

    @Override
    public Vehicles.Result leave(Entity entity, int seat) {
        VehicleEntity vehicle = (VehicleEntity) entity;
        if (vehicle.getLocked()) {
            return Vehicles.Result.refused("unavailable");
        }
        if (!VehicleController.atRest(vehicle)) {
            return Vehicles.Result.refused("airborne");
        }
        return super.leave(entity, seat);
    }

    @Override
    public Vehicles.Result releaseOwnership(Entity entity) {
        VehicleEntity vehicle = (VehicleEntity) entity;
        Vehicles.Result result = leave(vehicle, -1);
        if (result.accepted()) {
            VehicleController.of(vehicle).cancel();
            VehicleSeats.clear(vehicle);
            PersistentTags.get(vehicle).remove(Vehicles.RELEASE_IDLE);
        }
        return result;
    }

    @Override
    protected boolean available(VehicleEntity vehicle, UUID colony) {
        return super.available(vehicle, colony)
            && vehicle.getPassengers().stream().allMatch(passenger -> Bodies.of(passenger)
                .filter(body -> body.colonyId().filter(colony::equals).isPresent()).isPresent());
    }

    @Override
    public Vehicles.Result order(Entity entity, Vehicles.Order order) {
        return locked(entity) ? Vehicles.Result.refused("unavailable")
            : tactics((VehicleEntity) entity).order(order);
    }

    @Override
    protected Vehicles.Result destination(VehicleEntity vehicle, WorldPos destination) {
        Vehicles.Action action = airframe(vehicle) == Vehicles.Airframe.FIXED_WING
            ? Vehicles.Action.LOITER : Vehicles.Action.MOVE;
        return order(vehicle, new Vehicles.Order(action, List.of(destination), -1, Optional.empty(), Optional.empty()));
    }

    static void declare(Declaring event) {
        Posts.register(WarfareCrew::posts);
        event.vocation(new VocationSpec(CREW, List.of()).ordered(711));
        event.colony(ID, scope -> {
            var supply = new VehicleSupply(scope.colony());
            scope.tick(supply::tick);
        });
        event.urges(Commands.ORDERS, (colony, who, view) -> urges(who));
        Posts.appoint(Commands.ORDERS, (colony, who, view) -> appointments(who));
    }

    /** An order sends a resident to one seat; it lives only in memory, and a reload leaves the native seats. */
    private static final class Pick {
        final UUID vehicle;
        final int seat;
        final long since;
        boolean boarded;
        long absentSince = -1;

        Pick(UUID vehicle, int seat, long since) {
            this.vehicle = vehicle;
            this.seat = seat;
            this.since = since;
        }

        boolean at(VehicleEntity hull, int index) {
            return vehicle.equals(hull.getUUID()) && seat == index;
        }
    }

    private static final Map<UUID, Pick> PICKS = new HashMap<>();

    // Whoever has a seat to be in is kept from other work, also while boarding or away for a need.
    static List<Urge> urges(Worker who) {
        return who.body().level() instanceof ServerLevel level && ordered(level, who).isPresent()
            ? List.of(Urge.reserve(ID)) : List.of();
    }

    static List<Appointment> appointments(Worker who) {
        return who.body().level() instanceof ServerLevel level
            ? ordered(level, who).flatMap(pick -> appointment(level, pick, who.body())).stream().toList() : List.of();
    }

    // The seat the player's order has for the resident, unless the order is over.
    private static Optional<Pick> ordered(ServerLevel level, Worker who) {
        UUID id = who.resident().id();
        Pick pick = PICKS.get(id);
        if (pick == null) {
            return rejoin(level, who);
        }
        Entity entity = level.getEntity(pick.vehicle);
        if (!(entity instanceof VehicleEntity vehicle)) {
            if (pick.absentSince < 0) {
                pick.absentSince = level.getGameTime();
            }
            if (level.getGameTime() - pick.absentSince < 200) {
                return Optional.of(pick);
            }
            PICKS.remove(id, pick);
            return Optional.empty();
        }
        pick.absentSince = -1;
        if (vehicle.isWreck() || vehicle.isRemoved()) {
            VehicleSeats.clear(vehicle);
            PICKS.remove(id, pick);
            return Optional.empty();
        }
        boolean seated = who.body().getVehicle() == vehicle && vehicle.getSeatIndex(who.body()) == pick.seat;
        pick.boarded |= seated;
        Entity sitter = vehicle.getNthEntity(pick.seat);
        // Getting up ends the order, as does someone else taking the seat or never getting there.
        if (!seated && (pick.boarded || sitter != null && sitter != who.body()
                || level.getGameTime() - pick.since >= 1200)) {
            PICKS.remove(id, pick);
            return Optional.empty();
        }
        return Optional.of(pick);
    }

    // An embarked squad's rider found in its berth after a reload takes the berth up again.
    private static Optional<Pick> rejoin(ServerLevel level, Worker who) {
        if (!(who.body().getVehicle() instanceof VehicleEntity vehicle) || !VehicleSeats.holds(vehicle, who.body())) {
            return Optional.empty();
        }
        int seat = vehicle.getSeatIndex(who.body());
        UUID colony = VehicleSeats.owner(vehicle).orElseThrow();
        if (WarfareVehicles.provider().crewSeat(vehicle, seat) || Colonies.of(level.getServer(), colony)
                .filter(found -> CrewSelection.embarked(found, who.resident().id(), vehicle.getUUID())).isEmpty()) {
            return Optional.empty();
        }
        Pick pick = new Pick(vehicle.getUUID(), seat, level.getGameTime());
        pick.boarded = true;
        PICKS.put(who.resident().id(), pick);
        return Optional.of(pick);
    }

    private static Optional<Appointment> appointment(ServerLevel level, Pick pick, Mob body) {
        if (!(level.getEntity(pick.vehicle) instanceof VehicleEntity vehicle)) {
            return Optional.empty();
        }
        int seat = pick.seat;
        boolean crew = WarfareVehicles.provider().crewSeat(vehicle, seat);
        return VehicleSeats.owner(vehicle).flatMap(id -> Colonies.of(level.getServer(), id)).flatMap(Posts::of)
            .map(posts -> {
                var station = new VehiclePost(vehicle, seat, body, crew,
                    () -> picks(body.getUUID(), vehicle, seat));
                var intent = ID.withPath(ID.getPath() + "/" + vehicle.getUUID() + "/" + seat);
                // The player put them aboard, so they crew it at any hour.
                Post post = station.post(level);
                return new Appointment(intent, () -> posts.duty(post, () -> station.demanded(level)),
                    post.demand().priority(), Urge.DIRE, Urge.Hours.ANY);
            });
    }

    /**
     * A manned hull's crew seats are standing posts any crew resident may staff; a seat someone was ordered to is
     * filled by that order instead, and still carries out what the facility asks of it. A hull with no crew
     * aboard or on the way asks for none.
     */
    static List<Post> posts(ServerLevel level, Colony colony) {
        List<Post> found = new ArrayList<>();
        for (Entity entity : level.getAllEntities()) {
            if (!(entity instanceof VehicleEntity vehicle) || vehicle.isWreck() || vehicle.getLocked()
                    || VehicleSeats.owner(vehicle).filter(colony.id()::equals).isEmpty()) {
                continue;
            }
            Set<Integer> crew = WarfareVehicles.provider().crewSeats(vehicle);
            boolean manned = crew.stream().anyMatch(seat -> PICKS.values().stream().anyMatch(pick -> pick.at(vehicle, seat))
                || vehicle.getNthEntity(seat) instanceof LivingEntity rider && VehicleSeats.holds(vehicle, rider));
            if (!manned) {
                continue;
            }
            for (int seat : crew) {
                int index = seat;
                if (PICKS.values().stream().anyMatch(pick -> pick.at(vehicle, index))) {
                    found.add(new VehiclePost(vehicle, seat, null, true, () -> true).ordered(level));
                    continue;
                }
                Entity sitter = vehicle.getNthEntity(seat);
                if (sitter != null && !(sitter instanceof Mob mob && VehicleSeats.holds(vehicle, mob))) {
                    continue;
                }
                found.add(new VehiclePost(vehicle, seat, (Mob) sitter, true, () -> true).post(level));
            }
        }
        return found;
    }

    static boolean crewAllowed(Body body) {
        return body.licences().trade(Vocations.required(CREW)).filter(body.licences()::allows).isPresent();
    }

    // Crew seats need the crew vocation; anyone may ride in a berth.
    @Override
    protected boolean mayBoard(VehicleEntity vehicle, Body body, int seat) {
        return !crewSeat(vehicle, seat) || crewAllowed(body);
    }

    @Override
    protected void boarding(ServerLevel level, VehicleEntity vehicle, Body body, int seat) {
        Colony colony = body.colonyId().flatMap(id -> Colonies.of(level.getServer(), id)).orElse(null);
        if (colony == null) {
            return;
        }
        boolean crew = crewSeat(vehicle, seat);
        if (crew || !CrewSelection.embarked(colony, body.id(), vehicle.getUUID())) {
            CrewSelection.board(colony, body.id());
        }
        if (crew) {
            EquipmentProfiles profiles = EquipmentProfiles.of(colony);
            profile(vehicle, colony).equipment().flatMap(profiles::get)
                .filter(equipment -> profiles.misfit(body.id(), equipment).isEmpty()).ifPresent(equipment ->
                    profiles.assign(List.of(body.id()), Optional.of(equipment.id())));
        }
    }

    static VehicleProfile profile(VehicleEntity vehicle, Colony colony) {
        var profiles = new VehicleProfiles(colony, vehicle.level().registryAccess());
        var type = BuiltInRegistries.ENTITY_TYPE.getKey(vehicle.getType());
        VehicleProfile profile = profiles.assigned(vehicle).or(() -> profiles.defaultFor(type)).orElseGet(() -> {
            Set<Integer> required = defaultCrew(vehicle);
            var created = new VehicleProfile(UUID.randomUUID(), vehicle.getType().getDescriptionId(), type, required,
                Optional.empty(), List.of(), 0, Map.of());
            profiles.replace(created);
            return created;
        });
        profiles.bind(vehicle, profile.id(), type);
        return profile;
    }

    @Override
    public Optional<Vehicles.Readiness> readiness(Entity entity, Colony colony) {
        VehicleEntity vehicle = (VehicleEntity) entity;
        VehicleProfile profile = profile(vehicle, colony);
        return Optional.of(new Vehicles.Readiness(profile.id(), profile.type(),
            profile.stock().stream().map(entry -> VehicleSupply.count(vehicle, entry)).toList(),
            profile.seats().stream().sorted().filter(seat -> !(vehicle.getNthEntity(seat) instanceof LivingEntity body)
                || !VehicleSeats.holds(vehicle, body)).toList()));
    }

    @Override
    public Map<String, WeaponRules.Rule> rules(Entity entity) {
        VehicleEntity vehicle = (VehicleEntity) entity;
        Map<String, WeaponRules.Rule> rules = new LinkedHashMap<>();
        VehicleSeats.owner(vehicle).flatMap(id -> Colonies.of(vehicle.getServer(), id))
            .ifPresent(colony -> rules.putAll(profile(vehicle, colony).rules()));
        rules.putAll(super.rules(entity));
        return Map.copyOf(rules);
    }

    /** ETA uses the navigator's reachable path length and the candidate's movement speed. */
    @Override
    public Vehicles.Result boardAvailable(Entity entity, Colony colony, List<Body> selected) {
        VehicleEntity vehicle = (VehicleEntity) entity;
        if (!available(vehicle, colony.id())) {
            return Vehicles.Result.refused("unavailable");
        }
        if (!selected.isEmpty()) {
            // A selected squad embarks into berths as passengers and stays a squad; crew seats are never theirs.
            List<Vehicles.Seat> passengers = seats(vehicle).stream()
                .filter(seat -> seat.role() == Vehicles.Role.PASSENGER && seat.occupant().isEmpty()).toList();
            if (passengers.size() < selected.size() || selected.stream().anyMatch(body -> body.mob().isPassenger()
                || !VehicleBoarding.hasFooting(vehicle, body.mob()))) {
                return Vehicles.Result.refused("no_passenger_seats");
            }
            VehicleSeats.own(vehicle, colony.id());
            CrewSelection.embark(colony, selected, vehicle);
            for (int n = 0; n < selected.size(); n++) {
                Vehicles.Result result = board(vehicle, selected.get(n), passengers.get(n).index());
                if (!result.accepted()) {
                    return result;
                }
            }
            return Vehicles.Result.success();
        }
        ServerLevel level = (ServerLevel) vehicle.level();
        List<Body> people = selected.isEmpty() ? colony.residents().stream()
            .map(resident -> level.getEntity(resident.id())).filter(Objects::nonNull)
            .flatMap(member -> Bodies.of(member).stream())
            .filter(WarfareCrew::crewAllowed)
            .filter(body -> !CrewSelection.commanded(colony, body.id()))
            .toList() : selected;
        Map<Body, Double> eta = new LinkedHashMap<>();
        people = people.stream().sorted(Comparator.comparingDouble(body ->
            body.mob().distanceToSqr(vehicle))).limit(32).toList();
        for (Body body : people) {
            if (!body.colonyId().filter(colony.id()::equals).isPresent()) {
                continue;
            }
            var approach = VehicleBoarding.approach(vehicle, body.mob());
            var destination = approach.map(VehicleBoarding.Approach::cell);
            Path path = approach.map(VehicleBoarding.Approach::path).orElse(null);
            if (path == null) {
                // Ground navigation is temporarily unavailable before landing; walking retries after assignment.
                if (!body.mob().onGround() && destination.isPresent()) {
                    double length = VehicleBoarding.world(vehicle, destination.orElseThrow())
                        .distanceTo(body.mob().position());
                    eta.put(body, length / Math.max(.001, body.mob().getAttributeValue(Attributes.MOVEMENT_SPEED)));
                }
                continue;
            }
            if (!path.canReach()) {
                continue;
            }
            double length = 0;
            var last = body.mob().position();
            for (int n = 0; n < path.getNodeCount(); n++) {
                Vec3 next = VehicleBoarding.world(vehicle, path.getEntityPosAtNode(body.mob(), n));
                length += last.distanceTo(next);
                last = next;
            }
            eta.put(body, length / Math.max(.001, body.mob().getAttributeValue(Attributes.MOVEMENT_SPEED)));
        }
        List<Body> sorted = eta.keySet().stream().sorted(Comparator.comparingDouble(eta::get)).toList();
        VehicleProfile profile = profile(vehicle, colony);
        List<Vehicles.Seat> empty = seats(vehicle).stream().filter(seat -> seat.occupant().isEmpty())
            .filter(seat -> profile.seats().contains(seat.index()))
            .sorted(Comparator.comparing(Vehicles.Seat::role).thenComparingInt(Vehicles.Seat::index)).toList();
        if (!sorted.isEmpty() && !empty.isEmpty()) {
            VehicleSeats.own(vehicle, colony.id());
        }
        int assigned = 0;
        for (Body body : sorted) {
            if (assigned == empty.size()) {
                break;
            }
            if (board(vehicle, body, empty.get(assigned).index()).accepted()) {
                assigned++;
            }
        }
        return assigned > 0 ? Vehicles.Result.success() : Vehicles.Result.refused("no_crew");
    }

}
