package io.github.izakyl.folkways.vanilla.person;

import io.github.izakyl.folkways.core.base.PlatformIds;
import io.github.izakyl.folkways.core.combat.api.Commands;
import io.github.izakyl.folkways.core.extension.api.Declaring;
import io.github.izakyl.folkways.core.resident.api.Locomotions;
import io.github.izakyl.folkways.core.resident.api.Participation;
import io.github.izakyl.folkways.core.resident.api.ResidentKind;
import io.github.izakyl.folkways.core.resident.api.ResidentKinds;
import io.github.izakyl.folkways.core.resident.api.Stake;
import io.github.izakyl.folkways.vanilla.FolkwaysVanillaMod;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraftforge.registries.RegistryObject;

public final class PersonBody {
    public static final ResourceLocation ID = PlatformIds.of(FolkwaysVanillaMod.ID, "resident");

    public static final RegistryObject<EntityType<ResidentEntity>> RESIDENT = FolkwaysVanillaMod.RESIDENT;

    private PersonBody() {
    }

    public static void declare(Declaring declaring) {
        ForgeImmigration.registerBedUse();
        Map<Stake, Participation> rows = new LinkedHashMap<>(Commands.rows());
        PersonContent.addUrges(rows);
        declaring.residentKind(ResidentKind.growing(ID, Locomotions.named(Locomotions.WALKING))
            .taking(rows).withWorkDefaults());
    }

    public static ResidentKind person() {
        return ResidentKinds.of(ID).orElseThrow();
    }
}
