package io.github.izakyl.folkways.vanilla.person.living;

import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.colony.api.ColonyView;
import io.github.izakyl.folkways.core.effect.Stats;
import io.github.izakyl.folkways.core.resident.api.WorkGesture;
import io.github.izakyl.folkways.core.work.api.Ending;
import io.github.izakyl.folkways.core.work.api.Node;
import io.github.izakyl.folkways.core.work.api.NodeSpec;
import io.github.izakyl.folkways.core.work.api.Outcome;
import io.github.izakyl.folkways.core.work.api.Urge;
import io.github.izakyl.folkways.core.work.api.WorkEffort;
import io.github.izakyl.folkways.core.work.api.WorkSite;
import io.github.izakyl.folkways.core.work.api.Worker;
import io.github.izakyl.folkways.core.work.api.Workload;
import io.github.izakyl.folkways.core.world.api.Stances;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import io.github.izakyl.folkways.core.world.api.WorldSpaces;
import io.github.izakyl.folkways.vanilla.combat.ThreatMap;
import io.github.izakyl.folkways.vanilla.person.ResidentEntity;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;

// Reservations live only while actions do. Cancellation and unloading release reservations.
final class Leisure {
    static final ResourceLocation URGE = ResourceLocation.fromNamespaceAndPath("folkways_vanilla", "leisure");
    private final Colony colony;
    private final LivingPresence living;
    private final Map<UUID, Session> sessions = new HashMap<>();
    private final Map<UUID, UUID> pets = new HashMap<>();
    private final Map<WorldPos, UUID> positions = new HashMap<>();
    private final Map<UUID, Long> nextTry = new HashMap<>();

    Leisure(Colony colony, LivingPresence living) { this.colony = colony; this.living = living; }

    Optional<Urge> urge(Worker who, ColonyView view) {
        return urge(who, view, false);
    }

    /**
     * A resident on a schedule takes no short break out of work: a slot with no work left is not a pause in the
     * middle of one, so the ordinary rest break never becomes an ordinary urge.
     *
     * <p>In a leisure slot leisure is the only class of daily action on offer, and it never falls through: a
     * finished activity's retry cooldown, a threat, or an ended session still leaves a fresh leisure action to
     * take, with resting in place as the registered fallback.
     */
    Optional<Urge> urge(Worker who, ColonyView view, boolean scheduled) {
        UUID id = who.resident().id();
        Session active = sessions.get(id);
        if (active != null) {
            if (active.cancelled || unsafe(who, true)
                    || view.level().getGameTime() > active.expires) {
                cancel(id);
                if (!scheduled) { return Optional.empty(); }
            } else {
                boolean restBreak = active.restBreak && !scheduled;
                return Optional.of(new Urge(URGE, restBreak ? Urge.SPARE : Urge.IDLE, false,
                    () -> new Activity(id, active, view.level()),
                    restBreak ? Urge.Priority.ORDINARY : Urge.Priority.IDLE));
            }
        }
        long now = view.level().getGameTime();
        Mood mood = living.mood(id);
        boolean restBreak = !scheduled && mood.leisure < 20 && now >= mood.nextBreak;
        // A scheduled leisure slot never withholds its leisure action for a retry delay or a nearby threat; it
        // picks again at once, letting the registry fall back to relaxing in place when it is unsafe to roam.
        if (!scheduled && (now < nextTry.getOrDefault(id, 0L) || unsafe(who, false))) {
            return Optional.empty();
        }
        return Optional.of(new Urge(URGE, restBreak ? Urge.SPARE : Urge.IDLE, false,
            () -> choose(who, view, restBreak), restBreak ? Urge.Priority.ORDINARY : Urge.Priority.IDLE));
    }

    private boolean unsafe(Worker who, boolean underway) {
        if (who.body().getLastHurtByMob() != null
                && who.body().tickCount - who.body().getLastHurtByMobTimestamp() < 200) { return true; }
        // Stagger ongoing checks; a newly offered activity always checks immediately.
        if (underway && (who.body().tickCount + who.body().getId()) % 20 != 0) { return false; }
        return ThreatMap.of(colony).nearest(who.body(), 10).isPresent();
    }

    /** The first selectable leisure action to try; with the built-in pair this consumes one {@code nextInt(2)}. */
    static int firstActivity(ServerLevel level) {
        return level.random.nextInt(LeisureActions.selectableCount());
    }

