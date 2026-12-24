package io.github.izakyl.folkways.core.front.client;

import io.github.izakyl.folkways.core.front.api.ui.Inks;
import com.lowdragmc.lowdraglib2.gui.ui.ModularUI;
import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import io.github.izakyl.folkways.core.front.api.ui.Cue;
import io.github.izakyl.folkways.core.front.api.ui.OverheadTools;
import io.github.izakyl.folkways.core.front.engine.item.HeldBook;
import io.github.izakyl.folkways.core.front.ui.screen.Desk;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;

/**
 * The keys that do something right now, listed down the edge of the screen: with the book in hand, and in its panels.
 * A key that presses a button on screen is worn in that button's corner instead ({@link KeyBadge}).
 */
@EventBusSubscriber(modid = FolkwaysCoreMod.CORE_ID, bus = EventBusSubscriber.Bus.GAME, value = Dist.CLIENT)
public final class KeyHints {

    private static final int MARGIN = 6;
    private static final int PADDING = 3;
    private static final int BED = Inks.PLATE;
    private static final float ABOVE_PANELS = 400.0F;
    private static final int GAP = 2;
    /** The least room beside what stands at the right worth keeping the hints in. */
    private static final int NARROWEST = 100;
    private static final String ELLIPSIS = "…";

    private KeyHints() {
    }

    @SubscribeEvent
    public static void onHud(RenderGuiEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        if (Overhead.on() || Overhead.screened(minecraft) || minecraft.player == null || minecraft.options.hideGui) {
            return;
        }
        Optional<HeldBook> book = HeldBook.any(minecraft.player);
        if (book.isEmpty()) {
            return;
        }
        List<Cue> cues = inHand(minecraft, book.get());
        GuiGraphics graphics = event.getGuiGraphics();
        draw(graphics, cues, (graphics.guiHeight() - cues.size() * CueLines.LINE) / 2);
    }

    /** The overhead screen owns these hints so its tool overlay and reserved bottom controls cannot cover them. */
    static void renderOverhead(GuiGraphics graphics) {
        Minecraft minecraft = Minecraft.getInstance();
        if (!Overhead.activeScreen() || minecraft.player == null || minecraft.options.hideGui) {
            return;
        }
        Optional<HeldBook> book = HeldBook.any(minecraft.player);
        if (book.isEmpty()) {
            return;
        }
        List<Cue> cues = inHand(minecraft, book.get());
        if (cues.isEmpty()) {
            return;
        }
        Font font = minecraft.font;
        int width = CueLines.width(font, cues);
        int height = graphics.guiHeight();
        int top = OverheadScreen.hintsTop(MARGIN + width + PADDING);
        // Down the left edge, short of whatever the selected tool's own controls hold below or beside it.
        int bottom = OverheadScreen.hintsBottom(height);
        bottom = Math.min(bottom, height - MARGIN
            - Math.max(0, OverheadTools.selectedHandler().map(OverheadTools.Handler::bottomInset).orElse(0)));
        for (ScreenRectangle area : OverheadTools.selectedHandler().map(OverheadTools.Handler::reserved)
                .orElse(List.of())) {
            if (area.left() < MARGIN + width + PADDING && area.right() > MARGIN - PADDING && area.top() > top) {
                bottom = Math.min(bottom, area.top() - MARGIN);
            }
        }
        // Left of what stands at the right, the mode switch, the View panel and the dock: a line too long for the room
        // left is cut short, and what stands too far over to the left to leave any room is kept under instead.
        int natural = top + cues.size() * CueLines.LINE;
        int right = graphics.guiWidth();
        for (ScreenRectangle area : OverheadScreen.aside()) {
            if (area.top() >= Math.min(bottom, natural) + PADDING || area.bottom() <= top - PADDING) {
                continue;
            }
            if (area.left() - 2 * PADDING - GAP - MARGIN >= NARROWEST) {
                right = Math.min(right, area.left() - PADDING - GAP);
            } else if (area.top() > top) {
                bottom = Math.min(bottom, area.top() - MARGIN);
            }
        }
        cues = fitted(font, cues, right - MARGIN - PADDING);
        width = CueLines.width(font, cues);
        // Lines that do not fit under one another are left off from the last, the camera's own, before the tool's.
        int available = Math.max(0, bottom - top);
        while (!cues.isEmpty() && cues.size() * CueLines.LINE - (CueLines.LINE - KeyGlyph.HEIGHT) > available) {
            cues = cues.subList(0, cues.size() - 1);
        }
        if (cues.isEmpty()) {
            return;
        }

        int foot = cues.size() * CueLines.LINE - (CueLines.LINE - KeyGlyph.HEIGHT);
        graphics.fill(MARGIN - PADDING, top - PADDING, MARGIN + width + PADDING, top + foot + PADDING, BED);
        CueLines.draw(graphics, font, cues, MARGIN, top);
    }

