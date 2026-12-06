package io.github.izakyl.folkways.core.build.draft;

import io.github.izakyl.folkways.core.world.api.WorldSpaces;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BiFunction;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

/**
 * The world as a drawing aboard a ship sees it: the ship's own stored cells, with the hull standing in for the
 * ground. A column the hull does not reach reads as a level deck one cell under the site, and nothing below that
 * deck counts as ground, so terrain operators keep a module level with the ship rather than reaching for the
 * world's bottom.
 */
public final class HullWorld implements World {

    /** What the ship is: which one, the stored cells it spans, the sockets it shows and the height of the deck. */
    public record View(UUID frame, BoundingBox box, List<HullSocket> sockets, int deck) {

        public View {
            sockets = List.copyOf(sockets);
        }
    }

    /** Sockets that come from records rather than blocks, such as labels on modules built aboard. */
    private static final List<BiFunction<Level, UUID, List<HullSocket>>> RECORDED = new CopyOnWriteArrayList<>();

    private final World inner;
    private final View view;

    private HullWorld(World inner, View view) {
        this.inner = inner;
        this.view = view;
    }

    public static Runnable recorded(BiFunction<Level, UUID, List<HullSocket>> source) {
        RECORDED.add(source);
        return () -> RECORDED.remove(source);
    }

    /** The world as the drawing over this mark reads it: the hull's when the mark lies aboard a ship. */
    static World over(Level level, Hint hint, World captured) {
        return view(level, hint.anchor()).<World>map(found -> new HullWorld(captured, found)).orElse(captured);
    }

    /** The ship the stored cell lies in, as a drawing there sees it; read on the level's own thread. */
    public static Optional<View> view(Level level, BlockPos stored) {
        return WorldSpaces.containing(level, stored).flatMap(frame -> frame.bounds().map(local -> {
            BlockPos origin = frame.storageOrigin();
            BoundingBox box = new BoundingBox(local.minX() + origin.getX(), local.minY() + origin.getY(),
                local.minZ() + origin.getZ(), local.maxX() + origin.getX(), local.maxY() + origin.getY(),
                local.maxZ() + origin.getZ());
            List<HullSocket> sockets = new ArrayList<>(sockets(level, frame.id(), box));
            return new View(frame.id(), box, sockets, stored.getY());
        }));
    }

    /** Every socket of the ship: those its blocks show and those its built modules recorded. */
    public static List<HullSocket> sockets(Level level, UUID frame, BoundingBox box) {
        // What a module recorded about its own sockets stands over what its blocks suggest.
        List<HullSocket> found = new ArrayList<>();
        for (var source : RECORDED) {
            found.addAll(source.apply(level, frame));
        }
        for (HullSocket socket : HullSocket.scan(level::getBlockState, box)) {
            if (found.stream().noneMatch(seen -> seen.cell().equals(socket.cell()))) {
                found.add(socket);
            }
        }
        return List.copyOf(found);
    }

    public View view() {
        return view;
    }

    @Override
    public Optional<BlockState> block(BlockPos at) {
        return inner.block(at);
    }

    @Override
    public OptionalInt top(int x, int z) {
        OptionalInt top = inner.top(x, z);
        if (top.isEmpty()) {
            return top;
        }
        // Off the hull the column holds nothing: its top is the deck the site stands on.
        return OptionalInt.of(top.getAsInt() <= view.deck() - 1 ? view.deck() : top.getAsInt());
    }

    @Override
    public int floor() {
        return view.deck() - 1;
    }

    @Override
    public World snapshot(Area area) {
        World taken = inner.snapshot(area);
        return taken == inner ? this : new HullWorld(taken, view);
    }

    @Override
    public Optional<View> hull() {
        return Optional.of(view);
    }
}
