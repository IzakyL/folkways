package io.github.izakyl.folkways.core.plan.internal;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import io.github.izakyl.folkways.core.travel.api.Island;
import io.github.izakyl.folkways.core.travel.internal.Faring;
import io.github.izakyl.folkways.core.travel.internal.Ways;
import io.github.izakyl.folkways.core.resident.api.Resident;
import io.github.izakyl.folkways.core.world.api.Realm;
import io.github.izakyl.folkways.core.world.api.Stand;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import org.junit.Test;

public final class IslandsTest {

    private static final WorldPos HOME = new WorldPos(new Realm.Frame(new UUID(0, 1)), BlockPos.ZERO);
    private static final WorldPos FAR = HOME.at(BlockPos.ZERO.east(8));
    private static final WorldPos UNEXPLORED = HOME.at(BlockPos.ZERO.east(9));

    @Test
    public void aStoreStaysConnectedWhileAnyOfItsFootingsIsUnexplored() {
        Islands islands = new Islands(ways(Map.of(HOME, new Island(1), FAR, new Island(2))));
        Set<Stand> home = Set.of(new Stand(HOME));
        assertFalse(islands.connected(Set.of(new Stand(FAR)), FAR, home, HOME));
        assertTrue(islands.connected(Set.of(new Stand(FAR), new Stand(UNEXPLORED)), FAR, home, HOME));
        assertTrue(islands.connected(home, HOME, Set.of(new Stand(FAR), new Stand(UNEXPLORED)), FAR));
    }

    private static Ways ways(Map<WorldPos, Island> known) {
        return new Ways() {
            @Override
            public Island island(WorldPos where) {
                return known.get(where);
            }

            @Override
            public Faring journey(Resident who, WorldPos from, Set<WorldPos> goals) {
                return Faring.LATER;
            }

            @Override
            public Faring anyoneReaches(Set<WorldPos> goals) {
                return Faring.LATER;
            }
        };
    }
}
