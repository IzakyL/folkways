package io.github.izakyl.folkways.vanilla.patrol;

import io.github.izakyl.folkways.core.base.PlatformIds;
import io.github.izakyl.folkways.core.base.GameRuntime;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.resident.api.Bodies;
import io.github.izakyl.folkways.core.resident.api.Body;
import io.github.izakyl.folkways.core.work.api.Node;
import io.github.izakyl.folkways.core.work.api.NodeSpec;
import io.github.izakyl.folkways.core.work.api.Outcome;
import io.github.izakyl.folkways.core.world.api.Stances;
import io.github.izakyl.folkways.core.work.api.Disposition;
import io.github.izakyl.folkways.core.work.api.Readiness;
import io.github.izakyl.folkways.core.work.api.Urge;
import io.github.izakyl.folkways.core.work.api.WorkSite;
import io.github.izakyl.folkways.core.work.api.Worker;
import io.github.izakyl.folkways.core.work.api.Workload;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import io.github.izakyl.folkways.core.world.api.WorldSpaces;
import io.github.izakyl.folkways.vanilla.FolkwaysVanillaConfig;
import io.github.izakyl.folkways.core.combat.api.DefenseControl;
import io.github.izakyl.folkways.core.combat.api.SpottedTargets.Spot;
import io.github.izakyl.folkways.vanilla.combat.ThreatMap;
import io.github.izakyl.folkways.vanilla.combat.Threats;
import io.github.izakyl.folkways.core.combat.api.GroupMotion;
import io.github.izakyl.folkways.vanilla.combat.weapon.PatrolSupplies;
import io.github.izakyl.folkways.vanilla.combat.weapon.ResidentWeapons;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;

/** Drawn-route ownership stays in patrol; only the shared planner decides group destinations. */
final class PatrolTeams {
    // Give up after ten seconds without a sight report or progress toward the foe (closing distance or damage).
    private static final int PURSUIT_TIMEOUT = 200;
    private static final int PURSUIT_LIMIT = 600;

    private static final class Pursuit {
        private final Mob target;
        private final long startedAt;
        private long seenAt;
        private long progressAt;
        private double distance;
        private float health;

        private Pursuit(Mob target, Mob observer, long now) {
            this.target = target;
            startedAt = seenAt = progressAt = now;
            distance = observer.distanceTo(target);
            health = target.getHealth();
        }
    }

    private static final class Team {
        private final UUID id = UUID.randomUUID();
        private List<Stop> stops;
        private int stop;
        private int direction = 1;
        private GroupMotion motion;
        private Set<UUID> roster = Set.of();
        private boolean planningFailed;
        private UUID foe;
        private Pursuit pursuit;
        private Response response;
        private GroupMotion diversion;
        private long generation;
        private String status = "assembling";
    }

    private record Response(UUID target, long until, Set<UUID> members) {
    }

    private final Colony colony;
    private final PatrolPresence presence;
    private final Map<UUID, Team> teams = new LinkedHashMap<>();

    PatrolTeams(Colony colony, PatrolPresence presence) {
        this.colony = colony;
        this.presence = presence;
    }

    private List<Body> bodies(MinecraftServer server, UUID route) {
        List<Body> bodies = new ArrayList<>();
        for (UUID member : PatrolStaffing.of(colony).members(route)) {
            for (ServerLevel level : server.getAllLevels()) {
                if (level.getEntity(member) != null) {
                    Bodies.of(level.getEntity(member)).ifPresent(bodies::add);
                }
            }
        }
        return List.copyOf(bodies);
    }

