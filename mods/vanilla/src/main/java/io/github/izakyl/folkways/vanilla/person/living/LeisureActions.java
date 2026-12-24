package io.github.izakyl.folkways.vanilla.person.living;

import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.colony.api.ColonyView;
import io.github.izakyl.folkways.core.colony.charter.Charters;
import io.github.izakyl.folkways.core.world.api.Footing;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import io.github.izakyl.folkways.core.world.api.WorldSpaces;
import io.github.izakyl.folkways.vanilla.pasture.PastureBounds;
import io.github.izakyl.folkways.core.work.api.Worker;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.animal.Cat;
import net.minecraft.world.entity.animal.Parrot;
import net.minecraft.world.entity.animal.Wolf;

/**
 * The leisure actions a resident may choose in a leisure slot, kept as an open registry so new actions can be
 * added without changing the schedule or the mood pipeline.
 *
 * <p>Every registered action is a leisure action ({@link io.github.izakyl.folkways.core.schedule.api.ScheduleKind#LEISURE}):
 * it is only offered in a leisure slot (or in a world that keeps no day clock), and its node holds the resident
 * at the chosen stance, plays the action's motion and restores recreation through {@link Mood#enjoyed}. Actions
 * that need a facility, such as going to a recreation facility or taking part in a recreation activity, register
 * here like the built-in petting and strolling actions: query the colony through {@link Choice#colony()} or
 * {@link Choice#view()}, pick a standable spot, and return a {@link Plan}.
 */
public final class LeisureActions {

    public static final ResourceLocation PETTING = id("petting");
    public static final ResourceLocation STROLLING = id("strolling");
    public static final ResourceLocation RELAXING = id("relaxing");

    private static final Object LOCK = new Object();
    private static final List<Entry> ENTRIES = new ArrayList<>();
    private static final Map<ResourceLocation, Entry> BY_ID = new HashMap<>();

    private record Entry(ResourceLocation id, Provider provider, boolean fallback) { }

    static {
        register(PETTING, new Petting(), false);
        register(STROLLING, new Strolling(), false);
        register(RELAXING, new Relaxing(), true);
    }

    /**
     * What one leisure action offers: where the resident goes, how long it lasts, how much recreation it restores
     * while it runs, and an optional pet it keeps occupied. A future recreation action can use the same plan for
     * going to a facility (the node's approach walks the resident there) or for doing an activity at a facility.
     */
    public record Plan(String kind, BlockPos at, int duration, double recovery, UUID pet, long expires) {
        public Plan {
            Objects.requireNonNull(kind, "kind");
            Objects.requireNonNull(at, "at");
            if (duration <= 0 || recovery < 0) {
                throw new IllegalArgumentException("a leisure action needs a duration and a non-negative recovery");
            }
        }
    }

    /** One selected action from the registry. */
    public record Chosen(ResourceLocation action, Plan plan) {
        public Chosen {
            Objects.requireNonNull(action, "action");
            Objects.requireNonNull(plan, "plan");
        }
    }

    /** A source of leisure actions: returning empty lets the next registered action be tried. */
    public interface Provider {
        Optional<Plan> choose(Choice choice);
    }

    /**
     * Everything an action needs to decide whether it can be offered. Providers outside this package only need
     * the public getters and the standable-spot checks; reservations are exposed so two residents do not pick the
     * same pet or place in the same pass.
     */
    public static final class Choice {
        private final ServerLevel level;
        private final Colony colony;
        private final ColonyView view;
        private final Worker who;
        private final UUID resident;
        private final long now;
        private final boolean unsafe;
        private final Set<UUID> reservedPets;
        private final Set<WorldPos> reservedPlaces;
        private final PastureBounds pastures;

        Choice(ServerLevel level, Colony colony, ColonyView view, Worker who, UUID resident, long now,
                boolean unsafe, Set<UUID> reservedPets, Set<WorldPos> reservedPlaces) {
            this.level = level;
            this.colony = colony;
            this.view = view;
            this.who = who;
            this.resident = resident;
            this.now = now;
            this.unsafe = unsafe;
            this.reservedPets = reservedPets;
            this.reservedPlaces = reservedPlaces;
            this.pastures = PastureBounds.of(colony, view);
        }

        public ServerLevel level() { return level; }
        public Colony colony() { return colony; }
        public ColonyView view() { return view; }
        public Worker who() { return who; }
        public UUID resident() { return resident; }
        public long now() { return now; }
        public boolean unsafe() { return unsafe; }

        public BlockPos feet() {
            return WorldSpaces.at(who.body()).block(level);
        }

        public boolean petReserved(UUID pet) {
            return reservedPets.contains(pet);
        }

        public boolean placeReserved(BlockPos at) {
            return reservedPlaces.contains(WorldPos.of(level, at));
        }

        /**
         * Whether the straight way from the resident's feet to a cell goes into, out of or through a pasture:
         * leisure never opens a pen; whoever is outside stays out, and whoever work left inside stays there.
         */
        public boolean crossesPasture(BlockPos at) {
            return pastures.crossed(feet(), at);
        }

        /** A free standable cell beside a block or entity, or null when there is none. */
        public BlockPos beside(BlockPos at) {
            for (Direction side : Direction.Plane.HORIZONTAL) {
                BlockPos feet = at.relative(side);
                if (level.isLoaded(feet) && Footing.withFeetAt(level, feet) && level.getFluidState(feet).isEmpty()) {
                    return feet;
                }
            }
            return null;
        }

