package io.github.izakyl.folkways.vanilla.patrol;

import io.github.izakyl.folkways.core.colony.api.ClaimRelease;
import io.github.izakyl.folkways.core.colony.api.Claimed;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.colony.api.ColonyView;
import io.github.izakyl.folkways.core.facility.api.Lease;
import io.github.izakyl.folkways.core.facility.api.Appointment;
import io.github.izakyl.folkways.core.facility.api.Post;
import io.github.izakyl.folkways.core.facility.api.Posts;
import io.github.izakyl.folkways.core.work.api.WorkSite;
import io.github.izakyl.folkways.core.vocation.api.Vocations;
import io.github.izakyl.folkways.core.world.api.Stances;
import io.github.izakyl.folkways.core.work.api.Urge;
import io.github.izakyl.folkways.core.work.api.Worker;
import io.github.izakyl.folkways.core.world.api.Footing;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import io.github.izakyl.folkways.core.world.api.WorldSpaces;
import io.github.izakyl.folkways.core.front.api.HoldingKind;
import io.github.izakyl.folkways.core.front.api.Fronts;
import io.github.izakyl.folkways.core.front.api.ZoneRing;
import io.github.izakyl.folkways.core.front.api.ZoneView;
import io.github.izakyl.folkways.core.card.api.Card;
import io.github.izakyl.folkways.core.card.api.notice.Line;
import io.github.izakyl.folkways.core.facility.api.DefinedFacilities;
import io.github.izakyl.folkways.core.facility.api.control.PostKey;
import io.github.izakyl.folkways.core.facility.api.control.Value;
import io.github.izakyl.folkways.core.front.api.ColonyPanel;
import io.github.izakyl.folkways.vanilla.FolkwaysVanillaConfig;
import io.github.izakyl.folkways.core.combat.api.DefenseControl;
import io.github.izakyl.folkways.core.combat.api.WeaponHands;
import io.github.izakyl.folkways.core.resident.api.Bodies;
import io.github.izakyl.folkways.core.resident.api.Body;
import io.github.izakyl.folkways.vanilla.combat.ThreatMap;
import io.github.izakyl.folkways.vanilla.combat.WeaponStations;
import io.github.izakyl.folkways.vanilla.combat.weapon.LoadoutProfile;
import io.github.izakyl.folkways.vanilla.combat.weapon.LoadoutProfiles;
import io.github.izakyl.folkways.vanilla.combat.weapon.ResidentWeapons;
import io.github.izakyl.folkways.vanilla.person.PersonBody;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Executes aggregate staffing; active duties and station leases belong to the loaded world. */
public final class SentryPosts implements HoldingKind, ColonyPanel {
    public static final ResourceLocation ID = ResourceLocation.fromNamespaceAndPath("folkways_vanilla", "sentry_posts");
    public static final ResourceLocation ZONE = ResourceLocation.fromNamespaceAndPath("folkways_vanilla", "sentry");

    public static final ResourceLocation STATION = ResourceLocation.fromNamespaceAndPath("folkways_vanilla", "weapon_station");

    private static final String WITHDRAW = "withdraw_station";
    private static final String STATION_ID = "station";

    private final Colony colony;
    private final Map<UUID, SentryWatch> active = new LinkedHashMap<>();

    public SentryPosts(Colony colony) {
        this.colony = colony;
    }

    public static SentryPosts of(Colony colony) {
        return colony.service(ID, SentryPosts.class).orElseThrow();
    }

    public boolean assigned(UUID resident) {
        return PatrolStaffing.of(colony).targetOf(resident)
            .flatMap(colony::claim).filter(holding -> post(holding.owner())).isPresent();
    }

    public static boolean post(ResourceLocation owner) {
        return owner.equals(ZONE) || owner.equals(STATION);
    }

    public List<UUID> stationPosts() {
        return colony.claims().stream().filter(holding -> holding.owner().equals(STATION))
            .map(holding -> holding.id()).toList();
    }

    public List<WeaponStations.Station> stations(ServerLevel level, ZoneView zone) {
        if (!(zone instanceof StationPost post)) {
            return List.of();
        }
        return WeaponStations.at(level, post.anchor()).stream()
            .filter(station -> station.leaseKey().equals(post.entity())
                && zone.cells().stream().anyMatch(cell -> zone.at(cell).equals(station.anchor())))
            .toList();
    }

