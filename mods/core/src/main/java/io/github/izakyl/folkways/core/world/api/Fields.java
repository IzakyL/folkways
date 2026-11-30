package io.github.izakyl.folkways.core.world.api;

import io.github.izakyl.folkways.core.base.Published;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.neoforged.neoforge.event.entity.living.MobSpawnEvent;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.neoforge.event.level.LevelEvent;

public final class Fields {
    public record Kind(String name, int min, int max, int color) { }

    public static final Kind BEAUTY = new Kind("beauty", -4, 4, 0x49c46a);
    public static final Kind SAFETY = new Kind("safety", 0, 4, 0x58a8ef);
    private static final Map<Kind, Map<Integer, TagKey<Block>>> TAGS = new HashMap<>();
    private static final Map<String, Kind> KINDS = new LinkedHashMap<>();
    static {
        register(BEAUTY);
        register(SAFETY);
    }
    private static final Map<ServerLevel, Map<Object, Source>> EVENTS = new WeakHashMap<>();
    private static final Published<Source> PUBLISHED = new Published<>();
    private static final Map<ServerLevel, Map<BlockPos, Set<BlockPos>>> ROOMS = new WeakHashMap<>();
    private static final Map<ServerLevel, Cache> CACHES = new WeakHashMap<>();
    private static final int SCAN_BUDGET = 128;
    private static final int MAX_CELLS = 4096;

    private record Sample(Kind kind, BlockPos at) { }

    private static final class Cache {
        final Map<BlockPos, List<Source>> blocks = bounded();
        final Map<BlockPos, Map<Sample, Double>> values = bounded();
        final Map<BlockPos, Boolean> queried = bounded();
        final Map<Set<BlockPos>, List<Source>> interiors = new IdentityHashMap<>();
        long tick = Long.MIN_VALUE;
        int scans;

        private static <V> Map<BlockPos, V> bounded() {
            return new LinkedHashMap<>(16, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<BlockPos, V> eldest) {
                    return size() > MAX_CELLS;
                }
            };
        }

        void advance(long now, List<Source> dynamic) {
            if (tick != now) {
                long previous = tick;
                tick = now;
                scans = 0;
                for (Source source : dynamic) {
                    if ((source.decay() && source.until() > previous)
                            || (source.until() > previous && source.until() <= now)) {
                        invalidate(source);
                    }
                }
            }
        }

