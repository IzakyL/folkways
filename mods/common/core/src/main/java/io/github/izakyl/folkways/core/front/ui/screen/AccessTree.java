package io.github.izakyl.folkways.core.front.ui.screen;

import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.data.TextWrap;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Button;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Label;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Toggle;
import dev.vfyjxf.taffy.style.AlignContent;
import dev.vfyjxf.taffy.style.AlignItems;
import dev.vfyjxf.taffy.style.FlexDirection;
import io.github.izakyl.folkways.core.card.client.GroupList;
import io.github.izakyl.folkways.core.facility.api.GroupTree;
import io.github.izakyl.folkways.core.front.api.ui.Follow;
import io.github.izakyl.folkways.core.front.api.ui.Inks;
import io.github.izakyl.folkways.core.front.api.ui.Picker;
import io.github.izakyl.folkways.core.front.api.ui.Rows;
import io.github.izakyl.folkways.core.front.api.ui.Segments;
import io.github.izakyl.folkways.core.front.api.ui.Tick;
import io.github.izakyl.folkways.core.front.api.ui.Tokens;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvents;
import com.lowdragmc.lowdraglib2.gui.ui.rendering.GUIContext;

/**
 * One access list as a tree of groups: whole groups listed, which take in whatever is in them at the time and in the
 * groups inside them, and members listed one by one. Each line is allowed or denied: allowed is on the list, denied is
 * not on it. What a listed group takes in has no choice of its own: it stands in the block of colour that starts at the
 * group, as in the table of residents. Over it stand the box that puts the list in force and the way back to following the level above. The owner
 * carries out the presses.
 */
final class AccessTree<E extends AccessTree.Entry> {
    private static final String WORDS = "folkways.operators.";
    private static final String FOLLOW = "follow";
    private static final String OPEN = "open";
    private static final String LIMITED = "limited";
    private static final String ALLOW = "allow";
    private static final String DENY = "deny";

    /** One member that can be listed, with the group it is in. */
    interface Entry {
        UUID id();

        Component title();

        ResourceLocation icon();

        Optional<UUID> group();

        /** The folder it lies in while it is in no group, as on the page that lists its likes; none for no folder. */
        Optional<Kind> kind();

        /** What on the other side turns this entry away: {@code own}, {@code colony} or a group's path. */
        Optional<String> refusedBy();
    }

    record Kind(ResourceLocation id, Component name, ResourceLocation icon) {
    }

    /** What the presses do; {@code dress} adds to a member's line and tooltip what tells it from its likes. */
    interface Owner<E> {
        void mode(String mode);

        void list(UUID entry, boolean whole, boolean on);

        void source(UUID level);

        void dress(E member, UIElement line, List<Component> tip);
    }

    /** The list in effect at a level, whether it is the level's own and which level above it follows or would, if any. */
    record State(boolean own, boolean limited, Optional<UUID> above, String aboveName, Set<UUID> members,
                 Set<UUID> groups) {
        boolean follows() {
            return !own && above.isPresent();
        }
    }

    /** What a search keeps: members, and groups by their own names. */
    record Search<E>(boolean active, Predicate<E> members, Predicate<GroupList.Group> groups) {
    }

    private final String token;
    private final String member;
    private final String words;
    private final ResourceLocation looseIcon;
    private final Owner<E> owner;

    private final Component topmost;
    private final Follow follow;
    private final Toggle only;
    private final UIElement heading;
    private final Label limit = Rows.note(Component.empty());
    private final Label unmatched;
    private final UIElement list = Rows.table();

    private GroupList groups = GroupList.NONE;
    private State state;
    private List<E> entries = List.of();
    private Search<E> search;
    private GroupTones tones = new GroupTones(GroupList.NONE);
    private final Map<UUID, Stand> stands = new HashMap<>();

