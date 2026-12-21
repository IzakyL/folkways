package io.github.izakyl.folkways.core.front.ui.screen;

import com.lowdragmc.lowdraglib2.gui.sync.bindings.IDataSource;
import com.lowdragmc.lowdraglib2.gui.sync.bindings.impl.DataBindingBuilder;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.data.TextWrap;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Button;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Label;
import com.lowdragmc.lowdraglib2.gui.ui.elements.ScrollerView;
import com.lowdragmc.lowdraglib2.gui.ui.elements.TextField;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvents;
import dev.vfyjxf.taffy.style.AlignItems;
import dev.vfyjxf.taffy.style.FlexDirection;
import dev.vfyjxf.taffy.style.FlexWrap;
import io.github.izakyl.folkways.core.card.api.notice.Notice;
import io.github.izakyl.folkways.core.card.api.notice.Sentence;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.effect.perk.PerkPool;
import io.github.izakyl.folkways.core.facility.api.Operators;
import io.github.izakyl.folkways.core.front.api.ResidentLines;
import io.github.izakyl.folkways.core.front.api.ui.Bay;
import io.github.izakyl.folkways.core.front.api.ui.Children;
import io.github.izakyl.folkways.core.front.api.ui.Draw;
import io.github.izakyl.folkways.core.front.api.ui.Inlay;
import io.github.izakyl.folkways.core.front.api.ui.Nook;
import io.github.izakyl.folkways.core.front.api.ui.Pages;
import io.github.izakyl.folkways.core.front.api.ui.Pane;
import io.github.izakyl.folkways.core.front.api.ui.PriorityCells;
import io.github.izakyl.folkways.core.front.api.ui.PriorityTable;
import io.github.izakyl.folkways.core.front.api.ui.Rows;
import io.github.izakyl.folkways.core.front.api.ui.SignLine;
import io.github.izakyl.folkways.core.front.api.ui.Tokens;
import io.github.izakyl.folkways.core.front.engine.Enrollments;
import io.github.izakyl.folkways.core.front.engine.authority.ColonyAuthority;
import io.github.izakyl.folkways.core.front.engine.authority.OwnedResident;
import io.github.izakyl.folkways.core.front.engine.colony.Residents;
import io.github.izakyl.folkways.core.front.engine.operation.ResidentChanges;
import io.github.izakyl.folkways.core.front.ui.panel.Inlays;
import io.github.izakyl.folkways.core.resident.api.Body;
import io.github.izakyl.folkways.core.resident.api.Licences;
import io.github.izakyl.folkways.core.resident.internal.FolkwaysAttachments;
import io.github.izakyl.folkways.core.schedule.api.ResidentSchedules;
import io.github.izakyl.folkways.core.schedule.api.ScheduleClock;
import io.github.izakyl.folkways.core.schedule.api.ScheduleState;
import io.github.izakyl.folkways.core.vocation.api.Keenness;
import io.github.izakyl.folkways.core.vocation.api.Vocation;
import io.github.izakyl.folkways.core.vocation.api.VocationGroup;
import io.github.izakyl.folkways.core.vocation.api.Vocations;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Predicate;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;

public final class ResidentsPage implements Draw {

    private static final int ROWS = 24;
    // Every resident is sent, so the search finds those past the rows on show.
    private static final int SENT = 512;
    private static final int UUID_HEAD = 8;

    private static final int NAME_WIDTH = 78;
    private static final int DOING_WIDTH = 112;
    private static final int LEADING = NAME_WIDTH + DOING_WIDTH + Rows.GAP * 2;

    private static final String ROSTER = "roster";
    private static final String NAME = "name";
    private static final String DOING = "doing";
    private static final String UNASSIGNED = "folkways.resident.unassigned";
    private static final String PRIORITIES = "priorities";

    private static final int BARRED = 0;

    private static final String OPEN = "open";
    private static final String TRACKS = "tracks";
    private static final String TRADE = "trade";
    private static final String LEVEL = "level";
    private static final String MAX = "max";
    private static final String ID = "id";
    private static final String NAMED = "named";
    private static final String SCHEDULE = "schedule";

    private final State state = new State();
    private ListTag roster = new ListTag();
    private String query = "";
    private String shown = "";
    private Pane detail;
    private boolean detailShown;
    private UIElement tracks;
    private UIElement facilities;
    private UIElement tracksHeading;
    private UIElement sharedHeading;
    private Perks sharedPerks;
    private final Map<ResourceLocation, Track> tradeTracks = new LinkedHashMap<>();
    private final Map<VocationGroup, UIElement> groupHeadings = new LinkedHashMap<>();
    private UIElement doing;
    private final List<UIElement> detailPages = new ArrayList<>();
    private final List<Button> detailTabs = new ArrayList<>();
    private UIElement marks;
    private Label schedule;
    private TextField nameField;
    private Button renameButton;
    private final List<Inlay> inlays = new ArrayList<>();

