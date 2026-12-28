package io.github.izakyl.folkways.core.equipment.internal;

import io.github.izakyl.folkways.core.base.PlatformIds;
import io.github.izakyl.folkways.core.colony.api.Equipment;
import io.github.izakyl.folkways.core.colony.api.PackKeeps;
import io.github.izakyl.folkways.core.combat.api.VehicleProfiles;
import io.github.izakyl.folkways.core.combat.internal.VehicleProfilePage;
import io.github.izakyl.folkways.core.equipment.api.EquipmentKits;
import io.github.izakyl.folkways.core.equipment.api.EquipmentProfiles;
import io.github.izakyl.folkways.core.equipment.api.EquipmentSuppliers;
import io.github.izakyl.folkways.core.extension.api.Declaring;
import io.github.izakyl.folkways.core.facility.api.ResidentSettings;
import io.github.izakyl.folkways.core.front.api.ColonyPanel;
import io.github.izakyl.folkways.core.front.api.Enrollment;
import io.github.izakyl.folkways.core.front.api.Registering;
import io.github.izakyl.folkways.core.front.api.Schema;
import io.github.izakyl.folkways.core.front.api.ui.Bay;
import io.github.izakyl.folkways.core.front.api.ui.Editor;
import io.github.izakyl.folkways.core.front.api.ui.RegisteringUi;
import io.github.izakyl.folkways.core.resident.api.KitProviders;
import java.util.List;

/** One equipment profile per resident: slots worn and personal inventory supplied by Core. */
final class EquipmentContent {

    private EquipmentContent() {
    }

    static void install() {
        KitProviders.holding(EquipmentKits::held);
        KitProviders.worn(EquipmentKits::worn);
        EquipmentSuppliers.register(PlatformIds.of("folkways_core", "personal_equipment"),
            new PersonalEquipmentPreview());
        ResidentSettings.onEquipment((colony, resident) -> colony.service(EquipmentProfiles.ID, ProfileLedger.class)
            .ifPresent(ledger -> ledger.changed(resident)));
    }

    static void declare(Declaring event) {
        Equipment.register(EquipmentProfiles.ID, CarriedKit::armor);
        PackKeeps.add(CarriedKit::keeps);
        event.colony(EquipmentProfiles.ID, context -> {
            ProfileLedger ledger = new ProfileLedger(context.colony());
            context.share(ledger);
            context.tick(ledger.carried()::tick);
        });
    }

    static void register(Registering event) {
        event.enrollment(VehicleProfiles.ID, new Enrollment(List.of(), Schema.none()));
        event.enrollment(EquipmentProfiles.ID, new Enrollment(List.of(), Schema.none()));
    }

    static void ui(RegisteringUi event) {
        event.inlay(Bay.RESIDENT, EquipmentProfiles.ID, EquipmentInlay::new);
        event.editor(ColonyPanel.Page.RESIDENTS, new Editor(EquipmentProfiles.ID, "folkways.equipment.title",
            PlatformIds.vanilla("armor_stand"), 560, 404, EquipmentPage::new));
        event.editor(ColonyPanel.Page.RESIDENTS, new Editor(VehicleProfiles.ID, "combat.vehicle.profile",
            PlatformIds.vanilla("minecart"), 420, 300, VehicleProfilePage::new));
    }
}
