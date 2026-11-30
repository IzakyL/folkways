package io.github.izakyl.folkways.core.world.api;

import io.github.izakyl.folkways.core.base.Published;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

/** Public ways stay outside closed work areas; bodies navigate those areas with their own locomotion. */
public final class Closures {

    public record Closed(Realm realm, BoundingBox box, boolean impassable) {
        public Closed(ResourceKey<Level> dimension, BoundingBox box) {
            this(new Realm.Dimension(dimension), box, false);
        }

        public boolean holds(WorldPos cell) {
            return realm.equals(cell.realm()) && box.isInside(cell.cell());
        }

        public boolean holds(BlockPos cell) {
            return realm instanceof Realm.Dimension && !impassable && box.isInside(cell);
        }
    }

    private record Entry(Object source, Closed closed, Object identity) {
    }

    private static final Published<Closed> CLOSED = new Published<>();
    private static final Map<ServerLevel, List<Closed>> SNAPSHOTS = new ConcurrentHashMap<>();

    private Closures() {
    }

    /** Closes the ways over {@code box} until the answer is run, which opens them again; running it twice is once. */
    public static Runnable close(ServerLevel level, BoundingBox box) {
        return close(level, new Object(), box);
    }

    public static Runnable close(ServerLevel level, Object source, BoundingBox box) {
        return close(level, source, new Realm.Dimension(level.dimension()), box, false);
    }

    public static Runnable close(ServerLevel level, Object source, Realm realm, BoundingBox box, boolean impassable) {
        Entry entry = new Entry(Objects.requireNonNull(source), new Closed(realm, box, impassable), new Object());
        synchronized (CLOSED) {
            CLOSED.publish(level, null, entry, List.of(entry.closed()));
            refresh(level);
        }
        return () -> {
            synchronized (CLOSED) {
                CLOSED.withdraw(level, owner -> owner == entry);
                refresh(level);
            }
        };
    }

    public static void forget(ServerLevel level, Object source) {
        synchronized (CLOSED) {
            CLOSED.withdraw(level, owner -> owner instanceof Entry entry && entry.source().equals(source));
            refresh(level);
        }
    }

    private static void refresh(ServerLevel level) {
        var now = CLOSED.published(level, null);
        var before = SNAPSHOTS.getOrDefault(level, List.of());
        if (!before.equals(now)) {
            SNAPSHOTS.put(level, now);
        }
    }

    /** What is closed in the level now; the list stays as it is, and is a new one whenever anything closes or opens. */
    public static List<Closed> in(ServerLevel level) {
        return SNAPSHOTS.getOrDefault(level, List.of());
    }

    public static void forgetServer(MinecraftServer server) {
        CLOSED.forgetServer(server);
        SNAPSHOTS.keySet().removeIf(level -> level.getServer() == server);
    }
}
