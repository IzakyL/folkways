package io.github.izakyl.folkways.core.facility.api;

import io.github.izakyl.folkways.core.base.PlatformIds;
import io.github.izakyl.folkways.core.base.persist.Reader;
import io.github.izakyl.folkways.core.base.persist.Writer;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.resident.api.WorkRule;
import io.github.izakyl.folkways.core.resident.api.WorkingHours;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.function.UnaryOperator;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;

/**
 * How residents live and work, set for the colony, a group or one resident. Each setting is taken from the nearest
 * level that sets it, so a level holds only what departs from the one above. A resident's own work rules are kept with
 * the resident, in its licences; which facilities it may use is in {@link Operators}.
 */
public final class ResidentSettings {
    public static final ResourceLocation ID =
        PlatformIds.of("folkways_core", "resident_settings");

    private static final Map<Colony, Cached> CACHE = new WeakHashMap<>();
    private static final List<BiConsumer<Colony, UUID>> EQUIPMENT = new CopyOnWriteArrayList<>();

    private record Cached(long revision, long groupRevision, ResidentSettings settings) {
    }

    /** What one level sets. An equipment choice may be no profile at all, which differs from following. */
    public record Level(Optional<Optional<UUID>> equipment, Optional<WorkingHours> hours, Optional<Boolean> engage,
                        Map<ResourceLocation, WorkRule> work) {
        public static final Level FOLLOW = new Level(Optional.empty(), Optional.empty(), Optional.empty(), Map.of());

        public Level {
            if (hours.filter(WorkingHours.INHERIT::equals).isPresent()) {
                throw new IllegalArgumentException("a level follows by setting no hours");
            }
            Map<ResourceLocation, WorkRule> set = new HashMap<>(work);
            set.values().removeIf(WorkRule::follows);
            work = Map.copyOf(set);
        }

        public Level equipment(Optional<Optional<UUID>> chosen) {
            return new Level(chosen, hours, engage, work);
        }

        public Level hours(Optional<WorkingHours> chosen) {
            return new Level(equipment, chosen, engage, work);
        }

        public Level engage(Optional<Boolean> chosen) {
            return new Level(equipment, hours, chosen, work);
        }

        public Level work(ResourceLocation vocation, WorkRule rule) {
            Map<ResourceLocation, WorkRule> next = new HashMap<>(work);
            next.put(vocation, rule);
            return new Level(equipment, hours, engage, next);
        }
    }

    private final Map<UUID, Level> levels;
    private final ResidentGroups groups;

    ResidentSettings(Map<UUID, Level> levels, ResidentGroups groups) {
        this.levels = Map.copyOf(levels);
        this.groups = groups;
    }

    public static synchronized ResidentSettings read(Colony colony) {
        long revision = colony.keptRevision(ID);
        long groupRevision = colony.keptRevision(ResidentGroups.ID);
        Cached cached = CACHE.get(colony);
        if (cached != null && cached.revision == revision && cached.groupRevision == groupRevision) {
            return cached.settings;
        }
        ResidentSettings settings = new ResidentSettings(load(colony.kept(ID)), ResidentGroups.read(colony));
        CACHE.put(colony, new Cached(revision, groupRevision, settings));
        return settings;
    }

    Map<UUID, Level> levels() {
        return levels;
    }

    public Level own(UUID scope) {
        return levels.getOrDefault(scope, Level.FOLLOW);
    }

    public Inherited<Optional<UUID>> equipment(UUID scope) {
        return nearest(scope, Level::equipment, Optional.empty());
    }

    public Inherited<WorkingHours> hours(UUID scope) {
        return nearest(scope, Level::hours, WorkingHours.FLEXIBLE);
    }

    /** Whether a resident of any kind is within its working hours now. */
    public boolean onDuty(ServerLevel level, UUID resident) {
        return hours(resident).value().onDuty(WorkingHours.clocked(level), level.getDayTime());
    }

    /** Whether to fight the threats reported to the colony, rather than keep away from them. */
    public Inherited<Boolean> engage(UUID scope) {
        return nearest(scope, Level::engage, true);
    }

