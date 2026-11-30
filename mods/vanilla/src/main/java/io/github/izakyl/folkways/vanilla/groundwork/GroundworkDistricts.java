package io.github.izakyl.folkways.vanilla.groundwork;

import io.github.izakyl.folkways.core.build.DistrictPreparation;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.front.engine.colony.ColonyFront;
import io.github.izakyl.folkways.core.front.engine.colony.ColonySettings;
import net.minecraft.server.MinecraftServer;

/**
 * Groundwork districts worked through ground zones: Core decides what each needs done and when
 * ({@link DistrictPreparation}); here each piece of it becomes a ground zone set to fell, clear or fill, and the
 * zones are then worked as any other.
 */
final class GroundworkDistricts {

    private final Colony colony;
    private final DistrictPreparation preparation;

    GroundworkDistricts(Colony colony) {
        this.colony = colony;
        this.preparation = new DistrictPreparation(colony);
    }

    void advance(MinecraftServer server) {
        ColonyFront front = ColonyFront.of(colony);
        preparation.advance(server, (level, zone, work, cells, haul) -> front.putZone(level, zone,
            GroundworkContent.ZONE, cells, settings(work, haul)));
    }

    private static ColonySettings settings(DistrictPreparation.Work work, boolean haul) {
        return ColonySettings.empty()
            .with(GroundworkContent.CLEAR, new ColonySettings.Value.Flag(work == DistrictPreparation.Work.CLEAR))
            .with(GroundworkContent.FILL, new ColonySettings.Value.Flag(work == DistrictPreparation.Work.FILL))
            .with(GroundworkContent.FELL, new ColonySettings.Value.Flag(work == DistrictPreparation.Work.FELL))
            .with(GroundworkContent.HAUL, new ColonySettings.Value.Flag(haul))
            .with(GroundworkContent.WEED, new ColonySettings.Value.Flag(false))
            .with(GroundworkContent.FLOWERS, new ColonySettings.Value.Flag(false))
            .with(GroundworkContent.FORAGE, new ColonySettings.Value.Flag(false));
    }
}
