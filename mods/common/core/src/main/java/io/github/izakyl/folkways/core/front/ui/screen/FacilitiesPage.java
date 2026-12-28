package io.github.izakyl.folkways.core.front.ui.screen;

import com.lowdragmc.lowdraglib2.gui.texture.ColorRectTexture;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Button;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Label;
import com.lowdragmc.lowdraglib2.gui.ui.elements.ScrollerView;
import com.lowdragmc.lowdraglib2.gui.ui.elements.TextField;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Toggle;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvents;
import io.github.izakyl.folkways.core.base.PlatformIds;
import io.github.izakyl.folkways.core.card.client.CardLines;
import io.github.izakyl.folkways.core.card.client.GroupList;
import io.github.izakyl.folkways.core.card.net.GroupScope;
import io.github.izakyl.folkways.core.front.api.ui.Draw;
import io.github.izakyl.folkways.core.front.api.ui.PanelClient;
import io.github.izakyl.folkways.core.front.api.ui.PanelSession;
import io.github.izakyl.folkways.core.front.api.ui.Rows;
import io.github.izakyl.folkways.core.front.api.ui.Tick;
import io.github.izakyl.folkways.core.front.api.ui.Tokens;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;

/**
 * Every facility the colony has, whoever holds it, as a tree of the groups the player made, with those in no group
 * after them in a folder for each kind. Troubled ones come first in every folder, and a filter keeps only those. A
 * line is dragged by the dots before it: facilities and whole groups go into the group they are let go over, or out of
 * any over the ungrouped ({@link GroupDrag}). A press on a row opens the facility's card beside the book, its map
 * shows the place from above.
 */
final class FacilitiesPage implements Draw {
    private static final String TOKEN = "folkways.book.facilities.";
    private static final ResourceLocation LOOSE = PlatformIds.vanilla("chest");

    private BookFacilities.Listing listing = BookFacilities.Listing.NONE;
    private boolean troubleOnly;
    private String query = "";
    // The draft the marks on the page were drawn from.
    private long drafted;

    private GroupDrag drag;
    private ScrollerView scroller;
    private UIElement table;
    private Label groupless;
    private Label empty;
    private Label unmatched;
    private Label more;

    @Override
    public void connect(PanelSession session) {
        BookFacilities.Reader reader = new BookFacilities.Reader(true);
        session.watch(BookFacilities.SNAPSHOT, () -> reader.tag(session.player()));
    }

    // Made while drawing: a server connects the page without the toolkit its controls are made of.
    private GroupDrag dragging() {
        return new GroupDrag(TOKEN, GroupScope.FACILITY, "folkways.groups.", new GroupDrag.Page() {
            @Override
            public UUID colony() {
                return listing.colony();
            }

            @Override
            public GroupList groups() {
                return listing.groups();
            }

            @Override
            public Map<UUID, Optional<UUID>> members() {
                Map<UUID, Optional<UUID>> members = new LinkedHashMap<>();
                listing.entries().forEach(entry -> members.put(entry.id(), entry.in()));
                return members;
            }

            @Override
            public ScrollerView scroller() {
                return scroller;
            }

            @Override
            public void show() {
                FacilitiesPage.this.show();
            }
        });
    }

    @Override
    public UIElement build(Player player) {
        drag = dragging();
        TextField search = new TextField();
        search.layout(layout -> layout.flexGrow(1).flexShrink(1).minWidth(0));
        search.textFieldStyle(style -> style.placeholder(
            Rows.placeholder(Component.translatable("folkways.picker.search"))));
        search.setTextResponder(text -> {
            query = text.trim();
            show();
        });
        Tokens.name(search, TOKEN + "search");
        Toggle trouble = Tick.named(TOKEN + "problems", Component.translatable("folkways.book.facilities.problems"),
            on -> {
                troubleOnly = on;
                show();
            });

        table = Rows.table();
        Tokens.name(table, TOKEN + "list");
        empty = note("folkways.book.facilities.empty");
        Tokens.name(empty, TOKEN + "empty");
        unmatched = note("folkways.book.facilities.unmatched");
        groupless = note("folkways.groups.empty");
        more = note("folkways.book.facilities.more");
        scroller = Rows.fills(Rows.box());
        scroller.addScrollViewChild(Rows.page().addChildren(empty, unmatched, groupless, table, more));
        UIElement finding = Rows.strip().addChildren(search, trouble);
        finding.layout(layout -> layout.flexShrink(0));
        UIElement grouping = Rows.strip().addChildren(Rows.spacer(), drag.chosen(), drag.unpick(), drag.make());
        grouping.layout(layout -> layout.flexShrink(0));
        UIElement page = Rows.page().addChildren(finding, grouping, drag.refused(), scroller);
        page.layout(layout -> layout.flexGrow(1).flexShrink(1).minHeight(0));
        page.addEventListener(UIEvents.TICK, event -> {
            drag.tick();
            if (draft().map(BookDraft::version).orElse(0L) != drafted) {
                show();
            }
        });
        PanelClient.watch(BookFacilities.SNAPSHOT, tag -> {
            listing = BookFacilities.parse(player.level().registryAccess(), tag);
            show();
        });
        return page;
    }

