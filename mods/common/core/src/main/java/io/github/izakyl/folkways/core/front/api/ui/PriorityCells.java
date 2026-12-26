package io.github.izakyl.folkways.core.front.api.ui;

import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.data.Horizontal;
import com.lowdragmc.lowdraglib2.gui.ui.data.TextWrap;
import com.lowdragmc.lowdraglib2.gui.ui.data.Vertical;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Label;
import com.lowdragmc.lowdraglib2.gui.ui.event.HoverTooltips;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvent;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvents;
import dev.vfyjxf.taffy.style.AlignItems;
import dev.vfyjxf.taffy.style.FlexDirection;
import io.github.izakyl.folkways.core.base.PlatformIds;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/** Shared vocation headers and priority cells, for residents, groups and the colony alike. */
public final class PriorityCells {

    /** The narrowest a column is. */
    public static final int WIDTH = 24;
    static final int INSET = 1;
    static final String MIXED_WORDS = "±";
    private static final int ALLOWED_COLOR = Inks.TITLE;
    private static final int BARRED_COLOR = Inks.BAD;
    private static final int MIXED_COLOR = Inks.BUSY;

    /**
     * Where what a cell shows is set: at its own level, at one above it, or neither, for what no level sets or no one
     * level does.
     */
    public enum Origin { OWN, ABOVE, DEFAULT }

    private PriorityCells() {
    }

    public static LevelCell of(ResourceLocation trade, Supplier<List<Component>> told) {
        LevelCell cell = new LevelCell();
        cell.layout(layout -> layout.marginHorizontal(INSET));
        var cues = new Cues(List.of(Cue.of("folkways.keys.allow", Cue.Key.CLICK),
            Cue.of("folkways.keys.rank", Cue.Key.WHEEL), Cue.of("folkways.keys.follow", Cue.Key.USE)), true);
        cell.addEventListener(UIEvents.HOVER_TOOLTIPS, event -> {
            HoverTooltips tips = HoverTooltips.empty().append(vocationName(trade));
            for (Component line : told.get()) {
                tips = tips.append(line);
            }
            event.hoverTooltips = tips.tooltipComponent(cues);
        });
        // The wheel ranks the cell; it must not also scroll the table beneath it.
        cell.addEventListener(UIEvents.MOUSE_WHEEL, UIEvent::stopPropagation);
        return cell;
    }

    /**
     * Shows a standing: its priority when allowed, a dash when forbidden, a plus-minus when a group's vocations differ.
     * One taken from a level above is left out: the block of the level that sets it covers the cell.
     */
    public static void show(Label cell, int standing, Origin origin) {
        cell.setText(Component.literal(origin == Origin.ABOVE ? "" : cell(standing)));
        int color = standing == PriorityTable.MIXED ? MIXED_COLOR : standing < 0 ? BARRED_COLOR : ALLOWED_COLOR;
        cell.textStyle(style -> style.textColor(origin == Origin.OWN ? color : faded(color)));
    }

    /** The colour of something not set at the level it is shown at. */
    public static int faded(int color) {
        return color & 0xFFFFFF | 0x99000000;
    }

    /** A standing in words, for a group's tooltip. */
    public static Component word(int standing) {
        return standing > 0 ? Component.translatable("folkways.vocation_group.allowed", standing)
            : Component.translatable("folkways.vocation_group.forbidden").withStyle(style -> style.withColor(BARRED_COLOR));
    }

    public static UIElement header(ResourceLocation trade) {
        return heading(vocationName(trade)).style(style -> style.tooltips(vocationName(trade),
            Component.translatable(vocationKey(trade) + ".about").withStyle(ink -> ink.withColor(Rows.QUIET & 0xFFFFFF)),
            // How the roster's search asks for it.
            Component.literal(trade.getPath() + ":1..4").withStyle(ink -> ink.withColor(Rows.QUIET & 0xFFFFFF))));
    }

    static Label heading(Component words) {
        Label name = new Label();
        name.setText(words);
        name.layout(layout -> layout.height(Rows.ROW_HEIGHT).flexShrink(0));
        name.textStyle(style -> style.textAlignHorizontal(Horizontal.CENTER)
            .textAlignVertical(Vertical.CENTER).textWrap(TextWrap.HOVER_ROLL));
        name.setOverflowVisible(false);
        return name;
    }

    public static UIElement row() {
        return new UIElement().layout(layout -> layout.flexDirection(FlexDirection.ROW)
            .alignItems(AlignItems.CENTER).flexShrink(0).gapAll(0));
    }

    public static Component vocationName(ResourceLocation trade) {
        return Component.translatable(vocationKey(trade));
    }

    private static String vocationKey(ResourceLocation trade) {
        return "folkways.vocation." + trade.getNamespace() + "." + trade.getPath();
    }

    private static String cell(int standing) {
        if (standing == 0) {
            return "";
        }
        if (standing == PriorityTable.MIXED) {
            return MIXED_WORDS;
        }
        return standing > 0 ? Integer.toString(standing) : "–";
    }
}
