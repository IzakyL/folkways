package io.github.izakyl.folkways.core.front.ui.screen;

import com.lowdragmc.lowdraglib2.gui.texture.ColorRectTexture;
import com.lowdragmc.lowdraglib2.gui.texture.IGuiTexture;
import com.lowdragmc.lowdraglib2.gui.texture.SpriteTexture;
import com.lowdragmc.lowdraglib2.gui.texture.TransformTexture;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Button;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Label;
import com.lowdragmc.lowdraglib2.gui.ui.elements.ScrollerView;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvent;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvents;
import com.lowdragmc.lowdraglib2.gui.util.UISoundUtils;
import dev.vfyjxf.taffy.style.AlignItems;
import dev.vfyjxf.taffy.style.FlexDirection;
import io.github.izakyl.folkways.core.card.client.ClientGroups;
import io.github.izakyl.folkways.core.card.client.GroupList;
import io.github.izakyl.folkways.core.card.client.NameEditor;
import io.github.izakyl.folkways.core.card.net.GroupScope;
import io.github.izakyl.folkways.core.front.api.ui.Inks;
import io.github.izakyl.folkways.core.front.api.ui.Rows;
import io.github.izakyl.folkways.core.front.api.ui.Tokens;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import org.appliedenergistics.yoga.YogaJustify;

/**
 * Filing by hand on a page that lists things in the player's groups. A line is dragged by the dots before it: things
 * and whole groups go into the group they are let go over, or out of any over the ungrouped. Ctrl picks several to go
 * together. Also the groups' heads, with the gear that opens a group's window, and the button that makes one. The page
 * lays out the lines and says which part of it stands for which group. What is done here waits in the book's draft.
 */
final class GroupDrag {
    static final ColorRectTexture PICKED = new ColorRectTexture(0x3083C1A3);
    private static final ColorRectTexture HOVERED = new ColorRectTexture(0x30FFFFFF);
    private static final String GEAR = "folkways_core:textures/gui/desk/gear.png";
    private static final int GEAR_SIZE = 9;
    private static final ColorRectTexture TARGET = new ColorRectTexture(0x5083C1A3);
    // How far the pointer goes before a press on the dots is a drag, how near an edge the list scrolls, and how fast.
    private static final float SLACK = 3;
    private static final float EDGE = 14;
    private static final float SCROLL = 20;

    /** The page the lines are on. */
    interface Page {
        UUID colony();

        GroupList groups();

        /** What can be filed, each with the group it is in. */
        Map<UUID, Optional<UUID>> members();

        /** What scrolls the lines up and down. */
        ScrollerView scroller();

        /** Lays the lines out anew; put off while something is dragged. */
        void show();
    }

    /** What is being dragged: members, or one group with all that is in it. */
    record Load(Set<UUID> members, Optional<GroupList.Group> group) {
    }

    /** Where a load can be let go: a group, or none, over the whole of what it shows. */
    interface Zone {
        Optional<UUID> group();

        boolean holds(float x, float y);

        void mark(IGuiTexture texture);

        static Zone of(UIElement block, Optional<UUID> group) {
            return new Block(block, group);
        }
    }

    private record Block(UIElement block, Optional<UUID> group) implements Zone {
        @Override
        public boolean holds(float x, float y) {
            return GroupDrag.holds(block, x, y);
        }

        @Override
        public void mark(IGuiTexture texture) {
            block.style(style -> style.background(texture));
        }
    }

    private final String token;
    private final GroupScope scope;
    private final String words;
    private final Page page;

    private final Set<UUID> picked = new LinkedHashSet<>();
    private final List<Zone> zones = new ArrayList<>();
    private Load load;
    private Zone over;
    private boolean moved;
    private boolean stale;
    private float pointerX;
    private float pointerY;

    private final Label chosen = Rows.value(Component.empty());
    private final Button unpick = new Button();
    private final Button make = new Button();
    private final Label refused = Rows.note(Component.translatable("folkways.groups.move.refused"));

