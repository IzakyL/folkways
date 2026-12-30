package io.github.izakyl.folkways.core.front.engine.colony;

import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.front.api.Delegation;
import io.github.izakyl.folkways.core.front.api.Shape;
import io.github.izakyl.folkways.core.front.engine.Enrollments;
import io.github.izakyl.folkways.core.inventory.api.port.StoreAccess;
import io.github.izakyl.folkways.core.inventory.internal.ProxyStores;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import java.util.Collection;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;

// Which block delegation the book hands a block over under: a particular one first, a fallback only when no
// particular one takes it.
public final class ColonySites {

    private ColonySites() {
    }

    public static Optional<Delegation> accepting(Level level, BlockPos pos) {
        return accepting(Enrollments.delegations(), level, pos);
    }

    public record Candidate(Delegation kind, BlockPos anchor) {
        // Sweeps and script writes take only actual block entities or points.
        public boolean present(Level level) {
            return level.isLoaded(anchor) && (kind.shape() instanceof Shape.Point || level.getBlockEntity(anchor) != null);
        }

        // Single-site registration also accepts an explicit storage ledger without a block entity.
        public boolean canRegister(ServerLevel level) {
            return present(level) || level.isLoaded(anchor) && StoreAccess.ledger(level, anchor);
        }

        public Optional<Component> proxyRefusal(ServerLevel level, Colony colony) {
            return ProxyStores.refusal(level.getServer(), colony, kind.id(), WorldPos.of(level, anchor));
        }
    }

    public static Optional<Candidate> candidate(Level level, BlockPos pos) {
        return accepting(level, pos).map(kind -> new Candidate(kind, anchor(kind.shape()).of(level, pos).immutable()));
    }

    // The cell a block is held under, so either half of a double chest names the same member.
    public static BlockPos anchor(Level level, BlockPos pos) {
        return accepting(level, pos)
            .map(delegation -> anchor(delegation.shape()).of(level, pos))
            .orElse(pos);
    }

    public static Shape.Block.Anchor anchor(Shape shape) {
        return shape instanceof Shape.Point point ? point.anchor() : ((Shape.Block) shape).anchor();
    }

    private static Optional<Delegation> accepting(Collection<Delegation> declared, Level level, BlockPos pos) {
        if (!level.isLoaded(pos)) {
            return Optional.empty();
        }
        Delegation fallback = null;
        for (Delegation delegation : declared) {
            if (delegation.shape() instanceof Shape.Point point && point.accepts().test(level, pos)) return Optional.of(delegation);
            if (delegation.shape() instanceof Shape.Block block && block.accepts().test(level, pos)) {
                if (!block.fallback()) {
                    return Optional.of(delegation);
                }
                if (fallback == null) {
                    fallback = delegation;
                }
            }
        }
        return Optional.ofNullable(fallback);
    }
}