    /**
     * {@code token} begins the ids of the list's elements and {@code member} that of each member's button;
     * {@code words} begins the keys of what is said of these members, and {@code topmost} names the level above all.
     */
    AccessTree(String token, String member, String words, Component topmost, String unmatched,
            ResourceLocation looseIcon, Owner<E> owner) {
        this.token = token;
        this.member = member;
        this.words = words;
        this.looseIcon = looseIcon;
        this.owner = owner;
        this.topmost = topmost;
        heading = Rows.heading(Component.translatable(words + "title"));
        only = Tick.named(token + "mode.limited", Component.translatable(words + "mode.limited"),
            on -> pick(on ? LIMITED : OPEN));
        only.style(style -> style.tooltips(Component.translatable(words + "mode.limited.tip")));
        follow = new Follow(token, following -> pick(following ? FOLLOW : state.limited() ? LIMITED : OPEN),
            () -> state.above().ifPresent(owner::source), only, Rows.spacer());
        this.unmatched = Rows.note(Component.translatable(unmatched));
        this.unmatched.setDisplay(false);
        Tokens.name(limit, token + "limit");
        Tokens.name(list, token + "list");
    }

    private void pick(String mode) {
        // Marked again by what the server answers; a refused or cancelled change leaves the old one standing.
        mark();
        owner.mode(mode);
    }

    private void mark() {
        only.setOn(state.limited(), false);
        Follow.still(only, state.follows());
    }

    /** Whose list it is, the box with the level it follows, and what the list lets in. */
    UIElement summary() {
        return Rows.page().addChildren(heading, Rows.note(Component.translatable(WORDS + "both")), follow, limit);
    }

    /** Leaves out the heading, where what the list is shown in has it already. */
    void untitled() {
        heading.setDisplay(false);
    }

    Label unmatched() {
        return unmatched;
    }

    UIElement list() {
        return list;
    }

    /** The limit in words, from how many groups and single members are listed. */
    private static Component limit(String words, int groups, int single) {
        return groups == 0 && single == 0 ? Component.translatable(words + "nobody").withStyle(ink -> ink.withColor(Inks.BAD & 0xFFFFFF))
            : groups == 0 ? Component.translatable(words + "limited.single", single)
            : single == 0 ? Component.translatable(words + "limited.groups", groups)
            : Component.translatable(words + "limited", groups, single);
    }

    void show(State state, List<E> entries, GroupList groups, Search<E> search) {
        this.state = state;
        this.entries = entries;
        this.groups = groups;
        this.search = search;
        tones = new GroupTones(groups);
        stands.clear();
        mark();
        state.above().ifPresentOrElse(above -> follow.show(state.follows(), above.equals(GroupTree.COLONY) ? topmost
            : Component.literal(state.aboveName())), follow::hide);
        // Out of force, the list is only what would hold. One that is followed and in force stands as plain as any.
        Follow.dim(list, !state.limited());
        limit.setText(state.limited() ? limit(words, state.groups().size(), state.members().size())
            : Component.translatable(words + "open"));
        List<UIElement> rows = new ArrayList<>();
        for (GroupList.Group group : groups.under(Optional.empty())) {
            group(group, 0).ifPresent(rows::add);
        }
        List<E> loose = entries.stream().filter(entry -> entry.group().flatMap(groups::find).isEmpty())
            .filter(search.members()).toList();
        if (!loose.isEmpty()) {
            UIElement children = Rows.table();
            loose(loose, children);
            Button head = LessonsPage.branch(token + "loose", Component.translatable("folkways.groups.none"),
                Optional.of(looseIcon), 0, true, search.active(), children);
            head.addChildren(FacilitiesPage.count(Component.literal(String.valueOf(loose.size()))));
            rows.add(Rows.table().addChildren(head, children));
        }
        list.clearAllChildren();
        rows.forEach(list::addChildren);
        unmatched.setDisplay(rows.isEmpty() && search.active());
    }

