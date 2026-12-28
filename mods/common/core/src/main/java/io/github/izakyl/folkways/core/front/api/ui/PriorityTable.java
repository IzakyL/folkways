package io.github.izakyl.folkways.core.front.api.ui;

import com.lowdragmc.lowdraglib2.gui.LDLibFonts;
import com.lowdragmc.lowdraglib2.gui.texture.ColorRectTexture;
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
import dev.vfyjxf.taffy.style.TaffyPosition;
import io.github.izakyl.folkways.core.base.PlatformIds;
import io.github.izakyl.folkways.core.card.api.notice.Notice;
import io.github.izakyl.folkways.core.card.api.notice.Sentence;
import io.github.izakyl.folkways.core.front.engine.operation.WorkLevel;
import io.github.izakyl.folkways.core.resident.api.WorkRule;
import io.github.izakyl.folkways.core.vocation.api.Keenness;
import io.github.izakyl.folkways.core.vocation.api.Vocation;
import io.github.izakyl.folkways.core.vocation.api.VocationGroup;
import io.github.izakyl.folkways.core.vocation.api.Vocations;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.IntFunction;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentUtils;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

/**
 * The columns of a priority table. Each vocation group stands as one column that sets all of its vocations
 * at once, and one group at a time opens into a column per vocation. Vocations that name no group keep their
 * own columns after the groups. Columns are headed by their names, like any other of the table, each as wide as its
 * name asks for. Groups only arrange and bulk-edit: every value still belongs to one vocation.
 */
public final class PriorityTable {

    /** A group cell's standing when its vocations do not all stand alike. */
    public static final int MIXED = Integer.MIN_VALUE;
    /** How high the names of open groups stand above the headings. */
    public static final int GROUP_HEIGHT = 14;
    /** The space between one group's columns and the next, in every row of a priority table. */
    public static final int GROUP_GAP = 4;
    private static final int GROUP_INSET = 1;
    private static final int HEADER_COLOR = Inks.HEADING;
    private static final int WIDEST = 72;
    // Around a name.
    private static final int MARGIN = 4;

    /** A run of neighbouring columns in one group; vocations that name no group share one run without a column. */
    public record Run(VocationGroup group, int start, List<Vocation> members) {

        public Run {
            members = List.copyOf(members);
        }

        public boolean grouped() {
            return !group.equals(VocationGroup.OTHER);
        }

        public Component name() {
            return Component.translatable(group.translationKey());
        }
    }

    private final String prefix;
    private final boolean client;
    private final List<Run> runs = runs();
    private final List<List<UIElement>> folded = new ArrayList<>();
    private final List<List<UIElement>> unfolded = new ArrayList<>();
    private final List<UIElement> spans = new ArrayList<>();
    private final Map<Integer, UIElement> heads = new HashMap<>();
    // How wide each vocation's column is, and each group's while it is folded.
    private final int[] widths = new int[Vocations.all().size()];
    private final int[] foldedWidths;
    private UIElement band;
    private final Map<UIElement, int[]> shown = new IdentityHashMap<>();
    private int open = -1;
    private Runnable resized = () -> { };

    /** {@code prefix} names the table's toggles, as {@code prefix.open.<group>}. */
    public PriorityTable(String prefix, boolean client) {
        this.prefix = prefix;
        this.client = client;
        for (int index = 0; index < runs.size(); index++) {
            folded.add(new ArrayList<>());
            unfolded.add(new ArrayList<>());
        }
        foldedWidths = new int[runs.size()];
        measure();
    }

    // Only the client has the words, and only it needs the widths.
    private void measure() {
        Arrays.fill(widths, PriorityCells.WIDTH);
        Arrays.fill(foldedWidths, PriorityCells.WIDTH);
        if (!client) {
            return;
        }
        for (int index = 0; index < runs.size(); index++) {
            Run run = runs.get(index);
            int sum = 0;
            for (int slot = 0; slot < run.members().size(); slot++) {
                int width = fit(PriorityCells.vocationName(run.members().get(slot).id()));
                widths[run.start() + slot] = width;
                sum += width;
            }
            if (run.grouped()) {
                foldedWidths[index] = fit(run.name());
                // Open, the group's own name stands over its columns.
                widths[run.start() + run.members().size() - 1] += Math.max(0, foldedWidths[index] - sum);
            }
        }
    }

    private static int fit(Component name) {
        return Mth.clamp(LDLibFonts.font().width(name) + MARGIN, PriorityCells.WIDTH, WIDEST);
    }