    /** A pick under way, beside the pointer: what to click, then its keys, one to a line; kept on the screen. */
    public static void beside(GuiGraphics graphics, Component heading, int color, List<Cue> cues, int mouseX, int mouseY) {
        Font font = Minecraft.getInstance().font;
        int width = Math.max(font.width(heading), CueLines.width(font, cues));
        int height = CueLines.LINE + cues.size() * CueLines.LINE - (CueLines.LINE - KeyGlyph.HEIGHT);
        int x = Math.max(PADDING, Math.min(mouseX + 12, graphics.guiWidth() - width - PADDING));
        int y = Math.max(PADDING, Math.min(mouseY + 10, graphics.guiHeight() - height - PADDING));
        graphics.fill(x - PADDING, y - PADDING, x + width + PADDING, y + height + PADDING, BED);
        graphics.drawString(font, heading, x, y + 1, color, false);
        CueLines.draw(graphics, font, cues, x, y + CueLines.LINE);
    }

    /** Each line no wider than the room: what it does cut short with an ellipsis, or left off if not even that fits. */
    private static List<Cue> fitted(Font font, List<Cue> cues, int room) {
        List<Cue> fitted = new ArrayList<>();
        for (Cue cue : cues) {
            int wide = CueLines.width(font, cue);
            if (wide <= room) {
                fitted.add(cue);
                continue;
            }
            int words = room - (wide - font.width(cue.does())) - font.width(ELLIPSIS);
            if (words < font.width("WWW")) {
                continue;
            }
            String cut = font.plainSubstrByWidth(cue.does().getString(), words).stripTrailing();
            fitted.add(new Cue(cue.keys(), Component.literal(cut + ELLIPSIS).setStyle(cue.does().getStyle()),
                cue.held(), cue.binding()));
        }
        return fitted;
    }

    @SubscribeEvent
    public static void onScreen(ScreenEvent.Render.Post event) {
        ModularUI ui = ModularUI.of(event.getScreen());
        if (!Desk.on(ui)) {
            return;
        }
        List<Cue> cues = List.of(Cue.of(Desk.floating(ui) ? "folkways.keys.close.window" : "folkways.keys.close",
            Cue.Key.ESCAPE));
        GuiGraphics graphics = event.getGuiGraphics();
        graphics.pose().pushPose();
        graphics.pose().translate(0.0F, 0.0F, ABOVE_PANELS);
        draw(graphics, cues, graphics.guiHeight() - MARGIN - cues.size() * CueLines.LINE);
        graphics.pose().popPose();
    }

    private static void draw(GuiGraphics graphics, List<Cue> cues, int top) {
        Font font = Minecraft.getInstance().font;
        int bottom = top + cues.size() * CueLines.LINE - (CueLines.LINE - KeyGlyph.HEIGHT);
        graphics.fill(MARGIN - PADDING, top - PADDING,
            MARGIN + CueLines.width(font, cues) + PADDING, bottom + PADDING, BED);
        CueLines.draw(graphics, font, cues, MARGIN, top);
    }

