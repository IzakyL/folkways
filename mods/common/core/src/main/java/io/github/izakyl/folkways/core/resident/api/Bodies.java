package io.github.izakyl.folkways.core.resident.api;

import io.github.izakyl.folkways.core.vocation.api.Vocation;
import io.github.izakyl.folkways.core.effect.Effects;
import io.github.izakyl.folkways.core.effect.Stats;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;

public final class Bodies {

    public interface StateSource {

        BodyStateAccess state(Body body);

        Licences licences(Body body);

        Optional<UUID> colonyOf(Entity entity);
    }

    private static StateSource states;

    private Bodies() {
    }

    public static void install(StateSource source) {
        states = Objects.requireNonNull(source);
    }

    static BodyStateAccess state(Body body) {
        return states.state(body);
    }

    static Licences licences(Body body) {
        return states.licences(body);
    }

    public static Optional<UUID> colonyOf(Entity entity) {
        return states.colonyOf(entity);
    }

    public static Optional<Body> of(Entity entity) {
        return ResidentKinds.of(BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()))
            .flatMap(kind -> kind.read(entity));
    }

    public static void credit(Body body, Vocation vocation, int amount, RandomSource random) {
        if (!(body.kind().growth() instanceof ResidentKind.Growth.Climbs)) {
            return;
        }
        state(body).credit(vocation.id(), amount, random);
        body.refreshEffects();
    }

    public static void worked(Body body, Vocation vocation, int ticks, RandomSource random) {
        if (!(body.kind().growth() instanceof ResidentKind.Growth.Climbs)) {
            return;
        }
        double adjusted = ticks * body.effects().value(Stats.PROFICIENCY, vocation.id());
        int whole = (int) adjusted;
        state(body).worked(vocation.id(), whole + (adjusted > whole && random.nextDouble() < adjusted - whole ? 1 : 0), random);
        body.refreshEffects();
    }

    // Sets the body's attributes and pack to what its effects make them.
    public static void carry(Body body) {
        Effects effects = body.effects();
        body.pack().bind(body);
        body.pack().applyCapacityMultiplier(effects.value(Stats.PACK_ROOM));
        BodyAttributes.carry(body, effects);
    }

    public static void shed(Body body) {
        BodyAttributes.shed(body);
    }
}
