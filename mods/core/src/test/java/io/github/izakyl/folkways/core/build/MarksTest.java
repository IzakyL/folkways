package io.github.izakyl.folkways.core.build;

import static org.junit.Assert.assertEquals;

import io.github.izakyl.folkways.core.base.persist.Reader;
import io.github.izakyl.folkways.core.build.draft.Draft;
import io.github.izakyl.folkways.core.build.draft.Extent;
import java.util.List;
import java.util.Map;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.fml.loading.LoadingModList;
import org.junit.BeforeClass;
import org.junit.Test;

public final class MarksTest {

    @BeforeClass
    public static void bootstrap() {
        SharedConstants.tryDetectVersion();
        LoadingModList.of(List.of(), List.of(), List.of(), List.of(), Map.of());
        Bootstrap.bootStrap();
    }

    @Test
    public void ofDraft() {
        var state = Blocks.COBBLESTONE.defaultBlockState();
        var floor = new Draft.Source("base", "floor", List.of("hall"));
        var post = new Draft.Source("post", "column", List.of("hall", "post"));
        var draft = new Draft(Extent.of(3, 2, 1).orElseThrow(), List.of(
            new Draft.Cell(BlockPos.ZERO, state, floor),
            new Draft.Cell(BlockPos.ZERO.east(), state, floor),
            new Draft.Cell(BlockPos.ZERO.above(), state, post),
            new Draft.Cell(BlockPos.ZERO.east(2), state)));
        assertEquals(Map.of(
            "part:floor", List.of(BlockPos.ZERO, BlockPos.ZERO.east()),
            "part:column", List.of(BlockPos.ZERO.above()),
            "label:hall", List.of(BlockPos.ZERO, BlockPos.ZERO.east(), BlockPos.ZERO.above()),
            "label:post", List.of(BlockPos.ZERO.above())), Marks.of(draft).cells());
    }

    @Test
    public void roundTrip() {
        var marks = new Marks(Map.of("part:floor", List.of(BlockPos.ZERO, new BlockPos(-12, 64, 7)),
            "label:hall", List.of(BlockPos.ZERO)));
        assertEquals(marks, Marks.load(Reader.of(marks.save())));
        assertEquals(Marks.EMPTY, Marks.load(Reader.of(Marks.EMPTY.save())));
    }
}