    void tick(MinecraftServer server, Map<UUID, List<Stop>> routes) {
        PatrolStaffing staffing = PatrolStaffing.of(colony);
        teams.keySet().removeIf(route -> !routes.containsKey(route) || !staffing.configured(route));
        for (Map.Entry<UUID, List<Stop>> route : routes.entrySet()) {
            UUID id = route.getKey();
            if (!staffing.configured(id)) {
                continue;
            }
            Team team = teams.computeIfAbsent(id, ignored -> new Team());
            if (!route.getValue().equals(team.stops)) {
                team.stops = route.getValue();
                team.stop = Math.min(team.stop, team.stops.size() - 1);
                team.motion = null;
                team.planningFailed = false;
            }
            List<Body> bodies = bodies(server, id);
            if (team.response != null && !responseValid(team, server.overworld().getGameTime())) {
                team.response = null;
                team.diversion = null;
                team.foe = null;
                team.generation++;
            }
            if (team.response == null && team.pursuit != null
                && !pursuing(team, bodies, server.overworld().getGameTime())) {
                team.pursuit = null;
                team.foe = null;
            }
            if (bodies.isEmpty()) {
                team.status = "waiting";
                continue;
            }
            Set<UUID> roster = Set.copyOf(bodies.stream().map(Body::id).toList());
            if (!roster.equals(team.roster)) {
                team.planningFailed = false;
                team.roster = roster;
            }
            if (team.motion == null) {
                if (team.planningFailed) {
                    continue;
                }
                try {
                    team.motion = new GroupMotion(this::validate, bodies, team.stops.get(team.stop).at());
                    team.generation++;
                } catch (IllegalArgumentException unavailable) {
                    team.status = "blocked";
                    team.planningFailed = true;
                    continue;
                }
            }
            long now = server.overworld().getGameTime();
            // Keep the route formation intact while only the responders move toward the call.
            List<Body> moving = team.response == null ? bodies : bodies.stream()
                .filter(body -> team.response.members().contains(body.id())).toList();
            boolean danger = moving.stream().anyMatch(body -> body.mob().getHealth() <= body.mob().getMaxHealth() * .35
                || PatrolSupplies.of(colony).underway(body.id()));
            Map<UUID, WorldPos> old = team.motion.destinations();
            team.motion.tick(bodies, team.foe != null, danger);
            if (team.diversion != null) {
                Map<UUID, WorldPos> previous = team.diversion.destinations();
                team.diversion.tick(moving, false, danger);
                if (!previous.equals(team.diversion.destinations())) {
                    team.generation++;
                }
            }
            if (!old.equals(team.motion.destinations())) {
                team.generation++;
            }
            team.status = team.motion.phase().name().toLowerCase(Locale.ROOT);
            if (team.response == null && team.motion.arrived()) {
                ServerLevel level = (ServerLevel) bodies.get(0).mob().level();
                for (Body body : bodies) {
                    Wards.ward(level, team.stops.get(team.stop).at().block(level),
                        now + Math.round(FolkwaysVanillaConfig.patrolWardTicks()
                            * body.effects().value(PatrolContent.WARD_DURATION)),
                        FolkwaysVanillaConfig.patrolWardRadius()
                            + (int) body.effects().value(PatrolContent.WARD_RADIUS),
                        (int) body.effects().value(PatrolContent.COMFORT));
                    presence.watched(body.id(), now);
                }
                if (team.stops.size() > 1) {
                    if (team.stop == team.stops.size() - 1) {
                        team.direction = -1;
                    } else if (team.stop == 0) {
                        team.direction = 1;
                    }
                    team.stop += team.direction;
                    team.motion = null;
                }
            }
        }
    }

    private boolean pursuing(Team team, List<Body> bodies, long now) {
        Pursuit pursuit = team.pursuit;
        Mob target = pursuit.target;
        List<Mob> defenders = bodies.stream().filter(body -> PatrolContent.defender(colony, body.id()))
            .filter(body -> team(body.id()).orElse(null) == team)
            .map(Body::mob).filter(body -> body.level() == target.level() && Threats.hostile(target, body))
            .toList();
        if (defenders.isEmpty()) {
            return false;
        }
        ThreatMap spots = ThreatMap.of(colony);
        if (defenders.stream().anyMatch(body -> spots.report(body, target)
            || spots.get(body, target.getUUID()).isPresent())) {
            pursuit.seenAt = now;
        }
        double distance = defenders.stream().mapToDouble(body -> body.distanceTo(target)).min().orElseThrow();
        if (distance < pursuit.distance || target.getHealth() < pursuit.health) {
            pursuit.progressAt = now;
        }
        pursuit.distance = Math.min(pursuit.distance, distance);
        pursuit.health = target.getHealth();
        return now - pursuit.startedAt < PURSUIT_LIMIT
            && now - pursuit.seenAt < PURSUIT_TIMEOUT && now - pursuit.progressAt < PURSUIT_TIMEOUT;
    }

