package io.github.izakyl.folkways.core.front.api.read;

import io.github.izakyl.folkways.core.base.PlatformIds;
import io.github.izakyl.folkways.core.colony.api.Colony;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;

public final class Residents {

    public record Trade(ResourceLocation id, int level) {
    }

    public record Reason(String key, int amount) {
    }

    public record Event(String reason, int amount, long ageTicks, Optional<Component> detail) {

        public Event(String reason, int amount, long ageTicks) {
            this(reason, amount, ageTicks, Optional.empty());
        }
    }

    public record SocialMemory(String kind, int amount, long ageTicks) {
    }

    public record Relationship(UUID resident, int opinion, String label, String family, String housing,
            List<Reason> reasons, List<SocialMemory> memories) {
        public Relationship {
            reasons = List.copyOf(reasons);
            memories = List.copyOf(memories);
        }
    }

    public record Snapshot(UUID id, Component name, List<Trade> trades, double mood, List<Reason> reasons,
            List<Event> events, Optional<ResourceLocation> doing, List<Component> workSpeed, List<Component> restRate,
            Optional<Component> room, Optional<Component> bedroom, double safety, Optional<Component> lastWork,
            List<ResourceLocation> persona, List<Relationship> relationships, Optional<ResourceLocation> lookId) {

        public Snapshot(UUID id, Component name, List<Trade> trades, double mood, List<Reason> reasons,
                List<Event> events, Optional<ResourceLocation> doing, List<Component> workSpeed, List<Component> restRate,
                Optional<Component> room, Optional<Component> bedroom, double safety, Optional<Component> lastWork,
                List<ResourceLocation> persona, List<Relationship> relationships) {
            this(id, name, trades, mood, reasons, events, doing, workSpeed, restRate, room, bedroom, safety,
                lastWork, persona, relationships, Optional.empty());
        }

        public Snapshot(UUID id, Component name, List<Trade> trades, double mood, List<Reason> reasons,
                List<Event> events, Optional<ResourceLocation> doing) {
            this(id, name, trades, mood, reasons, events, doing, List.of(), List.of(),
                Optional.empty(), Optional.empty(), 0, Optional.empty(), List.of(), List.of());
        }

        public Snapshot(UUID id, Component name, List<Trade> trades, double mood, List<Reason> reasons,
                List<Event> events, Optional<ResourceLocation> doing, List<Component> workSpeed, List<Component> restRate,
                Optional<Component> room, Optional<Component> bedroom, double safety, Optional<Component> lastWork,
                List<ResourceLocation> persona) {
            this(id, name, trades, mood, reasons, events, doing, workSpeed, restRate, room, bedroom, safety,
                lastWork, persona, List.of());
        }

        public Snapshot {
            trades = List.copyOf(trades);
            reasons = List.copyOf(reasons);
            events = List.copyOf(events);
            workSpeed = List.copyOf(workSpeed);
            restRate = List.copyOf(restRate);
            persona = List.copyOf(persona);
            relationships = List.copyOf(relationships);
            lookId = lookId == null ? Optional.empty() : lookId;
        }
    }

    /** Supplies only facts the given colony may share with its members about this resident. */
    public interface Source {

        Optional<Snapshot> snapshot(ServerLevel level, Colony colony, UUID resident);
    }

    /**
     * A conversation can draw its two speakers from different sources registered with {@link Residents#install}.
     * The short forms use Vanilla's living residents. An unavailable source leaves the conversation silent.
     */
    public record Chat(ServerLevel level, Colony colony, UUID first, UUID second, long expires,
            Optional<Reason> trigger, String interaction, ResourceLocation firstSource, ResourceLocation secondSource) {

        private static final ResourceLocation LIVING = PlatformIds.of("folkways_vanilla", "living");

        public Chat(ServerLevel level, Colony colony, UUID first, UUID second, long expires,
                Optional<Reason> trigger, String interaction) {
            this(level, colony, first, second, expires, trigger, interaction, LIVING, LIVING);
        }

        public Chat(ServerLevel level, Colony colony, UUID first, UUID second, long expires, Optional<Reason> trigger) {
            this(level, colony, first, second, expires, trigger, "");
        }

        public Chat(ServerLevel level, Colony colony, UUID first, UUID second, long expires) {
            this(level, colony, first, second, expires, Optional.empty(), "");
        }

        public Optional<Snapshot> firstSnapshot() {
            return snapshot(firstSource, first);
        }

        public Optional<Snapshot> secondSnapshot() {
            return snapshot(secondSource, second);
        }

        private Optional<Snapshot> snapshot(ResourceLocation id, UUID speaker) {
            return source(id).flatMap(provider -> provider.snapshot(level, colony, speaker))
                .filter(snapshot -> speaker.equals(snapshot.id()));
        }
    }

    private static final Map<ResourceLocation, Source> SOURCES = new LinkedHashMap<>();
    private static final List<Consumer<Chat>> LISTENERS = new ArrayList<>();

    private Residents() {
    }

    public static void install(ResourceLocation id, Source source) {
        if (SOURCES.putIfAbsent(id, source) != null) {
            throw new IllegalArgumentException("Duplicate resident provider " + id);
        }
    }

    public static Optional<Source> source(ResourceLocation id) {
        return Optional.ofNullable(SOURCES.get(id));
    }

    public static void listen(Consumer<Chat> listener) {
        LISTENERS.add(listener);
    }

    public static void unlisten(Consumer<Chat> listener) {
        LISTENERS.remove(listener);
    }

    public static void chatStarted(Chat chat) {
        for (Consumer<Chat> listener : List.copyOf(LISTENERS)) {
            listener.accept(chat);
        }
    }
}
