package io.github.izakyl.folkways.core.card.client;

import io.github.izakyl.folkways.core.base.PlatformIds;
import io.github.izakyl.folkways.core.base.StackIdentity;
import io.github.izakyl.folkways.core.card.api.notice.Notice;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.data.TextWrap;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Button;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Dialog;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Label;
import com.lowdragmc.lowdraglib2.gui.ui.elements.ScrollerView;
import com.lowdragmc.lowdraglib2.gui.ui.elements.TextField;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Toggle;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvents;
import dev.vfyjxf.taffy.style.AlignItems;
import dev.vfyjxf.taffy.style.FlexDirection;
import dev.vfyjxf.taffy.style.FlexWrap;
import io.github.izakyl.folkways.core.card.api.Card;
import io.github.izakyl.folkways.core.card.api.notice.Line;
import io.github.izakyl.folkways.core.card.net.CardOrders;
import io.github.izakyl.folkways.core.card.net.CardStatus;
import io.github.izakyl.folkways.core.facility.api.Operating;
import io.github.izakyl.folkways.core.facility.api.control.Value;
import io.github.izakyl.folkways.core.front.api.ui.FilterStacks;
import io.github.izakyl.folkways.core.front.api.ui.Inks;
import io.github.izakyl.folkways.core.front.api.ui.ItemDrops;
import io.github.izakyl.folkways.core.front.api.ui.ItemPicker;
import io.github.izakyl.folkways.core.front.api.ui.Picker;
import io.github.izakyl.folkways.core.front.api.ui.Segments;
import io.github.izakyl.folkways.core.front.api.ui.Tick;
import io.github.izakyl.folkways.core.front.api.ui.WorkingHoursEditor;
import io.github.izakyl.folkways.core.front.api.ui.Rows;
import io.github.izakyl.folkways.core.front.api.ui.Slot;
import io.github.izakyl.folkways.core.front.api.ui.Tokens;
import io.github.izakyl.folkways.core.front.client.ControlMenus;
import io.github.izakyl.folkways.core.front.ui.screen.FacilityResidents;
import io.github.izakyl.folkways.core.item.api.ItemFilter;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import javax.annotation.Nullable;
import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * One facility's card on the page, drawn from its elements in card order and the live status the server last sent:
 * commands side by side, settings a line each, readings in a table, lists as rows. Every press goes through
 * {@link ClientCards#press}; a refused one says why under the state line. Labels and icons are the card's own,
 * everything else comes from the locale.
 */
public final class CardView {
    /** The prefix of every element id on a card. */
    public static final String ID = "folkways.card.";
    // The words the command view's facility card has always used; the card shares them.
    static final String KEY = "folkways.rts.facility.";
    static final String ERROR = KEY + "error.";
    private static final ItemStack BUTTON = new ItemStack(Items.REDSTONE_TORCH);
    private static final ItemStack TOGGLE = new ItemStack(Items.CLOCK);
    /** The mark of a command that takes its facility out of the colony. */
    private static final ResourceLocation REMOVES = PlatformIds.of("folkways_core",
        "textures/gui/card/release.png");
    private static final int GOOD = Inks.GOOD;
    private static final int BAD = Inks.BAD;
    private static final int BUSY = Inks.BUSY;
    private static final int GAP = 2;
    private static final float MIN_WIDTH = 164;
    private static final float MAX_ROW = 320;
    /** A compact card's least and most width, frame included, as it stands small in the world. */
    private static final float COMPACT_MIN_WIDTH = 40;
    private static final float COMPACT_MAX_ROW = 160;
    // A section's frame: its padding on either side.
    private static final float FRAME = 8;
    private static final float ROWS_WIDTH = 220;
    private static final float RESIDENTS_WIDTH = 250;
    private static final int FIGURE = 34;
    private static final int COMPACT_FIGURE = 22;
    // A choice with more options than this offers them in a picker rather than side by side.
    private static final long REFUSAL_MS = 6000;
    private static final Map<UUID, Refusal> REFUSED = new ConcurrentHashMap<>();

    /** What the window showing a card does for it. */
    public interface Host {
        /** The hotkey of a command slot, counted from zero, or null when this window gives commands no keys. */
        @Nullable
        default KeyMapping key(int slot) {
            return null;
        }

        /** Whether a target can be picked in the world from this window. */
        default boolean picks() {
            return false;
        }

        /** Starts picking a target in the world for the card's element at {@code index}. */
        default void pick(int index, Card.Element.Target target) {
        }

        /** Shows a place in the world. */
        void ping(BlockPos at);

        /** Opens another facility's card. */
        default void open(UUID colony, UUID facility) {
            CardWindow.open(colony, facility);
        }

        /** Where a picker the card asks for opens; {@code asking} is the element that asked. */
        default UIElement desk(UIElement asking) {
            return asking;
        }

        /** Remembers the picker the card opened, so the window can close it first. */
        default void popup(Dialog dialog) {
        }

        /** Hears a refused press, besides the card saying so. */
        default void refused(Component reason) {
        }

        /** Whether the card says what the facility is running; a bodiless card on a book page runs nothing. */
        default boolean states() {
            return true;
        }

        /** Whether the card scrolls in its own body, or lies in a page that scrolls it (see {@link #card}). */
        default boolean scrolls() {
            return true;
        }

        /**
         * The one quadrant of the card this window shows, a side's information or its controls; empty for the whole
         * card. Elements keep their indices in the whole card, and the commands shown take the hotkeys from the first.
         */
        default Optional<Quadrant> quadrant() {
            return Optional.empty();
        }

        /**
         * Whether the card is drawn small, as it stands in the world beside what it works: one command per
         * line, with choices in side menus and settings on tight lines.
         */
        default boolean compact() {
            return false;
        }
    }

    /** One side of a card, its information or its controls. */
    public record Quadrant(Card.Side side, Card.Face face) {
        public Quadrant {
            java.util.Objects.requireNonNull(side);
            java.util.Objects.requireNonNull(face);
        }

        /** The elements this quadrant of the card holds, each with its index in the whole card. */
        public List<Card.IndexedElement> of(Card card) {
            return card.elements(side, face);
        }
    }

    private record Refusal(Component text, long until) {
    }

    private final CardStatus status;
    private final Host host;
    private final Map<String, Value> values;
    private final Map<Integer, Runnable> slots = new HashMap<>();
    private final List<WorkingHoursEditor> editors = new ArrayList<>();
    private final List<NumberInput> numbers = new ArrayList<>();
    private UIElement page = Rows.page();
    private ScrollerView body = Rows.fills(Rows.box());
    private UIElement footer = Rows.strip();
    private UIElement frame = Rows.fills(Rows.page().addChildren(body, footer));
    private float nameWidth;
    private final boolean compact;
    private final boolean menu;
    private final float maxRow;
    private final int figure;
    private float widest;
    private float estimate;
    // Who may use the facility, kept from one drawing to the next, and where this drawing has it.
    private @Nullable FacilityResidents residents;
    private @Nullable UIElement residentsAt;
    private Runnable[] refusalTick = new Runnable[1];
    private UIElement strip;
    private UIElement table;
    // Where the next element goes: the page, or the body of the section a heading opened.
    private UIElement into;
    // The sections, side by side while they fit.
    private UIElement shelf;
    private UIElement section;
    // Whether the open section lays its controls side by side, and how long their line has grown.
    private boolean side;
    private float reach;

    private CardView(CardStatus status, Host host) {
        this.status = status;
        this.host = host;
        this.values = status.card().withFallbacks(status.parameters());
        this.compact = host.compact();
        this.menu = compact && host.quadrant().filter(q -> q.side() == Card.Side.CONTROL).isPresent();
        this.maxRow = compact ? COMPACT_MAX_ROW : MAX_ROW;
        this.figure = compact ? COMPACT_FIGURE : FIGURE;
        this.widest = compact ? COMPACT_MIN_WIDTH : MIN_WIDTH;
    }

    /** The elements the host shows of a card, each with its index in the whole card. */
    public static List<Card.IndexedElement> shown(Card card, Host host) {
        return host.quadrant().map(quadrant -> quadrant.of(card)).orElseGet(() -> {
            List<Card.IndexedElement> all = new ArrayList<>();
            List<Card.Element> elements = card.elements();
            for (int index = 0; index < elements.size(); index++) {
                all.add(new Card.IndexedElement(index, elements.get(index)));
            }
            return all;
        });
    }

    /** The card drawn for this status, in a scroll view named as the card's body. */
    public static CardView of(CardStatus status, Host host) {
        CardView view = new CardView(status, host);
        view.start();
        return view;
    }

    private void start() {
        build();
        Runnable[] tick = refusalTick;
        page.addEventListener(UIEvents.TICK, event -> tick[0].run());
    }

    /** A card with nothing to draw yet: the words say why. */
    public static ScrollerView waiting(Component words) {
        ScrollerView body = Rows.fills(Rows.box());
        body.addScrollViewChild(Rows.page().addChildren(Rows.note(words)));
        Tokens.name(body, ID + "waiting");
        return body;
    }

    public UIElement body() {
        return frame;
    }

    /** The card itself, for a host that does not let it scroll on its own. */
    public UIElement card() {
        return page;
    }

    /** Redraws from new status, keeping what is being typed in attached while it still exists. */
    public CardView refresh(CardStatus latest) {
        if (status == latest) {
            return this;
        }
        return redraw(latest);
    }

    /** Redraws even when only the host's display inputs have changed. */
    public CardView redraw(CardStatus latest) {
        CardView next = new CardView(latest, host);
        boolean same = status.facility().equals(latest.facility()) && status.colony().equals(latest.colony());
        next.residents = same ? residents : null;
        next.start();
        boolean kept = false;
        NumberInput editing = numbers.stream().filter(input -> input.field().isFocused()).findFirst().orElse(null);
        if (editing != null && same) {
            for (int i = 0; i < next.numbers.size(); i++) {
                NumberInput fresh = next.numbers.get(i);
                if (fresh.number().equals(editing.number())) {
                    kept = keep(editing.field(), fresh.field(), next);
                    if (kept) {
                        if (status != latest) {
                            editing.refreshFrom(fresh);
                        }
                        next.numbers.set(i, editing);
                    }
                    break;
                }
            }
        } else if (residentsAt != null && next.residentsAt != null && next.residents == residents) {
            kept = keep(residentsAt, next.residentsAt, next);
            if (kept) {
                next.residentsAt = residentsAt;
            }
        }
        if (!kept) {
            replaceChildren(page, next.page, null, null);
        }
        if (next.residents != null && next.residentsAt != null && next.residentsAt != next.residents.element()) {
            UIElement in = next.residentsAt.getParent();
            int at = in.getChildren().indexOf(next.residentsAt);
            in.removeChild(next.residentsAt);
            next.residentsAt = next.residents.element();
            in.addChildAt(next.residentsAt, at);
        }
        if (host.scrolls()) {
            replaceChildren(footer, next.footer, null, null);
            footer.setDisplay(next.footer.isDisplayed());
            next.footer = footer;
        }
        refusalTick[0] = next.refusalTick[0];
        next.refusalTick = refusalTick;
        next.page = page;
        next.body = body;
        next.frame = frame;
        return next;
    }

    // An element being typed in stays, and so does every element it lies in up to the page; each takes the fresh one's
    // children around it. False, with nothing changed, when the two drawings do not hold it in the same place.
    private boolean keep(UIElement old, UIElement drawn, CardView next) {
        List<UIElement[]> path = new ArrayList<>();
        while (old != null && drawn != null && old != page) {
            path.add(new UIElement[] {old.getParent(), drawn.getParent(), old, drawn});
            old = old.getParent();
            drawn = drawn.getParent();
        }
        if (old != page || drawn != next.page) {
            return false;
        }
        path.forEach(step -> replaceChildren(step[0], step[1], step[2], step[3]));
        return true;
    }

    private static void replaceChildren(UIElement target, UIElement source, UIElement kept, UIElement replacement) {
        for (UIElement child : target.getSafeChildren()) {
            if (child != kept) {
                target.removeChild(child);
            }
        }
        int index = 0;
        for (UIElement child : source.getSafeChildren()) {
            if (child != replacement) {
                target.addChildAt(child, index);
            }
            index++;
        }
    }

    public UUID facility() {
        return status.facility();
    }

    /** Presses the command in this hotkey slot; false when the card has none there or it cannot be pressed now. */
    public boolean press(int slot) {
        Runnable action = slots.get(slot);
        if (action == null) {
            return false;
        }
        action.run();
        return true;
    }

    /** How wide the card would like to be: its widest line, within reason. */
    public float width() {
        return Math.min(maxRow, widest);
    }

    /** How tall the card is once laid out, or as near as it can tell before. */
    public float height() {
        float laid = page.getSizeHeight();
        return laid > 0 ? laid + 4 + (host.scrolls() && footer.isDisplayed() ? CommandButton.SIZE + GAP : 0)
            : estimate;
    }

    // ---------------------------------------------------------------- building

    private void build() {
        Tokens.name(body, ID + "body");
        Tokens.name(page, ID + "card");
        if (menu) {
            page.layout(layout -> layout.gapAll(1));
            frame.layout(layout -> layout.gapAll(1));
            footer.layout(layout -> layout.flexDirection(FlexDirection.COLUMN).gapAll(1));
        }
        if (host.states() && !menu) {
            page.addChildren(state());
        }
        page.addChildren(refusal());
        if (!compact && host.states() && host.quadrant().isEmpty()) {
            status.identity().ifPresent(identity -> page.addChildren(identity(identity)));
        }
        into = page;
        List<Card.IndexedElement> elements = shown(status.card(), host);
        // Settings a line each share a column for their names; those laid side by side wear theirs above.
        boolean sideBySide = false;
        for (Card.IndexedElement each : elements) {
            Card.Element element = each.element();
            if (element instanceof Card.Element.Heading heading) {
                sideBySide = !menu && heading.layout() == Card.Layout.ROW;
            } else if (!sideBySide && (element instanceof Card.Element.Choice || element instanceof Card.Element.Number
                || element instanceof Card.Element.Flag || element instanceof Card.Element.Items)) {
                nameWidth = Math.max(nameWidth, Name.width(icon(((Card.Element.Parameter) element).icon(), ItemStack.EMPTY),
                    nameOf(element), element instanceof Card.Element.Choice ? "WW" : "", nameRoom()));
            }
        }
        int slot = 0;
        List<CommandButton> removals = new ArrayList<>();
        for (Card.IndexedElement each : elements) {
            int index = each.index();
            Card.Element element = each.element();
            if (!(element instanceof Card.Element.Button || element instanceof Card.Element.Target
                || element instanceof Card.Element.Toggle)) {
                strip = null;
            }
            if (!(element instanceof Card.Element.Readout)) {
                table = null;
            }
            if (element instanceof Card.Element.Button button) {
                CommandButton press = button(button, index, slot++);
                if (button.removes()) {
                    removals.add(press);
                } else {
                    command(press);
                }
            } else if (element instanceof Card.Element.Target target) {
                command(target(target, index, slot++));
            } else if (element instanceof Card.Element.Toggle toggle) {
                command(toggle(toggle, index, slot++));
            } else if (element instanceof Card.Element.Choice choice) {
                choice(choice, index, slot++);
            } else if (element instanceof Card.Element.Number number) {
                number(number, index, slot);
                slot += 2;
            } else if (element instanceof Card.Element.Flag flag) {
                flag(flag, index);
            } else if (element instanceof Card.Element.Items items) {
                items(items, index);
            } else if (element instanceof Card.Element.Readout readout) {
                readout(readout);
            } else if (element instanceof Card.Element.Lines ignored) {
                add(lines());
            } else if (element instanceof Card.Element.Rows rows) {
                add(rows(rows, index));
            } else if (element instanceof Card.Element.Heading heading) {
                section(heading, index);
            } else if (element instanceof Card.Element.Note note) {
                Label words = Rows.note(note.text().component());
                Tokens.name(words, ID + "note." + index);
                add(words);
                grow(12 + 5);
            }
        }
        close();
        footer.layout(layout -> layout.flexShrink(0));
        footer.setDisplay(!removals.isEmpty());
        if (!removals.isEmpty()) {
            for (CommandButton removal : removals) {
                footer.addChildren(removal);
            }
            if (!host.scrolls()) {
                page.addChildren(footer);
            }
            grow(CommandButton.SIZE + GAP);
        }
        if (elements.isEmpty()) {
            page.addChildren(Rows.note(Component.translatable(KEY + "card.none")));
            grow(12 + 5);
        }
        grow(12);
        if (host.scrolls()) {
            body.addScrollViewChild(page);
        }
    }

    /**
     * A command joins the strip of commands before it, or starts one; strips wrap when the card is narrow. In a
     * section laid side by side it takes its place among the settings.
     */
    private void command(CommandButton press) {
        if (menu) {
            add(press);
            widest = Math.max(widest, press.width() + FRAME);
            grow(CommandButton.ROW_HEIGHT + 1);
            return;
        }
        if (side) {
            flow(press, press.width());
            return;
        }
        if (strip == null) {
            strip = Rows.strip();
            strip.layout(layout -> layout.gapAll(GAP).flexWrap(FlexWrap.WRAP).flexShrink(0));
            strip.addClass("folkways_card_commands");
            add(strip);
            grow(CommandButton.SIZE + 5);
        }
        float line = strip.getChildren().stream().map(CommandButton.class::cast)
            .reduce(0f, (sum, each) -> sum + each.width() + GAP, Float::sum);
        float within = line % maxRow;
        if (within > 0 && within + press.width() > maxRow) {
            grow(CommandButton.SIZE + GAP);
        }
        widest = Math.max(widest, Math.min(maxRow, line + press.width()));
        strip.addChildren(press);
    }

    // ---------------------------------------------------------------- sections

    private void add(UIElement element) {
        into.addChildren(element);
    }

    /**
     * A heading opens a section, framed on the page, that holds what follows up to the next heading. Sections laid
     * side by side stand beside each other while the card is wide enough; one of lines spans the card.
     */
    private void section(Card.Element.Heading heading, int index) {
        close();
        side = !menu && heading.layout() == Card.Layout.ROW;
        if (!side) {
            // A section of lines spans the page on its own: in a wrapping shelf its width would be indefinite and
            // its lines would collapse.
            shelf = null;
        } else if (shelf == null) {
            shelf = new UIElement();
            shelf.layout(layout -> layout.flexDirection(FlexDirection.ROW).flexWrap(FlexWrap.WRAP).widthPercent(100)
                .gapAll(GAP).flexShrink(0));
            Tokens.name(shelf, ID + "sections");
            page.addChildren(shelf);
        }
        section = new UIElement();
        section.addClass("folkways_card");
        section.layout(layout -> layout.flexDirection(FlexDirection.COLUMN).paddingAll(FRAME / 2).gapAll(2)
            .flexShrink(side ? 1 : 0).minWidth(0));
        if (side) {
            section.layout(layout -> layout.flexGrow(1));
        } else {
            section.layout(layout -> layout.widthPercent(100));
        }
        Tokens.name(section, ID + "section." + index);
        UIElement title = Rows.heading(heading.text().component());
        title.layout(layout -> layout.height(12));
        Tokens.name(title, ID + "heading." + index);
        section.addChildren(title);
        (side ? shelf : page).addChildren(section);
        if (side) {
            UIElement flow = new UIElement();
            flow.layout(layout -> layout.flexDirection(FlexDirection.ROW).flexWrap(FlexWrap.WRAP).widthPercent(100)
                .alignItems(AlignItems.FLEX_END).gapAll(GAP));
            section.addChildren(flow);
            into = flow;
        } else {
            into = section;
        }
        reach = 0;
        grow(12 + 2 + FRAME + GAP);
    }

    /** Ends the open section: one laid side by side asks for the width of its line, to stand beside the next. */
    private void close() {
        if (section != null && side) {
            float wanted = Math.min(maxRow, reach + FRAME);
            section.layout(layout -> layout.width(wanted));
            widest = Math.max(widest, wanted);
            grow((float) Math.ceil(reach / (maxRow - FRAME)) * (34 + GAP));
        }
        section = null;
        strip = null;
        table = null;
    }

    /** Lays a control in the open section's line. */
    private void flow(UIElement control, float width) {
        into.addChildren(control);
        reach += (reach > 0 ? GAP : 0) + width;
    }

    /**
     * Lays a setting: on a line of its own, its name in the card's shared column and its controls at the far end;
     * in a section laid side by side, its name above its controls.
     */
    private void lay(String id, Name name, float width, float height, UIElement... controls) {
        if (side) {
            UIElement field = new UIElement();
            field.layout(layout -> layout.flexDirection(FlexDirection.COLUMN).gapAll(1).flexShrink(0));
            UIElement under = new UIElement();
            under.layout(layout -> layout.flexDirection(FlexDirection.ROW).alignItems(AlignItems.CENTER).gapAll(GAP));
            under.addChildren(controls);
            field.addChildren(name, under);
            Tokens.name(field, id);
            flow(field, Math.max(name.width(), width));
            return;
        }
        UIElement row = setting(id, name);
        // A compact card's controls stand in a column of their own right after the names, a table of one line each;
        // a full card's at the far end.
        if (!compact) {
            row.addChildren(Rows.spacer());
        }
        row.addChildren(controls);
        add(row);
        widest = Math.max(widest, Math.min(maxRow, nameWidth + width + 3 * GAP + 4 + FRAME));
        grow(Math.max(height, 12) + (compact ? 2 + 3 : 4 + 5));
    }

    // ---------------------------------------------------------------- state

    public record Activity(int color, Component text) {
    }

    /** The menu puts this in its title. Other cards give it a line of its own. */
    public Activity activity() {
        int color;
        Component text;
        Optional<Operating.Recent> recent = status.recent();
        if (!status.running().isEmpty()) {
            color = BUSY;
            List<Component> names = status.running().stream().map(this::routineName).toList();
            text = Component.translatable(KEY + "running", net.minecraft.network.chat.ComponentUtils.formatList(names, Component.literal(", ")));
        } else if (recent.isPresent()) {
            color = recent.get().ending().equals("done") ? GOOD : BAD;
            text = Component.translatable(KEY + "last", routineName(recent.get().routine()), ending(recent.get()));
        } else {
            color = Rows.QUIET;
            text = Component.translatable(KEY + "idle");
        }
        return new Activity(color, text);
    }

    private UIElement state() {
        Activity state = activity();
        UIElement line = Rows.strip();
        line.layout(layout -> layout.gapAll(4).height(12).flexShrink(0));
        Tokens.name(line, ID + "state");
        Label label = Rows.value(state.text());
        label.textStyle(style -> style.textColor(state.color()));
        line.addChildren(new Lamp(state.color()), label);
        grow(12 + 5);
        return line;
    }

    /**
     * What the facility is under the name in the caption, and the group it is in, with the button that names it, gives
     * it an icon and files it.
     */
    private UIElement identity(CardStatus.Identity identity) {
        UIElement line = Rows.strip();
        line.layout(layout -> layout.gapAll(4).flexShrink(0));
        Tokens.name(line, ID + "identity");
        Component place = identity.group().isPresent()
            ? Component.translatable("folkways.groups.in.path", identity.groupPath())
            : Component.translatable("folkways.groups.none");
        Label under = Rows.name(place);
        under.layout(layout -> layout.flexGrow(0).widthPercent(100));
        under.textStyle(style -> style.textColor(Rows.QUIET));
        Label what = Rows.name(identity.defaultTitle());
        what.layout(layout -> layout.flexGrow(0).widthPercent(100));
        UIElement words = new UIElement();
        words.layout(layout -> layout.flexDirection(FlexDirection.COLUMN).flexGrow(1).flexShrink(1).minWidth(0)
            .gapAll(1));
        words.addChildren(what, under);
        Button edit = Rows.act();
        edit.addChildren(Rows.actIcon(new ItemStack(Items.NAME_TAG)));
        edit.style(style -> style.tooltips(Component.translatable("folkways.groups.edit.facility")));
        edit.setOnClick(event -> {
            event.stopPropagation();
            host.popup(NameEditor.facility(edit, status.colony(), status.facility(), identity));
        });
        Tokens.name(edit, ID + "identity.edit");
        line.addChildren(Rows.icon(GroupList.stack(identity.shownIcon())), words, edit);
        grow(24 + 5);
        return line;
    }

    /** A routine as its button or target is labelled, rather than by its id. */
    private Component routineName(String routine) {
        for (Card.Element element : status.card().elements()) {
            if (element instanceof Card.Element.Button button && button.routine().equals(routine)) {
                return label(button.label(), routine);
            }
            if (element instanceof Card.Element.Target target && target.routine().equals(routine)) {
                return label(target.label(), routine);
            }
        }
        return Component.literal(routine);
    }

    /** Why the last press on this card was refused, for a few seconds after. */
    private UIElement refusal() {
        Label line = Rows.text(Component.empty());
        line.textStyle(style -> style.textColor(BAD));
        Tokens.name(line, ID + "refusal");
        UUID facility = status.facility();
        Refusal[] drawn = {null};
        Runnable shown = () -> {
            Refusal refusal = REFUSED.get(facility);
            boolean showing = refusal != null && Util.getMillis() < refusal.until();
            if (!showing && refusal != null) {
                REFUSED.remove(facility, refusal);
            }
            if (showing != line.isDisplayed()) {
                line.setDisplay(showing);
            }
            if (showing && refusal != drawn[0]) {
                drawn[0] = refusal;
                line.setText(refusal.text());
            }
        };
        shown.run();
        // A hidden element does not tick, so the card itself ticks the refusal line.
        refusalTick[0] = shown;
        return line;
    }

    private static Component ending(Operating.Recent recent) {
        var ending = Component.translatable(KEY + "ending." + switch (recent.ending()) {
            case "done", "failed", "dropped", "revoked", "refused" -> recent.ending();
            default -> "other";
        });
        recent.reason().ifPresent(reason -> ending.append(" · ").append(reason.startsWith("folkways.")
            ? Component.translatable(reason) : Component.literal(reason)));
        return ending;
    }

    // ---------------------------------------------------------------- presses

    private void send(CardOrders.Press press) {
        UUID facility = status.facility();
        ClientCards.press(status.colony(), facility, press, refused -> {
            if (refused.isEmpty()) {
                REFUSED.remove(facility);
                return;
            }
            refusal(refused.get()).ifPresent(text -> {
                REFUSED.put(facility, new Refusal(text, Util.getMillis() + REFUSAL_MS));
                host.refused(text);
            });
        });
    }

    /** What a refusal key says to the player; a stale press, overtaken by a newer one, says nothing. */
    static Optional<Component> refusal(Notice notice) {
        String key = notice.key();
        if (key.equals("stale")) {
            return Optional.empty();
        }
        if (key.startsWith(CardOrders.REASON)) {
            return Optional.of(notice.component());
        }
        String known = switch (key) {
            case "missing", "hidden", "manual", "unloaded", "refused", "background", "changed", "pick", "parameter" ->
                key;
            default -> key.startsWith("disabled.") ? key : "invalid";
        };
        return Optional.of(Component.translatable(ERROR + known));
    }

    private Optional<String> disabled(String key) {
        return Optional.ofNullable(status.disabled().get(key));
    }

    private static Component why(String reason) {
        return Component.translatable(KEY + "disabled." + reason).withStyle(ChatFormatting.RED);
    }

    private void act(CommandButton press, int slot, Runnable action) {
        if (press.isActive()) {
            slots.put(slot, action);
        }
        press.setOnClick(event -> {
            if (event.button == 0 && press.isActive()) {
                action.run();
            }
        });
    }

    // ---------------------------------------------------------------- commands

    private CommandButton button(Card.Element.Button button, int index, int slot) {
        String routine = button.routine();
        KeyMapping key = host.key(slot);
        Component label = label(button.label(), routine);
        CommandButton press = new CommandButton(button.removes() ? ItemStack.EMPTY : icon(button.icon(), BUTTON))
            .key(key).press();
        if (button.removes()) {
            press.sprite(REMOVES).tint(BAD);
        }
        if (menu) {
            press.menuRow(label);
        } else if (!compact || button.removes()) {
            press.label(label);
        }
        Tokens.name(press, ID + "button." + routine);
        Optional<String> disabled = disabled(routine);
        press.setActive(disabled.isEmpty());
        press.style(style -> style.tooltips(named(key, label),
            disabled.map(CardView::why).orElseGet(() -> Component.translatable(
                button.removes() ? "folkways.selection.delete.tip" : KEY + "button.tip"))));
        act(press, slot, () -> send(new CardOrders.Press.Run(index, routine)));
        return press;
    }

    private CommandButton target(Card.Element.Target target, int index, int slot) {
        KeyMapping key = host.key(slot);
        Component label = label(target.label(), target.routine());
        CommandButton press = new CommandButton(icon(target.icon(), BUTTON)).key(key)
            .byDefault(target.defaultCommand() && host.picks()).press();
        if (menu) {
            press.menuRow(label);
        } else if (!compact) {
            press.label(label);
        }
        Tokens.name(press, ID + "target." + target.routine());
        Optional<String> disabled = disabled(Card.Element.Target.statusKey(index));
        press.setActive(disabled.isEmpty() && host.picks());
        Component tip = disabled.map(CardView::why).orElseGet(() -> host.picks()
            ? Component.translatable(KEY + (target.defaultCommand() ? "target.default" : "target.tip"))
            : Component.translatable(ID + "target.elsewhere").withStyle(ChatFormatting.GRAY));
        press.style(style -> style.tooltips(named(key, label), tip));
        act(press, slot, () -> host.pick(index, target));
        return press;
    }

    private CommandButton toggle(Card.Element.Toggle toggle, int index, int slot) {
        String trigger = toggle.trigger();
        KeyMapping key = host.key(slot);
        boolean on = status.triggers().getOrDefault(trigger, false);
        CommandButton press = new CommandButton(icon(toggle.icon(), TOGGLE)).key(key).lamp(on).press();
        if (menu) {
            press.menuRow(Component.literal(trigger));
        } else if (!compact) {
            press.label(Component.literal(trigger));
        }
        Tokens.name(press, ID + "toggle." + trigger);
        if (on) {
            press.addClass("folkways_chosen");
        }
        press.style(style -> style.tooltips(named(key, Component.literal(trigger)),
            Component.translatable(on ? KEY + "toggle.on" : KEY + "toggle.off")
                .withStyle(on ? ChatFormatting.GREEN : ChatFormatting.GRAY),
            Component.translatable(KEY + "toggle.tip")));
        act(press, slot, () -> send(new CardOrders.Press.Toggle(index, trigger, !on)));
        return press;
    }

    // ---------------------------------------------------------------- settings

    /** A setting's line: its name in the shared column, then its control. */
    private UIElement setting(String id, Name name) {
        UIElement line = new UIElement();
        line.addClass("folkways_row");
        line.layout(layout -> layout.flexDirection(FlexDirection.ROW).widthPercent(100)
            .flexWrap(compact ? FlexWrap.NO_WRAP : FlexWrap.WRAP)
            .alignItems(AlignItems.CENTER).gapAll(GAP).paddingAll(compact ? 1 : 2).flexShrink(0));
        Tokens.name(line, id);
        float shared = nameWidth;
        name.layout(layout -> layout.width(shared));
        line.addChildren(name);
        return line;
    }

    /**
     * A choice: its name with the hotkey that steps to the next option, then its options butted together as one row of
     * tags with the chosen one pressed in and ticked. A list too long for that is one button that opens a picker instead.
     */
    private void choice(Card.Element.Choice choice, int index, int slot) {
        KeyMapping key = host.key(slot);
        Value value = values.get(choice.param());
        int chosen = value instanceof Value.Text text ? choice.options().indexOf(text.value()) : -1;
        Optional<String> disabled = disabled(Card.Element.Choice.statusKey(index));
        Component title = label(choice.label(), choice.param());
        if (disabled.isEmpty() && !choice.options().isEmpty()) {
            int next = Math.floorMod(chosen + 1, choice.options().size());
            slots.put(slot, () -> send(new CardOrders.Press.Choose(index, choice.param(), next)));
        }
        if (menu && choice.options().size() <= 8) {
            choiceMenu(choice, index, chosen, disabled, title, key);
            return;
        }
        Name name = new Name(icon(choice.icon(), ItemStack.EMPTY), title, key, nameRoom(), compact);
        boolean icons = IntStream.range(0, choice.options().size())
            .anyMatch(option -> !optionIcon(choice, option).isEmpty());
        UIElement set = new UIElement();
        set.layout(layout -> layout.flexDirection(FlexDirection.ROW).alignItems(AlignItems.CENTER).gapAll(0)
            .flexShrink(0));
        float width = 0;
        for (int option = 0; option < choice.options().size(); option++) {
            int picked = option;
            Component words = optionLabel(choice, option);
            boolean selected = option == chosen;
            Chip chip = new Chip(optionIcon(choice, option), words, icons, selected);
            Tokens.name(chip, ID + "choice." + choice.param() + "." + choice.options().get(option));
            chip.setActive(disabled.isEmpty());
            Component tip = disabled.map(CardView::why).orElseGet(() -> Component.translatable(selected
                ? KEY + "choice.current" : choice.run().isPresent() ? KEY + "choice.run" : KEY + "choice.tip"));
            chip.style(style -> style.tooltips(named(key, title).copy().append(Component.literal(" · ")
                .withStyle(ChatFormatting.GRAY)).append(words), tip));
            chip.setOnClick(event -> {
                if (event.button == 0 && chip.isActive() && (picked != chosen || choice.run().isPresent())) {
                    send(new CardOrders.Press.Choose(index, choice.param(), picked));
                }
            });
            set.addChildren(chip);
            width += chip.width();
        }
        // What does not fit beside the name, or above in a section laid side by side, is picked from a list.
        float room = maxRow - FRAME - (side ? 0 : nameWidth + 3 * GAP + 4 + FRAME);
        if (choice.options().size() > Segments.MOST || width > room) {
            lay(ID + "choice." + choice.param(), name, compact ? 64 : 120, 20,
                opener(choice, index, chosen, disabled, title));
        } else {
            lay(ID + "choice." + choice.param(), name, Math.max(0, width), Chip.height(icons), set);
        }
    }

    /** Short lists open alongside the command. Longer lists keep the searchable picker. */
    private void choiceMenu(Card.Element.Choice choice, int index, int chosen, Optional<String> disabled,
                            Component title, KeyMapping key) {
        String id = ID + "choice." + choice.param();
        Component current = chosen < 0 ? Component.translatable(ID + "choice.none") : optionLabel(choice, chosen);
        CommandButton open = new CommandButton(icon(choice.icon(), ItemStack.EMPTY)).press().key(key)
            .menuRow(title.copy().append("  ").append(current.copy().withStyle(ink -> ink.withColor(Inks.QUIET & 0xFFFFFF)))).submenu();
        Tokens.name(open, id + ".open");
        open.setActive(disabled.isEmpty() && !choice.options().isEmpty());
        disabled.ifPresent(reason -> open.style(style -> style.tooltips(why(reason))));
        UIElement row = new UIElement().layout(layout -> layout.widthPercent(100).flexShrink(0));
        Tokens.name(row, id);
        row.addChildren(open);
        add(row);
        widest = Math.max(widest, open.width() + FRAME);
        grow(CommandButton.ROW_HEIGHT + 1);

        List<CommandButton> options = new ArrayList<>();
        for (int i = 0; i < choice.options().size(); i++) {
            int picked = i;
            Component words = optionLabel(choice, i);
            ItemStack icon = optionIcon(choice, i);
            CommandButton option = new CommandButton(icon).press().menuRow(words);
            Tokens.name(option, id + "." + choice.options().get(i));
            if (i == chosen) {
                option.addClass("folkways_chosen");
                option.tint(Inks.SELECTED);
                if (icon.isEmpty()) {
                    option.glyph("✓");
                }
            }
            if (option.width() + 4 > ControlMenus.OPTION_WIDTH) {
                option.style(style -> style.tooltips(words));
            }
            option.setOnClick(event -> {
                if (event.button == 0 && open.isActive()) {
                    ControlMenus.closeChoices();
                    if (picked != chosen || choice.run().isPresent()) {
                        send(new CardOrders.Press.Choose(index, choice.param(), picked));
                    }
                }
            });
            options.add(option);
        }
        ControlMenus.choices(status.facility(), open, options);
    }

    /** A long choice's button: what is chosen, worn as its icon and name; a click opens the options. */
    private Button opener(Card.Element.Choice choice, int index, int chosen, Optional<String> disabled,
                          Component title) {
        Button press = Rows.wearing();
        press.layout(layout -> layout.widthAuto().minWidth(compact ? 40 : 80).maxWidth(compact ? 72 : 160)
            .height(compact ? 18 : 20).flexShrink(1));
        Label worn = Rows.worn(chosen >= 0 ? optionLabel(choice, chosen)
            : Rows.placeholder(Component.translatable(ID + "choice.none")));
        // Words too long for the button roll while it is pointed at, rather than spill past it.
        worn.textStyle(style -> style.textWrap(TextWrap.HOVER_ROLL));
        if (chosen >= 0 && !optionIcon(choice, chosen).isEmpty()) {
            press.addChildren(Rows.icon(optionIcon(choice, chosen)));
        }
        press.addChildren(worn);
        Tokens.name(press, ID + "choice." + choice.param() + ".open");
        press.setActive(disabled.isEmpty());
        press.style(style -> style.tooltips(title, disabled.map(CardView::why)
            .orElseGet(() -> Component.translatable(ID + "choice.open"))));
        press.setOnClick(event -> {
            if (event.button != 0 || !press.isActive()) {
                return;
            }
            List<Picker.Row> rows = new ArrayList<>();
            for (int option = 0; option < choice.options().size(); option++) {
                rows.add(new Picker.Row(choice.options().get(option), optionLabel(choice, option),
                    optionIcon(choice, option)));
            }
            host.popup(Picker.open(press, title, rows,
                chosen >= 0 ? choice.options().get(chosen) : null, picked -> {
                    int option = choice.options().indexOf(picked);
                    if (option >= 0 && (option != chosen || choice.run().isPresent())) {
                        send(new CardOrders.Press.Choose(index, choice.param(), option));
                    }
                }));
        });
        return press;
    }

    /**
     * An option's words: its label, or for an unlabelled option that names a game object, that object's name.
     */
    static Component optionLabel(Card.Element.Choice choice, int option) {
        if (choice.labels().isEmpty()) {
            ResourceLocation id = ResourceLocation.tryParse(choice.options().get(option));
            if (id != null) {
                return Picker.labelOf(id);
            }
        }
        return Component.literal(choice.label(option));
    }

    private static ItemStack optionIcon(Card.Element.Choice choice, int option) {
        Optional<ItemStack> named = choice.icon(option).flatMap(BuiltInRegistries.ITEM::getOptional)
            .filter(item -> item != Items.AIR).map(ItemStack::new);
        if (named.isPresent() || !choice.labels().isEmpty() || !choice.icons().isEmpty()) {
            return named.orElse(ItemStack.EMPTY);
        }
        ResourceLocation id = ResourceLocation.tryParse(choice.options().get(option));
        return id == null ? ItemStack.EMPTY : Picker.iconOf(id);
    }

    /** A number between its bounds: a step down, the value (typed, when the card allows), a step up. */
    private void number(Card.Element.Number number, int index, int slot) {
        String param = number.param();
        Value value = values.get(param);
        Component title = label(number.label(), param);
        Name name = new Name(icon(number.icon(), ItemStack.EMPTY), title, null, nameRoom(), compact);
        CommandButton down = stepper(number, index, slot + 1, -1, value, title);
        CommandButton up = stepper(number, index, slot, 1, value, title);
        UIElement shown;
        Component amount = value instanceof Value.Real real ? Component.literal(figure(real.value()))
            : Component.literal("–");
        if (number.typed()) {
            NumberInput input = new NumberInput(number, amount.getString(), text -> {
                try {
                    double typed = Double.parseDouble(text.trim());
                    if (!(value instanceof Value.Real real) || real.value() != typed) {
                        send(new CardOrders.Press.Set(index, param, Value.of(typed)));
                        return true;
                    }
                } catch (NumberFormatException ignored) {
                    // An empty or half-typed field leaves the value as it was.
                }
                return false;
            });
            numbers.add(input);
            TextField field = input.field();
            field.setNumbersOnlyDouble(number.min(), number.max());
            field.textFieldStyle(style -> style.placeholder(Component.empty()));
            field.setText(amount.getString(), false);
            field.layout(layout -> layout.width(figure + 6).height(16).flexShrink(0));
            field.style(style -> style.tooltips(title, Component.translatable(ID + "number.typed",
                figure(number.min()), figure(number.max()))));
            shown = field;
            Tokens.name(field, ID + "number." + param + ".field");
        } else {
            Label figured = Rows.value(amount);
            figured.layout(layout -> layout.width(figure).flexShrink(0));
            figured.textStyle(style -> style.textAlignHorizontal(
                com.lowdragmc.lowdraglib2.gui.ui.data.Horizontal.CENTER).adaptiveWidth(false));
            Tokens.name(figured, ID + "number." + param + ".value");
            shown = figured;
        }
        lay(ID + "number." + param, name, 2 * CommandButton.SIZE + figure + 6 + 2 * GAP, CommandButton.SIZE,
            down, shown, up);
    }

    private CommandButton stepper(Card.Element.Number number, int index, int slot, int direction, Value value,
                                  Component title) {
        KeyMapping key = host.key(slot);
        CommandButton press = new CommandButton(ItemStack.EMPTY).glyph(direction > 0 ? "+" : "−").key(key).press();
        Tokens.name(press, ID + "number." + number.param() + (direction > 0 ? ".increase" : ".decrease"));
        press.setActive(value != null && number.accepts(value) && !number.adjust(value, direction).equals(value));
        press.style(style -> style.tooltips(named(key, title),
            Component.translatable(KEY + (direction > 0 ? "number.increase" : "number.decrease"))));
        act(press, slot, () -> send(new CardOrders.Press.Step(index, number.param(), direction)));
        return press;
    }

    /**
     * An on/off setting: its name, then a box ticked while it is on. In a section laid side by side the box comes first
     * and its name after it.
     */
    private void flag(Card.Element.Flag flag, int index) {
        String param = flag.param();
        boolean on = values.get(param) instanceof Value.Bool bool && bool.on();
        Component title = label(flag.label(), param);
        Component tip = Component.translatable(on ? KEY + "value.on" : KEY + "value.off");
        if (side) {
            ItemStack worn = icon(flag.icon(), ItemStack.EMPTY);
            Toggle box = Tick.named(ID + "flag." + param, title,
                next -> send(new CardOrders.Press.Set(index, param, Value.of(next))));
            box.setOn(on, false);
            box.style(style -> style.tooltips(title, tip));
            UIElement tag = new UIElement();
            tag.layout(layout -> layout.flexDirection(FlexDirection.ROW).alignItems(AlignItems.CENTER)
                .height(CommandButton.SIZE).flexShrink(0).gapAll(2));
            if (!worn.isEmpty()) {
                tag.addChildren(Rows.icon(worn));
            }
            tag.addChildren(box);
            flow(tag, (worn.isEmpty() ? 0 : 18) + Tick.width(title));
            return;
        }
        Toggle box = Tick.bare();
        box.setOn(on, false);
        box.setOnToggleChanged(next -> {
            if (next != on) {
                send(new CardOrders.Press.Set(index, param, Value.of(next)));
            }
        });
        box.style(style -> style.tooltips(title, tip));
        Tokens.name(box, ID + "flag." + param);
        lay(ID + "flag." + param + ".line",
            new Name(icon(flag.icon(), ItemStack.EMPTY), title, null, nameRoom(), compact), 16, 16, box);
    }

    public boolean draggingHours() {
        return editors.stream().anyMatch(WorkingHoursEditor::dragging);
    }

    private void hours(Card.Element.Hours hours, int index) {
        String param = hours.param();
        WorkingHoursEditor editor = new WorkingHoursEditor(ID + "hours." + param, null,
            next -> send(new CardOrders.Press.Set(index, param, Card.Element.Hours.encode(next))));
        editor.sync(values.get(param) instanceof Value.Text text ? Card.Element.Hours.decode(text) : hours.initial(),
            hours.initial(), null);
        editors.add(editor);
        add(Rows.row().addChildren(Rows.icon(icon(hours.icon(), ItemStack.EMPTY)), Rows.name(nameOf(hours))));
        add(editor);
    }

    /** A list of item rules: the first one's icon and what they come to; a click opens the item picker on them. */
    private void items(Card.Element.Items items, int index) {
        String param = items.param();
        List<ItemFilter> held = values.get(param) instanceof Value.Items list ? list.filters() : List.of();
        Component title = label(items.label(), param);
        Name name = new Name(icon(items.icon(), ItemStack.EMPTY), title, null, nameRoom(), compact);
        Button press = Rows.wearing();
        press.layout(layout -> layout.widthAuto().minWidth(compact ? 40 : 80).maxWidth(compact ? 72 : 160)
            .height(compact ? 18 : 20).flexShrink(1));
        Component summary = held.isEmpty() ? Rows.placeholder(Component.translatable(ID + "items.none"))
            : held.size() == 1 ? ItemPicker.labelOf(held.get(0))
            : Component.translatable(ID + "items.more", ItemPicker.labelOf(held.get(0)), held.size() - 1);
        if (!held.isEmpty()) {
            press.addChildren(Rows.icon(ItemPicker.iconOf(held.get(0))));
        }
        Label words = Rows.worn(summary);
        words.textStyle(style -> style.textWrap(TextWrap.HOVER_ROLL));
        press.addChildren(words);
        Tokens.name(press, ID + "items." + param);
        List<Component> tips = new ArrayList<>();
        tips.add(title);
        held.stream().limit(8).map(ItemPicker::labelOf)
            .forEach(each -> tips.add(each.copy().withStyle(ChatFormatting.GRAY)));
        tips.add(Component.translatable(ID + "items.tip"));
        press.style(style -> style.tooltips(tips.toArray(Component[]::new)));
        press.setOnClick(event -> {
            if (event.button != 0) {
                return;
            }
            UIElement desk = host.desk(press);
            if (items.single()) {
                ResourceLocation current = held.stream().filter(filter -> filter.kind() == ItemFilter.Kind.ITEM)
                    .map(ItemFilter::id).findFirst().orElse(null);
                host.popup(ItemPicker.one(desk, title, current, items.blocks(), id ->
                    send(new CardOrders.Press.Set(index, param, new Value.Items(List.of(ItemFilter.item(id)))))));
            } else {
                host.popup(ItemPicker.many(desk, title, held, items.blocks(), filters ->
                    send(new CardOrders.Press.Set(index, param, new Value.Items(filters)))));
            }
        });
        // An item dragged in from a recipe viewer is taken as the picker would take it: one item names it alone;
        // a list adds the item, or the tag or search a dragged rule stands for.
        ItemDrops.on(press, new ItemDrops.Drop() {
            @Override
            public boolean accepts(ItemStack stack) {
                return dropped(stack).isPresent();
            }

            @Override
            public void take(ItemStack stack) {
                dropped(stack).ifPresent(filter -> {
                    List<ItemFilter> next = new ArrayList<>(items.single() ? List.of() : held);
                    if (!next.contains(filter)) {
                        next.add(filter);
                    }
                    Value value = new Value.Items(next);
                    if (items.accepts(value)) {
                        send(new CardOrders.Press.Set(index, param, value));
                    }
                });
            }

            private Optional<ItemFilter> dropped(ItemStack stack) {
                if (stack.isEmpty()) {
                    return Optional.empty();
                }
                if (items.single()) {
                    return Optional.of(stack.getItem()).filter(item -> !items.blocks() || item instanceof BlockItem)
                        .map(item -> ItemFilter.item(BuiltInRegistries.ITEM.getKey(item)));
                }
                return FilterStacks.parse(stack).filter(filter -> !items.blocks() || filter.kind() != ItemFilter.Kind.ITEM
                    || BuiltInRegistries.ITEM.get(filter.id()) instanceof BlockItem);
            }
        });
        lay(ID + "items." + param + ".line", name, compact ? 64 : 120, 20, press);
    }

    // ---------------------------------------------------------------- what the facility tells

    private void readout(Card.Element.Readout readout) {
        if (table == null) {
            table = Rows.table();
            add(table);
        }
        Optional<CardStatus.Reading> reading = status.readings().stream()
            .filter(each -> each.name().equals(readout.reading())).findFirst();
        table.addChildren(readout(readout, reading));
        grow(Rows.ROW_HEIGHT + 1);
    }

    private UIElement readout(Card.Element.Readout readout, Optional<CardStatus.Reading> reading) {
        UIElement line = Rows.row();
        Tokens.name(line, ID + "readout." + readout.reading());
        line.addChildren(Rows.name(label(readout.label(), readout.reading())));
        Optional<Value> value = reading.flatMap(CardStatus.Reading::value);
        if (value.isEmpty()) {
            Label none = Rows.value(Component.translatable(KEY + "value.none"));
            none.textStyle(style -> style.textColor(Rows.QUIET));
            return line.addChildren(none);
        }
        switch (readout.as()) {
            case LIGHT -> {
                boolean on = lit(value.get());
                Label words = Rows.value(Component.translatable(on ? KEY + "value.on" : KEY + "value.off"));
                words.textStyle(style -> style.textColor(on ? GOOD : Rows.QUIET));
                line.addChildren(new Lamp(on ? GOOD : Inks.UNLIT), words);
            }
            case PROGRESS -> {
                double[] range = reading.flatMap(CardStatus.Reading::range).orElse(new double[] {0, 1});
                double fraction = fraction(value.get(), range);
                UIElement meter = Rows.meter();
                Rows.meterFill(meter, (float) (fraction * 100), GOOD);
                meter.layout(layout -> layout.flexGrow(0).width(60));
                line.addChildren(meter, Rows.value(Component.literal(Math.round(fraction * 100) + "%")));
            }
            case SLOTS -> {
                List<ItemStack> stacks = stacks(value.get());
                if (stacks.isEmpty()) {
                    line.addChildren(Rows.value(text(value.get())));
                } else {
                    for (ItemStack stack : stacks.subList(0, Math.min(6, stacks.size()))) {
                        line.addChildren(new Slot(stack));
                    }
                }
            }
            case TEXT -> line.addChildren(Rows.value(text(value.get())));
        }
        return line;
    }

    /** The facility's status lines, as its hover card tells them. */
    private UIElement lines() {
        UIElement told = new UIElement();
        told.addClass("folkways_card");
        told.layout(layout -> layout.flexDirection(FlexDirection.COLUMN).widthPercent(100).paddingAll(compact ? 2 : 4)
            .gapAll(compact ? 1 : 2)
            .flexShrink(0));
        Tokens.name(told, ID + "lines");
        for (Line line : status.lines()) {
            CardLines.of(line, Rows.INK).forEach(told::addChildren);
        }
        if (status.lines().isEmpty()) {
            told.addChildren(Rows.note(Component.translatable(KEY + "value.none")));
        }
        grow(Math.max(1, status.lines().size()) * 14 + 8 + 5);
        return told;
    }

    /** A list the facility supplies: a compact row each, which shows its place when pressed, with its acts. */
    private UIElement rows(Card.Element.Rows list, int index) {
        String source = list.source();
        List<Card.Row> rows = status.rows().getOrDefault(source, List.of());
        if (source.equals("operators")) {
            return operators();
        }
        UIElement shown = Rows.table();
        Tokens.name(shown, ID + "rows." + source);
        if (rows.isEmpty()) {
            list.whenEmpty().ifPresent(words -> {
                shown.addChildren(Rows.note(words.component()));
                grow(12 + 5);
            });
            return shown;
        }
        for (int at = 0; at < rows.size(); at++) {
            shown.addChildren(row(source, index, at, rows.get(at)));
        }
        widest = Math.max(widest, ROWS_WIDTH);
        return shown;
    }

    /** Who may use the facility. A redrawn card leaves its place empty for the one that stands. */
    private UIElement operators() {
        if (residents == null) {
            residents = new FacilityResidents(status.colony(), status.facility()).untitled();
            residentsAt = residents.element();
        } else {
            residentsAt = new UIElement();
        }
        widest = Math.max(widest, RESIDENTS_WIDTH);
        grow(60);
        return residentsAt;
    }

    private UIElement row(String source, int index, int at, Card.Row row) {
        UIElement line = new UIElement();
        line.addClass("folkways_row");
        line.layout(layout -> layout.flexDirection(FlexDirection.ROW).widthPercent(100).alignItems(AlignItems.CENTER)
            .gapAll(4).paddingAll(2).minHeight(20).flexShrink(0));
        String id = ID + "rows." + source + "." + at;
        Tokens.name(line, id);
        if (!row.icon().isEmpty()) {
            line.addChildren(Rows.icon(row.icon()));
        }
        UIElement words = new UIElement();
        words.layout(layout -> layout.flexDirection(FlexDirection.COLUMN).flexGrow(1).flexShrink(1).minWidth(0)
            .gapAll(1));
        CardLines.of(row.title(), Rows.INK).forEach(words::addChildren);
        row.details().forEach(detail -> CardLines.of(detail, Rows.QUIET).forEach(words::addChildren));
        line.addChildren(words);
        for (int act = 0; act < row.acts().size(); act++) {
            line.addChildren(act(id, index, source, at, act, row.acts().get(act)));
        }
        row.at().ifPresent(where -> {
            line.style(style -> style.tooltips(CardLines.words(row.title()),
                Component.translatable(ID + "rows.ping").withStyle(ChatFormatting.GRAY)));
            line.addEventListener(UIEvents.CLICK, event -> {
                if (event.button == 0 && !(event.target instanceof Button)) {
                    host.ping(where);
                }
            });
        });
        grow(Math.max(20, 12 * (1 + row.details().size())) + 4 + 1);
        return line;
    }

    private CommandButton act(String row, int index, String source, int at, int number, Card.Act act) {
        ItemStack icon = act instanceof Card.Act.Run run ? icon(run.icon(), ItemStack.EMPTY) : ItemStack.EMPTY;
        Component label = act.label().component();
        CommandButton press = new CommandButton(icon).press();
        if (icon.isEmpty()) {
            press.label(label);
        }
        Tokens.name(press, row + ".act." + number);
        press.style(style -> style.tooltips(label));
        press.setOnClick(event -> {
            if (event.button != 0) {
                return;
            }
            event.stopPropagation();
            if (act instanceof Card.Act.Run) {
                send(new CardOrders.Press.Act(index, source, at, number));
            } else if (act instanceof Card.Act.Open open) {
                host.open(status.colony(), open.facility());
            }
        });
        return press;
    }

    // ---------------------------------------------------------------- values

    private static boolean lit(Value value) {
        if (value instanceof Value.Text text) {
            return !text.value().isEmpty();
        } else if (value instanceof Value.Bool bool) {
            return bool.on();
        } else if (value instanceof Value.Real real) {
            return real.value() != 0;
        } else if (value instanceof Value.Vector vector) {
            return vector.values().stream().anyMatch(each -> each != 0);
        } else if (value instanceof Value.Sequence sequence) {
            return !sequence.values().isEmpty();
        } else if (value instanceof Value.Pulse ignored) {
            return false;
        } else if (value instanceof Value.Items items) {
            return !items.filters().isEmpty();
        } else if (value instanceof Value.Data data) {
            return !data.tag().isEmpty();
        } else {
            throw new IllegalStateException("Unexpected value: " + value);
        }
    }

    private static double fraction(Value value, double[] range) {
        double span = range[1] - range[0];
        double at;
        if (value instanceof Value.Bool bool) {
            at = bool.on() ? range[1] : range[0];
        } else if (value instanceof Value.Real real) {
            at = real.value();
        } else {
            at = range[0];
        }
        return span <= 0 ? 0 : Math.max(0, Math.min(1, (at - range[0]) / span));
    }

    /** A reading in words. */
    public static Component text(Value value) {
        if (value instanceof Value.Text text) {
            return Component.literal(text.value());
        } else if (value instanceof Value.Bool bool) {
            return Component.translatable(bool.on() ? KEY + "value.on" : KEY + "value.off");
        } else if (value instanceof Value.Real real) {
            return Component.literal(number(real.value()));
        } else if (value instanceof Value.Vector vector) {
            return Component.literal(vector.values().stream().map(CardView::number)
                .collect(Collectors.joining(", ", "(", ")")));
        } else if (value instanceof Value.Sequence sequence) {
            return Component.literal(sequence.values().toString());
        } else if (value instanceof Value.Pulse ignored) {
            return Component.translatable(KEY + "value.pulse");
        } else if (value instanceof Value.Items items) {
            return Component.literal(String.join(", ",
                items.filters().stream().map(ItemFilter::describe).toList()));
        } else if (value instanceof Value.Data data) {
            String snbt = data.tag().toString();
            return Component.literal(snbt.length() > 40 ? snbt.substring(0, 39) + "…" : snbt);
        } else {
            throw new IllegalStateException("Unexpected value: " + value);
        }
    }

    private static String number(double value) {
        return value == Math.rint(value) && Math.abs(value) < 1e9 ? Long.toString((long) value)
            : String.format(Locale.ROOT, "%.2f", value);
    }

    private static String figure(double value) {
        return BigDecimal.valueOf(value).stripTrailingZeros().toPlainString();
    }

    /** Item stacks from a container's data: an `Items` list, as block entities save theirs. */
    private static List<ItemStack> stacks(Value value) {
        if (!(value instanceof Value.Data data) || Minecraft.getInstance().level == null) {
            return List.of();
        }
        CompoundTag tag = data.tag();
        List<ItemStack> stacks = new ArrayList<>();
        for (Tag item : tag.getList("Items", Tag.TAG_COMPOUND)) {
            StackIdentity.read(Minecraft.getInstance().level.registryAccess(), item).filter(stack -> !stack.isEmpty())
                .ifPresent(stacks::add);
        }
        return stacks;
    }

    // ---------------------------------------------------------------- shared

    private static Component label(Optional<Card.Label> label, String fallback) {
        return label.filter(Card.Label::translated)
            .<Component>map(value -> Component.translatableWithFallback(value.text(), fallback))
            .orElseGet(() -> Component.literal(label.map(Card.Label::text).orElse(fallback)));
    }

    private static Component nameOf(Card.Element element) {
        if (element instanceof Card.Element.Choice choice) {
            return label(choice.label(), choice.param());
        } else if (element instanceof Card.Element.Number number) {
            return label(number.label(), number.param());
        } else if (element instanceof Card.Element.Flag flag) {
            return label(flag.label(), flag.param());
        } else if (element instanceof Card.Element.Hours hours) {
            return label(hours.label(), hours.param());
        } else if (element instanceof Card.Element.Items items) {
            return label(items.label(), items.param());
        } else {
            return Component.empty();
        }
    }

    /** The item the card names for an element, or the element's own default when it names none or none known. */
    private static ItemStack icon(Optional<ResourceLocation> id, ItemStack fallback) {
        return id.flatMap(BuiltInRegistries.ITEM::getOptional).filter(item -> item != Items.AIR).map(ItemStack::new)
            .orElse(fallback);
    }

    /** The control's name with its hotkey, as the title line of its tooltip. */
    private static Component named(@Nullable KeyMapping key, Component title) {
        return key == null || key.isUnbound() ? title : title.copy().append(Component.literal(" [")
            .append(key.getTranslatedKeyMessage()).append("]").withStyle(ChatFormatting.GRAY));
    }

    /** How wide a setting's name runs before it wraps: a compact card keeps its names short. */
    private int nameRoom() {
        return compact ? Name.COMPACT_NAME_ROOM : Name.NAME_ROOM;
    }

    private void grow(float by) {
        estimate += by;
    }


}
