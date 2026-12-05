package io.github.izakyl.folkways.vanilla.farming;

import io.github.izakyl.folkways.core.work.api.Amount;
import io.github.izakyl.folkways.core.work.api.Outcome;
import io.github.izakyl.folkways.core.work.api.ToolUse;
import io.github.izakyl.folkways.core.work.api.Worker;
import io.github.izakyl.folkways.core.work.support.Leaves;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;

/** An explicitly selected way to harvest only the roots already claimed by one farm job. */
public interface HarvestMethod {
    boolean supports(Block crop);

    // A method that takes what grows on a stand and leaves the stand itself, such as fruit picked off a tree, says
    // which cells it takes from the stand on this base; the crop's own harvest is not asked.
    default boolean leavesStanding() {
        return false;
    }

    default List<BlockPos> ripe(LevelReader level, BlockPos base) {
        return List.of();
    }

    List<ToolUse> tools();

    default List<Amount> leaves(int roots) {
        return Leaves.room(roots * 5);
    }

    Outcome harvest(ServerLevel level, Worker who, Block crop, List<BlockPos> roots);
}
