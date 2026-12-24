package io.github.izakyl.folkways.core.front.client;

import io.github.izakyl.folkways.core.front.api.ui.Cue;
import io.github.izakyl.folkways.core.front.api.ui.Inks;
import java.util.ArrayList;
import java.util.List;
import java.util.OptionalDouble;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.network.chat.Component;

/**
 * How far out the view from above stands, down a narrow bar at the edge: nearest at the top, as the wheel rolled up
 * brings it nearer, and the farthest at the foot. Its stretches are the view in the round, the tabletop it flattens
 * into, and the map, when there is one; each is as long as the view widens over it. Its handle is dragged, its track
 * clicked, and its ends step as a notch of the wheel does; all of it moves the view as the wheel would. It stays faint
 * until the view is zoomed or it is pointed at, and fades back after.
 */
final class ZoomBar extends AbstractWidget {
    static final int WIDTH = 11;
    private static final int BUTTON = 11;
    private static final int GAP = 2;
    private static final int TRACK = 3;
    private static final int HANDLE = 5;
    private static final int LABEL_GAP = 3;
    private static final int PADDING = 3;

    /** How lit it stays while left alone, and how long it stays bright after it was last stirred, then fades. */
    private static final float IDLE = .45F;
    private static final long BRIGHT_MS = 1200L;
    private static final long FADE_MS = 600L;

    private static final int BED = Inks.PLATE;
    private static final int MARK = Inks.TEXT;
    private static final int NOTCH = Inks.TEXT;
    /** The stretches: the view in the round, the tabletop, the map. */
    private static final int[] STRETCHES = {Inks.SELECTED, Inks.BUSY, Inks.LINK};
    private static final String[] NAMES = {
        "folkways.overhead.zoom.round", "folkways.overhead.zoom.tabletop", "folkways.overhead.zoom.map"
    };

    private long stirred;
    private double last = Double.NaN;
    /** Where on the handle it was taken hold of, in pixels from its middle, while it is being dragged. */
    private Double held;

    ZoomBar() {
        super(0, 0, WIDTH, 2 * BUTTON, Component.translatable("folkways.overhead.zoom"));
    }

    /** Stands it with its top left at {@code left}, {@code top}, {@code tall} high, or as short as it can be. */
    void place(int left, int top, int tall) {
        setPosition(left, top);
        setHeight(Math.max(2 * BUTTON + 2 * GAP + 8, tall));
    }

    boolean dragging() {
        return held != null;
    }

    private int trackTop() {
        return getY() + BUTTON + GAP;
    }

    private int trackBottom() {
        return getY() + height - BUTTON - GAP;
    }

    private int handleAt(double position) {
        return trackTop() + (int) Math.round(position * (trackBottom() - trackTop() - 1));
    }

    private double positionAt(double mouseY) {
        return (mouseY - trackTop()) / Math.max(1, trackBottom() - trackTop() - 1);
    }

    @Override
    public void onClick(double mouseX, double mouseY) {
        stirred = Util.getMillis();
        if (mouseY < trackTop()) {
            Overhead.dolly(1);
            return;
        }
        if (mouseY >= trackBottom()) {
            Overhead.dolly(-1);
            return;
        }
        // Held where it was taken, the handle does not jump under the pointer; a click on the track brings it there.
        OptionalDouble now = Overhead.zoom(Minecraft.getInstance());
        int handle = handleAt(now.orElse(0));
        held = Math.abs(mouseY - handle) <= HANDLE / 2 + 1 ? mouseY - handle : 0.0D;
        Overhead.zoomTo(positionAt(mouseY - held));
    }

    void drag(double mouseY) {
        if (held != null) {
            stirred = Util.getMillis();
            Overhead.zoomTo(positionAt(mouseY - held));
        }
    }

    void release() {
        held = null;
    }

    // Stirred whenever the view's zoom changes, however it was changed, and while it is pointed at or held.
    private float light(double at) {
        long now = Util.getMillis();
        if (!Double.isNaN(last) && Math.abs(at - last) > 1e-4 || isHovered() || held != null) {
            stirred = now;
        }
        last = at;
        long since = now - stirred;
        float bright = since < BRIGHT_MS ? 1.0F : Math.max(0.0F, 1.0F - (since - BRIGHT_MS) / (float) FADE_MS);
        return IDLE + (1.0F - IDLE) * bright;
    }