    public List<Run> columns() {
        return runs;
    }

    /** Runs whenever a group opens or closes, so the page can follow the table's new width. */
    public void onResize(Runnable resized) {
        this.resized = resized;
    }

    /** The group open into its vocations, if any. */
    public Optional<VocationGroup> open() {
        return open < 0 ? Optional.empty() : Optional.of(runs.get(open).group());
    }

    /** Opens a group into its vocations, closing whichever was open; opening the open group closes it. */
    public void toggle(int run) {
        open = open == run || run < 0 || !runs.get(run).grouped() ? -1 : run;
        for (int index = 0; index < runs.size(); index++) {
            boolean opened = index == open;
            folded.get(index).forEach(element -> element.setDisplay(!opened));
            unfolded.get(index).forEach(element -> element.setDisplay(opened));
        }
        arrange();
        resized.run();
    }

    /** The width of every column on show together, with the gaps between groups. */
    public int width() {
        int width = GROUP_GAP * Math.max(0, runs.size() - 1);
        for (int index = 0; index < runs.size(); index++) {
            width += width(index);
        }
        return width;
    }

    /** How much higher the headings are than one line, for the name of the open group. */
    public int bandHeight() {
        return open < 0 ? 0 : GROUP_HEIGHT;
    }

    private int width(int run) {
        Run at = runs.get(run);
        return at.grouped() && run != open ? foldedWidths[run]
            : Arrays.stream(widths, at.start(), at.start() + at.members().size()).sum();
    }

    // An open group is named over its columns, a folded one at the head of its own.
    private void arrange() {
        band.setDisplay(open >= 0);
        for (int index = 0; index < runs.size(); index++) {
            int width = width(index);
            spans.get(index).layout(layout -> layout.width(width));
            if (runs.get(index).grouped()) {
                String id = Tokens.of(runs.get(index).group().id());
                boolean opened = index == open;
                spans.get(index).getChildren().forEach(part -> part.setDisplay(opened));
                Tokens.name(spans.get(index), prefix + (opened ? ".open." : ".unopened.") + id);
                Tokens.name(heads.get(index), prefix + (opened ? ".opened." : ".open.") + id);
            }
        }
    }

    private Sentence title(int run) {
        return Sentence.of(Sentence.word(new Notice(runs.get(run).group().translationKey(), List.of())),
            Sentence.glyph(PlatformIds.of("folkways_core", "glyph/unfolded")));
    }

    // A line under a name says it heads a group: over the group's columns while open, else under its own.
    private static UIElement rule() {
        return new UIElement().layout(layout -> layout.height(1).flexShrink(0))
            .style(style -> style.background(new ColorRectTexture(HEADER_COLOR)));
    }

    /** The band above the headings, with the open group's name over its columns, underlined so they read as one. */
    public UIElement band() {
        band = new UIElement().layout(layout -> layout.flexDirection(FlexDirection.ROW)
            .alignItems(AlignItems.FLEX_END).height(GROUP_HEIGHT).flexShrink(0).gapAll(0));
        band.addClass("folkways_vocation_groups");
        for (int index = 0; index < runs.size(); index++) {
            if (index > 0) {
                band.addChildren(gap());
            }
            band.addChildren(span(index));
        }
        return band;
    }

    private UIElement span(int index) {
        UIElement span = new UIElement().layout(layout -> layout.flexDirection(FlexDirection.COLUMN)
            .alignItems(AlignItems.CENTER).height(GROUP_HEIGHT).flexShrink(0));
        spans.add(span);
        if (!runs.get(index).grouped()) {
            return span;
        }
        UIElement label = SignLine.of();
        if (client) {
            SignLine.show(label, title(index));
        }
        label.layout(layout -> layout.height(GROUP_HEIGHT - 1).flexShrink(0));
        span.addChildren(label, rule().layout(layout -> layout.widthPercent(100).marginHorizontal(GROUP_INSET)));
        toggles(span, index);
        return span;
    }

    // Opening and closing is the viewer's own arrangement, so it stays on the client.
    private void toggles(UIElement element, int index) {
        element.addClass("folkways_link");
        element.addEventListener(UIEvents.MOUSE_DOWN, event -> {
            toggle(index);
            event.stopPropagation();
        });
        element.addEventListener(UIEvents.HOVER_TOOLTIPS, event -> event.hoverTooltips = HoverTooltips.empty()
            .append(runs.get(index).name())
            .append(Component.translatable("folkways.vocation_group.count", runs.get(index).members().size()))
            .append(members(runs.get(index)))
            .tooltipComponent(new Cues(List.of(Cue.of(index == open ? "folkways.keys.fold" : "folkways.keys.unfold",
                Cue.Key.CLICK)), true)));
    }

