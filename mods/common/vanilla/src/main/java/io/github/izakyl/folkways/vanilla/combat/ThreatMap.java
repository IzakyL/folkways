package io.github.izakyl.folkways.vanilla.combat;

import io.github.izakyl.folkways.core.base.PlatformIds;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.combat.api.FireControl;
import io.github.izakyl.folkways.core.combat.api.SpottedTargets.Spot;
import io.github.izakyl.folkways.core.resident.api.Bodies;
import io.github.izakyl.folkways.vanilla.FolkwaysVanillaConfig;
import io.github.izakyl.folkways.vanilla.combat.weapon.ObservationGear;
import io.github.izakyl.folkways.vanilla.patrol.PatrolContent;
import io.github.izakyl.folkways.vanilla.person.ResidentEntity;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;

/** Transient observations. Only a successful sight report may refresh a position or its age. */
public final class ThreatMap {
    public static final ResourceLocation ID = PlatformIds.of("folkways_vanilla", "spotted_targets");

    /** Routine observation interval for each enemy. */
    public static final int LOOK_INTERVAL = 10;

    private static final int MAX_CHECKS = 4;
    private static final int VIEW_INTERVAL = 5;

    private record Key(ResourceKey<Level> dimension, UUID target) {
    }

    private final Colony colony;
    private final Map<Key, Spot> spots = new LinkedHashMap<>();
    private final Map<Mob, Search> searches = new IdentityHashMap<>();
    private final Map<ResourceKey<Level>, Watch> watches = new HashMap<>();
    private final Map<Mob, View> views = new IdentityHashMap<>();

    public static List<Mob> find(Level level, AABB box, Predicate<Mob> matches) {
        List<Mob> found = new ArrayList<>();
        for (Mob mob : ThreatIndex.candidates(level, box)) {
            if (box.intersects(mob.getBoundingBox()) && ThreatIndex.loaded(level, mob) && matches.test(mob)) {
                found.add(mob);
            }
        }
        return found;
    }

    public static boolean any(Level level, AABB box, Predicate<Mob> matches) {
        for (Mob mob : ThreatIndex.candidates(level, box)) {
            if (box.intersects(mob.getBoundingBox()) && ThreatIndex.loaded(level, mob) && matches.test(mob)) {
                return true;
            }
        }
        return false;
    }

    public ThreatMap(Colony colony) {
        this.colony = colony;
    }

    public static ThreatMap of(Colony colony) {
        return colony.service(ID, ThreatMap.class).orElseThrow();
    }

    private record Vision(double base, double magnification) {
        double maximum() {
            return limited((base + FolkwaysVanillaConfig.sightHeightPerBlock()
                * FolkwaysVanillaConfig.sightHeightLimit()) * magnification);
        }

        double radius(Mob observer, Mob target) {
            double height = Mth.clamp(observer.getEyeY() - target.getEyeY(), 0,
                FolkwaysVanillaConfig.sightHeightLimit());
            double light = 1;
            if (!observer.hasEffect(MobEffects.NIGHT_VISION) && !target.isOnFire()
                && !target.isCurrentlyGlowing() && !target.getType().is(CombatTags.LUMINOUS_TARGETS)) {
                int brightness = target.level().getMaxLocalRawBrightness(target.blockPosition());
                int full = FolkwaysVanillaConfig.fullSightLightLevel();
                int dark = Math.min(FolkwaysVanillaConfig.darkSightLightLevel(), full - 1);
                double illumination = Mth.clamp((double) (brightness - dark) / (full - dark), 0, 1);
                light = Mth.lerp(illumination, FolkwaysVanillaConfig.darkSightMultiplier(), 1);
            }
            return limited((base + height * FolkwaysVanillaConfig.sightHeightPerBlock()) * light * magnification);
        }
    }

    private static Vision vision(Mob observer) {
        double base = FolkwaysVanillaConfig.defenderSightRadius()
            + Bodies.of(observer).map(body -> body instanceof ResidentEntity resident
                ? resident.abilities() : body.effects())
                .map(effects -> effects.value(PatrolContent.ALERT_RANGE)).orElse(0.0);
        double magnification = observer instanceof ResidentEntity body && ObservationGear.assigned(body)
            ? FolkwaysVanillaConfig.observationSightMultiplier() : 1;
        return new Vision(base, magnification);
    }

    private static double limited(double radius) {
        double maximum = FolkwaysVanillaConfig.maximumSightRadius();
        return Mth.clamp(radius, Math.min(FolkwaysVanillaConfig.minimumSightRadius(), maximum), maximum);
    }

    /** Brightest-target, greatest-height bound for coarse scans and UI; not a guaranteed detection radius. */
    public static double maximumSight(Mob observer) {
        return vision(observer).maximum();
    }

    public static double sight(Mob observer, Mob target) {
        return comparable(observer, target) ? vision(observer).radius(observer, target) : 0;
    }

    private static boolean comparable(Mob observer, Mob target) {
        return target.level() == observer.level() && observer.level().hasChunkAt(target.blockPosition());
    }

