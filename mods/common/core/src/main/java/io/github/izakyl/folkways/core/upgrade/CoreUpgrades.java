package io.github.izakyl.folkways.core.upgrade;

import io.github.izakyl.folkways.core.base.persist.upgrade.Upgrades;

public final class CoreUpgrades {
    private CoreUpgrades() {
    }

    public static void register() {
        Upgrades.part("core/claims", new V2_Claims());
        V3_Namespaces.register();
        V5_Namespaces.register();
        V6_BuildNamespaces.register();
        Upgrades.part("core/card_sides", new V6_CardSides());
        Upgrades.part("core/seat_stance", new V5_SeatStance());
        Upgrades.part("core/facilities", new V5_Facilities());
        Upgrades.part("core/comfort_fields", new V7_ComfortFields());
        Upgrades.part("core/profile_duty", new V9_ProfileDuty());
        Upgrades.part("core/seat_posts", new V10_SeatPosts());
        Upgrades.part("core/vehicle_seats", new V10_VehicleSeats());
        Upgrades.part("core/resident_settings", new V11_ResidentSettings());
        Upgrades.part("core/work_rules", new V11_WorkRules());
        V12_StoreNamespace.register();
    }
}
