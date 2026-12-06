package io.github.izakyl.folkways.core.build.ship;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import io.github.izakyl.folkways.core.build.draft.HullSocket;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import org.junit.Test;

public final class ShipRouterTest {

    /** A flat deck at y = -1 over x, z in 0..12, with the given blocks standing on it. */
    private record Deck(Set<BlockPos> standing) implements ShipRouter.Space {

        Deck() {
            this(new HashSet<>());
        }

        boolean onDeck(BlockPos at) {
            return at.getX() >= 0 && at.getX() <= 12 && at.getZ() >= 0 && at.getZ() <= 12;
        }

        @Override
        public boolean open(BlockPos at) {
            return at.getY() >= 0 && at.getY() < 8 && at.getX() >= -2 && at.getX() <= 14 && at.getZ() >= -2
                && at.getZ() <= 14 && !standing.contains(at);
        }

        @Override
        public boolean solid(BlockPos at) {
            return at.getY() == -1 && onDeck(at) || standing.contains(at);
        }
    }

    @Test
    public void aCorridorWalksAroundAWall() {
        Deck deck = new Deck();
        for (int z = 0; z <= 8; z++) {
            deck.standing().add(new BlockPos(6, 0, z));
            deck.standing().add(new BlockPos(6, 1, z));
        }
        HullSocket from = new HullSocket(new BlockPos(2, 0, 2), Direction.EAST, HullSocket.WALK);
        HullSocket to = new HullSocket(new BlockPos(10, 0, 2), Direction.WEST, HullSocket.WALK);
        var route = ShipRouter.route(deck, from, List.of(to)).orElseThrow();
        assertEquals(from.approach(), route.cells().getFirst());
        assertEquals(to.approach(), route.cells().getLast());
        assertTrue("it goes round or over the wall", route.cells().stream()
            .anyMatch(at -> at.getZ() < 0 || at.getZ() > 8 || at.getY() >= 2));
        assertTrue("never through it", route.cells().stream().noneMatch(deck.standing()::contains));
        for (int at = 1; at < route.cells().size(); at++) {
            BlockPos step = route.cells().get(at).subtract(route.cells().get(at - 1));
            assertEquals("one cell across at a time", 1, Math.abs(step.getX()) + Math.abs(step.getZ()));
            assertTrue("at most one up or down", Math.abs(step.getY()) <= 1);
        }
    }

    @Test
    public void incompatibleSocketsAreNotJoined() {
        HullSocket from = new HullSocket(new BlockPos(2, 0, 2), Direction.EAST, HullSocket.WALK);
        HullSocket shaft = new HullSocket(new BlockPos(6, 0, 2), Direction.WEST, HullSocket.SHAFT);
        assertTrue(ShipRouter.route(new Deck(), from, List.of(shaft)).isEmpty());
    }

    @Test
    public void socketsThatAlreadyMeetNeedNoConnector() {
        HullSocket a = new HullSocket(new BlockPos(2, 0, 2), Direction.EAST, HullSocket.WALK);
        HullSocket b = new HullSocket(new BlockPos(3, 0, 2), Direction.WEST, HullSocket.WALK);
        assertTrue(ShipRouter.route(new Deck(), a, List.of(b)).orElseThrow().meets());
    }

    @Test
    public void aShaftTurnsOnceAndEntersItsSocketAlongItsAxis() {
        HullSocket from = new HullSocket(new BlockPos(2, 0, 2), Direction.EAST, HullSocket.SHAFT);
        HullSocket to = new HullSocket(new BlockPos(8, 0, 9), Direction.NORTH, HullSocket.SHAFT);
        var route = ShipRouter.route(new Deck(), from, List.of(to)).orElseThrow();
        List<BlockPos> cells = route.cells();
        assertEquals(new BlockPos(3, 0, 2), cells.getFirst());
        assertEquals(new BlockPos(8, 0, 8), cells.getLast());
        int turns = 0;
        for (int at = 2; at < cells.size(); at++) {
            BlockPos a = cells.get(at - 1).subtract(cells.get(at - 2));
            BlockPos b = cells.get(at).subtract(cells.get(at - 1));
            turns += a.equals(b) ? 0 : 1;
        }
        assertEquals("one gearbox", 1, turns);
    }

    @Test
    public void wirelessControlsAreNotSocketKinds() {
        assertTrue(ShipRouter.Mode.of("control").isEmpty());
        assertTrue(ShipRouter.Mode.of("redstone").isEmpty());
    }
}
