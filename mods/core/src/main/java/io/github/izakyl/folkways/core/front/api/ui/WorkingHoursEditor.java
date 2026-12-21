package io.github.izakyl.folkways.core.front.api.ui;

import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Label;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvent;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvents;
import com.lowdragmc.lowdraglib2.gui.ui.rendering.GUIContext;
import dev.vfyjxf.taffy.style.FlexDirection;
import dev.vfyjxf.taffy.style.TaffyPosition;
import io.github.izakyl.folkways.core.resident.api.WorkingHours;
import java.util.ArrayList;
import java.util.Locale;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/** A day's work on a midnight-to-midnight clock. Only the owner of the hours can drag them. */
public final class WorkingHoursEditor extends UIElement {
    private static final int DAY = WorkingHours.DAY;
    private static final int STEP = WorkingHours.STEP;
    private static final int MINIMUM = WorkingHours.MINIMUM;
    private static final int MAXIMUM = DAY - MINIMUM;

    private final Segments modes;
    private final Label range = Rows.value(Component.empty());
    private final Bar bar = new Bar();
    private final UIElement start = handle();
    private final UIElement end = handle();
    private final Consumer<WorkingHours> save;
    private WorkingHours selected = WorkingHours.FLEXIBLE;
    private WorkingHours inherited = WorkingHours.FLEXIBLE;
    private @Nullable Drag drag;

    private record Drag(UIElement part, float x, WorkingHours original) {}

    public WorkingHoursEditor(String token, boolean allowInherit, Consumer<WorkingHours> save) {
        this.save = save;
        layout(layout -> layout.flexDirection(FlexDirection.COLUMN).widthPercent(100).flexShrink(0).gapAll(2));
        var options = new ArrayList<Picker.Row>();
        if (allowInherit) {
            options.add(option("inherit"));
        }
        options.add(option("flexible"));
        options.add(option("fixed"));
        modes = new Segments(token, options, "flexible", this::pick);
        Tokens.name(range, token + ".range");
        Tokens.name(bar, token + ".bar");
        Tokens.name(start, token + ".start");
        Tokens.name(end, token + ".end");
        bar.layout(layout -> layout.height(26).marginHorizontal(6));
        bar.addChildren(start, end);
        bar.addEventListener(UIEvents.MOUSE_DOWN, this::begin);
        bar.addEventListener(UIEvents.DRAG_SOURCE_UPDATE, this::move);
        bar.addEventListener(UIEvents.DRAG_END, this::release);
        addChildren(Rows.strip().addChildren(modes), range, bar);
        sync(selected, inherited);
    }

    private static Picker.Row option(String key) {
        return new Picker.Row(key, Component.translatable("folkways.hours." + key), ItemStack.EMPTY);
    }

    private static UIElement handle() {
        return new UIElement().layout(layout -> layout.positionType(TaffyPosition.ABSOLUTE)
            .width(6).height(14).marginLeft(-3).top(0));
    }

    private void pick(String mode) {
        WorkingHours hours = switch (mode) {
            case "inherit" -> WorkingHours.INHERIT;
            case "flexible" -> WorkingHours.FLEXIBLE;
            default -> selected.equals(WorkingHours.INHERIT) && inherited.fixed() ? inherited : WorkingHours.DEFAULT;
        };
        sync(hours, inherited);
        save.accept(hours);
    }

    public boolean dragging() {
        return drag != null;
    }

    public void sync(WorkingHours selected, WorkingHours inherited) {
        if (dragging()) {
            return;
        }
        this.inherited = inherited;
        this.selected = selected;
        boolean follow = selected.equals(WorkingHours.INHERIT);
        modes.mark(follow ? "inherit" : selected.fixed() ? "fixed" : "flexible");
        WorkingHours shown = follow ? inherited : selected;
        range.setDisplay(follow || shown.fixed());
        bar.setDisplay(shown.fixed());
        start.setDisplay(selected.fixed());
        end.setDisplay(selected.fixed());
        if (shown.fixed()) {
            show(shown);
        } else {
            range.setText(Component.translatable("folkways.hours.flexible"));
        }
    }

