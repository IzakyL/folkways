package io.github.izakyl.folkways.vanilla.compost;

import io.github.izakyl.folkways.core.base.PlatformIds;
import io.github.izakyl.folkways.core.colony.api.Colonies;
import io.github.izakyl.folkways.core.extension.api.Declaring;
import io.github.izakyl.folkways.core.facility.api.DefinedFacilities;
import io.github.izakyl.folkways.core.front.api.Delegation;
import io.github.izakyl.folkways.core.front.api.Enrollment;
import io.github.izakyl.folkways.core.front.api.Registering;
import io.github.izakyl.folkways.core.front.api.Shape;
import io.github.izakyl.folkways.core.mechanics.api.Mechanics;
import io.github.izakyl.folkways.vanilla.farming.FarmingContent;
import java.util.List;
import java.util.Optional;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Blocks;

public final class CompostContent {
    public static final ResourceLocation ID = PlatformIds.of("folkways_vanilla", "composting");
    // Keep the original declaration key so existing marked composters remain registered.
    public static final ResourceLocation POINT = PlatformIds.of("folkways_vanilla", "compost");
    private CompostContent() { }

    public static void coverageChanged(DefinedFacilities.CoverageChanged change) {
        Colonies.all(change.server()).forEach(colony -> colony.service(ID, CompostPresence.class)
            .ifPresent(presence -> presence.coverageChanged(change.server())));
    }

    public static void declare(Declaring event) {
        CompostPrefab.register();
        Mechanics.station(Mechanics.Station.block(Blocks.COMPOSTER, POINT, FarmingContent.VOCATION,
                List.of(), List.of(Component.translatable("folkways.mechanics.compost"))));
        event.colony(ID, scope -> {
            scope.activeWhileHeld(POINT);
            SeedSupport seeds = new SeedSupport(scope.colony(), scope.server());
            CompostPresence state = new CompostPresence(scope.colony(), scope.server(), seeds);
            scope.share(state);
            scope.watch(POINT, state);
            scope.tick(state::tick);
            scope.closed(state::closed);
        });
    }

    public static void enroll(Registering event) {
        event.holding(POINT, colony -> colony.service(ID, CompostPresence.class).map(state -> state));
        event.enrollment(ID, new Enrollment(List.of(new Delegation(POINT,
            new Shape.Point(state -> state.is(Blocks.COMPOSTER)), PlatformIds.vanilla("composter"))),
            CompostSettings.SCHEMA));
        event.panel(ID, colony -> Optional.of(new SeedReservePanel(colony)));
    }
}
