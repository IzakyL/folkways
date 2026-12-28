package io.github.izakyl.folkways.vanilla.person;

import com.mojang.blaze3d.vertex.PoseStack;
import io.github.izakyl.folkways.core.base.GameRuntime;
import io.github.izakyl.folkways.vanilla.person.look.ResidentLook;
import io.github.izakyl.folkways.vanilla.person.look.ResidentLooks;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.world.phys.Vec3;

/** Each extracted frame owns its choice of model, even when many residents are submitted together. */
public final class ResidentRenderer extends EntityRenderer<ResidentEntity, ResidentRenderer.State> {
    private final CastLineRenderer castLine = new CastLineRenderer();
    private final ResidentSkinRenderer wide;
    private final ResidentSkinRenderer slim;
    private final EntityRenderer<ResidentEntity, ?> modelBackend;

    public ResidentRenderer(EntityRendererProvider.Context context) {
        super(context);
        shadowRadius = 0.5F;
        wide = new ResidentSkinRenderer(context, castLine, false);
        slim = new ResidentSkinRenderer(context, castLine, true);
        modelBackend = GameRuntime.isLoaded("geckolib") ? ResidentGeoBackend.create(context, castLine) : null;
    }

    static final class State extends EntityRenderState {
        Drawing<?> drawing;
        Vec3 water;
    }

    private record Drawing<S extends EntityRenderState>(EntityRenderer<ResidentEntity, S> renderer, S state) {
        void submit(PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera) {
            renderer.submit(state, pose, collector, camera);
        }

        Vec3 offset() {
            return renderer.getRenderOffset(state);
        }
    }

    @Override
    public State createRenderState() {
        return new State();
    }

    @Override
    public void extractRenderState(ResidentEntity resident, State state, float partialTick) {
        super.extractRenderState(resident, state, partialTick);
        state.drawing = extract(backendFor(resident), resident, partialTick);
        state.water = CastLineRenderer.waterOffset(resident, partialTick, state.drawing.offset());
    }

    private static <S extends EntityRenderState> Drawing<S> extract(EntityRenderer<ResidentEntity, S> renderer,
            ResidentEntity resident, float partialTick) {
        return new Drawing<>(renderer, renderer.createRenderState(resident, partialTick));
    }

    @Override
    public void submit(State state, PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera) {
        castLine.begin(state.water, pose);
        state.drawing.submit(pose, collector, camera);
        castLine.submit(state.water, pose, collector, state.lightCoords, camera);
    }

    @Override
    public boolean shouldRender(ResidentEntity resident, Frustum frustum, double x, double y, double z) {
        return backendFor(resident).shouldRender(resident, frustum, x, y, z);
    }

    @Override
    public Vec3 getRenderOffset(State state) {
        return state.drawing.offset();
    }

    private EntityRenderer<ResidentEntity, ?> backendFor(ResidentEntity resident) {
        var appearance = ResidentLooks.of(resident).appearance();
        if (modelBackend != null && appearance instanceof ResidentLook.Model model && ResidentGeoBackend.loaded(model)) {
            return modelBackend;
        }
        return appearance.skin().arms() == ResidentLook.Arms.SLIM ? slim : wide;
    }
}