    @Override
    public void windows(Player player, io.github.izakyl.folkways.core.front.api.ui.Windows desk) {
        detail = desk.add("resident", Component.translatable("folkways.tab.residents"), detail(player));
        if (detail instanceof Window window) { window.preferSize(Rows.CONTENT_WIDTH + 20, 440); }
        detail.onDismiss(() -> state.selected = null);
    }

    @Override
    public UIElement build(Player player) {
        ColonyShell.requestedFocus(player).filter(id -> owned(player, id).isPresent())
            .ifPresent(id -> state.selected = id);
        List<Row> rows = new ArrayList<>();
        PriorityTable columns = new PriorityTable("folkways.resident", player.level().isClientSide());
        UIElement table = new UIElement()
            .layout(layout -> layout.flexDirection(FlexDirection.COLUMN).widthAuto().minWidth(LEADING + columns.width())
                .gapAll(1))
            .addClass("folkways_list");
        columns.onResize(() -> table.layout(layout -> layout.minWidth(LEADING + columns.width())));
        table.addChildren(columns.band(LEADING), header(columns));
        for (int index = 0; index < ROWS; index++) {
            Row row = new Row(player, columns, index);
            rows.add(row);
            table.addChildren(row.element);
        }
        // The roster takes its full height and scrolls only sideways: the book page around it scrolls it up and down,
        // with the editors and sections above it.
        ScrollerView matrix = Rows.wideBox();
        matrix.layout(layout -> layout.flexShrink(0));
        matrix.addScrollViewChild(table);

        Label empty = Rows.text(Component.translatable("folkways.ui.residents.empty"));
        empty.setDisplay(false);
        Label unmatched = Rows.text(Component.translatable("folkways.ui.residents.unmatched"));
        unmatched.setDisplay(false);
        Runnable refilter = () -> {
            int matched = showRoster(rows, player.registryAccess());
            empty.setDisplay(roster.isEmpty());
            unmatched.setDisplay(!roster.isEmpty() && matched == 0);
        };

        TextField search = new TextField();
        search.layout(layout -> layout.flexGrow(1).flexShrink(1).minWidth(0));
        search.textFieldStyle(style -> style.placeholder(
            Rows.placeholder(Component.translatable("folkways.picker.search"))));
        search.style(style -> style.tooltips(
            Component.translatable("folkways.ui.residents.search"),
            Component.translatable("folkways.ui.residents.search.field"),
            Component.translatable("folkways.ui.residents.search.trade"),
            Component.translatable("folkways.ui.residents.search.logic")));
        search.setTextResponder(text -> {
            query = text;
            refilter.run();
        });
        Tokens.name(search, "folkways.resident.search");

        UIElement page = Rows.page().addChildren(Rows.strip().addChildren(search), empty, unmatched, matrix);

        page.addSyncValue(DataBindingBuilder.tagS2C(() -> rosterTag(player))
            .onSyncReceived(tag -> {
                roster = tag instanceof CompoundTag data ? data.getList(ROSTER, Tag.TAG_COMPOUND) : new ListTag();
                refilter.run();
            })
            .build()
            .getSyncValue());
        // The client filters, since only it can read names in the player's language; it tells the
        // server whom each row now shows, so a click on a row reaches the resident drawn there.
        var showing = DataBindingBuilder.stringC2S(ids -> state.shown = parseIds(ids)).build();
        showing.setRemoteDataSource(IDataSource.of(ignored -> { }, () -> shown));
        page.addSyncValue(showing.getSyncValue());
        page.addSyncValue(DataBindingBuilder.tagS2C(() -> detailTag(player))
            .onSyncReceived(tag -> showDetail(tag, player.registryAccess()))
            .build()
            .getSyncValue());
        return page;
    }