    @Override
    public boolean titled() {
        return false;
    }

    private static Label note(String words) {
        Label note = Rows.note(Component.translatable(words));
        note.setDisplay(false);
        return note;
    }

    // ---------------------------------------------------------------- the tree

    private Optional<BookDraft> draft() {
        return BookDraft.of(scroller);
    }

    private boolean changed(UUID scope, String... keys) {
        return draft().filter(draft -> draft.changed(scope, keys)).isPresent();
    }

    private void show() {
        if (!drag.begin()) {
            return;
        }
        drafted = draft().map(BookDraft::version).orElse(0L);
        GroupList groups = listing.groups();
        Predicate<FacilityQuery.Entry> asked = FacilityQuery.parse(query);
        List<BookFacilities.Entry> wanted = listing.entries().stream()
            .filter(entry -> (!troubleOnly || entry.trouble()) && asked.test(new FacilityQuery.Entry(
                entry.title().getString(), entry.kindName().getString(), FacilityQuery.around(groups, entry.in()),
                entry.line().map(CardLines::words).map(Component::getString).orElse(""), entry.trouble()))).toList();
        table.clearAllChildren();
        for (GroupList.Group group : groups.under(Optional.empty())) {
            group(group, 0, wanted, asked).ifPresent(table::addChildren);
        }
        loose(wanted.stream().filter(entry -> entry.in().flatMap(groups::find).isEmpty()).toList());
        groupless.setDisplay(groups.groups().isEmpty() && !listing.entries().isEmpty() && !filtered());
        empty.setDisplay(listing.entries().isEmpty());
        unmatched.setDisplay(!listing.entries().isEmpty() && table.getChildren().isEmpty());
        more.setDisplay(listing.more() > 0);
        more.setText(Component.translatable("folkways.book.facilities.more", listing.more()));
    }

    private boolean filtered() {
        return troubleOnly || !query.isEmpty();
    }

    // A group over the groups in it and then its own facilities. A filter leaves out those with nothing to show.
    private Optional<UIElement> group(GroupList.Group group, int depth, List<BookFacilities.Entry> wanted,
            Predicate<FacilityQuery.Entry> asked) {
        GroupList groups = listing.groups();
        List<BookFacilities.Entry> inside = wanted.stream()
            .filter(entry -> entry.in().filter(in -> groups.within(in, group.id())).isPresent()).toList();
        boolean named = !troubleOnly && asked.test(new FacilityQuery.Entry("", "",
            FacilityQuery.around(groups, Optional.of(group.id())), ""));
        UIElement block = Rows.table();
        GroupDrag.Zone zone = GroupDrag.Zone.of(block, Optional.of(group.id()));
        drag.zone(zone);
        UIElement children = Rows.table();
        for (GroupList.Group inner : groups.under(Optional.of(group.id()))) {
            group(inner, depth + 1, wanted, asked).ifPresent(children::addChildren);
        }
        if (inside.isEmpty() && children.getChildren().isEmpty() && filtered() && !named) {
            drag.forget(zone);
            return Optional.empty();
        }
        inside.stream().filter(entry -> entry.in().equals(Optional.of(group.id())))
            .forEach(entry -> children.addChildren(row(entry, depth + 1)));
        String token = TOKEN + "groups.group." + group.id();
        boolean open = filtered() || LessonsPage.opened(token, true);
        children.setDisplay(open);
        List<UIElement> said = new ArrayList<>();
        if (group.shut()) {
            said.add(BookFacilities.shut(TOKEN + "groups.shut." + group.id(), true));
        }
        if (changed(group.id(), "name", "access")) {
            said.add(BookDraft.mark());
        }
        UIElement head = drag.head(group, token, open, filtered(), children::setDisplay, tally(inside), said,
            Component.literal(groups.path(group.id())),
            Component.translatable("folkways.book.facilities.count", inside.size()));
        return Optional.of(block.addChildren(line(depth, drag.grip(group), head, drag.gear(group)), children));
    }

