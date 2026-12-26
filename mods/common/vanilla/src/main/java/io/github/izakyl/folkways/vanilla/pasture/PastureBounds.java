package io.github.izakyl.folkways.vanilla.pasture;

import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.colony.api.ColonyView;
import io.github.izakyl.folkways.core.front.api.Fronts;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import java.util.List;
import net.minecraft.core.BlockPos;

/** Where a colony's pastures begin and end, for residents with no work there: every gate opened can let stock out. */
public final class PastureBounds {

    private final ColonyView view;
    private final List<Pen> pens;

    private PastureBounds(ColonyView view, List<Pen> pens) {
        this.view = view;
        this.pens = pens;
    }

    public static PastureBounds of(Colony colony, ColonyView view) {
        return new PastureBounds(view, Pen.markedOut(view, Fronts.of(colony)));
    }

    /** Whether the straight way between two footings goes into, out of or through a pasture. */
    public boolean crossed(BlockPos from, BlockPos to) {
        for (Pen pen : pens) {
            boolean inside = holds(pen, from);
            BlockPos way = to.subtract(from);
            int steps = Math.max(Math.abs(way.getX()), Math.abs(way.getZ()));
            for (int step = 1; step <= steps; step++) {
                float along = (float) step / steps;
                BlockPos cell = from.offset(Math.round(way.getX() * along), Math.round(way.getY() * along),
                    Math.round(way.getZ() * along));
                if (holds(pen, cell) != inside) {
                    return true;
                }
            }
        }
        return false;
    }

    private boolean holds(Pen pen, BlockPos cell) {
        return pen.holds(WorldPos.of(view.level(), cell));
    }
}