    private void show(WorkingHours hours) {
        bar.from = clock(hours.start());
        bar.to = clock(hours.end());
        if (bar.to == 0) {
            bar.to = DAY;
        }
        start.layout(layout -> layout.leftPercent(100f * bar.from / DAY));
        end.layout(layout -> layout.leftPercent(100f * bar.to / DAY));
        String duration = hours.duration() / 1000 + (hours.duration() % 1000 == 0 ? "" : ".5");
        range.setText(Component.translatable("folkways.hours.range", time(hours.start()), time(hours.end()), duration));
    }

    private static int clock(int ticks) {
        return (ticks + 6000) % DAY;
    }

    private static String time(int ticks) {
        return String.format(Locale.ROOT, "%02d:%02d", clock(ticks) / 1000, ticks % 1000 == 0 ? 0 : 30);
    }

    private float position(UIEvent event) {
        return (bar.getLocalMouse(event.x, event.y).x - bar.getPositionX()) * DAY / bar.getSizeWidth();
    }

    private void begin(UIEvent event) {
        if (!selected.fixed() || event.button != 0 || dragging()) {
            return;
        }
        float x = position(event);
        if (event.target == bar && ((x - bar.from + DAY) % DAY >= selected.duration()
            || bar.getLocalMouse(event.x, event.y).y - bar.getPositionY() > 14)) {
            return;
        }
        drag = new Drag(event.target, x, selected);
        bar.startDrag(drag, null);
        event.stopPropagation();
    }

    private void move(UIEvent event) {
        if (drag == null) {
            return;
        }
        WorkingHours origin = drag.original();
        int delta = Math.round((position(event) - drag.x()) / STEP) * STEP;
        int from = origin.start(), to = origin.end();
        if (drag.part() == start) {
            from += Math.clamp(delta, origin.duration() - MAXIMUM, origin.duration() - MINIMUM);
        } else if (drag.part() == end) {
            to += Math.clamp(delta, MINIMUM - origin.duration(), MAXIMUM - origin.duration());
        } else {
            from += delta;
            to += delta;
        }
        selected = new WorkingHours(Math.floorMod(from, DAY), Math.floorMod(to, DAY));
        show(selected);
    }

    private void release(UIEvent event) {
        if (drag != null) {
            // Drag end reports the last rendered cursor, which may lag the last drag update.
            WorkingHours original = drag.original();
            drag = null;
            if (!selected.equals(original)) {
                save.accept(selected);
            }
        }
    }

    private final class Bar extends UIElement {
        private int from, to;

        @Override
        public void drawBackgroundAdditional(GUIContext context) {
            super.drawBackgroundAdditional(context);
            var graphics = context.graphics;
            var font = Minecraft.getInstance().font;
            int x = Math.round(getPositionX()), y = Math.round(getPositionY());
            int width = Math.round(getSizeWidth());
            graphics.fill(x, y + 2, x + width, y + 12, Inks.PLATE);
            graphics.fill(x + width * 11 / 48, y + 2, x + width * 37 / 48, y + 12, Inks.BED);
            int left = x + Math.round(width * (float) from / DAY);
            int right = x + Math.round(width * (float) to / DAY);
            int fill = selected.fixed() ? Inks.SELECTED : Inks.PALE;
            if (from < to) {
                graphics.fill(left, y + 4, right, y + 10, fill);
            } else {
                graphics.fill(left, y + 4, x + width, y + 10, fill);
                graphics.fill(x, y + 4, right, y + 10, fill);
            }
            for (int hour = 0; hour <= 24; hour += 6) {
                int at = x + width * hour / 24;
                graphics.fill(at, y + 11, at + 1, y + 15, Inks.QUIET);
                String label = hour < 10 ? "0" + hour : Integer.toString(hour);
                graphics.drawCenteredString(font, label, at, y + 17, Inks.QUIET);
            }
            if (selected.fixed()) {
                grip(context, left, y);
                grip(context, right, y);
            }
        }

        private static void grip(GUIContext context, int x, int y) {
            context.graphics.fill(x - 3, y, x + 3, y + 14, Inks.PLATE);
            context.graphics.fill(x - 2, y + 1, x + 2, y + 13, Inks.BUSY);
        }
    }
}