    // What is in no group, a folder for each kind with more than one. With no groups at all it is the whole page;
    // otherwise it stays even when empty, for things to be dragged out to.
    private void loose(List<BookFacilities.Entry> entries) {
        boolean grouped = !listing.groups().groups().isEmpty();
        if (entries.isEmpty() && (!grouped || filtered())) {
            return;
        }
        Map<ResourceLocation, List<BookFacilities.Entry>> kinds = new LinkedHashMap<>();
        entries.forEach(entry -> kinds.computeIfAbsent(entry.kind(), ignored -> new ArrayList<>()).add(entry));
        UIElement children = grouped ? Rows.table() : table;
        int depth = grouped ? 1 : 0;
        kinds.values().stream()
            .sorted(Comparator.comparing((List<BookFacilities.Entry> kind) -> !kind.get(0).trouble())
                .thenComparing(kind -> kind.get(0).kindName().getString()))
            .forEach(kind -> children.addChildren(kind.size() == 1 ? row(kind.get(0), depth) : kind(kind, depth)));
        if (grouped) {
            Button head = LessonsPage.branch(TOKEN + "groups.none", Component.translatable("folkways.groups.none"),
                Optional.of(LOOSE), 0, true, filtered(), children);
            counted(head, entries);
            UIElement block = Rows.table().addChildren(line(0, GroupDrag.blank(), head), children);
            drag.zone(GroupDrag.Zone.of(block, Optional.empty()));
            table.addChildren(block);
        }
    }

    // A kind's folder, over its rows one deeper; its dots take every one it shows.
    private UIElement kind(List<BookFacilities.Entry> entries, int depth) {
        BookFacilities.Entry first = entries.get(0);
        UIElement rows = Rows.table();
        entries.forEach(entry -> rows.addChildren(row(entry, depth + 1)));
        String token = "kind." + Tokens.of(first.kind());
        Button head = LessonsPage.branch(TOKEN + token, first.kindName(), Optional.of(first.kindIcon()), 0, true,
            filtered(), rows);
        counted(head, entries);
        Set<UUID> all = entries.stream().filter(BookFacilities.Entry::grouped).map(BookFacilities.Entry::id)
            .collect(Collectors.toCollection(LinkedHashSet::new));
        UIElement grip = all.isEmpty() ? GroupDrag.blank()
            : drag.grip(token, Component.empty().append(first.kindName()).append(" ×" + all.size()),
                new GroupDrag.Load(all, Optional.empty()));
        return Rows.table().addChildren(line(depth, grip, head), rows);
    }

    private UIElement row(BookFacilities.Entry entry, int depth) {
        UIElement row = BookFacilities.row(listing.colony(), entry, changed(entry.id(), "group", "access"));
        if (!entry.grouped()) {
            return line(depth, GroupDrag.blank(), row);
        }
        UIElement line = line(depth, drag.grip(entry.id(), entry.title()), row);
        if (drag.picked(entry.id())) {
            line.style(style -> style.background(GroupDrag.PICKED));
        }
        return line;
    }

    // The dots go in with the level they move, before the line they belong to.
    private static UIElement line(int depth, UIElement grip, UIElement main, UIElement... after) {
        main.layout(layout -> layout.width(0).flexGrow(1).flexShrink(1).minWidth(0));
        UIElement line = Rows.strip().addChildren(grip, main).addChildren(after);
        line.layout(layout -> layout.gapAll(2).paddingLeft(depth * LessonsPage.INDENT));
        return line;
    }

    // How many a head holds, at its end: the troubled ones in red before the whole count.
    private static void counted(Button head, List<BookFacilities.Entry> entries) {
        head.addChildren(count(tally(entries)));
        head.style(style -> style.tooltips(Component.translatable("folkways.book.facilities.count", entries.size())));
    }

    private static Component tally(List<BookFacilities.Entry> entries) {
        long troubled = entries.stream().filter(BookFacilities.Entry::trouble).count();
        return troubled == 0 ? Component.literal(String.valueOf(entries.size()))
            : Component.empty().append(Component.literal(String.valueOf(troubled))
                .withStyle(ink -> ink.withColor(BookFacilities.TROUBLE & 0xFFFFFF))).append(" / " + entries.size());
    }

    /** How many a head holds, quiet at its end. */
    static Label count(Component words) {
        Label label = Rows.worn(words);
        label.layout(layout -> layout.flexShrink(0).marginRight(Rows.GAP));
        label.textStyle(style -> style.textColor(Rows.QUIET));
        return label;
    }
}
