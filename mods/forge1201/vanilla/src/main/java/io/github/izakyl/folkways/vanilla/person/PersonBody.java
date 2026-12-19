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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraftforge.registries.RegistryObject;

public final class PersonBody {
    public static final ResourceLocation ID = new ResourceLocation(FolkwaysVanillaMod.ID, "resident");

    public static final RegistryObject<EntityType<ResidentEntity>> RESIDENT = FolkwaysVanillaMod.RESIDENT;

    private PersonBody() {
    }

    public static void declare(Declaring declaring) {
        ForgeImmigration.registerBedUse();
        Map<Stake, Participation> rows = new LinkedHashMap<>(Commands.rows());
        for (String urge : List.of("living", "fear", "breathing", "patrol", "sentry_posts", "damage_control")) {
            rows.put(Stake.urge(new ResourceLocation(FolkwaysVanillaMod.ID, urge)), Participation.ALWAYS);
        }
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