    /** {@code token} begins every element's id, and {@code words} the keys of what differs between kinds of members. */
    GroupDrag(String token, GroupScope scope, String words, Page page) {
        this.token = token;
        this.scope = scope;
        this.words = words;
        this.page = page;
        chosen.textStyle(style -> style.textColor(Rows.QUIET));
        chosen.layout(layout -> layout.flexShrink(0));
        unpick.setText(Component.translatable("folkways.groups.unpick"));
        unpick.layout(layout -> layout.flexShrink(0));
        unpick.setOnClick(event -> {
            picked.clear();
            page.show();
        });
        Tokens.name(unpick, token + "unpick");
        make.setText(Component.translatable("folkways.groups.new"));
        make.layout(layout -> layout.flexShrink(0));
        make.setOnClick(event -> NameEditor.group(make, true, page.colony(), page.groups(), Optional.empty()));
        Tokens.name(make, token + "groups.new");
        refused.textStyle(style -> style.textColor(Inks.BAD));
        refused.setDisplay(false);
        chosen.setDisplay(false);
        unpick.setDisplay(false);
    }

    /** How many are picked. */
    Label chosen() {
        return chosen;
    }

    /** Lets go of all that is picked. */
    Button unpick() {
        return unpick;
    }

    /** Says that the last move was refused. */
    Label refused() {
        return refused;
    }

    /** Makes a group at the top level; one inside another is made in that one's window, or dragged there. */
    Button make() {
        return make;
    }

    // ---------------------------------------------------------------- a group's head

    /** A group's head: only its arrow does anything, folding it; {@code said} stands between its name and the count. */
    UIElement head(GroupList.Group group, String id, boolean open, boolean held, Consumer<Boolean> turned,
            Component count, List<UIElement> said, Component... tips) {
        UIElement row = bare(Rows.icon(GroupList.stack(group.shownIcon())), Component.literal(group.name()), said,
            count, tips);
        Tokens.name(row, id);
        boolean[] now = {open};
        Label arrow = LessonsPage.arrow(open);
        UIElement fold = new UIElement().addChildren(arrow);
        fold.layout(layout -> layout.flexDirection(FlexDirection.ROW).alignItems(AlignItems.CENTER)
            .justifyContent(YogaJustify.CENTER).width(LessonsPage.ARROW_WIDTH + 1).heightPercent(100).flexShrink(0));
        fold.style(style -> style.tooltips(Component.translatable("folkways.groups.fold")));
        fold.addEventListener(UIEvents.MOUSE_ENTER, event -> fold.style(style -> style.background(HOVERED)), true);
        fold.addEventListener(UIEvents.MOUSE_LEAVE,
            event -> fold.style(style -> style.background(IGuiTexture.EMPTY)), true);
        fold.addEventListener(UIEvents.MOUSE_DOWN, event -> {
            if (event.button == 0) {
                event.stopPropagation();
                UISoundUtils.playButtonClickSound();
                now[0] = !now[0];
                if (!held) {
                    LessonsPage.fold(id, now[0]);
                }
                LessonsPage.turn(arrow, now[0]);
                turned.accept(now[0]);
            }
        });
        Tokens.name(fold, token + "groups.fold." + group.id());
        row.addChildAt(fold, 0);
        return row;
    }

    /** The head of a level, before any arrow: its icon, its name, what is {@code said} of it and how many it holds. */
    static UIElement bare(UIElement icon, Component words, List<UIElement> said, Component count, Component... tips) {
        UIElement row = new UIElement();
        row.layout(layout -> layout.flexDirection(FlexDirection.ROW).alignItems(AlignItems.CENTER).width(0).flexGrow(1)
            .flexShrink(1).minWidth(0).height(Rows.ROW_HEIGHT - 2).minHeight(Rows.ROW_HEIGHT - 2).paddingLeft(1)
            .gapAll(Rows.GAP - 1));
        row.style(style -> style.tooltips(tips));
        Label name = Rows.name(words);
        name.setOverflowVisible(false);
        // As wide as the words, so that what is said of it comes right after them.
        name.layout(layout -> layout.width(Minecraft.getInstance().font.width(words) + 2).flexGrow(0).flexShrink(1)
            .minWidth(0));
        row.addChildren(icon, name);
        said.forEach(row::addChildren);
        return row.addChildren(Rows.spacer(), FacilitiesPage.count(count));
    }

    /** The gear at the end of a head, for all there is to do with the level but folding it. */
    static Button gear(String token, String tip, Runnable open) {
        Button gear = Rows.act();
        gear.layout(layout -> layout.justifyContent(YogaJustify.CENTER).alignItems(AlignItems.CENTER));
        gear.addChildren(new UIElement().layout(layout -> layout.width(GEAR_SIZE).height(GEAR_SIZE))
            .style(style -> style.background(SpriteTexture.of(GEAR))));
        gear.style(style -> style.tooltips(Component.translatable(tip)));
        gear.setOnClick(event -> open.run());
        Tokens.name(gear, token);
        return gear;
    }

