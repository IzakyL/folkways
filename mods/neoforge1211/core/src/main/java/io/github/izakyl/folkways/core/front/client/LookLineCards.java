package io.github.izakyl.folkways.core.front.client;

import io.github.izakyl.folkways.core.card.api.notice.Line;
import java.util.List;
import net.minecraft.world.entity.Entity;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

public final class LookLineCards {
    private LookLineCards() {
    }

    public static boolean queue(RenderLevelStageEvent event, Entity entity, List<Line> lines) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) {
            return false;
        }
        var frame = new OverlayFrame(event.getPoseStack(), event.getCamera().getPosition(),
            event.getPartialTick().getGameTimeDeltaPartialTick(false));
        return ResidentCards.queue(frame, event.getFrustum(), entity, lines);
    }
}