    public static boolean sees(Mob observer, Mob target) {
        return sees(observer, target, vision(observer));
    }

    private static boolean sees(Mob observer, Mob target, Vision vision) {
        if (!comparable(observer, target)) {
            return false;
        }
        double distance = observer.distanceToSqr(target);
        double maximum = vision.maximum();
        if (distance > maximum * maximum) {
            return false;
        }
        double radius = vision.radius(observer, target);
        return distance <= radius * radius && observer.hasLineOfSight(target);
    }

    private boolean member(Mob observer) {
        return Bodies.of(observer).flatMap(body -> body.colonyId()).filter(colony.id()::equals).isPresent()
            && colony.claimOf(observer.getUUID()).isPresent();
    }

    public List<Mob> observe(Mob observer) {
        if (!(observer.level() instanceof ServerLevel level)
            || !level.getServer().isSameThread() || !observer.isAlive() || observer.isRemoved()) {
            return List.of();
        }
        Vision vision = vision(observer);
        List<Mob> seen = ThreatMap.find(level, observer.getBoundingBox().inflate(vision.maximum()),
            target -> Threats.hostile(target, observer) && sees(observer, target, vision));
        if (member(observer)) {
            for (Mob target : seen) {
                remember(level, target);
            }
        }
        return seen;
    }

    private record View(long tick, List<Mob> seen) {
    }

    /** Reusing a view must not renew the age or position of a sight report. */
    public List<Mob> visible(Mob observer) {
        if (!(observer.level() instanceof ServerLevel level) || !level.getServer().isSameThread()
            || !observer.isAlive() || !ThreatIndex.loaded(level, observer)) {
            return List.of();
        }
        long now = level.getGameTime();
        View view = views.get(observer);
        if (view == null || now < view.tick() || now - view.tick() >= VIEW_INTERVAL) {
            view = new View(now, observe(observer));
            views.put(observer, view);
        }
        return view.seen().stream()
            .filter(target -> ThreatIndex.loaded(level, target) && Threats.hostile(target, observer)).toList();
    }

    private record Observer(Mob body, Vision vision, double maximumSquared) {
    }

    private record Nearby(Observer observer, double distanceSquared) {
    }

    private record Watch(long tick, List<Observer> observers) {
    }

    /** The residents and how far each can see, looked up once per interval and shared by every enemy. */
    private List<Observer> observers(ServerLevel level) {
        long now = level.getGameTime();
        Watch watch = watches.get(level.dimension());
        if (watch == null || now < watch.tick() || now - watch.tick() >= LOOK_INTERVAL) {
            List<Observer> observers = new ArrayList<>();
            for (var resident : colony.residents()) {
                if (level.getEntity(resident.id()) instanceof Mob body && member(body)) {
                    Vision vision = vision(body);
                    double maximum = vision.maximum();
                    observers.add(new Observer(body, vision, maximum * maximum));
                }
            }
            watch = new Watch(now, observers);
            watches.put(level.dimension(), watch);
        }
        return watch.observers();
    }

    private static boolean awake(ServerLevel level, Mob body) {
        return body.isAlive() && !body.isRemoved() && body.level() == level && !body.isSleeping();
    }

    private static final class Search {
        private final Set<Integer> tried = new HashSet<>();
        private long last = -2;

        boolean due(Mob target, long now, Spot spot) {
            if (now - last < 2 && now >= last) {
                return false;
            }
            return (now + target.getId()) % LOOK_INTERVAL == 0
                || spot != null && spot.entityId() == target.getId()
                && target.position().distanceToSqr(spot.position()) > 1;
        }
    }

    /** Return the most line-of-sight checks spent on any one enemy this tick. */
    public int look(MinecraftServer server) {
        int mostChecks = 0;
        searches.keySet().removeIf(target -> !target.isAlive() || !ThreatIndex.loaded(target.level(), target)
            || !Threats.potential(target));
        for (ServerLevel level : server.getAllLevels()) {
            long now = level.getGameTime();
            watches.computeIfPresent(level.dimension(),
                (dimension, watch) -> now - watch.tick() >= LOOK_INTERVAL ? null : watch);
            for (Mob target : ThreatIndex.candidates(level)) {
                if (!target.isAlive() || !ThreatIndex.loaded(level, target) || !level.hasChunkAt(target.blockPosition())) {
                    continue;
                }
                Search search = searches.computeIfAbsent(target, unused -> new Search());
                if (!search.due(target, now, spots.get(new Key(level.dimension(), target.getUUID())))) {
                    continue;
                }
                search.last = now;
                mostChecks = Math.max(mostChecks, search(level, target, search, observers(level)));
            }
        }
        return mostChecks;
    }

