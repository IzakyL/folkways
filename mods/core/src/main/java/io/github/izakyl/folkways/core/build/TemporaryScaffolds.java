package io.github.izakyl.folkways.core.build;

import io.github.izakyl.folkways.core.base.persist.Reader;
import io.github.izakyl.folkways.core.base.persist.Writer;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import io.github.izakyl.folkways.core.world.api.BlockWatch;
import io.github.izakyl.folkways.core.world.api.Interests;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;

final class TemporaryScaffolds {

    private final Set<WorldPos> cells = new LinkedHashSet<>();
    private final Runnable dirty;
    private WorldPos access;
    private final Map<ServerLevel, BlockWatch.Handle> watches = new HashMap<>();
    private MinecraftServer server;

    void observe(MinecraftServer server) {
        this.server = server;
        reshape();
        for (ServerLevel level : List.copyOf(watches.keySet())) {
            reconcile(level);
        }
    }

    private void reshape() {
        if (server == null) {
            return;
        }
        Map<ServerLevel, List<BlockPos>> byLevel = new HashMap<>();
        for (WorldPos cell : cells) {
            cell.level(server).ifPresent(level ->
                byLevel.computeIfAbsent(level, ignored -> new ArrayList<>()).add(cell.block(level)));
        }
        watches.keySet().removeIf(level -> {
            if (!byLevel.containsKey(level)) {
                watches.get(level).close();
                return true;
            }
            return false;
        });
        byLevel.forEach((level, positions) -> {
            var shape = BlockWatch.Shape.cells(positions);
            var handle = watches.get(level);
            if (handle == null) {
                watches.put(level, BlockWatch.watch(level, shape, Interests.SCAFFOLDING, changes -> {
                    boolean changed = false;
                    for (var change : changes) {
                        if (change.rebuild()) {
                            if (change.reason() != BlockWatch.Reason.UNLOADED) {
                                changed |= cells.removeIf(cell -> cell.in(level)
                                    && (change.section() == null || change.section().equals(SectionPos.of(cell.block(level))))
                                    && level.hasChunkAt(cell.block(level))
                                    && !level.getBlockState(cell.block(level)).is(Blocks.SCAFFOLDING));
                            }
                        } else if (!change.after().is(Blocks.SCAFFOLDING)) {
                            changed |= cells.remove(WorldPos.of(level, change.cell()));
                        }
                    }
                    if (changed) {
                        reshape();
                        dirty.run();
                    }
                }));
            } else {
                handle.reshape(shape);
            }
        });
    }

    void close() {
        watches.values().forEach(BlockWatch.Handle::close);
        watches.clear();
        server = null;
    }

    TemporaryScaffolds(Runnable dirty) {
        this.dirty = dirty;
    }

    void accessFrom(WorldPos origin) {
        access = origin;
    }

    Optional<BlockPos> accessIn(ServerLevel level) {
        return Optional.ofNullable(access).filter(cell -> cell.in(level)).map(cell -> cell.block(level));
    }

    boolean contains(WorldPos cell) {
        return cells.contains(cell);
    }

    boolean isEmpty() {
        return cells.isEmpty();
    }

    Set<WorldPos> cells() {
        return Set.copyOf(cells);
    }

    void added(Collection<WorldPos> added) {
        if (cells.addAll(added)) {
            reshape();
            dirty.run();
        }
    }

    void removed(Collection<WorldPos> removed) {
        if (cells.removeAll(removed)) {
            reshape();
            dirty.run();
        }
    }

    void reconcile(ServerLevel level) {
        if (cells.removeIf(cell -> cell.in(level) && level.hasChunkAt(cell.block(level))
            && !level.getBlockState(cell.block(level)).is(Blocks.SCAFFOLDING))) {
            reshape();
            dirty.run();
        }
    }

    // A horizontal deck and its access columns must be cleaned up together.
    List<List<WorldPos>> structures() {
        Set<WorldPos> remaining = new LinkedHashSet<>(cells);
        List<List<WorldPos>> structures = new ArrayList<>();
        Comparator<WorldPos> order = Comparator.comparingInt((WorldPos cell) -> cell.cell().getY())
            .thenComparingInt(cell -> cell.cell().getX()).thenComparingInt(cell -> cell.cell().getZ());
        for (WorldPos start : cells) {
            if (!remaining.remove(start)) {
                continue;
            }
            ArrayDeque<WorldPos> queue = new ArrayDeque<>();
            List<WorldPos> structure = new ArrayList<>();
            queue.add(start);
            while (!queue.isEmpty()) {
                WorldPos cell = queue.removeFirst();
                structure.add(cell);
                for (Direction direction : Direction.values()) {
                    WorldPos next = cell.at(cell.cell().relative(direction));
                    if (remaining.remove(next)) {
                        queue.addLast(next);
                    }
                }
            }
            structure.sort(order);
            structures.add(List.copyOf(structure));
        }
        return List.copyOf(structures);
    }

    CompoundTag save() {
        return Writer.of().children("cells", cells, WorldPos::save).tag();
    }

    void load(Reader reader) {
        reader.requiredChildren("cells").forEach(entry -> WorldPos.load(entry).ifPresent(cells::add));
    }
}
