package io.github.izakyl.folkways.vanilla.person.ambient;

import io.github.izakyl.folkways.core.resident.api.Doing;
import io.github.izakyl.folkways.core.resident.api.Doings;
import io.github.izakyl.folkways.core.resident.api.WorkGesture;
import io.github.izakyl.folkways.vanilla.person.ResidentEntity;
import io.github.izakyl.folkways.vanilla.person.ambient.AmbientLife.Outcome;
import java.util.EnumSet;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.phys.Vec3;

/** Plays one scene after another. */
final class AmbientRoutine extends Goal {

    private static final double PACE = 0.8;
    private static final int BEAT = 25;
    private static final int PAUSE = 20;
    private static final int TRIES = 4;
    private static final int LONGEST_WALK = 1200;

    private final ResidentEntity resident;
    private final AmbientLife life;
    private AmbientScene scene;
    private boolean there;
    private int elapsed;
    private int walked;
    private int tries;
    private int pause;

    AmbientRoutine(ResidentEntity resident, AmbientLife life) {
        this.resident = resident;
        this.life = life;
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    @Override
    public boolean canUse() {
        return !resident.isPassenger();
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void stop() {
        clear(finish(Outcome.INTERRUPTED));
        pause = 0;
    }

    @Override
    public void tick() {
        if (pause > 0) {
            pause--;
            return;
        }
        if (scene == null || there && elapsed >= scene.ticks()) {
            next();
        }
        if (scene == null) {
            return;
        }
        if (there) {
            perform();
        } else {
            walk();
        }
    }

    private void next() {
        AmbientScene previous = finish(Outcome.COMPLETED);
        if (!resident.isAlive()) {
            return;
        }
        AmbientScene following = life.next(resident).orElse(null);
        if (!resident.isAlive()) {
            return;
        }
        // Asleep, the body lies on the pillow, some way from where it got in.
        if (following != null && previous != null && following.continues(previous)
                && (resident.isSleeping() || near(previous.at(), 1.5))) {
            scene = following;
            elapsed = 0;
            return;
        }
        clear(previous);
        scene = following;
        if (following == null) {
            pause = PAUSE;
            return;
        }
        if (!following.hand().isEmpty()) {
            resident.presentHeldItem(following.hand().copy());
        }
        setOut();
    }

    private void setOut() {
        there = false;
        walked = 0;
        tries = 0;
        resident.setDoing(scene.laden() ? Doing.open(Doings.CARRYING)
            : Doing.heading(scene.doing().what(), scene.doing().about(), Doing.Wares.NONE));
    }

    private void walk() {
        if (near(scene.at(), 0.6)) {
            arrive();
            return;
        }
        if (++walked > LONGEST_WALK) {
            giveUp();
            return;
        }
        if (!resident.getNavigation().isDone()) {
            return;
        }
        // The path ran out, or was never found: someone stands in the way, or a door has just shut.
        if (tries++ == TRIES) {
            if (near(scene.at(), 1.5)) {
                arrive();
            } else {
                giveUp();
            }
            return;
        }
        BlockPos at = scene.at();
        resident.getNavigation().moveTo(resident.getNavigation().createPath(at, 0), PACE);
        pause = tries == 1 ? 0 : PAUSE / 2;
    }

    private void giveUp() {
        clear(finish(Outcome.UNREACHABLE));
        pause = PAUSE;
    }

    private void arrive() {
        there = true;
        elapsed = 0;
        resident.getNavigation().stop();
        resident.setDoing(scene.doing());
        resident.workGesture(scene.gesture());
        scene.gesture().present(resident, scene.focus());
    }

    private void perform() {
        if (!resident.isSleeping()) {
            if (!near(scene.at(), 1.5)) {
                scene.gesture().release(resident);
                resident.workGesture(WorkGesture.NONE);
                setOut();
                return;
            }
            scene.focus().ifPresent(focus ->
                resident.getLookControl().setLookAt(focus.getX() + 0.5, focus.getY() + 0.5, focus.getZ() + 0.5));
            scene.gesture().perform(resident, elapsed % BEAT, scene.focus().orElse(scene.at()));
        }
        elapsed++;
    }

    // Removal can bypass Goal.stop(). Avoid touching the world when its chunk is already unloading.
    void interrupt() {
        finish(Outcome.INTERRUPTED);
    }

    private AmbientScene finish(Outcome outcome) {
        AmbientScene previous = scene;
        scene = null;
        if (previous != null) {
            life.finished(resident, previous, outcome);
        }
        return previous;
    }

    private void clear(AmbientScene previous) {
        if (previous == null || !resident.isAlive()) {
            return;
        }
        previous.gesture().release(resident);
        resident.getNavigation().stop();
        resident.clearHandPresentation();
        resident.clearDoing();
        there = false;
    }

    private boolean near(BlockPos position, double reach) {
        Vec3 at = Vec3.atBottomCenterOf(position);
        double x = resident.getX() - at.x;
        double z = resident.getZ() - at.z;
        return x * x + z * z < reach * reach && Math.abs(resident.getY() - at.y) < 1.1;
    }
}
