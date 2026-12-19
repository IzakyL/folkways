package io.github.izakyl.folkways.vanilla.person;

import io.github.izakyl.folkways.core.base.PlatformIds;
import io.github.izakyl.folkways.core.combat.api.Commands;
import io.github.izakyl.folkways.core.extension.api.Declaring;
import io.github.izakyl.folkways.core.resident.api.Locomotions;
import io.github.izakyl.folkways.core.resident.api.Participation;
import io.github.izakyl.folkways.core.resident.api.ResidentKind;
import io.github.izakyl.folkways.core.resident.api.ResidentKinds;
import io.github.izakyl.folkways.core.resident.api.Stake;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Supplier;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;

public final class PersonBody {
    public static final ResourceLocation ID = PlatformIds.of("folkways_vanilla", "resident");
    private static final EntityType<ResidentEntity> TYPE = EntityType.Builder
        .of(ResidentEntity::new, MobCategory.MISC)
        .sized(0.6F, 1.95F)
        .clientTrackingRange(8)
        .build(ID.toString());

    public static final Supplier<EntityType<ResidentEntity>> RESIDENT = () -> TYPE;

    private PersonBody() {
    }

    public static void register() {
        Registry.register(BuiltInRegistries.ENTITY_TYPE, ID, TYPE);
        FabricDefaultAttributeRegistry.register(TYPE, ResidentEntity.createAttributes());
        ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
            if (entity instanceof ResidentEntity resident) {
                resident.enteredLevel();
            }
        });
        ServerEntityEvents.ENTITY_UNLOAD.register((entity, level) -> {
            if (entity instanceof ResidentEntity resident) {
                resident.endCombat();
            }
        });
    }

    public static void declare(Declaring declaring) {
        declaring.residentKind(ResidentKind.growing(ID, Locomotions.named(Locomotions.WALKING))
            .taking(rows()).withWorkDefaults());
    }

    public static ResidentKind person() {
        return ResidentKinds.of(ID).orElseThrow(() ->
            new IllegalStateException(ID + " is asked for before it has been declared"));
    }

    private static Map<Stake, Participation> rows() {
        Map<Stake, Participation> rows = new LinkedHashMap<>();
        PersonContent.addUrges(rows);
        rows.putAll(Commands.rows());
        return rows;
    }
}
