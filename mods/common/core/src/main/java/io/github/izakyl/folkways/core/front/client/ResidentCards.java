package io.github.izakyl.folkways.core.front.client;

import io.github.izakyl.folkways.core.card.api.notice.Line;
import io.github.izakyl.folkways.core.front.api.ui.OverheadTools;
import io.github.izakyl.folkways.core.front.client.ColonyLookCard.Row;
import io.github.izakyl.folkways.core.front.engine.net.LookLines;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

final class ResidentCards {
    private static final double RANGE = 32.0D;
    // The view from above stands far off, often well past the walking range, and residents still need their cards.
    private static final double OVERHEAD_RANGE = 96.0D;
    private static final float SCALE = 0.025F;
    private static final double HEAD_ROOM = 0.5D;

    private ResidentCards() {
    }

    /** Queues a card over each resident in range; {@link WorldCards#flush} draws them with the zone cards. */
    static void render(OverlayFrame frame, Frustum frustum) {
        List<LookLines> looks = ColonyLookState.residents();
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null || minecraft.player == null) {
            return;
        }
        if (!Overhead.on()) {
            var lines = ColonyLookState.building(minecraft);
            if (!lines.isEmpty()) {
                Aim.cell(minecraft.player).ifPresent(pos -> WorldCards.queue(
                    Vec3.atCenterOf(pos).add(0, 0.75, 0), ColonyLookCard.rows(lines), SCALE,
                    WorldCards.Look.PLATE, frame.camera()));
            }
        }
        if (looks.isEmpty() || !Layer.RESIDENTS.cards()) {
            return;
        }

        boolean overhead = Overhead.on();
        OverheadTools.Handler handler = overhead ? OverheadTools.selectedHandler().orElse(null) : null;
        for (LookLines look : looks) {
            Entity resident = minecraft.level.getEntity(look.entityId());
            if (resident == null || overhead && handler != null && !handler.showResidentCard(resident.getUUID())) {
                continue;
            }
            queue(frame, frustum, resident, look.lines());
        }
    }

    /** Queues an extension's entity card before the normal world-card flush, with the book's layer and range. */
    static boolean queue(OverlayFrame frame, Frustum frustum, Entity entity, List<Line> lines) {
        Minecraft minecraft = Minecraft.getInstance();
        if (ShadowPass.active()
                || ColonyDebugState.focused(entity.getId())
                || minecraft.player == null || ColonyHighlightState.shownColonyId(minecraft.player) == null
                || !Layer.RESIDENTS.cards() || !frustum.isVisible(entity.getBoundingBox())) {
            return false;
        }
        float partialTick = frame.partialTick();
        Vec3 camera = frame.camera();
        Vec3 anchor = entity.getPosition(partialTick).add(0.0D, entity.getBbHeight() + HEAD_ROOM, 0.0D);
        List<Row> rows = ColonyLookCard.rows(lines).stream().filter(row -> !(row instanceof Row.Bar)).toList();
        double range = Overhead.on() ? OVERHEAD_RANGE : RANGE;
        if (anchor.distanceToSqr(camera) > range * range || rows.isEmpty()) {
            return false;
        }
        WorldCards.queue(anchor, rows, SCALE, WorldCards.Look.PLATE, camera);
        return true;
    }
}