    /** What the levels from this one up set about a vocation; the vocation's own defaults fill what they leave open. */
    public WorkRule work(UUID scope, ResourceLocation vocation) {
        return new WorkRule(
            groups.nearest(scope, at -> own(at).work.getOrDefault(vocation, WorkRule.FOLLOW).allowed().orElse(null))
                .map(Inherited::value),
            groups.nearest(scope, at -> own(at).work.getOrDefault(vocation, WorkRule.FOLLOW).priority().orElse(null))
                .map(Inherited::value));
    }

    private <T> Inherited<T> nearest(UUID scope, Function<Level, Optional<T>> setting, T otherwise) {
        return groups.nearest(scope, at -> setting.apply(own(at)).orElse(null))
            .orElseGet(() -> new Inherited<>(otherwise, GroupTree.COLONY));
    }

    /** Changes what one level sets; false when there is no such level. */
    public static boolean edit(Colony colony, UUID scope, UnaryOperator<Level> change) {
        if (!Operators.settable(colony, scope, false)) {
            return false;
        }
        Map<UUID, Level> next = new HashMap<>(read(colony).levels);
        put(next, scope, change.apply(read(colony).own(scope)));
        write(colony, next);
        return true;
    }

    /** Changes every level at once, for something they may all refer to. */
    public static void editAll(Colony colony, UnaryOperator<Level> change) {
        Map<UUID, Level> next = new HashMap<>();
        read(colony).levels.forEach((scope, level) -> put(next, scope, change.apply(level)));
        write(colony, next);
    }

    static void remove(Colony colony, UUID scope) {
        Map<UUID, Level> next = new HashMap<>(read(colony).levels);
        next.remove(scope);
        write(colony, next);
    }

    private static void put(Map<UUID, Level> levels, UUID scope, Level level) {
        if (level.equals(Level.FOLLOW)) {
            levels.remove(scope);
        } else {
            levels.put(scope, level);
        }
    }

    private static void write(Colony colony, Map<UUID, Level> next) {
        if (!read(colony).levels.equals(next)) {
            changing(colony, () -> colony.keep(ID, save(next)));
        }
    }

    /** Hears every resident whose equipment profile came to be another, on the server thread. */
    public static void onEquipment(BiConsumer<Colony, UUID> changed) {
        EQUIPMENT.add(Objects.requireNonNull(changed));
    }

    // Moving a resident or a group changes what holds for them as much as a new setting does.
    static void changing(Colony colony, Runnable change) {
        // Nothing holds for anyone yet.
        if (colony instanceof Trial) {
            change.run();
            return;
        }
        Map<UUID, Optional<UUID>> before = new HashMap<>();
        ResidentSettings old = read(colony);
        colony.residents().forEach(resident -> before.put(resident.id(), old.equipment(resident.id()).value()));
        change.run();
        colony.licencesChanged();
        ResidentSettings now = read(colony);
        before.forEach((resident, equipment) -> {
            if (!now.equipment(resident).value().equals(equipment)) {
                EQUIPMENT.forEach(listener -> listener.accept(colony, resident));
            }
        });
    }

    private static CompoundTag save(Map<UUID, Level> levels) {
        return Writer.of().children("levels", levels.entrySet(), entry -> {
            Level level = entry.getValue();
            Writer out = Writer.of().uuid("id", entry.getKey());
            level.equipment.ifPresent(chosen -> out.blob("equipment", Writer.of().uuid("profile", chosen).tag()));
            level.hours.ifPresent(hours -> out.blob("hours", hours.save()));
            level.engage.ifPresent(engage -> out.flag("engage", engage));
            if (!level.work.isEmpty()) {
                out.blob("work", WorkRule.save(level.work));
            }
            return out.tag();
        }).tag();
    }

    private static Map<UUID, Level> load(CompoundTag saved) {
        Map<UUID, Level> levels = new HashMap<>();
        for (Reader level : Reader.of(saved).children("levels")) {
            level.uuid("id").ifPresent(id -> levels.put(id, new Level(
                level.child("equipment").map(chosen -> chosen.uuid("profile")),
                level.blob("hours").map(WorkingHours::read), level.flag("engage"),
                level.blob("work").map(WorkRule::read).orElse(Map.of()))));
        }
        return levels;
    }
}
