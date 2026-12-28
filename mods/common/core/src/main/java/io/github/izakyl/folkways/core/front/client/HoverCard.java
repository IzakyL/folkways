package io.github.izakyl.folkways.core.front.client;

import io.github.izakyl.folkways.core.front.api.ui.OverheadTools;
import io.github.izakyl.folkways.core.front.api.ui.Plates;
import io.github.izakyl.folkways.core.front.api.ui.Signs;
import io.github.izakyl.folkways.core.front.api.ui.UiGlyphs;
import io.github.izakyl.folkways.core.front.client.ColonyLookCard.Row;
import io.github.izakyl.folkways.core.front.engine.net.LookLines;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.EntityHitResult;

/** The card of whatever of the colony's the mouse is over, drawn beside the pointer in the view from above. */
final class HoverCard {
    private static final int OFFSET = 12;

    private HoverCard() {
    }

    static void render(GuiGraphics graphics, Minecraft minecraft, int mouseX, int mouseY) {
        List<Row> rows = rows(minecraft);
        if (rows.isEmpty()) {
            return;
        }
        LookCardLayout.Laid laid = LookCardLayout.of(minecraft.font, rows);
        int x = Mth.clamp(mouseX + OFFSET, Plates.PAD_X,
            Math.max(Plates.PAD_X, graphics.guiWidth() - laid.width() - Plates.PAD_X));
        int y = Mth.clamp(mouseY + OFFSET, Plates.PAD_Y,
            Math.max(Plates.PAD_Y, graphics.guiHeight() - laid.height() - Plates.PAD_Y));
        draw(graphics, minecraft, laid, x, y);
    }

    /** Draws a laid card at (x, y) on the plate, reaching its padding beyond it, as a card's menu stands on it. */
    static void draw(GuiGraphics graphics, Minecraft minecraft, LookCardLayout.Laid laid, int x, int y) {
        Plates.fill(graphics, x - Plates.PAD_X, y - Plates.PAD_Y, x + laid.width() + Plates.PAD_X,
            y + laid.height() + Plates.PAD_Y);
        for (LookCardLayout.Piece piece : laid.pieces()) {
            if (piece instanceof LookCardLayout.Piece.Fill fill) {
                graphics.fill(x + fill.x0(), y + fill.y0(), x + fill.x1(), y + fill.y1(), fill.color());
            } else if (piece instanceof LookCardLayout.Piece.Icon icon) {
                UiGlyphs.draw(graphics, icon.sprite(), x + icon.x(), y + icon.y(), icon.width(), icon.height());
            } else if (piece instanceof LookCardLayout.Piece.Item item) {
                float scale = item.size() / 16.0F;
                graphics.pose().pushPose();
                graphics.pose().translate(x + item.x(), y + item.y(), 0.0F);
                graphics.pose().scale(scale, scale, 1.0F);
                graphics.renderItem(item.stack(), 0, 0);
                graphics.pose().popPose();
            } else if (piece instanceof LookCardLayout.Piece.Text text) {
                graphics.drawString(minecraft.font, text.text(), x + text.x(), y + text.y(), text.color(), false);
                    // In front of the item, as a slot lifts its count.
            } else if (piece instanceof LookCardLayout.Piece.Count count) {
                Signs.drawCount(graphics, minecraft.font, count.text(),
                    x + count.x(), y + count.y(), count.color(), 200.0F);
            }
        }
    }

    // A resident stands in front of the ground they stand on, so their card comes before a zone's.
    private static List<Row> rows(Minecraft minecraft) {
        Optional<OverheadTools.Mark> marked = ToolOverlay.aimed();
        if (marked.isPresent()) {
            return ColonyLookCard.rows(marked.get().lines());
        }
        if (Layer.RESIDENTS.cards()) {
            Optional<EntityHitResult> entity = Aim.of(minecraft.player).entity(minecraft.player);
            if (entity.isPresent()) {
                for (LookLines look : ColonyLookState.residents()) {
                    if (look.entityId() == entity.get().getEntity().getId()) {
                        return ColonyLookCard.rows(look.lines());
                    }
                }
            }
        }
        var lines = new ArrayList<>(ColonyHighlightState.aimedLines(minecraft));
        lines.addAll(ColonyLookState.building(minecraft));
        return ColonyLookCard.rows(lines);
    }
}
