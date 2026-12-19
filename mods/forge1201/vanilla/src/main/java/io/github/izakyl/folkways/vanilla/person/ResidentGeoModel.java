package io.github.izakyl.folkways.vanilla.person;

import software.bernie.geckolib.core.animation.AnimationState;
import software.bernie.geckolib.model.GeoModel;

// GeckoLib 4.8 calls applyMolangQueries with the shared animatable. Keep this draw's
// state available to the query callback, including the particular resident being rendered.
abstract class ResidentGeoModel extends GeoModel<ResidentGeoBackend.Crew> {
    private AnimationState<ResidentGeoBackend.Crew> current;

    @Override
    public void handleAnimations(ResidentGeoBackend.Crew crew, long id, AnimationState<ResidentGeoBackend.Crew> state) {
        var previous = current;
        current = state;
        try {
            super.handleAnimations(crew, id, state);
        } finally {
            current = previous;
        }
    }

    @Override
    public final void applyMolangQueries(ResidentGeoBackend.Crew crew, double animTime) {
        super.applyMolangQueries(crew, animTime);
        if (current != null) {
            applyMolangQueries(current, animTime);
        }
    }

    abstract void applyMolangQueries(AnimationState<ResidentGeoBackend.Crew> state, double animTime);
}
