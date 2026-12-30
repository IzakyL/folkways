package io.github.izakyl.folkways.core.front.api;

import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.facility.api.Facilities;
import io.github.izakyl.folkways.core.facility.api.control.Value;
import io.github.izakyl.folkways.core.front.engine.colony.ColonySettings;
import io.github.izakyl.folkways.core.front.engine.colony.ZoneDrafts;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;

/**
 * Draws a registered {@link Delegation} for a colony without a player. Call on the server thread. Parameters use
 * the facility card's values, with the delegation's defaults for missing settings. Pass an empty map for all defaults.
 *
 * <p>An unavailable kind, wrong shape or size outside its limits gives an empty result. Calls to {@code zone}
 * and {@code path} always make new holdings. Use {@code ensureZone} or {@code ensurePath} to reuse a holding
 * of the same kind with the same world positions and effective settings, even one drawn by a player.
 * Keep the id to find or erase a drawing through {@link Fronts#of}.
 */
public final class DrawnFacilities {

    /** A reused facility belongs to its original creator. Only clean up drawings this call created. */
    public record Result<T>(T view, boolean created) {
    }

    private DrawnFacilities() {
    }

    /** Draws the box between the two corners, including both. */
    public static Optional<ZoneView> zone(Colony colony, ServerLevel level, ResourceLocation kind,
            BlockPos first, BlockPos second, Map<String, Value> parameters) {
        return ZoneDrafts.zone(level, colony, kind, first, second, ColonySettings.ofParameters(parameters))
            .map(ZoneView.class::cast);
    }

    /** Draws exactly these cells, leaving gaps untouched. */
    public static Optional<ZoneView> zone(Colony colony, ServerLevel level, ResourceLocation kind,
            Set<BlockPos> cells, Map<String, Value> parameters) {
        return ZoneDrafts.zone(level, colony, kind, cells, ColonySettings.ofParameters(parameters))
            .map(ZoneView.class::cast);
    }

    /** Draws a route through two or more points, in order. */
    public static Optional<PathView> path(Colony colony, ServerLevel level, ResourceLocation kind,
            List<BlockPos> points, Map<String, Value> parameters) {
        return ZoneDrafts.path(level, colony, kind, points, ColonySettings.ofParameters(parameters))
            .map(PathView.class::cast);
    }

    /** Reuses a matching zone or creates the inclusive box. Corner order does not matter. */
    public static Optional<Result<ZoneView>> ensureZone(Colony colony, ServerLevel level, ResourceLocation kind,
            BlockPos first, BlockPos second, Map<String, Value> parameters) {
        return ZoneDrafts.drawZone(level, colony, kind, first, second, ColonySettings.ofParameters(parameters),
            ZoneDrafts.Duplicates.REUSE).map(result -> new Result<>(result.view(), result.created()));
    }

    /** Reuses a matching zone or draws exactly these cells, leaving gaps untouched. */
    public static Optional<Result<ZoneView>> ensureZone(Colony colony, ServerLevel level, ResourceLocation kind,
            Set<BlockPos> cells, Map<String, Value> parameters) {
        return ZoneDrafts.drawZone(level, colony, kind, cells, ColonySettings.ofParameters(parameters),
            ZoneDrafts.Duplicates.REUSE).map(result -> new Result<>(result.view(), result.created()));
    }

    /** Reuses a matching route or draws a new one. Point order matters. */
    public static Optional<Result<PathView>> ensurePath(Colony colony, ServerLevel level, ResourceLocation kind,
            List<BlockPos> points, Map<String, Value> parameters) {
        return ZoneDrafts.drawPath(level, colony, kind, points, ColonySettings.ofParameters(parameters),
            ZoneDrafts.Duplicates.REUSE).map(result -> new Result<>(result.view(), result.created()));
    }

    /** The facilities a demolition box would affect. Drawing from code does not ask for confirmation. */
    public static List<Facilities.Source> affected(ServerLevel level, ResourceLocation kind,
            BlockPos first, BlockPos second, Map<String, Value> parameters) {
        return ZoneDrafts.affected(level, kind, first, second, ColonySettings.ofParameters(parameters));
    }
}