    // What is in no group, a folder for each kind with more than one.
    private void loose(List<E> loose, UIElement into) {
        Map<Optional<ResourceLocation>, List<E>> kinds = new LinkedHashMap<>();
        loose.forEach(entry -> kinds.computeIfAbsent(entry.kind().map(Kind::id), ignored -> new ArrayList<>()).add(entry));
        kinds.values().stream().sorted(Comparator.comparing(alike -> alike.get(0).kind()
            .map(kind -> kind.name().getString()).orElse(""))).forEach(alike -> {
                Optional<Kind> kind = alike.get(0).kind();
                if (kind.isEmpty() || alike.size() == 1) {
                    alike.forEach(entry -> into.addChildren(row(entry, 1)));
                    return;
                }
                UIElement children = Rows.table();
                alike.forEach(entry -> children.addChildren(row(entry, 2)));
                Button head = LessonsPage.branch(token + "kind." + Tokens.of(kind.get().id()), kind.get().name(),
                    Optional.of(kind.get().icon()), 1, true, search.active(), children);
                head.addChildren(FacilitiesPage.count(Component.literal(String.valueOf(alike.size()))));
                into.addChildren(Rows.table().addChildren(head, children));
            });
    }

    // The nearest listed group that takes in this one.
    private Optional<UUID> carrier(Optional<UUID> group) {
        for (Optional<GroupList.Group> at = group.flatMap(groups::find); at.isPresent();
                at = at.get().parent().flatMap(groups::find)) {
            if (state.groups().contains(at.get().id())) {
                return at.map(GroupList.Group::id);
            }
        }
        return Optional.empty();
    }

    // A group over the groups and members in it.
    private Optional<UIElement> group(GroupList.Group group, int depth) {
        UIElement children = Rows.table();
        for (GroupList.Group inner : groups.under(Optional.of(group.id()))) {
            group(inner, depth + 1).ifPresent(children::addChildren);
        }
        entries.stream().filter(entry -> entry.group().equals(Optional.of(group.id()))).filter(search.members())
            .forEach(entry -> children.addChildren(row(entry, depth + 1)));
        if (search.active() && !search.groups().test(group) && children.getChildren().isEmpty()) {
            return Optional.empty();
        }
        Button head = LessonsPage.branch(token + "group." + group.id(), Component.literal(group.name()),
            Optional.of(group.shownIcon()), depth, true, search.active(), children);
        long count = entries.stream()
            .filter(entry -> entry.group().filter(in -> groups.within(in, group.id())).isPresent()).count();
        head.addChildren(FacilitiesPage.count(Component.literal(String.valueOf(count))));
        UIElement line = Rows.strip().addChildren(head, choice(token + "bind." + group.id(), group.id(), true,
            state.groups().contains(group.id()), carrier(group.parent())));
        line.layout(layout -> layout.gapAll(2));
        return Optional.of(Rows.table().addChildren(line, children));
    }

    private UIElement row(E entry, int depth) {
        Label name = Rows.name(entry.title());
        // Cut at its room: what follows it on the line must stay clear.
        name.textStyle(style -> style.textWrap(TextWrap.HIDE));
        List<Component> tip = new ArrayList<>(List.of(entry.title()));
        UIElement strip = Rows.strip().addChildren(Rows.icon(SettingsPage.iconOf(entry.icon())));
        // The names of a tree line up under their group's, past the arrow it folds by.
        strip.layout(layout -> layout.minHeight(Rows.ROW_HEIGHT - 2).gapAll(Rows.GAP)
            .paddingLeft(2 + depth * LessonsPage.INDENT));
        if (entry.refusedBy().isEmpty()) {
            strip.addChildren(name);
        }
        owner.dress(entry, strip, tip);
        entry.refusedBy().ifPresent(level -> {
            Component why = level.equals("own") || level.equals("colony")
                ? Component.translatable(words + "refused." + level)
                : Component.translatable(words + "refused.group", level);
            tip.add(why);
            Label mark = Rows.value(Component.translatable(words + "refused"));
            mark.textStyle(style -> style.textColor(Inks.BAD));
            mark.style(style -> style.tooltips(why));
            Tokens.name(mark, token + "refused." + entry.id());
            // On a line of its own, or it would leave too little of the name to tell two stations apart.
            UIElement both = new UIElement().addChildren(name, mark);
            both.layout(layout -> layout.flexDirection(FlexDirection.COLUMN).flexGrow(1).flexShrink(1).width(0).minWidth(0));
            name.layout(layout -> layout.flexGrow(0).widthPercent(100));
            strip.addChildren(both);
        });
        name.style(style -> style.tooltips(tip.toArray(Component[]::new)));
        return strip.addChildren(choice(member + entry.id(), entry.id(), false, state.members().contains(entry.id()),
            carrier(entry.group())));
    }

