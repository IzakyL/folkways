package io.github.izakyl.folkways.core.build;

import static org.junit.Assert.assertEquals;

import io.github.izakyl.folkways.core.world.api.WorldPos;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.fml.loading.LoadingModList;
import net.starlark.java.eval.Starlark;
import net.starlark.java.eval.StarlarkInt;
import org.junit.BeforeClass;
import org.junit.Test;

public final class BuildingViewTest {

    @BeforeClass
    public static void bootstrap() {
        SharedConstants.tryDetectVersion();
        LoadingModList.of(List.of(), List.of(), List.of(), List.of(), Map.of());
        Bootstrap.bootStrap();
    }

    private static Building building(Direction direction) {
        BlockPos anchor = new BlockPos(10, 20, 30);
        return new Building(UUID.randomUUID(), "test", new CompoundTag(), "House",
            WorldPos.of(Level.OVERWORLD, anchor), direction, List.of(anchor, anchor.east(), anchor.south()),
            new Marks(Map.of("part:wall", List.of(anchor, anchor.east()),
                "label:bed", List.of(anchor, anchor.south()))), 0);
    }

    @Test
    public void findIntersectsFilters() throws Exception {
        Building building = building(Direction.NORTH);
        BlockPos anchor = building.anchor().cell();
        var view = new BuildingView(building, "minecraft:overworld", Map.of(
            anchor, Blocks.STONE.defaultBlockState(),
            anchor.east(), Blocks.STONE.defaultBlockState(),
            anchor.south(), Blocks.DIRT.defaultBlockState()));
        assertEquals(2, view.find("minecraft:stone", Starlark.NONE, Starlark.NONE).size());
        assertEquals(1, view.find("minecraft:stone", "wall", "bed").size());
        assertEquals(0, view.find("minecraft:dirt", "wall", "bed").size());
        assertEquals(view.cells().getFirst(), view.find("minecraft:stone", "wall", "bed").getFirst());
    }

    @Test
    public void localRotatesFourWays() throws Exception {
        Map<Direction, String> expected = Map.of(Direction.NORTH, "(12, 21, 33)",
            Direction.EAST, "(7, 21, 32)", Direction.SOUTH, "(8, 21, 27)", Direction.WEST, "(13, 21, 28)");
        for (var entry : expected.entrySet()) {
            var view = new BuildingView(building(entry.getKey()), "minecraft:overworld", Map.of());
            assertEquals(entry.getValue(), view.local(StarlarkInt.of(2), StarlarkInt.of(1), StarlarkInt.of(3)).toString());
        }
    }
}
