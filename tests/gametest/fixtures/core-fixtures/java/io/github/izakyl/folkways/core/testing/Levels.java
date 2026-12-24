package io.github.izakyl.folkways.core.testing;

import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.facility.api.GroupTree;
import io.github.izakyl.folkways.core.facility.api.ResidentSettings;
import io.github.izakyl.folkways.core.resident.api.WorkRule;
import io.github.izakyl.folkways.core.resident.api.WorkingHours;
import io.github.izakyl.folkways.core.vocation.api.Keenness;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.resources.ResourceLocation;

/** Sets one level of the resident settings the way the player would, for tests about something else. */
public final class Levels {
    private Levels() {
    }

    /** Has the whole colony take up a vocation before any other. */
    public static void first(Colony colony, ResourceLocation vocation) {
        work(colony, GroupTree.COLONY, vocation, true, Keenness.FIRST);
    }

    public static void work(Colony colony, UUID scope, ResourceLocation vocation, boolean allowed, Keenness priority) {
        edited(ResidentSettings.edit(colony, scope,
            level -> level.work(vocation, new WorkRule(Optional.of(allowed), Optional.of(priority)))));
    }

    public static void hours(Colony colony, UUID scope, Optional<WorkingHours> hours) {
        edited(ResidentSettings.edit(colony, scope, level -> level.hours(hours)));
    }

    public static void engage(Colony colony, UUID scope, boolean engage) {
        edited(ResidentSettings.edit(colony, scope, level -> level.engage(Optional.of(engage))));
    }

    private static void edited(boolean accepted) {
        if (!accepted) {
            throw new AssertionError("there is no such level to set");
        }
    }
}
