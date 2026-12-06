package io.github.izakyl.folkways.core.build.draft.client;

import io.github.izakyl.folkways.core.build.draft.Draft;
import io.github.izakyl.folkways.core.build.draft.Hint;
import io.github.izakyl.folkways.core.build.draft.HullSocket;
import io.github.izakyl.folkways.core.build.draft.HullWorld;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.Optional;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;

/**
 * Where a module marked on a ship docks: at the nearest socket aboard it can join, so it is drawn out from just
 * in front of that socket; or, with none in reach, set down freely on the cell marked, facing the player's way.
 */
final class ShipSnap {

    /** How far from the mark a socket is looked for. */
    static final double REACH = 8;

    private ShipSnap() {
    }

    /**
     * The docking for a mark aboard a ship, preferring a socket of a type in {@code wanted} (any when it is
     * empty); nothing off a ship.
     */
    static Optional<Hint.Socket> snap(Level level, BlockPos min, BlockPos max, Direction front, Set<String> wanted) {
        return HullWorld.view(level, min).map(view -> {
            BlockPos middle = BlockPos.containing((min.getX() + max.getX()) / 2.0, (min.getY() + max.getY()) / 2.0,
                (min.getZ() + max.getZ()) / 2.0);
            Optional<HullSocket> near = view.sockets().stream()
                .filter(socket -> socket.facing().getAxis().isHorizontal())
                .filter(socket -> wanted.isEmpty() || wanted.stream()
                    .anyMatch(type -> HullSocket.compatible(type, socket.type())))
                .filter(socket -> socket.approach().distSqr(middle) <= REACH * REACH)
                .min(Comparator.comparingDouble(socket -> socket.approach().distSqr(middle)));
            if (near.isPresent()) {
                HullSocket socket = near.get();
                return new Hint.Socket(socket.approach(), socket.facing(), socket.type(), view.frame());
            }
            // A mark on the deck's own blocks docks the module on top of them.
            BlockPos at = level.getBlockState(min).isAir() ? min : min.above();
            Direction way = front.getAxis().isHorizontal() ? front : Direction.NORTH;
            return new Hint.Socket(at, way, HullSocket.FREE, view.frame());
        });
    }

    /** The socket kinds a drawn module marks with {@code socket:<type>} labels. */
    static Set<String> marked(Draft draft) {
        Set<String> types = new LinkedHashSet<>();
        for (Draft.Cell cell : draft.cells()) {
            for (String label : cell.source().labels()) {
                HullSocket.ofLabel(label).ifPresent(types::add);
            }
        }
        return types;
    }
}
