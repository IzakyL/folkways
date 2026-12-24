package io.github.izakyl.folkways.vanilla.person.living;

import io.github.izakyl.folkways.core.base.PlatformIds;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.colony.api.ColonyView;
import io.github.izakyl.folkways.core.colony.charter.Charters;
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
import io.github.izakyl.folkways.core.world.api.Footing;
import io.github.izakyl.folkways.core.world.api.Stances;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import io.github.izakyl.folkways.core.world.api.WorldSpaces;
import io.github.izakyl.folkways.vanilla.combat.ThreatMap;
import io.github.izakyl.folkways.vanilla.pasture.PastureBounds;
import io.github.izakyl.folkways.vanilla.person.ResidentEntity;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.animal.Cat;
import net.minecraft.world.entity.animal.Parrot;
import net.minecraft.world.entity.animal.Wolf;

// Reservations live only while actions do. Cancellation and unloading release reservations.
final class Leisure {
    static final ResourceLocation URGE = PlatformIds.of("folkways_vanilla", "leisure");
    private final Colony colony;
    private final LivingPresence living;
    private final Map<UUID, Session> sessions = new HashMap<>();
    private final Map<UUID, UUID> pets = new HashMap<>();
    private final Map<WorldPos, UUID> positions = new HashMap<>();
    private final Map<UUID, Long> nextTry = new HashMap<>();

    Leisure(Colony colony, LivingPresence living) { this.colony = colony; this.living = living; }

    Optional<Urge> urge(Worker who, ColonyView view) {
        UUID id = who.resident().id();
        Session active = sessions.get(id);
        if (active != null) {
            if (active.cancelled
                    || (!active.restBreak && busyWithImmigration(who, view.level()))
                    || unsafe(who, true)
                    || view.level().getGameTime() > active.expires) {
                cancel(id); return Optional.empty();
            }
            boolean restBreak = active.restBreak;
            return Optional.of(new Urge(URGE, restBreak ? Urge.SPARE : Urge.IDLE, false,
                () -> new Activity(id, active, view.level()), restBreak ? Urge.Priority.ORDINARY : Urge.Priority.IDLE));
        }
        long now = view.level().getGameTime();
        Mood mood = living.mood(id);
        boolean restBreak = mood.leisure < 20 && now >= mood.nextBreak;
        if ((!restBreak && busyWithImmigration(who, view.level()))
                || now < nextTry.getOrDefault(id, 0L) || unsafe(who, false)) {
            return Optional.empty();
        }
        return Optional.of(new Urge(URGE, restBreak ? Urge.SPARE : Urge.IDLE, false,
            () -> choose(who, view, restBreak), restBreak ? Urge.Priority.ORDINARY : Urge.Priority.IDLE));
    }

    private boolean busyWithImmigration(Worker who, ServerLevel level) {
        return who.body() instanceof ResidentEntity resident && LivingPlatform.busyWithImmigration(level, colony, resident);
    }

    private boolean unsafe(Worker who, boolean underway) {
        if (who.body().getLastHurtByMob() != null
                && who.body().tickCount - who.body().getLastHurtByMobTimestamp() < 200) { return true; }
        // Stagger ongoing checks; a newly offered activity always checks immediately.
        if (underway && (who.body().tickCount + who.body().getId()) % 20 != 0) { return false; }
        return ThreatMap.of(colony).nearest(who.body(), 10).isPresent();
    }

    static int firstActivity(ServerLevel level) {
        return level.random.nextInt(2);
    }

    private Node choose(Worker who, ColonyView view, boolean restBreak) {
        ServerLevel level = view.level();
        UUID id = who.resident().id();
        // The urge may have been offered before an activity was selected.
        if (sessions.containsKey(id)) { return new Activity(id, sessions.get(id), level); }
        long now = level.getGameTime();
        BlockPos from = WorldSpaces.at(who.body()).block(level);
        // Leisure never opens a pen: whoever is outside stays out, and whoever work left inside strolls there.
        PastureBounds pastures = PastureBounds.of(colony, view);
        Session selected = null;
        int first = firstActivity(level);
        for (int offset = 0; offset < 2 && selected == null; offset++) {
            int kind = (first + offset) % 2;
            if (kind == 0) {
                for (TamableAnimal pet : level.getEntitiesOfClass(TamableAnimal.class,
                        who.body().getBoundingBox().inflate(10), pet -> pet instanceof Cat || pet instanceof Wolf || pet instanceof Parrot)) {
                    boolean memberPet = pet.isTame() && pet.getOwnerUUID() != null
                        && Charters.member(level.getServer(), colony, pet.getOwnerUUID());
                    boolean colonyPet = !pet.isTame() && ColonyPets.belongsTo(pet, colony);
                    if ((!memberPet && !colonyPet) || !pet.isAlive() || pet.getTarget() != null
                            || pet.getHealth() < pet.getMaxHealth() || pets.containsKey(pet.getUUID())
                            || pet.isPassenger()) { continue; }
                    BlockPos at = beside(level, WorldSpaces.at(pet).block(level));
                    if (at == null || pastures.crossed(from, at)) { continue; }
                    selected = new Session("petting", 400, 20, pet.getUUID(), at, now + 800, restBreak);
                    pets.put(pet.getUUID(), id);
                    break;
                }
            } else {
                BlockPos at = walkTo(level, from, pastures);
                if (at != null) {
                    boolean garden = !level.getBlockState(at.below()).isAir()
                        && BlockPos.betweenClosedStream(at.offset(-2, 0, -2), at.offset(2, 1, 2))
                            .anyMatch(pos -> level.getBlockState(pos).is(BlockTags.FLOWERS));
                    selected = new Session(garden ? "relaxing" : "strolling", 400, garden ? 15 : 8,
                        null, at, now + 1000, restBreak);
                }
            }
        }
        if (selected == null) {
            selected = new Session("relaxing", 300, 10, null, from, now + 600, restBreak);
        }
        positions.put(WorldPos.of(level, selected.at), id);
        sessions.put(id, selected);
        return new Activity(id, selected, level);
    }

    private static BlockPos beside(ServerLevel level, BlockPos at) {
        for (Direction side : Direction.Plane.HORIZONTAL) {
            BlockPos feet = at.relative(side);
            if (level.isLoaded(feet) && Footing.withFeetAt(level, feet) && level.getFluidState(feet).isEmpty()) { return feet; }
        }
        return null;
    }

    private static BlockPos walkTo(ServerLevel level, BlockPos from, PastureBounds pastures) {
        for (int i = 0; i < 12; i++) {
            BlockPos at = from.offset(level.random.nextInt(13) - 6, level.random.nextInt(3) - 1, level.random.nextInt(13) - 6);
            if (level.isLoaded(at) && Footing.withFeetAt(level, at) && level.getFluidState(at).isEmpty()
                    && !pastures.crossed(from, at)) { return at; }
        }
        return null;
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
                .effort(WorkEffort.NONE).pace(0.75).doing(PlatformIds.of("folkways_vanilla", session.kind))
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
