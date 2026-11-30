package io.github.izakyl.folkways.core.base;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Predicate;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;

/** Transient derived values, replaced or withdrawn as a group by their source. */
public final class Published<T> {

    private record Source(ServerLevel level, UUID colony, Object owner) {
    }

    private final Map<Source, List<T>> sources = new LinkedHashMap<>();

    public synchronized void publish(ServerLevel level, UUID colony, Object owner, List<T> values) {
        Source key = new Source(level, colony, Objects.requireNonNull(owner));
        if (values.isEmpty()) {
            sources.remove(key);
        } else {
            sources.put(key, List.copyOf(values));
        }
    }

    public synchronized List<T> published(ServerLevel level, UUID colony) {
        return sources.entrySet().stream()
            .filter(entry -> entry.getKey().level() == level && Objects.equals(entry.getKey().colony(), colony))
            .flatMap(entry -> entry.getValue().stream()).toList();
    }

    public synchronized List<T> owned(ServerLevel level, UUID colony, Object owner) {
        return sources.getOrDefault(new Source(level, colony, owner), List.of());
    }

    public synchronized List<T> published(ServerLevel level) {
        return sources.entrySet().stream().filter(entry -> entry.getKey().level() == level)
            .flatMap(entry -> entry.getValue().stream()).toList();
    }

    public synchronized void forgetLevel(ServerLevel level) {
        sources.keySet().removeIf(source -> source.level() == level);
    }

    public synchronized void forgetColony(UUID colony) {
        sources.keySet().removeIf(source -> Objects.equals(source.colony(), colony));
    }

    public synchronized void withdraw(ServerLevel level, Predicate<Object> owners) {
        sources.keySet().removeIf(source -> source.level() == level && owners.test(source.owner()));
    }

    public synchronized void forgetServer(MinecraftServer server) {
        sources.keySet().removeIf(source -> source.level().getServer() == server);
    }
}