    private UIElement detail(Player player) {
        TextField nameField = new TextField();
        nameField.layout(layout -> layout.flexGrow(1).flexShrink(1).minWidth(0));
        nameField.bind(DataBindingBuilder.stringC2S(text -> state.typed = text).build());
        nameField.textFieldStyle(style -> style.placeholder(
            Rows.placeholder(Component.translatable("folkways.resident.rename.hint"))));
        this.nameField = nameField;

        Button back = new Button()
            .setText(Component.translatable("folkways.action.back"))
            .setOnServerClick(event -> state.selected = null);
        back.layout(layout -> layout.flexShrink(0));
        Tokens.name(back, "folkways.resident.back");
        Button rename = new Button()
            .setText(Component.translatable("folkways.action.rename"))
            .setOnServerClick(event -> rename(player, state));
        rename.layout(layout -> layout.flexShrink(0));
        Tokens.name(rename, "folkways.resident.rename");
        renameButton = rename;

        doing = SignLine.of();
        marks = SignLine.of();
        schedule = Rows.text(Component.empty());
        schedule.setDisplay(false);
        Tokens.name(schedule, "folkways.resident.schedule");
        tracks = Rows.page();
        facilities = Rows.page();
        Tokens.name(tracks, "folkways.resident.vocations");
        UIElement tabs = Rows.strip();
        tabs.layout(layout -> layout.gapAll(2));
        UIElement content = Rows.fills(Rows.page());
        detailTab(tabs, content, "profile", bay(player));
        detailTab(tabs, content, "skills", tracks);
        detailTab(tabs, content, "facilities", facilities);
        selectDetailTab(0);

        UIElement body = Rows.page().addChildren(
            Rows.strip().addChildren(marks, doing, Rows.spacer(), back),
            Rows.strip().addChildren(nameField, rename),
            schedule, tabs, content);
        body.layout(layout -> layout.flexGrow(1).flexShrink(1).minHeight(0));
        return body;
    }

    private void detailTab(UIElement tabs, UIElement content, String key, UIElement page) {
        int index = detailTabs.size();
        Button tab = new Button().setText(Component.translatable("folkways.resident.detail." + key));
        tab.layout(layout -> layout.flexGrow(1).flexShrink(1).minWidth(0));
        tab.setOnClick(event -> selectDetailTab(index));
        Tokens.name(tab, "folkways.resident.detail." + key);
        ScrollerView scroll = Rows.fills(Rows.box());
        scroll.addScrollViewChild(page);
        detailTabs.add(tab);
        detailPages.add(scroll);
        tabs.addChildren(tab);
        content.addChildren(scroll);
    }

    private void selectDetailTab(int selected) {
        for (int index = 0; index < detailTabs.size(); index++) {
            Button tab = detailTabs.get(index);
            detailPages.get(index).setDisplay(index == selected);
            if (index == selected) {
                tab.addClass("folkways_chosen");
            } else {
                tab.removeClass("folkways_chosen");
            }
        }
    }

    private static UIElement header(PriorityTable columns) {
        return Rows.row().addChildren(
            fixed(NAME_WIDTH).setText(Component.translatable("folkways.ui.residents.name")),
            fixed(DOING_WIDTH).setText(Component.translatable("folkways.ui.residents.doing")),
            columns.header());
    }

    private static Component vocationName(ResourceLocation trade) {
        return Component.translatable(
            "folkways.vocation." + trade.getNamespace() + "." + trade.getPath());
    }

    private UIElement bay(Player player) {
        UIElement filled = Rows.page().setId(Bay.RESIDENT.id().toString());
        for (Inlays.Entry entry : Inlays.in(Bay.RESIDENT)) {
            Inlay inlay = entry.factory().get();
            inlays.add(inlay);
            filled.addChildren(inlay.build(nook(player, entry.owner())));
        }
        return filled;
    }

    private Nook nook(Player player, ResourceLocation owner) {
        return new Nook() {
            @Override
            public int width() {
                return Rows.CONTENT_WIDTH;
            }

            @Override
            public Optional<Body> subject() {
                return selected(player, state);
            }

            @Override
            public CompoundTag kept() {
                return authority(player)
                    .map(acting -> acting.colony().kept(owner))
                    .orElseGet(CompoundTag::new);
            }

            @Override
            public void keep(CompoundTag kept) {
                authority(player).ifPresent(acting -> acting.colony().keep(owner, kept));
            }
        };
    }

    private static final class State {
        private UUID selected;
        private String typed = "";
        private final List<UUID> order = new ArrayList<>();
        // Whom each row shows, as the client last said; until it has, the rows follow the roster.
        private List<UUID> shown;
        private String filled = "";
    }

    private final class Row {
        private final UIElement element = Rows.row();
        private final Label name = fixed(NAME_WIDTH);
        private final UIElement doing = SignLine.of();
        private final List<Label> priorities = new ArrayList<>();
        private final List<Label> groups = new ArrayList<>();
        private final PriorityTable columns;

        private Row(Player player, PriorityTable columns, int index) {
            this.columns = columns;
            UIElement work = new UIElement().layout(layout -> layout.flexDirection(FlexDirection.ROW)
                .alignItems(AlignItems.CENTER).width(DOING_WIDTH).flexShrink(0));
            work.setOverflowVisible(false);
            work.addChildren(doing);
            UIElement cells = columns.row(trade -> priority(player, index, trade), run -> group(player, index, run));
            element.addChildren(name, work, cells);
            name.addServerEventListener(UIEvents.CLICK, event -> select(state, index));
            name.style(style -> style.tooltips(Component.translatable("folkways.ui.residents.open")));
            name.addClass("folkways_link");
        }

