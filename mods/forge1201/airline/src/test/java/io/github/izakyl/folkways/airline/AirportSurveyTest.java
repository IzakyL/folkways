package io.github.izakyl.folkways.airline;

import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class AirportSurveyTest {

    @Test
    public void taxiRouteFollowsThePavementAndRespectsWingspan() {
        BlockPos stand = new BlockPos(0, 65, 0);
        BlockPos pad = stand.east(14);
        var cells = BlockPos.betweenClosedStream(stand.offset(-4, 0, -4), pad.offset(4, 0, 4))
            .map(BlockPos::immutable).toList();
        AirportSurface surface = new AirportSurface() {
            @Override
            public int material(BlockPos pos) {
                return pos.getZ() == 0 ? YELLOW : GRAY;
            }

            @Override
            public boolean loaded(BlockPos pos) {
                return true;
            }
        };
        var graph = GroundAreas.build(surface, cells, List.of(), List.of(new Helipad(pad, 7)),
            List.of(new Airport.Stand(stand, Direction.EAST, 7, 7, 3)));
        assertTrue(graph.reaches(stand, Set.of(pad)));
        var route = graph.edges().get(0);
        assertEquals(stand, route.cells().get(0));
        assertEquals(pad, route.cells().get(route.cells().size() - 1));
        assertEquals(14, route.length());
        assertFalse(graph.reachableFrom(Set.of(pad), route.maxWingspan() + 1).contains(stand));
    }

    @Test
    public void savedAirportKeepsItsGeometryAcrossFrameRelocation() {
        BlockPos tower = new BlockPos(-10, 37, 20);
        var runway = new Runway(tower.south(20), tower.south(20).east(150), 9);
        var pad = new Helipad(tower.west(13), 9);
        var airport = new Airport("East", tower, List.of(runway), List.of(pad), List.of(),
            GroundGraph.empty(), List.of());
        BlockPos offset = new BlockPos(4000, -16, 2000);
        var saved = AirportData.write(airport);
        var relocated = AirportData.read(AirportData.offset(saved, offset));
        assertEquals(tower.offset(offset), relocated.tower());
        assertEquals(pad.center().offset(offset), relocated.helipads().get(0).center());
        assertEquals(runway.firstThreshold().offset(offset), relocated.runways().get(0).firstThreshold());
        assertEquals("09", runway.numberAt(runway.firstThreshold()));
        assertEquals("27", runway.numberAt(runway.secondThreshold()));
        assertEquals(airport, AirportData.read(saved));
    }
}
