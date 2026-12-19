package io.github.izakyl.folkways.vanilla.carts;

import io.github.izakyl.folkways.core.shell.carts.CartClearance;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.pathfinder.Node;

class CartNodeEvaluator extends CartPathTypes {
    CartNodeEvaluator(@Nullable BlockPos start) {
        super(start);
    }

    @Override
    protected double radius() {
        return CartClearance.RADIUS;
    }

    @Override
    public int getNeighbors(Node[] neighbors, Node node) {
        int count = super.getNeighbors(neighbors, node);
        int kept = 0;
        for (int i = 0; i < count; i++) {
            Node next = neighbors[i];
            // No jumps, drops or climbs: sample the edge too, so diagonal nodes cannot cut a wall.
            if (next.y == node.y && clear((node.x + next.x) / 2.0D + 0.5D,
                    node.y, (node.z + next.z) / 2.0D + 0.5D)) {
                neighbors[kept++] = next;
            }
        }
        return kept;
    }
}
