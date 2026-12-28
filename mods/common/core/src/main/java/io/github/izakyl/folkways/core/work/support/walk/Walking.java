package io.github.izakyl.folkways.core.work.support.walk;

import io.github.izakyl.folkways.core.resident.api.Conveyance;
import io.github.izakyl.folkways.core.resident.api.Locomotion;
import io.github.izakyl.folkways.core.resident.api.Locomotions;
import io.github.izakyl.folkways.core.resident.api.MobControls;
import io.github.izakyl.folkways.core.resident.api.RefusalKind;
import io.github.izakyl.folkways.core.resident.api.Search;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.WrappedGoal;
import net.minecraft.world.level.pathfinder.NodeEvaluator;

/** Walking on foot, the gait of every resident kind that names {@link Locomotions#WALKING}. */
public final class Walking implements Locomotion {

    public static final Walking INSTANCE = new Walking();

    private Walking() {
    }

    @Override
    public ResourceLocation id() {
        return Locomotions.WALKING;
    }

    @Override
    public Conveyance along(double speed, RefusalKind lost) {
        return new OnFoot(speed, lost);
    }

    @Override
    public NodeEvaluator newEvaluator(Search search) {
        ResidentNodeEvaluator evaluator =
            new ResidentNodeEvaluator(search.from().orElse(null));
        evaluator.setCanPassDoors(true);
        evaluator.setCanOpenDoors(true);
        // FloatGoal enables this on the live navigation too. Planning must share that water rule.
        evaluator.setCanFloat(true);
        return evaluator;
    }

    @Override
    public void fit(Mob body) {
        if (body.getNavigation().getClass() != ResidentPathNavigation.class) {
            MobControls.navigation(body, new ResidentPathNavigation(body, body.level()));
            MobControls.moveControl(body, new ResidentMoveControl(body));
        }
        if (!opensDoorways(body)) {
            body.goalSelector.addGoal(1, new OpenDoorwayGoal(body));
        }
    }

    private static boolean opensDoorways(Mob body) {
        for (WrappedGoal wrapped : body.goalSelector.getAvailableGoals()) {
            if (wrapped.getGoal() instanceof OpenDoorwayGoal) {
                return true;
            }
        }
        return false;
    }
}