    private static List<Cue> inHand(Minecraft minecraft, HeldBook book) {
        List<Cue> cues = new ArrayList<>();
        boolean compactToolHints =
            Overhead.on() && OverheadTools.selectedHandler().map(OverheadTools.Handler::compactHints).orElse(false);
        if (book.colonyId() == null) {
            cues.add(Cue.of("folkways.keys.open", Cue.Key.USE));
        } else if (HeldPlacement.holding()) {
            placing(cues);
        } else {
            List<Cue> toolCues =
                Overhead.on()
                ? OverheadTools.selectedHandler().map(OverheadTools.Handler::cues).orElse(List.of())
                : List.of();
            if (!toolCues.isEmpty()) {
                cues.addAll(toolCues);
            } else if (BookTools.idle()) {
                // Nothing picked to draw from above: a click opens the card of what it lands on.
                cues.add(Cue.of("folkways.keys.pick", Cue.Key.CLICK));
            } else {
                switch (BookTools.gesture()) {
                    case POINT -> pointing(minecraft, cues);
                    case BOX -> marking(minecraft, cues);
                    case LINE -> lining(minecraft, cues);
                }
                if (Overhead.on() && OverheadTools.selected().isEmpty()) {
                    cues.add(Cue.of("folkways.keys.pick.existing", Cue.Key.MODIFIER, Cue.Key.CLICK));
                    cues.add(Cue.of("folkways.keys.back", Cue.Key.USE));
                }
            }
        }
        // From above, Tab wears its badge on the mode switch, and the wheel on the picked book tool.
        if (!Overhead.on() && book.colonyId() != null) {
            cues.add(Cue.of("folkways.keys.gesture", Cue.Key.SNEAK, Cue.Key.WHEEL));
        }
        if (Overhead.on() && !compactToolHints) {
            cues.add(Overhead.edgeScroll() ? Cue.of("folkways.keys.overhead.edge")
                : Cue.of("folkways.keys.overhead.fly", Cue.Key.WALK));
            cues.add(Cue.of("folkways.keys.overhead.up", Cue.Key.JUMP));
            cues.add(Cue.of("folkways.keys.overhead.down", Cue.Key.SNEAK));
            // The wheel's nearer and farther is told by the zoom bar, which stays when a tool's hints replace these.
            cues.add(Cue.of("folkways.keys.overhead.leave", Cue.Key.OVERHEAD));
        }
        if (Overhead.on()) {
            cues.add(Cue.of("folkways.keys.overhead.pan", Cue.Key.MIDDLE, Cue.Key.DRAG));
            if (!Overhead.aligning()) {
                cues.add(Cue.of("folkways.keys.overhead.orbit", Cue.Key.ALTERNATE, Cue.Key.MIDDLE, Cue.Key.DRAG));
            }
        } else if (book.colonyId() != null) {
            cues.add(Cue.of("folkways.keys.overhead", Cue.Key.OVERHEAD));
        }
        return cues;
    }

    // An offer with its preview out in the world is confirmed in its panel. From above the shape becomes what was
    // picked among the tools, by its own button, which wears the key; otherwise the book asks what it should become.
    private static void setup(List<Cue> cues) {
        if (ShapePreview.showing()) {
            cues.add(Cue.of("folkways.keys.setup.preview", Cue.Key.USE));
        } else if (!Overhead.on()) {
            cues.add(Cue.of("folkways.keys.choose", Cue.Key.USE));
        }
    }

    // Backspace takes back a step and Escape lets the drawing go; from above their buttons wear the keys.
    private static void discard(List<Cue> cues) {
        if (!Overhead.on()) {
            cues.add(Cue.of("folkways.keys.undo", Cue.Key.BACKSPACE));
            cues.add(Cue.of("folkways.keys.discard", Cue.Key.ESCAPE));
        }
    }

