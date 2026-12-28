package io.github.izakyl.folkways.vanilla.pasture;

import io.github.izakyl.folkways.core.item.api.ItemSpec;
import io.github.izakyl.folkways.core.work.api.Amount;
import io.github.izakyl.folkways.core.work.api.Outcome;
import io.github.izakyl.folkways.core.work.api.ToolUse;
import io.github.izakyl.folkways.core.work.api.Worker;
import io.github.izakyl.folkways.core.work.api.Xp;
import io.github.izakyl.folkways.vanilla.farming.FarmPlatform;
import java.util.List;
import java.util.Optional;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.item.ItemStack;

final class ShearNode extends AnimalNode {

    private static final ToolUse SHEARS =
        new ToolUse(FarmPlatform.SHEARS, 1);

    // A sheep gives up to three of its wool.
    private static final List<Amount> FLEECE = List.of(new Amount(ItemSpec.of(ItemTags.WOOL), 6));

    ShearNode(Chore chore) {
        super(PenNode.declare(chore, Herd.Job.SHEAR).tools(SHEARS).leaves(FLEECE).doing(PastureContent.SHEARING)
            .done(), chore);
    }

    @Override
    Outcome work(ServerLevel level, Worker who, Animal beast) {
        var harvest = Shearing.cut(level, beast, who.held(SHEARS.need()));
        if (harvest.isEmpty()) {
            return refuse(PastureRefusal.NOTHING_TO_TAKE);
        }
        List<ItemStack> cut = harvest.get();
        for (ItemStack stack : cut) {
            if (stack.is(ItemTags.WOOL)) {
                double extra = who.effects().value(PastureContent.EXTRA_WOOL);
                stack.grow((int) extra + (level.random.nextDouble() < extra % 1 ? 1 : 0));
                break;
            }
        }
        return new Outcome.Done(List.of(), List.copyOf(cut),
            Optional.of(new Xp(PastureContent.trade(), 1)));
    }
}
