package io.github.izakyl.folkways.core.build.draft;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import io.github.izakyl.folkways.core.build.Blueprint;
import io.github.izakyl.folkways.core.build.BlueprintBlock;
import io.github.izakyl.folkways.core.build.BlueprintVolume;
import io.github.izakyl.folkways.core.build.draft.DesignSource.Instance;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.fml.loading.LoadingModList;
import org.junit.BeforeClass;
import org.junit.Test;

public final class DesignSourceTest {
    private static final ResourceLocation ID = ResourceLocation.parse("local:workshop");

    @BeforeClass
    public static void bootstrap() {
        SharedConstants.tryDetectVersion();
        LoadingModList.of(List.of(), List.of(), List.of(), List.of(), Map.of());
        Bootstrap.bootStrap();
    }

    @Test
    public void preservesEditedSourceKnobsAndPathAndExplicitRouting() {
        CompoundTag knobs = new CompoundTag();
        knobs.putBoolean("drive", true);
        knobs.putString("material", "minecraft:spruce");
        knobs.putInt("height", -3);
        CompoundTag items = new CompoundTag();
        items.putString("name", "mixed \"woods\"");
        knobs.put("floor", items);
        String source = """
            # 工坊
            def draw(site):
                message = "line\\nnext"
                return []
            """;
        var first = new Instance(ID, source, null, knobs, new Vec3i(11, 12, 13),
            new BlockPos(-3, 0, -12), Direction.EAST, List.of());
        var second = new Instance(ID, null, null, new CompoundTag(), new Vec3i(1, 1, 1),
            BlockPos.ZERO, Direction.NORTH, List.of(BlockPos.ZERO, BlockPos.ZERO.west(4)));
        var parts = List.of(first, second);
        String text = DesignSource.write(parts);
        assertEquals(parts, DesignSource.read(text).orElseThrow());
        assertTrue(text.contains("route([part_1, part_2])"));
        var plain = DesignSource.parse(DesignSource.write(parts, false)).orElseThrow();
        assertFalse(plain.route());
        assertEquals(parts, plain.parts());
        assertTrue(DesignSource.parse(text.replace("    return [part_1", "    # keep\n    return [part_1")).isEmpty());
        assertTrue(DesignSource.parse(text.replace("point(-3,", "point(1 - 4,")).isEmpty());
        assertTrue(DesignSource.parse(text.replace("route([part_1, part_2])", "route([part_1])")).isEmpty());
    }

    @Test
    public void reopensThePlacedBlueprintWithoutShelfAccess() {
        var block = new BlueprintBlock(BlockPos.ZERO, Blocks.BRICKS.defaultBlockState());
        var blueprint = new Blueprint(UUID.randomUUID(), "Wall", List.of(block),
            BlueprintVolume.of(2, 3, 4).orElseThrow(), 0);
        var placed = new Instance(ID, null, blueprint, new CompoundTag(), blueprint.volume().size(),
            BlockPos.ZERO.north(2), Direction.NORTH, List.of());
        String text = DesignSource.write(List.of(placed));
        var restored = DesignSource.read(text).orElseThrow().getFirst();
        assertEquals(placed.origin(), restored.origin());
        assertEquals(placed.size(), restored.size());
        assertEquals(blueprint.blocks(), restored.blueprint().blocks());
        assertEquals(text, DesignSource.write(List.of(restored)));
    }
}