    private int search(ServerLevel level, Mob target, Search search, List<Observer> observers) {
        List<Nearby> nearby = new ArrayList<>();
        for (Observer observer : observers) {
            double distance = observer.body().distanceToSqr(target);
            if (distance <= observer.maximumSquared() && awake(level, observer.body())) {
                nearby.add(new Nearby(observer, distance));
            }
        }
        nearby.sort(Comparator.comparingDouble(Nearby::distanceSquared));
        int checks = 0;
        for (Nearby near : nearby) {
            Observer observer = near.observer();
            Mob body = observer.body();
            if (search.tried.contains(body.getId()) || !Threats.hostile(target, body)) {
                continue;
            }
            double radius = observer.vision().radius(body, target);
            if (near.distanceSquared() > radius * radius) {
                continue;
            }
            // Leave the remaining observers for the next round only if one is eligible.
            if (checks == MAX_CHECKS) {
                return checks;
            }
            checks++;
            if (body.hasLineOfSight(target)) {
                remember(level, target);
                break;
            }
            search.tried.add(body.getId());
        }
        search.tried.clear();
        return checks;
    }

    public boolean report(Mob observer, Mob target) {
        if (!(observer.level() instanceof ServerLevel level)
            || !level.getServer().isSameThread()
            || !member(observer)
            || !Threats.hostile(target, observer)
            || !sees(observer, target)) {
            return false;
        }
        remember(level, target);
        return true;
    }

    private void remember(ServerLevel level, Mob target) {
        Key key = new Key(level.dimension(), target.getUUID());
        spots.remove(key);
        spots.put(key, new Spot(target.getUUID(), target.getId(), level.dimension(), target.position(),
            level.getGameTime()));
        while (spots.size() > FolkwaysVanillaConfig.maxSpottedTargets()) {
            spots.remove(spots.keySet().iterator().next());
        }
    }

    public Optional<Mob> resolve(Spot spot, Mob defender) {
        if (!(defender.level() instanceof ServerLevel level)
            || !spot.dimension().equals(level.dimension())
            || level.getGameTime() - spot.tick() >= FolkwaysVanillaConfig.spottedTargetTtl()
            || level.getGameTime() < spot.tick()
            || !(level.getEntity(spot.target()) instanceof Mob target)
            || target.getId() != spot.entityId()
            || !Threats.hostile(target, defender)
            || target.position().distanceToSqr(spot.position()) > 4) {
            return Optional.empty();
        }
        return Optional.of(target);
    }

    public Optional<Spot> get(Mob defender, UUID target) {
        Spot spot = spots.get(new Key(defender.level().dimension(), target));
        return spot != null && resolve(spot, defender).isPresent() ? Optional.of(spot) : Optional.empty();
    }

    public static double dangerRange(Mob body) {
        double weight = body instanceof ResidentEntity person ? person.traitWeight("flee") : 1;
        return Mth.clamp(16 * weight, 0, 32);
    }

    /** Read the last reported position without scanning the world or refreshing the report. */
    public Optional<Spot> nearest(Mob resident, double range) {
        Spot nearest = null;
        double limit = range * range;
        for (Spot spot : spots.values()) {
            double distance = resident.position().distanceToSqr(spot.position());
            if (distance <= limit && resolve(spot, resident).isPresent()) {
                nearest = spot;
                limit = distance;
            }
        }
        return Optional.ofNullable(nearest);
    }

    public List<Spot> targets(Mob defender) {
        return spots.values().stream().filter(spot -> resolve(spot, defender).isPresent())
            .sorted(Comparator.comparingDouble(spot -> defender.position().distanceToSqr(spot.position())))
            .toList();
    }

    public void tick(MinecraftServer server) {
        views.entrySet().removeIf(entry -> entry.getKey().level().getGameTime() - entry.getValue().tick() >= VIEW_INTERVAL);
        for (Map.Entry<Key, Spot> entry : new ArrayList<>(spots.entrySet())) {
            Spot spot = entry.getValue();
            ServerLevel level = server.getLevel(spot.dimension());
            boolean valid = level != null
                && level.getGameTime() - spot.tick() < FolkwaysVanillaConfig.spottedTargetTtl()
                && level.getEntity(spot.target()) instanceof Mob target
                && target.isAlive() && !target.isRemoved()
                && colony.view(level).residents().stream()
                .map(resident -> level.getEntity(resident.id()))
                .filter(Mob.class::isInstance).map(Mob.class::cast)
                .anyMatch(observer -> Threats.hostile(target, observer));
            if (!valid) {
                spots.remove(entry.getKey());
            }
        }
    }

    public List<FireControl.Contact> contacts(MinecraftServer server) {
        tick(server);
        List<FireControl.Contact> contacts = new ArrayList<>();
        for (Spot spot : spots.values()) {
            ServerLevel level = server.getLevel(spot.dimension());
            if (level != null && level.getEntity(spot.target()) instanceof Mob target
                && target.getId() == spot.entityId() && target.position().distanceToSqr(spot.position()) <= 4) {
                contacts.add(new FireControl.Contact(spot, target.getHealth(), 1, 0));
            }
        }
        return List.copyOf(contacts);
    }

    public void clear() {
        spots.clear();
        searches.clear();
        watches.clear();
        views.clear();
    }
}