    public Optional<ZoneView> zone(ServerLevel level, UUID id) {
        var holding = colony.claim(id).filter(value -> value.owner().equals(STATION));
        if (holding.isPresent() && holding.get().what() instanceof Claimed.Entity held) {
            var entity = level.getEntity(held.entity());
            if (entity != null && entity.isAlive() && !entity.isRemoved()) {
                return Optional.of(StationPost.of(id, entity, Fronts.of(colony).settings(PatrolContent.ID)));
            }
            return Optional.empty();
        }
        return Fronts.of(colony).zonesIn(level).stream()
            .filter(zone -> zone.id().equals(id) && zone.delegation().equals(ZONE)).map(ZoneView.class::cast)
            .findFirst();
    }

    // The seat a station post's weapon is manned from, when it is one: the sentry walks to it and sits down.
    private Optional<Stances.Seat> seat(ServerLevel level, ZoneView zone) {
        return stations(level, zone).stream().findFirst().flatMap(station -> station.stance(level))
            .filter(Stances.Seat.class::isInstance).map(Stances.Seat.class::cast);
    }

    public List<BlockPos> stances(ServerLevel level, ZoneView zone) {
        return stances(level, zone, null);
    }

    List<BlockPos> stances(ServerLevel level, ZoneView zone, Mob operator) {
        var station = zone instanceof StationPost post ? level.getEntity(post.entity()) : null;
        return zone.cells().stream().flatMap(cell -> List.of(cell, cell.above()).stream())
            .distinct()
            .filter(cell -> zone.cells().contains(cell) || zone.cells().contains(cell.below()))
            .filter(cell -> level.hasChunkAt(cell) && Footing.withFeetAt(level, cell))
            .filter(cell -> {
                if (!(zone instanceof StationPost)) {
                    return true;
                }
                if (station == null) {
                    return false;
                }
                Vec3 feet = Vec3.atBottomCenterOf(cell);
                AABB bounds = operator == null ? PersonBody.RESIDENT.get().getDimensions().makeBoundingBox(feet)
                    : operator.getBoundingBox().move(feet.subtract(operator.position()));
                return !bounds.intersects(station.getBoundingBox())
                    && bounds.inflate(1, 0, 1).intersects(station.getBoundingBox())
                    && level.noCollision(operator, bounds);
            })
            .sorted(Comparator.comparingLong(BlockPos::asLong)).toList();
    }

    public int capacity(ServerLevel level, ZoneView zone) {
        if (zone.delegation().equals(STATION)) {
            return stances(level, zone).isEmpty() ? 0 : 1;
        }
        long area = zone.cells().stream().map(cell -> new BlockPos(cell.getX(), 0, cell.getZ())).distinct().count();
        return Math.min(Math.max(1, (int) area / 4), stances(level, zone).size());
    }

    public List<UUID> residents(UUID zone) {
        return PatrolStaffing.of(colony).members(zone);
    }

    private Optional<UUID> assignment(UUID resident) {
        return PatrolStaffing.of(colony).targetOf(resident)
            .filter(target -> colony.claim(target).filter(holding -> post(holding.owner())).isPresent());
    }

    private int stanceIndex(UUID zone, UUID resident) {
        List<PatrolStaffing.Position> positions = PatrolStaffing.of(colony).positions(zone);
        for (int index = 0; index < positions.size(); index++) {
            if (positions.get(index).member().filter(resident::equals).isPresent()) {
                return index;
            }
        }
        return -1;
    }

    Optional<UUID> slot(UUID zone, UUID resident) {
        return PatrolStaffing.of(colony).positions(zone).stream()
            .filter(position -> position.member().filter(resident::equals).isPresent())
            .map(PatrolStaffing.Position::id).findFirst();
    }

    private boolean ranged(UUID resident) {
        return LoadoutProfiles.of(colony).assigned(resident).filter(LoadoutProfile::hasRanged).isPresent();
    }

    /** Whether a body can do a post's work: crew a station, or shoot with a ranged weapon its profile gives it. */
    static boolean supports(Entity body, boolean station, LoadoutProfile profile) {
        return WeaponHands.of(body).filter(hands -> station ? hands.mansWeapons()
            : !profile.hasRanged() || profile.hasRanged(hands::wields)).isPresent();
    }