    private static Component members(Run run) {
        List<Component> names = run.members().stream().map(vocation -> PriorityCells.vocationName(vocation.id())).toList();
        return names.isEmpty() ? Component.empty()
            : Component.translatable("folkways.vocation_group.holds",
                ComponentUtils.formatList(names, Component.translatable("folkways.vocation_group.separator")))
                .withStyle(style -> style.withColor(Rows.QUIET));
    }

    /** The headings: each vocation's name, or a folded group's, which opens it. */
    public UIElement header() {
        UIElement header = row(trade -> PriorityCells.header(Vocations.ids().get(trade)), index -> {
            Label name = PriorityCells.heading(runs.get(index).name());
            name.layout(layout -> layout.widthPercent(100));
            UIElement head = new UIElement().addChildren(name, rule().layout(layout -> layout
                .positionType(TaffyPosition.ABSOLUTE).left(GROUP_INSET).right(GROUP_INSET).bottom(3)));
            head.layout(layout -> layout.height(Rows.ROW_HEIGHT).flexShrink(0));
            toggles(head, index);
            heads.put(index, head);
            return head;
        }, 0);
        arrange();
        return header;
    }

    /**
     * One line of the table: a cell per vocation from {@code trade}, given its column, and a cell per group from
     * {@code group}, given its run. Only the cells of the arrangement on show are displayed.
     */
    public UIElement row(IntFunction<UIElement> trade, IntFunction<UIElement> group) {
        return row(trade, group, PriorityCells.INSET);
    }

    private UIElement row(IntFunction<UIElement> trade, IntFunction<UIElement> group, int inset) {
        UIElement cells = PriorityCells.row();
        for (int index = 0; index < runs.size(); index++) {
            if (index > 0) {
                cells.addChildren(gap());
            }
            Run run = runs.get(index);
            if (run.grouped()) {
                UIElement summary = group.apply(index);
                int width = foldedWidths[index] - inset * 2;
                summary.layout(layout -> layout.width(width));
                summary.setDisplay(index != open);
                folded.get(index).add(summary);
                cells.addChildren(summary);
            }
            for (int slot = 0; slot < run.members().size(); slot++) {
                UIElement cell = trade.apply(run.start() + slot);
                int width = widths[run.start() + slot] - inset * 2;
                cell.layout(layout -> layout.width(width));
                if (run.grouped()) {
                    cell.setDisplay(index == open);
                    unfolded.get(index).add(cell);
                }
                cells.addChildren(cell);
            }
        }
        return cells;
    }

    /**
     * A cell setting every vocation of a group at once; its tooltip lists how each of them stands, and where
     * {@code source} says that is set, asked by the vocation's column.
     */
    public LevelCell groupCell(int index, IntFunction<Component> source) {
        Run run = runs.get(index);
        LevelCell cell = new LevelCell();
        cell.layout(layout -> layout.marginHorizontal(PriorityCells.INSET));
        cell.addEventListener(UIEvents.HOVER_TOOLTIPS, event -> {
            HoverTooltips tips = HoverTooltips.empty().append(run.name());
            int[] standings = shown.getOrDefault(cell, new int[0]);
            for (int slot = 0; slot < run.members().size() && slot < standings.length; slot++) {
                if (standings[slot] != 0) {
                    tips = tips.append(Component.translatable("folkways.vocation_group.member",
                        PriorityCells.vocationName(run.members().get(slot).id()), PriorityCells.word(standings[slot]))
                        .append(" · ").append(source.apply(run.start() + slot)));
                }
            }
            if (cell.getText().getString().equals(PriorityCells.MIXED_WORDS) || summary(standings) == MIXED) {
                tips = tips.append(Component.translatable("folkways.vocation_group.mixed").withStyle(style -> style.withColor(Rows.QUIET)));
            }
            event.hoverTooltips = tips.tooltipComponent(new Cues(List.of(
                Cue.of("folkways.keys.allow_all", Cue.Key.CLICK), Cue.of("folkways.keys.rank_all", Cue.Key.WHEEL),
                Cue.of("folkways.keys.follow", Cue.Key.USE)), true));
        });
        cell.addEventListener(UIEvents.MOUSE_WHEEL, UIEvent::stopPropagation);
        return cell;
    }