    /** The gear that opens a group's window. */
    Button gear(GroupList.Group group) {
        return gear(token + "groups.settings." + group.id(), "folkways.level.group.tip",
            () -> LevelWindow.open(page.scroller(), page.colony(), scope, group.id()));
    }

    // ---------------------------------------------------------------- laying out

    /**
     * Whether the lines may be laid out now, with the old zones forgotten. The line being dragged must stay where it is
     * until it is let go, so until then the page is only marked as behind.
     */
    boolean begin() {
        if (load != null) {
            stale = true;
            return false;
        }
        stale = false;
        zones.clear();
        picked.retainAll(page.members().keySet());
        chosen.setText(picked.isEmpty() ? Component.empty()
            : Component.translatable(words + "chosen", picked.size()));
        chosen.setDisplay(!picked.isEmpty());
        unpick.setDisplay(!picked.isEmpty());
        return true;
    }

    /** Notes a zone. One inside another is noted after it. */
    void zone(Zone zone) {
        zones.add(zone);
    }

    void forget(Zone zone) {
        zones.remove(zone);
    }

    boolean dragging() {
        return load != null;
    }

    boolean draggingGroup() {
        return load != null && load.group().isPresent();
    }

    boolean picked(UUID member) {
        return picked.contains(member);
    }

    /** The dots of one member: they take every picked one along when it is picked itself. */
    Grip grip(UUID member, Component name) {
        Grip grip = new Grip();
        member(grip, () -> member, () -> name);
        grip.picked(picked(member));
        Tokens.name(grip, token + "grip." + member);
        return grip;
    }

    /** Makes these the dots of whichever member their line shows at the time. */
    void member(Grip grip, Supplier<UUID> member, Supplier<Component> name) {
        grip.style(style -> style.tooltips(Component.translatable("folkways.groups.drag"),
            Component.translatable(words + "drag.many").withStyle(ChatFormatting.GRAY)));
        listen(grip, () -> {
            UUID id = member.get();
            return id == null ? null : new Load(picked(id) ? Set.copyOf(picked) : Set.of(id), Optional.empty());
        }, taken -> taken.members().size() > 1
            ? Component.translatable(words + "chosen", taken.members().size()) : name.get(), () -> {
            UUID id = member.get();
            if (id != null && !picked.remove(id)) {
                picked.add(id);
            }
            page.show();
        });
    }

    Grip grip(GroupList.Group group) {
        return grip("group." + group.id(), Component.literal(group.name()), new Load(Set.of(), Optional.of(group)));
    }

    /** Dots that take these along, whatever is picked; {@code said} is what they are called under the pointer. */
    Grip grip(String name, Component said, Load load) {
        Grip grip = new Grip();
        grip.style(style -> style.tooltips(Component.translatable("folkways.groups.drag")));
        listen(grip, () -> load, taken -> said, null);
        Tokens.name(grip, token + "grip." + name);
        return grip;
    }

    /** As wide as the dots, before a line that cannot be dragged. */
    static UIElement blank() {
        return new UIElement().layout(layout -> layout.width(Grip.WIDTH).flexShrink(0));
    }

    // ---------------------------------------------------------------- dragging

    // Ctrl held picks instead of dragging. One listener tells the two apart: a pick lays the list out anew, and a drag
    // begun on a line no longer there would never be told it ended.
    private void listen(Grip grip, Supplier<Load> loading, Function<Load, Component> name, Runnable picking) {
        grip.addEventListener(UIEvents.MOUSE_DOWN, event -> {
            if (event.button != 0) {
                return;
            }
            event.stopPropagation();
            if (picking != null && event.isCtrlDown()) {
                picking.run();
                return;
            }
            Load taken = loading.get();
            if (taken == null) {
                return;
            }
            load = taken;
            moved = false;
            over = null;
            pointerX = event.x;
            pointerY = event.y;
            refused.setDisplay(false);
            Chip chip = new Chip(name.apply(taken));
            // Below the pointer and beside it, so the line it would go into can still be read.
            grip.startDrag(load, chip).setDragTexture(10, 6, chip.width(), Chip.HEIGHT);
        });
        grip.addEventListener(UIEvents.DRAG_SOURCE_UPDATE, event -> {
            if (load != null) {
                moved |= Math.abs(event.x - event.dragStartX) > SLACK || Math.abs(event.y - event.dragStartY) > SLACK;
                pointerX = event.x;
                pointerY = event.y;
                aim();
            }
        });
        grip.addEventListener(UIEvents.DRAG_END, this::release);
    }