    private void validate(Body body, WorldPos at) {
        if (!body.mob().isAlive() || body.mob().isRemoved() || !at.in(body.mob().level())
            || !body.mob().level().hasChunkAt(at.block(body.mob().level()))) {
            throw new IllegalArgumentException("unavailable patrol team destination");
        }
    }

    boolean member(UUID resident) {
        return team(resident).isPresent();
    }

    private Optional<Team> team(UUID resident) {
        DefenseControl control = DefenseControl.of(colony);
        if (control.current(resident).isPresent() || control.reserved(resident) || control.squadStandby(resident)) {
            return Optional.empty();
        }
        return PatrolStaffing.of(colony).targetOf(resident).map(teams::get);
    }

    Optional<Mob> foe(Worker worker) {
        return team(worker.resident().id()).filter(team -> team.foe != null
            && (team.response == null || responding(team, worker.resident().id(), worker.body().level().getGameTime())))
            .flatMap(team -> {
                Mob body = worker.body();
                // A moving foe can invalidate its old spot before the next observation has been published.
                if (team.pursuit != null && ThreatMap.of(colony).report(body, team.pursuit.target)) {
                    return Optional.of(team.pursuit.target);
                }
                return ThreatMap.of(colony).get(body, team.foe)
                    .flatMap(spot -> ThreatMap.of(colony).resolve(spot, body));
            });
    }

    void engaging(Worker worker, Mob target) {
        team(worker.resident().id()).ifPresent(team -> {
            if (team.response == null && team.pursuit == null) {
                team.foe = target.getUUID();
                team.pursuit = new Pursuit(target, worker.body(), worker.body().level().getGameTime());
            }
        });
    }

    record Responder(UUID id, double distance, BooleanSupplier accept) {
    }

    List<Responder> responders(Mob sentry, Mob target, Spot spot, Predicate<UUID> availableMember) {
        List<Responder> responders = new ArrayList<>();
        long now = sentry.level().getGameTime();
        double radius = FolkwaysVanillaConfig.sentryCallRadius();
        for (UUID route : teams.keySet().stream().sorted().toList()) {
            Team team = teams.get(route);
            List<Body> bodies = bodies(sentry.getServer(), route).stream()
                .filter(body -> PatrolContent.defender(colony, body.id())).toList();
            if (bodies.isEmpty() || team.foe != null || team.motion == null
                || PatrolStaffing.of(colony).positions(route).stream()
                    .filter(position -> position.status().equals("controlled"))
                    .flatMap(position -> position.member().stream())
                    .anyMatch(member -> PatrolContent.defender(colony, member))
                || bodies.stream().anyMatch(body -> !availableMember.test(body.id())
                    || body.mob().level() != sentry.level()
                    || body.mob().getHealth() <= body.mob().getMaxHealth() * .35
                    || body.mob().distanceToSqr(sentry) > radius * radius)) {
                continue;
            }
            double distance = bodies.stream().mapToDouble(body -> body.mob().distanceToSqr(sentry))
                .min().orElseThrow();
            responders.add(new Responder(route, distance, () -> {
                try {
                    WorldPos destination = WorldPos.of(sentry.level(), BlockPos.containing(spot.position()));
                    team.diversion = new GroupMotion(this::validate, bodies, destination);
                } catch (IllegalArgumentException unavailable) {
                    return false;
                }
                team.foe = target.getUUID();
                team.response = new Response(target.getUUID(), now + FolkwaysVanillaConfig.sentryCallTicks(),
                    new HashSet<>(bodies.stream().map(Body::id).toList()));
                team.generation++;
                return true;
            }));
        }
        return List.copyOf(responders);
    }

    int responding(UUID target, long now) {
        return (int) teams.values().stream()
            .filter(team -> target.equals(team.foe) && responseValid(team, now)).count();
    }

    boolean responding(UUID resident) {
        return team(resident).filter(team -> responding(team, resident,
            GameRuntime.currentServer().overworld().getGameTime())).isPresent();
    }

    private boolean responding(Team team, UUID resident, long now) {
        return responseValid(team, now) && team.response.members().contains(resident);
    }

