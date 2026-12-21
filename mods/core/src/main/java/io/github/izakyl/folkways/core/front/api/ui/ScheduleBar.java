package io.github.izakyl.folkways.core.front.api.ui;

import com.lowdragmc.lowdraglib2.gui.texture.ColorRectTexture;
import com.lowdragmc.lowdraglib2.gui.texture.ItemStackTexture;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Label;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvent;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvents;
import com.lowdragmc.lowdraglib2.gui.ui.rendering.GUIContext;
import dev.vfyjxf.taffy.style.AlignItems;
import dev.vfyjxf.taffy.style.FlexDirection;
import io.github.izakyl.folkways.core.schedule.api.ScheduleClock;
import io.github.izakyl.folkways.core.schedule.api.ScheduleKind;
import io.github.izakyl.folkways.core.schedule.api.SchedulePlan;
import java.util.function.BiConsumer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * A day as ten slots. Slots 0 to 6 are clicked or dragged to work or leisure; slots 7 to 9 are sleep, carry a lock
 * and cannot be touched. Every slot shows its letter and an icon as well as its colour, and says its hours and what
 * it is when pointed at; the slot in hand is framed.
 */
public final class ScheduleBar extends UIElement {

    private static final int HEIGHT = 40;

    /** Work is cold, leisure warm and sleep a deep indigo; the letter and the icon say the same thing again. */
    private static final int WORK_BED = 0xFF1F4E79;
    private static final int LEISURE_BED = 0xFF8A5A1E;
    private static final int SLEEP_BED = 0xFF262A5C;

    private final String token;
    private final boolean editable;
    private final BiConsumer<Integer, ScheduleKind> save;
    private final Runnable released;

    private String slots = SchedulePlan.STANDARD_SLOTS;
    private int current = -1;
    private String drawn = "";
    private Paint paint;

    private record Paint(ScheduleKind kind, int last) {
    }

    public ScheduleBar(String token, boolean editable, BiConsumer<Integer, ScheduleKind> save) {
        this(token, editable, save, () -> {
        });
    }

    /** A bar that tells its page when a drag has ended, so the page can draw the server's answer it put off. */
    public ScheduleBar(String token, boolean editable, BiConsumer<Integer, ScheduleKind> save, Runnable released) {
        this.token = token;
        this.editable = editable;
        this.save = save;
        this.released = released;
        layout(layout -> layout.flexDirection(FlexDirection.ROW).widthPercent(100)
            .height(HEIGHT).flexShrink(0).gapAll(1));
        addEventListener(UIEvents.MOUSE_DOWN, this::begin);
        addEventListener(UIEvents.DRAG_SOURCE_UPDATE, this::move);
        addEventListener(UIEvents.DRAG_END, this::release);
        rebuild();
    }

    /** Shows the slots a plan holds and frames the slot in hand; nothing is drawn twice. */
    public void sync(String slots, int current) {
        if (dragging()) {
            return;
        }
        String next = slots != null && slots.length() == ScheduleClock.SLOTS ? slots : SchedulePlan.STANDARD_SLOTS;
        String signature = next + "@" + current;
        if (signature.equals(drawn)) {
            return;
        }
        this.slots = next;
        this.current = current;
        rebuild();
    }

    public boolean dragging() {
        return paint != null;
    }

    public String slots() {
        return slots;
    }

    private void rebuild() {
        drawn = slots + "@" + current;
        clearAllChildren();
        for (int slot = 0; slot < ScheduleClock.SLOTS; slot++) {
            addChildren(cell(slot));
        }
    }

    private UIElement cell(int slot) {
        ScheduleKind kind = kindAt(slot);
        boolean locked = !ScheduleClock.editable(slot);
        Cell cell = new Cell(slot == current);
        cell.layout(layout -> layout.flexGrow(1).flexShrink(1).minWidth(0).heightPercent(100)
            .flexDirection(FlexDirection.COLUMN).alignItems(AlignItems.CENTER).gapAll(1));
        cell.style(style -> style.background(new ColorRectTexture(bed(kind))));
        cell.addChildren(icon(kind), letter(kind));
        if (locked) {
            cell.addChildren(new Lock());
        }
        cell.style(style -> style.tooltips(toolTip(slot, kind, locked, slot == current)));
        Tokens.name(cell, token + ".slot." + slot);
        return cell;
    }

    private Component[] toolTip(int slot, ScheduleKind kind, boolean locked, boolean now) {
        Component tip = Component.translatable("folkways.schedule.slot.tip",
            ScheduleClock.range(slot), Component.translatable("folkways.schedule.kind." + kind.key()));
        if (now) {
            return new Component[]{tip, Component.translatable("folkways.schedule.slot.now")};
        }
        if (locked) {
            return new Component[]{tip, Component.translatable("folkways.schedule.slot.locked")};
        }
        return new Component[]{tip};
    }

