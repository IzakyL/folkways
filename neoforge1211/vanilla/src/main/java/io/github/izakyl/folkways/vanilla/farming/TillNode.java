package io.github.izakyl.folkways.vanilla.farming;

import io.github.izakyl.folkways.core.work.api.LaborRefusal;
import io.github.izakyl.folkways.core.facility.api.Facilities;
import io.github.izakyl.folkways.core.item.api.ItemSpec;
import io.github.izakyl.folkways.core.work.api.Amount;
import io.github.izakyl.folkways.core.work.api.Outcome;
import io.github.izakyl.folkways.core.work.api.ToolNeed;
import io.github.izakyl.folkways.core.work.api.ToolUse;
import io.github.izakyl.folkways.core.work.api.WorkNoise;
import io.github.izakyl.folkways.core.work.api.Worker;
import io.github.izakyl.folkways.core.work.api.Workload;
import io.github.izakyl.folkways.core.work.api.Xp;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.common.ItemAbilities;

final class TillNode extends FarmNode {

    private static final ToolUse HOE = ToolUse.of(new ToolNeed.Ability(ItemAbilities.HOE_TILL));

    private final Crop crop;

    // A weed pulled off the ground may leave a seed.
    private static final List<Amount> WEED_SEED = List.of(
        new Amount(ItemSpec.of(ResourceLocation.withDefaultNamespace("wheat_seeds")), 1));

    private final Tillage.Clearing clearing;

    TillNode(Chore chore, Tillage.Clearing clearing) {
        super(FarmNode.declare(chore, Workload.Once.of(FarmingContent.CELL_TICKS,
            FarmingContent::haste)).tools(HOE).leaves(WEED_SEED).doing(FarmingContent.TILLING).done(), chore);
        this.crop = chore.crop();
        this.clearing = clearing;
    }

    @Override
    Outcome work(ServerLevel level, Worker who, Job job) {
        BlockPos ground = job.cell();
        if (!level.isLoaded(ground)) {
            return refuse(FarmRefusal.NOTHING_TO_WORK);
        }
        ItemStack hoe = who.held(HOE.need());
        BlockState state = level.getBlockState(ground);
        if (!crop.canTill(level, ground, state, hoe, clearing)) {
            return Outcome.done();
        }
        List<WorkNoise> heard = new ArrayList<>();
        List<ItemStack> taken = new ArrayList<>();
        BlockPos above = ground.above();
        BlockState weeds = level.getBlockState(above);
        if (clearing.clearsForTilling(weeds)) {
            if (Facilities.protectedAt(level, above)) {
                return Outcome.failed(LaborRefusal.PROTECTED_FACILITY);
            }
            taken.addAll(Yield.take(level, who.body(), above, weeds));
            heard.add(WorkNoise.broke(above, weeds));
        }
        Optional<BlockState> turned = crop.tilled(level, ground, state, hoe);
        if (turned.isEmpty()) {
            return new Outcome.Done(heard, taken, Optional.empty());
        }
        // Vanilla's first pass on rooted dirt yields one hanging root; later passes yield nothing.
        if (state.is(Blocks.ROOTED_DIRT)) {
            taken.add(new ItemStack(Items.HANGING_ROOTS));
        }
        level.setBlock(ground, turned.get(), 3);
        heard.add(WorkNoise.placed(ground, turned.get()));
        return new Outcome.Done(heard, taken,
            Optional.of(new Xp(FarmingContent.trade(), 1)));
    }
}