        private Label priority(Player player, int index, int trade) {
            Label cell = PriorityCells.of(Vocations.ids().get(trade));
            cell.addServerEventListener(UIEvents.CLICK,
                event -> togglePriority(player, state, index, trade));
            cell.addServerEventListener(UIEvents.MOUSE_WHEEL,
                event -> rankPriority(player, state, index, trade, (int) Math.signum(event.deltaY)));
            priorities.add(cell);
            return cell;
        }

        // A group cell sets every vocation of its group the resident takes up, each as its own licence.
        private Label group(Player player, int index, int run) {
            Label cell = columns.groupCell(run);
            List<Vocation> members = columns.columns().get(run).members();
            cell.addServerEventListener(UIEvents.CLICK,
                event -> editGroup(player, state, index, licences -> PriorityTable.toggle(licences, members)));
            cell.addServerEventListener(UIEvents.MOUSE_WHEEL, event -> editGroup(player, state, index,
                licences -> PriorityTable.rank(licences, members, (int) Math.signum(event.deltaY))));
            while (groups.size() < run) {
                groups.add(null);
            }
            groups.add(cell);
            return cell;
        }
    }

    private static Label fixed(int width) {
        Label label = new Label();
        label.setText(Component.empty());
        label.layout(layout -> layout.width(width).flexShrink(0));
        label.textStyle(style -> style.textWrap(TextWrap.HOVER_ROLL));
        label.setOverflowVisible(false);
        return label;
    }

    private static List<Body> roster(Player player) {
        Optional<Colony> colony = Pages.colonyOf(player);
        Optional<ServerLevel> level = Pages.levelOf(player);
        if (colony.isEmpty() || level.isEmpty()) {
            return List.of();
        }
        return Residents.of(colony.get(), level.get().getServer());
    }

    private Tag rosterTag(Player player) {
        CompoundTag tag = new CompoundTag();
        ListTag list = new ListTag();
        state.order.clear();
        for (Body body : roster(player)) {
            if (state.order.size() >= SENT) {
                break;
            }
            state.order.add(body.id());
            CompoundTag row = new CompoundTag();
            row.putString(ID, body.id().toString());
            row.put(NAME, Pages.text(player.registryAccess(), body.mob().getDisplayName()));
            row.put(DOING, told(body).save());
            Licences licences = body.licences();
            List<Vocation> trades = Vocations.all();
            int[] priorities = new int[trades.size()];
            for (int index = 0; index < priorities.length; index++) {
                priorities[index] = standing(licences, trades.get(index));
            }
            row.putIntArray(PRIORITIES, priorities);
            list.add(row);
        }
        tag.put(ROSTER, list);
        return tag;
    }

    /** The resident's schedule as one line; empty for a resident no schedule is kept for. */
    private static Component scheduleLine(Player player, Body body) {
        if (!body.kind().workDefaults()) {
            return Component.empty();
        }
        Optional<Colony> colony = Pages.colonyOf(player);
        Optional<ServerLevel> level = Pages.levelOf(player);
        if (colony.isEmpty() || level.isEmpty()) {
            return Component.empty();
        }
        long dayTime = level.get().getDayTime();
        ScheduleState state = ResidentSchedules.read(colony.get(), dayTime);
        return ScheduleLine.of(state.planOf(body.id()).title(), state.overridden(body.id()),
            state.slotsOf(body.id()), ScheduleClock.slotOf(dayTime));
    }

    private static Sentence told(Body body) {
        return body.doing().map(Sentence::of)
            .orElseGet(() -> Sentence.of(Sentence.word(new Notice(UNASSIGNED, List.of()))));
    }

    private static int standing(Licences licences, Vocation trade) {
        return licences.trade(trade)
            .map(known -> licences.allows(known)
                ? licences.keennessOf(known).number()
                : -licences.keennessOf(known).number())
            .orElse(BARRED);
    }