    public String status(ServerLevel level, UUID resident, ZoneView zone) {
        PatrolStaffing staffing = PatrolStaffing.of(colony);
        if (LoadoutProfiles.of(colony).assigned(resident).filter(profile -> zone.delegation().equals(STATION)
            || staffing.allowed(zone.id()).contains(profile.id())).isEmpty()) {
            return "profile_mismatch";
        }
        if (zone.delegation().equals(STATION) && !PatrolContent.defender(colony, resident)) {
            return "engage_required";
        }
        if (!zone.delegation().equals(STATION) && !ranged(resident)) {
            return "ranged_required";
        }
        Entity present = level.getEntity(resident);
        if (present != null && !supports(present, zone.delegation().equals(STATION),
                LoadoutProfiles.of(colony).assigned(resident).orElseThrow())) {
            return "unsupported_kind";
        }
        Body body = Bodies.of(present).orElse(null);
        if (body == null || !body.mob().isAlive() || body.mob().isRemoved()) {
            return "unloaded";
        }
        if (body.licences().of(Vocations.required(PatrolContent.VOCATION)).isEmpty()) {
            return "trade_required";
        }
        if (zone.delegation().equals(ZONE) && zone.cells().size() > FolkwaysVanillaConfig.maxSentryCells()) {
            return "too_large";
        }
        if (capacity(level, zone) == 0) {
            return "no_footing";
        }
        if (stanceIndex(zone.id(), resident) < 0 || stanceIndex(zone.id(), resident) >= capacity(level, zone)) {
            return "full";
        }
        DefenseControl control = DefenseControl.of(colony);
        if (control.current(resident).isPresent() || control.reserved(resident) || control.squadStandby(resident)) {
            return "controlled";
        }
        if (zone.delegation().equals(STATION) && stations(level, zone).isEmpty()) {
            return "station_unavailable";
        }
        SentryWatch node = active.get(resident);
        return node == null ? "returning" : node.status();
    }

    boolean valid(ServerLevel level, UUID resident, UUID zoneId) {
        Optional<ZoneView> zone = zone(level, zoneId);
        return assignment(resident).filter(zoneId::equals).isPresent() && zone.isPresent()
            && (!PatrolStaffing.of(colony).configured(zoneId)
                || PatrolStaffing.of(colony).effective(level, zoneId, resident))
            && List.of("returning", "watching", "fighting", "no_weapon", "no_ammo", "station_busy", "blocked",
                "station_unavailable")
            .contains(status(level, resident, zone.get()));
    }

    boolean posting(ServerLevel level, UUID resident) {
        return assignment(resident).filter(zone -> valid(level, resident, zone)).isPresent();
    }

    public List<Appointment> appointments(Worker worker, ColonyView view) {
        UUID resident = worker.resident().id();
        UUID assigned = assignment(resident).orElse(null);
        // A sentry sets out for its own supplies when the colony's plan sends it, and takes up its post again after.
        if (assigned == null || !valid(view.level(), resident, assigned) || ResidentWeapons.awaitingSupply(worker)
            || PatrolContent.suppliesOf(colony).filter(supplies -> supplies.underway(resident)).isPresent()) {
            return List.of();
        }
        var service = Posts.of(colony).orElseThrow();
        return place(view.level(), assigned, worker.body()).map(place -> {
            var seen = ThreatMap.of(colony).visible(worker.body());
            SentryWatch running = active.get(resident);
            boolean fighting = PatrolContent.defender(colony, resident)
                && (running != null && running.status().equals("fighting")
                    || seen.stream().anyMatch(target -> worker.body().distanceTo(target)
                        <= ResidentWeapons.rangedRange(worker, target)));
            // Needs draw a sentry away from a quiet watch, but not from a fight.
            double weight = !fighting ? Appointment.LOWEST
                : worker.body().getHealth() > worker.body().getMaxHealth() * .35 ? 2.5 : 1.5;
            var intent = ResourceLocation.fromNamespaceAndPath("folkways_vanilla", "sentry/" + place.name());
            var watch = place.watch();
            return List.of(new Appointment(intent, () -> service.duty(place.post(), () -> watch.ready(view.level())),
                Urge.Priority.ORDINARY, weight, Urge.Hours.WORK));
        }).orElseGet(List::of);
    }

    List<Post> posts(ServerLevel level) {
        return colony.residents().stream().flatMap(resident -> assignment(resident.id()).stream()
            .filter(assigned -> valid(level, resident.id(), assigned))
            .flatMap(assigned -> place(level, assigned, (Mob) level.getEntity(resident.id())).stream())
            .map(Place::post)).toList();
    }

    private record Place(String name, SentryWatch watch, Post post) {
    }

