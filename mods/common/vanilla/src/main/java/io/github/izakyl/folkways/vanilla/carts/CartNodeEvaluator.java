package io.github.izakyl.folkways.vanilla.carts;

import io.github.izakyl.folkways.core.shell.carts.CartClearance;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.pathfinder.Node;

class CartNodeEvaluator extends CartPathTypes {
    // Where the search began, when that is too close to a wall for the cart.
    @Nullable
    private Node tightStart;

    CartNodeEvaluator(@Nullable BlockPos start) {
        super(start);
    }

    @Override
    protected double radius() {
        return CartClearance.RADIUS;
    }

    // Someone who took the cart in hand beside a wall may still draw it out from there.
    @Override
    public Node getStart() {
        Node start = super.getStart();
        tightStart = clear(start.x + 0.5D, start.y, start.z + 0.5D) ? null : start;
        return start;
    }

    @Override
    public void done() {
        tightStart = null;
        super.done();
    }

    @Override
    public int getNeighbors(Node[] neighbors, Node node) {
        int count = super.getNeighbors(neighbors, node);
        int kept = 0;
        for (int i = 0; i < count; i++) {
            Node next = neighbors[i];
            // No jumps, drops or climbs: sample the edge too, so diagonal nodes cannot cut a wall. The first step out
            // of a tight start needs only the cell it leads to clear.
            if (next.y == node.y && (node == tightStart || clear((node.x + next.x) / 2.0D + 0.5D,
                    node.y, (node.z + next.z) / 2.0D + 0.5D))) {
                neighbors[kept++] = next;
            }
        }
        return kept;
    }
}
