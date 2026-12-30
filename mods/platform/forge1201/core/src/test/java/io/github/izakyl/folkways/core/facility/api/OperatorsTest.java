package io.github.izakyl.folkways.core.facility.api;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.Test;

import static org.junit.Assert.*;

public class OperatorsTest {

    @Test
    public void bothOperatorListsMustAllowTheAssignment() {
        var worker = UUID.randomUUID();
        var other = UUID.randomUUID();
        var mill = UUID.randomUUID();
        var furnace = UUID.randomUUID();
        Operators operators = new Operators(Map.of(mill, Access.only(Set.of(worker), Set.of())),
            Map.of(worker, Access.only(Set.of(mill), Set.of())), ResidentGroups.EMPTY, FacilityGroups.EMPTY);
        assertTrue(operators.permissions(worker).allows(mill));
        assertFalse(operators.permissions(other).allows(mill));
        assertFalse(operators.permissions(worker).allows(furnace));
        assertTrue(operators.permissions(other).allows(furnace));
    }
}