        void invalidate(Source source) {
            values.keySet().removeIf(cell -> {
                BlockPos origin = origin(cell);
                double r = source.radius() + 6;
                return origin.distSqr(source.at()) <= r * r;
            });
        }
    }

    public record Source(Kind kind, BlockPos at, double strength, double radius, long start, long until, boolean decay) {
        public double contribution(BlockPos position, long now) {
            if (now >= until || radius <= 0) {
                return 0;
            }
            double distance = Math.sqrt(at.distSqr(position));
            double remaining = decay ? (double) (until - now) / Math.max(1, until - start) : 1;
            return strength * Math.max(0, 1 - distance / radius) * Math.clamp(remaining, 0, 1);
        }
    }

    private Fields() {
    }

    public static List<Kind> all() {
        return List.copyOf(KINDS.values());
    }

    public static void register(Kind kind) {
        if (kind.min() > kind.max() || KINDS.putIfAbsent(kind.name(), kind) != null) {
            throw new IllegalArgumentException("Invalid or duplicate field: " + kind.name());
        }
        Map<Integer, TagKey<Block>> tags = new LinkedHashMap<>();
        for (int strength = -4; strength <= 4; strength++) {
            if (strength != 0) {
                tags.put(strength, TagKey.create(Registries.BLOCK,
                    ResourceLocation.fromNamespaceAndPath("folkways_core", "field/" + kind.name() + "/" + strength)));
            }
        }
        TAGS.put(kind, tags);
    }

    public static void attack(ServerLevel level, Object resident, BlockPos at) {
        long now = level.getGameTime();
        event(level, resident, new Source(SAFETY, at, -4, 8, now, now + 24000, true));
    }

    public static void positionCheck(MobSpawnEvent.PositionCheck event) {
        var how = event.getSpawnType();
        if ((how == MobSpawnType.NATURAL || how == MobSpawnType.PATROL)
                && event.getEntity() instanceof Enemy
                && value(event.getLevel().getLevel(), SAFETY,
                    BlockPos.containing(event.getX(), event.getY(), event.getZ()), false) >= 2) {
            event.setResult(MobSpawnEvent.PositionCheck.Result.FAIL);
        }
    }

    public static double destinationCost(ServerLevel level, BlockPos at, double cost) {
        return level.isNight() && value(level, SAFETY, at) < 1 ? cost + 16 : cost;
    }

    public static void event(ServerLevel level, Object owner, Source source) {
        var events = EVENTS.computeIfAbsent(level, unused -> new HashMap<>());
        events.values().removeIf(old -> {
            if (old.until() <= level.getGameTime()) {
                cache(level).invalidate(old);
                return true;
            }
            return false;
        });
        Source old = events.put(owner, source);
        if (old != null) {
            cache(level).invalidate(old);
        }
        cache(level).invalidate(source);
    }

    public static void publish(ServerLevel level, UUID colony, Object owner, List<Source> sources) {
        List<Source> old = PUBLISHED.owned(level, colony, owner);
        if (old.equals(sources)) {
            return;
        }
        old.forEach(cache(level)::invalidate);
        sources.forEach(cache(level)::invalidate);
        PUBLISHED.publish(level, colony, owner, sources);
    }

    public static List<Source> published(ServerLevel level, UUID colony) {
        return PUBLISHED.published(level, colony);
    }

    public static double sum(Kind kind, List<Source> sources, BlockPos at, long now) {
        return Math.clamp(sources.stream().filter(source -> source.kind().equals(kind))
            .mapToDouble(source -> source.contribution(at, now)).sum(), kind.min(), kind.max());
    }

    private static Cache cache(ServerLevel level) {
        return CACHES.computeIfAbsent(level, unused -> new Cache());
    }

    public static void unload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel level) {
            CACHES.remove(level);
            EVENTS.remove(level);
            PUBLISHED.forgetLevel(level);
            ROOMS.remove(level);
        }
    }

    public static void unloadChunk(ChunkEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel level && CACHES.containsKey(level)) {
            Cache cache = cache(level);
            var chunk = event.getChunk().getPos();
            cache.blocks.keySet().removeIf(cell -> cell.getX() >> 2 == chunk.x && cell.getZ() >> 2 == chunk.z);
            cache.values.keySet().removeIf(cell -> Math.abs((cell.getX() >> 2) - chunk.x) <= 1
                && Math.abs((cell.getZ() >> 2) - chunk.z) <= 1);
        }
    }

    public static void forgetColony(UUID colony) {
        PUBLISHED.forgetColony(colony);
        CACHES.values().forEach(cache -> {
            cache.blocks.clear();
            cache.values.clear();
            cache.queried.clear();
        });
    }

    static void room(ServerLevel level, Set<BlockPos> cells, boolean valid) {
        room(level, cells, valid, List.of());
    }

    static void room(ServerLevel level, Set<BlockPos> cells, boolean valid, List<Source> sources) {
        var rooms = ROOMS.computeIfAbsent(level, unused -> new HashMap<>());
        Cache cache = cache(level);
        if (valid) {
            cache.interiors.put(cells, sources);
        } else {
            cache.interiors.remove(cells);
        }
        for (BlockPos at : cells) {
            if (valid) {
                rooms.put(at, cells);
            } else {
                rooms.remove(at, cells);
            }
        }
        // Indoor source membership changed. Only samples in range can change.
        Set<BlockPos> affected = new HashSet<>();
        for (BlockPos at : cells) {
            BlockPos first = coarse(at.offset(-10, -10, -10));
            BlockPos last = coarse(at.offset(10, 10, 10));
            for (BlockPos cell : BlockPos.betweenClosed(first, last)) {
                affected.add(cell.immutable());
            }
        }
        cache.values.keySet().removeAll(affected);
    }

    public static double value(ServerLevel level, Kind kind, BlockPos at) {
        return value(level, kind, at, true);
    }

    private static double value(ServerLevel level, Kind kind, BlockPos at, boolean query) {
        Set<BlockPos> room = ROOMS.getOrDefault(level, Map.of()).get(at);
        Cache cache = cache(level);
        long now = level.getGameTime();
        List<Source> dynamic = dynamicSources(level);
        cache.advance(now, dynamic);
        var events = EVENTS.get(level);
        if (events != null) {
            events.values().removeIf(source -> source.until() <= now);
        }
        BlockPos cell = coarse(at);
        // Colony and explicit overlay queries lazily establish the region worth scanning. Natural
        // spawns elsewhere must not spend the colony's scan budget on unexplored wilderness.
        if (query) {
            cache.queried.put(cell, true);
        }
        if (!query && room == null && !cache.queried.containsKey(cell)) {
            return sum(kind, dynamic, at, now);
        }
        Sample key = new Sample(kind, at.immutable());
        Map<Sample, Double> values = cache.values.computeIfAbsent(cell, unused -> new HashMap<>());
        if (values.containsKey(key)) {
            return values.get(key);
        }
        List<Source> sources = new ArrayList<>(dynamic);
        boolean complete = true;
        if (room != null) {
            sources.addAll(cache.interiors.getOrDefault(room, List.of()));
        } else {
            BlockPos first = coarse(at.offset(-8, -8, -8));
            BlockPos last = coarse(at.offset(8, 8, 8));
            for (BlockPos nearby : BlockPos.betweenClosed(first, last)) {
                List<Source> blocks = blockSources(level, cache, nearby.immutable());
                if (blocks == null) {
                    complete = false;
                    continue;
                }
                for (Source source : blocks) {
                    if (!indoors(level, source.at())) {
                        sources.add(source);
                    }
                }
            }
        }
        double result = sum(kind, sources, at, now);
        if (room != null && kind.equals(SAFETY)) {
            result = Math.max(2, result);
        }
        if (complete) {
            values.put(key, result);
        }
        return result;
    }

    private static List<Source> dynamicSources(ServerLevel level) {
        List<Source> sources = new ArrayList<>(EVENTS.getOrDefault(level, Map.of()).values());
        sources.addAll(PUBLISHED.published(level));
        return sources;
    }

    static List<Source> roomSources(ServerLevel level, Set<BlockPos> cells) {
        List<Source> sources = new ArrayList<>();
        Set<BlockPos> visited = new HashSet<>();
        for (BlockPos position : cells) {
            for (int y = 0; y <= 2; y++) {
                BlockPos at = position.above(y);
                if (visited.add(at)) {
                    addBlock(level, at, sources);
                }
            }
        }
        return List.copyOf(sources);
    }

    static int roomBeauty(ServerLevel level, Set<BlockPos> cells, List<Source> blocks) {
        List<Source> sources = dynamicSources(level);
        sources.addAll(blocks);
        return Math.clamp((int) Math.round(cells.stream().mapToDouble(at ->
            sum(BEAUTY, sources, at, level.getGameTime())).average().orElse(0)), 0, 4);
    }

    record Improvement(Block block, int score) { }

    static Improvement improvement(ServerLevel level, Set<BlockPos> cells, List<Source> sources, int score) {
        Block best = Blocks.AIR;
        int projected = score;
        double x = cells.stream().mapToInt(BlockPos::getX).average().orElse(0);
        double y = cells.stream().mapToInt(BlockPos::getY).average().orElse(0);
        double z = cells.stream().mapToInt(BlockPos::getZ).average().orElse(0);
        BlockPos center = BlockPos.containing(x, y, z);
        BlockPos at = cells.stream().filter(pos -> level.getBlockState(pos).isAir())
            .min(Comparator.<BlockPos>comparingDouble(center::distSqr).thenComparing(Comparator.naturalOrder()))
            .orElse(cells.stream().findFirst().orElse(BlockPos.ZERO));
        for (var entry : TAGS.get(BEAUTY).entrySet()) {
            if (entry.getKey() <= 0) {
                continue;
            }
            var block = BuiltInRegistries.BLOCK.getTag(entry.getValue()).flatMap(tag -> tag.stream().findFirst())
                .map(holder -> holder.value());
            if (block.isEmpty()) {
                continue;
            }
            List<Source> next = new ArrayList<>(sources);
            next.add(new Source(BEAUTY, at, entry.getKey(), 8, 0, Long.MAX_VALUE, false));
            int result = roomBeauty(level, cells, next);
            if (best == Blocks.AIR || result > projected) {
                best = block.get();
                projected = result;
            }
            if (result > score) {
                break;
            }
        }
        return new Improvement(best, projected);
    }

    private static boolean indoors(ServerLevel level, BlockPos at) {
        var rooms = ROOMS.getOrDefault(level, Map.of());
        return rooms.containsKey(at) || rooms.containsKey(at.below()) || rooms.containsKey(at.below(2));
    }

    private static BlockPos coarse(BlockPos at) {
        return new BlockPos(at.getX() >> 2, at.getY() >> 2, at.getZ() >> 2);
    }

    private static BlockPos origin(BlockPos cell) {
        return new BlockPos(cell.getX() << 2, cell.getY() << 2, cell.getZ() << 2);
    }

    private static List<Source> blockSources(ServerLevel level, Cache cache, BlockPos cell) {
        List<Source> existing = cache.blocks.get(cell);
        if (existing != null) {
            return existing;
        }
        BlockPos origin = origin(cell);
        if (level.isOutsideBuildHeight(origin) || cache.scans >= SCAN_BUDGET) {
            return null;
        }
        // A normal Level#getBlockState can refresh UNKNOWN tickets even in loaded chunks.
        LevelChunk chunk = level.getChunkSource().getChunkNow(origin.getX() >> 4, origin.getZ() >> 4);
        if (chunk == null) {
            return null;
        }
        cache.scans++;
        List<Source> sources = new ArrayList<>();
        for (BlockPos at : BlockPos.betweenClosed(origin, origin.offset(3, 3, 3))) {
            addBlock(chunk, at, sources);
        }
        List<Source> result = List.copyOf(sources);
        if (cache.blocks.size() >= MAX_CELLS) {
            // A source cell evicted by the LRU could otherwise change without an incremental update.
            cache.values.clear();
        }
        cache.blocks.put(cell, result);
        return result;
    }

    public static void changed(ServerLevel level, BlockPos at) {
        Cache cache = CACHES.get(level);
        if (cache == null) {
            return;
        }
        BlockPos cell = coarse(at);
        List<Source> old = cache.blocks.get(cell);
        if (old != null) {
            List<Source> next = new ArrayList<>(old);
            next.removeIf(source -> source.at().equals(at));
            addBlock(level, at, next);
            if (!old.equals(next)) {
                cache.blocks.put(cell, List.copyOf(next));
                cache.invalidate(new Source(BEAUTY, at, 0, 8, 0, Long.MAX_VALUE, false));
            }
        }
    }

    private static void addBlock(ServerLevel level, BlockPos at, List<Source> sources) {
        if (level.isOutsideBuildHeight(at)) {
            return;
        }
        LevelChunk chunk = level.getChunkSource().getChunkNow(at.getX() >> 4, at.getZ() >> 4);
        if (chunk != null) {
            addBlock(chunk, at, sources);
        }
    }

    private static void addBlock(LevelChunk chunk, BlockPos at, List<Source> sources) {
        BlockState state = chunk.getBlockState(at);
        for (Kind kind : KINDS.values()) {
            int strength = strength(kind, state);
            if (strength != 0 && (!kind.equals(SAFETY) || state.getLightEmission() > 0)) {
                sources.add(new Source(kind, at.immutable(), strength, 8, 0, Long.MAX_VALUE, false));
            }
        }
    }

    private static int strength(Kind kind, BlockState state) {
        for (var entry : TAGS.get(kind).entrySet()) {
            if (state.is(entry.getValue())) {
                return entry.getKey();
            }
        }
        return 0;
    }

    static boolean decorative(BlockState state) {
        return strength(BEAUTY, state) != 0;
    }
}