    private boolean responseValid(Team team, long now) {
        Response response = team.response;
        if (response == null || now >= response.until()) {
            return false;
        }
        // Preserve the response identity captured by the remaining members' attack permissions.
        response.members().removeIf(member -> !PatrolContent.defender(colony, member));
        return response.members().stream().allMatch(member -> team(member).orElse(null) == team)
            && response.members().stream().anyMatch(member -> {
                for (ServerLevel level : GameRuntime.currentServer().getAllLevels()) {
                    if (level.getEntity(member) instanceof Mob body
                        && ThreatMap.of(colony).get(body, response.target()).isPresent()) {
                        return true;
                    }
                }
                return false;
            });
    }

    BooleanSupplier permission(Worker worker, Mob target) {
        Team team = team(worker.resident().id()).orElse(null);
        if (team == null) {
            return () -> true;
        }
        Response response = team.response;
        return () -> PatrolContent.defender(colony, worker.resident().id())
            && team(worker.resident().id()).orElse(null) == team
            && (response == null ? team.response == null
                && (insideLeash(team, worker, target)
                    || team.pursuit != null && team.pursuit.target == target
                    || attacking(team, worker, target))
                : team.response == response && response.target().equals(target.getUUID())
                && responding(team, worker.resident().id(), worker.body().level().getGameTime()));
    }

    private boolean attacking(Team team, Worker worker, Mob target) {
        if (target.getTarget() != null && team.roster.contains(target.getTarget().getUUID())) return true;
        if (!(worker.body().level() instanceof ServerLevel level)) return false;
        return team.roster.stream().anyMatch(id -> level.getEntity(id) instanceof Mob member
            && member.getLastHurtByMob() == target && member.tickCount - member.getLastHurtByMobTimestamp() <= 100);
    }

    private boolean insideLeash(Team team, Worker worker, Mob target) {
        return team.motion != null && WorldSpaces.world(worker.body().level(), team.motion.anchor())
            .filter(at -> at.distanceToSqr(target.position()) <= 12 * 12).isPresent();
    }

    void retry(UUID route) {
        Team team = teams.get(route);
        if (team != null) {
            team.motion = null;
            team.planningFailed = false;
            team.diversion = null;
            team.response = null;
            team.foe = null;
            team.pursuit = null;
            team.generation++;
        }
    }

    String status(UUID route) {
        Team team = teams.get(route);
        return team == null ? "waiting" : team.status;
    }

    int stop(UUID route) {
        Team team = teams.get(route);
        return team == null ? 0 : team.stop;
    }

    List<Urge> urges(Worker worker) {
        Optional<Team> found = team(worker.resident().id());
        if (found.isEmpty() || found.get().motion == null) {
            return List.of();
        }
        Team team = found.get();
        UUID resident = worker.resident().id();
        if (PatrolSupplies.of(colony).underway(resident)
            || team.response != null && (!team.response.members().contains(resident)
                || !PatrolContent.defender(colony, resident))) {
            return List.of();
        }
        GroupMotion motion = team.diversion == null ? team.motion : team.diversion;
        if (motion.phase() == GroupMotion.Phase.BLOCKED || motion.phase() == GroupMotion.Phase.WAITING) {
            return List.of();
        }
        WorldPos at = motion.destinations().get(resident);
        if (at == null) {
            return List.of();
        }
        long generation = team.generation;
        ResourceLocation intent = PlatformIds.of("folkways_vanilla",
            "patrol_team/" + team.id + "/" + resident + "/" + generation);
        return List.of(new Urge(intent, 1.5, true, () -> new Node() {
            private final NodeSpec spec = NodeSpec.of(UUID.randomUUID(), PatrolContent.ID,
                new WorkSite.AtBlock(at), Stances.at(at), (Workload.Continuous) (level, who) -> readiness(level).isReady())
                .vocation(PatrolContent.trade()).doing(PatrolContent.PATROLLING).done();

            @Override
            public NodeSpec spec() {
                return spec;
            }

            @Override
            public Optional<ItemStack> heldPresentation(Worker worker) {
                return ResidentWeapons.presentation(worker, null);
            }

            @Override
            public boolean mountedWork() {
                return true;
            }

            @Override
            public boolean directTravel() {
                return true;
            }

            @Override
            public boolean staysAtWorkSite() {
                return true;
            }

            @Override
            public Readiness readiness(ServerLevel level) {
                return Readiness.of(team.generation == generation && team(resident).orElse(null) == team);
            }

            @Override
            public Outcome commit(ServerLevel level, Worker who) {
                return Outcome.done();
            }
        }).withPreemption(Disposition.END));
    }
}