    private Node choose(Worker who, ColonyView view, boolean restBreak) {
        ServerLevel level = view.level();
        UUID id = who.resident().id();
        // The urge may have been offered before an activity was selected.
        if (sessions.containsKey(id)) { return new Activity(id, sessions.get(id), level); }
        long now = level.getGameTime();
        boolean unsafe = unsafe(who, false);
        LeisureActions.Choice choice = new LeisureActions.Choice(level, colony, view, who, id, now, unsafe,
            Set.copyOf(pets.keySet()), Set.copyOf(positions.keySet()));
        int first = unsafe ? 0 : firstActivity(level);
        Session selected = LeisureActions.choose(choice, first)
            .map(chosen -> {
                LeisureActions.Plan plan = chosen.plan();
                return new Session(plan.kind(), plan.duration(), plan.recovery(), plan.pet(), plan.at(),
                    plan.expires(), restBreak);
            })
            .orElseGet(() -> new Session("relaxing", 300, 10, null,
                WorldSpaces.at(who.body()).block(level), now + 600, restBreak));
        if (selected.pet != null) { pets.put(selected.pet, id); }
        positions.put(WorldPos.of(level, selected.at), id);
        sessions.put(id, selected);
        return new Activity(id, selected, level);
    }


    void retain(Set<UUID> residents) {
        for (UUID id : List.copyOf(sessions.keySet())) { if (!residents.contains(id)) { cancel(id); } }
        nextTry.keySet().retainAll(residents);
    }

    void cancel(UUID id) {
        positions.values().removeIf(id::equals);
        Session session = sessions.remove(id);
        if (session == null) { return; }
        session.cancelled = true;
        if (session.pet != null) { pets.remove(session.pet); }
    }

    void clear() { sessions.clear(); pets.clear(); positions.clear(); nextTry.clear(); }

    private static final class Session {
        final String kind;
        final int duration;
        final double recovery;
        final UUID pet;
        final BlockPos at;
        final long expires;
        final boolean restBreak;
        boolean cancelled;
        Session(String kind, int duration, double recovery, UUID pet, BlockPos at, long expires, boolean restBreak) {
            this.kind = kind; this.duration = duration; this.recovery = recovery; this.pet = pet;
            this.at = at; this.expires = expires; this.restBreak = restBreak;
        }
    }

    private final class Activity implements Node, Workload.Continuous {
        final UUID resident;
        final Session session;
        final NodeSpec spec;
        int elapsed, enjoyed;
        boolean finished;
        Activity(UUID resident, Session session, ServerLevel level) {
            this.resident = resident; this.session = session;
            BlockPos at = session.at;
            spec = NodeSpec.of(UUID.randomUUID(), LivingContent.ID, WorkSite.at(level, at), Stances.at(level, at), this)
                .effort(WorkEffort.NONE).pace(0.75).doing(ResourceLocation.fromNamespaceAndPath("folkways_vanilla", session.kind))
                .gesture(new WorkGesture() {
                    @Override public void perform(LivingEntity body, int tick, BlockPos focus) {
                        if (body instanceof ResidentEntity person) {
                            person.leisureMotion(session.kind);
                            Entity target = target(level);
                            if (target != null) { person.getLookControl().setLookAt(target, 30, 30); }
                            else {
                                double angle = (tick / 80 + person.getId()) * 1.7;
                                person.getLookControl().setLookAt(person.getX() + Math.cos(angle) * 3,
                                    person.getEyeY(), person.getZ() + Math.sin(angle) * 3, 20, 20);
                            }
                        }
                    }
                    @Override public void release(LivingEntity body) {
                        if (body instanceof ResidentEntity person) { person.leisureMotion(""); }
                    }
                }).done();
        }
        Entity target(ServerLevel level) {
            return session.pet == null ? null : level.getEntity(session.pet);
        }
        @Override public NodeSpec spec() { return spec; }
        @Override public boolean holds(ServerLevel level, Worker who) {
            if (session.cancelled || level.getGameTime() > session.expires) { return false; }
            Entity target = target(level);
            if (session.pet != null && (target == null || !target.isAlive())) { return false; }
            if (++elapsed >= session.duration) { return false; }
            double recovery = session.recovery * LivingPresence.traitWeight(level, resident, "alone");
            living.assignMood(resident).enjoyed(session.kind, 1, session.duration,
                recovery * who.effects().value(Stats.LEISURE_RATE), level.getGameTime());
            enjoyed++;
            living.changed();
            return true;
        }
        @Override public Outcome commit(ServerLevel level, Worker who) { return Outcome.done(); }
        @Override public void released(ServerLevel level, Worker who, Ending how) { finish(level); }
        @Override public void ended(ServerLevel level, Ending how) { finish(level); }
        private void finish(ServerLevel level) {
            if (finished) { return; }
            finished = true;
            if (enjoyed >= session.duration / 2) {
                living.assignMood(resident).repetitions.merge(session.kind, 1, Integer::sum);
            }
            if (session.restBreak && enjoyed > 0) {
                living.assignMood(resident).nextBreak = level.getGameTime() + Mood.DAY / 2;
            }
            nextTry.put(resident, level.getGameTime() + 100 + level.random.nextInt(100));
            if (sessions.get(resident) == session) { cancel(resident); }
            living.changed();
        }
    }
}
