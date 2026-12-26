package io.github.izakyl.folkways.core.front.engine.operation;

import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.facility.api.Operations;
import io.github.izakyl.folkways.core.facility.api.Trial;
import io.github.izakyl.folkways.core.equipment.api.EquipmentProfiles;
import io.github.izakyl.folkways.core.facility.api.ResidentSettings;
import io.github.izakyl.folkways.core.front.api.ui.Inks;
import io.github.izakyl.folkways.core.front.engine.colony.Residents;
import io.github.izakyl.folkways.core.resident.api.Body;
import io.github.izakyl.folkways.core.resident.api.WorkRule;
import io.github.izakyl.folkways.core.vocation.api.Vocations;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;

/** Puts what a {@link Trial} would do to residents into words, for whoever decides on it. */
public final class TrialEffects {
    private TrialEffects() {
    }

    /** A line for each thing that changes; none when no resident would notice. */
    public static List<Component> lines(Colony colony, MinecraftServer server, Trial trial) {
        Map<UUID, Optional<Body>> bodies = new HashMap<>();
        var effects = trial.effects((resident, vocation) -> bodies
            .computeIfAbsent(resident, id -> Residents.of(colony, server, id))
            .flatMap(body -> Vocations.of(vocation).flatMap(body.licences()::trade).map(body.licences()::own))
            .orElse(WorkRule.FOLLOW));
        List<Component> lines = new ArrayList<>();
        line(lines, "equipment", effects.equipment());
        misarmed(colony, server, trial).ifPresent(lines::add);
        line(lines, "hours", effects.hours());
        line(lines, "engage", effects.engage());
        line(lines, "work", effects.work());
        if (effects.lost().size() == 1) {
            Operations.find(colony, effects.lost().iterator().next()).ifPresent(lost ->
                line(lines, "fewer.one", effects.fewer(), lost.shownTitle(colony)));
        } else {
            line(lines, "fewer", effects.fewer(), effects.lost().size());
        }
        line(lines, "more", effects.more());
        named(lines, "idle", effects.idle().stream().map(id -> Residents.name(trial, server, id)).toList());
        named(lines, "deserted", effects.deserted().stream().flatMap(id -> Operations.find(trial, id).stream())
            .map(facility -> facility.shownTitle(trial)).toList());
        return lines;
    }

    // The worst of it by name, in red, as nothing else would say who can do nothing and what stands idle.
    private static void named(List<Component> lines, String key, List<Component> names) {
        if (!names.isEmpty()) {
            lines.add(Component.translatable("folkways.effects." + key, SettingsDiff.names(names)).withStyle(ink -> ink.withColor(Inks.BAD & 0xFFFFFF)));
        }
    }

    /** Names the loaded residents whose new equipment profile holds weapons they cannot use. */
    public static Optional<Component> misarmed(Colony colony, MinecraftServer server, Trial trial) {
        EquipmentProfiles profiles = colony.service(EquipmentProfiles.ID, EquipmentProfiles.class).orElse(null);
        if (profiles == null) {
            return Optional.empty();
        }
        ResidentSettings before = ResidentSettings.read(colony);
        ResidentSettings after = ResidentSettings.read(trial);
        List<Component> names = new ArrayList<>();
        for (var resident : colony.residents()) {
            Optional<UUID> chosen = after.equipment(resident.id()).value();
            if (!chosen.equals(before.equipment(resident.id()).value())
                && chosen.flatMap(profiles::get).flatMap(profile -> Residents.of(colony, server, resident.id())
                    .filter(body -> !profile.unusable(body).isEmpty())).isPresent()) {
                names.add(Residents.name(trial, server, resident.id()));
            }
        }
        List<Component> lines = new ArrayList<>();
        named(lines, "misarmed", names);
        return lines.stream().findFirst();
    }

    private static void line(List<Component> lines, String key, int residents, Object... more) {
        if (residents > 0) {
            Object[] told = new Object[more.length + 1];
            told[0] = residents;
            System.arraycopy(more, 0, told, 1, more.length);
            lines.add(Component.translatable("folkways.effects." + key, told));
        }
    }
}
