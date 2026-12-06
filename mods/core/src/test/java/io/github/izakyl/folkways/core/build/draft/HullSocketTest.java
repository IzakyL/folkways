package io.github.izakyl.folkways.core.build.draft;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.neoforged.fml.loading.LoadingModList;
import org.junit.BeforeClass;
import org.junit.Test;

public final class HullSocketTest {

    @BeforeClass
    public static void bootstrap() {
        SharedConstants.tryDetectVersion();
        LoadingModList.of(List.of(), List.of(), List.of(), List.of(), Map.of());
        Bootstrap.bootStrap();
    }

    @Test
    public void aSocketHintRoundTrips() {
        Hint hint = new Hint.Socket(new BlockPos(3, 4, 5), Direction.EAST, HullSocket.WALK, UUID.randomUUID());
        assertEquals(Optional.of(hint), Hint.load(hint.save()));
        assertEquals(new BoundingBox(0, 0, 0, 0, 0, 0), hint.bounds());
        assertEquals(hint.anchor(), new BlockPos(3, 4, 5));
    }

    @Test
    public void aMalformedSocketHintIsRefused() {
        var saved = new Hint.Socket(BlockPos.ZERO, Direction.NORTH, HullSocket.FREE, UUID.randomUUID()).save();
        saved.putString(Hint.TAG_TYPE, "teleporter");
        assertEquals(Optional.empty(), Hint.load(saved));
        saved.putString(Hint.TAG_TYPE, HullSocket.SHAFT);
        saved.putString(Hint.TAG_FACING, "up");
        assertEquals(Optional.empty(), Hint.load(saved));
    }

    @Test
    public void labelsNameTheirTypes() {
        assertEquals(Optional.of("walk"), HullSocket.ofLabel("label:socket:walk"));
        assertEquals(Optional.empty(), HullSocket.ofLabel("socket:control"));
        assertEquals(Optional.empty(), HullSocket.ofLabel("socket:redstone"));
        assertEquals(Optional.empty(), HullSocket.ofLabel("label:socket:teleport"));
        assertEquals(Optional.empty(), HullSocket.ofLabel("label:entry"));
    }

    @Test
    public void likeMeetsLikeForPhysicalSockets() {
        assertTrue(HullSocket.compatible("walk", "walk"));
        assertTrue(HullSocket.compatible("shaft", "shaft"));
        assertFalse(HullSocket.compatible("control", "redstone"));
        assertFalse(HullSocket.compatible("redstone", "control"));
        assertFalse(HullSocket.compatible("redstone", "redstone"));
        assertFalse(HullSocket.compatible("control", "control"));
        assertFalse(HullSocket.compatible("walk", "shaft"));
    }

    @Test
    public void aLabelledDoorFacesOutOfItsModule() {
        // A 3x3 room of cells x 0..2, z 0..2 with a door in its north wall at (1, 0, 0).
        Set<BlockPos> own = new java.util.HashSet<>();
        for (BlockPos at : BlockPos.betweenClosed(0, -1, 0, 2, 2, 2)) {
            boolean wall = at.getY() == -1 || at.getY() == 2 || at.getX() != 1 || at.getZ() != 1;
            if (wall) {
                own.add(at.immutable());
            }
        }
        own.remove(new BlockPos(1, 1, 0));
        var found = HullSocket.labelled(Map.of("label:socket:walk", List.of(new BlockPos(1, 0, 0))), own,
            at -> !own.contains(at));
        assertEquals(List.of(new HullSocket(new BlockPos(1, 0, 0), Direction.NORTH, "walk")), found);
        assertEquals(new BlockPos(1, 0, -1), found.getFirst().approach());
    }

    @Test
    public void theHullShowsDoorsAndShafts() {
        Map<BlockPos, BlockState> blocks = new HashMap<>();
        for (BlockPos at : BlockPos.betweenClosed(0, 0, 0, 6, 0, 6)) {
            blocks.put(at.immutable(), Blocks.STONE.defaultBlockState());
        }
        // A wall along x = 3 with a door in it.
        for (int z = 0; z <= 6; z++) {
            for (int y = 1; y <= 2; y++) {
                blocks.put(new BlockPos(3, y, z), Blocks.STONE.defaultBlockState());
            }
        }
        blocks.put(new BlockPos(3, 1, 3), Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.HALF,
            DoubleBlockHalf.LOWER));
        blocks.put(new BlockPos(3, 2, 3), Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.HALF,
            DoubleBlockHalf.UPPER));
        BoundingBox box = new BoundingBox(0, 0, 0, 6, 3, 6);
        var found = HullSocket.scan(at -> blocks.getOrDefault(at, Blocks.AIR.defaultBlockState()), box);
        // A door joins both its sides.
        assertEquals(Set.of(new HullSocket(new BlockPos(3, 1, 3), Direction.EAST, "walk"),
            new HullSocket(new BlockPos(3, 1, 3), Direction.WEST, "walk")), Set.copyOf(found));
    }
}