    // The list can be filled before it is put in force; until then nothing is denied.
    private UIElement choice(String id, UUID entry, boolean whole, boolean listed, Optional<UUID> carrier) {
        if (carrier.isPresent()) {
            return through(id, carrier.get());
        }
        String standing = listed ? ALLOW : state.limited() ? DENY : null;
        Segments choice = new Segments(id, List.of(option(ALLOW), option(DENY)), standing, picked -> { });
        choice.layout(layout -> layout.flexShrink(0));
        choice.onPick(picked -> {
            // Marked again by what the server answers; a refused or cancelled change leaves the old one standing.
            choice.mark(standing);
            owner.list(entry, whole, picked.equals(ALLOW));
        });
        List<Component> tips = new ArrayList<>();
        if (whole) {
            tips.add(Component.translatable(words + "group.tip"));
        }
        if (!state.limited()) {
            tips.add(Component.translatable(words + "start.tip"));
        }
        choice.tip(ALLOW, tips);
        choice.tip(DENY, tips);
        choice.enable(DENY, listed || state.limited());
        if (state.follows()) {
            // A list that is another level's is changed there, or here once it is set apart.
            choice.addClass("folkways_shown");
            Follow.still(choice, true, Component.translatable(WORDS + "follows.tip"));
        }
        Stand stand = new Stand(whole && listed ? tones.of(entry) : 0);
        stand.addChildren(choice);
        // The line's own name is on what stands in it, whether that is a choice or only a stretch of a block.
        Tokens.name(choice, id + ".choice");
        Tokens.name(stand, id);
        stands.put(entry, stand);
        return stand;
    }

    // Allowed through a group: nothing to press here, only the group's block running on, which tells where it starts.
    private Stand through(String id, UUID carrier) {
        Stand stand = new Stand(tones.of(carrier));
        stand.addClass("folkways_through");
        stand.style(style -> style.tooltips(Component.translatable(words + "through.tip", groups.path(carrier))));
        stand.addEventListener(UIEvents.MOUSE_ENTER, event -> source(carrier, true), true);
        stand.addEventListener(UIEvents.MOUSE_LEAVE, event -> source(carrier, false), true);
        Tokens.name(stand, id);
        return stand;
    }

    private void source(UUID group, boolean pointed) {
        Optional.ofNullable(stands.get(group)).ifPresent(stand -> stand.source = pointed);
    }

    /** Where a line's choice stands, all of one width, over its stretch of a group's block if it is in one. */
    private static final class Stand extends UIElement {
        // Each button is laid out a little wider than its words and padding; this leaves the block an edge past them.
        private static final int PAD = 5;
        // The lines of a list are this far apart; each stretch reaches up over it, so that a block has no seams.
        private static final int SEAM = 1;
        private static final int OUTLINE = 0xFFF2F2F2;

        private final int band;
        private boolean source;

        private Stand(int band) {
            this.band = band;
            float width = Segments.width(List.of(option(ALLOW), option(DENY))) + 2 * PAD;
            layout(layout -> layout.width(width).flexShrink(0).alignSelf(AlignItems.STRETCH)
                .flexDirection(FlexDirection.ROW).alignItems(AlignItems.CENTER)
                .justifyContent(AlignContent.CENTER));
        }

        @Override
        public void drawBackgroundTexture(GUIContext context) {
            super.drawBackgroundTexture(context);
            int left = Math.round(getPositionX());
            int top = Math.round(getPositionY());
            int right = Math.round(getPositionX() + getSizeWidth());
            int bottom = Math.round(getPositionY() + getSizeHeight());
            if (band != 0) {
                context.graphics.fill(left, hasClass("folkways_through") ? top - SEAM : top, right, bottom, band);
            }
            if (source) {
                context.graphics.renderOutline(left, top, right - left, bottom - top, OUTLINE);
            }
        }
    }

    private static Picker.Row option(String key) {
        return new Picker.Row(key, Component.translatable(WORDS + key), ItemStack.EMPTY);
    }
}
