package io.github.izakyl.folkways.core.travel.internal.graph;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

import io.github.izakyl.folkways.core.base.PlatformIds;
import io.github.izakyl.folkways.core.travel.api.Fare;
import io.github.izakyl.folkways.core.travel.api.Hop;
import io.github.izakyl.folkways.core.world.api.Realm;
import io.github.izakyl.folkways.core.world.api.Stances;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import org.junit.Test;

public final class IslandsTest {

    private static final ResourceLocation KIND = PlatformIds.vanilla("test");
    private static final Sort WALK = new Sort(KIND, new Bulk(1, 2));
    private static final WorldPos HOME = new WorldPos(new Realm.Frame(new UUID(0, 1)), BlockPos.ZERO);
    private static final WorldPos FAR = HOME.at(BlockPos.ZERO.east(12));
    private static final WorldPos SHIP = new WorldPos(new Realm.Frame(new UUID(0, 2)), BlockPos.ZERO);

    @Test
    public void linksMergeImmediatelyAndRepeatedFreezesDoNotRenewASplit() {
        WayGraph apart = graph(null, 0, false, false);
        assertNotNull(apart.island(HOME));
        assertNotEquals(apart.island(HOME), apart.island(FAR));
        WayGraph together = graph(apart, 1, true, false);
        assertEquals(together.island(HOME), together.island(FAR));
        assertNotEquals(apart.islandRevision(), together.islandRevision());

        WayGraph removed = graph(together, 2, false, false);
        WayGraph waiting = graph(removed, 1 + Islands.GRACE, false, false);
        assertEquals(together.islandRevision(), waiting.islandRevision());
        assertEquals(waiting.island(HOME), waiting.island(FAR));
        WayGraph split = graph(waiting, 2 + Islands.GRACE, false, false);
        assertNotEquals(waiting.islandRevision(), split.islandRevision());
        assertNotEquals(split.island(HOME), split.island(FAR));
        assertEquals(together.island(HOME), together.island(FAR));
    }

    @Test
    public void aNewlyExploredPatchIsUnknownUntilItJoinsOrOutlastsItsGrace() {
        WayGraph start = empty(null, 0);
        WayGraph fresh = graph(start, 1, false, false);
        assertNull(fresh.island(HOME));
        assertNull(fresh.island(FAR));

        WayGraph joined = graph(fresh, 2, true, false);
        WayGraph settled = graph(joined, 1 + Islands.GRACE, true, false);
        assertNotNull(settled.island(HOME));
        assertEquals(settled.island(HOME), settled.island(FAR));

        WayGraph waiting = graph(fresh, Islands.GRACE, false, false);
        assertNull(waiting.island(FAR));
        WayGraph apart = graph(waiting, 1 + Islands.GRACE, false, false);
        assertNotEquals(waiting.islandRevision(), apart.islandRevision());
        assertNotNull(apart.island(HOME));
        assertNotNull(apart.island(FAR));
        assertNotEquals(apart.island(HOME), apart.island(FAR));
    }

    @Test
    public void aCrossingJoinsRealmsAndRedockingRestartsGrace() {
        WayGraph away = graph(null, 0, true, false);
        assertNotEquals(away.island(HOME), away.island(SHIP));
        WayGraph docked = graph(away, 1, true, true);
        assertEquals(docked.island(FAR), docked.island(SHIP));
        WayGraph leaving = graph(docked, 2, true, false);
        WayGraph back = graph(leaving, 3, true, true);
        WayGraph leavingAgain = graph(back, 4, true, false);
        WayGraph waiting = graph(leavingAgain, 2 + Islands.GRACE, true, false);
        assertEquals(waiting.island(FAR), waiting.island(SHIP));
        WayGraph split = graph(waiting, 4 + Islands.GRACE, true, false);
        assertNotEquals(split.island(FAR), split.island(SHIP));
    }

    @Test
    public void aMissingPositionKeepsItsLastIslandForOneGracePeriod() {
        WayGraph graph = graph(null, 0, true, false);
        WorldPos stand = HOME.at(BlockPos.ZERO.north());
        assertNotNull(graph.island(stand));
        WayGraph refrozen = graph(graph, 0, true, false);
        WayGraph missing = empty(refrozen, 1);
        assertEquals(graph.island(stand), missing.island(stand));
        assertNull(missing.island(FAR.at(FAR.cell().east(30))));
        WayGraph waiting = empty(missing, Islands.GRACE);
        assertEquals(graph.island(stand), waiting.island(stand));
        assertNull(empty(waiting, 1 + Islands.GRACE).island(stand));
    }

    private static WayGraph empty(WayGraph old, long now) {
        return new WayGraph(Map.of(), Map.of(), List.of(), Map.of(), new Asked(), new Trodden(), List.of(), now, old);
    }

    private static WayGraph graph(WayGraph old, long at, boolean path, boolean docked) {
        Waypoints land = new Waypoints();
        int a = land.pin(HOME.cell().asLong(), at);
        int b = land.pin(FAR.cell().asLong(), at);
        if (path) {
            land.link(a, b, 10, at);
        }
        Waypoints deck = new Waypoints();
        deck.pin(SHIP.cell().asLong(), at);
        Hop hop = new Hop(KIND, new Stances.Cells(Set.of(FAR)), new Stances.Cells(Set.of(SHIP)), Fare.flat(1));
        return new WayGraph(Map.of(KIND, WALK),
            Map.of(new Tract(WALK, HOME.realm()), land.freeze(at), new Tract(WALK, SHIP.realm()), deck.freeze(at)),
            docked ? List.of(new Crossing(FAR, SHIP, hop, KIND)) : List.of(),
            Map.of(), new Asked(), new Trodden(), List.of(), at, old);
    }
}
