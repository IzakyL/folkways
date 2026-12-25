package io.github.izakyl.folkways.vanilla.create.elevator;

import io.github.izakyl.folkways.core.base.PlatformIds;
import io.github.izakyl.folkways.core.extension.api.Declaring;
import io.github.izakyl.folkways.core.front.api.Delegation;
import io.github.izakyl.folkways.core.front.api.Enrollment;
import io.github.izakyl.folkways.core.front.api.Registering;
import io.github.izakyl.folkways.core.front.api.Shape;
import io.github.izakyl.folkways.core.shell.create.elevator.CabinMovement;
import io.github.izakyl.folkways.core.shell.create.elevator.CreateElevatorNetwork;
import io.github.izakyl.folkways.core.work.support.walk.ResidentNodeEvaluator;
import java.util.List;
import net.minecraft.resources.ResourceLocation;

public final class ElevatorPlugin {

    public static final ResourceLocation ID = PlatformIds.of("folkways_vanilla", "elevator");
    public static final ResourceLocation BOARDING = PlatformIds.of("folkways_vanilla", "elevator_boarding");
    public static final ResourceLocation RIDING = PlatformIds.of("folkways_vanilla", "elevator_riding");

    private ElevatorPlugin() {
    }

    public static void install() {
        CabinMovement.install(CabinMovement.navigation(ResidentNodeEvaluator::new));
    }

    public static void declare(Declaring event) {
        event.passage(new ElevatorPassage());
        event.colony(ID, scope -> {
            scope.activeWhileHeld(ID);
            Elevators state = new Elevators(scope.colony());
            scope.share(state);
            scope.tick(state::tick);
            scope.closed(state::closed);
        });
    }

    // A pulley is delegated with the same book gesture as a bed, workstation or postbox.
    public static void enroll(Registering event) {
        event.enrollment(ID, new Enrollment(List.of(
            new Delegation(ID, new Shape.Block(CreateElevatorNetwork::isPulley, CreateElevatorNetwork::mainPulley),
                PlatformIds.of("create", "elevator_pulley")))));
    }
}
