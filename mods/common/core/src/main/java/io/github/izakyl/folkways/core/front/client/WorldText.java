package io.github.izakyl.folkways.core.front.client;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;

public final class WorldText {

    @FunctionalInterface
    public interface Provider {
        void render(Vec3 camera, Frustum frustum, float partialTick);
    }

    private static final List<Provider> PROVIDERS = new ArrayList<>();

    private WorldText() {
    }

    public static void register(Provider provider) {
        PROVIDERS.add(provider);
    }

    public static void queue(Vec3 anchor, Component text, Vec3 camera) {
        WorldCards.queue(anchor, List.of(new ColonyLookCard.Row.Text(text.getString(), ColonyLookCard.TEXT_COLOR)),
            0.025F, WorldCards.Look.PLATE, camera);
    }

    public static void queueBubble(Vec3 anchor, Component text, Vec3 camera) {
        WorldCards.queue(anchor, List.of(new ColonyLookCard.Row.Text(text.getString(), ColonyLookCard.TEXT_COLOR)),
            0.025F, WorldCards.Look.BUBBLE, camera);
    }

    static void collect(OverlayFrame frame, Frustum frustum) {
        for (var provider : List.copyOf(PROVIDERS)) {
            provider.render(frame.camera(), frustum, frame.partialTick());
        }
    }
}