    private Tag detailTag(Player player) {
        CompoundTag tag = new CompoundTag();
        Optional<Body> body = selected(player, state);
        tag.putBoolean(OPEN, body.isPresent());
        if (body.isEmpty()) {
            return tag;
        }
        tag.putString(ID, state.selected.toString());
        tag.put(NAME, Pages.text(player.registryAccess(), body.get().mob().getDisplayName()));
        tag.putBoolean(NAMED, inlays.stream().anyMatch(inlay -> inlay.names(body.get())));
        tag.put(DOING, told(body.get()).save());
        tag.put(SCHEDULE, Pages.text(player.registryAccess(), scheduleLine(player, body.get())));
        Sentence marks = Sentence.EMPTY;
        Optional<Colony> colony = Pages.colonyOf(player);
        Optional<ServerLevel> level = Pages.levelOf(player);
        if (colony.isPresent() && level.isPresent()) {
            for (ResidentLines linesSource : Enrollments.residentLines(colony.get()).values()) {
                marks = marks.then(linesSource.nameMarks(body.get().id(), colony.get().view(level.get())));
            }
        }
        tag.put("marks", marks.save());
        if (colony.isPresent()) {
            tag.putUUID("colony", colony.get().id());
            ListTag facilities = new ListTag();
            var selected = Operators.read(colony.get()).residents()
                .getOrDefault(body.get().id(), java.util.Set.of());
            for (var facility : io.github.izakyl.folkways.core.facility.api.Operations.shown(colony.get())) {
                CompoundTag entry = new CompoundTag();
                entry.putUUID(ID, facility.id());
                entry.put(NAME, Pages.text(player.registryAccess(), facility.title()));
                try {
                    entry.putLong("at", facility.facility().site().cell().asLong());
                } catch (RuntimeException unplaced) {
                    // A facility with no place of its own is told by its title alone.
                }
                entry.putBoolean("selected", selected.contains(facility.id()));
                facilities.add(entry);
            }
            tag.put("facilities", facilities);
        }
        ListTag tracks = new ListTag();
        for (ResourceLocation vocation : Vocations.ids()) {
            CompoundTag track = new CompoundTag();
            track.putString(TRADE, vocation.toString());
            track.putInt(LEVEL, body.get().perks().level(vocation));
            track.putInt(MAX, body.get().perks().maxLevel(vocation));
            track.putInt("xp", body.get().perks().xp(vocation));
            track.putInt("next", body.get().perks().nextLevelXp(vocation));
            track.put("perks", perkTag(body.get().perks().ranks(vocation)));
            tracks.add(track);
        }
        tag.put(TRACKS, tracks);
        tag.put("shared", perkTag(body.get().perks().globalRanks()));
        return tag;
    }

    private static ListTag perkTag(Map<String, Integer> ranks) {
        ListTag perks = new ListTag();
        ranks.entrySet().stream().sorted(Map.Entry.comparingByKey()).forEach(entry -> {
            CompoundTag perk = new CompoundTag();
            perk.putString(ID, entry.getKey());
            perk.putInt("rank", entry.getValue());
            perk.putInt(MAX, PerkPool.maxRank(entry.getKey()));
            perks.add(perk);
        });
        return perks;
    }

    @Override
    public boolean titled() {
        return false;
    }

    private static UUID at(State state, int row) {
        List<UUID> rows = state.shown != null ? state.shown : state.order;
        return row >= 0 && row < rows.size() ? rows.get(row) : null;
    }

    private static List<UUID> parseIds(String ids) {
        List<UUID> parsed = new ArrayList<>();
        for (String id : ids.split(",")) {
            if (parsed.size() >= ROWS) {
                break;
            }
            try {
                parsed.add(UUID.fromString(id));
            } catch (IllegalArgumentException notId) {
                // Held as nobody, so the rows after it still line up.
                parsed.add(null);
            }
        }
        return parsed;
    }

    private static void select(State state, int index) {
        UUID clicked = at(state, index);
        state.selected = clicked != null && clicked.equals(state.selected) ? null : clicked;
    }

    private static Optional<Body> selected(Player player, State state) {
        if (state.selected == null) {
            return Optional.empty();
        }
        return owned(player, state.selected).map(OwnedResident::entity);
    }

    private static Optional<OwnedResident> owned(Player player, UUID resident) {
        if (resident == null || !(player instanceof ServerPlayer serverPlayer)) {
            return Optional.empty();
        }
        return authority(player)
            .flatMap(acting -> acting.resident(serverPlayer.server, resident));
    }

    private static Optional<ColonyAuthority> authority(Player player) {
        return player instanceof ServerPlayer serverPlayer
            ? ColonyAuthority.of(serverPlayer, Optional.empty())
            : Optional.empty();
    }

    private static void togglePriority(Player player, State state, int row, int trade) {
        edit(player, state, row, trade, (licences, known) ->
            licences.allow(known, !licences.allows(known)));
    }

    private static void rankPriority(Player player, State state, int row, int trade, int notches) {
        edit(player, state, row, trade, (licences, known) -> {
            int wanted = licences.keennessOf(known).number() + notches;
            Keenness.ofNumber(Math.max(Keenness.FIRST.number(),
                    Math.min(Keenness.FOURTH.number(), wanted)))
                .ifPresent(next -> licences.setKeenness(known, next));
        });
    }

