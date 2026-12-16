package io.github.izakyl.folkways.core.colony.api;

import io.github.izakyl.folkways.core.world.api.WorldPos;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

/** Recent concrete colony events, on the server thread only. Nothing here survives a restart. */
public final class ColonyTopics {
    private static final long DAY = 24_000;
    private static final long MERGE_WINDOW = 1_200;
    private static final int CAP = 512;
    private static final Map<Colony, List<Topic>> LOGS = new WeakHashMap<>();
    private static final List<PlaceSource> PLACES = new ArrayList<>();

    public enum ContentType {
        ITEM, ENTITY, OTHER
    }

    public record Content(ContentType type, ResourceLocation id, long count) {
    }

    public record Topic(ResourceLocation kind, Content content, WorldPos at, Optional<UUID> area,
            Optional<Component> place, long time, long firstTime, Set<UUID> participants, double salience) {
        public Topic(ResourceLocation kind, Content content, WorldPos at, Optional<UUID> area,
                Optional<Component> place, long time, Set<UUID> participants, double salience) {
            this(kind, content, at, area, place, time, time, participants, salience);
        }

        public Topic {
            participants = Set.copyOf(participants);
        }
    }

    public record Selected(ResourceLocation kind, Content content, Optional<Component> place,
            String when, boolean participated) {
    }

    private ColonyTopics() {
    }

    public static void record(Colony colony, Topic topic) {
        List<Topic> log = LOGS.computeIfAbsent(colony, ignored -> new ArrayList<>());
        prune(log, topic.time());
        for (int i = log.size() - 1; i >= 0; i--) {
            Topic old = log.get(i);
            if (Math.max(old.time(), topic.time()) - Math.min(old.firstTime(), topic.firstTime()) <= MERGE_WINDOW
                    && old.kind().equals(topic.kind())
                    && old.content().type() == topic.content().type() && old.content().id().equals(topic.content().id())
                    && old.at().sameRealm(topic.at())
                    && old.area().equals(topic.area())
                    && (old.area().isPresent() || old.at().cell().distSqr(topic.at().cell()) <= 64)) {
                Set<UUID> participants = new HashSet<>(old.participants());
                participants.addAll(topic.participants());
                log.set(i, new Topic(topic.kind(), new Content(topic.content().type(), topic.content().id(),
                    old.content().count() + topic.content().count()), topic.at(), topic.area(), topic.place(),
                    Math.max(old.time(), topic.time()), Math.min(old.firstTime(), topic.firstTime()),
                    participants, Math.max(old.salience(), topic.salience())));
                return;
            }
        }
        log.add(topic);
        if (log.size() > CAP) {
            log.remove(log.stream().min(Comparator.comparingLong(Topic::time)).orElseThrow());
        }
    }

    private static void prune(List<Topic> log, long now) {
        log.removeIf(topic -> now - topic.time() >= 2 * DAY);
    }

    public record Place(UUID id, Component name) {
    }

    @FunctionalInterface
    public interface PlaceSource {
        Optional<Place> at(ServerLevel level, Colony colony, WorldPos at);
    }

    /** Sources are installed in naming priority order; all contribute to shared-place selection. */
    public static void install(PlaceSource source) {
        PLACES.add(source);
    }

    public static void record(Colony colony, ServerLevel level, ResourceLocation kind, Content content,
            WorldPos at, Set<UUID> participants) {
        long now = level.getGameTime();
        // The same work cell already has a name in this aggregation; no need to rediscover it for each stack.
        for (Topic old : recent(colony, now)) {
            if (old.at().equals(at) && old.kind().equals(kind) && old.content().type() == content.type()
                    && old.content().id().equals(content.id()) && now >= old.firstTime()
                    && now - old.firstTime() <= MERGE_WINDOW) {
                record(colony, new Topic(kind, content, at, old.area(), old.place(), now, participants, 1));
                return;
            }
        }
        var place = PLACES.stream().flatMap(source -> source.at(level, colony, at).stream()).findFirst();
        record(colony, new Topic(kind, content, at, place.map(Place::id), place.map(Place::name),
            level.getGameTime(), participants, 1));
    }

    public static List<Topic> recent(Colony colony, long now) {
        List<Topic> log = LOGS.get(colony);
        if (log == null) return List.of();
        prune(log, now);
        return List.copyOf(log);
    }

    public static List<Selected> select(Colony colony, ServerLevel level, WorldPos first, WorldPos second,
            UUID firstId, UUID secondId) {
        Set<UUID> areas = new HashSet<>();
        for (PlaceSource source : PLACES) {
            source.at(level, colony, first).map(Place::id).ifPresent(areas::add);
            source.at(level, colony, second).map(Place::id).ifPresent(areas::add);
        }
        return select(colony, level.getGameTime(), first, second, firstId, secondId, areas);
    }

    public static List<Selected> select(Colony colony, long now, WorldPos first, WorldPos second,
            UUID firstId, UUID secondId, Set<UUID> areas) {
        if (!first.sameRealm(second)) return List.of();
        Vec3 midpoint = Vec3.atCenterOf(first.cell()).lerp(Vec3.atCenterOf(second.cell()), 0.5);
        boolean monologue = firstId.equals(secondId);
        return recent(colony, now).stream().filter(topic -> topic.at().sameRealm(first))
            .filter(topic -> now >= topic.time())
            .filter(topic -> {
                double distance = midpoint.distanceTo(Vec3.atCenterOf(topic.at().cell()));
                return distance <= 64 && (!monologue || distance <= 12 || participated(topic, firstId, secondId));
            })
            .sorted(Comparator.<Topic>comparingDouble(topic -> {
                double distance = midpoint.distanceTo(Vec3.atCenterOf(topic.at().cell()));
                double proximity = 1 / (1 + distance / 12);
                double recency = Math.pow(0.5, (now - topic.time()) / (DAY / 2.0));
                return recency * proximity * (topic.area().filter(areas::contains).isPresent() ? 1.5 : 1)
                    * (participated(topic, firstId, secondId) ? 1.5 : 1) * topic.salience();
            }).reversed().thenComparing(Comparator.comparingLong(Topic::time).reversed()))
            .limit(3).map(topic -> new Selected(topic.kind(), topic.content(), topic.place(),
                now - topic.time() < 1_200 ? "just now" : now - topic.time() < DAY ? "earlier today" : "yesterday",
                participated(topic, firstId, secondId))).toList();
    }

    private static boolean participated(Topic topic, UUID first, UUID second) {
        return topic.participants().contains(first) || topic.participants().contains(second);
    }
}