    private Optional<Place> place(ServerLevel level, UUID assigned, Mob body) {
        ZoneView zone = zone(level, assigned).orElse(null);
        if (zone == null) {
            return Optional.empty();
        }
        List<BlockPos> cells = stances(level, zone, body);
        int index = stanceIndex(assigned, body.getUUID());
        if (index < 0 || index >= cells.size()) {
            return Optional.empty();
        }
        BlockPos cell = cells.get(index);
        WorldPos at = zone.cells().contains(cell) ? zone.at(cell) : zone.at(cell.below()).above();
        var anchor = zone instanceof StationPost station ? Optional.of(station.anchor()) : Optional.<WorldPos>empty();
        Stances standing = anchor.isPresent()
            ? seat(level, zone).<Stances>map(Stances.class::cast).orElseGet(() -> Stances.of(level, cells).orElseThrow())
            : Stances.at(at);
        String name = assigned + "/" + anchor.map(WorldPos::cell).orElse(cell).asLong()
            + "/" + slot(assigned, body.getUUID()).orElseThrow();
        var watch = new SentryWatch(this, colony, body.getUUID(), assigned, level.dimension(), anchor, standing);
        var place = new Post(new PostKey(ID, assigned, name), new WorkSite.AtBlock(at), standing,
            ref -> stations(level, zone).stream().anyMatch(station -> station.ref().equals(ref)
                || station.controls(level).stream().anyMatch(control -> control.ref().equals(ref))
                || station.trigger(level).filter(control -> control.ref().equals(ref)).isPresent()
                || station.magazine(level).filter(control -> control.ref().equals(ref)).isPresent()
                || station.breech(level).filter(control -> control.ref().equals(ref)).isPresent()),
            new Post.Demand(Post.Staffing.ON_DEMAND, Urge.Priority.ORDINARY, false), PatrolContent.trade(), watch);
        watch.post(place);
        return Optional.of(new Place(name, watch, place));
    }

    public void tick(MinecraftServer server) {
        for (SentryWatch watch : List.copyOf(active.values())) {
            ServerLevel level = server.getLevel(watch.dimension());
            if (level == null || !watch.stillStaffed(level)) {
                watch.release(colony);
            }
        }
    }

    void staffed(UUID resident, SentryWatch watch) {
        active.put(resident, watch);
    }

    void ended(UUID resident, SentryWatch watch) {
        active.remove(resident, watch);
    }

    public void close() {
        List.copyOf(active.values()).forEach(watch -> watch.release(colony));
    }

    @Override
    public List<Line> lines(Held held, ColonyView view) {
        ZoneView zone = held.zone().orElse(null);
        if (zone == null || !zone.delegation().equals(ZONE)) {
            return List.of();
        }
        List<Line> lines = new ArrayList<>();
        lines.add(Line.text(Component.translatable("folkways.sentry.capacity", residents(zone.id()).size(),
            capacity(view.level(), zone))));
        lines.addAll(PatrolStaffing.of(colony).lines(zone.id()));
        for (UUID resident : residents(zone.id())) {
            lines.add(Line.text(Component.translatable("folkways.sentry.resident", name(view.level(), resident),
                Component.translatable("folkways.sentry." + status(view.level(), resident, zone)))));
            SentryWatch node = active.get(resident);
            if (node != null && node.targetName().isPresent()) {
                lines.add(Line.text(Component.translatable("folkways.sentry.target", node.targetName().get())));
            }
        }
        lines.add(Line.text(Component.translatable("folkways.sentry.sight",
            FolkwaysVanillaConfig.maximumSightRadius())));
        return List.copyOf(lines);
    }

    // A sentry zone's card staffs it: its headcount and the profiles allowed to stand there.
    @Override
    public List<Card.Element> elements() {
        return StaffingCard.elements(false);
    }

    @Override
    public List<Card.Row> rows(Held held, String source, ColonyView view) {
        return post(held) ? StaffingCard.rows(colony, held, source) : List.of();
    }

    @Override
    public Optional<Value> parameter(Held held, String parameter) {
        return post(held) ? StaffingCard.parameter(colony, held, parameter) : Optional.empty();
    }

    @Override
    public Optional<List<DefinedFacilities.Problem>> setParameter(Held held, String parameter, Value value) {
        return post(held) ? StaffingCard.setParameter(colony, held, parameter, value) : Optional.empty();
    }

    @Override
    public Optional<List<DefinedFacilities.Problem>> act(Held held, ServerPlayer by, String routine,
            Map<String, Value> arguments) {
        return post(held) ? StaffingCard.act(colony, held, routine, arguments) : Optional.empty();
    }

    private static boolean post(Held held) {
        return held.delegation().equals(ZONE) && held.zone().isPresent();
    }

