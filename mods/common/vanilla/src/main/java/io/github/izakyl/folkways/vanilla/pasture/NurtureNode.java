package io.github.izakyl.folkways.vanilla.pasture;

import io.github.izakyl.folkways.core.item.api.ItemSpec;
import io.github.izakyl.folkways.core.work.api.Need;
import io.github.izakyl.folkways.core.work.api.Outcome;
import io.github.izakyl.folkways.core.work.api.Worker;
import io.github.izakyl.folkways.core.work.api.Xp;
import io.github.izakyl.folkways.core.world.api.PersistentTags;
import java.util.List;
import java.util.Optional;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.animal.Animal;

final class NurtureNode extends AnimalNode {
    private final java.util.UUID assigned;
    @Override public Optional<java.util.UUID> worker() { return Optional.of(assigned); }
    NurtureNode(Chore chore, ItemSpec food, java.util.UUID assigned) {
        super(PenNode.declare(chore, Herd.Job.NURTURE).needs(new Need(food, 1))
            .doing(PastureContent.FEEDING).done(), chore);
        this.assigned = assigned;
    }

    @Override
    Outcome work(ServerLevel level, Worker who, Animal beast) {
        double bonus = who.effects().value(PastureContent.BABY_GROWTH);
        if (!beast.isBaby() || PersistentTags.get(beast).getBoolean(BreedingPerks.NURTURED)
                || bonus <= 0 || who.supplied().stream().mapToInt(stack -> stack.isEmpty()
                    || !beast.isFood(stack) ? 0 : stack.getCount()).sum() != 1) {
            return refuse(PastureRefusal.NOT_FEEDABLE);
        }
        // Normal feeding advances ten percent; the specialist additionally removes its stated share.
        int remaining = -beast.getAge();
        beast.setAge(-Math.max(0, (int) Math.round(remaining * .9 * (1 - bonus))));
        PersistentTags.get(beast).putBoolean(BreedingPerks.NURTURED, true);
        return new Outcome.Done(List.of(), List.of(), Optional.of(new Xp(PastureContent.trade(), 1)));
    }
}