    private static UIElement icon(ScheduleKind kind) {
        ItemStack stack = switch (kind) {
            case WORK -> new ItemStack(Items.IRON_PICKAXE);
            case LEISURE -> new ItemStack(Items.BREAD);
            case SLEEP -> new ItemStack(Items.RED_BED);
        };
        return new UIElement()
            .layout(layout -> layout.width(Rows.ICON_SIZE).height(Rows.ICON_SIZE).flexShrink(0))
            .style(style -> style.background(new ItemStackTexture(stack)));
    }

    private static Label letter(ScheduleKind kind) {
        Label label = new Label();
        label.setText(Component.literal(String.valueOf(kind.letter())));
        label.layout(layout -> layout.widthAuto().height(10).flexShrink(0));
        label.textStyle(style -> style.textColor(Inks.TEXT));
        return label;
    }

    private static int bed(ScheduleKind kind) {
        return switch (kind) {
            case WORK -> WORK_BED;
            case LEISURE -> LEISURE_BED;
            case SLEEP -> SLEEP_BED;
        };
    }

    private ScheduleKind kindAt(int slot) {
        return ScheduleKind.ofLetter(slots.charAt(slot)).orElse(ScheduleKind.WORK);
    }

    private void begin(UIEvent event) {
        if (!editable || event.button != 0 || paint != null) {
            return;
        }
        int slot = slotAt(event);
        if (slot < 0 || !ScheduleClock.editable(slot)) {
            return;
        }
        ScheduleKind next = kindAt(slot) == ScheduleKind.WORK ? ScheduleKind.LEISURE : ScheduleKind.WORK;
        paint = new Paint(next, slot);
        set(slot, next);
        startDrag(paint, null);
        event.stopPropagation();
    }

    private void move(UIEvent event) {
        if (paint == null) {
            return;
        }
        int slot = slotAt(event);
        if (slot < 0 || !ScheduleClock.editable(slot) || slot == paint.last()) {
            return;
        }
        paint = new Paint(paint.kind(), slot);
        set(slot, paint.kind());
    }

    private void release(UIEvent event) {
        paint = null;
        released.run();
    }

    private void set(int slot, ScheduleKind kind) {
        StringBuilder next = new StringBuilder(slots);
        next.setCharAt(slot, kind.letter());
        slots = next.toString();
        rebuild();
        save.accept(slot, kind);
    }

    private int slotAt(UIEvent event) {
        float width = getSizeWidth();
        if (width <= 0) {
            return -1;
        }
        float across = getLocalMouse(event.x, event.y).x - getPositionX();
        int slot = (int) Math.floor(across / width * ScheduleClock.SLOTS);
        return slot >= 0 && slot < ScheduleClock.SLOTS ? slot : -1;
    }

    /** One slot's bed, with the slot in hand framed so the cursor is not a colour alone. */
    private static final class Cell extends UIElement {
        private final boolean current;

        private Cell(boolean current) {
            this.current = current;
        }

        @Override
        public void drawBackgroundAdditional(GUIContext context) {
            super.drawBackgroundAdditional(context);
            if (!current) {
                return;
            }
            int x = Math.round(getPositionX()), y = Math.round(getPositionY());
            int width = Math.round(getSizeWidth()), height = Math.round(getSizeHeight());
            var graphics = context.graphics;
            graphics.fill(x, y, x + width, y + 2, Inks.SELECTED);
            graphics.fill(x, y + height - 2, x + width, y + height, Inks.SELECTED);
            graphics.fill(x, y, x + 2, y + height, Inks.SELECTED);
            graphics.fill(x + width - 2, y, x + width, y + height, Inks.SELECTED);
        }
    }

    /** The padlock a sleep slot wears: it cannot be set, moved or taken away. */
    private static final class Lock extends UIElement {
        private Lock() {
            layout(layout -> layout.width(9).height(10).flexShrink(0));
        }

        @Override
        public void drawBackgroundAdditional(GUIContext context) {
            super.drawBackgroundAdditional(context);
            int x = Math.round(getPositionX()), y = Math.round(getPositionY());
            int width = Math.round(getSizeWidth()), height = Math.round(getSizeHeight());
            var graphics = context.graphics;
            graphics.fill(x + 2, y, x + width - 2, y + 1, Inks.TEXT);
            graphics.fill(x + 2, y, x + 3, y + height / 2, Inks.TEXT);
            graphics.fill(x + width - 3, y, x + width - 2, y + height / 2, Inks.TEXT);
            graphics.fill(x, y + height / 2, x + width, y + height, Inks.TEXT);
        }
    }
}
