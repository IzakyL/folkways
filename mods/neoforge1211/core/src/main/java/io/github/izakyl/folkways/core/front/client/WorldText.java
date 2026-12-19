package io.github.izakyl.folkways.core.front.client;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

public final class WorldText {

    private static final List<Consumer<RenderLevelStageEvent>> PROVIDERS = new ArrayList<>();

    private WorldText() {
    }

    public static void register(Consumer<RenderLevelStageEvent> provider) {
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

    static void collect(RenderLevelStageEvent event) {
        for (var provider : List.copyOf(PROVIDERS)) {
            provider.accept(event);
        }
    }
}
