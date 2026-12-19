package io.github.izakyl.folkways.vanilla.person;

import io.github.izakyl.folkways.vanilla.person.ResidentGeoBackend.Crew;
import java.util.List;
import java.util.function.DoubleSupplier;
import net.minecraft.world.entity.Entity;
import software.bernie.geckolib.animation.AnimationState;
import software.bernie.geckolib.constant.DataTickets;
import software.bernie.geckolib.loading.math.MathParser;
import software.bernie.geckolib.model.GeoModel;
import software.bernie.geckolib.model.data.EntityModelData;

abstract class ResidentGeoModel extends GeoModel<Crew> {
    private static final List<String> BLENDED = List.of("move", "work");

    abstract void queries(ResidentEntity resident, EntityModelData head, double animTime, float partialTick);

    abstract void pose(Entity entity, EntityModelData look, float partialTick);

    static void setVariable(String name, DoubleSupplier value) {
        MathParser.setVariable(name, () -> value.getAsDouble());
    }

    @Override
    public void applyMolangQueries(AnimationState<Crew> state, double animTime) {
        if (state.getData(DataTickets.ENTITY) instanceof ResidentEntity resident) {
            queries(resident, state.getData(DataTickets.ENTITY_MODEL_DATA), animTime, state.getPartialTick());
        }
    }

    @Override
    public void setCustomAnimations(Crew crew, long instanceId, AnimationState<Crew> state) {
        super.setCustomAnimations(crew, instanceId, state);
        Entity entity = state.getData(DataTickets.ENTITY);
        if (entity != null) {
            var manager = crew.getAnimatableInstanceCache().getManagerForId(instanceId);
            ResidentGeoBlend.of(manager).apply(manager, BLENDED, getAnimationProcessor().getRegisteredBones(),
                entity.tickCount + state.getPartialTick());
        }
        pose(entity, state.getData(DataTickets.ENTITY_MODEL_DATA), state.getPartialTick());
    }
}
