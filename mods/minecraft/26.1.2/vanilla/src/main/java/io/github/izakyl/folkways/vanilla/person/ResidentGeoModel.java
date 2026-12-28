package io.github.izakyl.folkways.vanilla.person;

import com.geckolib.animation.state.BoneSnapshot;
import com.geckolib.loading.math.MathParser;
import com.geckolib.model.GeoModel;
import com.geckolib.renderer.base.BoneSnapshots;
import com.geckolib.renderer.base.RenderPassInfo;
import io.github.izakyl.folkways.vanilla.person.ResidentGeoBackend.Crew;
import io.github.izakyl.folkways.vanilla.person.ResidentGeoRenderer.State;
import java.util.List;
import java.util.Optional;
import java.util.function.DoubleSupplier;
import net.minecraft.world.entity.Entity;

abstract class ResidentGeoModel extends GeoModel<Crew> {
    record EntityModelData(float headPitch, float netHeadYaw) {
    }

    private State extracting;
    private BoneSnapshots snapshots;
    private List<BoneSnapshot> bones;

    abstract void queries(ResidentEntity resident, EntityModelData head, double animTime, float partialTick);

    abstract void pose(Entity entity, EntityModelData look, float partialTick);

    void extractQueries(State state, ResidentEntity resident, float partialTick) {
        extracting = state;
        try {
            queries(resident, new EntityModelData(-state.xRot, -state.yRot), state.getAnimatableAge(), partialTick);
        } finally {
            extracting = null;
        }
    }

    void setVariable(String name, DoubleSupplier value) {
        // The parser is global. A deferred pass must read the values captured for its own resident.
        extracting.variables.put(name, value);
        MathParser.setVariable(name, controller -> controller.renderState() instanceof State state
            && state.variables.containsKey(name) ? state.variables.get(name).getAsDouble() : 0);
    }

    void animate(RenderPassInfo<State> pass, BoneSnapshots updates, Runnable controllers) {
        snapshots = updates;
        try {
            controllers.run();
            bones = pass.model().boneLookup().get().values().stream().map(updates::get).toList();
            State state = pass.renderState();
            ResidentEntity entity = state.getGeckolibData(ResidentGeoRenderer.RESIDENT);
            ResidentGeoBlend.apply(entity.getId(), this, state.ageInTicks);
            pose(entity, new EntityModelData(-state.xRot, -state.yRot), state.getPartialTick());
        } finally {
            snapshots = null;
            bones = null;
        }
    }

    Optional<BoneSnapshot> getBone(String name) {
        return snapshots == null ? Optional.empty() : snapshots.get(name);
    }

    List<BoneSnapshot> bones() {
        return bones;
    }
}