    /** What is dragged, by name, on a small plate. */
    private static final class Chip extends TransformTexture {
        private static final int HEIGHT = 14;
        private static final int MOST = 140;
        private final Component name;

        private Chip(Component name) {
            this.name = name;
        }

        private int width() {
            return Math.min(MOST, Minecraft.getInstance().font.width(name)) + 8;
        }

        @Override
        protected void drawInternal(GuiGraphics graphics, float mouseX, float mouseY, float x, float y,
                float width, float height, float partialTicks) {
            int left = Math.round(x);
            int top = Math.round(y);
            Font font = Minecraft.getInstance().font;
            graphics.fill(left, top, left + width(), top + HEIGHT, Inks.POPUP);
            graphics.fill(left, top + HEIGHT - 1, left + width(), top + HEIGHT, Inks.SELECTED);
            var fitted = font.split(name, MOST);
            if (!fitted.isEmpty()) {
                graphics.drawString(font, fitted.get(0), left + 4, top + 3, Inks.TEXT, false);
            }
        }

        @Override
        public IGuiTexture copy() {
            return new Chip(name);
        }
    }

    // Marks the innermost group under the pointer that the load would move into.
    private void aim() {
        Zone found = null;
        if (moved && holds(page.scroller(), pointerX, pointerY)) {
            for (Zone zone : zones) {
                // Those around a group are noted before it, so the last one under the pointer is the innermost.
                if (zone.holds(pointerX, pointerY)) {
                    found = zone;
                }
            }
        }
        if (found != null && !takes(found.group())) {
            found = null;
        }
        if (found != over) {
            mark(over, IGuiTexture.EMPTY);
            over = found;
            mark(over, TARGET);
        }
    }

    private static void mark(Zone zone, IGuiTexture texture) {
        if (zone != null) {
            zone.mark(texture);
        }
    }

    static boolean holds(UIElement element, float x, float y) {
        var at = element.getLocalMouse(x, y);
        return element.isDisplayed() && UIElement.isMouseOverRect(element.getPositionX(), element.getPositionY(),
            element.getSizeWidth(), element.getSizeHeight(), at.x, at.y);
    }

    private boolean takes(Optional<UUID> group) {
        if (load.group().isPresent()) {
            GroupList.Group dragged = load.group().get();
            return !dragged.parent().equals(group)
                && group.filter(into -> page.groups().within(into, dragged.id())).isEmpty();
        }
        Map<UUID, Optional<UUID>> members = page.members();
        return load.members().stream().anyMatch(id -> members.containsKey(id) && !members.get(id).equals(group));
    }

    /** Every tick: near the top or foot of the list a drag scrolls it. */
    void tick() {
        if (load == null || !moved) {
            return;
        }
        ScrollerView scroller = page.scroller();
        float y = scroller.getLocalMouse(pointerX, pointerY).y - scroller.getPositionY();
        float height = scroller.getSizeHeight();
        float hidden = scroller.viewContainer.getSizeHeight() - scroller.viewPort.getSizeHeight();
        // The nearer the edge, the faster.
        float into = y < EDGE ? y - EDGE : Math.max(0, y - height + EDGE);
        float step = SCROLL * Mth.clamp(into / EDGE, -1f, 1f);
        if (step != 0 && hidden > 0) {
            var bar = scroller.verticalScroller;
            bar.setNormalizedValue(Mth.clamp(bar.getNormalizedValue() + step / hidden, 0f, 1f));
            aim();
        }
    }

    private void release(UIEvent event) {
        if (load == null) {
            return;
        }
        Load dropped = load;
        Zone into = over;
        mark(over, IGuiTexture.EMPTY);
        load = null;
        over = null;
        if (into != null) {
            CompoundTag action = dropped.group().map(group -> NameEditor.moved(group, into.group()))
                .orElseGet(() -> NameEditor.assign(scope, dropped.members(), into.group()));
            ClientGroups.send(page.colony(), scope, true, action, reply -> {
                refused.setDisplay(!reply.ok());
                if (reply.ok() && dropped.group().isEmpty()) {
                    picked.removeAll(dropped.members());
                    page.show();
                }
            });
        }
        if (stale) {
            page.show();
        }
    }
}