    private static void edit(Player player, State state, int row, int trade,
            BiConsumer<Licences, Licences.Trade> change) {
        UUID resident = at(state, row);
        if (resident == null || trade >= Vocations.ids().size()) {
            return;
        }
        Vocation vocation = Vocations.all().get(trade);
        owned(player, resident).ifPresent(owned -> ResidentChanges.work(owned.entity(), vocation, change));
    }

    private static void editGroup(Player player, State state, int row, Consumer<Licences> change) {
        owned(player, at(state, row)).ifPresent(owned -> {
            Body body = owned.entity();
            Licences licences = body.licences();
            change.accept(licences);
            body.mob().setData(FolkwaysAttachments.LICENCES, licences);
        });
    }

    private static void rename(Player player, State state) {
        owned(player, state.selected).ifPresent(owned -> ResidentChanges.rename(owned.entity(), state.typed));
    }

    // Fills the rows with the residents the search lets through and says how many it let through.
    private int showRoster(List<Row> rows, HolderLookup.Provider registries) {
        Predicate<RosterQuery.Entry> wanted = RosterQuery.parse(query, fields());
        List<ResourceLocation> trades = Vocations.ids();
        List<CompoundTag> list = new ArrayList<>();
        int matched = 0;
        for (int index = 0; index < roster.size(); index++) {
            CompoundTag entry = roster.getCompound(index);
            if (wanted.test(entry(entry, trades, registries))) {
                matched++;
                if (list.size() < rows.size()) {
                    list.add(entry);
                }
            }
        }
        shown = String.join(",", list.stream().map(entry -> entry.getString(ID)).toList());
        for (int index = 0; index < rows.size(); index++) {
            Row row = rows.get(index);
            if (index >= list.size()) {
                row.element.setDisplay(false);
                name(row, Tokens.NONE);
                continue;
            }
            CompoundTag entry = list.get(index);
            row.element.setDisplay(true);
            name(row, entry.getString(ID));
            row.name.setText(Pages.readText(registries, entry.get(NAME)));
            SignLine.show(row.doing, Sentence.load(entry.getList(DOING, Tag.TAG_COMPOUND)));
            int[] priorities = entry.getIntArray(PRIORITIES);
            for (int trade = 0; trade < row.priorities.size(); trade++) {
                int standing = trade < priorities.length ? priorities[trade] : BARRED;
                Label cell = row.priorities.get(trade);
                PriorityCells.show(cell, standing);
            }
            List<PriorityTable.Run> runs = row.columns.columns();
            for (int run = 0; run < row.groups.size(); run++) {
                Label cell = row.groups.get(run);
                if (cell != null) {
                    row.columns.show(cell, PriorityTable.of(runs.get(run), priorities));
                }
            }
        }
        return matched;
    }

    // A field answers to its own word and to its column heading in the player's language.
    private static RosterQuery.Fields fields() {
        return new RosterQuery.Fields(
            List.of("name", Component.translatable("folkways.ui.residents.name").getString()),
            List.of("doing", "work", Component.translatable("folkways.ui.residents.doing").getString()));
    }

    private static RosterQuery.Entry entry(CompoundTag entry, List<ResourceLocation> trades,
            HolderLookup.Provider registries) {
        int[] priorities = entry.getIntArray(PRIORITIES);
        List<RosterQuery.Trade> known = new ArrayList<>();
        for (int trade = 0; trade < trades.size(); trade++) {
            ResourceLocation id = trades.get(trade);
            known.add(new RosterQuery.Trade(
                List.of(id.getPath(), id.toString(), vocationName(id).getString()),
                trade < priorities.length ? priorities[trade] : BARRED));
        }
        return new RosterQuery.Entry(Pages.readText(registries, entry.get(NAME)).getString(),
            plain(Sentence.load(entry.getList(DOING, Tag.TAG_COMPOUND))), known);
    }

    // A sentence as words, for the search: its notices and wares by name, its glyphs by what they stand for.
    private static String plain(Sentence sentence) {
        List<String> words = new ArrayList<>();
        for (Sentence.Token token : sentence.tokens()) {
            switch (token) {
                case Sentence.Token.Word word -> words.add(word.notice().component().getString());
                case Sentence.Token.Ware ware -> words.add(
                    BuiltInRegistries.ITEM.get(ware.item()).getDescription().getString());
                case Sentence.Token.Glyph glyph -> glyph.otherwise()
                    .ifPresent(notice -> words.add(notice.component().getString()));
                default -> {
                }
            }
        }
        return String.join(" ", words);
    }

