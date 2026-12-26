package io.github.izakyl.folkways.vanilla.person;

import com.geckolib.constant.dataticket.DataTicket;
import com.geckolib.renderer.GeoReplacedEntityRenderer;
import com.geckolib.renderer.base.BoneSnapshots;
import com.geckolib.renderer.base.GeoRenderState;
import com.geckolib.renderer.base.RenderPassInfo;
import io.github.izakyl.folkways.vanilla.person.ResidentGeoBackend.Crew;
import io.github.izakyl.folkways.vanilla.person.look.ResidentLook;
import java.util.HashMap;
import java.util.Map;
import java.util.function.DoubleSupplier;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.HumanoidMobRenderer;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.world.phys.Vec3;

abstract class ResidentGeoRenderer extends GeoReplacedEntityRenderer<Crew, ResidentEntity, ResidentGeoRenderer.State> {
    static final DataTicket<ResidentEntity> RESIDENT = DataTicket.create("folkways_resident", ResidentEntity.class);

    static final class State extends HumanoidRenderState implements GeoRenderState {
        private final Map<DataTicket<?>, Object> data = new HashMap<>();
        final Map<String, DoubleSupplier> variables = new HashMap<>();
        ResidentLook.Model appearance;
        Vec3 offset = Vec3.ZERO;
        CarriedDish dish;
        boolean weapon;
        boolean casting;

        // GeckoLib mixes its own backing map into EntityRenderState. Keep reads and writes
        // together when using a custom render state with an explicit getDataMap implementation.
        @Override
        public <D> void addGeckolibData(DataTicket<D> ticket, D value) {
            data.put(ticket, value);
        }

        @Override
        public boolean hasGeckolibData(DataTicket<?> ticket) {
            return data.containsKey(ticket);
        }

        @Override
        public Map<DataTicket<?>, Object> getDataMap() {
            return data;
        }
    }

    ResidentGeoRenderer(EntityRendererProvider.Context context, Crew crew) {
        super(context, new ResidentRig(), crew);
    }

    static float seatHeight(ResidentEntity resident) {
        return (float) resident.getVehicleAttachmentPoint(resident.getVehicle()).y;
    }

    abstract void prepareModel(ResidentEntity resident);

    @Override
    public State createRenderState(Crew crew, ResidentEntity resident) {
        return new State();
    }

    @Override
    public void extractRenderState(ResidentEntity resident, State state, float partialTick) {
        state.appearance = ResidentRig.modelOf(resident).orElseThrow();
        prepareModel(resident);
        super.extractRenderState(resident, state, partialTick);
        state.offset = ResidentGeoBackend.seatOffset(super.getRenderOffset(state), resident, partialTick);
    }

    @Override
    public void addRenderData(Crew crew, ResidentEntity resident, State state, float partialTick) {
        state.addGeckolibData(RESIDENT, resident);
        HumanoidMobRenderer.extractHumanoidRenderState(resident, state, partialTick, itemModelResolver);
        ((ResidentRig) getGeoModel()).extractQueries(state, resident, partialTick);
    }

    @Override
    public void scaleModelForRender(RenderPassInfo<State> pass, float width, float height) {
        withScale(pass.renderState().appearance.scale());
        super.scaleModelForRender(pass, width, height);
    }

    @Override
    public Vec3 getRenderOffset(State state) {
        return state.offset;
    }

    @Override
    public void applyAnimationControllers(RenderPassInfo<State> pass, BoneSnapshots snapshots) {
        ((ResidentRig) getGeoModel()).animate(pass, snapshots, () -> super.applyAnimationControllers(pass, snapshots));
    }
}
