package io.github.izakyl.folkways.core.plan.internal;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import io.github.izakyl.folkways.core.facility.api.Operators;
import io.github.izakyl.folkways.core.work.api.ToolPolicy;
import io.github.izakyl.folkways.core.resident.api.Resident;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.resources.ResourceLocation;
import org.junit.Test;

/** The schedule's time gate in front of the work a resident may be offered. */
public final class FitnessScheduleTest {

    private static final Resident WHO = new Resident(UUID.fromString("00000000-0000-0000-0000-00000000000a"),
        ResourceLocation.fromNamespaceAndPath("folkways_vanilla", "resident"));
    private static final UUID OTHER = UUID.fromString("00000000-0000-0000-0000-00000000000b");

    // A hand with no step to judge: the time gate is the first thing Fitness asks, and no step means no tool
    // policy, licence or facility is ever read.
    private static Crew.Hand hand(boolean workTime) {
        return new Crew.Hand(WHO, null, 27, 27, 1.0, List.of(), List.of(), Optional.empty(), List.of(),
            new ToolPolicy(Map.of()), null, false, Operators.Permissions.OPEN, workTime);
    }

    @Test
    public void aHandOffScheduleIsUnfitWhateverElseWouldAllowIt() {
        assertEquals(Optional.of(Fitness.Unfit.OFF_SCHEDULE),
            Fitness.of(hand(false), new Fitness.Work(List.of(), Set.of(), 0)));
    }

    @Test
    public void aHandOnScheduleIsJudgedAsBefore() {
        assertEquals(Optional.empty(), Fitness.of(hand(true), new Fitness.Work(List.of(), Set.of(), 0)));
    }

    @Test
    public void theTimeGateComesBeforeEveryOtherRefusal() {
        Fitness.Work boundElsewhere = new Fitness.Work(List.of(), Set.of(OTHER), 0);
        assertEquals(Optional.of(Fitness.Unfit.OFF_SCHEDULE), Fitness.of(hand(false), boundElsewhere));
        assertEquals(Optional.of(Fitness.Unfit.BOUND_ELSEWHERE), Fitness.of(hand(true), boundElsewhere));
    }

    @Test
    public void aHandReadWithoutTheScheduleStaysFreeToWork() {
        Crew.Hand legacy = new Crew.Hand(WHO, null, 27, 27, 1.0, List.of(), List.of(), Optional.empty(), List.of(),
            new ToolPolicy(Map.of()), null, false, Operators.Permissions.OPEN);
        assertTrue(legacy.workTime());
        assertEquals(Optional.empty(), Fitness.of(legacy, new Fitness.Work(List.of(), Set.of(), 0)));
    }
}