    private static void name(Row row, String resident) {
        String who = resident.length() < UUID_HEAD ? Tokens.NONE : resident.substring(0, UUID_HEAD);
        Tokens.name(row.element, who.isEmpty() ? Tokens.NONE : "folkways.resident.row." + who);
        Tokens.name(row.name, who.isEmpty() ? Tokens.NONE : "folkways.resident.name." + who);
        List<ResourceLocation> trades = Vocations.ids();
        for (int trade = 0; trade < row.priorities.size(); trade++) {
            Tokens.name(row.priorities.get(trade), who.isEmpty() || trade >= trades.size()
                ? Tokens.NONE
                : "folkways.resident.vocation." + Tokens.of(trades.get(trade)) + "." + who);
        }
        List<PriorityTable.Run> runs = row.columns.columns();
        for (int run = 0; run < row.groups.size(); run++) {
            if (row.groups.get(run) != null) {
                Tokens.name(row.groups.get(run), who.isEmpty() ? Tokens.NONE
                    : "folkways.resident.group." + Tokens.of(runs.get(run).group().id()) + "." + who);
            }
        }
    }

    private void showDetail(Tag tag, HolderLookup.Provider registries) {
        CompoundTag compound = tag instanceof CompoundTag known ? known : new CompoundTag();
        boolean open = compound.getBoolean(OPEN);
        if (detail != null && open != detailShown) {
            detailShown = open;
            if (open) {
                detail.open();
            } else {
                detail.close();
            }
        }
        if (!open) {
            state.filled = "";
            return;
        }
        String showing = compound.getString(ID);

        SignLine.show(marks, Sentence.load(compound.getList("marks", Tag.TAG_COMPOUND)));
        boolean ownRename = !compound.getBoolean(NAMED);
        if (nameField != null) {
            nameField.setDisplay(ownRename);
        }
        if (renameButton != null) {
            renameButton.setDisplay(ownRename);
        }
        if (nameField != null && !showing.isEmpty() && !showing.equals(state.filled)) {
            selectDetailTab(0);
            nameField.setText(Pages.readText(registries, compound.get(NAME)).getString());
            state.filled = showing;
        }
        if (detail != null) {
            detail.title(Pages.readText(registries, compound.get(NAME)));
        }
        if (doing != null) {
            SignLine.show(doing, Sentence.load(compound.getList(DOING, Tag.TAG_COMPOUND)));
        }
        if (schedule != null) {
            Component line = Pages.readText(registries, compound.get(SCHEDULE));
            schedule.setText(line);
            schedule.setDisplay(!line.getString().isEmpty());
        }
        if (facilities != null && compound.hasUUID("colony")) {
            facilities.clearAllChildren();
            facilities.addChildren(Rows.heading(Component.translatable("folkways.operators.facilities")));
            UUID colony = compound.getUUID("colony");
            UUID resident = UUID.fromString(showing);
            ListTag list = compound.getList("facilities", Tag.TAG_COMPOUND);
            // Two facilities of one title, two furnaces, are told apart by where they stand.
            Map<String, Integer> titles = new HashMap<>();
            for (int index = 0; index < list.size(); index++) {
                titles.merge(Pages.readText(registries, list.getCompound(index).get(NAME)).getString(), 1, Integer::sum);
            }
            for (int index = 0; index < list.size(); index++) {
                CompoundTag entry = list.getCompound(index);
                UUID facility = entry.getUUID(ID);
                boolean on = entry.getBoolean("selected");
                Button toggle = new Button().setText(Component.translatable(
                    on ? "folkways.operators.selected" : "folkways.operators.unselected"));
                if (on) {
                    toggle.addClass("folkways_chosen");
                }
                toggle.setOnClick(event -> io.github.izakyl.folkways.core.card.client.ClientCards.press(
                    colony, facility, new io.github.izakyl.folkways.core.card.net.CardOrders.Press.Set(
                        -1, "resident_facilities", new io.github.izakyl.folkways.core.facility.api.control.Value.Text(
                            resident + "/" + !on)), ignored -> { }));
                Tokens.name(toggle, "folkways.resident.facility." + facility);
                Component title = Pages.readText(registries, entry.get(NAME));
                Label name = Rows.name(title);
                UIElement strip = Rows.strip().addChildren(name);
                if (entry.contains("at")) {
                    BlockPos at = BlockPos.of(entry.getLong("at"));
                    Component where = Component.translatable("folkways.book.facilities.at", at.getX(), at.getY(), at.getZ());
                    name.style(style -> style.tooltips(title, where.copy().withStyle(ChatFormatting.GRAY)));
                    if (titles.getOrDefault(title.getString(), 0) > 1) {
                        Label place = Rows.value(where);
                        place.textStyle(style -> style.textColor(Rows.QUIET));
                        strip.addChildren(place);
                    }
                }
                facilities.addChildren(strip.addChildren(toggle));
            }
        }
        if (tracks == null) {
            return;
        }
        if (tracksHeading == null) {
            tracksHeading = Rows.heading(Component.translatable("folkways.resident.vocations"));
            sharedHeading = Rows.group(Component.translatable("folkways.resident.shared"));
            sharedPerks = new Perks();
        }
        List<UIElement> wanted = new ArrayList<>();
        wanted.add(tracksHeading);
        ListTag lines = compound.getList(TRACKS, Tag.TAG_COMPOUND);
        VocationGroup shownGroup = null;
        for (int index = 0; index < lines.size(); index++) {
            CompoundTag line = lines.getCompound(index);
            if (line.getInt(LEVEL) == 0) {
                continue;
            }
            ResourceLocation trade = ResourceLocation.parse(line.getString(TRADE));
            VocationGroup kind = Vocations.of(trade).map(Vocation::group).orElse(VocationGroup.OTHER);
            if (kind != shownGroup && !kind.equals(VocationGroup.OTHER)) {
                wanted.add(groupHeadings.computeIfAbsent(kind,
                    ResidentsPage::vocationHeading));
            }
            shownGroup = kind;
            Track track = tradeTracks.computeIfAbsent(trade, Track::new);
            track.show(line);
            wanted.add(track.group);
        }
        ListTag shared = compound.getList("shared", Tag.TAG_COMPOUND);
        if (!shared.isEmpty()) {
            wanted.add(sharedHeading);
            sharedPerks.show(shared);
            wanted.add(sharedPerks.line);
        }
        Children.reconcile(tracks, wanted);
    }