    private static void placing(List<Cue> cues) {
        HeldPlacement.name().ifPresent(name -> cues.add(Cue.of(
            Component.translatable("folkways.keys.place", name), Cue.Key.CLICK)));
        cues.add(Cue.of(Component.translatable("folkways.keys.place.reach", HeldPlacement.reach()),
            Cue.Key.MODIFIER, Cue.Key.WHEEL));
        // From above, turning and flipping have buttons, which wear these keys.
        if (!Overhead.on()) {
            cues.add(Cue.of("folkways.keys.place.turn", Cue.Key.ALTERNATE, Cue.Key.WHEEL));
            cues.add(Cue.of("folkways.keys.place.flip", Cue.Key.MODIFIER, Cue.Key.ALTERNATE, Cue.Key.WHEEL));
        }
        discard(cues);
    }

    private static void pointing(Minecraft minecraft, List<Cue> cues) {
        Aim aim = Aim.of(minecraft.player);
        if (aim.entity(minecraft.player).isPresent() || aim.block(minecraft.player).isPresent()) {
            cues.add(Cue.of("folkways.keys.take", Cue.Key.CLICK));
        }
        cues.add(opening(minecraft));
    }

    private static void marking(Minecraft minecraft, List<Cue> cues) {
        if (ZoneSelection.marked().isPresent()) {
            setup(cues);
            cues.add(Cue.of("folkways.keys.push", Cue.Key.MODIFIER, Cue.Key.WHEEL));
            cues.add(Cue.of("folkways.keys.push.far", Cue.Key.ALTERNATE, Cue.Key.WHEEL));
            cues.add(Cue.of("folkways.keys.shift", Cue.Key.MODIFIER, Cue.Key.ALTERNATE, Cue.Key.WHEEL));
            cues.add(Cue.of("folkways.keys.restart", Cue.Key.CLICK));
            discard(cues);
            return;
        }
        boolean cornered = ZoneSelection.drafting();
        // The reach set with the wheel, corners go in the open air at it.
        cues.add(Cue.of(ZoneSelection.inAir() ? "folkways.keys.corner.air"
            : cornered ? "folkways.keys.corner.opposite" : "folkways.keys.corner", Cue.Key.CLICK));
        cues.add(Cue.of(Component.translatable("folkways.keys.reach", ZoneSelection.reach()),
            Cue.Key.MODIFIER, Cue.Key.WHEEL));
        if (cornered) {
            discard(cues);
        } else {
            cues.add(opening(minecraft));
        }
    }

    private static void lining(Minecraft minecraft, List<Cue> cues) {
        if (!PathSelection.drafting()) {
            cues.add(Cue.of("folkways.keys.point", Cue.Key.CLICK));
            cues.add(opening(minecraft));
            return;
        }
        cues.add(Cue.of("folkways.keys.point.next", Cue.Key.CLICK));
        if (PathSelection.aimedPoint(minecraft.player).isPresent()) {
            cues.add(Cue.of("folkways.keys.point.hold", Cue.Key.MODIFIER, Cue.Key.CLICK));
        }
        cues.add(Cue.of("folkways.keys.point.along", Cue.Key.MODIFIER, Cue.Key.WHEEL));
        cues.add(Cue.of("folkways.keys.point.across", Cue.Key.ALTERNATE, Cue.Key.WHEEL));
        cues.add(Cue.of("folkways.keys.point.raise", Cue.Key.MODIFIER, Cue.Key.ALTERNATE, Cue.Key.WHEEL));
        if (PathSelection.drawn().isPresent()) {
            setup(cues);
        }
        discard(cues);
    }

    /** What the use key opens when nothing is being drawn: the zone or path aimed at, or else the colony's panel. */
    private static Cue opening(Minecraft minecraft) {
        boolean aimed = ZoneSelection.aimedZone(minecraft.player).isPresent()
            || PathSelection.aimedPath(minecraft).isPresent();
        return Cue.of(aimed ? "folkways.keys.settings" : "folkways.keys.panel", Cue.Key.USE);
    }
}
