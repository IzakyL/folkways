package io.github.izakyl.folkways.vanilla.person;

import io.github.izakyl.folkways.core.combat.api.Commands;
import io.github.izakyl.folkways.core.extension.api.Declaring;
import io.github.izakyl.folkways.core.extension.api.Relating;
import io.github.izakyl.folkways.core.resident.api.Locomotions;
import io.github.izakyl.folkways.core.resident.api.Participation;
import io.github.izakyl.folkways.core.resident.api.ResidentKind;
import io.github.izakyl.folkways.core.resident.api.ResidentKinds;
import io.github.izakyl.folkways.core.resident.api.Stake;
import io.github.izakyl.folkways.core.travel.api.Passages;
import io.github.izakyl.folkways.core.vocation.api.Vocations;
import io.github.izakyl.folkways.vanilla.FolkwaysVanillaMod;
import io.github.izakyl.folkways.vanilla.person.walk.BreathingPresence;
import io.github.izakyl.folkways.vanilla.person.walk.Walking;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;

public final class PersonBody {
    public static final ResourceLocation ID = new ResourceLocation(FolkwaysVanillaMod.ID, "resident");

    private PersonBody() {
    }

    public static void declare(Declaring declaring) {
        declaring.locomotion(Walking.INSTANCE);
        BreathingPresence.declare(declaring);
        Map<Stake, Participation> rows = new LinkedHashMap<>(Commands.rows());
        rows.put(Stake.urge(BreathingPresence.ID), Participation.ALWAYS);
        declaring.residentKind(ResidentKind.growing(ID, Locomotions.named(Locomotions.WALKING))
            .taking(rows).withWorkDefaults());
    }

    public static void relate(Relating relating) {
        for (ResourceLocation trade : Vocations.ids()) {
            relating.defaultParticipation(ID, Stake.vocation(trade), Participation.OPTIONAL);
        }
        for (ResourceLocation way : Passages.ids()) {
            relating.defaultParticipation(ID, Stake.passage(way), Participation.OPTIONAL);
        }
    }

    public static ResidentKind person() {
        return ResidentKinds.of(ID).orElseThrow();
    }
}
