package io.github.izakyl.folkways.core.runtime;

import io.github.izakyl.folkways.core.facility.api.DefinedFacilities;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.gametest.framework.GameTestHelper;

/** Author an operation using the same definition as a player or an assistant. */
public final class VehicleFacilityFixture {
    private VehicleFacilityFixture() {
    }

    public static void driver(GameTestHelper helper, DefinedFacilities facilities, UUID vehicle) {
        define(helper, facilities, vehicle, "driver", "deliver", "ground",
            Map.of("use", "folkways_core:move_to", "with", Map.of("drive", "destination")));
    }

    public static void loader(GameTestHelper helper, DefinedFacilities facilities, UUID vehicle) {
        define(helper, facilities, vehicle, "loader", "load", "item",
            Map.of("use", "folkways_core:deposit", "with", Map.of("into", List.of("cargo"))));
    }

    private static void define(GameTestHelper helper, DefinedFacilities facilities, UUID vehicle,
            String name, String command, String pick, Map<String, Object> routine) {
        var parts = facilities.facility(vehicle).orElseThrow();
        helper.assertTrue(parts.card().elements().isEmpty() && parts.routines().isEmpty() && parts.switches().isEmpty(),
            "a loaded vehicle only supplies parts");
        var data = new LinkedHashMap<>(parts.data());
        data.put("name", name);
        data.put("routines", Map.of(command, routine));
        data.put("triggers", Map.of(command, Map.of("kind", "manual", "routine", command)));
        var target = Map.of("target", command, "pick", pick, "default", true);
        data.put("ui", Map.of("card", Map.of("control", List.of(target))));
        var issues = facilities.apply(facilities.preview(name, Optional.of(data)));
        helper.assertTrue(issues.isEmpty(), "the vehicle facility supplies its own card: " + issues);
    }
}