    private static UIElement vocationHeading(VocationGroup group) {
        UIElement heading = Rows.strip().addChildren(vocationIcon(group.id(), "vocation_group/"),
            Rows.group(Component.translatable(group.translationKey()))
                .layout(layout -> layout.widthAuto().flexGrow(1).flexShrink(1).minWidth(0)));
        Tokens.name(heading, "folkways.resident.vocation_group." + Tokens.of(group.id()));
        return heading;
    }

    private static UIElement vocationIcon(ResourceLocation id, String folder) {
        UIElement icon = SignLine.of().layout(layout -> layout.flexShrink(0));
        SignLine.show(icon, Sentence.of(Sentence.glyph(id.withPath(folder + id.getPath()))));
        return icon;
    }

    private static final class Track {
        private final UIElement group = Rows.page();
        private final Label level = Rows.value(Component.empty());
        private final UIElement meter = Rows.meter();
        private final Label progress = Rows.value(Component.empty());
        private final Perks perks = new Perks();

        private Track(ResourceLocation trade) {
            group.addChildren(Rows.strip().addChildren(vocationIcon(trade, "vocation/"),
                    Rows.name(vocationName(trade)), level),
                Rows.strip().addChildren(meter, progress), perks.line);
        }

        private void show(CompoundTag line) {
            level.setText(Component.translatable("folkways.resident.level", line.getInt(LEVEL), line.getInt(MAX)));
            int xp = line.getInt("xp"), next = line.getInt("next");
            Rows.meterFill(meter, next > 0 ? 100f * xp / next : 100, 0xFF7F943F);
            progress.setText(next > 0 ? Component.literal(xp + "/" + next)
                : Component.translatable("folkways.resident.max_level"));
            perks.show(line.getList("perks", Tag.TAG_COMPOUND));
        }
    }

    private static final class Perks {
        private final UIElement line = Rows.strip().layout(layout -> layout.flexWrap(FlexWrap.WRAP)
            .alignItems(AlignItems.FLEX_START).gapAll(Rows.GAP));
        private final Map<String, Label> labels = new LinkedHashMap<>();

        private void show(ListTag perks) {
            List<UIElement> wanted = new ArrayList<>();
            for (int index = 0; index < perks.size(); index++) {
                CompoundTag perk = perks.getCompound(index);
                String id = perk.getString(ID);
                Label name = labels.computeIfAbsent(id, key -> {
                    Label label = Rows.text(Component.empty());
                    label.layout(layout -> layout.widthPercent(48));
                    label.style(style -> style.tooltips(Component.translatable("folkways.perk." + key + ".desc")));
                    Tokens.name(label, "folkways.resident.perk." + key);
                    return label;
                });
                int max = Math.max(0, perk.getInt(MAX));
                int rank = Math.clamp(perk.getInt("rank"), 0, max);
                name.setText(Component.translatable("folkways.perk.ranked",
                    Component.translatable("folkways.perk." + id), "●".repeat(rank) + "○".repeat(max - rank)));
                wanted.add(name);
            }
            Children.reconcile(line, wanted);
        }
    }
}