    /**
     * Shows a group cell for its vocations' standings, in the run's order; {@code several} when they are not all set at
     * one level, which one number could not tell.
     */
    public void show(UIElement cell, int[] standings, PriorityCells.Origin origin, boolean several) {
        shown.put(cell, standings.clone());
        if (cell instanceof Label label) {
            PriorityCells.show(label, several ? MIXED : summary(standings), origin);
        }
    }

    /** The standings of a run's vocations, picked from a whole line's standings in column order. */
    public static int[] of(Run run, int[] line) {
        int[] picked = new int[run.members().size()];
        for (int slot = 0; slot < picked.length; slot++) {
            int column = run.start() + slot;
            picked[slot] = column < line.length ? line[column] : 0;
        }
        return picked;
    }

    private UIElement gap() {
        return new UIElement().layout(layout -> layout.width(GROUP_GAP).height(1).flexShrink(0));
    }

    /** Groups in column order; each holds one contiguous run of the vocation columns. */
    public static List<Run> runs() {
        List<Run> runs = new ArrayList<>();
        List<Vocation> all = Vocations.all();
        int start = 0;
        for (int index = 1; index <= all.size(); index++) {
            if (index == all.size() || !all.get(index).group().equals(all.get(start).group())) {
                runs.add(new Run(all.get(start).group(), start, all.subList(start, index)));
                start = index;
            }
        }
        return runs;
    }

    /**
     * How a group stands: as its vocations do when they all stand alike, else {@link #MIXED}. Vocations not taken
     * up (standing 0) do not count; a group none of whose vocations are taken up stands at 0.
     */
    public static int summary(int[] standings) {
        int seen = 0;
        for (int standing : standings) {
            if (standing == 0) {
                continue;
            }
            if (seen != 0 && seen != standing) {
                return MIXED;
            }
            seen = standing;
        }
        return seen;
    }

    /** A click on a group allows every vocation unless all are already allowed; then it forbids them all. */
    public static boolean allowAll(List<Boolean> allowed) {
        return !allowed.stream().allMatch(Boolean::booleanValue);
    }

    /**
     * The one priority a wheel notch gives every vocation in a group: one step from the priority most of them
     * share (the keener on a tie), so mixed priorities line up at once.
     */
    public static int rankAll(List<Integer> priorities, int notches) {
        int[] counts = new int[Keenness.values().length + 1];
        int common = Keenness.DEFAULT.number();
        for (int priority : priorities) {
            counts[Mth.clamp(priority, Keenness.FIRST.number(), Keenness.FOURTH.number())]++;
        }
        for (int priority = Keenness.FOURTH.number(); priority >= Keenness.FIRST.number(); priority--) {
            if (counts[priority] > 0 && counts[priority] >= counts[common]) {
                common = priority;
            }
        }
        return Mth.clamp(common + Integer.signum(notches), Keenness.FIRST.number(), Keenness.FOURTH.number());
    }

    /** The rules that allow or forbid, as {@link #allowAll} decides, every vocation of the group the level takes up. */
    public static Map<Vocation, WorkRule> toggled(WorkLevel level, List<Vocation> members) {
        List<Vocation> known = members.stream().filter(level::takes).toList();
        boolean allow = allowAll(known.stream().map(level::allowed).toList());
        return rules(known, vocation -> level.own(vocation).allow(allow));
    }

    /** The rules that have every vocation of the group follow the level above again. */
    public static Map<Vocation, WorkRule> followed(WorkLevel level, List<Vocation> members) {
        return rules(members.stream().filter(level::takes).toList(), vocation -> WorkRule.FOLLOW);
    }

    private static Map<Vocation, WorkRule> rules(List<Vocation> members, Function<Vocation, WorkRule> rule) {
        Map<Vocation, WorkRule> rules = new LinkedHashMap<>();
        members.forEach(vocation -> rules.put(vocation, rule.apply(vocation)));
        return rules;
    }

    /** The rules that give every vocation of the group the level takes up the priority {@link #rankAll} decides. */
    public static Map<Vocation, WorkRule> ranked(WorkLevel level, List<Vocation> members, int notches) {
        List<Vocation> known = members.stream().filter(level::takes).toList();
        if (known.isEmpty()) {
            return Map.of();
        }
        int wanted = rankAll(known.stream().map(vocation -> level.priority(vocation).number()).toList(), notches);
        return Keenness.ofNumber(wanted).map(keenness -> rules(known, vocation -> level.own(vocation).rank(keenness)))
            .orElseGet(Map::of);
    }
}