        /** A random standable cell within the radius, or null when none is found. */
        public BlockPos walkableNear(BlockPos from, int radius) {
            int span = radius * 2 + 1;
            for (int i = 0; i < 12; i++) {
                BlockPos at = from.offset(level.random.nextInt(span) - radius, level.random.nextInt(3) - 1,
                    level.random.nextInt(span) - radius);
                if (level.isLoaded(at) && Footing.withFeetAt(level, at) && level.getFluidState(at).isEmpty()
                        && !pastures.crossed(from, at)) {
                    return at;
                }
            }
            return null;
        }
    }

    private LeisureActions() { }

    /** Registers a new leisure action; it joins the choices a leisure slot draws from. */
    public static void register(ResourceLocation id, Provider provider) {
        register(id, provider, false);
    }

    private static void register(ResourceLocation id, Provider provider, boolean fallback) {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(provider, "provider");
        synchronized (LOCK) {
            if (BY_ID.containsKey(id)) {
                throw new IllegalArgumentException("leisure action already registered: " + id);
            }
            Entry entry = new Entry(id, provider, fallback);
            ENTRIES.add(entry);
            BY_ID.put(id, entry);
        }
    }

    /** The actions a leisure slot chooses between, in registration order; built-ins come first. */
    public static List<ResourceLocation> selectableIds() {
        return snapshot().stream().filter(entry -> !entry.fallback()).map(Entry::id).toList();
    }

    /** Every registered leisure action, including the fallback that guarantees a leisure slot never falls through. */
    public static List<ResourceLocation> registeredIds() {
        return snapshot().stream().map(Entry::id).toList();
    }

    static int selectableCount() {
        int count = 0;
        synchronized (LOCK) {
            for (Entry entry : ENTRIES) {
                if (!entry.fallback) { count++; }
            }
        }
        return count;
    }

    private static List<Entry> snapshot() {
        synchronized (LOCK) {
            return List.copyOf(ENTRIES);
        }
    }

    /** Picks a leisure action, trying the selectable ones in a rotated order and the fallbacks when none fits. */
    static Optional<Chosen> choose(Choice choice, int first) {
        List<Entry> entries = snapshot();
        if (!choice.unsafe()) {
            List<Entry> selectable = entries.stream().filter(entry -> !entry.fallback()).toList();
            if (!selectable.isEmpty()) {
                for (int offset = 0; offset < selectable.size(); offset++) {
                    Entry entry = selectable.get(Math.floorMod(first + offset, selectable.size()));
                    Optional<Plan> plan = entry.provider().choose(choice);
                    if (plan.isPresent()) {
                        return Optional.of(new Chosen(entry.id(), plan.get()));
                    }
                }
            }
        }
        for (Entry entry : entries) {
            if (!entry.fallback()) {
                continue;
            }
            Optional<Plan> plan = entry.provider().choose(choice);
            if (plan.isPresent()) {
                return Optional.of(new Chosen(entry.id(), plan.get()));
            }
        }
        return Optional.empty();
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath("folkways_vanilla", path);
    }

    /** Visiting an eligible colony or member pet within reach. */
    private static final class Petting implements Provider {
        @Override
        public Optional<Plan> choose(Choice choice) {
            ServerLevel level = choice.level();
            for (TamableAnimal pet : level.getEntitiesOfClass(TamableAnimal.class,
                    choice.who().body().getBoundingBox().inflate(10),
                    pet -> pet instanceof Cat || pet instanceof Wolf || pet instanceof Parrot)) {
                boolean memberPet = pet.isTame() && pet.getOwnerUUID() != null
                    && Charters.member(level.getServer(), choice.colony(), pet.getOwnerUUID());
                boolean colonyPet = !pet.isTame() && ColonyPets.belongsTo(pet, choice.colony());
                if ((!memberPet && !colonyPet) || !pet.isAlive() || pet.getTarget() != null
                        || pet.getHealth() < pet.getMaxHealth() || choice.petReserved(pet.getUUID())
                        || pet.isPassenger()) {
                    continue;
                }
                BlockPos at = choice.beside(WorldSpaces.at(pet).block(level));
                if (at == null || choice.placeReserved(at) || choice.crossesPasture(at)) {
                    continue;
                }
                return Optional.of(new Plan("petting", at, 400, 20, pet.getUUID(), choice.now() + 800));
            }
            return Optional.empty();
        }
    }

    /** Strolling nearby, or relaxing among flowers for more recreation. */
    private static final class Strolling implements Provider {
        @Override
        public Optional<Plan> choose(Choice choice) {
            ServerLevel level = choice.level();
            BlockPos at = choice.walkableNear(choice.feet(), 6);
            if (at == null || choice.placeReserved(at)) {
                return Optional.empty();
            }
            boolean garden = !level.getBlockState(at.below()).isAir()
                && BlockPos.betweenClosedStream(at.offset(-2, 0, -2), at.offset(2, 1, 2))
                    .anyMatch(pos -> level.getBlockState(pos).is(BlockTags.FLOWERS));
            return Optional.of(new Plan(garden ? "relaxing" : "strolling", at, 400, garden ? 15 : 8,
                null, choice.now() + 1000));
        }
    }

    /** The always-available leisure action: resting where the resident already stands. */
    private static final class Relaxing implements Provider {
        @Override
        public Optional<Plan> choose(Choice choice) {
            return Optional.of(new Plan("relaxing", choice.feet(), 300, 10, null, choice.now() + 600));
        }
    }
}
