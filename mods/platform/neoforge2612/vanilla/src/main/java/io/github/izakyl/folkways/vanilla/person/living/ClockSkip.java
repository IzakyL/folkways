package io.github.izakyl.folkways.vanilla.person.living;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.clock.ClockTimeMarker;
import net.neoforged.neoforge.common.util.ClockAdjustment;

/** How far a night's sleep is about to move the clock, which the event tells only as a marker to move to. */
final class ClockSkip {
    private ClockSkip() {
    }

    static long ticks(ServerLevel level, ClockAdjustment adjustment) {
        long now = level.getDefaultClockTime();
        if (adjustment instanceof ClockAdjustment.Relative relative) {
            return relative.ticks();
        }
        if (adjustment instanceof ClockAdjustment.Absolute absolute) {
            return absolute.ticks() - now;
        }
        if (!(adjustment instanceof ClockAdjustment.Marker wanted)) {
            return 0;
        }
        List<ClockTimeMarker> found = new ArrayList<>();
        var clock = level.dimensionType().defaultClock();
        level.registryAccess().lookupOrThrow(Registries.TIMELINE).listElements()
            .forEach(timeline -> timeline.value().registerTimeMarkers((key, marker) -> {
                if (key.equals(wanted.marker()) && clock.filter(marker.clock()::equals).isPresent()) {
                    found.add(marker);
                }
            }));
        // As in the clock itself, a marker declared later takes the place of an earlier one.
        return found.isEmpty() ? 0 : found.get(found.size() - 1).resolveTimeToMoveTo(now) - now;
    }
}