    @Override
    public List<ZoneRing> rings(Held held, ColonyView view) {
        ZoneView zone = held.zone().orElse(null);
        if (zone == null || !zone.delegation().equals(ZONE) || zone.cells().isEmpty()) {
            return List.of();
        }
        List<BlockPos> cells = stances(view.level(), zone);
        List<ZoneRing> rings = new ArrayList<>();
        List<UUID> posted = residents(zone.id());
        int count = Math.min(posted.size(), Math.min(capacity(view.level(), zone), cells.size()));
        for (int index = 0; index < count; index++) {
            int stance = stanceIndex(zone.id(), posted.get(index));
            if (stance < 0 || stance >= Math.min(capacity(view.level(), zone), cells.size())) {
                continue;
            }
            double radius = FolkwaysVanillaConfig.maximumSightRadius();
            BlockPos center = cells.get(stance);
            if (view.level().getEntity(posted.get(index)) instanceof Mob body) {
                radius = ThreatMap.maximumSight(body);
                if (Lease.ownsSeat(body)) {
                    center = WorldSpaces.storage(view.level(), WorldSpaces.at(body)).orElse(body.blockPosition());
                }
            }
            rings.add(new ZoneRing(center, radius));
        }
        if (rings.isEmpty()) {
            rings.add(new ZoneRing(zone.cells().iterator().next().above(),
                FolkwaysVanillaConfig.maximumSightRadius()));
        }
        return List.copyOf(rings);
    }

    private Component name(ServerLevel level, UUID resident) {
        return level.getEntity(resident) == null ? Component.literal(resident.toString().substring(0, 8))
            : level.getEntity(resident).getDisplayName();
    }

    @Override
    public List<Card.Row> rows(Page page, ColonyView view) {
        if (page != Page.FACILITIES) {
            return List.of();
        }
        List<Card.Row> rows = new ArrayList<>();
        PatrolStaffing staffing = PatrolStaffing.of(colony);
        for (UUID id : stationPosts().stream().sorted().toList()) {
            var holding = colony.claim(id).orElseThrow();
            Component title = Component.translatable("folkways.delegation.folkways_vanilla.weapon_station");
            Component detail = staffing.summary(id);
            boolean loaded = false;
            if (holding.what() instanceof Claimed.Entity held) {
                for (ServerLevel level : view.level().getServer().getAllLevels()) {
                    var entity = level.getEntity(held.entity());
                    if (entity == null) {
                        continue;
                    }
                    title = entity.getDisplayName().copy().append(" · " + entity.blockPosition().toShortString());
                    Optional<ZoneView> zone = zone(level, id);
                    if (zone.isPresent()) {
                        loaded = true;
                        for (UUID resident : residents(id)) {
                            detail = detail.copy().append(" · ").append(name(level, resident)).append(": ")
                                .append(Component.translatable("folkways.sentry." + status(level, resident, zone.get())));
                        }
                        break;
                    }
                }
            }
            if (!loaded) {
                detail = detail.copy().append(" · ").append(Component.translatable("folkways.sentry.unloaded"));
            }
            rows.add(Card.Row.of(new ItemStack(Items.DISPENSER), Line.text(title), List.of(Line.text(detail)))
                .with(new Card.Act.Run(WITHDRAW, Map.of(STATION_ID, new Value.Text(id.toString())),
                    new Card.Label("folkways.sentry.withdraw_station", true), Optional.empty())));
        }
        return List.copyOf(rows);
    }

    @Override
    public Optional<List<DefinedFacilities.Problem>> act(ServerPlayer by, String routine, Map<String, Value> arguments) {
        if (!routine.equals(WITHDRAW)) {
            return Optional.empty();
        }
        UUID target;
        try {
            target = arguments.get(STATION_ID) instanceof Value.Text text ? UUID.fromString(text.value()) : null;
        } catch (IllegalArgumentException ignored) {
            target = null;
        }
        if (target == null) {
            return Optional.of(List.of(new DefinedFacilities.Problem(STATION_ID, "invalid", "")));
        }
        if (colony.claim(target).filter(holding -> holding.owner().equals(STATION)).isEmpty()) {
            return Optional.of(List.of(new DefinedFacilities.Problem(STATION_ID, "missing", target.toString())));
        }
        colony.release(target, ClaimRelease.LET_GO);
        var server = by.serverLevel().getServer();
        PatrolStaffing.of(colony).tick(server);
        tick(server);
        return Optional.of(List.of());
    }
}