    @Override
    protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        OptionalDouble zoom = Overhead.zoom(Minecraft.getInstance());
        if (zoom.isEmpty()) {
            return;
        }
        float light = light(zoom.getAsDouble());
        int left = getX();
        int right = left + width;
        graphics.fill(left, getY(), right, getY() + height, faded(BED, light));
        int ink = faded(MARK, light);
        int plus = getY() + BUTTON / 2;
        int minus = getY() + height - BUTTON + BUTTON / 2;
        graphics.fill(left + 3, plus, right - 3, plus + 1, ink);
        graphics.fill(left + 5, plus - 2, left + 6, plus, ink);
        graphics.fill(left + 5, plus + 1, left + 6, plus + 3, ink);
        graphics.fill(left + 3, minus, right - 3, minus + 1, ink);
        boolean overPlus = isHovered() && mouseY < trackTop();
        boolean overMinus = isHovered() && mouseY >= trackBottom();
        if (overPlus || overMinus) {
            int top = overPlus ? getY() : getY() + height - BUTTON;
            graphics.fill(left, top, right, top + BUTTON, 0x28FFFFFF);
        }

        // The stretches down the track, each in its own colour, a notch across where one gives way to the next.
        List<int[]> spans = spans();
        int trackLeft = left + (width - TRACK) / 2;
        for (int index = 0; index < spans.size(); index++) {
            int[] span = spans.get(index);
            graphics.fill(trackLeft, span[0], trackLeft + TRACK, span[1], faded(STRETCHES[index], light * .8F));
            if (index > 0) {
                graphics.fill(left + 2, span[0], right - 2, span[0] + 1, faded(NOTCH, light * .7F));
            }
        }
        int handle = handleAt(zoom.getAsDouble());
        int stretch = stretchOf(zoom.getAsDouble());
        graphics.fill(left, handle - HANDLE / 2 - 1, right, handle + HANDLE / 2 + 2, faded(0xFF000000, light));
        graphics.fill(left + 1, handle - HANDLE / 2, right - 1, handle + HANDLE / 2 + 1, faded(MARK, light));
        graphics.fill(left + 3, handle, right - 3, handle + 1, faded(STRETCHES[stretch], light));

        float bright = (light - IDLE) / (1.0F - IDLE);
        if (bright > .05F) {
            names(graphics, spans, stretch, bright);
        }
        if (isHovered() && held == null) {
            tip(graphics);
        }
    }

    /** The stretches' tops and bottoms down the track: two, or three with a map to hand over to. */
    private List<int[]> spans() {
        OverheadLens.Stops stops = Overhead.zoomStops(Minecraft.getInstance());
        List<int[]> spans = new ArrayList<>();
        int flat = handleAt(stops.flat());
        int map = Overhead.mapped() ? handleAt(stops.map()) : trackBottom();
        spans.add(new int[] {trackTop(), flat});
        spans.add(new int[] {flat, map});
        if (Overhead.mapped()) {
            spans.add(new int[] {map, trackBottom()});
        }
        return spans;
    }

    private static int stretchOf(double position) {
        OverheadLens.Stops stops = Overhead.zoomStops(Minecraft.getInstance());
        return position <= stops.flat() ? 0 : position <= stops.map() || !Overhead.mapped() ? 1 : 2;
    }

    /** Each stretch's name to the left of it, the one the view stands in lit; kept apart when the stretches are short. */
    private void names(GuiGraphics graphics, List<int[]> spans, int current, float bright) {
        Font font = Minecraft.getInstance().font;
        int line = font.lineHeight + 1;
        int floor = getY() - 1;
        for (int index = 0; index < spans.size(); index++) {
            Component name = Component.translatable(NAMES[index]);
            int wide = font.width(name);
            int middle = (spans.get(index)[0] + spans.get(index)[1]) / 2;
            int top = Math.max(floor, middle - line / 2);
            int x = getX() - LABEL_GAP - wide;
            graphics.fill(x - 2, top - 1, x + wide + 1, top + line, faded(BED, bright));
            graphics.drawString(font, name, x, top + 1,
                faded(index == current ? Inks.TEXT : Inks.QUIET, Math.max(.1F, bright)), true);
            floor = top + line + 1;
        }
    }

    /** What the wheel does, under the bar or over it if there is no room below. */
    private void tip(GuiGraphics graphics) {
        Font font = Minecraft.getInstance().font;
        Cue cue = Cue.of("folkways.keys.overhead.near", Cue.Key.WHEEL);
        int wide = CueLines.width(font, cue);
        int right = getX() + width;
        int top = getY() + height + PADDING + GAP;
        if (top + KeyGlyph.HEIGHT + PADDING > graphics.guiHeight()) {
            top = getY() - PADDING - GAP - KeyGlyph.HEIGHT;
        }
        int left = right - PADDING - wide;
        graphics.pose().pushPose();
        graphics.pose().translate(0.0F, 0.0F, 300.0F);
        graphics.fill(left - PADDING, top - PADDING, right, top + KeyGlyph.HEIGHT + PADDING, Inks.HOVER);
        CueLines.draw(graphics, font, cue, left, top);
        graphics.pose().popPose();
    }

    private static int faded(int color, float by) {
        int alpha = Math.round((color >>> 24) * Math.max(0.0F, Math.min(1.0F, by)));
        return Math.max(alpha, 4) << 24 | color & 0xFFFFFF;
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput output) {
        output.add(NarratedElementType.TITLE, getMessage());
    }
}
