package io.github.izakyl.folkways.vanilla.farming;

import io.github.izakyl.folkways.core.facility.api.Facilities;
import io.github.izakyl.folkways.core.item.api.ItemSpec;
import io.github.izakyl.folkways.core.work.api.Need;
import io.github.izakyl.folkways.core.work.api.Outcome;
import io.github.izakyl.folkways.core.work.api.Worker;
import io.github.izakyl.folkways.core.work.api.Workload;
import io.github.izakyl.folkways.core.work.api.Xp;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.BoneMealItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.BonemealableBlock;
import net.minecraftforge.common.util.FakePlayerFactory;

final class BonemealNode extends FarmNode {

    private final Crop crop;
    private final BonemealBudget budget;

    BonemealNode(Chore chore, BonemealBudget budget) {
        super(FarmNode.declare(chore, Workload.Once.of(
                FarmingContent.ticksFor(FarmingContent.CELL_TICKS, chore.job().cells().size()), FarmingContent::haste))
            .needs(List.of(new Need(ItemSpec.of(Items.BONE_MEAL), chore.job().cells().size())))
            .doing(FarmingContent.FERTILIZING).done(), chore);
        this.crop = chore.crop();
        this.budget = budget;
    }

    static boolean valid(ServerLevel level, Crop crop, BlockPos ground) {
        BlockPos base = ground.above();
        if (!level.isLoaded(base) || Facilities.protectedAt(level, ground) || Facilities.protectedAt(level, base)) {
            return false;
        }
        var state = level.getBlockState(base);
        return crop.grows(state) && state.getBlock() instanceof BonemealableBlock growable
            && crop.harvestFrom(level, ground).isEmpty()
            && growable.isValidBonemealTarget(level, base, state, false);
    }

    @Override
    Outcome work(ServerLevel level, Worker who, Job job) {
        List<ItemStack> meal = who.supplied().stream().map(ItemStack::copy).toList();
        int used = 0;
        for (BlockPos base : job.cells()) {
            BlockPos ground = base.below();
            if (!budget.permits(ground) || !budget.canFeed(level, ground) || !valid(level, crop, ground)) continue;
            ItemStack stack = meal.stream().filter(item -> item.is(Items.BONE_MEAL) && !item.isEmpty())
                .findFirst().orElse(ItemStack.EMPTY);
            if (stack.isEmpty()) break;
            var before = level.getBlockState(base);
            ItemStack one = stack.copyWithCount(1);
            if (BoneMealItem.applyBonemeal(one, level, base, FakePlayerFactory.getMinecraft(level))) {
                int consumed = 1 - one.getCount();
                stack.shrink(consumed);
                budget.record(ground, level.getBlockState(base) != before, consumed);
                used += consumed;
                level.levelEvent(1505, base, 0);
            }
        }
        return new Outcome.Done(List.of(), List.of(),
            used == 0 ? Optional.empty() : Optional.of(new Xp(FarmingContent.trade(), used)),
            meal.stream().filter(stack -> !stack.isEmpty()).toList());
    }
}
